package io.github.pimobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.pimobile.ui.state.buzz
import io.github.pimobile.device.Device
import io.github.pimobile.runtime.Computers
import io.github.pimobile.runtime.Diagnostics
import io.github.pimobile.runtime.GitHub
import io.github.pimobile.ui.components.PhIcon
import io.github.pimobile.ui.components.PhIcons
import io.github.pimobile.ui.state.Control
import io.github.pimobile.ui.state.UiStore
import io.github.pimobile.ui.theme.Ph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings: grouped cards of one-line rows. Anything that needs explaining
 * opens its own screen from the row instead of crowding the list.
 */
@Composable
fun SettingsSheet(onDismiss: () -> Unit) {
    var open by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { GitHub.refresh() }
    val version = remember { runCatching { UiStore.app.packageManager.getPackageInfo(UiStore.app.packageName, 0).versionName }.getOrNull() ?: "" }

    PhSheet(onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            Text("Settings", style = Ph.heading.copy(fontSize = 26.sp), modifier = Modifier.padding(start = 20.dp, top = 4.dp, bottom = 6.dp))

            Group("AI") {
                val signedIn = Control.signedIn.sorted()
                Item(PhIcons.Key, "Accounts & API keys",
                    signedIn.joinToString(" · ").ifEmpty { "Not connected yet" },
                    tint = Ph.Amber, subColor = if (signedIn.isEmpty()) Ph.Amber else Ph.TextBody) { open = "login" }
                Divider()
                Item(PhIcons.Sparkle, "Default model", UiStore.model?.substringAfter('/') ?: "Chosen automatically", tint = Ph.Amber) { open = "model" }
                Divider()
                Item(PhIcons.Book, "Memory", if (Memory.on) Memory.items().size.let { n -> if (n == 0) "Nothing remembered yet" else "$n thing${if (n == 1) "" else "s"} Saturn remembers about you" } else "Off",
                    tint = Ph.Amber) { open = "memory" }
                Divider()
                Item(PhIcons.Clock, "Usage", "What you've spent and how many tokens, by model and task", tint = Ph.Amber) { UiStore.openRequest = USAGE; onDismiss() }
                Divider()
                Item(PhIcons.Speaker, "Voice", "Your phone's voice · " + String.format(java.util.Locale.US, "%.2f", io.github.pimobile.device.Voice.speed).trimEnd('0').trimEnd('.') + "x",
                    tint = Ph.Amber) { open = "voice" }
            }

            Group("Connections") {
                Item(PhIcons.Branch, "GitHub", GitHub.user?.let { "Signed in as $it" } ?: "Not connected",
                    subColor = if (GitHub.user != null) Ph.Green else Ph.TextBody) { open = "github" }
                Divider()
                val cctx = androidx.compose.ui.platform.LocalContext.current
                val connectors = remember(open) { io.github.pimobile.runtime.Connectors.init(cctx); io.github.pimobile.runtime.Connectors.configuredCount() }
                Item(PhIcons.Cube, "Connectors", if (connectors == 0) "Notion, GitHub, Linear and more for Saturn to use"
                    else "$connectors connector${if (connectors == 1) "" else "s"}") { open = "connectors" }
                Divider()
                Item(PhIcons.Terminal, "Your computers",
                    Computers.hosts.joinToString(" · ") { it.alias }.ifEmpty { "Work on a laptop or server over SSH" }) { open = "computers" }
            }

            Group("Phone") {
                var features by remember { mutableStateOf(Device.enabled) }
                Toggle(PhIcons.Sparkle, "Phone features", "Torch, camera, location…", features) {
                    features = it; Device.enabled = it
                }
                if (features) { Divider(); Item(PhIcons.Lock, "Permissions", "What Saturn may use") { open = "permissions" } }
            }

            Group("Home") {
                var openNew by remember { mutableStateOf(UiStore.openNewTasks) }
                Toggle(PhIcons.Send, "Open new tasks", "Go straight into the chat after you send", openNew) {
                    openNew = it; UiStore.openNewTasks = it
                }
                Divider()
                var haptics by remember { mutableStateOf(UiStore.haptics) }
                val view = androidx.compose.ui.platform.LocalView.current
                Toggle(PhIcons.Vibrate, "Haptics", "Little vibrations on taps, swipes and finished tasks", haptics) {
                    haptics = it; UiStore.haptics = it
                    if (it) view.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
                }
            }

            Group("Appearance") {
                Toggle(PhIcons.Sparkle, "Pure black", "True black, saves battery", Ph.amoled) { UiStore.setAmoled(it) }
                Divider()
                AccentPicker(UiStore.Mode.EVERYDAY)
                AccentPicker(UiStore.Mode.CODING)
            }

            Group("Your data") {
                Item(PhIcons.Archive, "Backup & restore", "Chats, routines and settings in one file") { open = "backup" }
            }

            Group("Advanced") {
                var runScripts by remember { mutableStateOf(UiStore.runtime.runScripts) }
                Toggle(PhIcons.Terminal, "Run scripts directly", "For scripts and npx tools", runScripts) {
                    runScripts = it; UiStore.runtime.runScripts = it
                    io.github.pimobile.runtime.TaskManager.restartIdle(); Control.restart()
                }
                Divider()
                Item(PhIcons.Check, "Check Saturn's tools", "node, git, curl, gh, ssh…") { open = "diagnostics" }
            }

            if (io.github.pimobile.runtime.Updater.supported) Group("Updates") { UpdateRows() }

            Group("About") {
                Item(PhIcons.Lock, "Privacy", "What stays on your phone") { open = "privacy" }
                Divider()
                Item(PhIcons.Info, "About Saturn", "Version $version · open source") { open = "about" }
            }
        }
    }

    when (open) {
        "login" -> LoginSheet { open = null }
        "model" -> ModelSheet(null) { open = null }
        "voice" -> VoiceSheet { open = null }
        "memory" -> MemorySheet { open = null }
        "github" -> GitHubSheet { open = null }
        "computers" -> ComputersSheet { open = null }
        "connectors" -> ConnectorsSheet { open = null }
        "permissions" -> PermissionsSheet { open = null }
        "diagnostics" -> DiagnosticsSheet { open = null }
        "backup" -> BackupSheet { open = null }
        "privacy" -> PhSheet({ open = null }) {
            Column(Modifier.verticalScroll(rememberScrollState())) { SheetTitle("Privacy"); Privacy(); Box(Modifier.size(12.dp)) }
        }
        "about" -> PhSheet({ open = null }) {
            Column(Modifier.verticalScroll(rememberScrollState())) { SheetTitle("About"); About() }
        }
    }
}

