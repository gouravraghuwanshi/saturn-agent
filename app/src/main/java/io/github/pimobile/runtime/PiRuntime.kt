package io.github.pimobile.runtime

import android.content.Context
import android.system.Os
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipInputStream

/**
 * The app's private Linux userland.
 *
 * Binaries live in the APK's native library dir (the only place a
 * targetSdk 29+ app may exec from) as lib*.so files. We expose them under
 * familiar names through symlinks in filesDir/usr/bin, so `bash`, `git`,
 * `node`... resolve on PATH exactly like on a normal Linux box.
 * The symlinks are rebuilt on every launch because the native lib dir
 * moves whenever the app is updated.
 */
class PiRuntime private constructor(private val ctx: Context) {

    companion object {
        /** Extra instructions for chats in everyday mode (the default): documents, research, writing, phone tasks. */
        val EVERYDAY_MODE = """## Mode: everyday
This chat is in Saturn's everyday mode. The user wants help with everyday work: documents, PDFs,
spreadsheets, slides, research, writing, planning, files and phone tasks. They are not necessarily a
programmer; treat it as a coding job only if they clearly ask for one.
- Deliver a finished, polished result, not a draft or a plan. Choose sensible defaults instead of asking,
  and mention the choices you made in one line.
- For PDFs, Word, Excel and PowerPoint files, read the matching skill (pdf, docx, xlsx, pptx) before you
  start and follow its setup line; for any attached file, the reading-files skill. Make files with proper
  libraries, never by hand-writing file formats. Install what's missing yourself; it only takes a moment.
- Look at a file you made before you say it's done (how many passes: see "How hard to work"). For a PDF, render the pages to images
  (pdftoppm -png -r 70 file.pdf ${'$'}TMPDIR/page; for a long one, the first page and a few key ones) and read
  them; for a web page, read it back. Fix what looks wrong (overlaps, cut-off text, empty pages, wrong
  numbers).
- Don't waste time (the user is on a phone): answer simple questions directly, without tools. Don't re-read a
  skill you already read in this chat, install everything you need in one command, and chain related shell
  steps into one call instead of many small ones.
- Questions that need current facts or several sources: use web_search and web_fetch and cite the URLs;
  for real research or comparisons, follow the research skill.
- Reply in plain, friendly language without jargon or code (unless they ask): what you made, where it is,
  and anything they should check.
"""

        /** Extra instructions for chats in coding mode. */
        val CODING_MODE = """## Mode: coding
This chat is in Saturn's coding mode: a software project. Work like a careful senior engineer.
- Gather context first: read AGENTS.md (or README) and the code you'll touch, and follow the project's
  existing style and structure. For a wide search across a codebase, use the subagent tool with the scout
  agent, so the details stay out of this conversation.
- For work with 3 or more steps, keep a todo_write list (the user sees it live): one step in_progress,
  each marked completed as soon as it's done.
- Keep changes focused on what was asked. Verify before you say it's done: run the project's tests, build,
  type-check or linter, read the errors and fix them. Never claim something works without checking it;
  if you couldn't check, say so.
- For bigger changes, the subagent tool's reviewer agent can review your diff before you finish.
- Look at git status before and after. Don't commit, push or delete work unless asked.
- When you learn something lasting about the project (how to build, test or run it, conventions, gotchas),
  add it to AGENTS.md in the project root so future chats know it.
- Be concise and technical: what changed, where (path:line) and why.
"""

        @Volatile private var instance: PiRuntime? = null
        fun get(ctx: Context): PiRuntime = instance ?: synchronized(this) {
            instance ?: PiRuntime(ctx.applicationContext).also { instance = it }
        }

        const val GENERAL = "general"

        /** command name -> packaged executable in the native lib dir */
        private val BIN = mapOf(
            "node" to "libx_node.so",
            "bash" to "libx_bash.so",
            "git" to "libx_git.so",
            "rg" to "libx_rg.so",
            "fd" to "libx_fd.so",
            "curl" to "libx_curl.so",
            "ssh" to "libx_ssh.so",
            "ssh-keygen" to "libx_ssh-keygen.so",
        )
        /** git helpers it execs from GIT_EXEC_PATH */
        private val GIT_CORE = mapOf(
            "git" to "libx_git.so",
            "git-upload-pack" to "libx_git.so",
            "git-receive-pack" to "libx_git.so",
            "git-upload-archive" to "libx_git.so",
            "git-remote-http" to "libx_git-remote-http.so",
            "git-remote-https" to "libx_git-remote-http.so",
        )
    }

