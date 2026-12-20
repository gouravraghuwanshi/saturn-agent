package io.github.pimobile.runtime

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Export / import of tasks. A task's history is pi's own session file
 * (~/.pi/agent/sessions/<cwd>/<time>_<id>.jsonl), so an export is a zip of
 * those files plus a manifest with the task titles. A bare pi .jsonl session
 * can be imported too.
 */
object Transfer {
    private const val FORMAT = "saturn-tasks"
    private const val MAX_IMPORT_BYTES = 512L * 1024 * 1024
    private const val MAX_SESSION_BYTES = 64L * 1024 * 1024
    private const val MAX_MANIFEST_BYTES = 8L * 1024 * 1024
    /** Session ids become part of a file name under ~/.pi/agent/sessions. */
    private val SAFE_SESSION_ID = Regex("^[A-Za-z0-9][A-Za-z0-9_.-]{0,127}$")

    private fun sessionsRoot(ctx: Context) = File(PiRuntime.get(ctx).home, ".pi/agent/sessions")

    /** pi's directory name for a working directory: "/a/b" → "--a-b--". */
    private fun dirFor(cwd: String) = "--" + cwd.trim('/').replace('/', '-') + "--"

    /** The session file for [sessionId], or null if pi hasn't written it yet. */
    fun sessionFile(ctx: Context, sessionId: String): File? =
        sessionsRoot(ctx).walkTopDown().maxDepth(2).firstOrNull { it.isFile && it.name.endsWith("_$sessionId.jsonl") }

    /** Writes the tasks' sessions to [out]. Returns how many tasks had a session to export. */
    fun export(ctx: Context, tasks: List<TaskManager.Task>, out: Uri): Int {
        val manifest = JSONArray()
        var n = 0
        ctx.contentResolver.openOutputStream(out)?.use { os ->
            ZipOutputStream(os.buffered()).use { zip ->
                for (t in tasks) {
                    val f = sessionFile(ctx, t.sessionId) ?: continue
                    zip.putNextEntry(ZipEntry("sessions/${f.name}"))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    manifest.put(JSONObject().put("title", t.title).put("sessionId", t.sessionId).put("file", f.name)
                        .put("cwd", t.cwd.path).put("archived", t.archived))
                    n++
                }
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(JSONObject().put("format", FORMAT).put("version", 1).put("tasks", manifest).toString(2).toByteArray())
                zip.closeEntry()
            }
        } ?: error("Couldn't open the file for writing")
        return n
    }

    data class Imported(val added: List<TaskManager.Task>, val skipped: Int)

    /** Imports a Saturn export (.zip) or a single pi session (.jsonl) as task cards. */
    fun import(ctx: Context, uri: Uri): Imported {
        // Everything read from the file counts against one budget, so a zip bomb can't OOM the app.
        val input = ctx.contentResolver.openInputStream(uri)?.use { it.readBounded(MAX_IMPORT_BYTES) } ?: error("Couldn't read the file")
        val remaining = longArrayOf(MAX_IMPORT_BYTES - input.size)
        val sessions = mutableMapOf<String, ByteArray>() // file name → content
        var manifest: JSONArray? = null
        if (input.size > 4 && input[0] == 'P'.code.toByte() && input[1] == 'K'.code.toByte()) {
            var entries = 0
            ZipInputStream(input.inputStream()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (++entries > 5000) error("This file has too many entries")
                    val name = e.name.substringAfterLast('/')
                    when {
                        e.isDirectory -> {}
                        e.name == "manifest.json" -> manifest = JSONObject(zip.readEntry(MAX_MANIFEST_BYTES, remaining).decodeToString()).optJSONArray("tasks")
                        name.endsWith(".jsonl") -> sessions[name] = zip.readEntry(MAX_SESSION_BYTES, remaining)
                    }
                }
            }
        } else sessions["imported.jsonl"] = input
        if (sessions.isEmpty()) error("No sessions found in this file")

