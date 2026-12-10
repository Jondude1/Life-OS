package com.jondude.lifeos.make

import com.jondude.lifeos.core.Logic
import com.jondude.lifeos.core.Msg
import com.jondude.lifeos.core.newId
import org.json.JSONObject

/**
 * A face offered, not built. When a need keeps coming back, Life OS (or Atlas, in the conversation) puts one quiet
 * card on Core: "You've come back to the car a few times. Want a face for it?" Nothing is made until Jon says yes,
 * and a "no thanks" is remembered so the same offer doesn't come back.
 */
data class Offer(
    val id: String = newId(),
    /** What the offer is about, as a short word or two; a declined key isn't offered again. */
    val key: String,
    /** The need, in Jon's own words where there are some, that the face would be built for. */
    val need: String,
    val reason: String,
    val created: Long = System.currentTimeMillis(),
    /** open, accepted or declined */
    val state: String = "open",
    /** app (noticed on the phone) or atlas (offered in the conversation) */
    val source: String = "app",
) {
    fun json(): JSONObject = JSONObject().put("id", id).put("key", key).put("need", need).put("reason", reason)
        .put("created", created).put("state", state).put("source", source)
    companion object {
        fun from(o: JSONObject) = Offer(o.optString("id"), o.optString("key"), o.optString("need"), o.optString("reason"),
            o.optLong("created"), o.optString("state", "open"), o.optString("source", "app"))
    }
}

/** Notices needs that keep coming back to the front door. Only reads what Jon typed; never builds anything. */
object NeedWatch {
    const val DAY = 24 * 60 * 60_000L
    const val WINDOW_DAYS = 21
    /** A need counts as coming back when it shows up on this many different days. */
    const val MIN_DAYS = 3
    /** A declined offer stays quiet this long; an accepted one never comes back. */
    const val DECLINED_DAYS = 90

    private val STOP = setOf(
        "the", "and", "for", "with", "that", "this", "what", "when", "where", "which", "who", "why", "how", "about", "from", "into", "onto",
        "have", "has", "had", "was", "were", "are", "is", "be", "been", "being", "do", "does", "did", "done", "doing", "can", "could",
        "would", "should", "will", "shall", "may", "might", "must", "need", "needs", "want", "wants", "like", "just", "also", "please",
        "thanks", "thank", "you", "your", "yours", "me", "my", "mine", "our", "ours", "we", "us", "they", "them", "their", "it", "its",
        "help", "make", "made", "show", "tell", "give", "get", "got", "let", "lets", "take", "put", "set", "add", "find", "look", "check",
        "know", "think", "going", "gonna", "really", "some", "any", "all", "more", "most", "much", "many", "very", "than", "then", "there",
        "here", "now", "today", "tomorrow", "tonight", "yesterday", "week", "weeks", "day", "days", "time", "times", "morning", "evening",
        "night", "next", "last", "thing", "things", "stuff", "something", "anything", "everything", "nothing", "one", "two", "three",
        "atlas", "life", "face", "board", "screen", "open", "again", "still", "start", "keep", "okay", "yes", "yeah", "sure", "good",
        "great", "work", "working", "new", "old", "right", "left", "back", "first", "other", "same", "each", "every", "own",
        "plan", "planning", "remind", "reminder", "note", "notes", "idea", "ideas", "list", "track", "tracking", "update", "updates",
    )

    fun words(text: String): List<String> = text.lowercase().split(Regex("[^a-z0-9']+"))
        .map { it.trim('\'').removeSuffix("'s") }
        .filter { it.length >= 3 && it !in STOP && !it.all(Char::isDigit) }
        .map { stem(it) }
        .distinct()

    /** A light stem so "invoices", "invoicing" and "invoice" count as one need. */
    fun stem(w: String): String = when {
        w.length > 6 && w.endsWith("ing") -> w.dropLast(3)
        w.length > 5 && w.endsWith("ies") -> w.dropLast(3) + "y"
        w.length > 4 && w.endsWith("es") && (w.endsWith("ches") || w.endsWith("shes") || w.endsWith("xes") || w.endsWith("sses")) -> w.dropLast(2)
        w.length > 4 && w.endsWith("s") && !w.endsWith("ss") -> w.dropLast(1)
        else -> w
    }

    data class Candidate(val key: String, val need: String, val days: Int, val asks: Int, val word: String = key)

    /** The word as Jon wrote it ("invoices"), for the sentence on the card. */
    fun surface(text: String, key: String): String = text.lowercase().split(Regex("[^a-z0-9']+"))
        .map { it.trim('\'').removeSuffix("'s") }.firstOrNull { it.length >= 3 && stem(it) == key } ?: key

    /**
     * Needs worth offering a face for: a word that came up in what Jon asked on at least [MIN_DAYS] different days in the
     * last [WINDOW_DAYS], that no face of his already covers, and that hasn't been offered (or turned down) lately.
     */
    fun candidates(chat: List<Msg>, faces: List<Made>, offers: List<Offer>, now: Long): List<Candidate> {
        val since = now - WINDOW_DAYS * DAY
        val asks = chat.filter { it.role == "jon" && it.ts >= since && it.text.length in 8..400 && Face.screenCommand(it.text) == null && Face.recallQuery(it.text) == null }
        if (asks.isEmpty()) return emptyList()
        val covered = faces.flatMap { words(it.title + " " + it.specJson.optString("need")) }.toSet()
        val quiet = offers.filter { it.state == "open" || it.state == "accepted" || now - it.created < DECLINED_DAYS * DAY }.map { it.key }.toSet()
        val byWord = mutableMapOf<String, MutableList<Msg>>()
        asks.forEach { m -> words(m.text).forEach { w -> byWord.getOrPut(w) { mutableListOf() } += m } }
        return byWord.mapNotNull { (w, ms) ->
            val days = ms.map { Logic.dayId(it.ts) }.distinct().size
            if (days < MIN_DAYS || w in covered || w in quiet) null
            else {
                val latest = ms.maxByOrNull { it.ts }!!.text.trim()
                Candidate(w, latest.take(200), days, ms.size, surface(latest, w))
            }
        }.sortedWith(compareByDescending<Candidate> { it.days }.thenByDescending { it.asks }.thenBy { it.key })
    }

    fun offerFor(c: Candidate, now: Long): Offer =
        Offer(key = c.key, need = c.need, reason = "You've come back to \"${c.word}\" on ${c.days} different days lately.", created = now)
}
