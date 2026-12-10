package com.jondude.lifeos.make

import org.json.JSONArray
import org.json.JSONObject

/** How one block of a face has been used: taps, when last, and how many times the face was opened since. */
data class BlockUse(val taps: Int = 0, val last: Long = 0, val opensSince: Int = 0) {
    fun json(): JSONObject = JSONObject().put("taps", taps).put("last", last).put("since", opensSince)
    companion object { fun from(o: JSONObject) = BlockUse(o.optInt("taps"), o.optLong("last"), o.optInt("since")) }
}

/** How a face has been used, kept on the phone only. It's never shown as a number; it only shapes the face. */
data class FaceUse(
    val id: String,
    val opens: Int = 0,
    val first: Long = 0,
    val last: Long = 0,
    val blocks: Map<String, BlockUse> = emptyMap(),
    /** When Jon last said "keep it" to a suggested tidy; nothing is suggested again for a while after. */
    val dismissed: Long = 0,
) {
    fun json(): JSONObject = JSONObject().put("id", id).put("opens", opens).put("first", first).put("last", last).put("dismissed", dismissed)
        .put("blocks", JSONObject().apply { blocks.forEach { (k, v) -> put(k, v.json()) } })
    fun block(key: String) = blocks[key] ?: BlockUse()
    companion object {
        fun from(o: JSONObject): FaceUse {
            val b = o.optJSONObject("blocks") ?: JSONObject()
            return FaceUse(o.optString("id"), o.optInt("opens"), o.optLong("first"), o.optLong("last"),
                b.keys().asSequence().associateWith { k -> BlockUse.from(b.optJSONObject(k) ?: JSONObject()) }, o.optLong("dismissed"))
        }
    }
}

/** A change offered for a face that has drifted from how Jon uses it. */
data class Tidy(val blocks: List<FaceBlock>, val moved: List<String>, val dropped: List<String>, val sentence: String)

/**
 * Faces that refine themselves from use. A block Jon keeps passing over fades (it folds to one line he can open
 * again), and when a face has drifted, the face offers a tidy: the blocks he uses move up and the empty ones he
 * never touches go. Nothing changes on its own except the fold, and a tidy can be undone.
 */
object Refine {
    const val DAY = 24 * 60 * 60_000L
    /** A face has to be lived with for a while before anything fades. */
    const val SETTLE_OPENS = 6
    const val SETTLE_DAYS = 7
    /** A block fades after the face has been opened this many times with no touch on it. */
    const val QUIET_OPENS = 6
    /** After "keep it", no tidy is offered again for this long. */
    const val QUIET_DAYS = 30

    /** Blocks Jon acts on. Read-only windows (calendar, compass, journal) count as used just by being there, so they never fade. */
    val TOUCHABLE = setOf("checklist", "numbers", "scratch", "actions", "top3", "habits", "made", "collection", "custom")

    fun opened(u: FaceUse, keys: List<String>, now: Long): FaceUse = u.copy(
        opens = u.opens + 1, first = if (u.first == 0L) now else u.first, last = now,
        blocks = keys.associateWith { k -> u.block(k).let { it.copy(opensSince = it.opensSince + 1) } })

    fun touched(u: FaceUse, key: String, now: Long): FaceUse =
        u.copy(blocks = u.blocks + (key to u.block(key).let { it.copy(taps = it.taps + 1, last = now, opensSince = 0) }))

    fun settled(u: FaceUse, now: Long) = u.opens >= SETTLE_OPENS && u.first > 0 && now - u.first >= SETTLE_DAYS * DAY

    /** Folded to one line: a block he can act on, that he's passed over every time lately. */
    fun faded(b: FaceBlock, u: FaceUse, now: Long): Boolean =
        b.type in TOUCHABLE && settled(u, now) && u.block(b.key).opensSince >= QUIET_OPENS

    /** Whether a block still holds something Jon put in it; those are never dropped, only moved down. */
    fun holds(b: FaceBlock): Boolean {
        val items = b.args.optJSONArray("items")
        return when (b.type) {
            "scratch" -> b.args.optString("text").isNotBlank()
            "checklist" -> (items?.length() ?: 0) > 0
            "numbers" -> items != null && (0 until items.length()).any { items.optJSONObject(it)?.optString("value").orEmpty().isNotBlank() }
            "custom" -> (b.args.optJSONObject("state")?.length() ?: 0) > 0
            else -> false
        }
    }

    /** The tidy to offer, or null when the face already fits how it's used or Jon said to keep it lately. */
    fun proposal(spec: FaceSpec, u: FaceUse, now: Long): Tidy? {
        if (spec.screen != null || spec.blocks.size < 2 || !settled(u, now)) return null
        if (u.dismissed > 0 && now - u.dismissed < QUIET_DAYS * DAY) return null
        val quiet = spec.blocks.filter { faded(it, u, now) }
        if (quiet.isEmpty()) return null
        val dropped = quiet.filter { !holds(it) && it.type != "text" }
        val keep = spec.blocks.filter { it !in dropped }
        // An opening line of text stays on top; then the blocks he uses, most used first; then the rest in their
        // order; the quiet ones he's kept go to the bottom.
        val lead = keep.firstOrNull()?.takeIf { it.type == "text" }?.let { listOf(it) } ?: emptyList()
        val used = keep.filter { it !in lead && it !in quiet && u.block(it.key).taps > 0 }.sortedByDescending { u.block(it.key).taps }
        val rest = keep.filter { it !in lead && it !in used && it !in quiet }
        val ordered = lead + used + rest + quiet.filter { it in keep }
        val moved = used.filter { ordered.indexOf(it) < keep.indexOf(it) }.map { name(it) }
        if (dropped.isEmpty() && ordered.map { it.key } == keep.map { it.key }) return null
        val parts = mutableListOf<String>()
        if (moved.isNotEmpty()) parts += "move ${list(moved)} up"
        if (dropped.isNotEmpty()) parts += "take away ${list(dropped.map { name(it) })}, which you haven't used lately"
        val stays = quiet.filter { it in keep && ordered.indexOf(it) > keep.indexOf(it) }
        if (stays.isNotEmpty()) parts += "move ${list(stays.map { name(it) })} to the bottom"
        if (parts.isEmpty()) return null
        return Tidy(ordered, moved, dropped.map { name(it) }, parts.joinToString(", ").replaceFirstChar { it.uppercase() } + ".")
    }

    fun apply(spec: JSONObject, t: Tidy): JSONObject = JSONObject(spec.toString())
        .put("blocks", JSONArray().apply { t.blocks.forEach { put(it.json()) } })

    fun name(b: FaceBlock): String = b.title.ifBlank { if (b.live) Face.liveName(b.type) else Face.blockName(b.type) }

    private fun list(names: List<String>): String = when (names.size) {
        0 -> ""; 1 -> names[0]; 2 -> "${names[0]} and ${names[1]}"
        else -> names.dropLast(1).joinToString(", ") + " and " + names.last()
    }
}
