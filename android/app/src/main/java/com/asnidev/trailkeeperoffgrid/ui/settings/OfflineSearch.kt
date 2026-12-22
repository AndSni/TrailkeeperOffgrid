package com.asnidev.trailkeeperoffgrid.ui.settings

import java.text.Normalizer

private val MARKS = Regex("\\p{M}+")

/** Lower case, no accents: "Baden-Württemberg" becomes "baden-wurttemberg". */
fun normalizeForSearch(s: String): String {
    val d = Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "")
    return buildString(d.length) {
        for (c in d.lowercase()) {
            when (c) {
                'ø' -> append('o')
                'ł' -> append('l')
                'đ' -> append('d')
                'ß' -> append("ss")
                'æ' -> append("ae")
                'œ' -> append("oe")
                'ı' -> append('i')
                else -> append(c)
            }
        }
    }
}

/** True when [name] contains [query], ignoring case and accents. A blank query matches all. */
fun matchesQuery(name: String, query: String): Boolean {
    val q = normalizeForSearch(query).trim()
    return q.isEmpty() || normalizeForSearch(name).contains(q)
}

/** The part of a region name after "Country – ", or the full name when it has no such prefix. */
fun shortRegionName(country: String, full: String): String =
    full.removePrefix("$country – ").ifBlank { full }

/**
 * The items of one continent to show. A search shows all items, an expanded
 * continent shows all items, and a collapsed continent shows only the items
 * for which [hasMap] is true.
 */
fun <T> visibleInContinent(items: List<T>, expanded: Boolean, searching: Boolean, hasMap: (T) -> Boolean): List<T> =
    if (expanded || searching) items else items.filter(hasMap)

/** One entry of the grouped "Downloaded" list: a [country] group of 2 or more items, or one single item. */
sealed interface StoredEntry<T> {
    data class Group<T>(val country: String, val items: List<T>) : StoredEntry<T>
    data class Single<T>(val item: T) : StoredEntry<T>
}

/**
 * Groups stored items by country. [countryOfName] maps an item name to its country name.
 * A country with 2 or more items becomes a group at the place of its first item.
 * All other items stay single. The order of the input stays.
 */
fun <T> groupStoredByCountry(items: List<T>, nameOf: (T) -> String, countryOfName: Map<String, String>): List<StoredEntry<T>> {
    val byCountry = items.groupBy { countryOfName[nameOf(it)] }
    val done = HashSet<String>()
    val out = ArrayList<StoredEntry<T>>()
    for (item in items) {
        val c = countryOfName[nameOf(item)]
        val members = if (c == null) null else byCountry[c]
        if (c == null || members == null || members.size < 2) {
            out += StoredEntry.Single(item)
        } else if (done.add(c)) {
            out += StoredEntry.Group(c, members)
        }
    }
    return out
}
