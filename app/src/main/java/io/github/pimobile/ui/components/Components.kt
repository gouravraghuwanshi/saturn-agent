package io.github.pimobile.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxHeight
import kotlinx.coroutines.launch
import androidx.compose.ui.text.withLink
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.pimobile.runtime.TaskManager.Status
import io.github.pimobile.ui.state.Item
import io.github.pimobile.ui.state.ToolState
import io.github.pimobile.ui.theme.Ph
import org.json.JSONObject

// ------------------------------------------------------------------ motion

@Composable
fun PulseDot(color: Color, size: Int = 7) {
    val t = rememberInfiniteTransition(label = "pulse")
    val a by t.animateFloat(1f, 0.35f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
    Box(Modifier.size(size.dp).alpha(a).clip(CircleShape).background(color))
}

/** The thin amber line sweeping along the bottom of a running card. */
@Composable
fun SweepBar(color: Color = Ph.Amber, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "sweep")
    val x by t.animateFloat(-0.4f, 1.1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "x")
    BoxWithConstraints(modifier.fillMaxWidth().height(2.dp).background(Ph.Chip)) {
        Box(
            Modifier.width(maxWidth * 0.4f).height(2.dp)
                .graphicsLayer { translationX = x * constraints.maxWidth }
                .background(color)
        )
    }
}

@Composable
fun BlinkCursor(color: Color = Ph.Amber) {
    val t = rememberInfiniteTransition(label = "blink")
    val a by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1000, easing = { if (it < 0.5f) 0f else 1f })), label = "c")
    Text("▍", style = Ph.mono.copy(color = color), modifier = Modifier.alpha(1f - a))
}

// ------------------------------------------------------------------ status

@Composable
fun StatusBadge(status: Status, hasError: Boolean, browsing: Boolean = false) {
    if (browsing && status == Status.RUNNING) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PulseDot(Ph.Cyan); Text(" browsing", style = Ph.monoSmall.copy(color = Ph.Cyan))
        }
        return
    }
    when (status) {
        Status.STARTING, Status.RUNNING -> Row(verticalAlignment = Alignment.CenterVertically) {
            PulseDot(Ph.Amber)
            Text(if (status == Status.STARTING) " starting" else " running", style = Ph.monoSmall.copy(color = Ph.Amber))
        }
        Status.NEEDS_INPUT -> Text(
            "needs you",
            style = Ph.monoSmall.copy(color = Ph.AmberInk, fontWeight = FontWeight.SemiBold),
            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Ph.Amber).padding(horizontal = 8.dp, vertical = 3.dp),
        )
        Status.FAILED -> Text("✗ failed", style = Ph.monoSmall.copy(color = Ph.Red))
        Status.IDLE -> Text(if (hasError) "✗ error" else "✓ done", style = Ph.monoSmall.copy(color = if (hasError) Ph.Red else Ph.Green))
        Status.STOPPED -> Text("paused", style = Ph.monoSmall)
    }
}

// ---------------------------------------------------------------- markdown

