package com.asnidev.trailkeeperoffgrid.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.asnidev.trailkeeperoffgrid.ui.common.ListSort
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking

private val Context.listSortStore: DataStore<Preferences> by
    preferencesDataStore(name = "trailkeeper_offgrid_list_sort")

/** The lists that have a sort control. [key] is the DataStore key name. */
enum class SortList(val key: String) {
    PROJECTS("sort_projects"),
    TASKS("sort_tasks"),
    TRAILS("sort_trails"),
    ROUTES("sort_routes"),
    REPORTS("sort_reports"),
    SEGMENTS("sort_segments"),
    STRUCTURES("sort_structures"),
}

/**
 * The chosen [ListSort] for each list, one DataStore key per list. Same
 * cached-value + Flow + suspend-setter shape as [MapDisplayPrefs]; the cache
 * gives the first frame the right order (no flash of the default).
 */
object ListSortPrefs {
    private lateinit var appContext: Context
    private val cache = ConcurrentHashMap<SortList, ListSort>()

    private fun keyOf(list: SortList) = stringPreferencesKey(list.key)

    private fun parse(raw: String?): ListSort =
        ListSort.entries.firstOrNull { it.name == raw } ?: ListSort.MODIFIED

    fun init(context: Context) {
        appContext = context.applicationContext
        runBlocking {
            val prefs = appContext.listSortStore.data.first()
            SortList.entries.forEach { cache[it] = parse(prefs[keyOf(it)]) }
        }
    }

    fun current(list: SortList): ListSort = cache[list] ?: ListSort.MODIFIED

    fun flow(list: SortList): Flow<ListSort> =
        appContext.listSortStore.data.map { parse(it[keyOf(list)]) }

    suspend fun set(list: SortList, sort: ListSort) {
        appContext.listSortStore.edit { it[keyOf(list)] = sort.name }
        cache[list] = sort
    }
}
