package com.asnidev.trailkeeperoffgrid.ui.common

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.asnidev.trailkeeperoffgrid.data.ListSortPrefs
import com.asnidev.trailkeeperoffgrid.data.SortList
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** How a list is ordered. Date sorts show the newest item first. */
enum class ListSort(val label: String) {
    MODIFIED("Date modified"),
    CREATED("Date created"),
    NAME_AZ("Name A\u2013Z"),
    NAME_ZA("Name Z\u2013A"),
}

/** Case-insensitive, locale-aware name order (accents still count). */
fun nameCollator(locale: Locale = Locale.getDefault()): Comparator<String> {
    val c = Collator.getInstance(locale)
    c.strength = Collator.SECONDARY
    return Comparator { a, b -> c.compare(a, b) }
}

/**
 * Sorts a list. ISO-8601 UTC strings of one format sort correctly as text, and
 * "" (very old rows) is the oldest. Ties go by name (A-Z), then by id, so the
 * order is stable. Pure Kotlin: no Android types, so it runs in a JVM test.
 */
fun <T> List<T>.sortedBy(
    sort: ListSort,
    id: (T) -> String,
    name: (T) -> String,
    created: (T) -> String,
    modified: (T) -> String,
    collator: Comparator<String> = nameCollator(),
): List<T> {
    val byName: Comparator<T> = Comparator { a, b -> collator.compare(name(a), name(b)) }
    val byId: Comparator<T> = Comparator { a, b -> id(a).compareTo(id(b)) }
    val primary: Comparator<T> =
        when (sort) {
            ListSort.MODIFIED -> compareByDescending<T> { modified(it) }
            ListSort.CREATED -> compareByDescending<T> { created(it) }
            ListSort.NAME_AZ -> byName
            ListSort.NAME_ZA -> byName.reversed()
        }
    // For a name sort, ties still use A-Z then id (reversed() applies to the
    // primary only).
    return sortedWith(primary.then(byName).then(byId))
}

/** The saved sort of [list] and a setter that stores it. */
@Composable
fun rememberListSort(list: SortList): Pair<ListSort, (ListSort) -> Unit> {
    val sort by
        remember(list) { ListSortPrefs.flow(list) }
            .collectAsStateWithLifecycle(initialValue = ListSortPrefs.current(list))
    val scope = rememberCoroutineScope()
    return sort to { s -> scope.launch { ListSortPrefs.set(list, s) } }
}

/** Icon button with a menu of the sort options; a check mark shows the current one. */
@Composable
fun SortMenuButton(current: ListSort, onSelect: (ListSort) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = modifier) {
        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort")
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        ListSort.entries.forEach { option ->
            DropdownMenuItem(
                text = { Text(option.label) },
                onClick = {
                    open = false
                    onSelect(option)
                },
                trailingIcon = {
                    if (option == current) {
                        Icon(Icons.Default.Check, contentDescription = "Selected", modifier = Modifier.size(18.dp))
                    }
                },
            )
        }
    }
}

private class PendingScroll<T>(val id: String, val snapshot: List<T>)

/**
 * Scrolls [listState] to the item whose id was just emitted on [savedIds].
 * The database flow emits later than the save, so this waits until the list
 * has changed and holds the item. If the list does not change (the flow
 * already emitted), it scrolls after a short delay. [headerCount] is the
 * number of fixed items in front of [items] in the LazyColumn.
 */
@Composable
fun <T> ScrollToSaved(
    listState: LazyListState,
    items: List<T>,
    key: (T) -> String,
    savedIds: Flow<String>,
    headerCount: Int = 0,
) {
    val currentItems by rememberUpdatedState(items)
    val currentKey by rememberUpdatedState(key)
    var pending by remember { mutableStateOf<PendingScroll<T>?>(null) }

    LaunchedEffect(savedIds) { savedIds.collect { pending = PendingScroll(it, currentItems) } }

    LaunchedEffect(pending, items) {
        val p = pending ?: return@LaunchedEffect
        if (items === p.snapshot) delay(700)
        val index = currentItems.indexOfFirst { currentKey(it) == p.id }
        if (index >= 0) {
            listState.animateScrollToItem(index + headerCount)
            pending = null
        }
    }

    // An id that never shows up (for example, filtered out) must not cause
    // an unexpected scroll at a later list change: give up after 3 s.
    LaunchedEffect(pending) {
        val p = pending ?: return@LaunchedEffect
        delay(3_000)
        if (pending === p) pending = null
    }
}