/** Small, fast Markdown: paragraphs, headings, bullets, fenced code, **bold**, `code`. */
@Composable
fun Markdown(text: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val lines = text.lines()
        var i = 0
        val para = StringBuilder()
        @Composable fun flush() {
            if (para.isNotBlank()) Text(inline(para.toString().trim()), style = Ph.body)
            para.clear()
        }
        while (i < lines.size) {
            val l = lines[i]
            when {
                l.trimStart().startsWith("```") -> {
                    flush()
                    val code = StringBuilder()
                    i++
                    while (i < lines.size && !lines[i].trimStart().startsWith("```")) { code.appendLine(lines[i]); i++ }
                    CodeBlock(code.toString().trimEnd())
                }
                // A table: a row of cells, then a |---|---| line under it.
                isTableRow(l) && i + 1 < lines.size && Regex("^\\s*\\|?\\s*:?-{2,}").containsMatchIn(lines[i + 1]) -> {
                    flush()
                    val header = cells(l)
                    i += 2
                    val rows = mutableListOf<List<String>>()
                    while (i < lines.size && isTableRow(lines[i])) { rows += cells(lines[i]); i++ }
                    i--
                    MdTable(header, rows)
                }
                Regex("^\\s*(-{3,}|\\*{3,}|_{3,})\\s*$").matches(l) -> {
                    flush()
                    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(Ph.Line))
                }
                l.trimStart().startsWith(">") -> {
                    flush()
                    val quote = StringBuilder()
                    while (i < lines.size && lines[i].trimStart().startsWith(">")) { quote.append(lines[i].trimStart().removePrefix(">").trim()).append(' '); i++ }
                    i--
                    Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                        Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(Ph.AmberLine))
                        Text(inline(quote.toString().trim()), style = Ph.body.copy(color = Ph.TextBody,
                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic), modifier = Modifier.padding(start = 12.dp))
                    }
                }
                l.startsWith("#") -> {
                    flush()
                    Text(inline(l.trimStart('#', ' ')), style = Ph.title)
                }
                Regex("^\\s*([-*]|\\d+\\.)\\s+").containsMatchIn(l) -> {
                    flush()
                    val m = Regex("^(\\s*)([-*]|\\d+\\.)\\s+(.*)").find(l)!!
                    val bullet = m.groupValues[2].let { if (it == "-" || it == "*") "•" else it }
                    Row(Modifier.padding(start = (m.groupValues[1].length * 6).dp)) {
                        Text(bullet, style = Ph.body.copy(color = Ph.Muted), modifier = Modifier.width(20.dp))
                        Text(inline(m.groupValues[3]), style = Ph.body)
                    }
                }
                l.isBlank() -> flush()
                else -> para.append(l).append(' ')
            }
            i++
        }
        flush()
    }
}

private fun isTableRow(l: String) = l.trim().let { it.startsWith("|") && it.count { c -> c == '|' } >= 2 }
private fun cells(l: String) = l.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }

/** A Markdown table: header in bold over a hairline, columns sized to their content, scrolls sideways when wide. */
@Composable
private fun MdTable(header: List<String>, rows: List<List<String>>) {
    val n = maxOf(header.size, rows.maxOfOrNull { it.size } ?: 0)
    // Column width from its longest cell (in characters), kept between a narrow and a wide column.
    val widths = (0 until n).map { c ->
        val longest = (listOf(header) + rows).maxOf { r -> r.getOrNull(c)?.replace("**", "")?.replace("`", "")?.length ?: 0 }
        (longest * 7.6f + 20f).coerceIn(44f, 230f).dp
    }
    val cap = io.github.pimobile.ui.rememberCapture()
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, Ph.Line, RoundedCornerShape(12.dp))
        .horizontalScroll(rememberScrollState())) {
        // Captured inside the scroller: the image holds the whole table, not just the part on screen.
        Column(Modifier.then(io.github.pimobile.ui.captureModifier(cap))) {
            listOf(header).plus(rows).forEachIndexed { ri, r ->
                Row(Modifier.background(if (ri == 0) Ph.Chip.copy(alpha = 0.6f) else if (ri % 2 == 0) Ph.Deep.copy(alpha = 0.5f) else androidx.compose.ui.graphics.Color.Transparent)) {
                    (0 until n).forEach { c ->
                        Text(inline(r.getOrNull(c).orEmpty()), modifier = Modifier.width(widths[c]).padding(horizontal = 10.dp, vertical = 7.dp),
                            style = Ph.body.copy(fontSize = 13.sp, lineHeight = 18.sp,
                                fontWeight = if (ri == 0) FontWeight.SemiBold else null, color = if (ri == 0) Ph.Text else Ph.TextSoft))
                    }
                }
                if (ri == 0) Box(Modifier.width(widths.fold(0.dp) { a, b -> a + b }).height(1.dp).background(Ph.LineStrong))
            }
        }
    }
    val md = remember(header, rows) { (listOf(header, header.map { "---" }) + rows).joinToString("\n") { r -> "| " + r.joinToString(" | ") + " |" } }
    ShareRow(md, "Table", cap, Modifier.align(Alignment.End))
    }
}