    val nativeDir = File(ctx.applicationInfo.nativeLibraryDir)
    val usr = File(ctx.filesDir, "usr")
    val bin = File(usr, "bin")
    val gitCore = File(usr, "libexec/git-core")
    val home = File(ctx.filesDir, "home")
    val projects = File(home, "projects")
    /** Files Saturn makes for the user (documents, pages, images…); shown in the Artifacts screen. */
    val artifacts = File(home, "artifacts")
    /** Project name for a working directory: its top folder under ~/projects ("general" for the root). */
    fun projectName(cwd: File): String {
        val rel = runCatching { cwd.canonicalFile.relativeTo(projects.canonicalFile).path }.getOrNull()
        return when {
            rel == null || rel.startsWith("..") -> cwd.name
            rel.isEmpty() -> GENERAL
            else -> rel.substringBefore('/')
        }
    }

    /** Where a project's artifacts go. */
    fun artifactsFor(cwd: File) = File(artifacts, projectName(cwd))

    /** Interactive shell profile for the app's Terminal. */
    val bashrc = File(usr, "etc/saturn-bashrc")
    val tmp = File(ctx.cacheDir, "tmp")
    val piRoot = File(ctx.filesDir, "pi")
    val piCli get() = File(piRoot, "node_modules/@earendil-works/pi-coding-agent/dist/bundle/cli.js")
    /** Where `npm i -g` puts packages (npm's prefix is $PREFIX). */
    val globalModules get() = File(usr, "lib/node_modules")
    /** jq, fold, pdftotext and friendly python/apt messages (assets/saturn-tools.js). */
    private val toolsJs get() = File(usr, "lib/saturn-tools.js")
    /** npm packages on Android: musl builds, fallbacks, the npm wrapper (assets/saturn-compat.cjs). */
    private val compatJs get() = File(usr, "lib/saturn-compat.cjs")
    private val npmCli get() = File(piRoot, "node_modules/npm/bin/npm-cli.js")
    private val npxCli get() = File(piRoot, "node_modules/npm/bin/npx-cli.js")
    private val bashEnv = File(usr, "etc/pi-bash-env.sh")
    private val opensslConf = File(usr, "etc/openssl.cnf")
    private val certs = File(usr, "etc/tls/cert.pem")

    val node get() = File(nativeDir, "libx_node.so")

    /** Saturn's instructions for every chat, and the extra ones for each mode (written by [writeConfig]). */
    private val appendSystem get() = File(home, ".pi/agent/APPEND_SYSTEM.md")
    private fun modePrompt(coding: Boolean) = File(usr, "etc/saturn-mode-${if (coding) "coding" else "everyday"}.md")

    /** Saturn's built-in skills (assets/skills): `common` for every chat, `everyday` for everyday mode. */
    val skills get() = File(usr, "share/saturn-skills")

    /**
     * pi arguments for a chat in coding or everyday mode: Saturn's instructions plus the mode's, and the mode's
     * skills. Naming the instruction files replaces pi's own lookup, so both go in. The user's own skills
     * (~/.pi/agent/skills) still load as usual.
     */
    fun modeArgs(coding: Boolean): List<String> =
        listOf("--append-system-prompt", appendSystem.path, "--append-system-prompt", modePrompt(coding).path,
            "--skill", File(skills, "common").path) +
            // Helper agents in both modes (research runs them in parallel); the coding habits only in coding.
            // An installed package with its own subagent tool (e.g. pi-subagents) replaces ours.
            (if ("subagent" in takenTools()) emptyList() else listOf("-e", File(codingExt, "subagent/index.ts").path)) +
            (if (coding) listOf("-e", File(codingExt, "saturn-code.js").path)
            else listOf("--skill", File(skills, "everyday").path))

