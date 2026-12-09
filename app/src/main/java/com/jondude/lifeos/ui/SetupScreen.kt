package com.jondude.lifeos.ui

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
fun SetupScreen(connectGoogle: () -> Unit, askPermissions: () -> Unit) {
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

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Label("life os // systems", Holo.muted)
        Title("Systems")

        Panel("Brain and memory · Nexus") {
            Body("Atlas thinks through Hermes on the ATLAS server on Nexus (port 8765) and keeps everything in your Obsidian vault " +
                "through the Life OS vault service (port 8766). The address is filled in with the one ATLAS uses.", Holo.muted, 14)
            HoloField(host, { host = it }, "Nexus address, e.g. nexus or 100.x.y.z")
            HoloField(token, { token = it }, "Hub token (the one ATLAS uses; needed for Hermes jobs and hub questions)", secret = true)
            Label(if (showAdvanced) "hide advanced" else "advanced: other addresses and models", Holo.cyanDim,
                Modifier.clickable { showAdvanced = !showAdvanced }.padding(vertical = 6.dp))
            if (showAdvanced) {
                HoloField(atlasUrl, { atlasUrl = it }, "ATLAS server URL (default http://<nexus>:8765)")
                HoloField(vaultUrl, { vaultUrl = it }, "Vault service URL (default http://<nexus>:8766)")
                HoloField(ollama, { ollama = it }, "Ollama URL, fallback (e.g. http://nexus:11434)")
                HoloField(ollamaModel, { ollamaModel = it }, "Ollama model")
                HoloField(claudeKey, { claudeKey = it }, "Claude API key, last fallback (optional)", secret = true)
                HoloField(claudeModel, { claudeModel = it }, "Claude model")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HoloButton("Save and test") {
                    save()
                    scope.launch { statusLines = listOf("Checking…"); statusLines = Nexus.status() }
                }
                HoloButton("Sync vault now", color = Holo.cyanDim) { save(); VaultSync.all() }
            }
            statusLines.forEach { Body(it, if (it.contains("can't") || it.contains("no ")) Holo.amber else Holo.green, 14) }
            if (vaultResult.isNotBlank()) Label(vaultResult, Holo.muted)
        }

        Panel("Home Assistant") {
            Body("Lets Atlas run the house in plain words (\"turn off the office lights\"). Locks, doors and alarms always wait for your tap. " +
                "Make a long-lived access token on your Home Assistant profile page and paste it here.", Holo.muted, 14)
            HoloField(haUrl, { haUrl = it }, "Home Assistant address")
            HoloField(haToken, { haToken = it }, "Long-lived access token", secret = true)
            HoloButton("Save") { save() }
        }

        Panel("What Atlas can do") {
            Body("Looks up on its own: calendar, tasks, weather, vault, hub reports, open loops, the house, system status.", size = 14)
            Body("Does on its own (undo in the digest): ideas, notes, career log, memory, vault journal, open apps and sites, " +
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Body("Speak replies", modifier = Modifier.weight(1f))
                HoloButton(if (speak) "On" else "Off", color = if (speak) Holo.cyan else Holo.muted) { speak = !speak; Prefs.speakReplies = speak }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Body("Listen for \"Atlas\" while the app is open", modifier = Modifier.weight(1f))
                HoloButton(if (wake) "On" else "Off", color = if (wake) Holo.cyan else Holo.muted) { wake = !wake; Prefs.wakeWord = wake }
            }
            Body("You can also set Life OS as your assistant app, so the assistant gesture opens Atlas listening.", Holo.muted, 13)
        }

        Panel("Atlas speaks first") {
            HoloField(briefHour, { briefHour = it.filter(Char::isDigit).take(2) }, "Morning brief hour (0-23)")
            HoloField(checkHour, { checkHour = it.filter(Char::isDigit).take(2) }, "Evening check-in hour (0-23)")
            HoloButton("Save times") { save() }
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
