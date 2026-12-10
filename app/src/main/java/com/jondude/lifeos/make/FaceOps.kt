package com.jondude.lifeos.make

import com.jondude.lifeos.brain.VaultSync
import com.jondude.lifeos.core.Store
import org.json.JSONObject

/** Faces kept on the phone: find, pin, save changes made on a face, and build a starter face when Atlas can't be reached. */
object FaceOps {
    fun all(): List<Made> = Store.made.all.filter { it.kind == Kind.FACE }.sortedByDescending { it.updated }
    fun pinned(list: List<Made> = Store.made.all): List<Made> =
        list.filter { it.kind == Kind.FACE && Face.pinned(it.specJson) }.sortedBy { it.title.lowercase() }

    /** A face by its name or the need it was made for; falls back to anything made with that name. */
    fun find(q: String): Made? {
        val s = q.trim().lowercase()
        if (s.isEmpty()) return null
        val words = s.split(Regex("\\W+")).filter { it.length > 2 && it !in setOf("the", "for", "from", "about", "one", "that", "with") }
        fun hay(m: Made) = (m.title + " " + m.specJson.optString("need")).lowercase()
        val faces = all()
        return faces.firstOrNull { it.title.lowercase() == s }
            ?: faces.firstOrNull { hay(it).contains(s) }
            ?: faces.firstOrNull { m -> words.isNotEmpty() && words.all { hay(m).contains(it.take(5)) } }
            ?: faces.maxByOrNull { m -> words.count { hay(m).contains(it.take(5)) } }?.takeIf { m -> words.count { hay(m).contains(it.take(5)) } * 2 >= words.size && words.isNotEmpty() }
            ?: Workshop.find(q)
    }

    /**
     * What the front door can open on the phone, with no round trip to the brain: one of the app's screens
     * ("open Career", "settings"), a face by its exact name ("trip board"), or "bring back the one from the interview prep".
     */
    fun recall(text: String): Made? {
        Face.screenCommand(text)?.let { return screen(it) }
        val bare = text.trim().trimEnd('.', '!', '?').replace(Regex("^(?:please\\s+)?(?:open|show(?: me)?|bring back|bring up|pull up)\\s+(?:the\\s+|my\\s+)?", RegexOption.IGNORE_CASE), "")
        all().firstOrNull { it.title.equals(bare, ignoreCase = true) }?.let { return it }
        return Face.recallQuery(text)?.let { find(it) }
    }

    /** The face for one of the app's screens, made the first time it's needed. */
    fun screen(name: String): Made? {
        if (name !in Face.SCREENS) return null
        all().firstOrNull { runCatching { Face.spec(it.specJson).screen }.getOrNull() == name }?.let { return it }
        return try { Workshop.make(Kind.FACE, Face.screenTitle(name), Face.screenSpec(name), source = "app").first } catch (_: SpecError) { null }
    }

    /** Brings one of the app's screens up over the front door. */
    fun openScreen(name: String) { screen(name)?.let { Workshop.showing.value = it.id } }

    fun save(m: Made, spec: JSONObject) {
        val updated = m.copy(spec = spec.toString())
        Workshop.update(updated)
        Store.made.get(m.id)?.let { VaultSync.made(it) }
    }

    fun pin(m: Made, on: Boolean) = save(m, Face.setPinned(m.specJson, on))

    /** A starter face for a common need, made on the phone. Null when the need isn't one it knows. */
    fun buildLocal(need: String): Made? {
        val (title, spec) = Face.template(need) ?: return null
        return try {
            val (m, _) = Workshop.make(Kind.FACE, title, spec, source = "phone")
            VaultSync.made(m)
            m
        } catch (_: SpecError) { null }
    }

    /** Makes any collection a face's blocks describe, so its records have somewhere to go before it's first opened. */
    fun ensureCollections(m: Made) {
        val spec = runCatching { Face.spec(m.specJson) }.getOrNull() ?: return
        spec.blocks.filter { it.type == "collection" && it.args.has("fields") }.forEach { b ->
            runCatching { CollectionOps.ensure(Collections.def(JSONObject().put("name", b.args.optString("name"))
                .put("title", b.title.ifBlank { b.args.optString("name") }).put("fields", b.args.optJSONArray("fields")))) }
        }
    }

    // ---------- Refining from use ----------

    fun use(id: String): FaceUse = Store.faceUse.get(id) ?: FaceUse(id)

    /** Jon opened the face: counts toward settling it, and toward fading blocks he passes over. */
    fun opened(m: Made) {
        val spec = runCatching { Face.spec(m.specJson) }.getOrNull() ?: return
        if (spec.screen != null) return
        Store.faceUse.upsert(Refine.opened(use(m.id), spec.blocks.map { it.key }, System.currentTimeMillis()))
    }

    /** Jon used a block: ticked, typed, tapped. */
    fun touched(m: Made, key: String) {
        if (key.isBlank()) return
        Store.faceUse.upsert(Refine.touched(use(m.id), key, System.currentTimeMillis()))
    }

    /** "Keep it as it is": no tidy is offered for this face for a while. */
    fun keepAsIs(m: Made) = Store.faceUse.upsert(use(m.id).copy(dismissed = System.currentTimeMillis()))

    /** Applies an offered tidy. It replaces the face like any edit, so Undo puts the old one back. */
    fun tidy(m: Made, t: Tidy): Made {
        val (n, _) = Workshop.make(Kind.FACE, m.title, Refine.apply(m.specJson, t), source = m.source, replaces = m.id)
        // The kept blocks start fresh, so nothing fades again straight away.
        val u = use(m.id)
        Store.faceUse.upsert(u.copy(blocks = t.blocks.associate { it.key to u.block(it.key).copy(opensSince = 0) }))
        VaultSync.made(n)
        return n
    }

    // ---------- Faces offered for needs that keep coming back ----------

    fun openOffer(): Offer? = Store.offers.all.filter { it.state == "open" }.maxByOrNull { it.created }

    /** Looks for a need that keeps coming back and, when there is one and no offer is waiting, puts one up. */
    fun noticeNeeds(now: Long = System.currentTimeMillis()): Offer? {
        if (openOffer() != null) return null
        val c = NeedWatch.candidates(Store.chat.all, all(), Store.offers.all, now).firstOrNull() ?: return null
        return NeedWatch.offerFor(c, now).also { Store.offers.add(it) }
    }

    fun offer(need: String, reason: String, source: String = "atlas"): Offer {
        Store.offers.all.filter { it.state == "open" }.forEach { Store.offers.upsert(it.copy(state = "replaced")) }
        val key = NeedWatch.words(need).firstOrNull() ?: Collections.slug(need).take(20)
        return Offer(key = key, need = need.trim().take(300), reason = reason.trim().take(200), source = source).also { Store.offers.add(it) }
    }

    fun answer(o: Offer, yes: Boolean) = Store.offers.upsert(o.copy(state = if (yes) "accepted" else "declined"))
}
