package com.jondude.lifeos

import com.jondude.lifeos.core.Msg
import com.jondude.lifeos.make.BlockUse
import com.jondude.lifeos.make.Collections
import com.jondude.lifeos.make.Face
import com.jondude.lifeos.make.FaceUse
import com.jondude.lifeos.make.Kind
import com.jondude.lifeos.make.Made
import com.jondude.lifeos.make.NeedWatch
import com.jondude.lifeos.make.Offer
import com.jondude.lifeos.make.Rec
import com.jondude.lifeos.make.Refine
import com.jondude.lifeos.make.SpecError
import com.jondude.lifeos.ui.made.CustomBridge
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The rest of Phase 2: collections, faces that refine from use, faces offered for needs that come back, custom blocks. */
class PhaseTwoTest {
    private val day = 24 * 60 * 60_000L
    private val now = 1_800_000_000_000L

    // ---------- Collections ----------

    private val debts = Collections.def(JSONObject("""{"name":"Debts","fields":["Lender",{"name":"Balance","type":"money"},
        {"name":"Due","type":"date"},{"name":"Status","options":["open","paid"]},{"name":"Autopay","type":"yesno"}]}"""))

    @Test fun readsALooseCollection() {
        assertEquals("debts", debts.name)
        assertEquals("Debts", debts.title)
        assertEquals(listOf("lender", "balance", "due", "status", "autopay"), debts.fields.map { it.name })
        assertEquals(listOf("text", "money", "date", "choice", "yesno"), debts.fields.map { it.type })
        assertEquals(listOf("open", "paid"), debts.field("Status")!!.options)
        // It survives a round trip through its JSON.
        assertEquals(debts.fields, com.jondude.lifeos.make.CollectionDef.from(debts.json()).fields)
    }

    @Test fun refusesACollectionWithNothingToHold() {
        for (bad in listOf("""{"name":"x"}""", """{"fields":["a"]}""", """{"name":"x","fields":[]}""")) {
            try { Collections.def(JSONObject(bad)); fail("should refuse $bad") } catch (_: SpecError) {}
        }
    }

    @Test fun checksValuesAgainstTheirFields() {
        val v = Collections.values(debts, JSONObject("""{"Lender":"Card A","balance":"$1,200.50","due":"2026-12-31","status":"PAID","autopay":true,"nope":"x"}"""))
        assertEquals("Card A", v.getString("lender"))
        assertEquals("1200.5", v.getString("balance"))
        assertEquals("paid", v.getString("status"))
        assertEquals("yes", v.getString("autopay"))
        assertFalse(v.has("nope"))
        // A blank stays blank, never zero.
        assertEquals("", Collections.values(debts, JSONObject("""{"balance":""}""")).getString("balance"))
        for (bad in listOf("""{"balance":"lots"}""", """{"due":"next week"}""", """{"status":"maybe"}""", """{"autopay":"sometimes"}""")) {
            try { Collections.values(debts, JSONObject(bad)); fail("should refuse $bad") } catch (e: SpecError) { assertTrue(e.message!!.isNotBlank()) }
        }
        // A change keeps what it doesn't touch.
        val base = JSONObject().put("lender", "Card A").put("balance", "90")
        assertEquals("Card A", Collections.values(debts, JSONObject("""{"balance":80}"""), base).getString("lender"))
    }

    private fun rec(bal: String, t: Long) = Rec(coll = "debts", values = JSONObject().put("balance", bal), created = t, updated = t)

    @Test fun addsUpRecords() {
        val recs = listOf(rec("100", 1), rec("50.5", 3), rec("", 2), Rec(coll = "other", values = JSONObject().put("balance", "999")))
        assertEquals(150.5, Collections.aggregate(debts, recs, "balance", "sum")!!, 0.001)
        // count is every record, filled in or not.
        assertEquals(3.0, Collections.aggregate(debts, recs, "balance", "count")!!, 0.001)
        assertEquals(75.25, Collections.aggregate(debts, recs, "balance", "avg")!!, 0.001)
        assertEquals(50.5, Collections.aggregate(debts, recs, "balance", "min")!!, 0.001)
        assertEquals(100.0, Collections.aggregate(debts, recs, "balance", "max")!!, 0.001)
        assertEquals(50.5, Collections.aggregate(debts, recs, "balance", "latest")!!, 0.001)
        // Nothing to add up is unknown, not zero.
        assertNull(Collections.aggregate(debts, emptyList(), "balance", "sum"))
        assertEquals("debts" to "balance", Collections.ref("Debts.Balance"))
        assertNull(Collections.ref("no dot here"))
        assertEquals("3,220", Collections.group(3220.0))
        assertEquals("-1,234,567.5", Collections.group(-1234567.5))
        assertEquals("999", Collections.group(999.0))
    }

