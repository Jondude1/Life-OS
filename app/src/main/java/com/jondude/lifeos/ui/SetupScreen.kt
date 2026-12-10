package com.jondude.lifeos.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.width
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jondude.lifeos.BuildConfig
import com.jondude.lifeos.brain.Nexus
import com.jondude.lifeos.brain.VaultSync
import com.jondude.lifeos.core.Prefs
import com.jondude.lifeos.hub.CalendarRepo
import com.jondude.lifeos.hub.Tasks
import com.jondude.lifeos.update.Updater
import kotlinx.coroutines.launch
import java.security.MessageDigest

/** The app's signing certificate SHA-1, which Google Cloud asks for when setting up Google Tasks. */
fun signingSha1(ctx: Context): String = try {
    val info = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
    val cert = info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
    if (cert == null) "" else MessageDigest.getInstance("SHA-1").digest(cert).joinToString(":") { "%02X".format(it) }
} catch (_: Exception) { "" }

@Composable
fun SetupScreen(connectGoogle: () -> Unit, askPermissions: () -> Unit, tick: Int = 0) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var host by remember { mutableStateOf(Prefs.nexusHost) }
    var atlasUrl by remember { mutableStateOf(Prefs.atlasUrlOverride) }
    var vaultUrl by remember { mutableStateOf(Prefs.vaultUrlOverride) }
    var token by remember { mutableStateOf(Prefs.token) }
    var haUrl by remember { mutableStateOf(Prefs.haUrlRaw) }
    var haToken by remember { mutableStateOf(Prefs.haToken) }
    var ollama by remember { mutableStateOf(Prefs.ollamaUrl) }
    var ollamaModel by remember { mutableStateOf(Prefs.ollamaModel) }
    var claudeKey by remember { mutableStateOf(Prefs.claudeKey) }
    var claudeModel by remember { mutableStateOf(Prefs.claudeModel) }
    var speak by remember { mutableStateOf(Prefs.speakReplies) }
    var wake by remember { mutableStateOf(Prefs.wakeWord) }
    var briefHour by remember { mutableStateOf(Prefs.briefHour.toString()) }
    var checkHour by remember { mutableStateOf(Prefs.checkInHour.toString()) }
    var statusLines by remember { mutableStateOf(listOf<String>()) }
    var showAdvanced by remember { mutableStateOf(false) }
    val gStatus by Tasks.status.collectAsState()
    val vaultResult by VaultSync.lastResult.collectAsState()
    val upd by Updater.available.collectAsState()
    val updStatus by Updater.status.collectAsState()
    val sha1 = remember { signingSha1(ctx) }

    fun save() {
        Prefs.haUrlRaw = haUrl; Prefs.haToken = haToken
        Prefs.nexusHost = host; Prefs.atlasUrlOverride = atlasUrl; Prefs.vaultUrlOverride = vaultUrl; Prefs.token = token
        Prefs.ollamaUrl = ollama; Prefs.ollamaModel = ollamaModel; Prefs.claudeKey = claudeKey; Prefs.claudeModel = claudeModel
        Prefs.speakReplies = speak; Prefs.wakeWord = wake
        briefHour.toIntOrNull()?.let { Prefs.briefHour = it }
        checkHour.toIntOrNull()?.let { Prefs.checkInHour = it }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenHeader("Settings", "Systems")
        var link by remember { mutableStateOf<Boolean?>(null) }
        var house by remember { mutableStateOf<Boolean?>(null) }
        var houseNote by remember { mutableStateOf("") }
        // Checked on open and again on return from the browser, so a finished sign-in shows at once.
        androidx.compose.runtime.LaunchedEffect(tick) {
            link = (Nexus.atlasConfigured && Nexus.ping()) || Nexus.discover()
            if (link == true) com.jondude.lifeos.act.Home.refresh()
            house = if (com.jondude.lifeos.act.Home.configured) com.jondude.lifeos.act.Home.reachable() else false
        }
        Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusChip(when (link) { true -> "Nexus online"; false -> "Nexus offline"; null -> "Nexus…" }, link)
            StatusChip(when (house) { true -> "Home online"; false -> "Home not connected"; null -> "Home…" }, if (house == false) null else house)
            StatusChip(if (CalendarRepo.hasPermission(ctx)) "Calendar on" else "Calendar off", CalendarRepo.hasPermission(ctx))
            StatusChip(if (Prefs.googleTasks) "Google Tasks on" else "Tasks on phone", if (Prefs.googleTasks) true else null)
        }

        Panel("Brain and memory · Nexus") {
            Body("Atlas thinks through Hermes on Nexus and keeps everything in your Obsidian vault. Life OS finds Nexus on your " +
                "tailnet by itself, and Nexus lets in your own devices, so there's nothing to type.", Holo.text2, 14)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HoloButton("Test the link", filled = true) {
                    save()
                    scope.launch { statusLines = listOf("Checking…"); Nexus.discover(); statusLines = Nexus.status() }
                }
                HoloButton("Sync vault now", color = Holo.cyanDim) { save(); VaultSync.all() }
            }
            statusLines.forEach { l ->
                val bad = l.contains("can't") || l.contains("no ")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusChip(if (bad) "Check" else "OK", if (bad) null else true)
                    Spacer(Modifier.width(8.dp))
                    Body(l, Holo.text, 14)
                }
            }
            if (vaultResult.isNotBlank()) Label(vaultResult, Holo.muted)
        }

        Panel("Home Assistant") {
            val bridged = Prefs.haBridge && Prefs.haToken.isBlank()
            if (bridged) {
                Body("Connected through Nexus. The sign-in stays on Nexus, so this phone holds no token. " +
                    "Locks, doors and alarms always wait for your tap.", Holo.text2, 14)
                HoloButton("Disconnect", color = Holo.muted) {
                    scope.launch { com.jondude.lifeos.act.Home.disconnect(); house = false; houseNote = "Disconnected." }
                }
            } else {
                Body("Run the house in plain words. Locks, doors and alarms always wait for your tap. Connect once: you sign in to " +
                    "Home Assistant the usual way, and the sign-in stays on Nexus.", Holo.text2, 14)
                HoloButton("Connect Home Assistant", filled = true, enabled = link == true) {
                    try {
                        ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse(com.jondude.lifeos.act.Home.connectUrl())))
                        houseNote = "Sign in on the page that opened, then come back here."
                    } catch (_: Exception) { houseNote = "No browser could open the sign-in page." }
                }
                if (link == false) Body("Connecting needs Nexus, which isn't answering right now.", Holo.muted, 13)
            }
            if (houseNote.isNotBlank()) Body(houseNote, Holo.text2, 13)
        }

        Panel("What Atlas can do") {
            Body("Start anything from Core's front door: say what you need, and Atlas answers, acts, or builds a face for it: a small screen made " +
                "for that job, wired to your real data, kept in Hub until you let it go. Life, Career, Hub and these Systems open when you name them, " +
                "and Core shows only the faces you pin.", size = 14)
            Body("Looks up on its own: calendar, tasks, weather, vault, hub reports, open loops, your goals, habits and people, the house, system status.", size = 14)
            Body("Does on its own (undo under Activity, in the conversation): ideas, notes, career log, memory, journal, top three, goals, habits, people and follow-ups, open apps and sites, " +
                "directions, timers, alarms, music, flashlight, reminders, research through Hermes, lights and other home commands.", size = 14)
            Body("Waits for your tap: calendar events, tasks, texts, calls, emails (those only open the app, you press Send), " +
                "Hermes jobs, and locks, doors or alarms.", Holo.amber, 14)
            Body("Never: buying, payments, signing anything or changing accounts.", Holo.red, 14)
        }

        Panel("Google") {
            Body(if (CalendarRepo.hasPermission(ctx)) "Calendar: using the Google Calendar already on this phone."
                else "Calendar: not allowed yet.", size = 15)
            HoloButton("Allow calendar, mic, contacts, location") { askPermissions() }
            Body("Tasks: " + if (Prefs.googleTasks) gStatus.ifBlank { "connecting…" } else "kept on this phone until you connect Google Tasks.", size = 15)
            HoloButton(if (Prefs.googleTasks) "Reconnect Google Tasks" else "Connect Google Tasks") { connectGoogle() }
            Body("Google Tasks needs a one-time Android OAuth client in Google Cloud: package com.jondude.lifeos, SHA-1 below. " +
                "The README in the repo has the steps.", Holo.muted, 13)
            Label("SHA-1  $sha1", Holo.cyanDim)
        }

        Panel("Voice") {
            SwitchRow("Speak replies", "Atlas answers out loud", speak) { speak = it; Prefs.speakReplies = it }
            Hairline()
            SwitchRow("Wake word", "Listen for \"Atlas\" while the app is open", wake) { wake = it; Prefs.wakeWord = it }
            Body("You can also set Life OS as your assistant app, so the assistant gesture opens Atlas listening.", Holo.muted, 13)
        }

        Panel("Atlas's memory of your talks") {
            val mem by com.jondude.lifeos.brain.Memory.notes.collectAsState()
            var showMem by remember { mutableStateOf(false) }
            Body("Atlas keeps the last few messages word for word and folds older ones into short notes, so it remembers " +
                "what you've talked about without slowing down. The notes also go to the vault as Atlas conversation notes.", Holo.text2, 14)
            Body(if (mem.isBlank()) "No notes yet. They start after a few dozen messages." else "${mem.lines().count { it.isNotBlank() }} lines of notes.", size = 15)
            if (showMem && mem.isNotBlank()) Body(mem, Holo.text2, 13)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (mem.isNotBlank()) HoloButton(if (showMem) "Hide notes" else "Show notes") { showMem = !showMem }
                if (mem.isNotBlank()) HoloButton("Forget them", color = Holo.red) { com.jondude.lifeos.brain.Memory.clear() }
            }
        }

        Panel("Reach Atlas from anywhere") {
            Body("Add the Atlas widget from your home screen's widget list. Long-press the Life OS icon for Talk, Idea, Find and Check-in. " +
                "Add the Ask Atlas tile to Quick Settings. Share anything from another app to Life OS. And reply to Atlas's notifications right from the shade.",
                Holo.text2, 14)
        }

        Panel("Atlas speaks first") {
            HoloField(briefHour, { briefHour = it.filter(Char::isDigit).take(2) }, "Morning brief hour (0-23)")
            HoloField(checkHour, { checkHour = it.filter(Char::isDigit).take(2) }, "Evening check-in hour (0-23)")
            HoloButton("Save times") { save() }
        }

        GuidePanel()

        BackupPanel()
        Panel("Advanced") {
            Body(if (showAdvanced) "Hide advanced" else "Other addresses, tokens and fallback models  ›", Holo.cyan, 14,
                Modifier.clickable { showAdvanced = !showAdvanced }.padding(vertical = 4.dp))
            if (showAdvanced) {
                Body("None of these are needed normally. They're here for a different setup.", Holo.muted, 13)
                HoloField(host, { host = it }, "Nexus address (found on its own; e.g. nexus or 100.x.y.z)")
                HoloField(token, { token = it }, "Hub token, only if ATLAS on Nexus was set up to want one", secret = true)
                HoloField(atlasUrl, { atlasUrl = it }, "ATLAS server URL (default http://<nexus>:8765)")
                HoloField(vaultUrl, { vaultUrl = it }, "Vault service URL (default http://<nexus>:8766)")
                HoloField(haUrl, { haUrl = it }, "Home Assistant address")
                HoloField(haToken, { haToken = it }, "Home Assistant token, to go direct instead of through Nexus", secret = true)
                HoloField(ollama, { ollama = it }, "Ollama URL, fallback (e.g. http://nexus:11434)")
                HoloField(ollamaModel, { ollamaModel = it }, "Ollama model")
                HoloField(claudeKey, { claudeKey = it }, "Claude API key, last fallback (optional)", secret = true)
                HoloField(claudeModel, { claudeModel = it }, "Claude model")
                HoloButton("Save") { save() }
            }
        }

        Panel("Updates") {
            Body("Installed: Life OS ${BuildConfig.VERSION_NAME}", size = 15)
            if (updStatus.isNotBlank()) Label(updStatus, Holo.muted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HoloButton("Check for updates") { scope.launch { Updater.check(force = true) } }
                upd?.let { r -> HoloButton("Install ${r.tag}", color = Holo.green) { scope.launch { Updater.downloadAndInstall(ctx, r) } } }
            }
        }
        Spacer(Modifier.height(30.dp))
    }
}