// ------------------------------------------------------------- sub-screens

@Composable
private fun PermissionsSheet(onDismiss: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1000); tick++ } } // reflect grants made in Android's dialog
    val perms = buildList {
        add(Triple(PhIcons.Camera, "Camera", android.Manifest.permission.CAMERA))
        add(Triple(PhIcons.Mic, "Microphone", android.Manifest.permission.RECORD_AUDIO))
        add(Triple(PhIcons.External, "Location", android.Manifest.permission.ACCESS_FINE_LOCATION))
        add(Triple(PhIcons.Folder, "Contacts", android.Manifest.permission.READ_CONTACTS))
        if (android.os.Build.VERSION.SDK_INT >= 33) add(Triple(PhIcons.Info, "Notifications", android.Manifest.permission.POST_NOTIFICATIONS))
        if (android.os.Build.VERSION.SDK_INT >= 37) add(Triple(PhIcons.External, "Local network", Device.LOCAL_NETWORK))
    }
    PhSheet(onDismiss) {
        SheetTitle("Permissions", "Android asks you the first time Saturn needs each one. Tap to ask now, or to change it.")
        Group(null) {
            perms.forEachIndexed { i, (icon, label, perm) ->
                if (i > 0) Divider()
                val granted = remember(tick) { Device.granted(perm) ||
                    perm == android.Manifest.permission.ACCESS_FINE_LOCATION && Device.granted(android.Manifest.permission.ACCESS_COARSE_LOCATION) }
                Item(icon, label, null, trailing = {
                    Text(if (granted) "Allowed" else "Ask first", style = Ph.monoSmall.copy(color = if (granted) Ph.Green else Ph.Muted))
                }) {
                    // After two "Don't allow"s Android stops asking; the app's settings page always works.
                    if (granted) ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.fromParts("package", ctx.packageName, null)))
                    else io.github.pimobile.device.Permissions.request(perm)
                }
            }
        }
        Group(null) {
            val dnd = remember(tick) { Device.dndAccess() }
            Item(PhIcons.Lock, "Do Not Disturb access", "Lets Saturn take the phone off silent, e.g. a scheduled unmute", trailing = {
                Text(if (dnd) "Allowed" else "Off", style = Ph.monoSmall.copy(color = if (dnd) Ph.Green else Ph.Muted))
            }) {
                runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
            }
        }
        // Special access only Android's own screens can grant (the phone's files, brightness, installing apps).
        Group(null) {
            fun open(action: String) = runCatching { ctx.startActivity(android.content.Intent(action, android.net.Uri.parse("package:" + ctx.packageName))) }
            val files = remember(tick) { io.github.pimobile.device.Extras.storageGranted() }
            LaunchedEffect(files) { if (files) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { io.github.pimobile.device.Extras.linkStorage() } }
            Item(PhIcons.Folder, "Files on this phone", "Downloads, photos and documents, in ~/storage", trailing = {
                Text(if (files) "Allowed" else "Off", style = Ph.monoSmall.copy(color = if (files) Ph.Green else Ph.Muted))
            }) {
                if (android.os.Build.VERSION.SDK_INT >= 30) open(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                else io.github.pimobile.device.Permissions.request(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
            Divider()
            val write = remember(tick) { android.provider.Settings.System.canWrite(ctx) }
            Item(PhIcons.Sparkle, "Modify system settings", "Lets Saturn change screen brightness", trailing = {
                Text(if (write) "Allowed" else "Off", style = Ph.monoSmall.copy(color = if (write) Ph.Green else Ph.Muted))
            }) { open(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS) }
            Divider()
            val install = remember(tick) { ctx.packageManager.canRequestPackageInstalls() }
            Item(PhIcons.Cube, "Install apps", "Updates, and APKs Saturn builds for you (you confirm each)", trailing = {
                Text(if (install) "Allowed" else "Off", style = Ph.monoSmall.copy(color = if (install) Ph.Green else Ph.Muted))
            }) { open(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES) }
            Divider()
            // Battery saving can pause Saturn (and its connection to the AI) while the screen is off.
            val free = remember(tick) { ctx.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName) }
            Item(PhIcons.Clock, "Battery: Unrestricted", "Keeps long jobs running with the screen off. Battery → Unrestricted", trailing = {
                Text(if (free) "Allowed" else "Optimized", style = Ph.monoSmall.copy(color = if (free) Ph.Green else Ph.Muted))
            }) { runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.fromParts("package", ctx.packageName, null))) } }
        }
        Text("Calls and texts only open the dialer or Messages filled in. You press call or send.",
            style = Ph.body.copy(fontSize = 12.5.sp, color = Ph.Muted), modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
    }
}

