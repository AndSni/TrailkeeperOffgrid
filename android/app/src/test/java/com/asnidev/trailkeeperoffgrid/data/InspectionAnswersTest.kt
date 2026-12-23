package com.asnidev.trailkeeperoffgrid.data

import com.asnidev.trailkeeperoffgrid.model.InspectionFieldDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InspectionAnswersTest {
    private fun f(key: String, label: String, type: String = "text") = InspectionFieldDto(key, label, type)

    private val fields = listOf(
        f("s1", "Inlet", "section"),
        f("clear", "Inlet clear", "bool"),
        f("depth", "Depth", "number"),
        f("s2", "Outlet", "section"),
        f("note", "Outlet note"),
    )

    @Test fun fieldOrderAndYesNo() {
        val r = InspectionAnswers.format(fields, """{"depth":"12","clear":true}""")
        assertEquals(
            listOf(AnswerLine("Inlet", null), AnswerLine("Inlet clear", "Yes"), AnswerLine("Depth", "12")),
            r,
        )
        assertEquals("No", InspectionAnswers.format(fields, """{"clear":false}""")[1].value)
    }

    @Test fun skipsEmptyAndHidesEmptySection() {
        val r = InspectionAnswers.format(fields, """{"clear":true,"depth":"  ","note":""}""")
        assertEquals(2, r.size)
        assertTrue(r.none { it.label == "Outlet" })
    }

    @Test fun unknownKeysLastAndReadable() {
        val r = InspectionAnswers.format(fields, """{"inlet_blocked":"no","clear":true}""")
        assertEquals(AnswerLine("Inlet blocked", "no"), r.last())
        assertEquals(AnswerLine("Inlet clear", "Yes"), r[1])
    }

    @Test fun missingFormShowsAllAnswers() {
        val r = InspectionAnswers.format(emptyList(), """{"a_b":true}""")
        assertEquals(listOf(AnswerLine("A b", "Yes")), r)
    }

    @Test fun badJsonGivesNothing() {
        assertTrue(InspectionAnswers.format(fields, "{bad").isEmpty())
        assertTrue(InspectionAnswers.format(fields, "[1,2]").isEmpty())
        assertTrue(InspectionAnswers.format(fields, null).isEmpty())
        assertTrue(InspectionAnswers.format(fields, "").isEmpty())
    }

    @Test fun condition() = assertEquals("Condition set to: Needs repair", InspectionAnswers.conditionLine("needs_repair"))
}
