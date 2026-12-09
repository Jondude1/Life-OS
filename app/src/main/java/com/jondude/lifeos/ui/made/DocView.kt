package com.jondude.lifeos.ui.made

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.jondude.lifeos.make.ChecklistSpec
import com.jondude.lifeos.make.Made
import com.jondude.lifeos.make.Markdown
import com.jondude.lifeos.make.MdBlock
import com.jondude.lifeos.make.Specs
import com.jondude.lifeos.make.Workshop
import com.jondude.lifeos.ui.Body
import com.jondude.lifeos.ui.CheckCircle
import com.jondude.lifeos.ui.Hairline
import com.jondude.lifeos.ui.Holo
import com.jondude.lifeos.ui.HoloButton
import com.jondude.lifeos.ui.Label
import java.io.ByteArrayInputStream

fun inline(s: String, base: Color = Holo.text): AnnotatedString = buildAnnotatedString {
    Markdown.spans(s).forEach { sp ->
        withStyle(SpanStyle(
            color = when { sp.link.isNotEmpty() -> Holo.cyan; sp.code -> Color(0xFFFFD60A); else -> base },
            fontWeight = if (sp.bold) FontWeight.SemiBold else null,
            fontStyle = if (sp.italic) FontStyle.Italic else null,
            fontFamily = if (sp.code) Holo.mono else null,
            fontSize = if (sp.code) 14.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
            background = if (sp.code) Color(0x1AFFFFFF) else Color.Unspecified,
            textDecoration = when { sp.strike -> TextDecoration.LineThrough; sp.link.isNotEmpty() -> TextDecoration.Underline; else -> null },
        )) { append(sp.text) }
    }
}

/** A Markdown document, set like an Apple reading view. Links show but don't open: they came from what was read. */
@Composable
fun DocView(markdown: String) {
    val blocks = remember(markdown) { Markdown.parse(markdown) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Spacer(Modifier.height(4.dp)) }
        items(blocks) { b -> MdBlockView(b) }
        item { BottomSpace() }
    }
}

@Composable
private fun MdBlockView(b: MdBlock) {
    when (b) {
        is MdBlock.Heading -> Text(inline(b.text), Modifier.padding(top = if (b.level <= 2) 10.dp else 4.dp),
            fontFamily = if (b.level == 1) Holo.display else Holo.sans,
            fontWeight = if (b.level == 1) FontWeight.Bold else FontWeight.SemiBold,
            fontSize = when (b.level) { 1 -> 32.sp; 2 -> 22.sp; 3 -> 18.sp; else -> 16.sp },
            lineHeight = when (b.level) { 1 -> 36.sp; 2 -> 28.sp; else -> 24.sp },
            color = if (b.level >= 3) Holo.cyan else Holo.text)
        is MdBlock.Para -> Text(inline(b.text), fontFamily = Holo.sans, fontSize = 16.sp, lineHeight = 25.sp, color = Holo.text)
        is MdBlock.ListItem -> Row(Modifier.padding(start = (b.indent * 18).dp)) {
            val mark = when { b.task == true -> "☑"; b.task == false -> "☐"; b.ordered -> "${b.number}."; else -> "•" }
            Text(mark, Modifier.width(if (b.ordered) 26.dp else 18.dp), color = if (b.task == true) Holo.green else Holo.cyan,
                fontFamily = Holo.sans, fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
            Text(inline(b.text, if (b.task == true) Holo.text2 else Holo.text), fontFamily = Holo.sans, fontSize = 16.sp, lineHeight = 24.sp)
        }
        is MdBlock.Quote -> Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(Holo.cyan, RoundedCornerShape(2.dp)))
            Spacer(Modifier.width(12.dp))
            Text(inline(b.text, Holo.text2), fontFamily = Holo.sans, fontSize = 16.sp, lineHeight = 24.sp, fontStyle = FontStyle.Italic)
        }
        is MdBlock.Code -> Box(Modifier.fillMaxWidth().background(Color(0x14FFFFFF), RoundedCornerShape(12.dp))
            .border(1.dp, Holo.stroke, RoundedCornerShape(12.dp)).horizontalScroll(rememberScrollState()).padding(12.dp)) {
            Text(b.text, fontFamily = Holo.mono, fontSize = 13.sp, lineHeight = 19.sp, color = Color(0xFFE6EDF3))
        }
        is MdBlock.Table -> Box(Modifier.fillMaxWidth().background(Holo.glass, RoundedCornerShape(14.dp))
            .horizontalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
            Column {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    b.header.forEach { Text(inline(it, Holo.text2), Modifier.widthIn(min = 70.dp, max = 220.dp).padding(end = 14.dp),
                        fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
                }
                b.rows.forEach { r ->
                    Hairline()
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        r.forEachIndexed { i, c -> if (i < b.header.size) Text(inline(c), Modifier.widthIn(min = 70.dp, max = 220.dp).padding(end = 14.dp),
                            fontFamily = Holo.sans, fontSize = 14.sp, lineHeight = 20.sp) }
                    }
                }
            }
        }
        MdBlock.Rule -> Hairline(Modifier.padding(vertical = 6.dp))
    }
}

