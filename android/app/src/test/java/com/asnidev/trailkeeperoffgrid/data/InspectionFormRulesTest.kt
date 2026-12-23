package com.asnidev.trailkeeperoffgrid.data

import com.asnidev.trailkeeperoffgrid.model.InspectionFieldDto
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InspectionFormRulesTest {
    private fun f(label: String, type: String = "bool", key: String = "", choices: List<String> = emptyList(), req: Boolean = false) =
        InspectionFieldDto(key, label, type, req, choices)

    private fun err(name: String = "Form", target: String = "any", fields: List<InspectionFieldDto>) =
        InspectionFormRules.check(name, target, InspectionFormRules.normalize(fields))

    @Test fun validForm() = assertNull(err(fields = listOf(f("Clear"))))

    @Test fun nameLength() {
        assertNotNull(err(name = " ", fields = listOf(f("a"))))
        assertNull(err(name = "n".repeat(80), fields = listOf(f("a"))))
        assertNotNull(err(name = "n".repeat(81), fields = listOf(f("a"))))
    }

    @Test fun fieldCount() {
        assertNotNull(err(fields = emptyList()))
        assertNull(err(fields = List(50) { f("F$it") }))
        assertNotNull(err(fields = List(51) { f("F$it") }))
    }

    @Test fun labelLength() {
        assertNotNull(err(fields = listOf(f(" "))))
        assertNull(err(fields = listOf(f("l".repeat(120)))))
        assertNotNull(err(fields = listOf(f("l".repeat(121)))))
    }

    @Test fun keysAreUniqueAndKeptWhenSet() {
        val n = InspectionFormRules.normalize(listOf(f("Inlet clear"), f("Inlet clear!"), f("x", key = "old"), f("y", key = "old")))
        assertEquals(listOf("inlet_clear", "inlet_clear_2", "old", "old_2"), n.map { it.key })
        assertEquals("field", InspectionFormRules.normalize(listOf(f("???")))[0].key)
    }

    @Test fun unknownType() = assertNotNull(err(fields = listOf(f("a", type = "date"))))

    @Test fun choiceOptions() {
        assertNotNull(err(fields = listOf(f("a", "choice", choices = listOf("x")))))
        assertNull(err(fields = listOf(f("a", "choice", choices = listOf("x", "y")))))
        assertNull(err(fields = listOf(f("a", "choice", choices = List(20) { "o$it" }))))
        assertNotNull(err(fields = listOf(f("a", "choice", choices = List(21) { "o$it" }))))
        assertNotNull(err(fields = listOf(f("a", "choice", choices = listOf("x", " ")))))
        assertNotNull(err(fields = listOf(f("a", "choice", choices = listOf("x", "y".repeat(61))))))
    }

    @Test fun normalizeClearsStrayData() {
        val n = InspectionFormRules.normalize(listOf(f("S", "section", req = true), f("B", "bool", choices = listOf("a"))))
        assertEquals(false, n[0].required)
        assertTrue(n[1].choices.isEmpty())
    }

    @Test fun jsonLimit() {
        assertNull(InspectionFormRules.checkJson("x".repeat(TextLimits.MAX_JSON_COLUMN_CHARS)))
        assertNotNull(InspectionFormRules.checkJson("x".repeat(TextLimits.MAX_JSON_COLUMN_CHARS + 1)))
    }

    @Test fun targetType() {
        assertNotNull(err(target = " ", fields = listOf(f("a"))))
        assertNotNull(err(target = "t".repeat(65), fields = listOf(f("a"))))
    }

    @Test fun everyDefaultFormPassesTheRules() {
        val defs = DefaultInspectionForms.definitions()
        assertEquals(4, defs.size)
        for ((name, target, fields) in defs) {
            assertNull(name, InspectionFormRules.check(name, target, fields))
            assertNull(InspectionFormRules.checkJson(Gson().toJson(fields)))
        }
        val seed = DefaultInspectionForms.seed()
        assertEquals(
            listOf("default-culvert", "default-bridge", "default-drainage", "default-general"),
            seed.map { it.id },
        )
        assertTrue(seed.all { it.version == 1 && it.isActive })
        assertEquals(8, defs[0].third.size)
        assertEquals(listOf("culvert", "bridge", "any", "any"), seed.map { it.targetType })
    }

    @Test fun parseFieldsSurvivesBadJson() {
        assertEquals(emptyList<InspectionFieldDto>(), InspectionFormRules.parseFields("[null]"))
        assertEquals(emptyList<InspectionFieldDto>(), InspectionFormRules.parseFields("""[{"label":"x"}]"""))
        assertEquals(emptyList<InspectionFieldDto>(), InspectionFormRules.parseFields("not json"))
        assertEquals(emptyList<InspectionFieldDto>(), InspectionFormRules.parseFields("{}"))
        assertEquals(emptyList<InspectionFieldDto>(), InspectionFormRules.parseFields(null))
        assertEquals(emptyList<InspectionFieldDto>(), InspectionFormRules.parseFields("""[{"key":" ","type":"bool"}]"""))
        assertEquals(emptyList<InspectionFieldDto>(), InspectionFormRules.parseFields("""[{"key":"a","type":"zzz"}]"""))
    }

    @Test fun parseFieldsFixesChoices() {
        val r = InspectionFormRules.parseFields(
            """[null,{"key":"a","type":"choice"},{"key":"b","type":"choice","choices":["x",null,"y"]},{"key":"c","type":"text","choices":["z"]}]""",
        )
        assertEquals(listOf("a", "b", "c"), r.map { it.key })
        assertEquals(emptyList<String>(), r[0].choices)
        assertEquals(listOf("x", "y"), r[1].choices)
        assertEquals(emptyList<String>(), r[2].choices)
    }

    @Test fun parseFieldsCapsCounts() {
        val many = (1..80).joinToString(",", "[", "]") { """{"key":"k$it","type":"bool"}""" }
        assertEquals(InspectionFormRules.MAX_FIELDS, InspectionFormRules.parseFields(many).size)
        val ch = (1..40).joinToString(",") { "\"c$it\"" }
        val c = InspectionFormRules.parseFields("""[{"key":"a","type":"choice","choices":[$ch]}]""")
        assertEquals(InspectionFormRules.MAX_CHOICES, c[0].choices.size)
    }

    @Test fun cleanJsonRoundTrips() {
        assertEquals("[]", InspectionFormRules.cleanJson("[null]"))
        val json = InspectionFormRules.cleanJson("""[{"key":"a","label":"A","type":"bool"}]""")
        assertEquals(listOf("a"), InspectionFormRules.parseFields(json).map { it.key })
    }

    @Test fun targetLabelIsReadable() {
        assertEquals("Any structure", InspectionFormRules.targetLabel("any"))
        assertEquals("Culvert", InspectionFormRules.targetLabel("culvert"))
        assertEquals("Retaining wall", InspectionFormRules.targetLabel("retaining_wall"))
    }
}
