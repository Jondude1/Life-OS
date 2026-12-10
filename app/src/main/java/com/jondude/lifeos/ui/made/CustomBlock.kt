package com.jondude.lifeos.ui.made

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.jondude.lifeos.brain.Actions
import com.jondude.lifeos.core.Proposed
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.make.Face
import com.jondude.lifeos.make.FaceBlock
import com.jondude.lifeos.make.FaceData
import com.jondude.lifeos.make.FaceOps
import com.jondude.lifeos.make.Made
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.ByteArrayInputStream

/**
 * A custom block: a small page Atlas wrote for something the other blocks can't show. It runs in a locked-down web
 * view (no network, no files, no links out) and talks to the app through one bridge:
 *  - lifeos.read(name): a read-only copy of data the block named in "reads"
 *  - lifeos.state / lifeos.save(obj): what the block keeps inside the face
 *  - lifeos.act(action): one of Atlas's own actions, in its zone (green acts and can be undone, amber waits for
 *    Jon's OK on Core, anything else is refused). Only right after Jon touches the block, and only a few a minute.
 */
object CustomBridge {
    /** What a page may ask for. Device launches, messages, making things and settings stay with Atlas. */
    val ALLOWED = setOf(
        "add_idea", "add_note", "log_energy", "add_role", "set_step", "vault_note", "remind", "set_timer", "home",
        "set_top3", "done_top3", "add_goal", "goal_progress", "add_habit", "check_habit", "journal", "add_win",
        "add_person", "log_contact", "add_record", "update_record", "delete_record", "add_task", "add_event", "complete_task",
    )
    const val TOUCH_WINDOW_MS = 5_000L
    const val ACTS_PER_MINUTE = 6

    /** Whether an act may go ahead: a type pages may use, a touch just before it, and under the per-minute cap. */
    fun mayAct(type: String, lastTouch: Long, recent: List<Long>, now: Long): String? = when {
        type !in ALLOWED -> "A custom block can't do \"$type\"."
        now - lastTouch > TOUCH_WINDOW_MS -> "A custom block only acts when you tap it."
        recent.count { now - it < 60_000L } >= ACTS_PER_MINUTE -> "Too many actions from this block; try again in a minute."
        else -> null
    }

    val SCRIPT = """<script>(function(){var p={},n=0;
window.lifeos={
 read:function(name){try{return JSON.parse(LifeOSBridge.read(String(name)));}catch(e){return {ok:false,error:String(e)};}},
 state:(function(){try{return JSON.parse(LifeOSBridge.state());}catch(e){return {};}})(),
 save:function(o){window.lifeos.state=o||{};return LifeOSBridge.save(JSON.stringify(o||{}));},
 act:function(a){return new Promise(function(res){var id='a'+(++n);p[id]=res;LifeOSBridge.act(id,JSON.stringify(a||{}));});}
};
window.__lifeosDone=function(id,r){var f=p[id];delete p[id];if(f)f(r);};
function h(){try{LifeOSBridge.height(Math.ceil(document.documentElement.scrollHeight));}catch(e){}}
window.addEventListener('load',h);if(window.ResizeObserver){new ResizeObserver(h).observe(document.documentElement);}
})();</script>"""

    fun page(html: String): String {
        val doc = wrapPage(html)
        val m = Regex("<head[^>]*>", RegexOption.IGNORE_CASE).find(doc)
        return if (m != null) doc.substring(0, m.range.last + 1) + SCRIPT + doc.substring(m.range.last + 1) else SCRIPT + doc
    }
}

