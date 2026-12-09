package com.jondude.lifeos

import android.Manifest
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.auth.api.identity.Identity
import android.content.pm.PackageManager
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.jondude.lifeos.act.Home
import com.jondude.lifeos.brain.Brain
import com.jondude.lifeos.brain.Nexus
import com.jondude.lifeos.core.Prefs
import com.jondude.lifeos.hub.CalendarRepo
import com.jondude.lifeos.ui.BootCheck
import com.jondude.lifeos.ui.BootSequence
import com.jondude.lifeos.ui.HudBackground
import com.jondude.lifeos.ui.HudNav
import com.jondude.lifeos.ui.brackets
import com.jondude.lifeos.hub.Tasks
import com.jondude.lifeos.ui.AtlasControl
import com.jondude.lifeos.ui.AtlasScreen
import com.jondude.lifeos.ui.Body
import com.jondude.lifeos.ui.CareerScreen
import com.jondude.lifeos.ui.Holo
import com.jondude.lifeos.ui.HoloButton
import com.jondude.lifeos.ui.HubScreen
import com.jondude.lifeos.ui.Label
import com.jondude.lifeos.ui.LifeTheme
import com.jondude.lifeos.ui.SetupScreen
import com.jondude.lifeos.update.Updater
import com.jondude.lifeos.voice.Speaker
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var ctl: AtlasControl
    private val tab = mutableIntStateOf(0)
    /** Bumped on resume and after permissions, so screens re-read the calendar. */
    private val tick = mutableIntStateOf(0)

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick.intValue++ }

    private val googleAuth = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        try {
            Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(res.data ?: throw Exception("cancelled"))
            Prefs.googleTasks = true
            Tasks.status.value = "Google Tasks connected"
        } catch (e: Exception) {
            Tasks.status.value = "Google Tasks not connected: ${e.message?.take(80)}"
        }
        lifecycleScope.launch { Tasks.refresh(this@MainActivity) }
    }

    private fun askPermissions() {
        permissions.launch(arrayOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_CALENDAR,
            Manifest.permission.WRITE_CALENDAR,
            Manifest.permission.POST_NOTIFICATIONS,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ))
    }

    private fun connectGoogle() {
        Identity.getAuthorizationClient(this).authorize(Tasks.authRequest(this))
            .addOnSuccessListener { r ->
                val pi = r.pendingIntent
                if (r.hasResolution() && pi != null) {
                    googleAuth.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                } else {
                    Prefs.googleTasks = true
                    Tasks.status.value = "Google Tasks connected"
                    lifecycleScope.launch { Tasks.refresh(this@MainActivity) }
                }
            }
            .addOnFailureListener { e ->
                Tasks.status.value = "Google Tasks setup needed: ${e.message?.take(100)}"
            }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ctl = AtlasControl(this)
        Speaker.init(this)
        // 1.0.2 added contacts (for "text Sam") and rough location (for the weather), so ask once more.
        if (savedInstanceState == null && !Prefs.sp.getBoolean("askedPerms2", false)) {
            Prefs.sp.edit().putBoolean("askedPerms2", true).apply()
            askPermissions()
        }
        setContent { LifeTheme { Root() } }
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        when {
            i?.action == Intent.ACTION_ASSIST || i?.action == Intent.ACTION_VOICE_COMMAND -> {
                tab.intValue = 0
                window.decorView.post { ctl.talk() }
            }
            i?.getStringExtra("open") == "checkin" -> { tab.intValue = 0; window.decorView.post { ctl.startCheckIn() } }
            i?.getStringExtra("open") == "atlas" -> tab.intValue = 0
        }
    }

    override fun onResume() {
        super.onResume()
        tick.intValue++
        ctl.onResume()
        lifecycleScope.launch { Updater.check() }
    }

    override fun onPause() {
        ctl.onPause()
        super.onPause()
    }

    @Composable
    private fun Root() {
        val upd by Updater.available.collectAsState()
        val progress by Updater.progress.collectAsState()
        var booted by remember { mutableStateOf(bootShown) }
        Box(Modifier.fillMaxSize()) {
            HudBackground()
            if (!booted) {
                BootSequence(BuildConfig.VERSION_NAME, listOf(
                    BootCheck("NEXUS UPLINK") { Nexus.atlasConfigured && Nexus.ping() },
                    BootCheck("NEURAL ROUTER") { Brain.configured },
                    BootCheck("VAULT MEMORY") { Nexus.status().any { it.startsWith("Vault: connected") } },
                    BootCheck("CALENDAR SYNC") { CalendarRepo.hasPermission(this@MainActivity) },
                    BootCheck("HOME LINK") { Home.configured && Home.reachable() },
                    BootCheck("VOICE SYSTEMS") { checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED },
                )) { bootShown = true; booted = true }
                return@Box
            }
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                upd?.let { r ->
                    Row(
                        Modifier.fillMaxWidth().background(Holo.fill).brackets(Holo.green).padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Body("Update ${r.tag} available", size = 15, modifier = Modifier.weight(1f))
                        HoloButton("Update", color = Holo.green) { lifecycleScope.launch { Updater.downloadAndInstall(this@MainActivity, r) } }
                        HoloButton("Later", color = Holo.muted) { Updater.later() }
                    }
                }
                if (progress >= 0f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = Holo.cyan)
                Box(Modifier.weight(1f)) {
                    when (tab.intValue) {
                        0 -> AtlasScreen(ctl, tick.intValue)
                        1 -> CareerScreen(ctl) { tab.intValue = 0 }
                        2 -> HubScreen(ctl, tick.intValue) { askPermissions() }
                        else -> SetupScreen({ connectGoogle() }, { askPermissions() })
                    }
                }
                HudNav(listOf("Core", "Career", "Hub", "Systems"), tab.intValue) { tab.intValue = it }
            }
        }
    }

    companion object {
        /** The boot sequence plays once per launch, not on every rotation. */
        private var bootShown = false
    }
}
