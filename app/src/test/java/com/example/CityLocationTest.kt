package com.example

import com.example.model.PresetCities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CityLocationTest {

    @Test
    fun yanbuCitiesArePresent() {
        assertEquals("ينبع", PresetCities.byId("yanbu")?.arabicName)
        assertEquals("ينبع الصناعية", PresetCities.byId("yanbu_industrial")?.arabicName)
        assertEquals("makkah", PresetCities.DEFAULT.id)
    }

    @Test
    fun cityIdsAreUnique() {
        assertEquals(PresetCities.ALL.size, PresetCities.ALL.map { it.id }.toSet().size)
    }

    @Test
    fun nearestPicksTheCloseCity() {
        assertEquals("yanbu", PresetCities.nearest(24.09, 38.07)?.id)
        assertEquals("yanbu_industrial", PresetCities.nearest(23.96, 38.24)?.id)
        assertEquals("makkah", PresetCities.nearest(21.43, 39.83)?.id)
    }

    @Test
    fun nearestIsNullInTheDesert() {
        assertNull(PresetCities.nearest(22.5, 45.0))
    }

    @Test
    fun distanceMakkahToYanbuIsRealistic() {
        val makkah = PresetCities.byId("makkah")!!
        val yanbu = PresetCities.byId("yanbu")!!
        val km = PresetCities.distanceKm(makkah.latitude, makkah.longitude, yanbu.latitude, yanbu.longitude)
        assertTrue("was $km", km in 330.0..365.0)
    }

    @Test
    fun searchMatchesArabicVariants() {
        val ids = PresetCities.search("ينبع").map { it.id }
        assertEquals(listOf("yanbu", "yanbu_industrial"), ids)
        assertEquals("makkah", PresetCities.search("مكه").single().id)
        assertEquals(PresetCities.ALL, PresetCities.search("  "))
    }
}
