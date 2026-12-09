package com.jondude.lifeos.ui.made

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.jondude.lifeos.brain.VaultSync
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.make.Kind
import com.jondude.lifeos.make.Workshop
import com.jondude.lifeos.ui.Body
import com.jondude.lifeos.ui.Hairline
import com.jondude.lifeos.ui.Holo
import com.jondude.lifeos.ui.HoloButton
import com.jondude.lifeos.ui.HoloField
import com.jondude.lifeos.ui.Panel
import com.jondude.lifeos.ui.Pill
import com.jondude.lifeos.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun displayName(ctx: android.content.Context, uri: Uri): String = try {
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) ?: "" else ""
    } ?: ""
} catch (_: Exception) { "" }

/** Everything Atlas has made, newest first, with a kind filter, search, and a way to bring a file in. */
@Composable
fun MadeLibrary(onAsk: () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val all by Store.made.items.collectAsState()
    var filter by remember { mutableStateOf<String?>(null) }
    var q by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            msg = try {
                val m = withContext(Dispatchers.IO) { Workshop.importFile(ctx, uri, displayName(ctx, uri)).also { VaultSync.made(it) } }
                Workshop.showing.value = m.id
                "Brought in ${m.title}."
            } catch (e: Exception) { "Couldn't bring that in: ${e.message?.take(120)}" }
        }
    }
    val kinds = Kind.ALL.filter { k -> all.any { it.kind == k } }
    val shown = all.sortedByDescending { it.updated }
        .filter { filter == null || it.kind == filter }
        .filter { q.isBlank() || it.title.contains(q, true) || it.summary.contains(q, true) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (all.isEmpty()) {
            Panel("Made") {
                Body("Nothing yet. Ask Atlas to make something, like a spreadsheet of what it found, a chart, a checklist, " +
                    "a write-up or a 3D model, and it opens here and stays here.", Holo.text2, 15)
            }
        } else {
            HoloField(q, { q = it }, "Search what Atlas made")
            if (kinds.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("All", if (filter == null) Holo.cyan else Holo.text3, Modifier.pressable { filter = null })
                kinds.forEach { k ->
                    Pill(Kind.noun(k).replaceFirstChar { it.uppercase() }, if (filter == k) kindColor(k) else Holo.text3,
                        Modifier.pressable { filter = if (filter == k) null else k })
                }
            }
            Panel("${shown.size} made") {
                shown.forEachIndexed { i, m ->
                    if (i > 0) Hairline()
                    MadeRow(m) { Workshop.showing.value = m.id }
                }
                if (shown.isEmpty()) Body("Nothing matches.", Holo.muted, 15)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoloButton("Import a file", color = Holo.muted) {
                pick.launch(arrayOf("*/*"))
            }
            Body("STL, OBJ, CSV, Markdown or HTML", Holo.text3, 13, Modifier.weight(1f))
        }
        if (msg.isNotBlank()) Body(msg, Holo.text2, 14)
        Spacer(Modifier.height(96.dp))
    }
}