private class Bridge(
    private val ctx: android.content.Context,
    private val faceId: String,
    private val bi: Int,
    private val key: String,
    private val reads: List<String>,
    private val scope: CoroutineScope,
    private val onHeight: (Int) -> Unit,
) {
    var view: WebView? = null
    @Volatile var lastTouch = 0L
    private val acts = mutableListOf<Long>()
    private val main = Handler(Looper.getMainLooper())

    private fun made(): Made? = Store.made.get(faceId)

    @JavascriptInterface fun read(name: String): String = FaceData.read(ctx, name, reads).toString()

    @JavascriptInterface fun state(): String =
        made()?.let { runCatching { Face.spec(it.specJson).blocks.getOrNull(bi)?.args?.optJSONObject("state") }.getOrNull() }?.toString() ?: "{}"

    @JavascriptInterface fun save(json: String): Boolean {
        val o = try { JSONObject(json) } catch (_: Exception) { return false }
        if (o.toString().length > 8000) return false
        main.post { made()?.let { m -> FaceOps.save(m, Face.setState(m.specJson, bi, o)); FaceOps.touched(m, key) } }
        return true
    }

    @JavascriptInterface fun height(px: Int) { main.post { onHeight(px) } }

    @JavascriptInterface fun act(id: String, json: String) {
        val o = try { JSONObject(json) } catch (_: Exception) { JSONObject() }
        val type = o.optString("type")
        val now = System.currentTimeMillis()
        val refused = synchronized(acts) { CustomBridge.mayAct(type, lastTouch, acts, now).also { if (it == null) acts += now } }
        if (refused != null) { reply(id, JSONObject().put("ok", false).put("state", "refused").put("message", refused)); return }
        scope.launch {
            val rec = Actions.handle(ctx, Proposed(type, JSONObject(o.toString()).apply { remove("type") }))
            made()?.let { FaceOps.touched(it, key) }
            reply(id, JSONObject().put("ok", rec.state == "done" || rec.state == "pending").put("state", rec.state).put("message", rec.label))
        }
    }

    private fun reply(id: String, r: JSONObject) {
        val safeId = id.filter { it.isLetterOrDigit() }.take(12)
        main.post { view?.evaluateJavascript("window.__lifeosDone&&window.__lifeosDone('$safeId',$r)", null) }
    }
}

/** The one way in to the app from a custom block's page; only Bridge's annotated methods are visible to it. */
private fun attach(w: WebView, bridge: Bridge) = w.addJavascriptInterface(bridge, "LifeOSBridge")

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun CustomBlockView(m: Made, bi: Int, b: FaceBlock) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var heightPx by remember(m.id, bi) { mutableIntStateOf(0) }
    val fixed = b.args.optInt("height", 0)
    val html = b.args.optString("html")
    val reads = remember(b.args.toString()) { b.args.optJSONArray("reads")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList() }
    val doc = remember(html) { CustomBridge.page(html) }
    val bridge: Bridge = remember(m.id, bi, doc) { Bridge(ctx.applicationContext, m.id, bi, b.key, reads, scope) { heightPx = it } }
    DisposableEffect(bridge) { onDispose { bridge.view = null } }
    // The page sets its own height once it has laid out, within sensible bounds; a set height wins.
    val h = if (fixed > 0) fixed else if (heightPx > 0) heightPx.coerceIn(80, 1200) else 220
    androidx.compose.runtime.key(doc) { AndroidView(factory = { c ->
        WebView(c).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.blockNetworkLoads = true
            settings.setSupportMultipleWindows(false)
            settings.javaScriptCanOpenWindowsAutomatically = false
            isVerticalScrollBarEnabled = false
            setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_UP) bridge.lastTouch = System.currentTimeMillis(); false }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    val u = request.url.toString()
                    return if (u.startsWith("data:") || u == "about:blank") null
                    else WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                }
            }
            attach(this, bridge)
            bridge.view = this
            tag = doc
            loadDataWithBaseURL("https://face.lifeos.invalid/", doc, "text/html", "utf-8", null)
        }
    }, update = { v -> bridge.view = v; if (v.tag != doc) { v.tag = doc; v.loadDataWithBaseURL("https://face.lifeos.invalid/", doc, "text/html", "utf-8", null) } },
        modifier = Modifier.fillMaxWidth().height(h.dp)) }
}
