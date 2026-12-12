package io.github.pimobile.ui

import io.github.pimobile.ui.state.buzz

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.pimobile.runtime.TaskManager.Status
import io.github.pimobile.ui.components.PhIcon
import io.github.pimobile.ui.components.PhIcons
import io.github.pimobile.ui.components.StatusBadge
import io.github.pimobile.ui.components.SweepBar
import io.github.pimobile.ui.components.diffStats
import io.github.pimobile.ui.components.toolTarget
import io.github.pimobile.ui.state.Item
import io.github.pimobile.ui.state.TaskUi
import io.github.pimobile.ui.state.ToolState
import io.github.pimobile.ui.state.UiStore
import io.github.pimobile.ui.theme.Ph
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import java.io.File
import java.util.Locale
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.togetherWith

private val ACTIVE = setOf(Status.STARTING, Status.RUNNING, Status.NEEDS_INPUT)

/** pi built-ins that only make sense inside a task. */
private val TASK_ONLY = setOf("tree", "fork", "clone", "session", "name", "new", "compact", "copy", "export",
    "thinking", "stop", "quit", "import", "share", "scoped-models", "hotkeys", "trust", "bug")

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun HomeScreen(
    shared: SharedTransitionScope,
    visibility: AnimatedVisibilityScope,
    onStore: () -> Unit,
    onTerminal: () -> Unit,
    onArtifacts: () -> Unit,
    onUsage: () -> Unit,
    onOpen: (TaskUi) -> Unit,
) {
    val twoPane = LocalTwoPane.current
    val selected = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    val selecting = selected.isNotEmpty()
    androidx.activity.compose.BackHandler(enabled = selecting) { selected.clear() }
    fun toggle(t: TaskUi) { if (t.task.id in selected) selected.remove(t.task.id) else selected.add(t.task.id) }
    val ctxT = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun toast(msg: String) = android.widget.Toast.makeText(ctxT, msg, android.widget.Toast.LENGTH_SHORT).show()
    val exportTo = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val list = UiStore.tasks.filter { it.task.id in selected }.map { it.task }
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { io.github.pimobile.runtime.Transfer.export(ctxT, list, uri) } }
            r.onSuccess { n -> toast(if (n == 1) "Exported 1 task" else "Exported $n tasks"); selected.clear() }
                .onFailure { toast("Export failed: ${it.message}") }
        }
    }
    val importFrom = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { io.github.pimobile.runtime.Transfer.import(ctxT, uri) } }
            r.onSuccess { res ->
                res.added.forEach { UiStore.ui(it) }
                toast(buildString {
                    append(if (res.added.size == 1) "Imported 1 task" else "Imported ${res.added.size} tasks")
                    if (res.skipped > 0) append(" · ${res.skipped} already here or unreadable")
                })
            }.onFailure { toast("Import failed: ${it.message}") }
        }
    }
    var input by remember { mutableStateOf(TextFieldValue("")) }
    val attachments = remember { androidx.compose.runtime.mutableStateListOf<UiStore.Attachment>() }
    val homeFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    // Shared from another app: text into the box, files as attachments; the user reviews and sends.
    UiStore.share?.takeIf { it.taskId == null }?.let { sh -> LaunchedEffect(sh) {
        UiStore.share = null
        if (sh.text.isNotBlank()) input = input.text.let { cur ->
            val t = if (cur.isBlank()) sh.text else cur.trimEnd() + "\n" + sh.text
            TextFieldValue(t, androidx.compose.ui.text.TextRange(t.length)) }
        // Its own coroutine: clearing UiStore.share above ends this effect, which would cancel the copy.
        scope.launch { val got = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            sh.uris.mapNotNull { u -> runCatching { UiStore.attach(u) }
                .onFailure { e -> android.util.Log.w("SaturnDrop", "couldn't attach $u", e)
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        android.widget.Toast.makeText(UiStore.app, "Couldn't open ${u.lastPathSegment ?: "that file"}: ${e.message ?: e}", android.widget.Toast.LENGTH_LONG).show() } }
                .getOrNull() }
        }
        attachments.addAll(got) }
        runCatching { homeFocus.requestFocus() }
    } }
    if (UiStore.focusComposer) LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(350); UiStore.focusComposer = false
        runCatching { homeFocus.requestFocus(); keyboard?.show() }
    }
    WhatsNewPopup() // once after an update: this version's notes
    val projectDir = UiStore.currentProject
    val project = projectDir.path
    val isGeneral = projectDir.canonicalPath == UiStore.runtime.projects.canonicalPath
    val projectLabel = if (isGeneral) "General" else projectDir.name
    val projectTasks = UiStore.tasksShown(projectDir)
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    // Two pages under Saturn: tasks and routines. Swipe Saturn (or tap the dots) to switch; it remembers.
    var page by rememberSaveable { mutableStateOf(UiStore.homePage) }
    LaunchedEffect(page) { UiStore.homePage = page }
    var routineEdit by remember { mutableStateOf<io.github.pimobile.runtime.Scheduler.Job?>(null) }
    val showList = projectTasks.isNotEmpty() || page == 1
    var showArchived by rememberSaveable { mutableStateOf(false) }
    // Work going on in other projects stays visible from here.
    val elsewhere = UiStore.tasks.count { it.status in ACTIVE && UiStore.modeOf(it) == UiStore.mode } - projectTasks.count { it.status in ACTIVE }

    // Read the chats you're likely to open next, quietly, once home has settled.
    LaunchedEffect(projectTasks.size, project) {
        kotlinx.coroutines.delay(900)
        UiStore.prefetch(projectTasks.filterNot { it.hidden || it.archived }.take(10))
    }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    var heroDrag by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var swipeJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val hostView = androidx.compose.ui.platform.LocalView.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val heroPx = with(density) { 200.dp.toPx() }
    val heroSize by remember { androidx.compose.runtime.derivedStateOf {
        list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "hero" }?.size?.toFloat()?.takeIf { it > 0f } ?: heroPx } }
    // Keyed on showList: the first task arriving must bring Saturn in without leaving the screen.
    val collapse by remember(showList) { androidx.compose.runtime.derivedStateOf {
        if (!showList || list.firstVisibleItemIndex > 0) 1f else (list.firstVisibleItemScrollOffset / heroSize).coerceIn(0f, 1f)
    } }
    // A short list can't scroll, so Saturn could never tuck away: pad the end so it always can.
    var fillerPx by remember { mutableStateOf(0) }
    LaunchedEffect(list) {
        androidx.compose.runtime.snapshotFlow { list.layoutInfo }.collect { info ->
            val items = info.visibleItemsInfo
            if (items.size < info.totalItemsCount || items.none { it.key == "hero" }) return@collect
            val content = items.filter { it.key != "filler" && it.key != "hero" }.sumOf { it.size } +
                info.mainAxisItemSpacing * (items.size - 1) + info.afterContentPadding
            val hero = items.first { it.key == "hero" }.size
            fillerPx = (info.viewportSize.height - content - info.mainAxisItemSpacing).coerceAtLeast(0).let { if (it > hero * 3) 0 else it }
        }
    }
    // Typing: tuck Saturn away so the tasks and the box you're typing in have the room.
    val imeVisible = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(density) > 0
    LaunchedEffect(imeVisible) {
        if (imeVisible && showList && list.firstVisibleItemIndex == 0) list.animateScrollToItem(1)
    }
    // Let go halfway and Saturn settles: fully open or fully tucked away.
    LaunchedEffect(list) {
        androidx.compose.runtime.snapshotFlow { list.isScrollInProgress }.collect { scrolling ->
            if (scrolling || list.firstVisibleItemIndex != 0) return@collect
            val h = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "hero" }?.size ?: return@collect
            val o = list.firstVisibleItemScrollOffset
            if (o in 1 until h) {
                if (o > h * 0.35f) list.animateScrollToItem(1) else list.animateScrollToItem(0)
                hostView.buzz(android.view.HapticFeedbackConstants.SEGMENT_TICK)
            }
        }
    }

    // Pull down past the top (a long pull) to search every chat; home blurs behind the search.
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var pull by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var pullJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val pullAt = with(density) { 110.dp.toPx() }
    val pullMax = with(density) { 190.dp.toPx() }
    val pullConn = remember(pullAt, pullMax) { object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
        var armed = false
        fun crossed() {
            val now = pull >= pullAt
            if (now == armed) return
            armed = now
            hostView.buzz(when {
                android.os.Build.VERSION.SDK_INT >= 34 -> if (now) android.view.HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
                    else android.view.HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE
                else -> android.view.HapticFeedbackConstants.CLOCK_TICK
            })
        }
        override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
            if (pull > 0f && available.y < 0f) {
                val d = maxOf(available.y, -pull); pull += d; crossed()
                return androidx.compose.ui.geometry.Offset(0f, d)
            }
            return androidx.compose.ui.geometry.Offset.Zero
        }
        override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset,
                                  source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
            if (available.y > 0f && source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput) {
                pullJob?.cancel()
                // Heavier the further it goes.
                pull = (pull + available.y * 0.55f * (1f - pull / pullMax).coerceAtLeast(0.06f)).coerceAtMost(pullMax); crossed()
                return androidx.compose.ui.geometry.Offset(0f, available.y)
            }
            return androidx.compose.ui.geometry.Offset.Zero
        }
        override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
            if (pull <= 0f) return androidx.compose.ui.unit.Velocity.Zero
            if (pull >= pullAt) { searchOpen = true; hostView.buzz(android.view.HapticFeedbackConstants.CONFIRM) }
            armed = false
            pullJob = scope.launch { androidx.compose.animation.core.animate(pull, 0f,
                animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.78f, stiffness = 380f)) { v, _ -> pull = v } }
            return available
        }
    } }
    val blurR by androidx.compose.animation.core.animateDpAsState(if (searchOpen) 18.dp else 0.dp,
        androidx.compose.animation.core.tween(260), label = "blur")

    // Swiping sideways anywhere on home switches Daily ↔ Code: left toward Code, right toward Daily (the order of the
    // toggle). Saturn leans along with your finger, like turning it, and swings back once you let go. Routines and
    // selecting don't swipe.
    val modeSwipe = Modifier.pointerInput(page, selecting) {
        if (page != 0 || selecting) return@pointerInput
        val threshold = 72.dp.toPx()
        var crossed = false
        fun wanted(d: Float) = (UiStore.mode == UiStore.Mode.EVERYDAY && d < 0) || (UiStore.mode == UiStore.Mode.CODING && d > 0)
        fun settle() { swipeJob = scope.launch { androidx.compose.animation.core.animate(heroDrag, 0f,
            animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.6f, stiffness = 400f)) { v, _ -> heroDrag = v } } }
        detectHorizontalDragGestures(
            onDragStart = { swipeJob?.cancel(); crossed = false },
            onDragEnd = {
                if (wanted(heroDrag) && kotlin.math.abs(heroDrag) > threshold) {
                    hostView.buzz(android.view.HapticFeedbackConstants.CONFIRM)
                    UiStore.switchMode(if (heroDrag < 0) UiStore.Mode.CODING else UiStore.Mode.EVERYDAY)
                }
                settle()
            },
            onDragCancel = { settle() },
        ) { change, dx ->
            change.consume()
            // The way that leads somewhere moves freely; the other way barely gives.
            val toward = wanted(dx) || wanted(heroDrag)
            heroDrag = (heroDrag + dx * if (toward) 0.6f else 0.15f).coerceIn(-size.width * 0.45f, size.width * 0.45f)
            val now = wanted(heroDrag) && kotlin.math.abs(heroDrag) > threshold
            if (now != crossed) { crossed = now; hostView.buzz(android.view.HapticFeedbackConstants.CLOCK_TICK) }
        }
    }

    var loginArg by remember { mutableStateOf("") }
    val context = androidx.compose.ui.platform.LocalContext.current
    val builtins = listOf(
        Builtin("login", "Sign in to a provider (subscriptions, API keys)", args = true) { a -> loginArg = a; sheet = "login" },
        Builtin("logout", "Remove a provider credential") { sheet = "logout" },
        Builtin("model", "Default model for all tasks", args = true) { a ->
            if (a.contains('/')) UiStore.setModel(null, a.substringBefore('/'), a.substringAfter('/')) else sheet = "model" },
        Builtin("resume", "Reopen an earlier session as a task") { sheet = "resume" },
        Builtin("project", "Choose the project folder", tag = "app") { sheet = "project" },
        Builtin("settings", "App settings", tag = "app") { sheet = "settings" },
        Builtin("reload", "Reload extensions & skills in idle tasks") { io.github.pimobile.runtime.TaskManager.restartIdle(); io.github.pimobile.ui.state.Control.restart(); UiStore.clearCommands() },
        Builtin("changelog", "What's new in pi") { sheet = "changelog" },
    )
    val commands = paletteOf(builtins)

    // The light behind the selection panel: swells on each pick and drifts slowly while selecting.
    val selPulse = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(selected.size) {
        if (selected.isEmpty()) return@LaunchedEffect
        selPulse.snapTo(1f); selPulse.animateTo(0f, androidx.compose.animation.core.tween(1400, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    val selDrift by androidx.compose.animation.core.rememberInfiniteTransition(label = "sel").animateFloat(0f, 6.2832f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(14000, easing = androidx.compose.animation.core.LinearEasing)), label = "selDrift")
    // Saturn's warm light, behind everything: follows Saturn as it scrolls and fades as it tucks away.
    var heroCenter by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
    val anyWorking = UiStore.tasks.any { it.status in ACTIVE }
    val breathe by androidx.compose.animation.core.rememberInfiniteTransition(label = "glow").animateFloat(0f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(4_000), androidx.compose.animation.core.RepeatMode.Reverse), label = "breathe")
    Box(Modifier.fillMaxSize().background(Ph.Ground).dropInto(null).drawBehind {
        val c = heroCenter
        // Breathes visibly: deeper while any chat is working, a slow calm swell when all is quiet.
        if (c != null && showList) saturnGlow(c, 1f - collapse, breathe, depth = if (anyWorking) 0.5f else 0.3f)
        // Selecting: two soft lights drift around the totals panel, reaching up under the top bar, and swell with each
        // chat you pick (warmer the more the chats cost).
        if (selecting && c != null && !Ph.paper) {
            val w = size.width
            val a = (0.22f + 0.1f * selectionHeat + 0.2f * selPulse.value) * (1f - collapse)
            fun light(x: Float, y: Float, col: Color, alpha: Float, r: Float) {
                val at = androidx.compose.ui.geometry.Offset(x, y)
                drawCircle(Brush.radialGradient(0f to col.copy(alpha = alpha), 0.5f to col.copy(alpha = alpha * 0.35f), 1f to Color.Transparent,
                    center = at, radius = r), r, at)
            }
            light(c.x + w * 0.28f * kotlin.math.cos(selDrift), c.y + w * 0.22f * kotlin.math.sin(selDrift * 2f), Ph.Amber, a, w * (0.6f + 0.1f * selPulse.value))
            light(c.x + w * 0.3f * kotlin.math.cos(selDrift + 2.6f), c.y + w * 0.24f * kotlin.math.sin(selDrift * 1.5f + 1f),
                Color(0xFFE08A3A), a * (0.55f + 0.45f * selectionHeat), w * 0.5f)
        }
    }) {
        Column(Modifier.fillMaxSize().blur(blurR).statusBarsPadding()) {
            // ---- header (a selection bar while tasks are selected)
            if (selecting) Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconBox(PhIcons.Close, "Clear selection", hint = "Stop selecting") { selected.clear() }
                // Just the count, so it fits beside five buttons.
                Text("${selected.size}", maxLines = 1, modifier = Modifier.weight(1f).padding(start = 4.dp),
                    style = Ph.mono.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Ph.Text))
                // Move the selected chats to the other mode (their project stays where it is).
                val to = UiStore.mode.other()
                IconBox(PhIcons.Swap, "Move to ${to.label}", hint = "Moves the selected chats to ${to.label} mode") {
                    val n = selected.size
                    UiStore.moveChats(UiStore.tasks.filter { it.task.id in selected }, to); selected.clear()
                    toast(if (n == 1) "Moved 1 chat to ${to.label}" else "Moved $n chats to ${to.label}")
                }
                // Archive the selected chats (or bring them back, when they're all archived already).
                val chosen = UiStore.tasks.filter { it.task.id in selected }
                val restore = chosen.isNotEmpty() && chosen.all { it.archived }
                IconBox(PhIcons.Archive, if (restore) "Restore selected" else "Archive selected",
                    hint = if (restore) "Brings them back from Archived" else "Tucks them into Archived, out of the way") {
                    val n = chosen.size
                    chosen.forEach { UiStore.setArchived(it, !restore, undoable = false) }; selected.clear()
                    toast(if (restore) (if (n == 1) "Restored 1 chat" else "Restored $n chats") else (if (n == 1) "Archived 1 chat" else "Archived $n chats"))
                }
                IconBox(PhIcons.Share, "Export selected", hint = "Saves them as a .zip you can import later") {
                    exportTo.launch("saturn-tasks-" + java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date()) + ".zip")
                }
                IconBox(PhIcons.Trash, "Delete selected", hint = "Deletes them (you can undo for a moment)") {
                    UiStore.deleteManyWithUndo(UiStore.tasks.filter { it.task.id in selected }); selected.clear()
                }
            } else Row(Modifier.padding(start = 10.dp + (4 * collapse).dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // The big Saturn below tucks away as you scroll; this small one takes its place.
                Box(Modifier.size(width = (34 * collapse).dp, height = 34.dp).graphicsLayer { alpha = collapse; scaleX = 0.6f + 0.4f * collapse; scaleY = scaleX }
                    .clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Saturn menu") { sheet = "saturn" }, contentAlignment = Alignment.Center) {
                    SaturnMark(Modifier.size(28.dp), glow = if (anyWorking) 0.35f + 0.65f * breathe else 0f)
                }
                Column(Modifier.weight(1f).clickable { sheet = if (UiStore.projectChoice(projectDir).model != null) "projectModel" else "model" }) {
                    // The wordmark in the app's own mono face, tracked out, with a faint phosphor glow (none on paper).
                    Text("SATURN", maxLines = 1, softWrap = false, style = Ph.mono.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Ph.Text,
                        letterSpacing = 0.32.em, shadow = if (Ph.paper) null else androidx.compose.ui.graphics.Shadow(Ph.Amber.copy(alpha = 0.55f), blurRadius = 14f)))
                    val projChoice = UiStore.projectChoice(projectDir)
                    val label = io.github.pimobile.ui.state.modelLabel(projChoice.model ?: UiStore.model)
                    if (label != null) Text(androidx.compose.ui.text.buildAnnotatedString {
                        withStyle(androidx.compose.ui.text.SpanStyle(color = Ph.TextSoft)) { append(label.first) }
                        append(" · ${label.second}")
                        if (projChoice.model != null) withStyle(androidx.compose.ui.text.SpanStyle(color = Ph.Amber)) { append(" · $projectLabel") }
                    }, style = Ph.monoSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) else Text(if (UiStore.hasCredentials || io.github.pimobile.ui.state.Control.signedIn.isNotEmpty()) "auto model" else "not signed in · /login",
                        style = Ph.monoSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconBox(PhIcons.Clock, if (page == 1) "Back to tasks" else "Routines", on = page == 1,
                    hint = if (page == 1) "Show your chats again" else "Tasks Saturn runs on a schedule") {
                    page = 1 - page; hostView.buzz(android.view.HapticFeedbackConstants.SEGMENT_TICK) }
                // Usage and the store step aside once the list scrolls up (the small Saturn needs the room); both are
                // also in the Saturn menu.
                androidx.compose.animation.AnimatedVisibility(collapse < 0.5f,
                    enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandHorizontally(),
                    exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkHorizontally()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        IconBox(PhIcons.Chart, "Usage", hint = "What the AI has cost, and tokens") { onUsage() }
                        IconBox(PhIcons.Cube, "Extension store", hint = "Add-ons for Saturn from pi.dev") { onStore() }
                    }
                }
                IconBox(PhIcons.Settings, "Settings", hint = "Models, sign-in, look and more") { sheet = "settings" }
            }


            io.github.pimobile.ui.components.BrokenPackageBanner(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp))
            // ---- project switcher: the list below is this project's tasks
            @Composable fun ProjectRow(modifier: Modifier) = Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val projHaptics = androidx.compose.ui.platform.LocalHapticFeedback.current
                Row(Modifier.clip(RoundedCornerShape(12.dp)).background(Ph.Surface).border(1.dp, Ph.Line, RoundedCornerShape(12.dp))
                    // Tap: switch project. Long-press: this project's model and thinking level.
                    .combinedClickable(onClickLabel = "Switch project", onLongClickLabel = "Model and thinking for this project",
                        onLongClick = { projHaptics.buzz(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            UiStore.markHint("hold-project"); sheet = "projectModel" }) { sheet = "project" }
                    .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PhIcon(PhIcons.Folder, Ph.Amber, 16.dp)
                    Text(projectLabel, style = Ph.mono.copy(color = Ph.Text, fontWeight = FontWeight.SemiBold), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp))
                    PhIcon(PhIcons.Chevron, Ph.Muted, 14.dp)
                }
                // Until it's been used once: the chip also holds the project's model and thinking level.
                Box(Modifier.weight(1f)) {
                    // Chats working in other projects of this mode: tap to see where.
                    if (elsewhere > 0) Text("$elsewhere running", style = Ph.monoSmall.copy(color = UiStore.mode.tint), maxLines = 1,
                        modifier = Modifier.align(Alignment.CenterEnd).clickable { sheet = "project" }.padding(horizontal = 8.dp, vertical = 6.dp))
                    else if (UiStore.hasCredentials || io.github.pimobile.ui.state.Control.signedIn.isNotEmpty())
                        Hint("hold-project", "hold for model & thinking", modifier = Modifier.padding(start = 8.dp))
                }
                ModeToggle()
            }
            // ---- tasks
            if (!showList) ProjectRow(Modifier.padding(start = 16.dp, end = 20.dp, bottom = 12.dp))
            if (!showList) EmptyState(Modifier.weight(1f).then(modeSwipe).graphicsLayer { translationX = heroDrag * 0.5f }, UiStore.hasCredentials || io.github.pimobile.ui.state.Control.signedIn.isNotEmpty(),
                project = projectLabel.takeIf { UiStore.tasks.isNotEmpty() },
                onTry = { p -> input = TextFieldValue(p, androidx.compose.ui.text.TextRange(p.length)); runCatching { homeFocus.requestFocus() } }) { sheet = "login" }
            else Box(Modifier.weight(1f).then(modeSwipe)) {
            PullToSearchHint(pull / pullAt, Modifier.align(Alignment.TopCenter).padding(top = 6.dp))
            LazyColumn(
                Modifier.fillMaxSize().nestedScroll(pullConn).graphicsLayer { translationY = pull }, state = list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 200.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val visible = projectTasks.filterNot { it.hidden }
                val active = visible.filter { it.status in ACTIVE }
                // Saturn and its moons: shrinks, rises and fades as the list scrolls up.
                item(key = "hero") {
                    // Selecting: Saturn steps aside for what the chosen chats add up to.
                    if (selecting) SelectionPanel(UiStore.tasks.filter { it.task.id in selected },
                        Modifier.onGloballyPositioned { heroCenter = it.boundsInRoot().center })
                    else OrbitHero(UiStore.tasks.filter { it.status in ACTIVE }, visible.size, onOpen = { if (!selecting) onOpen(it) }, onPlanet = { sheet = "saturn" },
                        page = page, pageStatus = if (page == 1) routinesStatus() else null, onPage = { page = it; hostView.buzz(android.view.HapticFeedbackConstants.SEGMENT_TICK) },
                        modifier = Modifier.onGloballyPositioned { heroCenter = it.boundsInRoot().center }
                            .graphicsLayer {
                            val p = collapse
                            translationX = heroDrag
                            rotationZ = heroDrag / size.width * 8f
                            translationY = if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset * 0.45f else 0f
                            scaleX = 1f - 0.45f * p; scaleY = scaleX; alpha = 1f - p
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.3f)
                        })
                }
                if (page == 1) {
                    routinesPage(onNew = { j -> routineEdit = j; sheet = "routine" }, onOpenTask = { id -> UiStore.find(id)?.let(onOpen) },
                        onChat = { j ->
                            // Its chat, if it has one; otherwise the next message from Home starts it.
                            val chat = j.chat?.let { UiStore.find(it) }
                            if (chat != null) onOpen(chat)
                            else {
                                // No chat yet: start one about it right away and jump in.
                                val t = UiStore.newTask("Let's go over this routine. In two lines: what it does and when it runs next, then ask what I'd like to change.",
                                    File(j.cwd.takeIf { it.isNotBlank() } ?: project), routine = j)
                                onOpen(t)
                            }
                        })
                    item(key = "filler") { Spacer(Modifier.height(with(density) { fillerPx.toDp() })) }
                    return@LazyColumn
                }
                io.github.pimobile.runtime.Updater.available?.let { rel ->
                    // A quiet line when a new Saturn is out: tap to update right here.
                    item(key = "update") {
                        val u = io.github.pimobile.runtime.Updater
                        val ctx = androidx.compose.ui.platform.LocalContext.current
                        val p = u.progress
                        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(14.dp)).background(Ph.AmberWash)
                            .border(1.dp, Ph.AmberLine, RoundedCornerShape(14.dp)).clickable { u.update(ctx) }.padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PhIcon(PhIcons.Import, Ph.Amber, 16.dp)
                            Text(when {
                                u.installing -> "Installing Saturn ${rel.version}…"
                                p != null -> "Downloading Saturn ${rel.version} · ${(p * 100).toInt()}%"
                                u.error != null -> u.error!!
                                else -> "Saturn ${rel.version} is ready"
                            }, style = Ph.body.copy(fontSize = 13.5.sp, color = if (u.error != null) Ph.Red else Ph.Text), modifier = Modifier.weight(1f),
                                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            if (p == null && !u.installing) Text(if (u.error != null) "Retry" else "Update", style = Ph.mono.copy(color = Ph.Amber))
                        }
                    }
                }
                item(key = "project") { ProjectRow(Modifier.padding(start = 0.dp, end = 4.dp, bottom = 2.dp)) }
                val earlier = visible.filter { it.status !in ACTIVE && !it.archived }
                val archived = visible.filter { it.status !in ACTIVE && it.archived }
                val spentLabel: String? = null // shown next to the project switcher
                fun section(list: List<TaskUi>, key: String, title: String, trailing: String?, first: Boolean,
                            onHeader: (() -> Unit)? = null, collapsed: Boolean = false) {
                    if (list.isEmpty()) return
                    item(key = "h-$key") {
                        Row(Modifier.animateItem().fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .then(if (onHeader != null) Modifier.clickable(onClickLabel = if (collapsed) "Show $key" else "Hide $key") { onHeader() } else Modifier)
                            .padding(start = 4.dp, end = 4.dp, top = if (first) 0.dp else 14.dp, bottom = if (onHeader != null) 4.dp else 0.dp),
                            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(title, style = Ph.label)
                            trailing?.let { Text(it, style = Ph.monoSmall) }
                        }
                    }
                    if (!collapsed) items(list, key = { it.task.id }) { t ->
                        with(shared) {
                            // Side by side (tablets), the card stays put while its task opens beside it, so no morph; the open one is outlined.
                            Box(Modifier.animateItem().then(if (twoPane) Modifier.then(if (UiStore.openTaskId == t.task.id)
                                    Modifier.border(1.5.dp, Ph.AmberLine, RoundedCornerShape(18.dp)) else Modifier)
                                else Modifier.sharedBounds(rememberSharedContentState("task-${t.task.id}"), visibility,
                                boundsTransform = CardMorph, clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(18.dp))))) {
                                TaskCard(t, selected = if (selecting) t.task.id in selected else null,
                                    onOpen = { if (selecting) toggle(t) else onOpen(t) }, onSelect = { toggle(t) })
                            }
                        }
                    }
                }
                section(active, "active", "NOW · ${active.size}", spentLabel, first = true)
                section(earlier, "earlier", if (active.isEmpty()) "TASKS" else "EARLIER · ${earlier.size}",
                    spentLabel.takeIf { active.isEmpty() }, first = active.isEmpty())
                section(archived, "archived", "ARCHIVED · ${archived.size}", if (showArchived) "hide" else "show",
                    first = active.isEmpty() && earlier.isEmpty(), onHeader = { showArchived = !showArchived }, collapsed = !showArchived)
                item(key = "filler") { Spacer(Modifier.height(with(density) { fillerPx.toDp() })) }
            }
            }
        }

        // ---- composer (out of the way while you're selecting chats)
        androidx.compose.animation.AnimatedVisibility(!selecting, modifier = Modifier.align(Alignment.BottomCenter),
            enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 2 },
            exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { it / 2 }) {
        Column(
            Modifier.fillMaxWidth().blur(blurR)
                .background(Brush.verticalGradient(0f to Ph.Ground.copy(alpha = 0f), 0.25f to Ph.Ground))
                // Taps that miss the composer's controls must not reach the task card underneath.
                .pointerInput(Unit) { detectTapGestures { } }
                .imePadding().navigationBarsPadding().padding(top = 24.dp, bottom = 12.dp)
        ) {
            UiStore.undo?.let { u -> UndoBar(u) }
            Column {
            val pick = rememberAttachPicker { attachments.addAll(it) }
            // Typing only recomposes the message box, not all of home: re-laying out the task list on the
            // first keystroke made its cards jump down and spring back (right after the list had tucked up).
            Isolated {
            Composer(
                value = input, onValue = { input = it },
                attachments = attachments.toList(), attach = pick, onRemoveAttachment = { attachments.remove(it) },
                focus = homeFocus, acceptVoiceRequest = true, onFocused = { UiStore.homeFocused(File(project)) },
                // A project with its own level shows and changes that; otherwise it's the app-wide default.
                thinking = UiStore.projectChoice(projectDir).thinking.let { own ->
                    ThinkingControl(own ?: UiStore.thinkingDefault, THINKING_LEVELS) {
                        if (own != null) UiStore.chooseForProject(projectDir, thinking = it) else UiStore.setThinking(null, it) } },
                placeholder = if (UiStore.mode == UiStore.Mode.CODING) (if (UiStore.homePlan) "What should we plan?" else "What are we building?") else "Ask Saturn to do something…",
                leading = { if (UiStore.mode == UiStore.Mode.CODING) PlanChip(UiStore.homePlan) { UiStore.homePlan = !UiStore.homePlan } },
                commands = commands,
                onSend = { text ->
                    input = TextFieldValue("")
                    val name = text.removePrefix("/").substringBefore(' ')
                    when {
                        dispatchSlash(text, builtins) -> {}
                        // pi built-ins that act on one task: don't start a task (and an LLM call) by accident.
                        text.startsWith("/") && name in TASK_ONLY -> android.widget.Toast.makeText(context,
                            "Open a task to use /$name", android.widget.Toast.LENGTH_SHORT).show()
                        else -> {
                            val t = UiStore.newTask(text, File(project), attachments.toList()); attachments.clear()
                            if (UiStore.openNewTasks) { UiStore.slipInto = t.task.id; onOpen(t) }
                        }
                    }
                },
            )
            }
            // The gesture hint is for newcomers; it goes once there are a few tasks.
            if (!selecting && projectTasks.count { !it.hidden } in 1..3)
                Text("swipe sideways for Daily / Code  ·  hold to select", style = Ph.monoSmall.copy(color = Ph.Muted.copy(alpha = 0.7f)), textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
            }
        }
        }
        androidx.compose.animation.AnimatedVisibility(searchOpen, enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(90)),
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(180))) {
            SearchOverlay(onOpen = { searchOpen = false; onOpen(it) }, onClose = { searchOpen = false })
        }
    }

    when (sheet) {
        "settings" -> SettingsSheet { sheet = null }
        "model" -> ModelSheet(null) { sheet = null }
        "project" -> ProjectSheet(projectDir, { selected.clear(); UiStore.selectProject(it) }) { sheet = null }
        "projectModel" -> ModelPopup(ChoiceTarget.Project(projectDir, projectLabel)) { sheet = null }
        "login" -> LoginSheet(initialQuery = loginArg) { sheet = null }
        "logout" -> LoginSheet(logoutMode = true) { sheet = null }
        "resume" -> ResumeSheet(onOpen = { onOpen(it) }) { sheet = null }
        "changelog" -> ChangelogSheet { sheet = null }
        "saturn" -> SaturnSheet(
            onTerminal = onTerminal, onArtifacts = onArtifacts, onStore = onStore, onUsage = onUsage,
            onImport = { importFrom.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "application/json", "*/*")) },
            onSelect = { projectTasks.firstOrNull { !it.hidden }?.let { selected.add(it.task.id) } },
            onScheduled = { page = 1; sheet = null },
        ) { if (sheet == "saturn") sheet = null }
        "scheduled" -> ScheduleSheet { sheet = null }
        "routine" -> RoutineSheet(routineEdit) { sheet = null; routineEdit = null }
    }
}