/** Copy and Share (image, Markdown) for a block of the chat: a quiet row under it. */
@Composable
fun ShareRow(md: String, title: String, capture: io.github.pimobile.ui.Capture?, modifier: Modifier = Modifier) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    if (copied) androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(1400); copied = false }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Copy") {
            ctx.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("Saturn", md)); copied = true
        }.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            PhIcon(if (copied) PhIcons.Check else PhIcons.Copy, if (copied) Ph.Green else Ph.Muted, 13.dp)
            Text(if (copied) "copied" else "copy", style = Ph.monoSmall.copy(color = if (copied) Ph.Green else Ph.Muted))
        }
        Box {
            Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Share") { menu = true }.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                PhIcon(PhIcons.Share, Ph.Muted, 13.dp)
                Text("share", style = Ph.monoSmall)
            }
            io.github.pimobile.ui.ShareMenu(menu, { menu = false }) { how ->
                scope.launch { runCatching { io.github.pimobile.ui.Export.share(ctx, how, md, title, capture) }
                    .onFailure { android.widget.Toast.makeText(ctx, "Couldn't share: ${it.message}", android.widget.Toast.LENGTH_SHORT).show() } }
            }
        }
    }
}

private fun inline(s: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < s.length) {
        when {
            s.startsWith("**", i) && s.indexOf("**", i + 2) > 0 -> {
                val end = s.indexOf("**", i + 2)
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Ph.Text)) { append(s.substring(i + 2, end)) }
                i = end + 2
            }
            s[i] == '[' && Regex("^\\[([^]]+)]\\(([^)\\s]+)\\)").find(s.substring(i)) != null -> {
                val m = Regex("^\\[([^]]+)]\\(([^)\\s]+)\\)").find(s.substring(i))!!
                withLink(androidx.compose.ui.text.LinkAnnotation.Url(m.groupValues[2], androidx.compose.ui.text.TextLinkStyles(
                    SpanStyle(color = Ph.Amber, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)))) { append(m.groupValues[1]) }
                i += m.value.length
            }
            (s[i] == '*' || s[i] == '_') && io.github.pimobile.ui.italicEnd(s, i) > 0 -> {
                val end = io.github.pimobile.ui.italicEnd(s, i)
                withStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)) { append(inline(s.substring(i + 1, end))) }
                i = end + 1
            }
            s[i] == '`' && s.indexOf('`', i + 1) > 0 -> {
                val end = s.indexOf('`', i + 1)
                withStyle(SpanStyle(fontFamily = Ph.Mono, fontSize = 13.sp, color = Ph.Text, background = Ph.Chip)) {
                    append(s.substring(i + 1, end))
                }
                i = end + 1
            }
            else -> { append(s[i]); i++ }
        }
    }
}

@Composable
fun CodeBlock(code: String) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Ph.Deep)
            .border(1.dp, Ph.Line, RoundedCornerShape(12.dp))
            .horizontalScroll(rememberScrollState()).padding(12.dp)
    ) { Text(code, style = Ph.mono.copy(color = Ph.TextSoft, fontSize = 11.5.sp, lineHeight = 18.sp), softWrap = false) }
}

// ------------------------------------------------------------------- tools

/** The most useful argument of a tool call, for one-line summaries. Connector calls read as "search repositories". */
fun toolTarget(name: String, args: JSONObject): String {
    mcpCall(name, args)?.let { (server, tool) -> if (tool != null) return toolWords(tool, server) }
    return listOf("path", "command", "pattern", "url", "query").firstNotNullOfOrNull { args.optString(it).ifBlank { null } }
        ?.lineSequence()?.first() ?: args.keys().asSequence().firstOrNull()?.let { args.optString(it) }.orEmpty()
}

/** A step's name as people say it: connector calls show the service ("GitHub"), not mcp__github__…. */
fun toolName(name: String, args: JSONObject): String =
    mcpCall(name, args)?.first?.let { serviceTitle(it) } ?: name

