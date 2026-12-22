/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.shared.radio.RadioImageProbe
import moe.rukamori.archivetune.shared.radio.RadioLogoRules
import moe.rukamori.archivetune.shared.radio.RadioPlaces
import moe.rukamori.archivetune.shared.radio.RadioSearch
import moe.rukamori.archivetune.shared.radio.RadioSearchEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RadioSearchTest {
    private fun entry(
        name: String,
        details: String = "",
        tags: String = "",
        country: String = "CA",
        popularity: Int = 0,
        curated: Boolean = false,
    ) = RadioSearchEntry("$country-$name", name, details, tags, country, popularity, curated)

    private val stations =
        listOf(
            entry("98,5 Montréal", "98,5 FM · Info et sports Montréal", curated = true),
            entry("CKOI 96,9", "96,9 FM · Hits et humour Montréal", curated = true),
            entry("Énergie 94,3", "94,3 FM · Rock et humour Montréal", curated = true),
            entry("CHOI 98,1 Radio X", "98,1 FM · Opinion et rock Québec (ville)", curated = true),
            entry("Ocean 98.5", "British Columbia", "pop"),
            entry("CKOY 104.5", "Ontario", "hits"),
            entry("Infowars", "Texas", "talk", "US", 90000),
            entry("Radio X", "", "", "GR", 50000),
            entry("CKOB \"FM 106.9 Mauricie\" Trois-Rivieres, QC", "Quebec", "news"),
            entry("CKOB \"FM 106.9 Mauricie\" Trois-Rivieres, QC (AAC)", "Quebec", "news"),
        )

    private fun first(query: String) = RadioSearch.rank(query, stations).firstOrNull()?.name

    @Test
    fun foldsAccentsFrequenciesAndDots() {
        assertEquals("energie 94.3", RadioSearch.fold("Énergie 94,3"))
        assertEquals(listOf("jazz", "fm91"), RadioSearch.tokens("JAZZ.FM91"))
        assertEquals(listOf("98.5", "montreal"), RadioSearch.tokens("98 5 Montréal"))
    }

    @Test
    fun findsAStationHoweverItIsTyped() {
        listOf("98,5", "98.5", "98 5", "985", "98.5 montreal").forEach { assertEquals("98,5 Montréal", first(it), it) }
        listOf("ckoi", "CKOI FM", "ckio", "ckoi 96.9").forEach { assertEquals("CKOI 96,9", first(it), it) }
        listOf("énergie", "energie", "enrgie", "energ").forEach { assertEquals("Énergie 94,3", first(it), it) }
    }

    @Test
    fun wordsCanBeInAnyOrderAndStationsFromHereComeFirst() {
        assertEquals("CHOI 98,1 Radio X", first("radio x"))
        assertEquals("CHOI 98,1 Radio X", first("quebec rock"))
        assertEquals("98,5 Montréal", first("info"))
        assertTrue(first("trois-rivières").orEmpty().startsWith("CKOB"))
    }

    @Test
    fun copiesOfAStationAreListedOnce() {
        assertEquals(1, RadioSearch.rank("ckob", stations).size)
        assertTrue(RadioSearch.rank("zzzz", stations).isEmpty())
    }

    @Test
    fun matchesTheSameStationOnly() {
        assertTrue(RadioSearch.sameStation("98.5 Montreal", "98.5 FM Montréal, QC"))
        assertFalse(RadioSearch.sameStation("98.5 Montreal", "98.5 CKWR Kitchener"))
        assertTrue(RadioSearch.sameStation("FM93", "FM 93 Québec"))
        assertFalse(RadioSearch.sameStation("CHOI", "Choice Classic Rock"))
        assertTrue(RadioSearch.isCopyOf("CKUT 90,3", "CKUT", "90,3 FM Montréal", "CKUT 90.3 FM"))
        assertFalse(RadioSearch.isCopyOf("Radio Paradise", "Radio Paradise", "Californie · Web", "Radio Paradise Mellow Mix"))
    }

    @Test
    fun placesAreRecognised() {
        assertTrue(RadioPlaces.isQuebec("Montréal QC"))
        assertTrue(RadioPlaces.matches("Alberta", "Alberta"))
        assertFalse(RadioPlaces.matches("Arkansas", "Kansas"))
        assertFalse(RadioPlaces.matches("West Virginia", "Virginia"))
    }

    @Test
    fun picksTheRightTuneInLogo() {
        val image = "http://cdn-profiles.tunein.com/s24774/images/logoq.png?t=1"
        val other = "http://cdn-radiotime-logos.tunein.com/s1q.png"
        assertEquals(
            "https://cdn-profiles.tunein.com/s24774/images/logod.png",
            RadioLogoRules.pick(listOf("CKOI", "CKOI 96,9"), listOf("Nova 96.9" to other, "96.9 CKOI - Not Supported" to image)),
        )
        assertNull(RadioLogoRules.pick(listOf("Calm Radio - Opera"), listOf("Calm" to other)))
        assertNull(RadioLogoRules.pick(listOf("Kiss Radio - Jazz"), listOf("Kiss" to other)))
        assertNull(RadioLogoRules.pick(listOf("CKOI"), listOf("CKOI" to "http://cdn-radiotime-logos.tunein.com/s0q.png")))
        assertTrue("Juice FM 102.3" in RadioLogoRules.tuneInQueries("CKGF 102.3 \"Juice FM\" Grand Forks, BC"))
        assertEquals("s24774", RadioLogoRules.tuneInId(image))
        assertTrue(RadioLogoRules.isInCountry("Montreal, Canada", "CA"))
        assertFalse(RadioLogoRules.isInCountry("South Jordan, UT", "CA"))
    }

    @Test
    fun readsPictureSizes() {
        val png = ByteArray(32)
        byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47).copyInto(png)
        png[18] = 1
        png[19] = 44
        png[23] = 120
        assertEquals(120, RadioImageProbe.smallestSide(png))
        assertNull(RadioImageProbe.smallestSide("<!DOCTYPE html><html><body>Not found".encodeToByteArray()))
    }

    @Test
    fun tilesShowTheFrequencyOrInitials() {
        assertEquals("96,9", RadioLogoRules.initials("CKOI 96,9"))
        assertEquals("CJAD", RadioLogoRules.initials("CJAD 800"))
        assertTrue(RadioLogoRules.hue("CKOI 96,9") in 0f..360f)
    }
}