@Composable
private fun DiagnosticsSheet(onDismiss: () -> Unit) {
    val lines = remember { mutableStateListOf<String>() }
    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Boolean?>(null) }
    val scope = rememberCoroutineScope()
    fun run() {
        lines.clear(); running = true; result = null
        scope.launch {
            val code = withContext(Dispatchers.IO) {
                runCatching { Diagnostics.run(UiStore.runtime) { l -> scope.launch { lines.add(l) } } }.getOrElse { lines.add("error: $it"); 1 }
            }
            running = false; result = code == 0
        }
    }
    LaunchedEffect(Unit) { run() }
    PhSheet(onDismiss) {
        SheetTitle("Saturn's tools", when (result) { true -> "Everything works."; false -> "Something failed. Details below."; null -> "Checking…" })
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(lines.joinToString("\n").ifEmpty { "…" }, style = Ph.mono.copy(color = Ph.TextSoft, fontSize = 11.5.sp),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ph.Deep).padding(14.dp))
            if (!running) PrimaryButton("Run again") { run() }
        }
    }
}

// ------------------------------------------------------------ components

/** Settings → Updates: what's new (or that this is the latest), the update button, and the daily check switch. */
@Composable
private fun UpdateRows() {
    val u = io.github.pimobile.runtime.Updater
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { u.check(force = true) }
    val rel = u.available
    val (title, sub, subColor) = when {
        u.installing -> Triple("Installing ${rel?.version ?: ""}", "Android will finish the update", Ph.Amber)
        u.progress != null -> Triple("Downloading ${rel?.version ?: ""}", "${((u.progress ?: 0f) * 100).toInt()}%", Ph.Amber)
        u.error != null -> Triple(if (rel != null) "Saturn ${rel.version} is ready" else "Updates", u.error!!, Ph.Red)
        rel != null -> Triple("Saturn ${rel.version} is ready", if (u.canInstall()) "Tap to update · you have ${u.current}" else "Tap to allow Saturn to install updates", Ph.Amber)
        u.checking -> Triple("Checking for updates…", "You have ${u.current}", Ph.TextBody)
        else -> Triple("Saturn is up to date", "Version ${u.current}", Ph.Green)
    }
    Item(PhIcons.Import, title, sub, tint = if (rel != null) Ph.Amber else Ph.TextSoft, subColor = subColor, trailing = {
        val p = u.progress
        if (p != null) androidx.compose.material3.CircularProgressIndicator(progress = { p }, color = Ph.Amber, trackColor = Ph.Chip,
            strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
        else if (rel != null) Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Ph.Amber).padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text("Update", style = Ph.title.copy(fontSize = 13.sp, color = Ph.AmberInk))
        }
        else PhIcon(PhIcons.Retry, Ph.Muted, 16.dp)
    }) { if (rel != null) u.update(ctx) else u.check(force = true) }
    if (rel != null && rel.notes.isNotBlank() && u.progress == null) {
        Text(rel.notes.lines().map { it.trim().removePrefix("- ").removePrefix("* ").replace("**", "").replace("`", "") }
            .filter { it.isNotBlank() && !it.startsWith("#") }.take(5).joinToString("\n") { "· $it" },
            style = Ph.body.copy(fontSize = 12.5.sp, lineHeight = 18.sp, color = Ph.TextBody), maxLines = 6, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 64.dp, end = 16.dp, bottom = 12.dp))
    }
    // Play Protect asks to scan apps that update from outside the Play Store; say so before it surprises anyone.
    if (rel != null || u.installing) Row(Modifier.padding(start = 64.dp, end = 16.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PhIcon(PhIcons.Lock, Ph.Muted, 12.dp, modifier = Modifier.padding(top = 3.dp))
        Text("Android may offer to scan Saturn first. That's normal for apps from GitHub. Saturn only installs updates signed with its own key.",
            style = Ph.body.copy(fontSize = 12.sp, lineHeight = 17.sp, color = Ph.Muted))
    }
    Divider()
    Toggle(PhIcons.Clock, "Check for updates", "Once a day, from Saturn's GitHub releases", u.auto) { u.auto = it }
}

