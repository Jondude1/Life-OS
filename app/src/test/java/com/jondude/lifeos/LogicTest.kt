package com.jondude.lifeos

import com.jondude.lifeos.core.ActionParser
import com.jondude.lifeos.core.Idea
import com.jondude.lifeos.core.Logic
import com.jondude.lifeos.voice.WakeWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class LogicTest {
    private val day = 24 * 60 * 60 * 1000L

    private fun at(y: Int, m: Int, d: Int) = Calendar.getInstance().apply { set(y, m - 1, d, 12, 0, 0) }.timeInMillis

    @Test fun weekIds() {
        assertEquals("2026-W50", Logic.weekId(at(2026, 12, 9)))
        assertEquals("2026-W53", Logic.weekId(at(2027, 1, 1)))
        assertEquals("2025-W01", Logic.weekId(at(2024, 12, 30)))
    }

    @Test fun resurfacePicksLongestUnseenOpenIdea() {
        val now = at(2026, 12, 9)
        val ideas = listOf(
            Idea(id = "new", text = "too new", created = now - day),
            Idea(id = "seen", text = "seen yesterday", created = now - 10 * day, lastSurfaced = now - day),
            Idea(id = "old", text = "old one", created = now - 9 * day),
            Idea(id = "older", text = "older one", created = now - 20 * day),
            Idea(id = "dropped", text = "dropped", created = now - 30 * day, status = "dropped"),
        )
        assertEquals("older", Logic.pickResurface(ideas, now)?.id)
        assertNull(Logic.pickResurface(ideas.take(2), now))
    }

    @Test fun versionTags() {
        assertEquals(12, Logic.tagNumber("v1.0.12"))
        assertTrue(Logic.isNewer("v1.0.13", 12))
        assertFalse(Logic.isNewer("v1.0.12", 12))
        assertFalse(Logic.isNewer("garbage", 1))
    }

    @Test fun safeFileNames() {
        assertEquals("Interview prep dormant", Logic.fileName("Interview/prep: dormant"))
        assertEquals("Untitled", Logic.fileName("  "))
    }

    @Test fun parsesActionsAndKeepsText() {
        val (text, acts) = ActionParser.parse(
            "Logged it. I'll put the call on your calendar for you to confirm.\n" +
                "ACTION {\"type\":\"log_energy\",\"kind\":\"drain\",\"text\":\"three hours of tickets\"}\n" +
                "ACTION {\"type\":\"add_event\",\"title\":\"Call Sam\",\"start\":\"2026-12-10T14:00\",\"minutes\":30}\n" +
                "ACTION {\"type\":\"send_email\",\"to\":\"x\"}"
        )
        assertEquals("Logged it. I'll put the call on your calendar for you to confirm.", text)
        assertEquals(listOf("log_energy", "add_event", "send_email"), acts.map { it.type })
        assertEquals(listOf("green", "amber", "red"), acts.map { ActionParser.zone(it.type) })
        assertEquals("three hours of tickets", acts[0].args.getString("text"))
    }

    @Test fun brokenActionLineStaysAsText() {
        val (text, acts) = ActionParser.parse("Sure.\nACTION {not json}")
        assertTrue(acts.isEmpty())
        assertTrue(text.contains("ACTION"))
    }

    @Test fun wakeWord() {
        assertEquals("add milk to my list", WakeWord.strip("Atlas, add milk to my list"))
        assertEquals("", WakeWord.strip("hey Atlas"))
        assertEquals("what's next", WakeWord.strip("okay atlas what's next"))
        assertNull(WakeWord.strip("I looked at the atlas yesterday"))
    }
}