/** Tapping the Saturn mark: the app's own places, away from the task list. */
@Composable
private fun SaturnSheet(onTerminal: () -> Unit, onArtifacts: () -> Unit, onStore: () -> Unit, onUsage: () -> Unit,
                        onImport: () -> Unit, onSelect: () -> Unit, onScheduled: () -> Unit, onDismiss: () -> Unit) {
    val artifacts = remember { UiStore.runtime.artifacts.walkTopDown().maxDepth(2).count { it.isFile && !it.name.startsWith(".") } }
    PhSheet(onDismiss) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Ph.Amber)) {
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(io.github.pimobile.R.drawable.ic_saturn_foreground), null, Modifier.fillMaxSize())
            }
            Column {
                Text("Saturn", style = Ph.heading)
                Text("${UiStore.tasks.size} tasks · $artifacts artifacts", style = Ph.monoSmall)
            }
        }
        Spacer(Modifier.height(6.dp))
        listOf(
            Triple(PhIcons.Sparkle, "Artifacts", "Files Saturn made for you") to onArtifacts,
            Triple(PhIcons.Terminal, "Terminal", "bash · npm · git · node") to onTerminal,
            Triple(PhIcons.Clock, "Routines", io.github.pimobile.runtime.Scheduler.jobs.size.let { if (it == 0) "Saturn on a schedule" else "$it ${if (it == 1) "routine" else "routines"}" }) to onScheduled,
            Triple(PhIcons.Chart, "Usage", "What the AI has cost, and tokens") to onUsage,
            Triple(PhIcons.Cube, "Extension store", "Packages from pi.dev") to onStore,
            Triple(PhIcons.Check, "Select tasks", "Export or delete several") to onSelect,
            Triple(PhIcons.Import, "Import tasks", "From a Saturn export or pi session") to onImport,
        ).forEach { (row, action) ->
            val (icon, title, sub) = row
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClickLabel = title) { onDismiss(); action() }
                .padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(Ph.Raised).border(1.dp, Ph.Line, RoundedCornerShape(11.dp)),
                    contentAlignment = Alignment.Center) { PhIcon(icon, if (title == "Artifacts") Ph.Amber else Ph.TextSoft, 19.dp) }
                Column(Modifier.weight(1f)) {
                    Text(title, style = Ph.body.copy(color = Ph.Text, fontSize = 15.sp))
                    Text(sub, style = Ph.monoSmall)
                }
            }
        }
    }
}

