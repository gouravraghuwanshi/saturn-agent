package io.github.pimobile.runtime

import io.github.pimobile.ui.Shortcuts
import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * Home-screen tasks: each task is its own pi session (own process while
 * active). Task metadata is persisted so cards survive an app restart and a
 * task can be resumed later with the same session id.
 */
object TaskManager {

    enum class Status { STARTING, RUNNING, NEEDS_INPUT, IDLE, STOPPED, FAILED }

    class Task(
        val id: String,
        var number: Int,
        var title: String,
        val cwd: File,
        /** Loaded from disk at startup: its history lives in pi's session file. */
        val restored: Boolean = false,
    ) {
        /** pi session this task is on; changes after /fork, /clone, /new, /resume. */
        @Volatile var sessionId: String = id
        @Volatile var status = Status.STOPPED
        /** Swiped away into the home screen's Archived section. */
        @Volatile var archived = false
        @Volatile var lastActivity: String = ""
        /** Last time you sent it something (or made it): Home lists the most recent first. 0 = not known yet. */
        @Volatile var activeAt: Long = 0
        internal var session: PiSession? = null
        /** Last time anything was sent to or heard from its pi. */
        @Volatile internal var lastUsed = System.currentTimeMillis()
        /** pi starts in a row that ended in a crash; at [MAX_AUTO_STARTS] only a message from you starts it again. */
        @Volatile internal var failedStarts = 0
        /** Its pi was ended for being idle (not stopped by the user): the status stays as it was. */
        @Volatile internal var sleeping = false
    }

    fun interface Listener {
        /** Called on the main thread. [record] is null for status-only changes. */
        fun onTaskEvent(task: Task, record: JSONObject?, log: String?)
    }

    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newCachedThreadPool()
    private val listeners = CopyOnWriteArrayList<Listener>()
    private val _tasks = mutableListOf<Task>()
    val tasks: List<Task> get() = synchronized(_tasks) { _tasks.toList() }

    /** Provider credentials etc. passed to every session (e.g. OPENROUTER_API_KEY). */
    @Volatile var sessionEnv: Map<String, String> = emptyMap()

