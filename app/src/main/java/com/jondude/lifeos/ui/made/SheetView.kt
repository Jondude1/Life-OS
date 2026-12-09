package com.jondude.lifeos.ui.made

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondude.lifeos.make.ChartSpec
import com.jondude.lifeos.make.Series
import com.jondude.lifeos.make.SheetSpec
import com.jondude.lifeos.make.Specs
import com.jondude.lifeos.ui.Body
import com.jondude.lifeos.ui.Hairline
import com.jondude.lifeos.ui.Holo
import com.jondude.lifeos.ui.HoloField
import com.jondude.lifeos.ui.Label
import com.jondude.lifeos.ui.Segmented
import com.jondude.lifeos.ui.pressable

/** Which columns are numbers (most filled cells parse as one), so they sort, total and chart as numbers. */
fun numericColumns(s: SheetSpec): Set<Int> = s.columns.indices.filter { c ->
    val cells = s.rows.map { it.getOrElse(c) { "" } }.filter { it.isNotBlank() }
    cells.isNotEmpty() && cells.count { Specs.parseNumber(it) != null } >= cells.size * 0.7
}.toSet()

/** A sheet's numeric columns as a chart, labelled by its first text column. */
fun sheetChart(s: SheetSpec, numeric: Set<Int>): ChartSpec? {
    if (numeric.isEmpty()) return null
    val labelCol = s.columns.indices.firstOrNull { it !in numeric }
    val labels = s.rows.mapIndexed { i, r -> if (labelCol == null) "${i + 1}" else r.getOrElse(labelCol) { "" } }
    val series = numeric.sorted().take(4).map { c -> Series(s.columns[c], s.rows.map { Specs.parseNumber(it.getOrElse(c) { "" }) }) }
    return ChartSpec(if (s.rows.size > 12) "line" else "bar", labels, series, xLabel = labelCol?.let { s.columns[it] } ?: "Row")
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SheetView(spec: SheetSpec) {
    val numeric = remember(spec) { numericColumns(spec) }
    val chart = remember(spec) { sheetChart(spec, numeric) }
    var query by remember { mutableStateOf("") }
    var sortCol by remember { mutableIntStateOf(-1) }
    var asc by remember { mutableStateOf(true) }
    var mode by remember { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<List<String>?>(null) }
    var notesOpen by remember { mutableStateOf(false) }

    val widths = remember(spec) {
        spec.columns.indices.map { c ->
            val longest = (listOf(spec.columns[c]) + spec.rows.take(200).map { it.getOrElse(c) { "" } }).maxOf { minOf(it.length, 40) }
            (longest * 7.6f + 28f).coerceIn(76f, 260f).dp
        }
    }
    val rows = remember(spec, query, sortCol, asc) {
        var r = spec.rows
        if (query.isNotBlank()) r = r.filter { row -> row.any { it.contains(query.trim(), ignoreCase = true) } }
        if (sortCol >= 0) {
            r = if (sortCol in numeric) r.sortedWith(compareBy(nullsLast()) { Specs.parseNumber(it.getOrElse(sortCol) { "" }) })
                else r.sortedBy { it.getOrElse(sortCol) { "" }.lowercase() }
            if (!asc) r = r.reversed()
        }
        r
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (chart != null) Segmented(listOf("Table", "Chart"), mode, Modifier.fillMaxWidth()) { mode = it }
            if (mode == 0) HoloField(query, { query = it }, "Search ${spec.rows.size} rows")
            if (spec.notes.isNotBlank()) {
                Text(spec.notes, color = Holo.text2, fontFamily = Holo.sans, fontSize = 13.sp, lineHeight = 18.sp,
                    maxLines = if (notesOpen) 20 else 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.pressable(scaleTo = 1f) { notesOpen = !notesOpen })
            }
            Spacer(Modifier.height(2.dp))
        }
        if (mode == 1 && chart != null) {
            ChartView(chart, Modifier.fillMaxSize())
            return@Column
        }
        Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
            LazyColumn(Modifier.width(widths.fold(0.dp) { a, b -> a + b } + 32.dp).fillMaxHeight()) {
                stickyHeader {
                    Row(Modifier.background(Color(0xF20B0F13)).padding(horizontal = 16.dp, vertical = 10.dp)) {
                        spec.columns.forEachIndexed { c, name ->
                            val on = c == sortCol
                            Row(Modifier.width(widths[c]).pressable(scaleTo = 0.97f) {
                                if (sortCol == c) { if (asc) asc = false else { sortCol = -1; asc = true } } else { sortCol = c; asc = true }
                            }.padding(end = 10.dp), horizontalArrangement = if (c in numeric) Arrangement.End else Arrangement.Start) {
                                Text(name + if (on) (if (asc) " ▲" else " ▼") else "", color = if (on) Holo.cyan else Holo.text2,
                                    fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Hairline()
                }
                itemsIndexed(rows) { i, row ->
                    Row(Modifier.background(if (i % 2 == 1) Color(0x0AFFFFFF) else Color.Transparent)
                        .pressable(scaleTo = 0.99f) { detail = row }.padding(horizontal = 16.dp, vertical = 11.dp)) {
                        spec.columns.indices.forEach { c ->
                            val v = row.getOrElse(c) { "" }
                            Text(v, Modifier.width(widths[c]).padding(end = 10.dp), color = if (c == 0) Holo.text else Color(0xE6F5F7FA),
                                fontFamily = if (c in numeric) Holo.mono else Holo.sans, fontSize = if (c in numeric) 13.sp else 15.sp,
                                fontWeight = if (c == 0) FontWeight.Medium else FontWeight.Normal,
                                textAlign = if (c in numeric) TextAlign.End else TextAlign.Start, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                item {
                    Hairline()
                    if (numeric.isNotEmpty() && rows.size > 1) {
                        listOf("Total" to false, "Average" to true).forEach { (label, avg) ->
                            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                spec.columns.indices.forEach { c ->
                                    val text = when {
                                        c in numeric -> {
                                            val vals = rows.mapNotNull { Specs.parseNumber(it.getOrElse(c) { "" }) }
                                            if (vals.isEmpty()) "" else styled(if (avg) vals.average() else vals.sum(), rows.map { it.getOrElse(c) { "" } })
                                        }
                                        c == 0 -> label
                                        else -> ""
                                    }
                                    Text(text, Modifier.width(widths[c]).padding(end = 10.dp), color = Holo.text2,
                                        fontFamily = if (c in numeric) Holo.mono else Holo.sans, fontSize = 13.sp,
                                        textAlign = if (c in numeric) TextAlign.End else TextAlign.Start, maxLines = 1)
                                }
                            }
                        }
                    }
                    Text("${rows.size} of ${spec.rows.size} rows", Modifier.padding(16.dp), color = Holo.text3, fontFamily = Holo.sans, fontSize = 12.sp)
                    BottomSpace()
                }
            }
        }
    }

    detail?.let { row ->
        ModalBottomSheet(onDismissRequest = { detail = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Holo.bar, contentColor = Holo.text) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Body(row.firstOrNull().orEmpty(), size = 20, weight = FontWeight.SemiBold)
                spec.columns.forEachIndexed { c, name ->
                    if (c == 0) return@forEachIndexed
                    Column {
                        Label(name)
                        Body(row.getOrElse(c) { "" }.ifBlank { "—" }, size = 16)
                    }
                }
            }
        }
    }
}

/** A total or average written the way the column writes its numbers: same currency sign or percent, with thousands commas. */
fun styled(v: Double, samples: List<String>): String {
    val first = samples.firstOrNull { Specs.parseNumber(it) != null }?.trim().orEmpty()
    val prefix = first.takeWhile { it in "$€£¥" }
    val suffix = if (first.endsWith("%")) "%" else ""
    val whole = samples.all { s -> Specs.parseNumber(s)?.let { it == Math.floor(it) } ?: true }
    val body = if (whole && v == Math.floor(v)) "%,d".format(java.util.Locale.US, v.toLong())
        else "%,.2f".format(java.util.Locale.US, v).trimEnd('0').trimEnd('.')
    return (if (v < 0) "-" else "") + prefix + body.removePrefix("-") + suffix
}
