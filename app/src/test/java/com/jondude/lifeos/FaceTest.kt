package com.jondude.lifeos

import com.jondude.lifeos.core.Guide
import com.jondude.lifeos.core.GuideSeen
import com.jondude.lifeos.make.Face
import com.jondude.lifeos.make.Kind
import com.jondude.lifeos.make.SpecError
import com.jondude.lifeos.make.Specs
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The front door, faces, and the guided tour: everything that can be checked without a screen. */
class FaceTest {
    private val sample = JSONObject("""{"need":"prep for Thursday","blocks":[
        {"type":"todo","title":"Steps","items":["Read up",{"text":"Practice","done":true}]},
        {"type":"stats","title":"Numbers","items":[{"label":"Offer","value":""},{"label":"Floor","value":50000,"unit":"$"}]},
        {"type":"buttons","items":[{"label":"Mock","ask":"Run a mock interview"},{"label":"Task","do":{"type":"add_task","title":"Send thanks"}},{"label":"Bare"}]},
        {"type":"agenda","days":7,"query":"interview"},
        "people",
        "Just a line of text",
        {"type":"numbers","items":[]}
    ]}""")

    @Test fun readsLooseSpecs() {
        val f = Face.spec(sample)
        assertEquals("prep for Thursday", f.need)
        assertEquals(listOf("checklist", "numbers", "actions", "calendar", "people", "text"), f.blocks.map { it.type })
        val steps = f.blocks[0].args.getJSONArray("items")
        assertEquals("Read up", steps.getJSONObject(0).getString("text"))
        assertFalse(steps.getJSONObject(0).getBoolean("done"))
        assertTrue(steps.getJSONObject(1).getBoolean("done"))
        assertEquals("6 blocks · 2 live", f.summary())
        assertEquals(7, f.blocks[3].args.getInt("days"))
        assertEquals("interview", f.blocks[3].args.getString("query"))
        assertEquals("Just a line of text", f.blocks[5].args.getString("text"))
    }

    @Test fun blankFiguresStayBlank() {
        val nums = Face.spec(sample).blocks[1].args.getJSONArray("items")
        assertEquals("", nums.getJSONObject(0).getString("value"))
        assertEquals("50000", nums.getJSONObject(1).getString("value").replace(",", ""))
        val md = Face.markdown("Prep", Face.spec(sample))
        assertTrue(md.contains("- Offer: unknown"))
        assertFalse(md.contains("unknown $"))
    }

    @Test fun actionsKeepAskOrDo() {
        val acts = Face.spec(sample).blocks[2].args.getJSONArray("items")
        assertEquals("Run a mock interview", acts.getJSONObject(0).getString("ask"))
        assertEquals("add_task", acts.getJSONObject(1).getJSONObject("do").getString("type"))
        assertEquals("Bare", acts.getJSONObject(2).getString("ask"))
    }

    @Test fun guessesBlockTypesFromShape() {
        val f = Face.spec(JSONObject("""{"sections":[
            {"items":[{"label":"Rent","value":"1200"}]},
            {"items":["a","b"]},
            {"items":[{"label":"Go","ask":"do it"}]}
        ]}"""))
        assertEquals(listOf("numbers", "checklist", "actions"), f.blocks.map { it.type })
    }

    @Test fun refusesEmptyFaces() {
        for (bad in listOf("{}", """{"blocks":[]}""", """{"blocks":[{"type":"text"},{"type":"numbers","items":[]}]}""")) {
            try { Face.spec(JSONObject(bad)); throw AssertionError("expected SpecError for $bad") } catch (_: SpecError) {}
        }
    }

    @Test fun capsAtSixteenBlocks() {
        val o = JSONObject().put("blocks", org.json.JSONArray().apply { repeat(30) { put("habits") } })
        assertEquals(16, Face.spec(o).blocks.size)
    }

