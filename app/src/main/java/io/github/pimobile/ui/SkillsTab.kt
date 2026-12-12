package io.github.pimobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.pimobile.store.SkillStore
import io.github.pimobile.ui.components.PulseDot
import io.github.pimobile.ui.state.UiStore
import io.github.pimobile.ui.theme.Ph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The Skills side of the Store: skills from the Saturn skills repo, and the ones on this phone. */
@Composable
fun SkillsTab(modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val rt = UiStore.runtime
    var store by remember { mutableStateOf<List<SkillStore.Skill>?>(null) }
    var local by remember { mutableStateOf(SkillStore.local(rt)) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<SkillStore.Skill?>(null) }
    var openLocal by remember { mutableStateOf<SkillStore.Local?>(null) }
    var builtins by remember { mutableStateOf<List<io.github.pimobile.runtime.PiRuntime.BuiltinSkill>>(emptyList()) }
    var removed by remember { mutableStateOf(rt.disabledSkills()) }
    var openBuiltin by remember { mutableStateOf<io.github.pimobile.runtime.PiRuntime.BuiltinSkill?>(null) }
    LaunchedEffect(Unit) { builtins = withContext(Dispatchers.IO) { rt.builtinSkills() } }
    fun toggle(b: io.github.pimobile.runtime.PiRuntime.BuiltinSkill, on: Boolean) {
        busy = b.name
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { rt.setSkillEnabled(b, on) } }.onFailure { error = "${b.name}: ${it.message}" }
            removed = rt.disabledSkills()
            UiStore.clearCommands()
            io.github.pimobile.runtime.TaskManager.dropSpare() // the ready-to-go chat was started with the old set
            busy = null
        }
    }
    val uri = LocalUriHandler.current

    suspend fun reload() {
        error = null
        runCatching { withContext(Dispatchers.IO) { SkillStore.fetch() } }
            .onSuccess { store = it }.onFailure { error = "Couldn't reach the Skill Store (${it.message})"; if (store == null) store = emptyList() }
        local = withContext(Dispatchers.IO) { SkillStore.local(rt) }
    }
    LaunchedEffect(Unit) { reload() }

    fun change(name: String, work: () -> Unit) {
        busy = name
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { work() } }.onFailure { error = "$name: ${it.message}" }
            local = withContext(Dispatchers.IO) { SkillStore.local(rt) }
            UiStore.clearCommands() // the / menu picks the skill up (or drops it)
            busy = null
        }
    }
    val installed = local.associateBy { it.name }
    val yours = local.filter { !it.fromStore }

    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Skills teach Saturn how to do a job well. Until a task needs one, it costs only its one-line description.",
                style = Ph.body.copy(fontSize = 13.sp, lineHeight = 19.sp, color = Ph.TextSoft))
        }
        error?.let { item { Text(it, style = Ph.body.copy(fontSize = 13.sp, color = Ph.Red)) } }
        if (builtins.isNotEmpty()) item { Text("BUILT INTO SATURN", style = Ph.label, modifier = Modifier.padding(top = 6.dp)) }
        items(builtins, key = { "b-" + it.name }) { b ->
            val off = b.name in removed
            SkillCard(b.name, b.description, onOpen = { openBuiltin = b }) {
                when {
                    busy == b.name -> PulseDot(Ph.Amber, 7)
                    off -> Pill("Install", primary = true) { toggle(b, true) }
                    else -> Text("✓ installed", style = Ph.monoSmall.copy(color = Ph.Green))
                }
            }
        }
        item { Text("SKILL STORE", style = Ph.label, modifier = Modifier.padding(top = 10.dp)) }
        val s = store
        if (s == null) item { Row(Modifier.padding(8.dp)) { PulseDot(Ph.Amber) } }
        else if (s.isEmpty() && error == null) item { Text("No skills in the store yet.", style = Ph.body.copy(color = Ph.Muted)) }
        else items(s, key = { "s-" + it.name }) { k ->
            val have = installed[k.name]
            val update = have != null && SkillStore.newer(k.version, have.version)
            SkillCard(k.name, k.description, onOpen = { open = k }) {
                when {
                    busy == k.name -> PulseDot(Ph.Amber, 7)
                    have == null -> Pill("Install", primary = true) { change(k.name) { SkillStore.install(rt, k) } }
                    update -> Pill("Update", primary = true) { change(k.name) { SkillStore.install(rt, k) } }
                    else -> Text("✓ installed", style = Ph.monoSmall.copy(color = Ph.Green))
                }
            }
        }
        item { Text("YOURS", style = Ph.label, modifier = Modifier.padding(top = 10.dp)) }
        if (yours.isEmpty()) item {
            Text("Skills you make show up here. In any chat, tap ⋯ → Save as skill and Saturn writes one from what worked.",
                style = Ph.body.copy(fontSize = 13.sp, lineHeight = 19.sp, color = Ph.Muted))
        }
        items(yours, key = { "y-" + it.name }) { k ->
            SkillCard(k.name, k.description, onOpen = { openLocal = k }) {
                if (busy == k.name) PulseDot(Ph.Amber, 7) else Text("on this phone", style = Ph.monoSmall)
            }
        }
        item {
            Text("Add skills to the store: ${SkillStore.REPO_URL.removePrefix("https://")}", style = Ph.monoSmall.copy(color = Ph.Cyan),
                modifier = Modifier.padding(top = 12.dp).clip(RoundedCornerShape(8.dp)).clickable { runCatching { uri.openUri(SkillStore.REPO_URL) } }
                    .padding(vertical = 6.dp))
        }
    }

    open?.let { k ->
        var text by remember(k.name) { mutableStateOf<String?>(null) }
        LaunchedEffect(k.name) { text = runCatching { withContext(Dispatchers.IO) { SkillStore.readme(k) } }.getOrElse { "Couldn't load it: ${it.message}" } }
        val have = installed[k.name]
        SkillSheet(k.name, "v${k.version} · from the Skill Store", text, onDismiss = { open = null }) {
            if (have == null || SkillStore.newer(k.version, have.version))
                Pill(if (have == null) "Install" else "Update", primary = true) { change(k.name) { SkillStore.install(rt, k) }; open = null }
            if (have != null) Pill("Remove", danger = true) { change(k.name) { SkillStore.remove(rt, k.name) }; open = null }
        }
    }
    openBuiltin?.let { b ->
        val text = remember(b.name) { rt.builtinSkillText(b) }
        val off = b.name in removed
        SkillSheet(b.name, "built into Saturn · " + (if (b.group == "common") "every chat" else "Daily chats") +
            if (off) " · removed" else "", text, onDismiss = { openBuiltin = null }) {
            if (off) Pill("Install", primary = true) { toggle(b, true); openBuiltin = null }
            else Pill("Remove", danger = true) { toggle(b, false); openBuiltin = null }
        }
    }
    openLocal?.let { k ->
        val text = remember(k.name) { runCatching { java.io.File(k.dir, "SKILL.md").readText() }.getOrNull() }
        var confirm by remember(k.name) { mutableStateOf(false) }
        SkillSheet(k.name, "on this phone · ${k.dir.path.substringAfter("/files/home/").let { "~/$it" }}", text, onDismiss = { openLocal = null }) {
            Pill(if (confirm) "Tap again to delete" else "Delete", danger = true) {
                if (confirm) { change(k.name) { SkillStore.remove(rt, k.name) }; openLocal = null } else confirm = true
            }
        }
    }
}

