package com.asnidev.trailkeeperoffgrid.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineSearchTest {
    @Test fun ignoresAccentsAndCase() {
        assertTrue(matchesQuery("Germany – Baden-Württemberg", "wurttemberg"))
        assertTrue(matchesQuery("Côte d'Ivoire", "COTE"))
        assertTrue(matchesQuery("Łódź", "lodz"))
        assertTrue(matchesQuery("Åland", "aland"))
    }

    @Test fun blankMatchesAllAndMissDoesNot() {
        assertTrue(matchesQuery("Malta", "  "))
        assertFalse(matchesQuery("Malta", "xyz"))
    }

    @Test fun shortName() {
        assertEquals("Bavaria", shortRegionName("Germany", "Germany – Bavaria"))
        assertEquals("Alaska – north-west", shortRegionName("United States", "United States – Alaska – north-west"))
        assertEquals("Malta", shortRegionName("Germany", "Malta"))
    }

    @Test fun collapsedContinentShowsOnlyItemsWithMap() {
        val items = listOf("A", "B", "C")
        val has = { x: String -> x == "B" }
        assertEquals(listOf("B"), visibleInContinent(items, expanded = false, searching = false, hasMap = has))
        assertEquals(items, visibleInContinent(items, expanded = true, searching = false, hasMap = has))
        assertEquals(items, visibleInContinent(items, expanded = false, searching = true, hasMap = has))
    }

    @Test fun groupsStoredByCountry() {
        val map = mapOf("DE – A" to "DE", "DE – B" to "DE", "FR – A" to "FR")
        val items = listOf("Malta", "DE – A", "FR – A", "DE – B")
        val out = groupStoredByCountry(items, { it }, map)
        assertEquals(
            listOf(
                StoredEntry.Single("Malta"),
                StoredEntry.Group("DE", listOf("DE – A", "DE – B")),
                StoredEntry.Single("FR – A"),
            ),
            out,
        )
    }
}