@Composable
private fun Group(title: String?, content: @Composable () -> Unit) {
    if (title != null) Text(title.uppercase(), style = Ph.label, modifier = Modifier.padding(start = 28.dp, top = 18.dp, bottom = 8.dp))
    Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ph.Raised)
        .border(1.dp, Ph.Line, RoundedCornerShape(18.dp))) { content() }
}

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(start = 66.dp), thickness = 1.dp, color = Ph.Line)

@Composable
private fun IconTile(icon: ImageVector, tint: Color) {
    Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Ph.Chip), contentAlignment = Alignment.Center) {
        PhIcon(icon, tint, 18.dp)
    }
}

@Composable
private fun Item(icon: ImageVector, title: String, sub: String?, tint: Color = Ph.TextSoft, subColor: Color = Ph.TextBody,
                 trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable { onClick() }.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        IconTile(icon, tint)
        Column(Modifier.weight(1f)) {
            Text(title, style = Ph.title.copy(fontSize = 15.sp))
            if (sub != null) Text(sub, style = Ph.body.copy(fontSize = 12.5.sp, lineHeight = 17.sp, color = subColor), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) trailing()
        else PhIcon(PhIcons.Chevron, Ph.Muted, 16.dp, modifier = Modifier.graphicsLayer { rotationZ = -90f })
    }
}

@Composable
private fun Toggle(icon: ImageVector, title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Item(icon, title, sub, trailing = {
        Switch(checked = checked, onCheckedChange = null, colors = SwitchDefaults.colors(
            checkedTrackColor = Ph.Amber, checkedThumbColor = Ph.AmberInk,
            uncheckedTrackColor = Ph.Chip, uncheckedThumbColor = Ph.Muted, uncheckedBorderColor = Ph.LineStrong))
    }) { onChange(!checked) }
}