@Composable
private fun SkillCard(name: String, description: String, onOpen: () -> Unit, action: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Ph.Surface).border(1.dp, Ph.Line, shape).clickable { onOpen() }
        .padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = Ph.title.copy(fontFamily = Ph.Mono, fontSize = 15.sp), modifier = Modifier.weight(1f),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            action()
        }
        if (description.isNotBlank()) Text(description, style = Ph.body.copy(fontSize = 13.sp, lineHeight = 19.sp, color = Ph.TextSoft),
            maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SkillSheet(name: String, sub: String, text: String?, onDismiss: () -> Unit, actions: @Composable () -> Unit) {
    PhSheet(onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(name, style = Ph.title.copy(fontFamily = Ph.Mono, fontSize = 17.sp))
            Text(sub, style = Ph.monoSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
            if (text == null) Row { PulseDot(Ph.Amber) }
            else SelectionContainer {
                Text(text, style = Ph.mono.copy(fontSize = 12.sp, lineHeight = 18.sp, color = Ph.TextSoft), modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp)).background(Ph.Ground).padding(12.dp))
            }
            Box(Modifier.padding(4.dp))
        }
    }
}

@Composable
private fun Pill(label: String, primary: Boolean = false, danger: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = 34.dp).clip(RoundedCornerShape(10.dp)).background(if (primary) Ph.Amber else Color.Transparent)
        .border(1.dp, if (primary) Ph.Amber else Ph.LineStrong, RoundedCornerShape(10.dp)).clickable { onClick() }
        .padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        Text(label, style = Ph.body.copy(fontSize = 13.sp, color = when { primary -> Ph.AmberInk; danger -> Ph.Red; else -> Ph.TextSoft }))
    }
}
