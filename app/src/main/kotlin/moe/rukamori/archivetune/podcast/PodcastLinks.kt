/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.podcast

import android.net.Uri

/** Page of a show. Encoded twice: the page decodes its argument once more than the navigation does. */
fun podcastRoute(showId: String): String = "podcast/${Uri.encode(Uri.encode(showId))}"

/** Page of what a song belongs to: the show for an episode, else the album. */
fun albumRoute(albumId: String): String =
    if (albumId.isPodcastFeedId()) podcastRoute(albumId) else "album/$albumId"

/** What sharing a song sends: the audio file for an episode (its page on OHdio), else its YouTube Music page. */
fun songLink(mediaId: String): String =
    if (mediaId.isPodcastMediaId()) podcastAudioUrl(mediaId).let { if (Ohdio.isPage(it)) Ohdio.publicPage(it) else it } else "https://music.youtube.com/watch?v=$mediaId"
