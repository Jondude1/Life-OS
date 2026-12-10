package com.jondude.lifeos

import com.jondude.lifeos.core.Finder
import com.jondude.lifeos.core.Hit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FinderTest {
    private val items = listOf(
        Hit("Note", "Recruiter call prep", "Questions about the team and the roadmap", 100),
        Hit("Idea", "Garage workbench lighting", "Garage workbench lighting", 200),
        Hit("Made", "Workbench lights compared", "LED shop light, T5 linkable", 300, open = "m1"),
        Hit("Atlas said", "The workbench sheet", "Here's the workbench sheet with lights", 400),
    )

    @Test fun everyWordMustMatch() {
        val r = Finder.rank("workbench lights", items)
        assertEquals(listOf("Workbench lights compared", "The workbench sheet"), r.map { it.title })
    }

    @Test fun titleHitsRankFirstThenRecency() {
        val r = Finder.rank("workbench", items)
        assertEquals("The workbench sheet", r.first().title)
        assertEquals(3, r.size)
    }

    @Test fun caseAndPunctuationIgnored() {
        assertEquals(1, Finder.rank("RECRUITER, call?", items).size)
        assertTrue(Finder.rank("  ", items).isEmpty())
    }

    @Test fun snippetCentersOnTheMatch() {
        val body = "a ".repeat(200) + "the roadmap is here " + "b ".repeat(200)
        val s = Finder.snippet("roadmap", body, 60)
        assertTrue(s.contains("roadmap"))
        assertTrue(s.startsWith("…") && s.endsWith("…"))
    }

    @Test fun plainDropsJsonKeysAndPunctuation() {
        val p = Finder.plain("""{"columns":["Light","Lumens"],"rows":[["LED shop","5,000"]],"notes":"Sample\nrow"}""")
        listOf("Light", "Lumens", "LED shop", "5,000", "Sample row").forEach { assertTrue(it, p.contains(it)) }
        assertTrue(!p.contains("columns") && !p.contains("{"))
    }
}
