package io.github.pimobile.runtime

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Connectors: MCP servers that give Saturn tools for other services (Notion, Linear, GitHub…).
 * pi does the real work (it reads ~/.pi/agent/mcp.json, connects, signs in with OAuth and keeps the
 * tokens on the phone in mcp-auth.json); this is the phone-friendly front for it.
 */
object Connectors {
    class Server(val name: String, val url: String?, val enabled: Boolean, val state: String,
                 val tools: List<String>, val error: String?, val description: String?)

    /** A well-known connector to add with one tap. [github] ones reuse Saturn's GitHub sign-in. */
    class Suggestion(val name: String, val title: String, val what: String, val url: String, val github: Boolean = false)

    val SUGGESTED = listOf(
        Suggestion("notion", "Notion", "Pages, notes and databases", "https://mcp.notion.com/mcp"),
        Suggestion("github", "GitHub", "Repos, issues and pull requests", "https://api.githubcopilot.com/mcp/", github = true),
        Suggestion("linear", "Linear", "Issues and projects", "https://mcp.linear.app/mcp"),
        Suggestion("atlassian", "Jira & Confluence", "Atlassian issues and pages", "https://mcp.atlassian.com/v1/mcp"),
        Suggestion("canva", "Canva", "Designs", "https://mcp.canva.com/mcp"),
        Suggestion("stripe", "Stripe", "Payments and customers", "https://mcp.stripe.com"),
        Suggestion("sentry", "Sentry", "App errors", "https://mcp.sentry.dev/mcp"),
        Suggestion("huggingface", "Hugging Face", "Models, datasets and papers", "https://huggingface.co/mcp"),
        Suggestion("context7", "Context7", "Up-to-date docs for code libraries", "https://mcp.context7.com/mcp"),
        Suggestion("deepwiki", "DeepWiki", "Ask about any public GitHub repo", "https://mcp.deepwiki.com/mcp"),
    )

    val servers = mutableStateListOf<Server>()
    var loading by mutableStateOf(false)
    var loaded by mutableStateOf(false)
    /** Names in mcp.json, known without connecting (so the suggestions can mark what's added). */
    var configured by mutableStateOf(emptySet<String>())
    private var checkedAt = 0L
    private var recheck = false
    /** Something changed since the screen opened: idle chats restart once, when it closes. */
    private var restartPending = false
    /** Server being signed in to, while the browser is open. */
    var signingIn by mutableStateOf<String?>(null)
    var message by mutableStateOf<String?>(null)

    private val io = Executors.newSingleThreadExecutor()
    private var login: Process? = null
    private lateinit var app: Context
    private val rt get() = PiRuntime.get(app)
    private val file get() = File(rt.home, ".pi/agent/mcp.json")

    fun init(ctx: Context) { if (!::app.isInitialized) app = ctx.applicationContext }

    private val cache get() = File(app.cacheDir, "connectors.json")

    /**
     * The screen opened: show what we knew last time straight away (checking means starting pi and
     * connecting to every server, 20-30 s and some data), and check again in the background if it's stale.
     */
    fun opened() {
        message = null
        configured = names()
        if (servers.isEmpty()) runCatching { fromJson(org.json.JSONArray(cache.readText())) }.getOrNull()?.let { list ->
            servers.addAll(list.filter { it.name in configured }); loaded = true
        }
        val stale = System.currentTimeMillis() - checkedAt > 10 * 60_000L || servers.map { it.name }.toSet() != configured
        if (stale) refresh()
    }

    /** The screen closed: chats pick up the changes (one restart of idle chats, not one per tap). */
    fun closed() {
        cancelSignIn()
        if (restartPending) { restartPending = false; TaskManager.restartIdle() }
    }

    /** How many connectors are switched on (read from the file, no connecting). */
    fun configuredCount(): Int = runCatching { read().optJSONObject("mcpServers")?.length() ?: 0 }.getOrDefault(0)

