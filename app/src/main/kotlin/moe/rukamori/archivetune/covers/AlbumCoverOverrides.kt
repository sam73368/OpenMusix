/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.covers

import android.content.Context
import android.content.SharedPreferences
import moe.rukamori.archivetune.App
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Album covers the person picked by hand ("Change album cover" in the album menu).
 *
 * The choice is kept apart from the database so that nothing that rewrites an album
 * (Plex library sync, YouTube Music refetch, library sync) can lose it: every writer
 * asks [coverFor] first and keeps the chosen cover. [originalFor] remembers what the
 * album showed before, so the choice can be undone.
 */
object AlbumCoverOverrides {
    private const val PREFS = "album_cover_overrides"
    private const val KEY_URL = "url"
    private const val KEY_ORIGINAL = "original"

    private data class Entry(
        val url: String,
        val original: String?,
    )

    @Volatile
    private var prefs: SharedPreferences? = null
    private val entries = ConcurrentHashMap<String, Entry>()

    private fun ensureLoaded(context: Context? = null): SharedPreferences? {
        prefs?.let { return it }
        synchronized(this) {
            prefs?.let { return it }
            val appContext =
                context?.applicationContext
                    ?: runCatching { App.instance }.getOrNull()
                    ?: return null
            val loaded = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            loaded.all.forEach { (albumId, raw) ->
                val json = (raw as? String)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return@forEach
                val url = json.optString(KEY_URL).takeIf { it.isNotBlank() } ?: return@forEach
                entries[albumId] = Entry(url, json.optString(KEY_ORIGINAL).takeIf { it.isNotBlank() })
            }
            prefs = loaded
            return loaded
        }
    }

    /** The cover the person chose for [albumId], or null to keep the source's own. */
    fun coverFor(albumId: String?): String? {
        if (albumId == null) return null
        ensureLoaded()
        return entries[albumId]?.url
    }

    fun hasOverride(albumId: String): Boolean = coverFor(albumId) != null

    fun originalFor(albumId: String): String? {
        ensureLoaded()
        return entries[albumId]?.original
    }

    fun set(
        context: Context,
        albumId: String,
        url: String,
        currentThumbnail: String?,
    ) {
        val store = ensureLoaded(context) ?: return
        // Keep the very first original when the cover is changed more than once.
        val original = entries[albumId]?.original ?: currentThumbnail
        entries[albumId] = Entry(url, original)
        store.edit()
            .putString(
                albumId,
                JSONObject().put(KEY_URL, url).apply { original?.let { put(KEY_ORIGINAL, it) } }.toString(),
            ).apply()
    }

    /** Forgets the chosen cover and returns the album's original one. */
    fun clear(
        context: Context,
        albumId: String,
    ): String? {
        val store = ensureLoaded(context) ?: return null
        val removed = entries.remove(albumId)
        store.edit().remove(albumId).apply()
        return removed?.original
    }
}
