package com.asnidev.trailkeeperoffgrid.data

import com.google.gson.JsonParser
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks the generated asset (tools/offline_regions/build_regions.py) in the source tree. */
class OfflineRegionsAssetTest {
    private val countries: List<OfflineMaps.Preset> by lazy {
        val file = File("src/main/assets/offline_regions.json")
        assertTrue("asset missing: ${file.absolutePath}", file.exists())
        val root = JsonParser.parseString(file.readText()).asJsonObject
        assertEquals(3, root.get("schema").asInt)
        OfflineMaps.parsePresets(root.getAsJsonArray("countries"), "")
    }

    private val all: List<OfflineMaps.Preset> by lazy {
        countries + countries.flatMap { it.regions }
    }

    private fun country(name: String) = countries.firstOrNull { it.name == name }

    @Test
    fun parsesAndHasEntries() {
        assertTrue(countries.size > 200)
        assertTrue(countries.all { it.continent.isNotBlank() })
        assertTrue(countries.flatMap { it.regions }.all { it.continent.isNotBlank() })
    }

    @Test
    fun everyLeafIsUnderTheTileLimit() {
        val leaves = OfflineMaps.leavesOf(countries)
        assertTrue(leaves.isNotEmpty())
        for (p in leaves) {
            val t = OfflineEstimate.tiles(p.west, p.south, p.east, p.north)
            assertTrue("${p.name}: $t tiles", t <= OfflineEstimate.TILE_LIMIT)
            assertTrue(p.name, p.downloadable)
        }
    }

    @Test
    fun boxesAreValid() {
        for (p in all) {
            assertTrue("${p.name} west>east", p.west <= p.east)
            assertTrue("${p.name} south>north", p.south <= p.north)
            assertTrue(p.name, p.west >= -180.0 && p.east <= 180.0)
            assertTrue(p.name, p.south >= -85.06 && p.north <= 85.06)
        }
    }

    @Test
    fun idsAndNamesAreUnique() {
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(all.size, all.map { it.name }.toSet().size)
    }

    @Test
    fun islandsAreInsideTheirCountry() {
        assertTrue(country("Estonia")!!.west < 22.0)   // Saaremaa
        assertTrue(country("Denmark")!!.east > 15.0)   // Bornholm
    }

    @Test
    fun smallCountriesAreDownloadable() {
        assertTrue(country("Malta")!!.downloadable)
        assertTrue(country("Singapore")!!.downloadable)
    }

    @Test
    fun largeCountryHasRegions() {
        val germany = country("Germany")
        assertNotNull(germany)
        assertTrue(germany!!.regions.isNotEmpty())
        assertFalse(germany.downloadable)
        assertTrue(germany.regions.all { it.name.startsWith("Germany \u2013 ") })
    }

    @Test
    fun overseasPartsAreOwnEntries() {
        assertTrue(country("Norway")!!.north < 72.0)   // no Svalbard
        assertNotNull(country("Norway \u2013 Svalbard"))
        assertNotNull(country("France \u2013 French Guiana"))
        assertTrue(country("France")!!.west > -6.0)
    }

    @Test
    fun crimeaBelongsToUkraine() {
        val ukraine = country("Ukraine")!!
        assertTrue(ukraine.south < 44.5)
        assertTrue(ukraine.regions.any { it.name == "Ukraine \u2013 Autonomous Republic of Crimea" })
        assertTrue(ukraine.regions.any { it.name == "Ukraine \u2013 Sevastopol" })
        val russia = all.filter { it.name.startsWith("Russia") }
        assertTrue(russia.none { it.name.contains("Crimea") || it.name.contains("Sevastopol") })
    }

    @Test
    fun noNumberedDuplicateNames() {
        assertTrue(all.none { it.name.endsWith("(2)") || it.name.endsWith("(3)") })
    }

    @Test
    fun ukRegionsNameTheirNation() {
        val uk = country("United Kingdom")!!
        assertTrue(uk.regions.all {
            it.name.startsWith("United Kingdom \u2013 England \u2013 ") ||
                it.name.startsWith("United Kingdom \u2013 Scotland \u2013 ") ||
                it.name.startsWith("United Kingdom \u2013 Wales \u2013 ") ||
                it.name.startsWith("United Kingdom \u2013 Northern Ireland")
        })
    }
}
