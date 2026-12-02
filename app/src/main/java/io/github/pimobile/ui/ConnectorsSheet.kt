package io.github.pimobile.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.pimobile.runtime.Connectors
import io.github.pimobile.runtime.GitHub
import io.github.pimobile.ui.components.PhIcon
import io.github.pimobile.ui.components.PhIcons
import io.github.pimobile.ui.theme.Ph

/** Settings → Connectors: MCP servers that give Saturn tools for other apps. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ConnectorsSheet(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { Connectors.init(ctx); Connectors.opened() }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var custom by remember { mutableStateOf(false) }

    PhSheet({ Connectors.closed(); onDismiss() }) {
        Column(Modifier.fillMaxHeight(0.92f).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Connectors", style = Ph.heading)
            Text("Give Saturn tools for the apps you use: it can read and update them when you ask. " +
                "Sign-ins stay on this phone.", style = Ph.body.copy(fontSize = 13.sp))

            Connectors.message?.let { Text(it, style = Ph.monoSmall.copy(color = if (it.startsWith("Signed in")) Ph.Green else Ph.Red)) }

            // Yours
            val pending = Connectors.configured - Connectors.servers.map { it.name }.toSet()
            if (Connectors.servers.isNotEmpty() || Connectors.loading || pending.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Yours", style = Ph.title.copy(fontSize = 14.sp), modifier = Modifier.weight(1f))
                    Text(if (Connectors.loading) "checking…" else "check again", style = Ph.mono.copy(color = Ph.Cyan, fontSize = 12.sp),
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = !Connectors.loading) { Connectors.refresh() }.padding(6.dp))
                }
                Connectors.servers.filter { it.name in Connectors.configured }.forEach { s -> ServerCard(s) }
                pending.forEach { n -> Text("$n · connecting…", style = Ph.monoSmall, modifier = Modifier.padding(start = 4.dp)) }
            }

            // Add
            Text("Add a connector", style = Ph.title.copy(fontSize = 14.sp), modifier = Modifier.padding(top = 6.dp))
            // Every suggestion keeps its place; added ones just say so (chips used to reflow under your finger).
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Connectors.SUGGESTED.forEach { sg ->
                    val added = sg.name in Connectors.configured
                    Column(Modifier.clip(RoundedCornerShape(12.dp)).background(Ph.Ground)
                        .border(1.dp, if (added) Ph.Green.copy(alpha = 0.5f) else Ph.Line, RoundedCornerShape(12.dp))
                        .clickable(enabled = !added) {
                            error = if (sg.github && GitHub.user == null) "Sign in to GitHub first (Settings → GitHub)"
                            else Connectors.add(sg.name, sg.url, github = sg.github, description = sg.what)
                        }.padding(horizontal = 12.dp, vertical = 9.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (added) Text("✓", style = Ph.mono.copy(color = Ph.Green, fontSize = 12.sp)) else PhIcon(PhIcons.Plus, Ph.Amber, 12.dp)
                            Text(sg.title, style = Ph.title.copy(fontSize = 13.sp, color = if (added) Ph.Muted else Ph.Text))
                        }
                        Text(if (added) "Added" else sg.what, style = Ph.monoSmall.copy(fontSize = 10.sp), maxLines = 1)
                    }
                }
            }
            error?.let { Text(it, style = Ph.monoSmall.copy(color = Ph.Red)) }

            Text(if (custom) "Any other connector" else "Another one (Composio, Zapier, your own…)",
                style = Ph.mono.copy(color = Ph.Cyan, fontSize = 12.5.sp),
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { custom = !custom }.padding(vertical = 6.dp))
            AnimatedVisibility(custom) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Paste the MCP address the service gives you (it usually ends in /mcp). If it asks you to sign in, " +
                        "Saturn opens the page for you. Only add services you trust: Saturn can act in them for you.",
                        style = Ph.body.copy(fontSize = 12.5.sp, color = Ph.Muted))
                    Field(name, { name = it; error = null }, "name, e.g. composio")
                    Field(url, { url = it.trim(); error = null }, "https://…/mcp")
                    Field(token, { token = it; error = null }, "API key (only if it gave you one)", secret = true)
                    Box(Modifier.fillMaxWidth().heightIn(min = 46.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (name.isNotBlank() && url.isNotBlank()) Ph.Amber else Ph.Chip)
                        .clickable(enabled = name.isNotBlank() && url.isNotBlank()) {
                            error = Connectors.add(name, url, token)
                            if (error == null) { name = ""; url = ""; token = ""; custom = false }
                        }, contentAlignment = Alignment.Center) {
                        Text("Add", style = Ph.title.copy(fontSize = 14.sp,
                            color = if (name.isNotBlank() && url.isNotBlank()) Ph.AmberInk else Ph.Muted))
                    }
                }
            }
            Text("Saturn looks up a connector's tools when a task needs them. Chats pick up changes once you close this screen.",
                style = Ph.monoSmall.copy(fontSize = 11.sp), modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
        }
    }
}

@Composable
private fun ServerCard(s: Connectors.Server) {
    var armed by remember { mutableStateOf(false) }
    var showTools by remember { mutableStateOf(false) }
    val (dot, status) = when {
        !s.enabled -> Ph.Muted to "Off"
        s.state == "connected" -> Ph.Green to "Connected · ${s.tools.size} tool${if (s.tools.size == 1) "" else "s"}"
        s.state == "needs-auth" -> Ph.Amber to "Needs sign-in"
        else -> Ph.Red to (s.error ?: s.state.ifBlank { "Not connected" })
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ph.Ground).border(1.dp, Ph.Line, RoundedCornerShape(14.dp))
        .padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
            Column(Modifier.weight(1f)) {
                Text(s.name, style = Ph.title.copy(fontSize = 15.sp))
                Text(status, style = Ph.monoSmall.copy(fontSize = 11.sp, color = if (dot == Ph.Red) Ph.Red else Ph.TextBody),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.clip(RoundedCornerShape(14.dp)).clickable { Connectors.setEnabled(s.name, !s.enabled) }) { Toggle(s.enabled) }
        }
        s.description?.let { Text(it, style = Ph.body.copy(fontSize = 12.5.sp, color = Ph.Muted)) }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (s.enabled && s.state == "needs-auth") {
                val waiting = Connectors.signingIn == s.name
                Text(if (waiting) "waiting… cancel" else "Sign in",
                    style = Ph.mono.copy(fontSize = 12.5.sp, color = if (waiting) Ph.Muted else Ph.AmberInk),
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(if (waiting) Color.Transparent else Ph.Amber)
                        .clickable { if (waiting) Connectors.cancelSignIn() else Connectors.signIn(s.name) }
                        .padding(horizontal = 12.dp, vertical = 7.dp))
            }
            if (s.tools.isNotEmpty()) Text(if (showTools) "hide tools" else "tools", style = Ph.mono.copy(fontSize = 12.sp, color = Ph.Cyan),
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { showTools = !showTools }.padding(8.dp))
            Box(Modifier.weight(1f))
            Text(if (armed) "remove?" else "remove", style = Ph.mono.copy(fontSize = 12.sp, color = Ph.Red),
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { if (armed) Connectors.remove(s.name) else armed = true }.padding(8.dp))
        }
        AnimatedVisibility(showTools) {
            Text(s.tools.joinToString("  ·  "), style = Ph.monoSmall.copy(fontSize = 11.sp, color = Ph.TextSoft))
        }
    }
}