    @Test fun mirrorsACollectionToTheVault() {
        val md = Collections.markdown(debts, listOf(Rec(coll = "debts", values = JSONObject().put("lender", "Card | A").put("balance", "1200"))))
        assertTrue(md.contains("| Lender | Balance |"))
        assertTrue(md.contains("Card \\| A"))
        assertTrue(md.contains("\$1,200"))
        assertTrue(md.contains("Totals:"))
    }

    @Test fun findsARecordByAWordInIt() {
        val a = Rec(id = "r1", coll = "debts", values = JSONObject().put("lender", "Card A"))
        val b = Rec(id = "r2", coll = "debts", values = JSONObject().put("lender", "Car loan"))
        assertEquals("r2", Collections.match(debts, listOf(a, b), "r2")!!.id)
        assertEquals("r2", Collections.match(debts, listOf(a, b), "car loan")!!.id)
        assertEquals("r1", Collections.match(debts, listOf(a, b), "card")!!.id)
        assertNull(Collections.match(debts, listOf(a, b), "boat"))
    }

    // ---------- New blocks in a face ----------

    private val face = JSONObject("""{"need":"get on top of what I owe","blocks":[
        {"type":"text","text":"Where it stands."},
        {"type":"records","title":"Debts","fields":["Lender","Balance:money"]},
        {"type":"numbers","title":"Totals","items":[{"label":"Owed","from":"debts.balance","op":"sum","value":"5"},{"label":"Rate","value":"4"}]},
        {"type":"html","title":"Payoff","html":"<p>hi</p>","reads":["habits","collection:Debts","secrets"],"height":5000,"state":{"n":1}},
        {"type":"checklist","title":"Steps","items":["Call the lender"]},
        {"type":"checklist","title":"Steps","items":["Second list"]}
    ]}""")

    @Test fun readsCollectionAndCustomBlocks() {
        val f = Face.spec(face)
        assertEquals(listOf("text", "collection", "numbers", "custom", "checklist", "checklist"), f.blocks.map { it.type })
        val coll = f.blocks[1]
        assertEquals("debts", coll.args.getString("name"))
        assertEquals(2, coll.args.getJSONArray("fields").length())
        // A figure from a collection is never typed in.
        val owed = f.blocks[2].args.getJSONArray("items").getJSONObject(0)
        assertEquals("debts.balance", owed.getString("from"))
        assertEquals("", owed.getString("value"))
        val custom = f.blocks[3].args
        assertEquals(listOf("habits", "collection:debts"), (0 until custom.getJSONArray("reads").length()).map { custom.getJSONArray("reads").getString(it) })
        assertEquals(1200, custom.getInt("height"))
        assertEquals(1, custom.getJSONObject("state").getInt("n"))
        // Every block gets a lasting key; two with the same name stay apart.
        val keys = f.blocks.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        assertTrue(keys.all { it.isNotBlank() })
        // Keys survive saving and reading back.
        assertEquals(keys, Face.spec(f.json()).blocks.map { it.key })
        assertTrue(Face.markdown("Debts", f).contains("Collections/debts"))
    }

    @Test fun refusesACustomBlockThatIsTooBig() {
        val big = JSONObject().put("need", "x").put("blocks", JSONArray().put(JSONObject().put("type", "custom").put("html", "x".repeat(30_000))))
        try { Face.spec(big); fail("too big") } catch (_: SpecError) {}
    }

    @Test fun savesStateOnlyIntoACustomBlock() {
        val spec = Face.spec(face).json()
        val s = JSONObject().put("count", 3)
        assertEquals(3, Face.setState(spec, 3, s).getJSONArray("blocks").getJSONObject(3).getJSONObject("state").getInt("count"))
        assertFalse(Face.setState(spec, 4, s).getJSONArray("blocks").getJSONObject(4).has("state"))
    }

    // ---------- Refining from use ----------

    private fun lived(spec: com.jondude.lifeos.make.FaceSpec, touches: Map<Int, Int>, opens: Int = 8): FaceUse {
        var u = FaceUse("f")
        val keys = spec.blocks.map { it.key }
        for (o in 0 until opens) {
            val t = now - (opens - o) * day
            u = Refine.opened(u, keys, t)
            touches.forEach { (i, n) -> if (o < n) u = Refine.touched(u, keys[i], t) }
        }
        return u
    }

    @Test fun nothingFadesBeforeAFaceIsLivedWith() {
        val f = Face.spec(face)
        val fresh = Refine.opened(FaceUse("f"), f.blocks.map { it.key }, now)
        assertFalse(f.blocks.any { Refine.faded(it, fresh, now) })
        assertNull(Refine.proposal(f, fresh, now))
    }

