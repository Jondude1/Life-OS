package com.jondude.lifeos.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.jondude.lifeos.brain.Nexus
import com.jondude.lifeos.core.Backup
import com.jondude.lifeos.core.BackupSync
import com.jondude.lifeos.core.Logic
import com.jondude.lifeos.core.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Systems → Backup: a daily copy in the vault, a file to keep anywhere, and restore from either. */
@Composable
fun BackupPanel() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<BackupSync.Found>?>(null) }
    var pending by remember { mutableStateOf<Pair<String, JSONObject>?>(null) }
    val last = Prefs.sp.getLong("lastBackup", 0L)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            msg = try {
                val text = withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)!!.bufferedReader().readText() }
                pending = "the file you picked" to Backup.fromText(text); ""
            } catch (e: Exception) { "That file isn't a Life OS backup." }
        }
    }

    Panel("Backup") {
        Body(
            if (!Nexus.vaultConfigured) "Add the vault address above and a copy of everything on the phone goes to the vault each day."
            else "Each day a copy of everything on the phone goes to the vault's Life OS/.backup folder. " +
                (if (last > 0) "Last copy: ${SimpleDateFormat("MMM d, h:mm a", Locale.US).format(Date(last))}." else "No copy yet."),
            Holo.text2, 14,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(androidx.compose.ui.unit.Dp(8f))) {
            HoloButton(if (busy) "Saving…" else "Back up now", enabled = !busy && Nexus.vaultConfigured) {
                busy = true
                scope.launch {
                    msg = when (BackupSync.toVault(ctx)) {
                        true -> "Saved to the vault."
                        false -> "Couldn't save: the vault didn't answer, or there's almost nothing to back up yet."
                        null -> "No vault address yet."
                    }
                    busy = false
                }
            }
            HoloButton("Save a file", color = Holo.muted) { BackupSync.share(ctx) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(androidx.compose.ui.unit.Dp(8f))) {
            HoloButton("Restore from vault", color = Holo.muted, enabled = !busy && Nexus.vaultConfigured) {
                busy = true
                scope.launch {
                    val f = BackupSync.inVault()
                    found = f
                    msg = if (f.isEmpty()) "No backups in the vault yet." else ""
                    busy = false
                }
            }
            HoloButton("Restore a file", color = Holo.muted) { pick.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }
        }
        found?.takeIf { pending == null }?.forEach { f ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Body("${f.label} · ${Logic.dayId(f.backup.optLong("created"))}", Holo.text, 15)
                    Body(Backup.summary(f.backup), Holo.text3, 12)
                }
                HoloButton("Use", color = Holo.cyan) { pending = "the ${f.label.lowercase()} copy" to f.backup }
            }
        }
        pending?.let { (what, b) ->
            Panel(accent = Holo.amber) {
                Body("Replace what's on the phone with $what from ${Logic.dayId(b.optLong("created"))}?", Holo.text, 15)
                Body("It holds ${Backup.summary(b)}. Anything added on the phone since then goes away. Settings stay as they are.", Holo.text2, 13)
                Row(horizontalArrangement = Arrangement.spacedBy(androidx.compose.ui.unit.Dp(8f))) {
                    HoloButton("Replace", color = Holo.amber, filled = true) {
                        msg = try {
                            BackupSync.restore(ctx, b); pending = null; found = null
                            (ctx as? Activity)?.recreate(); "Restored."
                        } catch (e: Exception) { "Restore failed: ${e.message?.take(80)}" }
                    }
                    HoloButton("Cancel", color = Holo.muted) { pending = null }
                }
            }
        }
        if (msg.isNotBlank()) Body(msg, Holo.amber, 14)
    }
}