    /** Connects to every enabled server (through `pi mcp list --json`) and updates [servers]. */
    fun refresh() {
        if (loading) { recheck = true; return }
        loading = true; recheck = false
        io.execute {
            val result = runCatching { listJson() }
            main {
                result.onSuccess { list ->
                    servers.clear(); servers.addAll(list); loaded = true; checkedAt = System.currentTimeMillis()
                    io.execute { runCatching { cache.writeText(toJson(list).toString()) } }
                }
                    .onFailure { message = "Couldn't check connectors: ${it.message}" }
                loading = false
                if (recheck) refresh()   // something changed while this check ran
            }
        }
    }

    /** Adds a URL connector. Returns an error to show, or null. */
    fun add(name: String, url: String, token: String? = null, github: Boolean = false, description: String? = null): String? {
        val n = name.trim().lowercase().replace(Regex("[^a-z0-9_-]+"), "-").trim('-')
        if (n.isEmpty()) return "Give it a name"
        val u = url.trim()
        val uri = runCatching { java.net.URI(u) }.getOrNull()
        val scheme = uri?.scheme?.lowercase()
        val host = uri?.host?.lowercase().orEmpty()
        if (host.isBlank()) return "The address should start with https://"
        // Bearer tokens and OAuth flows go to this server: plain http is only allowed on the phone itself or the local network.
        if (scheme != "https" && !(scheme == "http" && isLocal(host)))
            return "Use an https:// address (http:// only for a server on your own network)"
        val json = read()
        val all = json.optJSONObject("mcpServers") ?: JSONObject().also { json.put("mcpServers", it) }
        val entry = JSONObject().put("url", u)
        description?.takeIf { it.isNotBlank() }?.let { entry.put("description", it) }
        when {
            // Saturn's own GitHub sign-in (gh) supplies the token, fresh on every connect.
            github -> entry.put("headers", JSONObject().put("Authorization", "!echo Bearer $(gh auth token)"))
            !token.isNullOrBlank() -> entry.put("headers", JSONObject().put("Authorization", "Bearer ${token.trim()}"))
        }
        all.put(n, entry)
        write(json)
        changed()
        return null
    }