// ------------------------------------------------------------------- memory

/** What Saturn remembers about you across chats (~/.saturn/memory.md, written by the saturn-core extension). */
object Memory {
    private val dir get() = java.io.File(UiStore.runtime.home, ".saturn")
    private val file get() = java.io.File(dir, "memory.md")
    private val off get() = java.io.File(dir, "memory-off")
    var on: Boolean
        get() = !off.exists()
        set(v) { dir.mkdirs(); if (v) off.delete() else off.writeText("off\n") }
    fun items(): List<String> = runCatching { file.readLines() }.getOrDefault(emptyList())
        .map { it.removePrefix("- ").trim() }.filter { it.isNotEmpty() }
    fun save(items: List<String>) { dir.mkdirs(); file.writeText(items.joinToString("") { "- $it\n" }) }
}

@Composable
private fun MemorySheet(onDismiss: () -> Unit) {
    var on by remember { mutableStateOf(Memory.on) }
    var items by remember { mutableStateOf(Memory.items()) }
    PhSheet(onDismiss) {
        SheetTitle("Memory", "Things Saturn remembers about you, in every chat. It saves them when you share something " +
            "lasting or ask it to remember; ask it to forget, or delete them here.")
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Group(null) {
                Toggle(PhIcons.Book, "Remember things about me", "Off: nothing is saved or used", on) { on = it; Memory.on = it }
            }
            if (on) {
                if (items.isEmpty()) Text("Nothing yet. Try telling Saturn: \"remember that I prefer short answers\".",
                    style = Ph.monoSmall, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                else Group("Remembered") {
                    items.forEachIndexed { i, fact ->
                        if (i > 0) Divider()
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 16.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(fact, style = Ph.body.copy(fontSize = 14.sp, color = Ph.Text), modifier = Modifier.weight(1f).padding(vertical = 10.dp))
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Forget: $fact") {
                                items = items - fact; Memory.save(items)
                            }, contentAlignment = Alignment.Center) { PhIcon(PhIcons.Close, Ph.Muted, 16.dp, "Forget") }
                        }
                    }
                }
                if (items.isNotEmpty()) Text("Forget everything", style = Ph.monoSmall.copy(color = Ph.Red),
                    modifier = Modifier.padding(start = 12.dp, top = 6.dp).clip(RoundedCornerShape(8.dp))
                        .clickable { items = emptyList(); Memory.save(items) }.padding(horizontal = 8.dp, vertical = 8.dp))
            }
        }
    }
}

/** A row of colour dots for one mode. Picking one shows it right away (switching to that mode if needed). */
@Composable
private fun AccentPicker(m: UiStore.Mode) {
    val view = androidx.compose.ui.platform.LocalView.current
    val current = if (m == UiStore.Mode.CODING) Ph.codeAccent else Ph.dailyAccent
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(if (m == UiStore.Mode.CODING) "Code colour" else "Daily colour", style = Ph.title.copy(fontSize = 14.sp))
            Text("  ${current.name}", style = Ph.monoSmall)
        }
        androidx.compose.foundation.lazy.LazyRow(Modifier.padding(top = 10.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
            items(Ph.ACCENTS.size) { i ->
                val a = Ph.ACCENTS[i]
                val on = a.id == current.id
                val c = androidx.compose.ui.graphics.Color(if (Ph.paper) a.page else a.dark)
                androidx.compose.foundation.layout.Box(
                    Modifier.size(34.dp).clip(androidx.compose.foundation.shape.CircleShape)
                        .border(2.dp, if (on) c else androidx.compose.ui.graphics.Color.Transparent, androidx.compose.foundation.shape.CircleShape)
                        .clickable(onClickLabel = "${a.name} for ${if (m == UiStore.Mode.CODING) "Code" else "Daily"}") {
                            view.buzz(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            UiStore.setAccent(m, a); UiStore.switchMode(m)
                        }
                        .padding(if (on) 5.dp else 3.dp),
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) {
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().clip(androidx.compose.foundation.shape.CircleShape)
                        .background(androidx.compose.ui.graphics.Brush.radialGradient(listOf(
                            androidx.compose.ui.graphics.lerp(c, androidx.compose.ui.graphics.Color.White, 0.25f), c))))
                }
            }
        }
    }
}
