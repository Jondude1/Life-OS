package com.jondude.lifeos

import com.jondude.lifeos.core.ActionParser
import com.jondude.lifeos.make.Csv
import com.jondude.lifeos.make.Geo
import com.jondude.lifeos.make.Kind
import com.jondude.lifeos.make.Markdown
import com.jondude.lifeos.make.MdBlock
import com.jondude.lifeos.make.OrbitCamera
import com.jondude.lifeos.make.SpecError
import com.jondude.lifeos.make.Specs
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import kotlin.math.abs

class MakeTest {
    private fun close(a: Float, b: Float, tol: Float = 0.01f) = assertTrue("$a vs $b", abs(a - b) <= tol)

    @Test fun csvRoundTrip() {
        val rows = Csv.parse("Name,Note\n\"Smith, J\",\"said \"\"hi\"\"\nthen left\"\n,\n")
        assertEquals(listOf(listOf("Name", "Note"), listOf("Smith, J", "said \"hi\"\nthen left")), rows)
        val back = Csv.parse(Csv.write(rows[0], rows.drop(1)))
        assertEquals(rows, back)
        assertEquals(listOf(listOf("a", "b"), listOf("1", "2")), Csv.parse("a\tb\n1\t2"))
    }

    @Test fun sheetFromObjectsAndCsv() {
        val s = Specs.sheet(JSONObject("""{"rows":[{"Company":"Acme","Pay":"$90k"},{"Company":"Globex","Remote":true}]}"""))
        // Key order follows the JSON library (Android keeps it; plain JVM org.json doesn't), so compare by column name.
        assertEquals(setOf("Company", "Pay", "Remote"), s.columns.toSet())
        val second = s.columns.zip(s.rows[1]).toMap()
        assertEquals(mapOf("Company" to "Globex", "Pay" to "", "Remote" to "true"), second)
        val c = Specs.sheet(JSONObject("""{"csv":"A,B\n1,2\n3,4"}"""))
        assertEquals(listOf("A", "B"), c.columns)
        assertEquals(2, c.rows.size)
    }

    @Test(expected = SpecError::class) fun emptySheetFails() { Specs.sheet(JSONObject("""{"columns":["A"]}""")) }

    @Test fun chartShapes() {
        val a = Specs.chart(JSONObject("""{"chart":"line","labels":["Jan","Feb"],"series":{"Spend":[1,"$2,000"]}}"""))
        assertEquals("line", a.chart)
        assertEquals(2000.0, a.series[0].values[1]!!, 0.001)
        val b = Specs.chart(JSONObject("""{"data":[{"label":"A","value":3},{"label":"B","value":5}]}"""))
        assertEquals(listOf("A", "B"), b.labels)
        assertEquals(5.0, b.series[0].values[1]!!, 0.001)
        assertEquals("bar", b.chart)
    }

    @Test fun numbersReadLoosely() {
        assertEquals(1299.0, Specs.parseNumber("$1,299")!!, 0.001)
        assertEquals(12.0, Specs.parseNumber("12%")!!, 0.001)
        assertNull(Specs.parseNumber("n/a"))
    }

    @Test fun checklistSections() {
        val c = Specs.checklist(JSONObject("""{"sections":[{"title":"Before","items":["Pack","[x] Book hotel"]},{"title":"Day of","items":[{"text":"Leave by 8","note":"traffic"}]}]}"""))
        assertEquals(3, c.items.size)
        assertTrue(c.items[1].done)
        assertEquals("Day of", c.items[2].section)
        assertEquals("traffic", c.items[2].note)
    }

    @Test fun kindsAreGuessed() {
        assertEquals(Kind.MODEL, Specs.kindOf("3d", JSONObject()))
        assertEquals(Kind.SHEET, Specs.kindOf("", JSONObject("""{"columns":["a"],"rows":[["1"]]}""")))
        assertEquals(Kind.PAGE, Specs.kindOf("", JSONObject("""{"html":"<b>x</b>"}""")))
        assertEquals(Kind.MODEL, Specs.kindOf("", JSONObject("""{"parts":[]}""")))
    }