@Composable
fun IconBox(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, on: Boolean = false, hint: String? = null,
            onClick: () -> Unit) {
    // Hold it to see what it does: a small label pops up under the button for a moment.
    var showLabel by remember { mutableStateOf(false) }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    LaunchedEffect(showLabel) { if (showLabel) { kotlinx.coroutines.delay(2200); showLabel = false } }
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(if (on) Ph.AmberWash else androidx.compose.ui.graphics.Color.Transparent)
            .border(1.dp, if (on) Ph.AmberLine else Ph.Line, RoundedCornerShape(12.dp))
            .combinedClickable(onClickLabel = description, onLongClickLabel = "What this does",
                onLongClick = { haptics.buzz(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); showLabel = true }) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        PhIcon(icon, if (on) Ph.Amber else Ph.TextSoft, 20.dp, description)
        if (showLabel) androidx.compose.ui.window.Popup(
            popupPositionProvider = remember { BelowAnchor() },
            onDismissRequest = { showLabel = false },
        ) {
            Column(Modifier.widthIn(max = 220.dp).clip(RoundedCornerShape(12.dp)).background(Ph.Raised)
                .border(1.dp, Ph.LineStrong, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(description, style = Ph.body.copy(fontSize = 13.5.sp, color = Ph.Text, fontWeight = FontWeight.SemiBold))
                hint?.let { Text(it, style = Ph.monoSmall.copy(color = Ph.TextSoft)) }
            }
        }
    }
}

