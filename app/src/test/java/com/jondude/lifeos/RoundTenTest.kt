package com.jondude.lifeos

import com.jondude.lifeos.core.Backup
import com.jondude.lifeos.core.Habit
import com.jondude.lifeos.core.LocalIntent
import com.jondude.lifeos.core.PeopleLogic
import com.jondude.lifeos.core.Person
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class RoundTenTest {
    // ---- People
    private val ann = Person(name = "Ann Lee", company = "Studio North", next = "2026-12-08")
    private val bo = Person(name = "Bo", next = "2026-12-20")
    private val cy = Person(name = "Cy", last = 5L)

    @Test fun dueAndOrder() {
        assertEquals(listOf("Ann Lee"), PeopleLogic.due(listOf(ann, bo, cy), "2026-12-10").map { it.name })
        assertEquals(listOf("Ann Lee", "Bo", "Cy"), PeopleLogic.ordered(listOf(cy, bo, ann), "2026-12-10").map { it.name })
    }

    @Test fun logContactDatesTheNoteAndSetsNext() {
        val p = PeopleLogic.logContact(ann, "2026-12-10", 100L, "Coffee, talked about her team")
        assertEquals("2026-12-31", p.next)
        assertEquals(100L, p.last)
        assertTrue(p.notes.endsWith("2026-12-10: Coffee, talked about her team"))
        assertEquals("", PeopleLogic.logContact(ann, "2026-12-10", 1L, "", null).next)
    }

    @Test fun addDaysCrossesYear() { assertEquals("2027-01-03", PeopleLogic.addDays("2026-12-27", 7)) }

    @Test fun personRoundTrip() { assertEquals(ann, Person.from(ann.json())) }

    @Test fun lastLabel() {
        val day = 24 * 60 * 60 * 1000L
        assertEquals("not talked yet", PeopleLogic.lastLabel(Person(name = "x"), 10 * day))
        assertEquals("talked 3 days ago", PeopleLogic.lastLabel(Person(name = "x", last = 7 * day), 10 * day))
        assertEquals("talked 2 weeks ago", PeopleLogic.lastLabel(Person(name = "x", last = 1), 15 * day))
    }

    // ---- Offline captures
    private val habits = listOf(Habit(name = "Walk 20 minutes"), Habit(name = "Read 10 pages"))

    @Test fun simpleCaptures() {
        assertEquals("add_idea", LocalIntent.parse("Idea: a garage parts bin label maker")?.type)
        assertEquals("a garage parts bin label maker", LocalIntent.parse("idea: a garage parts bin label maker")!!.args.getString("text"))
        assertEquals("add_note", LocalIntent.parse("Note to self: call the plumber about the valve")?.type)
        assertEquals("remember", LocalIntent.parse("Remember that my badge number changes in January")?.type)
        assertEquals("add_win", LocalIntent.parse("Win: shipped the bench lights")?.type)
        assertEquals(4, LocalIntent.parse("today was a 4")!!.args.getInt("mood"))
        assertEquals("drain", LocalIntent.parse("Drain: two hours of status meetings")!!.args.getString("kind"))
    }

    @Test fun habitsAndTopThree() {
        assertEquals("Walk 20 minutes", LocalIntent.parse("I went for a walk at lunch", habits)!!.args.getString("name"))
        assertEquals("Read 10 pages", LocalIntent.parse("just finished reading", habits)!!.args.getString("name"))
        val top = listOf("Send the portfolio pieces", "Book the car service")
        val p = LocalIntent.parse("I booked the car service", habits, top)!!
        assertEquals("done_top3", p.type)
        assertEquals("Book the car service", p.args.getString("item"))
    }

    @Test fun leavesRealQuestionsToTheBrain() {
        assertNull(LocalIntent.parse("What's on my calendar tomorrow?", habits))
        assertNull(LocalIntent.parse("Can you compare lights for the workbench", habits))
        assertNull(LocalIntent.parse("I think I should rethink my portfolio", habits))
        assertNull(LocalIntent.parse("idea"))
    }

    // ---- Backup
    @Test fun backupRoundTrip() {
        val src = Files.createTempDirectory("src").toFile()
        File(src, "store").mkdirs(); File(src, "made").mkdirs()
        File(src, "store/ideas.json").writeText("""[{"id":"a","text":"one"},{"id":"b","text":"two"}]""")
        File(src, "store/chat.json").writeText("""[{"id":"m","text":"hi"}]""")
        File(src, "store/compass.md").writeText("You come alive when building.")
        File(src, "made/x.stl").writeBytes(byteArrayOf(0, 1, 2, -1))
        File(src, "store/ideas.json.tmp").writeText("junk")
        val b = Backup.snapshot(src, 10, 1_765_000_000_000L)
        assertEquals(2, Backup.counts(b)["ideas"])
        assertEquals(3, Backup.total(b))
        val md = Backup.toMarkdown(b)
        assertTrue(md.startsWith("# Life OS phone backup"))
        val back = Backup.fromText(md)

        val dst = Files.createTempDirectory("dst").toFile()
        Backup.restore(dst, back)
        assertEquals(File(src, "store/ideas.json").readText(), File(dst, "store/ideas.json").readText())
        assertEquals("You come alive when building.", File(dst, "store/compass.md").readText())
        assertTrue(File(dst, "made/x.stl").readBytes().contentEquals(byteArrayOf(0, 1, 2, -1)))
        assertTrue(!File(dst, "store/ideas.json.tmp").exists())
    }

    @Test fun restoreRefusesPathsOutside() {
        val dst = Files.createTempDirectory("dst").toFile()
        val evil = org.json.JSONObject().put("kind", "lifeos-backup").put("files", org.json.JSONObject()
            .put("store/../../evil.json", org.json.JSONObject().put("text", "x"))
            .put("other/thing.json", org.json.JSONObject().put("text", "x")))
        Backup.restore(dst, evil)
        assertTrue(!File(dst.parentFile, "evil.json").exists())
        assertTrue(!File(dst, "other/thing.json").exists())
    }
}
