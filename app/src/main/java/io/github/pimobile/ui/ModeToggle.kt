package io.github.pimobile.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.pimobile.runtime.TaskManager
import io.github.pimobile.ui.components.PhIcon
import io.github.pimobile.ui.components.PhIcons
import io.github.pimobile.ui.components.PulseDot
import io.github.pimobile.ui.state.UiStore
import io.github.pimobile.ui.state.UiStore.Mode
import io.github.pimobile.ui.state.buzz
import io.github.pimobile.ui.theme.Ph

/** The colour of a mode, chosen in Settings → Appearance (amber for everyday and violet for code by default). */
val Mode.tint get() = (if (this == Mode.CODING) Ph.codeAccent else Ph.dailyAccent).let { Color(if (Ph.paper) it.page else it.dark) }
val Mode.label get() = if (this == Mode.CODING) "Coding" else "Everyday"
fun Mode.other() = if (this == Mode.CODING) Mode.EVERYDAY else Mode.CODING

private val SEG = 66.dp
private val H = 32.dp

/**
 * Home's switch between everyday work and coding: a lit thumb that slides (with a little spring) under the
 * mode you're in. Tap either side. A dot on the other side means a chat there is working.
 */
@Composable
fun ModeToggle(modifier: Modifier = Modifier) {
    val view = LocalView.current
    val mode = UiStore.mode
    val coding = mode == Mode.CODING
    val x by animateDpAsState(if (coding) SEG else 0.dp, spring(dampingRatio = 0.72f, stiffness = 520f), label = "thumb")
    val tint by animateColorAsState(mode.tint, tween(260), label = "tint")
    val busyElsewhere = UiStore.tasks.any { it.status == TaskManager.Status.RUNNING && UiStore.modeOf(it) != mode }
    fun pick(m: Mode) {
        if (m == mode) return
        view.buzz(android.view.HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
        UiStore.switchMode(m)
    }
    Box(modifier.height(H).width(SEG * 2).clip(RoundedCornerShape(H / 2)).background(Ph.Surface)
        .border(1.dp, Ph.Line, RoundedCornerShape(H / 2))
        .semantics { contentDescription = "Mode"; stateDescription = mode.label }) {
        // The thumb: a soft wash of the mode's colour with a brighter rim and a glow along its top edge.
        Box(Modifier.offset(x = x).width(SEG).fillMaxHeight().padding(3.dp)
            .drawBehind {
                val r = CornerRadius(size.height / 2)
                drawRoundRect(tint.copy(alpha = 0.16f), cornerRadius = r)
                drawRoundRect(Brush.verticalGradient(listOf(tint.copy(alpha = 0.22f), androidx.compose.ui.graphics.Color.Transparent)),
                    cornerRadius = r)
                drawRoundRect(tint.copy(alpha = 0.55f), cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            })
        Row(Modifier.fillMaxHeight()) {
            for (m in Mode.entries) {
                val on = m == mode
                val c by animateColorAsState(if (on) m.tint else Ph.Muted, tween(220), label = "seg")
                Row(Modifier.width(SEG).fillMaxHeight()
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Tab,
                        onClickLabel = "Switch to ${m.label}") { pick(m) },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    PhIcon(if (m == Mode.CODING) PhIcons.Code else PhIcons.Sparkle, c, 13.dp)
                    Text(if (m == Mode.CODING) "Code" else "Daily",
                        style = Ph.monoSmall.copy(color = c, fontSize = 11.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal),
                        modifier = Modifier.padding(start = 5.dp))
                    if (!on && busyElsewhere) Box(Modifier.padding(start = 4.dp)) { PulseDot(m.tint, 5) }
                }
            }
        }
    }
}

/**
 * The composer's plan switch in coding chats. Off: a quiet outline like the thinking chip. On: lit in the coding
 * colour, so it's clear Saturn will only look around and propose a plan.
 */
@Composable
fun PlanChip(on: Boolean, onClick: () -> Unit) {
    val view = LocalView.current
    val accent = Mode.CODING.tint
    val c by animateColorAsState(if (on) accent else Ph.TextSoft, tween(200), label = "plan")
    Row(Modifier.height(38.dp).clip(RoundedCornerShape(19.dp))
        .background(if (on) accent.copy(alpha = 0.14f) else androidx.compose.ui.graphics.Color.Transparent)
        .border(1.dp, if (on) accent.copy(alpha = 0.6f) else Ph.Line, RoundedCornerShape(19.dp))
        .clickable(onClickLabel = if (on) "Turn off plan mode" else "Plan first") {
            view.buzz(android.view.HapticFeedbackConstants.CLOCK_TICK); onClick() }
        .semantics { stateDescription = if (on) "Plan mode on" else "Plan mode off" }
        .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PhIcon(PhIcons.Check, c, 13.dp)
        Text("plan", style = Ph.mono.copy(fontSize = 12.sp, color = c, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal))
    }
}
