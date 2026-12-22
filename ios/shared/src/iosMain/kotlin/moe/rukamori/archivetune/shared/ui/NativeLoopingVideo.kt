/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import platform.UIKit.UIView

interface VideoViewFactory {
    fun create(url: String): UIView

    fun setPlaying(
        view: UIView,
        playing: Boolean,
    )

    fun release(view: UIView)
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun NativeLoopingVideo(
    factory: VideoViewFactory,
    url: String,
    playing: Boolean,
    modifier: Modifier,
) {
    key(url) {
        UIKitView(
            factory = { factory.create(url) },
            modifier = modifier,
            update = { view -> factory.setPlaying(view, playing) },
            onRelease = factory::release,
            properties = UIKitInteropProperties(isInteractive = false, isNativeAccessibilityEnabled = false),
        )
    }
}
