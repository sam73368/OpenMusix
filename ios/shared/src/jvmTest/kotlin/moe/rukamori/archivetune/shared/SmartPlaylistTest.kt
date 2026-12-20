/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.SavedSong
import moe.rukamori.archivetune.shared.smart.PlayFilter
import moe.rukamori.archivetune.shared.smart.SmartPlaylistStore
import moe.rukamori.archivetune.shared.smart.SmartPlaylists
import moe.rukamori.archivetune.shared.smart.SmartRule
import moe.rukamori.archivetune.shared.smart.SmartSort
import moe.rukamori.archivetune.shared.stats.ListenEvent
import kotlin.test.Test
import kotlin.test.assertEquals

class SmartPlaylistTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 400 * day

    private fun song(
        id: String,
        addedAt: Long = 0L,
        explicit: Boolean = false,
    ) = SavedSong(id = id, title = id.uppercase(), addedAt = addedAt, explicit = explicit)

    private fun rule(id: String) = SmartPlaylists.presets.first { it.id == id }

    @Test
    fun presetsMatchAndroid() {
        val liked = listOf(song("a", now - 2 * day), song("b"), song("c", explicit = true))
        val downloaded = listOf(song("d", now - 40 * day), song("a", now - 5 * day))
        val library = SmartPlaylists.library(liked, downloaded)
        assertEquals(listOf("a", "b", "c", "d"), library.map { it.song.id })
        val events =
            List(6) { ListenEvent("b", (now - 200 * day) / 1000 + it, 120) } +
                ListenEvent("d", (now - day) / 1000, 120)
        val stats = SmartPlaylists.stats(events)
        assertEquals(6, stats["b"]?.plays)
        assertEquals(listOf("b"), SmartPlaylists.evaluate(rule("preset_rediscover"), library, stats, now).map { it.id })
        assertEquals(setOf("a", "c"), SmartPlaylists.evaluate(rule("preset_never_played"), library, stats, now).map { it.id }.toSet())
        assertEquals(listOf("a"), SmartPlaylists.evaluate(rule("preset_recently_added"), library, stats, now).map { it.id })
        assertEquals(listOf("b"), SmartPlaylists.evaluate(rule("preset_obsessed"), library, stats, now).map { it.id })
        assertEquals(setOf("a", "c"), SmartPlaylists.evaluate(rule("preset_liked_unheard"), library, stats, now).map { it.id }.toSet())
        val custom = SmartRule(id = "x", name = "X", plays = PlayFilter.ANY, allowExplicit = false, sort = SmartSort.TITLE, limit = 2)
        assertEquals(listOf("a", "b"), SmartPlaylists.evaluate(custom, library, stats, now).map { it.id })
    }

    @Test
    fun storeKeepsOnlyCustomRules() {
        val storage = InMemoryStorage()
        val store = SmartPlaylistStore(storage)
        store.save(SmartRule(id = "custom_1", name = "  "))
        assertEquals("Playlist intelligente", store.custom.value.single().name)
        store.save(SmartRule(id = "custom_1", name = "Rap"))
        assertEquals("Rap", SmartPlaylistStore(storage).rule("custom_1")?.name)
        assertEquals(6, store.all().size)
        store.delete("custom_1")
        assertEquals(5, SmartPlaylistStore(storage).all().size)
    }
}