    @Test fun editsComeBackAsNewSpecs() {
        val s = Face.spec(sample).json()
        val ticked = Face.toggleItem(s, 0, 0)
        assertTrue(ticked.getJSONArray("blocks").getJSONObject(0).getJSONArray("items").getJSONObject(0).getBoolean("done"))
        assertFalse("the original is untouched", s.getJSONArray("blocks").getJSONObject(0).getJSONArray("items").getJSONObject(0).getBoolean("done"))
        val added = Face.addItem(ticked, 0, "  Pick a tie  ")
        val items = added.getJSONArray("blocks").getJSONObject(0).getJSONArray("items")
        assertEquals(3, items.length())
        assertEquals("Pick a tie", items.getJSONObject(2).getString("text"))
        assertEquals("a blank step isn't added", 3, Face.addItem(added, 0, "   ").getJSONArray("blocks").getJSONObject(0).getJSONArray("items").length())
        val numbered = Face.setNumber(added, 1, 0, " 72000 ")
        assertEquals("72000", numbered.getJSONArray("blocks").getJSONObject(1).getJSONArray("items").getJSONObject(0).getString("value"))
        assertFalse(Face.pinned(numbered))
        assertTrue(Face.pinned(Face.setPinned(numbered, true)))
        // Edits survive a round trip through the reader.
        assertEquals(3, Face.spec(numbered).blocks[0].args.getJSONArray("items").length())
        // Out-of-range edits change nothing.
        assertTrue(numbered.similar(Face.toggleItem(numbered, 40, 0)))
    }

    @Test fun faceIsAWorkshopKind() {
        assertTrue(Kind.FACE in Kind.ALL)
        assertEquals(Kind.FACE, Specs.kindOf("board", JSONObject()))
        assertEquals(Kind.FACE, Specs.kindOf("", sample))
        assertEquals("6 blocks · 2 live", Specs.summary(Kind.FACE, sample))
    }

    @Test fun recallOnlyWhenItPointsAtAFace() {
        assertEquals("interview prep", Face.recallQuery("Bring back the one from the interview prep"))
        assertEquals("trip", Face.recallQuery("pull up my trip board."))
        assertEquals("Today", Face.recallQuery("Bring back the Today one"))
        assertEquals("interview", Face.recallQuery("open the interview one"))
        assertNull(Face.recallQuery("open the garage"))
        assertNull(Face.recallQuery("show me the weather"))
        assertNull(Face.recallQuery("what's on my calendar"))
        assertNull(Face.recallQuery("bring back the one"))
    }

    @Test fun starterFacesForCommonNeeds() {
        fun title(n: String) = Face.template(n)?.first
        assertEquals("Today", title("Plan my day"))
        assertEquals("This week", title("plan my week"))
        assertEquals("The Count", title("Where do we stand?"))
        assertEquals("Application workspace", title("Prep for an interview"))
        assertEquals("Trip board", title("Plan a trip"))
        assertEquals("People to reach", title("Who should I reach?"))
        assertEquals("Session board", title("prep the D&D session"))
        assertNull(title("what's the capital of France"))
        // Every starter face is a valid face, and none of its figures is filled in.
        listOf("Plan my day", "plan my week", "Where do we stand?", "Prep for an interview", "Plan a trip", "Who should I reach?", "D&D session")
            .forEach { n ->
                val f = Face.spec(Face.template(n)!!.second)
                assertTrue(n, f.blocks.isNotEmpty())
                f.blocks.filter { it.type == "numbers" }.forEach { b ->
                    val arr = b.args.getJSONArray("items")
                    for (i in 0 until arr.length()) assertEquals("", arr.getJSONObject(i).getString("value"))
                }
            }
    }

    @Test fun formatParses() {
        // The guide text Atlas reads holds a valid example up to the live-block notes.
        assertTrue(Face.format().contains("\"type\":\"checklist\""))
        assertNotNull(Face.liveName("top3"))
    }

    // ---------- The guided tour ----------

    @Test fun tourStartsAtTheDoorAndWalksForward() {
        val none = GuideSeen()
        assertEquals("door", Guide.current(0, emptySet(), none)?.id)
        assertEquals("face", Guide.current(0, emptySet(), none.copy(asked = true))?.id)
        assertEquals("pin", Guide.current(0, setOf("face"), none.copy(asked = true))?.id)
        assertEquals("top3", Guide.current(Guide.index("top3"), emptySet(), none)?.id)
    }