    /**
     * Saturn's built-in tools that an installed package also registers. pi refuses to start when two extensions
     * register the same tool name, so ours step aside (saturn-core/saturn-code read SATURN_SKIP_TOOLS) and the
     * package the user chose wins. Found by scanning the packages' code for the names; cached until they change.
     */
    fun takenTools(): Set<String> {
        val roots = packageRoots()
        val key = roots.joinToString("|") { "${it.path}:${it.lastModified()}:${File(it, "package.json").lastModified()}" }
        takenCache?.let { (k, v) -> if (k == key) return v }
        val re = Regex("""name\s*:\s*["'`](${BUILTIN_TOOLS.joinToString("|")})["'`]""")
        val found = mutableSetOf<String>()
        for (root in roots) {
            val files = if (root.isFile) sequenceOf(root) else root.walkTopDown().maxDepth(6)
                .onEnter { it.name != "node_modules" && !it.name.startsWith(".") || it == root }
                .filter { it.isFile && it.extension in setOf("js", "mjs", "cjs", "ts") && it.length() < 12_000_000 }
            for (f in files) runCatching { re.findAll(f.readText()).forEach { found += it.groupValues[1] } }
            if (found.size == BUILTIN_TOOLS.size) break
        }
        takenCache = key to found
        return found
    }
    @Volatile private var takenCache: Pair<String, Set<String>>? = null
    private val BUILTIN_TOOLS = listOf("memory", "search_chats", "web_search", "web_fetch", "subagent", "todo_write")
    private val BUILTIN_EXTENSIONS = setOf("pimobile-browser.js", "pimobile-app.js", "saturn-core.js")
    /**
     * The pi packages whose extensions pi actually loads (the entries in settings.json, minus ones switched off
     * with `"extensions": []`) and the user's own extension files. Folders left on disk by a removed package
     * don't count: they would make Saturn hide its own tools for nothing.
     */
    private fun packageRoots(): List<File> {
        val agent = File(home, ".pi/agent")
        val settings = File(agent, "settings.json")
        val arr = runCatching { JSONObject(settings.readText()).optJSONArray("packages") }.getOrNull() ?: JSONArray()
        val gitDirs by lazy { File(agent, "git").walkTopDown().maxDepth(4).filter { File(it, "package.json").isFile }.toList() }
        val pkgs = (0 until arr.length()).flatMap { i ->
            val e = arr.get(i)
            val src = when (e) { is String -> e; is JSONObject -> e.optString("source"); else -> "" }
            val off = (e as? JSONObject)?.optJSONArray("extensions")?.length() == 0
            if (src.isEmpty() || off) return@flatMap emptyList<File>()
            when {
                src.startsWith("npm:") -> {
                    val spec = src.removePrefix("npm:")
                    val name = spec.lastIndexOf('@').let { if (it > 0) spec.substring(0, it) else spec }
                    listOf(File(agent, "npm/node_modules/$name"))
                }
                src.startsWith("git:") || src.startsWith("https://") || src.startsWith("http://") || src.startsWith("ssh://") -> {
                    val repo = src.substringBefore('#').trimEnd('/').removeSuffix(".git").substringAfterLast('/').substringBeforeLast('@')
                    gitDirs.filter { it.name == repo }
                }
                else -> listOf(File(src.removePrefix("file:")).let { if (it.isAbsolute) it else File(agent, it.path) })
            }
        }
        val own = File(agent, "extensions").listFiles().orEmpty()
            .filter { it.name !in BUILTIN_EXTENSIONS && !it.name.endsWith(".off") }
        return (pkgs + own).filter { it.exists() }.distinct().sortedBy { it.path }
    }

    /** Coding mode's extensions (assets/pi-extensions/coding): task list, plan mode, checkpoints, subagents. */
    private val codingExt get() = File(usr, "share/saturn-ext/coding")

    /** Unpacks the built-in skills and coding extensions when the app was installed or updated since the last time. */
    private fun installSkills() {
        val stamp = ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime.toString()
        val mark = File(skills, ".installed")
        if (mark.exists() && mark.readText() == stamp) return
        skills.deleteRecursively()
        copyAssetDir("skills", skills)
        File(usr, "share/saturn-ext").deleteRecursively()
        copyAssetDir("pi-extensions", File(usr, "share/saturn-ext"))
        // Helpers the subagent tool can start (scout, planner, reviewer, worker); they use the chat's model.
        copyAssetDir("pi-agents", File(home, ".pi/agent/agents"))
        // The Office skills share one copy of their helper scripts.
        for (n in listOf("docx", "xlsx", "pptx")) {
            val link = File(skills, "everyday/$n/scripts/office")
            link.parentFile?.mkdirs(); link.delete()
            Os.symlink("../../_office", link.path)
        }
        mark.writeText(stamp)
    }

    /** Optional Alpine Linux (assets/saturn-linux.sh): downloaded on first use, run through proot. */
    val linuxRoot get() = File(ctx.filesDir, "linux/alpine")
    /** Commands for programs installed in it (apk/pip), last on PATH so Saturn's own tools win. */
    val linuxShims get() = File(usr, "linux-bin")

    private val prefs get() = ctx.getSharedPreferences("runtime", Context.MODE_PRIVATE)

    /**
     * "Run scripts directly": preload libpiexec.so so `./script.sh` and
     * `#!/usr/bin/env node` tools (npx, MCP servers) work although Android
     * forbids exec() of files in app storage. On by default; see piexec.c.
     */
    var runScripts: Boolean
        get() = prefs.getBoolean("run_scripts", true)
        set(v) { prefs.edit().putBoolean("run_scripts", v).apply() }

    @Volatile private var prepared = false

