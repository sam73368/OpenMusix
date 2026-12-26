/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.playback

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioTrack
import android.media.MediaRouter
import timber.log.Timber
import java.lang.ref.WeakReference

/**
 * Keeps the sound off the car's Bluetooth during Android Auto. The Cast SDK registers a system [MediaRouter]
 * in this app with the Bluetooth route selected, and Android selects it again at every start. A car that is
 * connected both ways then sees its Bluetooth source start, pauses it and takes the sound from Android Auto.
 * With the default route selected instead, Android turns Bluetooth audio off while this app plays.
 *
 * Main thread only, except [onTrackCreated].
 */
internal class CarAudioRoute(
    context: Context,
) {
    private val router = context.getSystemService(Context.MEDIA_ROUTER_SERVICE) as? MediaRouter
    private var leftBluetooth = false
    private var phoneSpeakerSeen = false

    fun onPlay() {
        if (!CarPauseGuard.projecting || phoneSpeakerSeen) return
        val router = router ?: return
        runCatching {
            val selected = router.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO)
            if (selected != router.defaultRoute && !selected.isBluetooth()) return
            router.selectRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO, router.defaultRoute)
            leftBluetooth = true
        }.onFailure { Timber.tag(TAG).w(it, "car route: cannot leave Bluetooth") }
    }

    /** The sound must never end up on the phone's speaker: gives Bluetooth back until the next drive. */
    fun check() {
        val output = routedOutput()
        Timber.tag(TAG).i("car route: output=%s leftBluetooth=%s", output, leftBluetooth)
        if (leftBluetooth && output == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
            Timber.tag(TAG).w("car route: phone speaker, back to Bluetooth")
            phoneSpeakerSeen = true
            giveBluetoothBack()
        }
    }

    fun onProjectionEnded() {
        phoneSpeakerSeen = false
        giveBluetoothBack()
    }

    private fun giveBluetoothBack() {
        if (!leftBluetooth) return
        leftBluetooth = false
        val router = router ?: return
        runCatching {
            (0 until router.routeCount)
                .map(router::getRouteAt)
                .firstOrNull { it.isBluetooth() }
                ?.let { router.selectRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO, it) }
        }.onFailure { Timber.tag(TAG).w(it, "car route: cannot give Bluetooth back") }
    }

    private fun MediaRouter.RouteInfo.isBluetooth(): Boolean =
        deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_BLUETOOTH

    companion object {
        private const val TAG = "PlayPause"
        const val CHECK_DELAY_MS = 3_000L

        @Volatile
        private var lastTrack = WeakReference<AudioTrack>(null)

        fun onTrackCreated(track: AudioTrack) {
            lastTrack = WeakReference(track)
        }

        /** The [AudioDeviceInfo] type the sound goes to (25 is Android Auto, 8 Bluetooth), null when unknown. */
        fun routedOutput(): Int? = runCatching { lastTrack.get()?.routedDevice?.type }.getOrNull()
    }
}