    @Test fun parsesMultiLineMakeActions() {
        val reply = "Here's the sheet.\n```json\nACTION: {\"type\":\"make_sheet\",\"title\":\"Roles\",\n  \"content\": {\"csv\": \"A,B\n1,2\"}}\n```\nAnything else?"
        val (text, acts) = ActionParser.parse(reply)
        assertEquals(1, acts.size)
        assertEquals("make", acts[0].type)
        assertEquals("sheet", acts[0].args.getString("kind"))
        assertEquals("A,B\n1,2", acts[0].args.getJSONObject("content").getString("csv"))
        assertTrue(text.startsWith("Here's the sheet."))
        assertTrue(text.endsWith("Anything else?"))
        assertTrue(!text.contains("ACTION"))
        assertEquals("show_made", ActionParser.parse("ACTION {\"type\":\"show\",\"id\":\"x\"}").second[0].type)
        assertEquals("green", ActionParser.zone("make"))
    }

    @Test fun boxMeshAndPick() {
        val spec = Specs.model(JSONObject("""{"units":"mm","parts":[{"name":"Plate","shape":"box","size":[100,50,10],"pos":[0,0,5]},
            {"name":"Peg","shape":"cylinder","size":[20,30],"pos":[0,0,25],"color":"red"}]}"""))
        val mesh = Geo.build(spec)
        assertEquals(2, mesh.parts.size)
        close(mesh.size(0), 100f); close(mesh.size(1), 50f); close(mesh.size(2), 40f, 0.05f)
        close(mesh.min[2], 0f)
        // Straight down from above the plate's corner hits the plate's top at z = 10.
        val hit = Geo.pick(mesh, emptySet(), 40f, 20f, 100f, 0f, 0f, -1f)
        assertNotNull(hit); close(hit!!.z, 10f); assertEquals(0, hit.part)
        // Down the middle hits the peg's top first, unless the peg is hidden.
        close(Geo.pick(mesh, emptySet(), 0f, 0f, 100f, 0f, 0f, -1f)!!.z, 40f)
        close(Geo.pick(mesh, setOf(1), 0f, 0f, 100f, 0f, 0f, -1f)!!.z, 10f)
    }

    @Test fun stlRoundTrip() {
        val mesh = Geo.build(Specs.model(JSONObject("""{"parts":[{"shape":"sphere","size":[40]}]}""")))
        val bytes = Geo.writeStl(mesh)
        val back = Geo.readMesh(ByteArrayInputStream(bytes), "ball.stl", "Ball")
        assertEquals(mesh.triCount, back.pos.size / 9)
        val ascii = "solid t\nfacet normal 0 0 1\nouter loop\nvertex 0 0 0\nvertex 1 0 0\nvertex 0 1 0\nendloop\nendfacet\nendsolid t\n"
        assertEquals(9, Geo.readMesh(ByteArrayInputStream(ascii.toByteArray()), "t.stl", "T").pos.size)
        val obj = "v 0 0 0\nv 1 0 0\nv 1 1 0\nv 0 1 0\nf 1 2 3 4\n"
        assertEquals(18, Geo.readMesh(ByteArrayInputStream(obj.toByteArray()), "q.obj", "Q").pos.size)
    }

    @Test fun cameraRayHitsWhatItProjects() {
        val mesh = Geo.build(Specs.model(JSONObject("""{"parts":[{"shape":"box","size":[40,40,40],"pos":[0,0,20]}]}""")))
        val cam = OrbitCamera().apply { width = 1080f; height = 2340f; fit(mesh) }
        val s = cam.project(10f, -20f, 30f)!!
        val r = cam.ray(s[0], s[1])
        val hit = Geo.pick(mesh, emptySet(), r[0], r[1], r[2], r[3], r[4], r[5])
        assertNotNull(hit)
        close(hit!!.x, 10f, 0.5f); close(hit.y, -20f, 0.5f); close(hit.z, 30f, 0.5f)
    }

    @Test fun markdownBlocks() {
        val b = Markdown.parse("# Plan\n\nSome **bold** text.\n\n- [x] done\n- [ ] todo\n1. first\n\n| A | B |\n|---|---|\n| 1 | 2 |\n\n---\n")
        assertEquals(MdBlock.Heading(1, "Plan"), b[0])
        assertTrue(b[1] is MdBlock.Para)
        assertEquals(true, (b[2] as MdBlock.ListItem).task)
        assertEquals(false, (b[3] as MdBlock.ListItem).task)
        assertTrue((b[4] as MdBlock.ListItem).ordered)
        assertEquals(listOf(listOf("1", "2")), (b.first { it is MdBlock.Table } as MdBlock.Table).rows)
        assertTrue(b.last() is MdBlock.Rule)
        val sp = Markdown.spans("a **b** [c](https://x.y)")
        assertTrue(sp.any { it.bold && it.text == "b" })
        assertTrue(sp.any { it.link == "https://x.y" && it.text == "c" })
    }
}