/** A checklist you can tick; ticks are saved straight back to the thing Atlas made. */
@Composable
fun ChecklistView(m: Made) {
    val spec = remember(m.spec) { Specs.checklist(m.specJson) }
    val done = spec.items.count { it.done }
    fun save(items: List<com.jondude.lifeos.make.CheckItem>) {
        Workshop.update(m.copy(spec = ChecklistSpec(items).json().toString()))
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item {
            Column(Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Body("$done of ${spec.items.size} done", size = 16, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    if (done > 0) HoloButton("Clear ticks", color = Holo.muted) { save(spec.items.map { it.copy(done = false) }) }
                }
                LinearProgressIndicator(progress = { if (spec.items.isEmpty()) 0f else done.toFloat() / spec.items.size },
                    modifier = Modifier.fillMaxWidth().height(6.dp), color = Holo.amber, trackColor = Holo.fill)
            }
        }
        var lastSection = ""
        spec.items.forEachIndexed { i, it ->
            if (it.section.isNotBlank() && it.section != lastSection) {
                lastSection = it.section
                item(key = "s$i") { Label(it.section, Holo.amber, Modifier.padding(top = 14.dp, bottom = 4.dp)) }
            }
            item(key = "i$i") {
                Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    CheckCircle(it.done, Holo.amber) { save(spec.items.mapIndexed { k, x -> if (k == i) x.copy(done = !x.done) else x }) }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(inline(it.text, if (it.done) Holo.text3 else Holo.text), fontFamily = Holo.sans, fontSize = 16.sp, lineHeight = 22.sp,
                            textDecoration = if (it.done) TextDecoration.LineThrough else null)
                        if (it.note.isNotBlank()) Body(it.note, Holo.text2, 13)
                    }
                }
            }
        }
        item { BottomSpace() }
    }
}

/**
 * A page Atlas wrote, in a locked-down web view: scripts run so it can be interactive, but it can't load
 * anything from the network, open links, or read files. Everything it needs has to be inside the page.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PageView(html: String) {
    val doc = remember(html) { wrapPage(html) }
    AndroidView(factory = { ctx ->
        WebView(ctx).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.blockNetworkLoads = true
            settings.setSupportMultipleWindows(false)
            settings.javaScriptCanOpenWindowsAutomatically = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    val u = request.url.toString()
                    return if (u.startsWith("data:") || u == "about:blank") null
                    else WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                }
            }
            loadDataWithBaseURL("https://made.lifeos.invalid/", doc, "text/html", "utf-8", null)
        }
    }, update = { v -> if (v.tag != doc) { v.tag = doc; v.loadDataWithBaseURL("https://made.lifeos.invalid/", doc, "text/html", "utf-8", null) } },
        modifier = Modifier.fillMaxSize())
}

/** A bare fragment or SVG gets a dark page around it so it fits the app. Full documents are left alone. */
fun wrapPage(html: String): String {
    val h = html.trim()
    if (h.startsWith("<!doctype", true) || h.startsWith("<html", true)) return h
    return """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<style>html,body{margin:0;background:#000;color:#F5F7FA;font:16px/1.5 -apple-system,Roboto,system-ui,sans-serif}
body{padding:16px}a{color:#3DDCFF}table{border-collapse:collapse}td,th{padding:6px 10px;border-bottom:1px solid #ffffff1a}
button{background:#3DDCFF;color:#000;border:0;border-radius:999px;padding:10px 16px;font-weight:600}
input,select,textarea{background:#ffffff14;color:#fff;border:1px solid #ffffff22;border-radius:12px;padding:10px}svg{max-width:100%;height:auto}</style>
</head><body>$h</body></html>"""
}
