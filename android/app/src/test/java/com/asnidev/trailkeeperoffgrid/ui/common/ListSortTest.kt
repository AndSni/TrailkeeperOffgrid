package com.asnidev.trailkeeperoffgrid.ui.common

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class ListSortTest {
    private data class Item(val id: String, val name: String, val created: String, val modified: String)

    private val collator = nameCollator(Locale.ENGLISH)

    private fun List<Item>.sort(sort: ListSort) =
        sortedBy(sort, { it.id }, { it.name }, { it.created }, { it.modified }, collator).map { it.id }

    private val items =
        listOf(
            Item("a", "banana", "2026-01-03T00:00:00Z", "2026-02-01T00:00:00Z"),
            Item("b", "Apple", "2026-01-01T00:00:00Z", "2026-03-01T00:00:00Z"),
            Item("c", "cherry", "2026-01-02T00:00:00Z", "2026-01-05T00:00:00Z"),
        )

    @Test
    fun modifiedNewestFirst() = assertEquals(listOf("b", "a", "c"), items.sort(ListSort.MODIFIED))

    @Test
    fun createdNewestFirst() = assertEquals(listOf("a", "c", "b"), items.sort(ListSort.CREATED))

    @Test
    fun nameAzIgnoresCase() = assertEquals(listOf("b", "a", "c"), items.sort(ListSort.NAME_AZ))

    @Test
    fun nameZaIgnoresCase() = assertEquals(listOf("c", "a", "b"), items.sort(ListSort.NAME_ZA))

    @Test
    fun emptyDateIsOldest() {
        val list = items + Item("d", "date", "", "")
        assertEquals("d", list.sort(ListSort.MODIFIED).last())
        assertEquals("d", list.sort(ListSort.CREATED).last())
    }

    @Test
    fun equalDatesTieByIdNewestFirst() {
        val t = "2026-05-05T00:00:00Z"
        val list =
            listOf(
                Item("3", "same", t, t),
                Item("2", "same", t, t),
                Item("1", "Zed", t, t),
                Item("4", "alpha", t, t),
            )
        assertEquals(listOf("4", "3", "2", "1"), list.sort(ListSort.MODIFIED))
        assertEquals(listOf("4", "3", "2", "1"), list.sort(ListSort.CREATED))
    }

    @Test
    fun equalModifiedDatesSortNewestIdFirst() {
        val t = "2026-06-06T00:00:00Z"
        val list = listOf(Item("a1", "x", t, t), Item("a3", "y", t, t), Item("a2", "z", t, t))
        assertEquals(listOf("a3", "a2", "a1"), list.sort(ListSort.MODIFIED))
    }

    @Test
    fun equalNamesTieByNameThenIdInBothDirections() {
        val list = listOf(Item("2", "Same", "", ""), Item("1", "same", "", ""), Item("3", "other", "", ""))
        assertEquals(listOf("3", "1", "2"), list.sort(ListSort.NAME_AZ))
        assertEquals(listOf("1", "2", "3"), list.sort(ListSort.NAME_ZA))
    }
}
