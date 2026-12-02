package io.github.pimobile.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.pimobile.ui.components.PhIcon
import io.github.pimobile.ui.components.PhIcons
import io.github.pimobile.ui.state.Item
import io.github.pimobile.ui.theme.Ph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

/**
 * Files Saturn saved to Artifacts during this stretch of work, as cards under the
 * work: tap one to open it right here. Cards for files made while you watch arrive
 * with a little show (rise, pop, sparks, a sweep of light); reopened chats show them still.
 */
@Composable
internal fun MadeFiles(tools: List<Item.Tool>) {
    val entries = tools.flatMap { t -> t.made.map { t to it } }.asReversed().distinctBy { it.second.path }.asReversed()
    val removed = remember { mutableStateListOf<String>() }
    val shown = entries.filter { it.second.path !in removed }
    if (shown.isEmpty()) return
    var open by remember { mutableStateOf<File?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        shown.take(4).forEachIndexed { i, (t, f) ->
            MadeCard(f, live = t.madeLive, delayMs = i * 140L, onPlayed = { t.madeLive = false }) { open = f }
        }
        if (shown.size > 4) Text("+${shown.size - 4} more in Artifacts", style = Ph.monoSmall.copy(color = Ph.Muted),
            modifier = Modifier.padding(start = 6.dp))
    }
    open?.let { f ->
        Dialog({ open = null }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            ArtifactViewer(f) { if (!f.exists()) removed += f.path; open = null }
        }
    }
}

@Composable
private fun MadeCard(f: File, live: Boolean, delayMs: Long, onPlayed: () -> Unit, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val enter = remember { Animatable(if (live) 0f else 1f) }
    val sweep = remember { Animatable(if (live) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (!live) return@LaunchedEffect
        delay(delayMs)
        launch { enter.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 180f)) }
        delay(160)
        sweep.animateTo(1f, tween(1500, easing = FastOutSlowInEasing))
        onPlayed()
    }
    val glow = 1f - sweep.value
    val ext = f.extension.lowercase()

    Row(
        Modifier.fillMaxWidth()
            .graphicsLayer {
                val e = enter.value
                alpha = e.coerceIn(0f, 1f)
                translationY = (1f - e) * 28.dp.toPx()
                scaleX = 0.92f + 0.08f * e; scaleY = scaleX
            }
            // A warm halo while it's new.
            .drawBehind {
                if (glow > 0f) for (k in 1..3) {
                    val g = k * 3.dp.toPx()
                    drawRoundRect(Ph.Amber.copy(alpha = 0.10f * glow / k), Offset(-g, -g),
                        androidx.compose.ui.geometry.Size(size.width + 2 * g, size.height + 2 * g), CornerRadius(16.dp.toPx() + g))
                }
            }
            .clip(shape).background(Ph.Surface)
            .border(1.dp, lerp(Ph.Line, Ph.Amber, 0.7f * glow), shape)
            // One sweep of light across the card.
            .drawWithContent {
                drawContent()
                val s = sweep.value
                if (s > 0f && s < 1f) {
                    val w = size.width
                    val x = -0.3f * w + 1.6f * w * s
                    drawRect(Brush.linearGradient(listOf(Color.Transparent, Ph.Amber.copy(alpha = 0.20f), Color.Transparent),
                        start = Offset(x - 0.22f * w, 0f), end = Offset(x + 0.22f * w, size.height)))
                }
            }
            .clickable(onClickLabel = "Open ${f.name}") { onOpen() }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The file's tile, popping in with a burst of sparks.
        Box(Modifier.size(52.dp).drawBehind {
            val s = sweep.value
            if (live && s < 1f && s > 0f) for (k in 0 until 8) {
                val a = Math.toRadians(k * 45.0 + 20.0)
                val r = 22.dp.toPx() + 30.dp.toPx() * s
                val c = center + Offset((cos(a) * r).toFloat(), (sin(a) * r).toFloat())
                drawCircle(if (k % 2 == 0) Ph.Amber else Ph.Cyan, radius = 2.4.dp.toPx() * (1f - s) + 0.6f, center = c,
                    alpha = (1f - s).coerceIn(0f, 1f))
            }
        }, contentAlignment = Alignment.Center) {
            Box(Modifier.size(52.dp)
                .graphicsLayer {
                    val e = enter.value
                    scaleX = 0.4f + 0.6f * e; scaleY = scaleX
                    rotationZ = (1f - e) * -16f
                }
                .clip(RoundedCornerShape(12.dp)).background(Ph.Deep).border(1.dp, Ph.Line, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center) {
                if (ext in IMAGE) {
                    val bmp by produceState<android.graphics.Bitmap?>(null, f.path, f.lastModified()) {
                        value = withContext(Dispatchers.IO) {
                            runCatching {
                                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                BitmapFactory.decodeFile(f.path, o)
                                o.inSampleSize = maxOf(1, maxOf(o.outWidth, o.outHeight) / 160)
                                o.inJustDecodeBounds = false
                                BitmapFactory.decodeFile(f.path, o)
                            }.getOrNull()
                        }
                    }
                    bmp?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                } else if (ext == "html" || ext == "htm") PhIcon(PhIcons.Globe, kindColor(f), 22.dp)
                else Text(ext.uppercase().ifBlank { "FILE" }.take(4),
                    style = Ph.mono.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = kindColor(f)))
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(f.name, style = Ph.title.copy(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(top = 2.dp)) {
                PhIcon(PhIcons.Sparkle, Ph.Amber, 11.dp)
                Text("Artifact · ${size(f)}", style = Ph.monoSmall.copy(fontSize = 11.sp), maxLines = 1)
            }
        }
        Row(Modifier.clip(RoundedCornerShape(10.dp)).background(Ph.AmberWash).border(1.dp, Ph.AmberLine, RoundedCornerShape(10.dp))
            .padding(horizontal = 11.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("Open", style = Ph.mono.copy(fontSize = 12.sp, color = Ph.Amber, fontWeight = FontWeight.SemiBold))
        }
    }
}
