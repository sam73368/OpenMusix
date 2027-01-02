/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui

import androidx.compose.ui.graphics.ImageBitmap

object ImageSharing {
    var share: ((ImageBitmap, String) -> Unit)? = null
    var decode: ((ByteArray) -> ImageBitmap?)? = null
}