/** Places a popup just under its anchor, kept on screen, nudged in from the edges. */
private class BelowAnchor : androidx.compose.ui.window.PopupPositionProvider {
    override fun calculatePosition(anchorBounds: androidx.compose.ui.unit.IntRect, windowSize: androidx.compose.ui.unit.IntSize,
                                   layoutDirection: androidx.compose.ui.unit.LayoutDirection, popupContentSize: androidx.compose.ui.unit.IntSize): androidx.compose.ui.unit.IntOffset {
        val margin = 24
        val x = (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(margin, (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin))
        val y = anchorBounds.bottom + 16
        return androidx.compose.ui.unit.IntOffset(x, y)
    }
}

@Composable
private fun EmptyState(modifier: Modifier, hasKey: Boolean, project: String? = null, onTry: (String) -> Unit = {}, onSettings: () -> Unit) {
    // A phone on its side has little height and the message box covers the bottom: smaller glyph, room
    // for the box below (the spacer at the end), and it scrolls rather than hiding the Sign in button.
    val short = LocalRoom.current.short
    if (short && !hasKey) {
        // Sideways on a phone: one row, so the button stays above the message box.
        Row(modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp), verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(io.github.pimobile.R.drawable.ic_saturn_glyph), contentDescription = null, tint = Ph.LineStrong, modifier = Modifier.size(40.dp))
            Column(Modifier.weight(1f)) {
                Text("Connect a model to begin", style = Ph.title.copy(fontSize = 17.sp))
                Spacer(Modifier.height(4.dp))
                Text("Sign in with a subscription (Claude, ChatGPT, Copilot…) or add an API key.", style = Ph.body.copy(color = Ph.Muted, fontSize = 13.sp))
            }
            Box(Modifier.clip(RoundedCornerShape(12.dp)).background(Ph.Amber).clickable { onSettings() }
                .padding(horizontal = 18.dp, vertical = 12.dp)) {
                Text("Sign in", style = Ph.title.copy(fontSize = 14.sp, color = Ph.AmberInk))
            }
        }
        return
    }
    Box(modifier.fillMaxWidth()) {
    Column(Modifier.align(Alignment.Center).fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState())
        .padding(start = 32.dp, end = 32.dp, top = if (short) 4.dp else 0.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(io.github.pimobile.R.drawable.ic_saturn_glyph), contentDescription = null, tint = Ph.LineStrong, modifier = Modifier.size(if (short) 44.dp else 84.dp))
        Spacer(Modifier.height(if (short) 8.dp else 16.dp))
        Text(if (!hasKey) "Connect a model to begin" else if (project != null) "No tasks in $project yet" else "What should Saturn work on?",
            style = Ph.title.copy(fontSize = 18.sp), textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            if (hasKey) "Every instruction becomes its own task. Run several at once — tap one to continue it."
            else "Sign in with a subscription (Claude, ChatGPT, Copilot…) or add an API key.",
            style = Ph.body.copy(color = Ph.Muted, fontSize = 13.sp), textAlign = TextAlign.Center,
        )
        // Nothing here yet: a few things to try, each showing a different side of Saturn. A tap puts it in the box; you send it.
        if (hasKey) {
            Spacer(Modifier.height(20.dp))
            Column(Modifier.widthIn(max = 420.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TRY_THESE.forEach { (icon, label, prompt) -> TryChip(icon, label) { onTry(prompt) } }
            }
        }
        if (!hasKey) {
            Spacer(Modifier.height(20.dp))
            Box(Modifier.clip(RoundedCornerShape(12.dp)).background(Ph.Amber).clickable { onSettings() }
                .padding(horizontal = 18.dp, vertical = 12.dp)) {
                Text("Sign in", style = Ph.title.copy(fontSize = 14.sp, color = Ph.AmberInk))
            }
        }
        Spacer(Modifier.height(28.dp))
        TrustLine()
        if (hasKey) {
            Spacer(Modifier.height(14.dp))
            Text("swipe sideways for Daily / Code", style = Ph.monoSmall.copy(color = Ph.Muted.copy(alpha = 0.7f)))
        }
        Spacer(Modifier.height(140.dp))
    }
    }
}

