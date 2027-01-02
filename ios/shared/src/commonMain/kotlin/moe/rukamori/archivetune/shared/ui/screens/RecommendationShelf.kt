/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.recommendation.RecFeedbackKind
import moe.rukamori.archivetune.shared.recommendation.RecommendedSong
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.LocalSongMenu
import moe.rukamori.archivetune.shared.ui.LocalSongMenuWith
import moe.rukamori.archivetune.shared.ui.SongMenuAction

/** A long press tells the phone what to suggest more, or less. */
@Composable
internal fun RecommendationShelf(
    title: String,
    songs: List<RecommendedSong>,
    currentId: String?,
    player: PlayerController,
) {
    val library = LocalLibrary.current
    val openMenu = LocalSongMenuWith.current
    val items = songs.map { it.song }
    CompositionLocalProvider(
        LocalSongMenu provides { song ->
            val chosen = songs.firstOrNull { it.song.id == song.id }
            openMenu?.invoke(
                song,
                listOfNotNull(
                    SongMenuAction(AppIcons.AutoAwesome, "Plus de titres comme celui-ci") { library.addRecommendationFeedback(RecFeedbackKind.MORE_LIKE, song.id, chosen?.artistId) },
                    SongMenuAction(AppIcons.Close, "Pas pour moi") { library.addRecommendationFeedback(RecFeedbackKind.DISLIKE, song.id) },
                    SongMenuAction(AppIcons.Close, "Ignorer la suggestion") { library.addRecommendationFeedback(RecFeedbackKind.DISMISS, song.id) },
                    chosen?.artistId?.let { artist ->
                        SongMenuAction(AppIcons.Person, "Ne plus suggérer cet artiste") { library.addRecommendationFeedback(RecFeedbackKind.EXCLUDE_ARTIST, artistId = artist) }
                    },
                ),
                chosen?.reason,
            )
        },
    ) {
        HomeShelf(title, items, currentId) { item -> player.playQueue(items, items.indexOfFirst { it.id == item.id }.coerceAtLeast(0), title = title) }
    }
}
