/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image

class SkiaGif(
    bytes: ByteArray,
) : GifFrames {
    private val codec = Codec.makeFromData(Data.makeFromBytes(bytes))
    private val bitmap = Bitmap().apply { allocPixels(codec.imageInfo) }
    private var last = -1

    override val count: Int = codec.frameCount

    override fun durationMs(index: Int): Int = codec.getFrameInfo(index).duration

    override fun frame(index: Int): ImageBitmap {
        val required = codec.getFrameInfo(index).requiredFrame
        val chained = required in 0..last && last < index && runCatching { codec.readPixels(bitmap, index, last) }.isSuccess
        if (!chained) codec.readPixels(bitmap, index)
        last = index
        return Image.makeFromBitmap(bitmap).toComposeImageBitmap()
    }
}