private val TRY_THESE = listOf(
    Triple(PhIcons.Sparkle, "Build a tip calculator I can keep",
        "Build me a simple, good-looking tip calculator app I can keep and reuse. Split between people and round up."),
    Triple(PhIcons.Clock, "Remind me to stretch in 20 minutes",
        "Remind me to stand up and stretch in 20 minutes."),
    Triple(PhIcons.Search, "What's new on Hacker News?",
        "Read the Hacker News front page and tell me the 5 most interesting stories in one line each, with links."),
    Triple(PhIcons.Terminal, "Flash my phone's torch",
        "Turn my phone's torch on for 3 seconds, then off."),
)

@Composable
private fun TryChip(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(Ph.Surface).border(1.dp, Ph.Line, shape)
        .clickable(onClickLabel = "Try: $label") { onClick() }.padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PhIcon(icon, Ph.Amber, 17.dp)
        Text(label, style = Ph.body.copy(color = Ph.Text, fontSize = 14.sp), modifier = Modifier.weight(1f))
        PhIcon(PhIcons.Chevron, Ph.Muted, 14.dp, modifier = Modifier.graphicsLayer { rotationZ = -90f })
    }
}

/** The one-line trust note: quiet, never louder than the content around it. */
@Composable
fun TrustLine(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PhIcon(PhIcons.Lock, Ph.Muted, 12.dp)
        Text("Open source · runs on your phone", style = Ph.monoSmall.copy(color = Ph.Muted, fontSize = 11.sp))
    }
}

