/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.alarm

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.getSystemService
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.playback.MusicService
import timber.log.Timber
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

data class AlarmRingState(
    val alarm: MusicAlarm,
    val startedAt: Long,
    val test: Boolean,
    val title: String? = null,
    val artist: String? = null,
    val artworkUrl: String? = null,
    val backupTone: Boolean = false,
    val loading: Boolean = true,
) {
    val canSnooze: Boolean
        get() = alarm.snoozeMin > 0 && (alarm.maxSnoozes == 0 || alarm.snoozeCount < alarm.maxSnoozes)
}

class AlarmRingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var musicService: MusicService? = null
    private var bound = false
    private var wakeLock: PowerManager.WakeLock? = null
    private var tonePlayer: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ringJob: Job? = null
    private var originalMediaVolume: Int? = null
    private var originalPlayerVolume: Float? = null
    private var originalRepeatMode: Int? = null
    private var playerVolumeTarget = 1f
    private var musicStarted = false
    private var finishing = false

    private val connection =
        object : ServiceConnection {
            override fun onServiceConnected(
                name: ComponentName?,
                binder: IBinder?,
            ) {
                val service = (binder as? MusicService.MusicBinder)?.service ?: return
                musicService = service
                onMusicServiceReady(service)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                musicService = null
            }
        }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        when (intent?.action) {
            ACTION_RING -> {
                val id = intent.getIntExtra(MusicAlarmScheduler.EXTRA_ALARM_ID, -1)
                val test = intent.getBooleanExtra(EXTRA_TEST, false)
                val alarm = MusicAlarmStore.get(this, id)
                if (alarm == null) {
                    startInForeground(null)
                    stopEverything()
                    return START_NOT_STICKY
                }
                startRinging(alarm, test)
            }

            ACTION_SNOOZE -> {
                startInForeground(state.value?.alarm)
                snooze()
            }

            ACTION_DISMISS -> {
                startInForeground(state.value?.alarm)
                dismiss()
            }

            else -> {
                startInForeground(state.value?.alarm)
                if (state.value == null) stopEverything()
            }
        }
        return START_NOT_STICKY
    }

    private fun startRinging(
        alarm: MusicAlarm,
        test: Boolean,
    ) {
        if (state.value != null) finishCurrent(stopMusic = false, scheduleFinish = true)
        finishing = false
        musicStarted = false
        startInForeground(alarm)
        acquireWakeLock(alarm)
        if (!test) prepareNextOccurrence(alarm)
        mutableState.value = AlarmRingState(alarm = alarm, startedAt = System.currentTimeMillis(), test = test)
        updateNotification()
        openRingScreen()
        applySystemVolume(alarm)
        if (alarm.vibrate) startVibration()
        bindMusicService()
        ringJob?.cancel()
        ringJob =
            scope.launch {
                watchRinging(alarm)
            }
    }

    private fun prepareNextOccurrence(alarm: MusicAlarm) {
        val updated =
            MusicAlarmStore.update(this, alarm.id) {
                if (it.repeats) it.copy(snoozedUntil = 0L) else it.copy(snoozedUntil = 0L, enabled = false)
            }
        if (updated != null) MusicAlarmScheduler.schedule(this, updated)
        MusicAlarmNotifications.cancelSnoozed(this, alarm.id)
    }

    private fun bindMusicService() {
        if (bound) {
            musicService?.let(::onMusicServiceReady)
            return
        }
        bound =
            runCatching {
                bindService(Intent(this, MusicService::class.java), connection, Context.BIND_AUTO_CREATE)
            }.getOrDefault(false)
        if (!bound) Timber.tag(TAG).w("MusicService could not be bound")
    }

    private fun onMusicServiceReady(service: MusicService) {
        val ring = state.value ?: return
        if (ring.loading.not() && musicStarted) return
        val alarm = ring.alarm
        if (originalPlayerVolume == null) originalPlayerVolume = service.playerVolume.value
        playerVolumeTarget = (originalPlayerVolume ?: 1f).coerceIn(0.05f, 1f)
        MusicAlarmStore.saveVolumes(this, originalMediaVolume ?: -1, playerVolumeTarget)
        if (alarm.fadeInSec > 0) service.playerVolume.value = FADE_START_VOLUME
        scope.launch {
            val plan = withContext(Dispatchers.IO) { AlarmQueueResolver(this@AlarmRingService).resolve(alarm) }
            if (state.value?.alarm?.id != alarm.id) return@launch
            when {
                plan.resumeLast ->
                    service.resumeForAlarm { resumed ->
                        if (!resumed) startBackupToneIfAllowed()
                    }

                plan.queue != null -> {
                    plan.repeatMode?.let { mode ->
                        if (originalRepeatMode == null) originalRepeatMode = service.player.repeatMode
                        service.player.repeatMode = mode
                    }
                    service.playQueue(plan.queue)
                }

                else -> startBackupToneIfAllowed()
            }
            mutableState.value = state.value?.copy(loading = false)
            updateNotification()
        }
    }

    private suspend fun watchRinging(alarm: MusicAlarm) {
        val startedAt = System.currentTimeMillis()
        var seeked = alarm.startOffsetSec <= 0
        var announced = !alarm.announceTime
        val autoStopAt = if (alarm.autoStopMin > 0) startedAt + alarm.autoStopMin * 60_000L else Long.MAX_VALUE
        while (scope.isActive && state.value?.alarm?.id == alarm.id) {
            val now = System.currentTimeMillis()
            val service = musicService
            val player = service?.player
            if (player != null && player.isPlaying) {
                if (!musicStarted) {
                    musicStarted = true
                    stopBackupTone()
                }
                if (!seeked) {
                    seeked = true
                    val duration = player.duration
                    if (player.isCurrentMediaItemLive.not() && duration > 0 && duration > alarm.startOffsetSec * 1000L + 5_000L &&
                        player.currentPosition < alarm.startOffsetSec * 1000L
                    ) {
                        player.seekTo(alarm.startOffsetSec * 1000L)
                    }
                }
            }
            if (service != null) {
                val metadata = service.currentMediaMetadata.value
                val current = state.value
                if (current != null && metadata != null && (current.title != metadata.title || current.artworkUrl != metadata.thumbnailUrl)) {
                    mutableState.value =
                        current.copy(
                            title = metadata.title,
                            artist = metadata.artists.joinToString { it.name },
                            artworkUrl = metadata.thumbnailUrl,
                        )
                    updateNotification()
                }
                applyFade(service, alarm, now - startedAt)
            }
            if (!musicStarted && tonePlayer == null && now - startedAt > MUSIC_START_TIMEOUT_MS) {
                startBackupToneIfAllowed()
            }
            if (!announced && (musicStarted || tonePlayer != null || now - startedAt > ANNOUNCE_DELAY_MS)) {
                announced = true
                announceTime(alarm)
            }
            if (now >= autoStopAt) {
                val ring = state.value
                if (alarm.timeoutAction == AlarmTimeoutAction.SNOOZE && ring?.canSnooze == true) snooze() else dismiss(forceStop = true)
                return
            }
            delay(TICK_MS)
        }
    }

    private fun applyFade(
        service: MusicService,
        alarm: MusicAlarm,
        elapsed: Long,
    ) {
        if (alarm.fadeInSec <= 0 || finishing) return
        val fadeMs = alarm.fadeInSec * 1000L
        val progress = (elapsed.toFloat() / fadeMs).coerceIn(0f, 1f)
        val target = FADE_START_VOLUME + (playerVolumeTarget - FADE_START_VOLUME) * progress * progress
        if (kotlin.math.abs(service.playerVolume.value - target) > 0.004f) service.playerVolume.value = target
        tonePlayer?.let { tone ->
            val toneVolume = (0.15f + 0.85f * progress).coerceIn(0f, 1f)
            runCatching { tone.setVolume(toneVolume, toneVolume) }
        }
    }

    private fun applySystemVolume(alarm: MusicAlarm) {
        if (alarm.volumePercent <= 0) return
        val audio = getSystemService<AudioManager>() ?: return
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (originalMediaVolume == null) originalMediaVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val index = ceil(max * alarm.volumePercent / 100.0).toInt().coerceIn(1, max)
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0) }
            .onFailure { Timber.tag(TAG).w(it, "Media volume not changed") }
    }

    private fun restoreSystemVolume() {
        val original = originalMediaVolume ?: return
        originalMediaVolume = null
        val alarm = state.value?.alarm
        if (alarm != null && !alarm.restoreVolume) return
        runCatching { getSystemService<AudioManager>()?.setStreamVolume(AudioManager.STREAM_MUSIC, original, 0) }
    }

    private fun restorePlayerState() {
        val service = musicService ?: return
        originalPlayerVolume?.let { service.playerVolume.value = it }
        originalPlayerVolume = null
        originalRepeatMode?.let { service.player.repeatMode = it }
        originalRepeatMode = null
        MusicAlarmStore.clearSavedVolumes(this)
    }

    private fun startBackupToneIfAllowed() {
        val alarm = state.value?.alarm ?: return
        if (!alarm.backupTone || tonePlayer != null || musicStarted) return
        val uri =
            RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: return
        tonePlayer =
            runCatching {
                MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes
                            .Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    setDataSource(this@AlarmRingService, uri)
                    isLooping = true
                    setVolume(0.3f, 0.3f)
                    prepare()
                    start()
                }
            }.onFailure { Timber.tag(TAG).e(it, "Backup tone failed") }
                .getOrNull()
        if (tonePlayer != null) {
            mutableState.value = state.value?.copy(backupTone = true, loading = false)
            updateNotification()
        }
    }

    private fun stopBackupTone() {
        tonePlayer?.let { player ->
            runCatching { player.stop() }
            runCatching { player.release() }
        }
        tonePlayer = null
        if (state.value?.backupTone == true) mutableState.value = state.value?.copy(backupTone = false)
    }

    private fun announceTime(alarm: MusicAlarm) {
        val time = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date())
        val text =
            buildString {
                append(getString(R.string.alarm_tts_time, time))
                if (alarm.label.isNotBlank()) {
                    append(". ")
                    append(alarm.label)
                }
            }
        runCatching {
            tts?.shutdown()
            var engine: TextToSpeech? = null
            engine =
                TextToSpeech(this) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        engine?.language = Locale.getDefault()
                        engine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "openmusix-alarm-${alarm.id}")
                    }
                }
            tts = engine
        }.onFailure { Timber.tag(TAG).w(it, "Time announcement failed") }
    }

    private fun startVibration() {
        val vibrator =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService<VibratorManager>()?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService<Vibrator>()
            } ?: return
        val pattern = longArrayOf(0, 600, 800, 600, 1600)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                vibrator.vibrate(
                    VibrationEffect.createWaveform(pattern, 1),
                    android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_ALARM),
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(
                    VibrationEffect.createWaveform(pattern, 1),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
                )
            }
        }
    }

    private fun stopVibration() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService<VibratorManager>()?.defaultVibrator?.cancel()
            } else {
                @Suppress("DEPRECATION")
                getSystemService<Vibrator>()?.cancel()
            }
        }
    }

    private fun snooze() {
        val ring = state.value ?: return stopEverything()
        if (!ring.canSnooze) return dismiss()
        val minutes = ring.alarm.snoozeMin
        musicService?.player?.pause()
        if (!ring.test) {
            MusicAlarmScheduler.snooze(this, ring.alarm.id, minutes)
            MusicAlarmNotifications.showSnoozed(this, ring.alarm, System.currentTimeMillis() + minutes * 60_000L)
        }
        finishCurrent(stopMusic = false, scheduleFinish = false)
        stopEverything()
    }

    private fun dismiss(forceStop: Boolean = false) {
        val ring = state.value ?: return stopEverything()
        val stopMusic = forceStop || ring.alarm.dismissMode == AlarmDismissMode.STOP_MUSIC || !musicStarted
        finishCurrent(stopMusic = stopMusic, scheduleFinish = !ring.test)
        stopEverything()
    }

    private fun finishCurrent(
        stopMusic: Boolean,
        scheduleFinish: Boolean,
    ) {
        val ring = state.value ?: return
        finishing = true
        ringJob?.cancel()
        ringJob = null
        stopBackupTone()
        stopVibration()
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        if (stopMusic) musicService?.player?.pause()
        restorePlayerState()
        if (stopMusic || musicService?.player?.isPlaying != true) restoreSystemVolume() else originalMediaVolume = null
        if (scheduleFinish) MusicAlarmScheduler.finishRing(this, ring.alarm.id)
        mutableState.value = null
    }

    private fun stopEverything() {
        if (bound) {
            runCatching { unbindService(connection) }
            bound = false
        }
        musicService = null
        wakeLock?.let { lock -> if (lock.isHeld) runCatching { lock.release() } }
        wakeLock = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun acquireWakeLock(alarm: MusicAlarm) {
        if (wakeLock?.isHeld == true) return
        val minutes = if (alarm.autoStopMin > 0) alarm.autoStopMin + 2 else 60
        wakeLock =
            getSystemService<PowerManager>()
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OpenMusix:MusicAlarm")
                ?.apply {
                    setReferenceCounted(false)
                    acquire(minutes * 60_000L)
                }
    }

    private fun openRingScreen() {
        runCatching { startActivity(AlarmRingActivity.intent(this)) }
    }

    private fun startInForeground(alarm: MusicAlarm?) {
        MusicAlarmNotifications.ensureChannels(this)
        val notification = buildRingNotification(alarm)
        runCatching {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0,
            )
        }.onFailure { Timber.tag(TAG).e(it, "startForeground failed") }
    }

    private fun updateNotification() {
        val alarm = state.value?.alarm ?: return
        runCatching {
            getSystemService<NotificationManager>()?.notify(NOTIFICATION_ID, buildRingNotification(alarm))
        }
    }

    private fun buildRingNotification(alarm: MusicAlarm?): Notification {
        val ring = state.value
        val fullScreen =
            PendingIntent.getActivity(
                this,
                REQUEST_OPEN,
                AlarmRingActivity.intent(this),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val time =
            alarm?.let { String.format(Locale.getDefault(), "%02d:%02d", it.hour, it.minute) }.orEmpty()
        val title = alarm?.label?.takeIf { it.isNotBlank() } ?: getString(R.string.alarm_ringing_title)
        val text =
            when {
                ring?.backupTone == true -> getString(R.string.alarm_backup_tone_playing)
                ring?.title != null -> listOfNotNull(ring.title, ring.artist?.takeIf { it.isNotBlank() }).joinToString(" · ")
                else -> alarm?.source?.title?.takeIf { it.isNotBlank() } ?: getString(R.string.alarm_loading_music)
            }
        val builder =
            NotificationCompat
                .Builder(this, MusicAlarmNotifications.CHANNEL_RINGING)
                .setSmallIcon(R.drawable.alarm)
                .setContentTitle(if (time.isNotEmpty()) "$time · $title" else title)
                .setContentText(text)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(fullScreen)
                .setFullScreenIntent(fullScreen, true)
        if (ring?.canSnooze == true) {
            builder.addAction(R.drawable.snooze, getString(R.string.alarm_action_snooze_minutes, ring.alarm.snoozeMin), actionIntent(ACTION_SNOOZE))
        }
        if (alarm == null || alarm.challenge == AlarmChallenge.NONE) {
            builder.addAction(R.drawable.alarm_off, getString(R.string.alarm_action_stop), actionIntent(ACTION_DISMISS))
        }
        return builder.build()
    }

    private fun actionIntent(action: String): PendingIntent =
        PendingIntent.getService(
            this,
            action.hashCode(),
            Intent(this, AlarmRingService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    override fun onDestroy() {
        if (state.value != null) finishCurrent(stopMusic = true, scheduleFinish = state.value?.test == false)
        stopBackupTone()
        stopVibration()
        if (bound) runCatching { unbindService(connection) }
        bound = false
        wakeLock?.let { lock -> if (lock.isHeld) runCatching { lock.release() } }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "MusicAlarm"
        const val ACTION_RING = "moe.rukamori.archivetune.alarm.RING"
        const val ACTION_SNOOZE = "moe.rukamori.archivetune.alarm.SNOOZE"
        const val ACTION_DISMISS = "moe.rukamori.archivetune.alarm.DISMISS"
        const val EXTRA_TEST = "moe.rukamori.archivetune.alarm.TEST"
        private const val NOTIFICATION_ID = 7_701
        private const val REQUEST_OPEN = 7_702
        private const val TICK_MS = 250L
        private const val MUSIC_START_TIMEOUT_MS = 30_000L
        private const val ANNOUNCE_DELAY_MS = 6_000L
        private const val FADE_START_VOLUME = 0.04f

        private val mutableState = MutableStateFlow<AlarmRingState?>(null)
        val state: StateFlow<AlarmRingState?> = mutableState.asStateFlow()

        fun ringIntent(
            context: Context,
            id: Int,
            test: Boolean = false,
        ): Intent =
            Intent(context, AlarmRingService::class.java)
                .setAction(ACTION_RING)
                .putExtra(MusicAlarmScheduler.EXTRA_ALARM_ID, id)
                .putExtra(EXTRA_TEST, test)

        fun command(
            context: Context,
            action: String,
        ) {
            runCatching {
                context.startService(Intent(context, AlarmRingService::class.java).setAction(action))
            }
        }
    }
}