    @Test fun stepsFinishThemselvesWhenDone() {
        val all = GuideSeen(asked = true, faces = 1, pinnedFaces = 1, top3 = true, habits = 2, goals = 1, people = 3, journalToday = true, backedUp = true)
        // Only the steps that can't be seen (recall, voice) are left.
        assertEquals("recall", Guide.current(0, emptySet(), all)?.id)
        assertEquals("voice", Guide.current(0, setOf("recall"), all)?.id)
        assertNull(Guide.current(0, setOf("recall", "voice"), all))
        assertEquals(Guide.STEPS.size to Guide.STEPS.size, Guide.progress(0, setOf("recall", "voice"), all))
        assertEquals(0 to Guide.STEPS.size, Guide.progress(0, emptySet(), GuideSeen()))
    }

    @Test fun tourHandlesOddPositions() {
        assertEquals("door", Guide.current(-4, emptySet(), GuideSeen())?.id)
        assertNull(Guide.current(99, emptySet(), GuideSeen()))
        assertEquals(0, Guide.index("nope"))
        assertEquals(Guide.STEPS.size, Guide.STEPS.map { it.id }.toSet().size)
        Guide.STEPS.forEach { assertTrue(it.id, it.tryIt.isNotBlank() && it.title.isNotBlank() && it.body.isNotBlank()) }
    }

    @Test fun atlasKnowsWhetherTheTourIsOn() {
        assertTrue(Guide.context(false, null).contains("off"))
        assertTrue(Guide.context(true, Guide.STEPS[1]).contains(Guide.STEPS[1].title))
        assertTrue(Guide.context(true, null).contains("finished"))
    }

    // ---------- The app's own screens, worn as faces ----------

    @Test fun screensAreFacesOfOneBlock() {
        for (n in Face.SCREENS) {
            val f = Face.spec(Face.screenSpec(n))
            assertEquals(n, f.screen)
            assertEquals("${Face.screenTitle(n)} screen", f.summary())
            assertFalse(f.pinned)                     // made when asked, pinned only when Jon pins it
            assertTrue(Specs.normalize(Kind.FACE, Face.screenSpec(n)).toString().contains("\"screen\""))
        }
        // A screen block takes the whole face: anything stacked around it is dropped.
        val mixed = Face.spec(JSONObject("""{"blocks":[{"type":"top3"},{"type":"screen","name":"settings"},{"type":"habits"}]}"""))
        assertEquals("systems", mixed.screen)
        assertEquals(1, mixed.blocks.size)
        // An unknown screen isn't a block at all.
        try { Face.spec(JSONObject("""{"blocks":[{"type":"screen","name":"garage"}]}""")); throw AssertionError("expected SpecError") } catch (_: SpecError) {}
        assertNull(Face.spec(sample).screen)
        assertTrue(Face.markdown("Life", Face.spec(Face.screenSpec("life"))).contains("Opens the Life screen"))
    }

    @Test fun namingAScreenOpensIt() {
        assertEquals("life", Face.screenCommand("Life"))
        assertEquals("career", Face.screenCommand("open career"))
        assertEquals("career", Face.screenCommand("show me the career coach"))
        assertEquals("hub", Face.screenCommand("Go to the hub."))
        assertEquals("systems", Face.screenCommand("settings"))
        assertEquals("systems", Face.screenCommand("open systems screen"))
        assertEquals("hub", Face.screenCommand("all faces"))
        // Anything longer is a need for Atlas, not a screen.
        assertNull(Face.screenCommand("open a career chat about pay"))
        assertNull(Face.screenCommand("how's my life going"))
        assertNull(Face.screenCommand("open the garage"))
        assertNull(Face.screenCommand(""))
    }

    @Test fun tourStepsOpenScreensNotTabs() {
        assertTrue(Guide.STEPS.none { it.tryIt.startsWith("tab:") })
        Guide.STEPS.filter { it.tryIt.startsWith("open:") }.forEach { assertNotNull(Face.screenName(it.tryIt.removePrefix("open:"))) }
        assertTrue(Guide.STEPS.none { "Life tab" in it.body || "on Core as you go" in it.body })
    }
}
