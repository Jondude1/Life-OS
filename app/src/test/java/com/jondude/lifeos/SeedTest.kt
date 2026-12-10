package com.jondude.lifeos

import com.jondude.lifeos.core.Col
import com.jondude.lifeos.core.Idea
import com.jondude.lifeos.core.Seed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SeedTest {
    private fun ideaCol(file: File) = Col<Idea>(file, { it.json() }, { Idea.from(it) }) { it.id }

    @Test fun seedJsonParsesToExpectedCounts() {
        val file = listOf(File("src/main/assets/jon-seed.json"), File("app/src/main/assets/jon-seed.json")).first { it.exists() }
        val now = 1_796_900_000_000L
        val d = Seed.parse(file.readText(), now)
        assertEquals(14, d.facts.size)
        assertEquals(6, d.energy.size)
        assertEquals(4, d.roles.size)
        assertEquals(7, d.people.size)
        assertEquals(7, d.goals.size)
        assertEquals(4, d.habits.size)
        assertEquals(5, d.ideas.size)
        assertNotNull(d.step)
        assertTrue(d.compass.isNotBlank())
        assertEquals(now - 54 * 86_400_000L, d.people.first { it.name == "Tom Lewandowski" }.last)
        assertEquals(0L, d.people.first { it.name == "Frank" }.last)
    }

    @Test fun seedingPopulatedCollectionChangesNothing() {
        val dir = Files.createTempDirectory("seedtest").toFile()
        val col = ideaCol(File(dir, "full.json"))
        col.add(Idea(text = "mine"))
        assertFalse(Seed.seedCol(col, listOf(Idea(text = "other"))))
        assertEquals(listOf("mine"), col.all.map { it.text })

        val empty = ideaCol(File(dir, "empty.json"))
        assertTrue(Seed.seedCol(empty, listOf(Idea(text = "a"), Idea(text = "b"))))
        assertEquals(2, empty.all.size)
    }
}