/** Ticks once a second while [since] is set; returns "1m 12s". */
@Composable
fun elapsed(since: Long?): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(since) { while (since != null) { now = System.currentTimeMillis(); delay(1000) } }
    since ?: return ""
    val s = ((now - since) / 1000).coerceAtLeast(0)
    return if (s >= 60) "${s / 60}m ${s % 60}s" else "${s}s"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TaskCard(t: TaskUi, selected: Boolean?, onOpen: () -> Unit, onSelect: () -> Unit) {
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val needs = t.status == Status.NEEDS_INPUT
    val working = t.status == Status.RUNNING || t.status == Status.STARTING
    val tap = Modifier.combinedClickable(onClick = onOpen, onClickLabel = if (selected != null) "Select task" else "Open task",
        onLongClick = { haptics.buzz(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); onSelect() },
        onLongClickLabel = "Select task")
    // The tick circle slides in when selecting starts (pushing the title over), fills with a little
    // bounce when picked, and slides away again when selecting ends.
    val check: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        androidx.compose.animation.AnimatedVisibility(selected != null,
            enter = androidx.compose.animation.expandHorizontally(androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 520f), expandFrom = Alignment.Start) +
                androidx.compose.animation.scaleIn(androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 520f), initialScale = 0.3f) +
                androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(160)),
            exit = androidx.compose.animation.shrinkHorizontally(androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 700f), shrinkTowards = Alignment.Start) +
                androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(140), targetScale = 0.3f) +
                androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120))) {
            val on = selected == true
            val fill by androidx.compose.animation.animateColorAsState(if (on) Ph.Amber else androidx.compose.ui.graphics.Color.Transparent, androidx.compose.animation.core.tween(160), label = "fill")
            val ring by androidx.compose.animation.animateColorAsState(if (on) Ph.Amber else Ph.LineStrong, androidx.compose.animation.core.tween(160), label = "ring")
            val tick by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 600f), label = "tick")
            Box(Modifier.size(22.dp).clip(RoundedCornerShape(11.dp)).background(fill).border(1.5.dp, ring, RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center) {
                if (tick > 0.01f) PhIcon(PhIcons.Check, Ph.AmberInk, 14.dp, modifier = Modifier.graphicsLayer { scaleX = tick; scaleY = tick; alpha = tick.coerceIn(0f, 1f) })
            }
        }
    }
    // A picked card sinks in a touch, on a spring.
    val sink by androidx.compose.animation.core.animateFloatAsState(if (selected == true) 0.97f else 1f,
        androidx.compose.animation.core.spring(dampingRatio = 0.6f, stiffness = 500f), label = "sink")
    Box(Modifier.graphicsLayer { scaleX = sink; scaleY = sink }) {
    when {
        working -> LiquidCard(t, check, Modifier.clip(RoundedCornerShape(22.dp)).then(tap))
        needs -> {
            val shape = RoundedCornerShape(22.dp)
            val needBg by androidx.compose.animation.animateColorAsState(if (selected == true) Ph.AmberWash else if (Ph.amoled) androidx.compose.ui.graphics.Color(0xFF0F0D09) else androidx.compose.ui.graphics.Color(0xFF15130F), androidx.compose.animation.core.tween(200), label = "bg")
            Column(Modifier.fillMaxWidth().clip(shape).background(needBg)
                .border(1.dp, Ph.AmberLine, shape).then(tap).animateContentSize()) {
                Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    check()
                    io.github.pimobile.ui.components.PulseDot(Ph.Text, 7)
                    Text(t.title, style = Ph.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("needs you", style = Ph.monoSmall.copy(color = Ph.Amber))
                }
                NeedsYou(t)
            }
        }
        else -> {
            val last = t.lastError ?: (t.items.lastOrNull { it is Item.Assistant && it.text.isNotBlank() } as? Item.Assistant)?.text ?: t.savedReply
            // Don't repeat the title (now taken from Saturn's first reply) as the preview.
            val head = t.title.removeSuffix("…").take(40)
            QuietRow(t, check, last?.takeIf { it.isNotBlank() }?.let { plainPreview(it) }?.takeIf { it.isNotBlank() && !(head.length >= 12 && it.startsWith(head)) }, selected == true, tap)
        }
    }
    }
}