    private val store get() = File(app.filesDir, "tasks.json")
    private val runtime get() = PiRuntime.get(app)

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        load()
        main.postDelayed(sweeper, 60_000L)
    }

    fun addListener(l: Listener) = listeners.add(l)
    fun removeListener(l: Listener) = listeners.remove(l)

    /** Other work that must survive the app going to the background (e.g. a /login waiting for its browser callback). */
    /** Background work that must keep the foreground service up (a /login or GitHub sign-in waiting on the browser). */
    private val holds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    val extraActive get() = holds.size
    /** Main thread. Keeps Saturn running while the user is away in the browser. */
    fun hold(key: String, on: Boolean) {
        if (on) holds.add(key) else holds.remove(key)
        PiService.sync(app, activeCount)
    }

    val activeCount get() = tasks.count { it.status in setOf(Status.STARTING, Status.RUNNING, Status.NEEDS_INPUT) } + extraActive

    /** Home-screen input: every new instruction becomes a new task. */
    fun createTask(prompt: String, cwd: File = runtime.projects, images: JSONArray? = null, spareKey: String? = null,
                   beforeStart: (Task) -> Unit = {}): Task {
        val reuse = takeSpare(cwd, spareKey)
        val title = (prompt.lineSequence().firstOrNull { it.isNotBlank() && !it.startsWith("[Attached image:") && !it.startsWith("[Attached file:") } ?: "Attachment").take(80)
        val task = synchronized(_tasks) {
            val number = (_tasks.maxOfOrNull { it.number } ?: 0) + 1
            // Busy from now on, even while the spare finishes starting (see [awaiting]).
            (reuse?.task?.also { it.number = number; it.title = title; awaiting.add(it.id); it.status = Status.STARTING }
                ?: Task(id = "task-" + UUID.randomUUID().toString().take(8), number = number, title = title, cwd = cwd)
                    .also { it.sessionId = UUID.randomUUID().toString() })
                .also { it.activeAt = System.currentTimeMillis(); _tasks.add(0, it) }
        }
        beforeStart(task)
        save()
        if (reuse != null) io.execute {
            // Still starting: wait for it (that's still sooner than starting another), then tell the chat it's up.
            reuse.ready.await(60, java.util.concurrent.TimeUnit.SECONDS)
            if (task.session?.isAlive == true) emit(task, JSONObject().put("type", SESSION_STARTED), null)
            send(task, prompt, images)
        } else send(task, prompt, images)
        return task
    }

    /** You just sent this chat something: it moves to the top of Home. */
    fun touch(task: Task) { task.activeAt = System.currentTimeMillis(); io.execute { save() } }

    /** A restored chat's last activity, learned from its session file (once, for chats saved before activeAt). */
    fun learnActive(task: Task, at: Long) { if (task.activeAt == 0L && at > 0) { task.activeAt = at; io.execute { save() } } }

    /** Continue a task's conversation; starts/resumes its process if needed. */
    fun send(task: Task, text: String, images: JSONArray? = null) {
        if (task.archived) { task.archived = false; save() } // continuing it brings it back
        task.lastUsed = System.currentTimeMillis()
        io.execute {
            task.failedStarts = 0   // you asked: try again, whatever happened before
            val running = task.status == Status.RUNNING
            // From sending until the run starts the chat counts as busy ("starting"), so Home's card and the
            // chat don't flash idle in between (pi up, model not answered yet).
            if (!running && task.status != Status.NEEDS_INPUT) { awaiting.add(task.id); setStatus(task, Status.STARTING); expireAwaiting(task) }
            ensureSession(task)
            val cmd = JSONObject().put("type", "prompt").put("message", text)
            if (images != null && images.length() > 0) cmd.put("images", images)
            // While a run is active pi requires a queueing mode; steer = after current step.
            if (running) cmd.put("streamingBehavior", "steer")
            task.session?.send(cmd)
        }
    }

    /** pi is up for this task (a command to it won't start it). */
    fun isLive(task: Task) = task.session?.isAlive == true

    /**
     * Commands run, in order and waited for, right after a task's pi starts and before anything else is
     * sent to it (the chat's or project's model and thinking level). Failures are ignored.
     */
    @Volatile var startupCommands: ((Task) -> List<JSONObject>)? = null
    /** Extra pi arguments for a chat (its mode's instructions and skills), read each time its pi starts. */
    @Volatile var startupArgs: ((Task) -> List<String>)? = null

    // ------------------------------------------------ idle chats give their memory back

    /** An idle chat's pi (a Node process, ~100 MB) is ended after this long; its next message starts it again. */
    private const val IDLE_MS = 4 * 60_000L
    /** At most this many idle chats keep their pi running (most recently used first). */
    private const val MAX_WARM = 2

    /** The chat on screen keeps its pi, however long it's idle. Set by the UI. */
    @Volatile var onScreen: (Task) -> Boolean = { false }

    private val sweeper = object : Runnable {
        override fun run() { sweep(); main.postDelayed(this, 60_000L) }
    }

    private fun sweep() {
        val now = System.currentTimeMillis()
        val idle = tasks.filter { it.session?.isAlive == true && it.status == Status.IDLE && !onScreen(it) }
            .sortedByDescending { it.lastUsed }
        idle.forEachIndexed { i, t -> if (i >= MAX_WARM || now - t.lastUsed > IDLE_MS) sleep(t) }
    }

    /** Ends an idle chat's pi quietly: nothing on screen changes, and the next message (or opening it) restarts it. */
    private fun sleep(task: Task) = io.execute {
        val s = task.session ?: return@execute
        if (task.status != Status.IDLE || onScreen(task)) return@execute
        task.sleeping = true
        if (task.session === s) task.session = null
        s.stop()
        emit(task, null, "pi ended to save memory (idle); it restarts with the next message")
    }

    fun command(task: Task, cmd: JSONObject) = io.execute {
        ensureSession(task)
        task.session?.send(cmd)
    }

    /**
     * Stop button. Queued steer/follow-up messages are dropped first (pi's
     * abort would otherwise carry on with them). If the run hasn't ended a few
     * seconds later — e.g. a shell command that ignores the signal — pi and
     * everything it started are killed; the conversation is in the session
     * file and the next message picks it up.
     */
    fun abort(task: Task) {
        val s = task.session ?: return
        s.send(JSONObject().put("type", "clear_queue").put("id", "stop-q"))
        s.send(JSONObject().put("type", "abort").put("id", "stop-a"))
        main.postDelayed({
            if (task.session === s && task.status in setOf(Status.RUNNING, Status.NEEDS_INPUT, Status.STARTING)) io.execute {
                s.kill()
                if (task.session === s) task.session = null
                setStatus(task, Status.IDLE)
                emit(task, JSONObject().put("type", FORCE_STOPPED), null)
            }
        }, 5000)
    }

    /** Synthetic record: the Stop button had to kill the run. */
    const val FORCE_STOPPED = "app_force_stopped"

    private val waiters = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.CompletableFuture<JSONObject>>()
    private var requestIds = 0

    /** Sends a command and waits for its response (off the main thread). Throws on failure. */
    private fun request(task: Task, cmd: JSONObject, timeoutSec: Long = 30): JSONObject {
        val id = "br-${requestIds++}"
        val f = java.util.concurrent.CompletableFuture<JSONObject>()
        waiters[id] = f
        try {
            task.session?.send(cmd.put("id", id)) ?: error("Saturn isn't running for this task")
            val r = f.get(timeoutSec, java.util.concurrent.TimeUnit.SECONDS)
            if (!r.optBoolean("success")) error(r.optString("error").ifBlank { "${cmd.optString("type")} failed" })
            return r.optJSONObject("data") ?: JSONObject()
        } finally { waiters.remove(id) }
    }

    /**
     * Branches a task into a new task card, leaving the original as it was.
     * [userIndex] = branch before that user message (pi's fork; its text comes
     * back to edit); null = copy the whole conversation (pi's clone).
     * Done in the task's own pi process: fork/clone moves it to the new
     * session, then it switches straight back to the original.
     */
    fun branch(task: Task, userIndex: Int?, userText: String?, done: (Task?, String?, String?) -> Unit) = io.execute {
        try {
            if (task.status == Status.RUNNING || task.status == Status.NEEDS_INPUT) error("Wait until Saturn finishes (or stop it), then branch.")
            ensureSession(task)
            val original = request(task, JSONObject().put("type", "get_state")).optString("sessionFile")
            if (original.isBlank()) error("This task has no saved conversation yet")
            var text: String? = null
            if (userIndex != null) {
                val msgs = request(task, JSONObject().put("type", "get_fork_messages")).optJSONArray("messages") ?: JSONArray()
                val list = (0 until msgs.length()).map { msgs.getJSONObject(it) }
                val want = userText?.trim()?.take(60).orEmpty()
                val pick = list.getOrNull(userIndex)?.takeIf { want.isEmpty() || it.optString("text").trim().startsWith(want) }
                    ?: list.lastOrNull { it.optString("text").trim().startsWith(want) }
                    ?: error("Couldn't find that message in the conversation")
                val r = request(task, JSONObject().put("type", "fork").put("entryId", pick.optString("entryId")))
                if (r.optBoolean("cancelled")) error("An extension cancelled the branch")
                text = r.optString("text").ifBlank { null }
            } else {
                val r = request(task, JSONObject().put("type", "clone"))
                if (r.optBoolean("cancelled")) error("An extension cancelled the branch")
            }
            val newId = request(task, JSONObject().put("type", "get_state")).optString("sessionId")
            request(task, JSONObject().put("type", "switch_session").put("sessionPath", original))
            if (newId.isBlank() || newId == task.sessionId) error("pi didn't create a new session")
            val t = adopt(newId, "⑂ " + task.title.removePrefix("⑂ "), task.cwd)
            main.post { done(t, text, null) }
        } catch (e: Exception) {
            main.post { done(null, null, e.message ?: e.toString()) }
        }
    }

    /** Answers a dialog `extension_ui_request` (select/confirm/input/editor). */
    fun answer(task: Task, requestId: String, response: JSONObject) {
        task.session?.send(response.put("type", "extension_ui_response").put("id", requestId))
        if (task.status == Status.NEEDS_INPUT) setStatus(task, Status.RUNNING)
    }

    private val DIALOG_METHODS = setOf("select", "confirm", "input", "editor")

    /** Environment for a task's pi process (RPC or TUI): credentials + app integration. */
    fun envFor(task: Task): Map<String, String> = sessionEnv + mapOf(
        "PIMOBILE_TASK_ID" to task.id,
        "SATURN_PROJECT" to runtime.projectName(task.cwd),
        "SATURN_ARTIFACTS" to runtime.artifactsFor(task.cwd).apply { mkdirs() }.path,
    )

    private const val MAX_AUTO_STARTS = 3

    /** Synthetic record emitted after a task's pi process is up. */
    const val SESSION_STARTED = "app_session_started"

    /** pi moved the task to another session (fork/clone/new/resume): restart on that one. */
    fun setSessionId(task: Task, id: String) {
        if (id.isBlank() || id == task.sessionId) return
        task.sessionId = id
        save()
    }

    /** Opens an existing pi session (from /resume) as a new task card. */
    fun adopt(sessionId: String, title: String, cwd: File): Task {
        val task = synchronized(_tasks) {
            Task("task-" + UUID.randomUUID().toString().take(8), (_tasks.maxOfOrNull { it.number } ?: 0) + 1,
                title.take(80), cwd, restored = true).also { it.sessionId = sessionId; it.activeAt = System.currentTimeMillis(); _tasks.add(0, it) }
        }
        save()
        emit(task, null, null)
        return task
    }

    fun setArchived(task: Task, archived: Boolean) {
        task.archived = archived
        save()
        emit(task, null, null)
    }

    fun rename(task: Task, title: String) {
        task.title = title
        save()
        emit(task, null, null)
    }

    /**
     * Hands the session to the real pi TUI: ends the RPC process (pi saves the
     * session as it goes), so only one pi process ever touches a session file.
     * Blocking; call off the main thread. The next send() restarts RPC mode.
     */
    fun releaseForTerminal(task: Task) {
        task.session?.stop()
        task.session = null
        setStatus(task, Status.STOPPED)
    }

    /**
     * After installing/removing packages: end idle task processes so they
     * reload resources on their next message. Running tasks are left alone.
     */
    fun restartIdle() {
        dropSpare()
        tasks.filter { it.status == Status.IDLE && it.session != null }.forEach { t ->
            io.execute { t.session?.stop(); t.session = null; setStatus(t, Status.STOPPED) }
        }
    }

    // ------------------------------------------------ a pi started ahead for the next new chat

    /**
     * Starting pi (node, extensions, skills) takes seconds on a phone. When you tap Home's message box, a pi for
     * the chat you're about to make starts in the background; sending adopts it instead of starting a new one.
     * [key] says what it was set up for (mode, model…): a spare started for something else is not used.
     */
    private class Spare(val task: Task, val key: String, val ready: java.util.concurrent.CountDownLatch)
    @Volatile private var spare: Spare? = null
    private const val SPARE_MS = 3 * 60_000L
    private val spareTimeout = Runnable { dropSpare() }
    /** The commands (skills, prompts, extension commands) a spare's pi offers, for Home's / menu: (key, data). */
    var onSpareCommands: ((String, JSONObject) -> Unit)? = null

    fun prepareSpare(cwd: File, key: String, setup: (Task) -> Unit = {}) {
        main.removeCallbacks(spareTimeout); main.postDelayed(spareTimeout, SPARE_MS)
        val s = spare
        if (s != null && s.key == key && s.task.cwd == cwd && (s.ready.count > 0 || s.task.session?.isAlive == true)) return
        dropSpare()
        val t = Task("task-" + UUID.randomUUID().toString().take(8), 0, "", cwd).apply { sessionId = UUID.randomUUID().toString() }
        val made = Spare(t, key, java.util.concurrent.CountDownLatch(1))
        setup(t)
        spare = made
        io.execute {
            try {
                ensureSession(t, quiet = true)
                runCatching { request(t, JSONObject().put("type", "get_commands"), 15) }
                    .onSuccess { data -> main.post { onSpareCommands?.invoke(key, data) } }
            } finally { made.ready.countDown() }
        }
    }

    fun dropSpare() {
        val s = spare ?: return
        spare = null
        io.execute { s.ready.await(60, java.util.concurrent.TimeUnit.SECONDS); s.task.session?.stop(); s.task.session = null }
    }

    /** The spare, if it suits a new chat in [cwd] set up as [key]; it's no longer spare. */
    private fun takeSpare(cwd: File, key: String?): Spare? {
        val s = spare ?: return null
        if (key == null || s.key != key || s.task.cwd != cwd) { dropSpare(); return null } // set up for something else
        spare = null
        main.removeCallbacks(spareTimeout)
        return s
    }

    /** Removes the card and ends the process. pi's session file is kept on disk. */
    fun delete(task: Task) = io.execute {
        task.session?.stop()
        task.session = null
        synchronized(_tasks) { _tasks.remove(task) }
        save()
        main.post { PiService.sync(app, activeCount) }
        emit(task, null, null)
    }

    /** Restarts an idle chat's pi with its current setup (e.g. after it moved mode): ends it now, the next message starts it. */
    fun reload(task: Task) = io.execute {
        val s = task.session ?: return@execute
        if (task.status != Status.IDLE) return@execute
        task.sleeping = true
        if (task.session === s) task.session = null
        s.stop()
    }

    /** Ends the process; the session stays on disk and can be resumed. */
    fun stop(task: Task) = io.execute {
        task.session?.stop()
        task.session = null
        setStatus(task, Status.STOPPED)
    }

    /**
     * Start pi for a chat you just opened, quietly: the status doesn't change, so the screen doesn't act as if a
     * run began (no "starting", no live Work card). A message sent meanwhile just waits its turn behind it.
     */
    /** After a fix (a broken extension turned off): chats that gave up starting may try again. */
    fun forgiveFailedStarts() = tasks.forEach { it.failedStarts = 0 }

    fun warm(task: Task) = io.execute {
        ensureSession(task, quiet = true)
        task.session?.send(JSONObject().put("type", "get_state"))
    }

    private fun ensureSession(task: Task, quiet: Boolean = false) {
        if (task.session?.isAlive == true) return
        // A chat whose pi keeps crashing on start isn't restarted by background requests forever.
        if (task.failedStarts >= MAX_AUTO_STARTS) return
        task.sleeping = false
        task.lastUsed = System.currentTimeMillis()
        if (!quiet) setStatus(task, Status.STARTING)
        val session = PiSession(runtime, task.sessionId, task.cwd, object : PiSession.Listener {
            override fun onRecord(record: JSONObject) = handle(task, record)
            override fun onLog(line: String) {
                // pi's stderr: also to logcat (stays on the device), so a failed start can be diagnosed with adb.
                android.util.Log.w("SaturnPi", "${task.id}: ${line.take(2000)}")
                emit(task, null, line)
            }
            override fun onExit(code: Int) {
                if (code != 0 && !task.sleeping && task.status != Status.STOPPED) {
                    task.failedStarts++
                    if (task.failedStarts == MAX_AUTO_STARTS)
                        emit(task, null, "Saturn stopped retrying after $MAX_AUTO_STARTS failed starts. Send a message to try again.")
                }
                if (task.session?.isAlive != true && !task.sleeping) {
                    setStatus(task, if (code == 0 || task.status == Status.STOPPED) Status.STOPPED else Status.FAILED)
                }
                emit(task, null, "Saturn exited ($code)")
            }
        })
        task.session = session
        try {
            session.start(envFor(task), startupArgs?.invoke(task) ?: emptyList())
            startupCommands?.invoke(task)?.forEach { c -> runCatching { request(task, c, timeoutSec = 15) } }
            if ((!quiet || task.status == Status.STARTING || task.status == Status.FAILED) && task.id !in awaiting) setStatus(task, Status.IDLE)
            migrateSessionId(task)
            emit(task, JSONObject().put("type", SESSION_STARTED), null)
        } catch (e: Exception) {
            setStatus(task, Status.FAILED)
            emit(task, null, "start failed: $e")
        }
    }

    private val UUID_RE = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

    /**
     * Tasks from before 0.2.1 used "task-xxxxxxxx" as pi's session id. Some
     * providers send it on (ChatGPT's backend puts it in a session-id header
     * and rejects anything that isn't a UUID), so move such a task onto a
     * copy of its conversation under a proper UUID (pi's own clone).
     */
    private fun migrateSessionId(task: Task) {
        if (UUID_RE.matches(task.sessionId)) return
        runCatching {
            val st = request(task, JSONObject().put("type", "get_state"))
            val current = st.optString("sessionId")
            if (UUID_RE.matches(current)) { setSessionId(task, current); return }
            // Empty session: just start a fresh one; otherwise copy the conversation.
            request(task, JSONObject().put("type", if (st.optInt("messageCount", 1) == 0) "new_session" else "clone"))
            val fresh = request(task, JSONObject().put("type", "get_state")).optString("sessionId")
            if (UUID_RE.matches(fresh)) setSessionId(task, fresh)
        }.onFailure { emit(task, null, "session id migration skipped: ${it.message}") }
    }

    private fun handle(task: Task, r: JSONObject) {
        task.lastUsed = System.currentTimeMillis()
        if (r.optString("type") == "response") waiters[r.optString("id")]?.let { it.complete(r); return }
        when (r.optString("type")) {
            "agent_start" -> { awaiting.remove(task.id); task.failedStarts = 0; setStatus(task, Status.RUNNING) }
            // A prompt pi turned down (or a command that never starts a run): not waiting any more.
            "response" -> if (r.optString("command") == "prompt" && !r.optBoolean("success", true)) settleAwaiting(task)
            "agent_settled" -> setStatus(task, Status.IDLE)
            // Only dialog methods block waiting for the user; the rest are fire-and-forget.
            "extension_ui_request" ->
                if (r.optString("method") in DIALOG_METHODS) setStatus(task, Status.NEEDS_INPUT)
            "tool_execution_start" -> task.lastActivity = "${r.optString("toolName")} ${summarize(r.optJSONObject("args"))}"
        }
        emit(task, r, null)
    }

    /** Chats whose message went out and whose run hasn't started yet. */
    private val awaiting = java.util.Collections.synchronizedSet(HashSet<String>())

    private fun settleAwaiting(task: Task) {
        if (awaiting.remove(task.id) && task.status == Status.STARTING) setStatus(task, if (task.session?.isAlive == true) Status.IDLE else Status.FAILED)
    }

    /** Never stuck "starting": if no run began within two minutes, back to idle. */
    private fun expireAwaiting(task: Task) = main.postDelayed({ io.execute { if (task.id in awaiting) settleAwaiting(task) } }, 120_000)

    private fun summarize(args: JSONObject?): String {
        args ?: return ""
        val v = listOf("path", "command", "url", "pattern").firstNotNullOfOrNull { args.optString(it).ifEmpty { null } }
        return (v ?: args.toString()).take(80)
    }

    private fun setStatus(task: Task, status: Status) {
        if (status != Status.STARTING) awaiting.remove(task.id)
        if (task.status == status) return
        task.status = status
        save()
        main.post { PiService.sync(app, activeCount); Shortcuts.refresh(app) }
        emit(task, null, null)
    }

    private fun emit(task: Task, record: JSONObject?, log: String?) {
        main.post { listeners.forEach { it.onTaskEvent(task, record, log) } }
    }

    private fun save() {
        val arr = JSONArray()
        tasks.forEach {
            arr.put(JSONObject().put("id", it.id).put("number", it.number).put("title", it.title)
                .put("cwd", it.cwd.path).put("status", it.status.name).put("sessionId", it.sessionId).put("archived", it.archived).put("activeAt", it.activeAt))
        }
        runCatching { store.writeText(arr.toString()) }
    }

    private fun load() {
        val arr = runCatching { JSONArray(store.readText()) }.getOrNull() ?: return
        synchronized(_tasks) {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                // Processes don't survive app death: a task that was active is now resumable.
                _tasks.add(Task(o.getString("id"), o.getInt("number"), o.getString("title"), File(o.getString("cwd")), restored = true)
                    .apply { sessionId = o.optString("sessionId").ifBlank { id }; archived = o.optBoolean("archived"); activeAt = o.optLong("activeAt") })
            }
        }
    }
}