    /** Idempotent; safe to call from any thread before starting a session. */
    @Synchronized
    fun prepare(log: (String) -> Unit = {}) {
        if (prepared) return
        extractAsset("pi-bundle", piRoot, wipe = true, log)
        extractAsset("usr-data", usr, wipe = false, log)
        listOf(home, projects, artifacts, tmp, bin, gitCore, bashEnv.parentFile!!, globalModules).forEach { it.mkdirs() }
        link(bin, BIN)
        link(gitCore, GIT_CORE)
        // Libraries for Linux musl programs (run through libx_ldmusl.so by the exec shim).
        File(usr, "lib/musl").also { it.mkdirs() }.let { musl ->
            if (File(nativeDir, "libx_musl_gcc_s.so").exists()) link(musl, mapOf("libgcc_s.so.1" to "libx_musl_gcc_s.so"))
        }
        // Real npm/npx commands (npm's own #!/usr/bin/env node scripts), so
        // extensions can spawn e.g. `npx some-mcp-server`. Needs the exec shim.
        for ((name, script) in listOf("npm" to npmCli, "npx" to npxCli)) {
            File(bin, name).delete()
            if (runScripts) Os.symlink(script.path, File(bin, name).path)
        }
        writeConfig()
        writeShims()
        GhTool.fixGitConfig(home, File(bin, "gh"))
        // Artifacts are grouped by project; files from before that belong to "general".
        artifacts.listFiles()?.filter { it.isFile }?.forEach { f ->
            File(artifacts, GENERAL).mkdirs(); f.renameTo(File(artifacts, "$GENERAL/${f.name}"))
        }
        prepared = true
    }

    /** Environment for pi and every process it spawns. */
    fun env(): Map<String, String> = baseEnv() + mapOf("SATURN_SKIP_TOOLS" to takenTools().joinToString(",")) +
        (if (runScripts) mapOf("LD_PRELOAD" to File(nativeDir, "libpiexec.so").path) else emptyMap())

    private fun baseEnv(): Map<String, String> = mapOf(
        "PATH" to "${bin.path}:/system/bin:${linuxShims.path}",
        "LD_LIBRARY_PATH" to nativeDir.path,
        "HOME" to home.path,
        "TMPDIR" to tmp.path,
        "PREFIX" to usr.path,
        "SHELL" to File(bin, "bash").path,
        "LANG" to "en_US.UTF-8",
        "TERM" to "xterm-256color",
        "TERMINFO" to File(usr, "share/terminfo").path,
        "COLORTERM" to "truecolor",
        // TLS: Termux builds look under /data/data/com.termux; point them at our copies.
        "OPENSSL_CONF" to opensslConf.path,
        "SSL_CERT_FILE" to certs.path,
        "CURL_CA_BUNDLE" to certs.path,
        "GIT_SSL_CAINFO" to certs.path,
        // saturn-compat.cjs helps npm packages that expect desktop Linux (see that file).
        "NODE_OPTIONS" to "--use-bundled-ca --require ${compatJs.path}",
        // Compiling native modules isn't possible on the phone; this stand-in skips it so the install goes on.
        "NPM_CONFIG_NODE_GYP" to File(bin, "node-gyp").path,
        // git
        "GIT_EXEC_PATH" to gitCore.path,
        "GIT_TEMPLATE_DIR" to File(usr, "share/git-core/templates").path,
        "GIT_CONFIG_NOSYSTEM" to "1",
        // Non-interactive bash (pi's shell tool) sources this: npm/npx helpers.
        "BASH_ENV" to bashEnv.path,
        // Packages from `npm i -g` can be require()'d from any script, not just from their own folder.
        "NODE_PATH" to globalModules.path,
        "SATURN_NPM_CLI" to npmCli.path,
        "PI_SKIP_VERSION_CHECK" to "1",
        // npm is bundled with the app; its "new version available" notice is noise here.
        "NPM_CONFIG_UPDATE_NOTIFIER" to "false",
        "NPM_CONFIG_FUND" to "false",
        "SATURN_ARTIFACTS" to artifacts.path,
        // pi-mcp-adapter: never open MCP App pages (they'd pull you into the browser mid-task); tools still
        // return their results inline. Harmless without the adapter.
        "MCP_UI_VIEWER" to "none",
        // gh runs through the system loader, so it can't find itself: tell it (git credential helpers use this).
        "GH_PATH" to File(bin, "gh").path,
        // pi (and other CLIs) then use termux-clipboard-set/get and Termux-friendly TUI redraws;
        // those commands are the app's own shims below, not Termux:API.
        "TERMUX_VERSION" to "saturn",
        "BROWSER" to "xdg-open",
        // git over ssh (and anything else that runs ssh directly) uses Saturn's config too.
        "GIT_SSH_COMMAND" to "${File(bin, "ssh").path} -F ${File(home, ".ssh/config").path}",
    )

    private fun link(dir: File, entries: Map<String, String>) {
        for ((name, lib) in entries) {
            val path = File(dir, name)
            path.delete() // removes a stale symlink from a previous install
            Os.symlink(File(nativeDir, lib).path, path.path)
        }
    }