    @Test fun passedOverBlocksFadeAndATidyIsOffered() {
        val f = Face.spec(face)
        // The second checklist gets used every time and the totals early on; the first checklist, the records and the payoff page never.
        val u = lived(f, mapOf(5 to 8, 2 to 4))
        assertTrue(Refine.settled(u, now))
        assertTrue(Refine.faded(f.blocks[1], u, now))
        assertFalse("text never fades", Refine.faded(f.blocks[0], u, now))
        assertFalse(Refine.faded(f.blocks[5], u, now))
        val t = Refine.proposal(f, u, now)!!
        // The opening line stays on top; the used blocks come next.
        assertEquals("text", t.blocks.first().type)
        assertEquals(f.blocks[5].key, t.blocks[1].key)
        // The empty records block goes; the checklist and the page with state are kept, at the bottom.
        assertTrue(t.dropped.contains("Debts"))
        assertTrue(t.blocks.any { it.key == f.blocks[4].key } && t.blocks.any { it.key == f.blocks[3].key })
        assertTrue(t.sentence.isNotBlank() && t.sentence.endsWith("."))
        val applied = Face.spec(Refine.apply(f.json(), t))
        assertEquals(t.blocks.map { it.key }, applied.blocks.map { it.key })
    }

    @Test fun keepItQuietsTheTidyForAWhile() {
        val f = Face.spec(face)
        val u = lived(f, mapOf(5 to 8)).copy(dismissed = now - day)
        assertNull(Refine.proposal(f, u, now))
        assertNotNull(Refine.proposal(f, u.copy(dismissed = now - 40 * day), now))
    }

    @Test fun aFaceUsedAsBuiltNeedsNoTidy() {
        val f = Face.spec(face)
        val u = lived(f, (1..5).associateWith { 8 })
        assertNull(Refine.proposal(f, u, now))
    }

    @Test fun useSurvivesItsJson() {
        val u = FaceUse("f", 3, 10, 20, mapOf("a" to BlockUse(2, 5, 1)), 7)
        assertEquals(u, FaceUse.from(u.json()))
    }

    // ---------- Faces offered for needs that keep coming back ----------

    private fun ask(text: String, daysAgo: Int) = Msg(role = "jon", text = text, ts = now - daysAgo * day)

    @Test fun offersAFaceForANeedThatKeepsComingBack() {
        val chat = listOf(ask("what invoices are still unpaid", 1), ask("send the invoice to the client", 4), ask("are my invoices paid yet", 9),
            ask("what invoices are still unpaid", 1), ask("weather tomorrow please", 2), Msg(role = "atlas", text = "invoices invoices", ts = now))
        val c = NeedWatch.candidates(chat, emptyList(), emptyList(), now)
        assertEquals("invoice", c.first().key)
        assertEquals(3, c.first().days)
        val o = NeedWatch.offerFor(c.first(), now)
        assertTrue(o.reason.contains("3 different days"))
        assertEquals("open", o.state)
        // Once a face covers it, or it was offered, it isn't offered again.
        val made = Made(kind = Kind.FACE, title = "Invoices", spec = JSONObject().put("need", "invoice tracking").toString())
        assertTrue(NeedWatch.candidates(chat, listOf(made), emptyList(), now).none { it.key == "invoice" })
        assertTrue(NeedWatch.candidates(chat, emptyList(), listOf(o), now).none { it.key == "invoice" })
        assertTrue(NeedWatch.candidates(chat, emptyList(), listOf(o.copy(state = "declined", created = now - 100 * day)), now).any { it.key == "invoice" })
    }

    @Test fun aNeedOnOneDayIsNotOffered() {
        val chat = listOf(ask("invoice one", 1), ask("invoice two", 1), ask("invoice three", 1))
        assertTrue(NeedWatch.candidates(chat, emptyList(), emptyList(), now).isEmpty())
        assertEquals("invoice", NeedWatch.stem("invoices"))
        assertEquals("study", NeedWatch.stem("studies"))
        assertEquals("box", NeedWatch.stem("boxes"))
    }

    @Test fun offerSurvivesItsJson() {
        val o = Offer(key = "k", need = "n", reason = "r", created = 5, state = "declined", source = "atlas")
        assertEquals(o, Offer.from(o.json()))
    }

    // ---------- Custom blocks act only when Jon touches them ----------

    @Test fun aCustomBlockActsOnlyRightAfterATouch() {
        assertNull(CustomBridge.mayAct("add_record", now - 1000, emptyList(), now))
        assertNotNull(CustomBridge.mayAct("add_record", now - 60_000, emptyList(), now))
        assertNotNull(CustomBridge.mayAct("text", now, emptyList(), now))
        assertNotNull(CustomBridge.mayAct("make", now, emptyList(), now))
        assertNotNull(CustomBridge.mayAct("add_idea", now, List(6) { now - 1000 }, now))
        assertNull(CustomBridge.mayAct("add_idea", now, List(6) { now - 120_000 }, now))
    }
}
