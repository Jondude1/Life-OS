package com.jondude.lifeos

import com.jondude.lifeos.core.Areas
import com.jondude.lifeos.core.Big3
import com.jondude.lifeos.core.Goal
import com.jondude.lifeos.core.Habit
import com.jondude.lifeos.core.Journal
import com.jondude.lifeos.core.LifeLogic
import com.jondude.lifeos.core.Milestone
import com.jondude.lifeos.core.Review
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class LifeTest {
    private val walk = Habit(name = "Walk", days = listOf("2026-12-05", "2026-12-07", "2026-12-08", "2026-12-09", "2026-12-10"))

    @Test fun streakCountsBackFromToday() {
        assertEquals(4, LifeLogic.streak(walk, "2026-12-10"))
    }

    @Test fun streakHoldsUntilTodayIsTicked() {
        assertEquals(4, LifeLogic.streak(walk, "2026-12-11"))
        assertEquals(0, LifeLogic.streak(walk, "2026-12-12"))
    }

    @Test fun bestRunAcrossMonths() {
        val h = Habit(name = "Read", days = listOf("2026-11-29", "2026-11-30", "2026-12-01", "2026-12-03"))
        assertEquals(3, LifeLogic.best(h))
        assertEquals(4, LifeLogic.best(walk))
    }

    @Test fun lastSevenOldestFirst() {
        assertEquals(listOf(false, true, false, true, true, true, true), LifeLogic.lastDays(walk, 7, "2026-12-10"))
    }

    @Test fun toggleAddsAndRemoves() {
        val off = LifeLogic.toggle(walk, "2026-12-10")
        assertFalse("2026-12-10" in off.days)
        val on = LifeLogic.toggle(off, "2026-12-10")
        assertTrue("2026-12-10" in on.days)
        assertEquals(on.days.sorted(), on.days)
    }

    @Test fun weekStartsMonday() {
        val ms = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).parse("2026-12-10 12:00")!!.time // a Thursday
        val days = LifeLogic.weekDays(ms)
        assertEquals("2026-12-07", days.first())
        assertEquals("2026-12-13", days.last())
        assertEquals(7, days.size)
    }

    @Test fun matchPrefersExactThenStart() {
        val goals = listOf(Goal(title = "Land a product role"), Goal(title = "Product portfolio"), Goal(title = "Run a 10k"))
        assertEquals("Product portfolio", LifeLogic.match(goals, "product portfolio") { it.title }?.title)
        assertEquals("Product portfolio", LifeLogic.match(goals, "product") { it.title }?.title)
        assertEquals("Land a product role", LifeLogic.match(goals, "role") { it.title }?.title)
        assertEquals("Run a 10k", LifeLogic.match(goals, "I want to run a 10k this spring") { it.title }?.title)
        assertNull(LifeLogic.match(goals, "swim") { it.title })
    }

    @Test fun goalProgressFromMilestones() {
        val g = Goal(title = "G", milestones = listOf(Milestone("a", true), Milestone("b"), Milestone("c"), Milestone("d", true)))
        assertEquals(0.5f, g.progress, 0.001f)
        assertEquals("b", g.next?.text)
        assertEquals(1f, g.copy(status = "done").progress, 0.001f)
        assertEquals(0f, Goal(title = "Empty").progress, 0.001f)
    }

    @Test fun jsonRoundTrips() {
        val g = Goal(title = "Ship it", area = "Work", horizon = "month", why = "Because", milestones = listOf(Milestone("one", true), Milestone("two")))
        assertEquals(g, Goal.from(g.json()))
        assertEquals(walk, Habit.from(walk.json()))
        val j = Journal("2026-12-10", 4, "Good day", listOf("Finished the deck"), 5L)
        assertEquals(j, Journal.from(j.json()))
        val b = Big3("2026-12-10", listOf("a", "b", "c"), listOf(true, false, false))
        assertEquals(b, Big3.from(b.json()))
        val r = Review("2026-W50", mapOf("Career" to 3, "Health" to 4), "wins", "drains", listOf("x", "y"), "sum", 9L)
        assertEquals(r, Review.from(r.json()))
    }

    @Test fun areasNormalize() {
        assertEquals("Health", Areas.normalize("fitness"))
        assertEquals("Career", Areas.normalize("job search"))
        assertEquals("Money", Areas.normalize("MONEY"))
        assertEquals("Career", Areas.normalize(""))
    }

    @Test fun balanceAveragesRatedWeeks() {
        val b = LifeLogic.balance(listOf(Review("w1", mapOf("Career" to 2)), Review("w2", mapOf("Career" to 4, "Fun" to 0))))
        assertEquals(3f, b["Career"]!!, 0.001f)
        assertEquals(0f, b["Fun"]!!, 0.001f)
    }

    @Test fun contextNamesTheDay() {
        val c = LifeLogic.context(listOf(Goal(title = "Ship it", milestones = listOf(Milestone("draft")))), listOf(walk),
            Big3("2026-12-10", listOf("Call back", "Gym"), listOf(true, false)), Journal("2026-12-10", 3), null, "2026-12-10")
        assertTrue(c.contains("[done] Call back"))
        assertTrue(c.contains("next: draft"))
        assertTrue(c.contains("Walk done (streak 4)"))
        assertTrue(c.contains("Mood today: 3/5"))
    }
}
