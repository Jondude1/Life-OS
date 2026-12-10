package com.jondude.lifeos

import android.Manifest
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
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
import com.jondude.lifeos.hub.Tasks
import com.jondude.lifeos.ui.AtlasControl
import com.jondude.lifeos.ui.AtlasScreen
import com.jondude.lifeos.ui.Body
import com.jondude.lifeos.ui.CareerScreen
import com.jondude.lifeos.ui.LifeScreen
import com.jondude.lifeos.core.LifeOps
import com.jondude.lifeos.ui.Holo
import com.jondude.lifeos.ui.HoloButton
import com.jondude.lifeos.ui.HubScreen
import com.jondude.lifeos.ui.Label
import com.jondude.lifeos.ui.LifeTheme
import com.jondude.lifeos.ui.SetupScreen
import com.jondude.lifeos.update.Updater
import com.jondude.lifeos.voice.Speaker
import com.jondude.lifeos.make.Workshop
import com.jondude.lifeos.ui.made.MadeScreen
import androidx.activity.compose.BackHandler
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var ctl: AtlasControl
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
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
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

    /** Back to the front door: closes whatever face is open over it. */
    private fun home() { Workshop.showing.value = null }

    private fun handle(i: Intent?) {
        when {
            i?.action == Intent.ACTION_ASSIST || i?.action == Intent.ACTION_VOICE_COMMAND -> {
                home()
                window.decorView.post { ctl.talk() }
            }
            i?.getStringExtra("open") == "checkin" -> { home(); window.decorView.post { ctl.startCheckIn() } }
            i?.getStringExtra("open") == "atlas" -> home()
            i?.getStringExtra("open") == "talk" -> { home(); window.decorView.postDelayed({ ctl.talk() }, 350) }
            i?.getStringExtra("open") == "chat" -> { home(); ctl.chatOpen = true }
            i?.getStringExtra("open") == "search" -> { home(); ctl.searchOpen = true }
            i?.getStringExtra("open")?.startsWith("ask:") == true -> {
                val q = i.getStringExtra("open")!!.removePrefix("ask:")
                i.removeExtra("open")
                home(); ctl.chatOpen = true
                window.decorView.post { ctl.send(q) }
            }
            i?.getStringExtra("open") == "review" -> LifeOps.openView.value = "review"
            i?.getStringExtra("open")?.startsWith("screen:") == true -> com.jondude.lifeos.ui.Nav.open(i.getStringExtra("open")!!.removePrefix("screen:"))
            i?.getStringExtra("open")?.startsWith("life") == true ->
                LifeOps.openView.value = i.getStringExtra("open")!!.substringAfter(":", "today").ifBlank { "today" }
            i?.getStringExtra("open")?.startsWith("made:") == true -> Workshop.showing.value = i.getStringExtra("open")!!.removePrefix("made:")
        }
    }

    override fun onResume() {
        super.onResume()
        tick.intValue++
        Workshop.foreground = true
        ctl.onResume()
        lifecycleScope.launch { Updater.check() }
    }

    override fun onPause() {
        com.jondude.lifeos.reach.Widget.refresh(this)
        Workshop.foreground = false
        ctl.onPause()
        super.onPause()
    }

    @Composable
    private fun Root() {
        val upd by Updater.available.collectAsState()
        val progress by Updater.progress.collectAsState()
        var booted by remember { mutableStateOf(bootShown) }
        val showing by Workshop.showing.collectAsState()
        var lastShown by remember { mutableStateOf<String?>(null) }
        if (showing != null) lastShown = showing
        // "Open Today" from a face, the evening notification or Atlas: the Life screen comes up as a face.
        val lifeRequest by LifeOps.openView.collectAsState()
        androidx.compose.runtime.LaunchedEffect(lifeRequest) { if (lifeRequest != null) com.jondude.lifeos.ui.Nav.open("life") }
        val screens: @Composable (String, () -> Unit) -> Unit = { name, close -> ScreenFor(name, close) }
        androidx.compose.runtime.CompositionLocalProvider(com.jondude.lifeos.ui.LocalScreens provides screens) {
        Box(Modifier.fillMaxSize()) {
            HudBackground()
            AnimatedContent(booted, transitionSpec = { fadeIn(tween(500)) togetherWith fadeOut(tween(350)) }, label = "boot") { ready ->
                if (!ready) {
                    BootSequence(BuildConfig.VERSION_NAME, listOf(
                        BootCheck("NEXUS UPLINK") { Nexus.atlasConfigured && Nexus.ping() },
                        BootCheck("NEURAL ROUTER") { Brain.configured },
                        BootCheck("VAULT MEMORY") { Nexus.status().any { it.startsWith("Vault: connected") } },
                        BootCheck("CALENDAR SYNC") { CalendarRepo.hasPermission(this@MainActivity) },
                        BootCheck("HOME LINK") { Home.configured && Home.reachable() },
                        BootCheck("VOICE SYSTEMS") { checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED },
                    )) { bootShown = true; booted = true }
                } else {
                    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                        AnimatedVisibility(upd != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                            upd?.let { r ->
                                Row(
                                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth()
                                        .background(Holo.bar, RoundedCornerShape(20.dp))
                                        .border(1.dp, Holo.green.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                                        .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Body("Update ready", size = 15, weight = FontWeight.SemiBold)
                                        Body("Life OS ${r.tag.removePrefix("v")}", Holo.text2, 13)
                                    }
                                    HoloButton("Later", color = Holo.muted) { Updater.later() }
                                    HoloButton("Update", color = Holo.green, filled = true) {
                                        lifecycleScope.launch { Updater.downloadAndInstall(this@MainActivity, r) }
                                    }
                                }
                            }
                        }
                        if (progress >= 0f) LinearProgressIndicator(progress = { progress },
                            modifier = Modifier.padding(horizontal = 24.dp).fillMaxWidth(), color = Holo.green, trackColor = Holo.fill)
                        val formNow = com.jondude.lifeos.ui.form()
                        com.jondude.lifeos.ui.FormFactor.current = formNow
                        com.jondude.lifeos.ui.FormFactor.currentWide = com.jondude.lifeos.ui.wide()
                        // No tabs: the front door is the app, and everything else opens over it as a face.
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                            Box(if (formNow == com.jondude.lifeos.ui.Form.TABLET) Modifier.fillMaxHeight().widthIn(max = 760.dp) else Modifier.fillMaxSize()) {
                                AtlasScreen(ctl, tick.intValue)
                            }
                        }
                    }
                }
            }
            // Anything Atlas made slides up over the app, wherever Jon is.
            AnimatedVisibility(showing != null && booted, enter = fadeIn(tween(200)) + slideInVertically(tween(320)) { it / 6 },
                exit = fadeOut(tween(180)) + slideOutVertically(tween(220)) { it / 6 }) {
                lastShown?.let { id ->
                    Box(Modifier.fillMaxSize().background(Holo.ground)) {
                        MadeScreen(id, onClose = { Workshop.showing.value = null }, onAsk = { ctl.send(it) },
                            onTalk = { home(); ctl.chatOpen = true; ctl.send(it) })
                    }
                }
            }
            BackHandler(showing != null) { Workshop.showing.value = null }
        }
        }
    }

    /** The app's own screens, drawn inside the face that wears them. */
    @Composable
    private fun ScreenFor(name: String, close: () -> Unit) {
        when (name) {
            "life" -> LifeScreen(ctl, close)
            "career" -> CareerScreen(ctl, close)
            "hub" -> HubScreen(ctl, tick.intValue) { askPermissions() }
            else -> SetupScreen({ connectGoogle() }, { askPermissions() }, tick.intValue)
        }
    }

    companion object {
        /** The boot sequence plays once per launch, not on every rotation. */
        private var bootShown = false
    }
}
