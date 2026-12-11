package com.jondude.lifeos

import com.jondude.lifeos.core.Presence
import com.jondude.lifeos.make.Face
import com.jondude.lifeos.make.Research
import com.jondude.lifeos.make.ResearchJob
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** The Research face: which asks open one, how a job's progress reads, and how a report is checked before it shows. */
class ResearchTest {

    private fun at(hour: Int, minute: Int = 0): Long = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, 10, hour, minute, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test fun researchShapedAsksOpenAResearchFace() {
        assertEquals("Family Wi-Fi bird cameras for my aunt", Research.route("Research family Wi-Fi bird cameras for my aunt"))
        assertEquals("Whether the SmartThings paywall affects anything we own",
            Research.route("Look into whether the SmartThings paywall affects anything we own."))
        assertEquals("Compare the Pixel 9 and the iPhone 16", Research.route("compare the Pixel 9 and the iPhone 16"))
        assertEquals("Heat pumps for an old house", Research.route("Hey Atlas, can you dig into heat pumps for an old house?"))
        assertEquals("Standing desks under \$400", Research.route("find out about standing desks under \$400 for me"))
        assertEquals("Which e-bikes handle hills", Research.route("Could you find out which e-bikes handle hills"))
    }

    @Test fun plainQuestionsStillGoToAtlas() {
        assertNull(Research.route("What time is it?"))
        assertNull(Research.route("look into it"))
        assertNull(Research.route("research"))
        assertNull(Research.route("find out more"))
        assertNull(Research.route("Plan my week"))
        assertNull(Research.route("Is the research face done?"))
    }

    @Test fun aJobsStateIsReadFromTheService() {
        val j = ResearchJob.from(JSONObject("""{"job_id":"r1","topic":"bird cameras","state":"working","stage":"Reading","sources":4,"blocks":0,"report":null,"error":""}"""))
        assertEquals("r1", j.id); assertTrue(j.working); assertEquals("Reading", j.stage); assertEquals(4, j.sources)
        assertNull(j.report)
        assertEquals("failed", ResearchJob.from(JSONObject("""{"id":"r2","state":"exploded"}""")).state)
        val spec = Research.startSpec("bird cameras", 1000L)
        val next = Research.applyProgress(spec, j, 5000L)
        val b = Research.jobOf(next)!!
        assertEquals("r1", b.optString("job")); assertEquals("Reading", b.optString("stage")); assertEquals(4, b.optInt("sources"))
        assertEquals(1000L, b.optLong("started"))     // the clock keeps counting from when he asked
        // A job the service calls done is still "building" on the face until its report is put in.
        val done = Research.applyProgress(spec, j.copy(state = "done"), 6000L)
        assertEquals("working", Research.jobOf(done)!!.optString("state"))
    }

    private fun job(report: String?) = ResearchJob(id = "r9", topic = "bird cameras", state = "done", stage = "Done", sources = 3, blocks = 4,
        title = "Bird cameras", summary = "Two cameras fit.", report = report?.let { JSONObject(it) })

    @Test fun aGoodReportRendersAsNativeBlocks() {
        val r = job("""{"title":"Bird cameras","summary":"Two cameras fit; the cheaper one needs a hub.","blocks":[
            {"type":"text","title":"Key points","text":"- Camera A works on 2.4 GHz [1]"},
            {"type":"chart","title":"Price","kind":"bar","labels":["A","B"],"values":[90,60],"unit":"$"},
            {"type":"image","url":"https://example.com/a.jpg","caption":"Camera A"},
            {"type":"sources","items":[{"title":"Review","url":"https://example.com/r"},{"title":"bad","url":"javascript:alert(1)"}]}]}""")
        val spec = Research.reportSpec(Research.startSpec("bird cameras", 1000L), r, 9000L)
        val face = Face.spec(spec)
        assertEquals(listOf("research", "text", "text", "chart", "image", "sources"), face.blocks.map { it.type })
        assertEquals("Two cameras fit; the cheaper one needs a hub.", face.blocks[1].args.optString("text"))
        val sources = face.blocks.last().args.optJSONArray("items")!!
        assertEquals(1, sources.length())             // only real web links open
        val job = face.blocks.first().args
        assertEquals("done", job.optString("state")); assertEquals("r9", job.optString("done_job")); assertEquals(1, job.optInt("sources"))
        assertFalse(job.optBoolean("seen", true))
    }

    @Test fun aBrokenReportFallsBackToTheSummary() {
        for (bad in listOf(null, """{"summary":"Short version: get camera A.","blocks":"not a list"}""",
            """{"summary":"Short version: get camera A.","blocks":[{"type":"video","url":"https://x"},{"type":"chart","labels":["A"],"values":[1,2]}]}""")) {
            val blocks = Research.reportBlocks(job(bad).copy(summary = "Short version: get camera A."))
            assertEquals(bad, "text", blocks.first().optString("type"))
            assertEquals("Short version: get camera A.", blocks.first().optString("text"))
            // And the face still opens.
            Face.spec(JSONObject().put("blocks", JSONArray(blocks)))
        }
        val empty = Research.reportBlocks(job(null).copy(summary = ""))
        assertTrue(empty.first().optString("text").startsWith("The report came back"))
    }