    /** Loopback, private LAN literals and local names; never a public host. */
    private fun isLocal(host: String): Boolean {
        if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "[::1]") return true
        if (host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".localhost")) return true
        val parts = host.split('.').takeIf { it.size == 4 } ?: return false
        val nums = parts.map { it.toIntOrNull() ?: return false }
        if (nums.any { it !in 0..255 }) return false
        return nums[0] == 10 || (nums[0] == 127) || (nums[0] == 172 && nums[1] in 16..31) ||
            (nums[0] == 192 && nums[1] == 168) || (nums[0] == 169 && nums[1] == 254)
    }

    fun setEnabled(name: String, on: Boolean) {
        val json = read()
        val e = json.optJSONObject("mcpServers")?.optJSONObject(name) ?: return
        if (on) e.remove("enabled") else e.put("enabled", false)
        write(json)
        if (on) changed() else {
            val i = servers.indexOfFirst { it.name == name }
            if (i >= 0) servers[i].let { s -> servers[i] = Server(s.name, s.url, false, s.state, s.tools, s.error, s.description) }
            changed(check = false)
        }
    }

    /** Removes the connector and its stored sign-in. */
    fun remove(name: String) {
        io.execute { runCatching { pi(listOf("mcp", "logout", name), 30) } }
        val json = read()
        json.optJSONObject("mcpServers")?.remove(name)
        write(json)
        main { servers.removeAll { it.name == name } }
        changed(check = false)
    }

    /**
     * Signs in to an OAuth connector: pi prints the authorization link and waits on 127.0.0.1 for the
     * browser to come back, which on a phone is this same device. We open the link ourselves.
     */
    fun signIn(name: String) {
        if (signingIn != null) return
        signingIn = name; message = null
        io.execute {
            val code = runCatching {
                rt.prepare()
                val pb = ProcessBuilder(rt.node.path, rt.piCli.path, "mcp", "login", name, "--timeout", "300")
                    .directory(rt.home).redirectErrorStream(true)
                pb.environment().putAll(rt.env() + TaskManager.sessionEnv + mapOf("BROWSER" to "/system/bin/true"))
                val p = pb.start(); login = p
                val out = StringBuilder()
                p.inputStream.bufferedReader().forEachLine { line ->
                    out.appendLine(line)
                    Regex("""https?://\S+""").find(line)?.value?.takeIf { !it.startsWith("http://127.0.0.1") }?.let { open(it) }
                }
                p.waitFor().also { if (it != 0) main { message = out.lines().lastOrNull { l -> l.isNotBlank() }?.take(200) } }
            }.getOrDefault(-1)
            login = null
            main { signingIn = null; if (code == 0) message = "Signed in to $name" }
            if (code == 0) { changed() }
        }
    }

    fun cancelSignIn() { login?.destroy(); login = null; signingIn = null }

    // ------------------------------------------------------------------ internals

    private fun changed(check: Boolean = true) {
        // Idle chats restart with the new tools when the screen closes; a running one after its turn.
        restartPending = true
        main { configured = names(); if (check) refresh() }
    }

    private fun names(): Set<String> = runCatching { read().optJSONObject("mcpServers")?.keys()?.asSequence()?.toSet() }.getOrNull() ?: emptySet()

    private fun toJson(list: List<Server>) = org.json.JSONArray().apply {
        list.forEach { s -> put(JSONObject().put("name", s.name).put("url", s.url).put("enabled", s.enabled).put("state", s.state)
            .put("tools", org.json.JSONArray(s.tools)).put("error", s.error).put("description", s.description)) }
    }

    private fun fromJson(a: org.json.JSONArray) = (0 until a.length()).map { i -> a.getJSONObject(i).let { o ->
        Server(o.optString("name"), o.optString("url").ifBlank { null }, o.optBoolean("enabled", true), o.optString("state"),
            o.optJSONArray("tools")?.let { t -> (0 until t.length()).map { t.optString(it) } } ?: emptyList(),
            o.optString("error").ifBlank { null }, o.optString("description").ifBlank { null })
    } }

    private fun listJson(): List<Server> {
        if (!file.exists()) return emptyList()
        val out = pi(listOf("mcp", "list", "--json"), 90)
        val start = out.indexOf('{')
        if (start < 0) error(out.lines().lastOrNull { it.isNotBlank() } ?: "no answer from pi")
        val json = JSONObject(out.substring(start))
        val cfg = read().optJSONObject("mcpServers") ?: JSONObject()
        val arr = json.optJSONArray("servers") ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val s = arr.getJSONObject(i)
            val name = s.optString("name")
            val tools = s.optJSONArray("tools")?.let { t -> (0 until t.length()).map { t.optString(it) } } ?: emptyList()
            Server(name, cfg.optJSONObject(name)?.optString("url")?.takeIf { it.isNotEmpty() } ?: s.optString("transport"),
                s.optBoolean("enabled", true), s.optString("state"), tools,
                s.optString("error").takeIf { it.isNotBlank() }, cfg.optJSONObject(name)?.optString("description")?.takeIf { it.isNotBlank() })
        }
    }

    private fun pi(args: List<String>, timeoutSec: Long): String {
        rt.prepare()
        val pb = ProcessBuilder(listOf(rt.node.path, rt.piCli.path) + args).directory(rt.home).redirectErrorStream(true)
        pb.environment().putAll(rt.env() + TaskManager.sessionEnv + mapOf("BROWSER" to "/system/bin/true"))
        val p = pb.start()
        val out = StringBuilder()
        val reader = Thread { runCatching { p.inputStream.bufferedReader().forEachLine { out.appendLine(it) } } }.apply { start() }
        if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) { p.destroyForcibly(); error("timed out") }
        reader.join(2000)
        return out.toString().replace(Regex("\u001B\\[[0-9;]*[A-Za-z]"), "")
    }

    private fun read(): JSONObject = runCatching { JSONObject(file.readText()) }.getOrDefault(JSONObject())

    private fun write(json: JSONObject) {
        file.parentFile?.mkdirs()
        file.writeText(json.toString(2))
    }

    private fun open(url: String) = main {
        runCatching { app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private fun main(block: () -> Unit) { handler.post(block) }
}