        val meta = (0 until (manifest?.length() ?: 0)).map { manifest!!.getJSONObject(it) }.associateBy { it.optString("file") }
        val rt = PiRuntime.get(ctx)
        val projectsCanon = rt.projects.canonicalFile
        val sessionsCanon = sessionsRoot(ctx).canonicalFile
        val added = mutableListOf<TaskManager.Task>()
        var skipped = 0
        for ((name, content) in sessions) {
            val lines = content.decodeToString().lines().filter { it.isNotBlank() }
            val header = lines.firstOrNull()?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (header?.optString("type") != "session") { skipped++; continue }
            val id = header.optString("id")
            // Already here, or not a safe session id (it becomes part of the file name).
            if (!SAFE_SESSION_ID.matches(id) || id.contains("..") || TaskManager.tasks.any { it.sessionId == id }) { skipped++; continue }
            // Sessions from another device point at folders that don't exist here; only folders under
            // ~/projects are allowed (never arbitrary paths like shared_prefs).
            val m = meta[name]
            val requested = File(header.optString("cwd")).let { runCatching { it.canonicalFile }.getOrNull() }
            val cwd = when {
                requested != null && requested.isDirectory &&
                    (requested == projectsCanon || requested.path.startsWith(projectsCanon.path + File.separator)) -> requested
                else -> File(projectsCanon, File(header.optString("cwd")).name).let { runCatching { it.canonicalFile }.getOrNull() }
                    ?.takeIf { it.isDirectory && it.parentFile == projectsCanon } ?: projectsCanon
            }
            header.put("cwd", cwd.path)
            val safeName = name.takeIf { it.endsWith("_$id.jsonl") && !it.contains("..") && !it.startsWith(".") }
            val fileName = safeName ?: java.text.SimpleDateFormat("yyyy-MM-dd'T'HH-mm-ss-SSS'Z'", java.util.Locale.US)
                    .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date()) + "_$id.jsonl"
            val dest = File(sessionsCanon, dirFor(cwd.path) + "/" + fileName).canonicalFile
            require(dest.path.startsWith(sessionsCanon.path + File.separator)) { "Invalid session path" }
            dest.parentFile?.mkdirs()
            dest.writeText((listOf(header.toString()) + lines.drop(1)).joinToString("\n", postfix = "\n"))
            val title = m?.optString("title")?.takeIf { it.isNotBlank() } ?: titleOf(lines) ?: "Imported session"
            added += TaskManager.adopt(id, title, cwd).also { if (m?.optBoolean("archived") == true) TaskManager.setArchived(it, true) }
        }
        return Imported(added, skipped)
    }

    /** Reads at most [cap] bytes, throwing if the stream is larger. */
    private fun java.io.InputStream.readBounded(cap: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = read(buf); if (n < 0) break
            total += n
            if (total > cap) error("This file is too large to import")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /** Reads the current zip entry, charging it to the shared [remaining] budget and the per-entry [cap]. */
    private fun ZipInputStream.readEntry(cap: Long, remaining: LongArray): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = read(buf); if (n < 0) break
            total += n; remaining[0] -= n
            if (total > cap || remaining[0] < 0) error("This file is too large to import")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun titleOf(lines: List<String>): String? {
        for (l in lines) {
            val e = runCatching { JSONObject(l) }.getOrNull() ?: continue
            if (e.optString("type") == "session_info") e.optString("name").takeIf { it.isNotBlank() }?.let { return it }
            val msg = e.optJSONObject("message") ?: continue
            if (msg.optString("role") != "user") continue
            val c = msg.opt("content")
            val text = when (c) {
                is String -> c
                is JSONArray -> (0 until c.length()).mapNotNull { c.optJSONObject(it)?.optString("text") }.joinToString(" ")
                else -> ""
            }
            if (text.isNotBlank()) return text.lines().first().take(80)
        }
        return null
    }

    /**
     * Saturn's last text reply in a session, read from the end of its file (sessions can be
     * large; the last reply is near the end). Null if there's none or the file can't be read.
     */
    /** What a home card shows for a task that hasn't been opened yet. */
    class Summary(val lastReply: String?, val steps: Int, val at: Long, val workMs: Long,
                  val calls: List<Pair<String, org.json.JSONObject>>, val ended: String?)

    /**
     * [lastReply], plus how many steps (tool calls) the session ran, when it last changed, how long
     * Saturn spent working (each message you sent → the last thing Saturn did before the next), and
     * its tool calls (to tell what it made or changed).
     */
    fun summary(ctx: Context, sessionId: String): Summary? = runCatching {
        val f = sessionFile(ctx, sessionId) ?: return null
        var steps = 0; var workMs = 0L; var runStart: Long? = null; var lastTs: Long? = null; var ended: String? = null
        val calls = ArrayList<Pair<String, org.json.JSONObject>>()
        fun tsOf(o: org.json.JSONObject, m: org.json.JSONObject?): Long? =
            o.optString("timestamp").takeIf { it.isNotEmpty() }?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }
                ?: m?.optLong("timestamp")?.takeIf { it > 0 }
        f.bufferedReader().useLines { ls -> ls.forEach { line ->
            val tool = line.contains("\"role\":\"toolResult\"")
            if (tool) steps++
            if (!tool && !line.contains("\"role\":\"user\"") && !line.contains("\"role\":\"assistant\"")) return@forEach
            val o = runCatching { org.json.JSONObject(line) }.getOrNull() ?: return@forEach
            val m = o.optJSONObject("message") ?: return@forEach
            val ts = tsOf(o, m) ?: return@forEach
            when (m.optString("role")) {
                "user" -> { if (runStart != null && lastTs != null) workMs += (lastTs!! - runStart!!).coerceAtLeast(0); runStart = ts }
                "assistant" -> m.optJSONArray("content")?.also {
                    ended = when (m.optString("stopReason")) { "aborted" -> "stopped"; "error" -> "failed"; else -> "ok" }
                }?.let { c -> for (i in 0 until c.length()) {
                    val b = c.optJSONObject(i) ?: continue
                    if (b.optString("type") == "toolCall") calls += b.optString("name") to (b.optJSONObject("arguments") ?: org.json.JSONObject())
                } }
            }
            lastTs = ts
        } }
        if (runStart != null && lastTs != null) workMs += (lastTs!! - runStart!!).coerceAtLeast(0)
        Summary(lastReply(ctx, sessionId), steps, f.lastModified(), workMs, calls, ended)
    }.getOrNull()

    fun lastReply(ctx: Context, sessionId: String): String? = runCatching {
        val f = sessionFile(ctx, sessionId) ?: return null
        val tail = java.io.RandomAccessFile(f, "r").use { r ->
            val n = minOf(r.length(), 256L * 1024)
            r.seek(r.length() - n); ByteArray(n.toInt()).also { r.readFully(it) }
        }.toString(Charsets.UTF_8)
        tail.lines().asReversed().asSequence()
            .filter { it.contains("\"assistant\"") }
            .mapNotNull { runCatching { org.json.JSONObject(it) }.getOrNull()?.optJSONObject("message") }
            .filter { it.optString("role") == "assistant" }
            .map { m -> m.optJSONArray("content")?.let { c -> (0 until c.length()).mapNotNull { c.optJSONObject(it) }
                .filter { it.optString("type") == "text" }.joinToString("") { it.optString("text") } }.orEmpty() }
            .firstOrNull { it.isNotBlank() }
    }.getOrNull()
}