    /**
     * Links and clipboard for CLIs (pi's /login, /copy, `xdg-open url`): tiny
     * scripts that hand the request to the app over its token-protected local
     * bridge ($PIMOBILE_BROWSER_URL). Running them needs the exec shim.
     */
    private fun writeShims() {
        val post = { route: String -> "curl -fsS -X POST --data-binary @- \"${'$'}PIMOBILE_BROWSER_URL/app/$route\" >/dev/null" }
        val shims = mapOf(
            "xdg-open" to "printf '%s' \"${'$'}1\" | ${post("open")}",
            "termux-open-url" to "printf '%s' \"${'$'}1\" | ${post("open")}",
            "termux-clipboard-set" to "if [ ${'$'}# -gt 0 ]; then printf '%s' \"${'$'}*\"; else cat; fi | ${post("clipboard")}",
            "termux-clipboard-get" to "curl -fsS \"${'$'}PIMOBILE_BROWSER_URL/app/clipboard\"",
        )
        // Phone features (Termux:API-compatible names), handled by device/Device.kt.
        val device = io.github.pimobile.device.Device.COMMANDS.associateWith { name ->
            val stdin = when (name) { // read piped text when called without arguments
                "termux-tts-speak", "termux-toast" -> "if [ ${'$'}# -eq 0 ] && [ ! -t 0 ]; then set -- \"${'$'}(cat)\"; fi\n"
                "termux-share" -> "if [ ${'$'}# -eq 0 ] && [ ! -t 0 ]; then set -- --text \"${'$'}(cat)\"; fi\n"
                else -> ""
            }
            stdin + """
                |out=${'$'}(printf '%s\0' "${'$'}PWD" "${'$'}SATURN_ARTIFACTS" "${'$'}@" | curl -s --fail-with-body -X POST --data-binary @- "${'$'}PIMOBILE_BROWSER_URL/app/device/$name" 2>&1)
                |rc=${'$'}?
                |if [ ${'$'}rc -ne 0 ]; then printf '$name: %s\n' "${'$'}{out:-Saturn is not responding}" >&2; exit 1; fi
                |[ -n "${'$'}out" ] && printf '%s\n' "${'$'}out"
                |exit 0
                """.trimMargin()
        }
        val schedule = "saturn-schedule" to device.getValue("termux-torch").replace("/app/device/termux-torch", "/app/schedule").replace("termux-torch: ", "saturn-schedule: ")
        // Stand-ins for desktop tools the model reaches for (see assets/saturn-tools.js), and `pi` itself.
        toolsJs.parentFile?.mkdirs()
        ctx.assets.open("saturn-tools.js").use { i -> toolsJs.outputStream().use { i.copyTo(it) } }
        ctx.assets.open("saturn-compat.cjs").use { i -> compatJs.outputStream().use { i.copyTo(it) } }
        copyAssetDir("saturn-compat", File(usr, "lib/saturn-compat"))
        runCatching { installSkills() }
        // npm finds node-gyp through this script; unpacking the app's files drops its executable bit.
        File(piRoot, "node_modules/npm/bin/node-gyp-bin/node-gyp").setExecutable(true, false)
        val tools = listOf("jq", "fold", "pdftotext")
            .associateWith { "exec \"${File(bin, "node").path}\" \"${toolsJs.path}\" $it \"${'$'}@\"" } +
            ("pi" to "exec \"${File(bin, "node").path}\" \"${piCli.path}\" \"${'$'}@\"") +
            ("node-gyp" to "exec \"${File(bin, "node").path}\" \"${compatJs.path}\" node-gyp \"${'$'}@\"")
        // Saturn's native tool binary (native/saturn, Rust) answers most of these itself: phone commands go
        // straight to the bridge (no shell + curl per call) and jq/fold run without starting Node. The
        // scripts stay as the fallback for a build made without it.
        val saturn = File(nativeDir, "libx_saturn.so")
        val native = if (!saturn.exists()) emptySet() else shims.keys + device.keys + schedule.first +
            listOf("jq", "fold")
        for ((name, body) in shims + device + schedule + tools) {
            val f = File(bin, name)
            f.delete()
            if (name in native) { Os.symlink(saturn.path, f.path); continue }
            f.writeText("#!/system/bin/sh\n[ -n \"${'$'}PIMOBILE_BROWSER_URL\" ] || { echo \"$name: not running inside Saturn\" >&2; exit 1; }\n$body\n")
            f.setExecutable(true, false)
        }
        // saturn-fetch: neofetch-style system info, shown when the app Terminal opens.
        val piVersion = runCatching {
            Regex("\"version\"\\s*:\\s*\"([^\"]+)\"").find(File(piCli.parentFile!!.parentFile!!.parentFile!!, "package.json").readText())?.groupValues?.get(1)
        }.getOrNull() ?: "?"
        val fetchScript = File(usr, "lib/saturn-fetch.bash")
        File(usr, "lib/.saturn-node-version").delete()   // node may have changed with this install
        fetchScript.writeText(ctx.assets.open("saturn-fetch.bash").bufferedReader().readText()
            .replace("@VERSION@", io.github.pimobile.BuildConfig.VERSION_NAME).replace("@PI@", piVersion))
        File(bin, "saturn-fetch").apply {
            delete()
            writeText("#!/system/bin/sh\nexec \"${File(bin, "bash").path}\" \"${fetchScript.path}\" \"${'$'}@\"\n")
            setExecutable(true, false)
        }
        // Linux programs (Alpine through proot): `linux`, and apk/apt/pkg/python/pip, which set it up on first use.
        val linux = File(bin, "linux")
        linux.delete()
        linux.writeText(ctx.assets.open("saturn-linux.sh").bufferedReader().readText()
            .replace("@NATIVE@", nativeDir.path).replace("@ROOT@", linuxRoot.path).replace("@SHIMS@", linuxShims.path)
            .replace("@SELF@", linux.path).replace("@BIN@", bin.path).replace("@HOME@", home.path))
        linux.setExecutable(true, false)
        for (name in listOf("apk", "apt", "apt-get", "pkg", "python", "python3", "pip", "pip3")) {
            File(bin, name).delete(); Os.symlink(linux.path, File(bin, name).path)
        }
        // gh: downloaded on first use (see GhTool), run through the system loader.
        File(bin, "gh").apply {
            delete()
            writeText("""
                |#!/system/bin/sh
                |if [ ! -f "${File(GhTool.file(ctx).parentFile, ".verified").path}" ]; then
                |  [ -n "${'$'}PIMOBILE_BROWSER_URL" ] || { echo "gh: not downloaded yet. Sign in to GitHub in Saturn's Settings, or run gh from a Saturn task." >&2; exit 1; }
                |  echo "gh: downloading the GitHub CLI (first use, about 14 MB)..." >&2
                |  out=${'$'}(curl -s --fail-with-body -X POST "${'$'}PIMOBILE_BROWSER_URL/app/gh-install" 2>&1) || { echo "gh: ${'$'}{out:-Saturn is not responding}" >&2; exit 1; }
                |fi
                |exec ${GhTool.LINKER} "${GhTool.file(ctx).path}" "${'$'}@"
                |""".trimMargin())
            setExecutable(true, false)
        }
    }

