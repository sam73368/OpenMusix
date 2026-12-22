/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readBytes
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.dataWithContentsOfFile

@OptIn(ExperimentalForeignApi::class)
fun bundledFontFamily(name: String): FontFamily? {
    val path = NSBundle.mainBundle.pathForResource(name, "ttf") ?: return null
    val data = NSData.dataWithContentsOfFile(path) ?: return null
    val bytes = data.bytes?.readBytes(data.length.toInt()) ?: return null
    return FontFamily(Font(name, bytes))
}
