/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.db.MusicDatabase
import moe.rukamori.archivetune.db.entities.LyricsEntity
import moe.rukamori.archivetune.models.MediaMetadata
import kotlin.coroutines.cancellation.CancellationException

/** Looks for the lyrics of [mediaMetadata] online when none are stored yet, and stores them. */
internal suspend fun fetchMissingLyrics(
    database: MusicDatabase,
    lyricsHelper: LyricsHelper,
    mediaMetadata: MediaMetadata,
) {
    try {
        withContext(Dispatchers.IO) {
            val existing = database.lyrics(mediaMetadata.id).first()
            val hasLyrics = existing != null && existing.lyrics != LyricsEntity.LYRICS_NOT_FOUND
            if (existing != null && hasLyrics &&
                (existing.providerName.isNotBlank() || existing.source != LyricsEntity.Source.REMOTE.value)
            ) {
                return@withContext
            }
            val found = lyricsHelper.getLyricsWithProvider(mediaMetadata)
            database.query {
                if (hasLyrics) {
                    if (found.providerName.isNotBlank() && found.lyrics == existing?.lyrics) {
                        backfillLyricsProviderName(id = mediaMetadata.id, providerName = found.providerName)
                    }
                } else {
                    replaceLyricsIfAbsentOrNotFound(
                        id = mediaMetadata.id,
                        lyrics = found.lyrics,
                        providerName = found.providerName,
                    )
                }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
    }
}