    @Test fun reportBlocksAreCheckedOnTheWayIn() {
        val f = Face.spec(JSONObject("""{"blocks":[
            {"type":"image","url":"http://example.com/a.jpg"},
            {"type":"image","url":"https://example.com/b.jpg","caption":"ok"},
            {"type":"chart","labels":["A","B"],"values":[1,"x"]},
            {"type":"chart","labels":["A","B"],"values":[1,2],"kind":"line"},
            {"type":"key_points","items":["one","two"]},
            {"type":"sources","items":[{"title":"x","url":"ftp://x"}]}]}"""))
        assertEquals(listOf("image", "chart", "text"), f.blocks.map { it.type })
        assertEquals("line", f.blocks[1].args.optString("kind"))
        assertEquals("- one\n- two", f.blocks[2].args.optString("text"))
        assertTrue(Face.markdown("Bird cameras", Face.spec(Research.reportSpec(Research.startSpec("t", 0), job(
            """{"summary":"s","blocks":[{"type":"sources","items":[{"title":"Review","url":"https://example.com/r"}]}]}"""), 1))).contains("1. [Review](https://example.com/r)"))
    }

    @Test fun theFaceSpeaksPlainly() {
        assertEquals("0:42", Research.elapsed(42_000)); assertEquals("3:05", Research.elapsed(185_000)); assertEquals("1:02:10", Research.elapsed(3_730_000))
        assertEquals(2, Research.stageIndex("Reading")); assertEquals(0, Research.stageIndex("something else"))
        assertEquals("Your report on Bird cameras is ready. The short version: Two cameras fit.",
            Research.readyLine("Bird cameras", "Two cameras fit. The cheaper one needs a hub."))
        assertTrue(Research.stoppedLine("cancelled", "").startsWith("You stopped this"))
        assertEquals("Couldn't reach Hermes.", Research.stoppedLine("failed", "Couldn't reach Hermes."))
    }

    @Test fun lateAtNightAtlasSaysSoGently() {
        val late = at(23, 40)
        assertEquals("", Research.nudge(late, emptyList()))                     // the first one of the night: nothing to say
        assertEquals("", Research.nudge(at(21, 0), listOf(at(20, 0))))          // evening is fine
        val line = Research.nudge(late, listOf(at(22, 10), at(23, 5)))
        assertTrue(line, line.startsWith("It's 11:40 PM and this is your third report tonight."))
        assertTrue(line.contains("I'll keep working"))
        assertEquals("", Research.nudge(late, listOf(at(17, 0))))               // this afternoon doesn't count as tonight
    }

    @Test fun presenceNoticesALongLateEvening() {
        val now = at(23, 50)
        assertEquals("", Presence.lateLine(at(20, 0), List(20) { at(19, it) }))
        assertEquals("", Presence.lateLine(now, List(3) { at(23, it) }))
        val line = Presence.lateLine(now, List(8) { at(23, it * 5) })
        assertTrue(line, line.startsWith("It's 11:50 PM and he has sent 8 messages"))
        assertTrue(line.contains("never refuse"))
        assertTrue(Presence.lateLine(now, emptyList(), reportsTonight = 3).contains("started 3 research reports tonight"))
    }

    @Test fun whileItWorksTheFaceShowsThePlanAndWhatItJustRead() {
        val o = JSONObject("""{"job_id":"r1","topic":"bird cameras","state":"working","stage":"Reading","sources":4,
            "plan":["Which cameras work on Wi-Fi?","How long do batteries last?"],"step":1,
            "recent":[{"title":"Guide","url":"https://example.com/guide"},{"title":"Bad","url":"javascript:alert(1)"}]}""")
        val j = ResearchJob.from(o)
        assertEquals(2, j.plan.size); assertEquals(1, j.step); assertEquals(2, j.recent.size)
        val spec = Research.applyProgress(Research.startSpec("bird cameras", 1000L), j, 2000L)
        // Checked like anything the workshop makes: a link that isn't a web page never reaches the face.
        val block = Face.spec(spec).blocks.first { it.type == "research" }.args
        assertEquals(2, block.getJSONArray("plan").length())
        assertEquals(1, block.getInt("step"))
        assertEquals(1, block.getJSONArray("recent").length())
        assertEquals("https://example.com/guide", block.getJSONArray("recent").getJSONObject(0).getString("url"))
        // Once the report is in, the live parts clear and the time it took can be read off.
        val done = Research.reportSpec(spec, ResearchJob.from(JSONObject("""{"job_id":"r1","topic":"bird cameras","state":"done",
            "report":{"title":"Bird cameras","summary":"Two work well [1].","blocks":[{"type":"text","text":"Camera A [1]"},
            {"type":"sources","items":[{"title":"Guide","url":"https://example.com/guide"}]}]}}""")), 1000L + 252_000L)
        val jb = Research.jobOf(done)!!
        assertEquals(0, jb.getJSONArray("recent").length())
        assertEquals("4:12", Research.took(jb))
        assertEquals(listOf("https://example.com/guide"), Research.sourceUrls(done))
    }
}