/** (server, tool) for a connector call: pi's own mcp__server__tool names, or the mcp proxy tool of add-ons. */
private fun mcpCall(name: String, args: JSONObject): Pair<String, String?>? = when {
    name.startsWith("mcp__") -> name.removePrefix("mcp__").split("__", limit = 2).let { p ->
        p[0] to (p.getOrNull(1) ?: args.optString("tool").ifBlank { null }) }
    name == "mcp" -> {
        val tool = args.optString("tool").ifBlank { null }
        val server = args.optString("server").ifBlank { null } ?: tool?.substringBefore('_', "")?.ifBlank { null }
        server?.let { it to tool }
    }
    else -> null
}

private fun serviceTitle(server: String): String {
    val key = server.lowercase().replace('_', '-')
    return io.github.pimobile.runtime.Connectors.SUGGESTED.firstOrNull { it.name == key }?.title
        ?: key.replace('-', ' ').replaceFirstChar { it.uppercase() }
}

private fun toolWords(tool: String, server: String): String {
    val t = tool.removePrefix("mcp__").removePrefix(server + "__")
    val bare = listOf(server, server.replace('-', '_')).fold(t) { acc, s -> acc.removePrefix(s + "_") }
    return bare.replace(Regex("[_\\-]+"), " ").trim().ifBlank { t }
}

/** (+added, -removed) line counts for edit/write calls. */
fun diffStats(t: Item.Tool): Pair<Int, Int>? = when (t.name) {
    "edit" -> t.args.optJSONArray("edits")?.let { a ->
        var add = 0; var del = 0
        for (i in 0 until a.length()) a.optJSONObject(i)?.let {
            add += it.optString("newText").lines().size; del += it.optString("oldText").lines().size
        }
        add to del
    }
    "write" -> t.args.optString("content").lines().size to 0
    else -> null
}

private fun diffPreview(t: Item.Tool): List<Pair<Char, String>> {
    val out = mutableListOf<Pair<Char, String>>()
    when (t.name) {
        "edit" -> t.args.optJSONArray("edits")?.let { a ->
            for (i in 0 until a.length()) a.optJSONObject(i)?.let { e ->
                e.optString("oldText").lines().forEach { out += '-' to it }
                e.optString("newText").lines().forEach { out += '+' to it }
            }
        }
        "write" -> t.args.optString("content").lines().forEach { out += '+' to it }
    }
    return out
}

/** One tool call inside a tool panel; tap to expand output or diff. */
@Composable
fun ToolRow(t: Item.Tool, divider: Boolean) {
    var open by rememberSaveable(t.key) { mutableStateOf(false) }
    val (icon, iconColor) = when (t.state) {
        ToolState.RUNNING -> "⚙" to Ph.Amber
        ToolState.DONE -> "✓" to Ph.Cyan
        ToolState.ERROR -> "✗" to Ph.Red
    }
    Column(
        Modifier.fillMaxWidth().clickable { open = !open }.animateContentSize()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(icon, style = Ph.mono.copy(color = iconColor))
            Text(toolName(t.name, t.args), style = Ph.mono.copy(color = Ph.Text))
            Text(toolTarget(t.name, t.args), style = Ph.mono, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f))
            diffStats(t)?.let { (a, d) ->
                Text(buildAnnotatedString {
                    withStyle(SpanStyle(color = Ph.Green)) { append("+$a") }
                    if (d > 0) withStyle(SpanStyle(color = Ph.Red)) { append(" −$d") }
                }, style = Ph.mono)
            }
        }
        AnimatedVisibility(open, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            val diff = remember(t.key) { diffPreview(t) }
            Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp).horizontalScroll(rememberScrollState())) {
                if (diff.isNotEmpty()) diff.take(40).forEach { (k, l) ->
                    val c = if (k == '+') Ph.Green else Ph.Red
                    Text("$k $l", softWrap = false, style = Ph.mono.copy(color = c, fontSize = 11.5.sp, lineHeight = 18.sp),
                        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(c.copy(alpha = 0.08f)).padding(horizontal = 6.dp))
                } else Text(t.output.ifBlank { if (t.state == ToolState.RUNNING) "running…" else "(no output)" }.lines().takeLast(24).joinToString("\n"),
                    softWrap = false, style = Ph.mono.copy(color = Ph.Muted, fontSize = 11.5.sp, lineHeight = 17.sp))
            }
        }
        if (divider) Box(Modifier.fillMaxWidth().height(1.dp).background(Ph.Chip))
    }
}

