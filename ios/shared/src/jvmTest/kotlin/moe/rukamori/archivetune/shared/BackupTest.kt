/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.shared.backup.Backup
import moe.rukamori.archivetune.shared.backup.BackupException
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.LibraryStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class BackupTest {
    @Test
    fun roundTripsKnownKeysOnly() {
        val source = InMemoryStorage()
        source.set(LibraryStore.KEY, "{\"likedSongs\":[]}")
        source.set("openmusix.youtube.cookie", "secret")
        val file = Backup.export(source, 42L)
        val target = InMemoryStorage()
        assertEquals(1, Backup.restore(target, file))
        assertEquals("{\"likedSongs\":[]}", target.get(LibraryStore.KEY))
        assertNull(target.get("openmusix.youtube.cookie"))
    }

    @Test
    fun rejectsOtherFiles() {
        assertFailsWith<BackupException> { Backup.restore(InMemoryStorage(), "not json") }
        assertFailsWith<BackupException> { Backup.restore(InMemoryStorage(), "{\"app\":\"ArchiveTune\",\"entries\":{}}") }
        assertFailsWith<BackupException> { Backup.restore(InMemoryStorage(), "{\"app\":\"OpenMusix-iOS\",\"format\":9}") }
    }
}