private val Color3A3222 = androidx.compose.ui.graphics.Color(0xFF3A3222)

/** Answer a pi dialog straight from the home screen. */
@Composable
private fun NeedsYou(t: TaskUi) {
    val d = t.pendingDialog ?: return
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(d.title.ifBlank { d.message }, style = Ph.body.copy(fontSize = 13.sp, lineHeight = 19.sp))
        if (d.options.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            d.options.take(3).forEach { o ->
                Box(Modifier.clip(RoundedCornerShape(10.dp)).border(1.dp, Ph.LineStrong, RoundedCornerShape(10.dp))
                    .clickable { UiStore.answer(t, d, o) }.padding(horizontal = 12.dp, vertical = 9.dp)) {
                    Text(o, style = Ph.mono.copy(color = Ph.Text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        } else Text("Tap to answer", style = Ph.monoSmall.copy(color = Ph.Amber))
    }
}

/** How warm the selection light is (0..1), set by [SelectionPanel] from what the chosen chats cost. */
private var selectionHeat by androidx.compose.runtime.mutableFloatStateOf(0f)

/**
 * In Saturn's place while chats are selected: what they add up to (cost and tokens from pi's session files, the work
 * they took, the models, when), growing as you pick more. Home draws the light behind it.
 */
@Composable
private fun SelectionPanel(chosen: List<TaskUi>, modifier: Modifier = Modifier) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // Every reply's usage, grouped by session; read once when selecting starts (Usage caches the files).
    val bySession by androidx.compose.runtime.produceState<Map<String, List<io.github.pimobile.runtime.Usage.Reply>>?>(null) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { io.github.pimobile.runtime.Usage.scan(ctx).groupBy { it.sessionId } }.getOrDefault(emptyMap())
        }
    }
    val replies = chosen.flatMap { bySession?.get(it.task.sessionId).orEmpty() }
    val cost = if (bySession == null) chosen.sumOf { it.cost } else replies.sumOf { it.cost }
    val tokens = replies.sumOf { it.tokens }
    val input = replies.sumOf { it.input }; val output = replies.sumOf { it.output }
    val cached = replies.sumOf { it.cacheRead + it.cacheWrite }
    val steps = chosen.sumOf { t -> (if (t.items.isNotEmpty()) t.tools.size else t.stepsDone) ?: 0 }
    val work = chosen.sumOf { it.workMs }
    val models = replies.groupingBy { it.model }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.filter { it.isNotBlank() }
    val span = replies.takeIf { it.isNotEmpty() }?.let { r ->
        val f = java.text.SimpleDateFormat("d MMM", Locale.getDefault())
        val a = f.format(java.util.Date(r.minOf { it.at })); val b = f.format(java.util.Date(r.maxOf { it.at }))
        if (a == b) a else "$a – $b"
    }
    val top = if (chosen.size > 1 && bySession != null) chosen.maxByOrNull { t -> bySession!![t.task.sessionId].orEmpty().sumOf { it.cost } } else null

    // How warm the light behind the panel gets (drawn by home, behind the top bar too): $0 → 0, ~$10 → 1.
    val warm = Color(0xFFE08A3A)
    androidx.compose.runtime.SideEffect { selectionHeat = (kotlin.math.ln(1.0 + cost * 4) / kotlin.math.ln(41.0)).toFloat().coerceIn(0f, 1f) }
    Box(modifier.fillMaxWidth().padding(top = 8.dp, bottom = 14.dp)) {
        val shape = RoundedCornerShape(22.dp)
        Column(Modifier.fillMaxWidth().clip(shape).background(Ph.Surface.copy(alpha = 0.5f)).border(1.dp, Ph.AmberLine, shape)
            .padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            @Composable fun Roll(v: String, style: androidx.compose.ui.text.TextStyle) =
                androidx.compose.animation.AnimatedContent(v, label = "roll", transitionSpec = {
                    (androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 2 }) togetherWith
                        (androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { -it / 2 })
                }) { Text(it, style = style, maxLines = 1) }
            Text(if (chosen.size == 1) "1 CHAT SELECTED" else "${chosen.size} CHATS SELECTED", style = Ph.label.copy(color = Ph.Amber))
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Roll(if (bySession == null && cost == 0.0) "…" else money(cost),
                    Ph.mono.copy(fontSize = 34.sp, fontWeight = FontWeight.SemiBold, color = Ph.Text))
                Text("spent", style = Ph.mono.copy(color = Ph.Muted), modifier = Modifier.padding(bottom = 6.dp))
            }
            Row(Modifier.fillMaxWidth()) {
                @Composable fun Stat(v: String, label: String, m: Modifier) = Column(m) {
                    Roll(v, Ph.mono.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Ph.Text))
                    Text(label, style = Ph.monoSmall.copy(color = Ph.Muted))
                }
                Stat(if (bySession == null) "…" else tokensShort(tokens), "tokens", Modifier.weight(1f))
                Stat(if (steps > 0) "$steps" else "–", if (steps == 1) "step" else "steps", Modifier.weight(1f))
                Stat(if (work >= 1000) workTime(work) else "–", "of work", Modifier.weight(1f))
            }
            // Where the tokens went: what was sent, what came back, and what the cache served.
            if (tokens > 0) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val parts = listOf(Triple("sent", input, Ph.Amber), Triple("written", output, warm), Triple("cached", cached, Ph.LineStrong))
                    .filter { it.second > 0 }
                val total = parts.sumOf { it.second }.coerceAtLeast(1)
                Row(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    parts.forEach { (_, n, c) ->
                        val f by androidx.compose.animation.core.animateFloatAsState(n.toFloat() / total, label = "part")
                        if (f > 0.002f) Box(Modifier.weight(f).fillMaxHeight().background(c))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    parts.forEach { (l, n, c) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.size(6.dp).clip(androidx.compose.foundation.shape.CircleShape).background(c))
                            Text("$l ${tokensShort(n)}", style = Ph.monoSmall.copy(color = Ph.TextSoft))
                        }
                    }
                }
            }
            val facts = listOfNotNull(
                models.takeIf { it.isNotEmpty() }?.let { m -> m.take(2).joinToString(", ") + if (m.size > 2) " +${m.size - 2}" else "" },
                span,
                replies.size.takeIf { it > 0 }?.let { if (it == 1) "1 reply" else "$it replies" },
            )
            if (facts.isNotEmpty()) Text(facts.joinToString("  ·  "), style = Ph.monoSmall.copy(color = Ph.TextSoft), maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            top?.let { t ->
                val c = bySession!![t.task.sessionId].orEmpty().sumOf { it.cost }
                if (c > 0) Text("most: ${t.title.take(40)} · ${money(c)}", style = Ph.monoSmall.copy(color = Ph.Muted), maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun money(v: Double) = when {
    v == 0.0 -> "$0"
    v < 0.01 -> "<$0.01"
    else -> String.format(Locale.US, "$%.2f", v)
}

private fun tokensShort(n: Long) = when {
    n >= 1_000_000 -> String.format(Locale.US, "%.1fM", n / 1e6)
    n >= 1_000 -> String.format(Locale.US, "%.0fk", n / 1e3)
    else -> n.toString()
}

private fun workTime(ms: Long): String {
    val s = ms / 1000
    return when { s < 60 -> "${s}s"; s < 3600 -> "${s / 60}m ${s % 60}s"; else -> "${s / 3600}h ${s % 3600 / 60}m" }
}

@Composable
private fun UndoBar(u: UiStore.Undo) {
    Row(
        Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(Ph.Raised).border(1.dp, Ph.LineStrong, RoundedCornerShape(14.dp))
            .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(u.message, style = Ph.body.copy(color = Ph.Text, fontSize = 14.sp), modifier = Modifier.weight(1f))
        Text("Undo", style = Ph.mono.copy(color = Ph.Amber, fontWeight = FontWeight.SemiBold),
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Undo") { UiStore.undoLast() }
                .padding(horizontal = 14.dp, vertical = 12.dp))
    }
}


/** First line of a reply without markdown marks, for the card preview. */
private fun plainPreview(md: String): String =
    md.lines().map { it.trim() }.firstOrNull { it.isNotBlank() && !it.startsWith("```") && !it.matches(Regex("[-*_|: ]+")) }.orEmpty()
        .replace(Regex("^(#{1,6}\\s+|[-*+]\\s+|>\\s*|\\d+\\.\\s+)"), "")
        .replace(Regex("\\[([^]]*)]\\([^)]*\\)"), "$1")
        .replace(Regex("[*_`~]{1,3}"), "")

/** Runs [content] in its own recomposition scope, so state it reads doesn't recompose the caller. */
@Composable
private fun Isolated(content: @Composable () -> Unit) = content()