    /** Copies an assets folder (and its subfolders) to [dest]. */
    private fun copyAssetDir(path: String, dest: File) {
        dest.mkdirs()
        for (n in ctx.assets.list(path).orEmpty()) {
            val child = "$path/$n"
            if (ctx.assets.list(child).orEmpty().isNotEmpty()) copyAssetDir(child, File(dest, n))
            else ctx.assets.open(child).use { i -> File(dest, n).outputStream().use { i.copyTo(it) } }
        }
    }

    private fun writeConfig() {
        if (!opensslConf.exists()) opensslConf.writeText("")
        bashEnv.writeText(
            """
            # Generated by the app. Sourced by non-interactive bash via BASH_ENV.
            # Android forbids exec() of files in app storage, so JS CLIs are run through node.
            npm() { node "${npmCli.path}" "${'$'}@"; }
            npx() { node "${npxCli.path}" "${'$'}@"; }
            # Android has no home directory for app users, so ssh's "~" is wrong: always use Saturn's config.
            ssh() { command ssh -F "${'$'}HOME/.ssh/config" "${'$'}@"; }
            # gh is a small script around the downloaded binary; run it through sh so it works without the exec shim too.
            gh() { /system/bin/sh "${File(bin, "gh").path}" "${'$'}@"; }
            """.trimIndent() + "\n"
        )
        // Tell pi how to run npm for `pi install npm:...`.
        val settingsFile = File(home, ".pi/agent/settings.json")
        settingsFile.parentFile?.mkdirs()
        val settings = runCatching { JSONObject(settingsFile.readText()) }.getOrElse { JSONObject() }
        settings.put("npmCommand", JSONArray(listOf(File(bin, "node").path, compatJs.path, "npm")))
        settingsFile.writeText(settings.toString(2))
        // Built-in extensions shipped with the app (refreshed on every start).
        val ext = File(home, ".pi/agent/extensions").apply { mkdirs() }
        for (name in listOf("pimobile-browser.js", "pimobile-app.js", "saturn-core.js")) {
            ctx.assets.open(name).use { i -> File(ext, name).outputStream().use { i.copyTo(it) } }
        }
        modePrompt(false).writeText(EVERYDAY_MODE)
        modePrompt(true).writeText(CODING_MODE)
        // The app is called Saturn; pi stays unmodified and just learns its name here.
        File(home, ".pi/agent/APPEND_SYSTEM.md").writeText(
            """
            |You are running inside Saturn Agent, an Android app. In this app you are called Saturn;
            |introduce yourself as Saturn if asked. The user works on a phone: keep answers concise.
            |Each tool call costs the user time and money: don't repeat a call whose result you already have
            |(reuse it), and run independent calls together rather than one after another.
            |
            |## Artifacts
            |When the user asks you to make something for them to keep, view or share — a document,
            |report, note, web page, chart, image, spreadsheet, slide deck, script, data file — save it in
            |the current project's artifacts folder: the path in ${'$'}SATURN_ARTIFACTS, also given in the
            |<saturn-artifacts> section. Files there appear in the app's Artifacts screen, marked with
            |this project, where the user can open, preview and share them.
            |- Use clear, descriptive file names with the right extension (e.g. trip-plan.md, budget.csv).
            |- For anything visual or interactive, prefer one self-contained .html file (inline CSS/JS;
            |  it is previewed in an Android WebView, so make it look good on a phone screen).
            |- Use a subfolder for a multi-file artifact. Do not put project source code here — code
            |  belongs in the task's working directory.
            |- Check anything visual before you say it's done: open it in your browser
            |  (browser_navigate to file://<full path>), take a browser_screenshot and look at it. Fix what's wrong
            |  (cut-off or overlapping text, empty areas, broken layout, unreadable colours) and look again. Images:
            |  read them. PDFs: render pages to images (see the mode notes). One careful pass is usually enough.
            |- After saving, tell the user the file name and that it is in Artifacts (the chat shows a card for it).
            |
            |## Environment
            |A Linux-like userland on Android: bash, node, npm/npx, git, curl, ripgrep (rg: filter files with
            |--glob, not grep's --include), plus small built-ins: jq (common filters), fold, and
            |`pdftotext file.pdf [out.txt|-]` to read PDFs. `npm i -g <pkg>` installs CLIs on PATH, and globally
            |installed packages can be require()'d from any script.
            |Linux packages: Saturn has Alpine Linux on demand (downloaded on first use, ~4 MB). `apk add <pkg>`
            |installs anything Alpine has (gcc/build-base, ffmpeg, imagemagick, sqlite, go, rust…); apt/apt-get/pkg
            |are translated to apk. python3 and pip work (Python installs itself on first use; `pip install` works
            |system-wide, no venv needed). Installed programs get commands of the same name on PATH; `linux <cmd>`
            |runs anything inside Alpine and `linux` opens a shell there. These run through proot: fine for normal
            |work, slower for very syscall-heavy jobs. Inside Alpine, ~ and the projects are at the same paths.
            |There is no sudo (none needed: installs already work).
            |Paths: there is no /tmp (use ${'$'}TMPDIR), no /home/user (use ${'$'}HOME or ~), and /, /etc, /usr, /bin are
            |read-only (Saturn's userland is in ${'$'}PREFIX, already on PATH). Write files in the task's folder,
            |${'$'}HOME or ${'$'}TMPDIR. Call tools by name (node, bash, git), not by /usr/bin/… paths.
            |
            |## Attachments
            |Files the user attaches are saved in ~/uploads; their message ends with lines like
            |"[Attached file: /path]" or "[Attached image: /path]" (images are also shown to you directly).
            |Open them with your tools (read, bash) as needed.
            |
            |## Phone features
            |You can use the phone itself through Termux:API-compatible commands (run them with bash):
            |termux-torch on|off · termux-battery-status · termux-vibrate [-d ms] · termux-volume [stream vol]
            |· termux-tts-speak <text> · termux-notification -t <title> -c <text> [--id id] · termux-toast <text>
            |· termux-location [-p gps|network] [-r once|last] · termux-camera-info · termux-camera-photo [-c 0|1] [file.jpg]
            |· termux-microphone-record [-f file.m4a] [-l seconds] · termux-sensor -l | -s <name> [-n count]
            |· termux-contact-list · termux-wifi-connectioninfo · termux-clipboard-get / -set
            |· termux-share <file> · termux-open <file|url> (opens it in the right app) · termux-open-url <url>
            |· termux-telephony-call <number> · termux-sms-send -n <number> <text>
            |· saturn-apps [name] (apps on this phone) · saturn-open-app <name|package> · saturn-install <file.apk>
            |· termux-wallpaper -f <image> [-l lock screen] · termux-brightness <0-255|auto> · termux-download [-t title] <url>
            |· termux-media-scan <file> (show new photos/music in Gallery) · termux-media-player play <file>|pause|resume|stop|info
            |· termux-setup-storage: links the phone's folders into ~/storage (shared, downloads, dcim, pictures, music,
            |  movies, documents) once the user allows "All files access". Run it first when asked to work with the
            |  phone's own files; if it says the user must allow it, tell them and stop.
            |saturn-install, termux-brightness and termux-setup-storage open an Android screen where the user confirms;
            |say so instead of retrying in a loop.
            |Photos and recordings without a file name are saved to the artifacts folder; the path is printed.
            |To silence the phone use `termux-volume ring 0` (and notification 0); to unmute set them back up (e.g. 10).
            |Unmuting needs the user's "Do Not Disturb access" (Settings → Permissions); when scheduling an unmute,
            |test it right away (or check with the user) so it doesn't fail silently later.
            |termux-telephony-call and termux-sms-send only open the dialer / messaging app filled in — the user
            |presses call or send themselves; say so. Use these only when the user's request needs them. The first
            |use of the camera, microphone, location or contacts shows an Android permission prompt to the user.
            |
            |## Scheduling (timers, reminders, cron)
            |To do something later or repeatedly, use `saturn-schedule` — it sets an Android alarm that runs even
            |when Saturn is closed. Never use `sleep` or background loops for this.
            |  saturn-schedule in 10m -- termux-torch off
            |  saturn-schedule at 07:30 -- termux-notification -t "Wake up" -c "Morning!"
            |  saturn-schedule cron "0 9 * * 1-5" --prompt "Summarise today's top tech news into an artifact"
            |  saturn-schedule list · saturn-schedule rm <id> · saturn-schedule log <id>
            |`-- <command>` runs a shell command (in the current directory); `--prompt "…"` starts a new Saturn
            |task with that prompt. Times are the phone's local time. Tell the user what you scheduled and when.
            |
            |## GitHub
            |`gh` (GitHub's CLI) is available (the first run downloads it, about 14 MB). If the user signed in (Settings → GitHub; check with `gh auth status`),
            |you can clone, commit, push, and open pull requests and issues (`gh repo clone`, `git push`, `gh pr create`).
            |git is already set up to push with that account. Never print tokens.
            |
            |## The user's computers
            |Computers the user added in Settings → Your computers are ssh hosts in ~/.ssh/config (see its Host lines).
            |Run commands on one with `ssh <name> '<command>'` (non-interactive, no tty; quote carefully). Work in
            |the project folder the user names; ask before deleting or overwriting anything there. If ssh fails,
            |tell the user what the error says (the computer may be off, asleep, or on another network).
            |
            |## Using other apps
            |If an MCP server named "phone" is connected (the separate Phone Control app), its phone_* tools
            |let you read the screen and tap/type in other apps. Use them only when the user asks you to do
            |something in another app; follow that server's instructions and respect every refusal.
            |""".trimMargin()
        )
        bashrc.parentFile?.mkdirs()
        bashrc.writeText(
            """
            |[ -f "${'$'}BASH_ENV" ] && . "${'$'}BASH_ENV"
            |cd ~
            |PS1='\[\e[38;2;242;179;91m\]saturn\[\e[0m\] \[\e[38;2;111;183;204m\]\w\[\e[0m\] \$ '
            |alias ls='ls --color=auto' ll='ls -la'
            |command -v neofetch >/dev/null || alias neofetch=saturn-fetch
            |command -v fastfetch >/dev/null || alias fastfetch=saturn-fetch
            |saturn-fetch
            |printf '\e[2m %-18s%s\n' "npm i -g <pkg>" "node tools" "apk add <pkg>" "Linux programs (Alpine)" \
            |  "pip install <pkg>" "Python packages" "linux" "open an Alpine shell" "saturn-fetch" "show this again"
            |printf '\e[0m'
            |""".trimMargin() + "\n"
        )
    }

    /** Extracts assets/<name>.zip into [dest] when assets/<name>.version changes. */
    private fun extractAsset(name: String, dest: File, wipe: Boolean, log: (String) -> Unit) {
        val want = ctx.assets.open("$name.version").bufferedReader().readText().trim()
        val stamp = File(dest, ".$name.version")
        if (stamp.exists() && stamp.readText().trim() == want) return
        log("Installing $name $want…")
        if (wipe) dest.deleteRecursively()
        dest.mkdirs()
        val root = dest.canonicalPath + File.separator
        var count = 0
        ZipInputStream(ctx.assets.open("$name.zip").buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val out = File(dest, e.name)
                require(out.canonicalPath.startsWith(root)) { "bad zip entry ${e.name}" }
                if (e.isDirectory) out.mkdirs() else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zip.copyTo(it) }
                    count++
                }
            }
        }
        stamp.writeText(want)
        log("Installed $name $want ($count files)")
    }
}
