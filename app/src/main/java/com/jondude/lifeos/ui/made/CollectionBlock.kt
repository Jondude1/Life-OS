package com.jondude.lifeos.ui.made

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jondude.lifeos.core.Logic
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.make.CollectionDef
import com.jondude.lifeos.make.CollectionOps
import com.jondude.lifeos.make.Collections
import com.jondude.lifeos.make.FaceBlock
import com.jondude.lifeos.make.Rec
import com.jondude.lifeos.make.SpecError
import com.jondude.lifeos.make.Specs
import com.jondude.lifeos.ui.Body
import com.jondude.lifeos.ui.Hairline
import com.jondude.lifeos.ui.Holo
import com.jondude.lifeos.ui.HoloButton
import com.jondude.lifeos.ui.HoloField
import com.jondude.lifeos.ui.Pill
import com.jondude.lifeos.ui.pressable
import org.json.JSONObject

/**
 * A collection inside a face: its records, newest first, with totals worked out from them, and a form to add or
 * change one. Every figure here comes from the rows below it, so nothing on the face is a number nobody can trace.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CollectionBlockView(b: FaceBlock, onUse: () -> Unit) {
    val defs by Store.collections.items.collectAsState()
    val recs by Store.records.items.collectAsState()
    val name = b.args.optString("name")
    val def = defs.firstOrNull { it.name == name }
    // The fields travel with the block, so the collection is made the first time the face is opened.
    LaunchedEffect(name, def == null) {
        if (def == null) b.args.optJSONArray("fields")?.let { f ->
            runCatching { Collections.def(JSONObject().put("name", name).put("title", b.title.ifBlank { name }).put("fields", f)) }
                .getOrNull()?.let { CollectionOps.ensure(it) }
        }
    }
    if (def == null) { Body("This collection isn't set up yet. Ask Atlas to set up \"$name\".", Holo.text2, 15); return }
    val rows = Collections.rows(def, recs)
    var editing by remember(name) { mutableStateOf<String?>(null) }
    var all by remember(name) { mutableStateOf(false) }
    val limit = b.args.optInt("limit", 8)

    val totals = def.fields.filter { it.numeric }.mapNotNull { f -> Collections.aggregate(def, rows, f.name, "sum")?.let { f to it } }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        totals.forEach { (f, v) -> Pill("${f.label} ${Collections.show(f, Specs.fmt(v))}", Holo.green) }
        Pill("${rows.size} record${if (rows.size == 1) "" else "s"}", Holo.text3)
    }
    if (rows.isEmpty() && editing == null) Body("No records yet.", Holo.text2, 15)
    rows.take(if (all) rows.size else limit).forEachIndexed { i, r ->
        if (i > 0 || totals.isNotEmpty()) Hairline()
        if (editing == r.id) RecordForm(def, r, onDone = { editing = null; onUse() })
        else RecordRow(def, r) { editing = r.id }
    }
    if (!all && rows.size > limit) Body("Show all ${rows.size}", Holo.cyan, 14, Modifier.pressable { all = true })
    if (editing == "new") RecordForm(def, null, onDone = { editing = null; onUse() })
    else if (editing == null) Row { HoloButton("Add", color = Holo.green) { editing = "new" } }
}

@Composable
private fun RecordRow(def: CollectionDef, r: Rec, onEdit: () -> Unit) {
    val main = def.fields.firstOrNull { !it.numeric && r.value(it.name).isNotBlank() }
    val figure = def.fields.firstOrNull { it.numeric && r.value(it.name).isNotBlank() }
    val rest = def.fields.filter { it != main && it != figure && r.value(it.name).isNotBlank() }
    Row(Modifier.fillMaxWidth().pressable { onEdit() }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Body(main?.let { r.value(it.name) } ?: "Added ${Logic.dayId(r.created)}", Holo.text, 16, weight = FontWeight.Medium)
            if (rest.isNotEmpty()) Body(rest.joinToString(" · ") { "${it.label}: ${Collections.show(it, r.value(it.name))}" }, Holo.text2, 13)
        }
        figure?.let { Body(Collections.show(it, r.value(it.name)), Holo.green, 17, weight = FontWeight.SemiBold) }
    }
}

@Composable
private fun RecordForm(def: CollectionDef, r: Rec?, onDone: () -> Unit) {
    val draft = remember(r?.id) { mutableStateMapOf<String, String>().apply { def.fields.forEach { put(it.name, r?.value(it.name).orEmpty()) } } }
    var error by remember(r?.id) { mutableStateOf("") }
    var confirmDelete by remember(r?.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        def.fields.forEach { f ->
            val hint = f.label + when (f.type) {
                "money" -> " ($)"; "date" -> " (YYYY-MM-DD)"; "yesno" -> " (yes or no)"
                "choice" -> " (${f.options.joinToString(", ")})"; else -> ""
            }
            HoloField(draft[f.name].orEmpty(), { draft[f.name] = it }, hint)
        }
        if (error.isNotBlank()) Body(error, Holo.red, 13)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            HoloButton("Save", color = Holo.green) {
                val raw = JSONObject().apply { draft.forEach { (k, v) -> put(k, v) } }
                try {
                    if (r == null) CollectionOps.add(def.name, raw) else CollectionOps.update(r, raw)
                    onDone()
                } catch (e: SpecError) { error = e.message.orEmpty() }
            }
            HoloButton("Cancel", color = Holo.muted) { onDone() }
            if (r != null) HoloButton(if (confirmDelete) "Tap again to delete" else "Delete", color = Holo.red) {
                if (confirmDelete) { CollectionOps.remove(r.id); onDone() } else confirmDelete = true
            }
        }
    }
}