/** A run of consecutive tool calls drawn as one bordered panel. */
@Composable
fun ToolPanel(tools: List<Item.Tool>) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ph.Deep)
            .border(1.dp, Ph.Line, RoundedCornerShape(14.dp))
    ) { tools.forEachIndexed { i, t -> ToolRow(t, divider = i < tools.lastIndex) } }
}

/** Shown when an installed package keeps pi from starting: name it and offer the fix. */
@androidx.compose.runtime.Composable
fun BrokenPackageBanner(modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier) {
    io.github.pimobile.ui.state.UiStore.turnedOff?.let { (spec, reason) -> TurnedOffBanner(spec, reason, modifier); return }
    val spec = io.github.pimobile.ui.state.UiStore.brokenPackage ?: return
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
    androidx.compose.foundation.layout.Column(
        modifier.fillMaxWidth().clip(shape).background(Ph.RedWash).border(1.dp, Ph.RedLine, shape).padding(14.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
    ) {
        Text("pi can't start", style = Ph.title.copy(fontSize = 14.sp, color = Ph.Red))
        Text("The package ${spec.removePrefix("npm:")} fails to load on this phone, and pi stops when an extension fails — so no task can run.",
            style = Ph.body.copy(fontSize = 13.sp))
        val busy = io.github.pimobile.ui.state.UiStore.repairing
        Text(if (busy) "Removing…" else "Remove ${spec.removePrefix("npm:")}", style = Ph.title.copy(fontSize = 14.sp, color = Ph.AmberInk),
            modifier = androidx.compose.ui.Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).background(Ph.Amber)
                .clickable(enabled = !busy) { io.github.pimobile.ui.state.UiStore.removeBroken() }.padding(horizontal = 16.dp, vertical = 10.dp))
    }
}

/** Saturn turned off an add-on's extensions because pi couldn't start with them: say which, and why. */
@androidx.compose.runtime.Composable
private fun TurnedOffBanner(spec: String, reason: String, modifier: androidx.compose.ui.Modifier) {
    val name = when {
        spec.startsWith("npm:") -> spec.removePrefix("npm:")
        spec.startsWith("file:") -> spec.substringAfterLast("/.pi/agent/extensions/")
        else -> spec.removePrefix("path:").substringBeforeLast("/extensions/").substringAfterLast('/')
    }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
    androidx.compose.foundation.layout.Column(
        modifier.fillMaxWidth().clip(shape).background(Ph.AmberWash).border(1.dp, Ph.AmberLine, shape).padding(14.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
    ) {
        Text("Turned off $name", style = Ph.title.copy(fontSize = 14.sp, color = Ph.Amber))
        Text("It stopped Saturn from starting, so Saturn switched its extension off and carried on." +
            (if (reason.isNotBlank()) " ($reason)" else ""), style = Ph.body.copy(fontSize = 13.sp), maxLines = 5)
        androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            if (spec.startsWith("npm:")) Text("Remove it", style = Ph.title.copy(fontSize = 14.sp, color = Ph.AmberInk),
                modifier = androidx.compose.ui.Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).background(Ph.Amber)
                    .clickable { io.github.pimobile.ui.state.UiStore.removeTurnedOff() }.padding(horizontal = 16.dp, vertical = 10.dp))
            Text("OK", style = Ph.title.copy(fontSize = 14.sp, color = Ph.TextSoft),
                modifier = androidx.compose.ui.Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).border(1.dp, Ph.Line, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    .clickable { io.github.pimobile.ui.state.UiStore.turnedOff = null }.padding(horizontal = 16.dp, vertical = 10.dp))
        }
    }
}
