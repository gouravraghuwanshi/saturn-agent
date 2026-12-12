package io.github.pimobile.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import io.github.pimobile.BuildConfig
import io.github.pimobile.ui.theme.Ph

/**
 * "What's new in Saturn x.y": once, on the first launch after an update (not after a fresh install).
 * The text is this version's store changelog (BuildConfig.WHATS_NEW), one line per sentence.
 */
@Composable
fun WhatsNewPopup() {
    val ctx = LocalContext.current
    var show by remember { mutableStateOf(shouldShow(ctx)) }
    if (!show) return
    fun done() { show = false; ctx.getSharedPreferences("whats-new", Context.MODE_PRIVATE).edit().putInt("seen", BuildConfig.VERSION_CODE).apply() }
    val lines = remember { points(BuildConfig.WHATS_NEW) }
    Dialog(onDismissRequest = { done() }) {
        val shape = RoundedCornerShape(24.dp)
        Column(Modifier.fillMaxWidth().clip(shape).background(Ph.Surface).border(1.dp, Ph.LineStrong, shape).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SaturnMark(Modifier.size(width = 44.dp, height = 30.dp))
                Column {
                    Text("What's new", style = Ph.heading.copy(fontSize = 22.sp))
                    Text("Saturn ${BuildConfig.VERSION_NAME}", style = Ph.monoSmall)
                }
            }
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                lines.forEach { l ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("•", style = Ph.body.copy(fontSize = 14.sp, color = Ph.Amber))
                        Text(l, style = Ph.body.copy(fontSize = 14.sp, lineHeight = 20.sp, color = Ph.TextSoft))
                    }
                }
            }
            Box(Modifier.fillMaxWidth().heightIn(min = 46.dp).clip(RoundedCornerShape(14.dp)).background(Ph.Amber).clickable { done() },
                contentAlignment = Alignment.Center) {
                Text("Got it", style = Ph.title.copy(fontSize = 15.sp, color = Ph.AmberInk))
            }
        }
    }
}

private fun shouldShow(ctx: Context): Boolean {
    if (BuildConfig.WHATS_NEW.isBlank()) return false
    val prefs = ctx.getSharedPreferences("whats-new", Context.MODE_PRIVATE)
    val seen = prefs.getInt("seen", -1)
    if (seen >= BuildConfig.VERSION_CODE) return false
    val info = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0) }.getOrNull()
    // A fresh install has nothing "new": remember this version quietly.
    if (seen == -1 && info != null && info.firstInstallTime == info.lastUpdateTime) {
        prefs.edit().putInt("seen", BuildConfig.VERSION_CODE).apply(); return false
    }
    return true
}

/** "Saturn 1.2.7. Did A. Did B." → ["Did A.", "Did B."] */
private fun points(text: String): List<String> =
    text.trim().replace(Regex("^Saturn [0-9.]+\\.\\s*"), "").split(Regex("(?<=[.!])\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
