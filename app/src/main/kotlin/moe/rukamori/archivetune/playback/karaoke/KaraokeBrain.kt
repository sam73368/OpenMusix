/*
 * OpenMusix (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.playback.karaoke

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.os.Process
import android.os.SystemClock
import timber.log.Timber
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * One stretch of audio with its native engine. The playback thread writes and reads; the brain's
 * thread analyzes. Whoever lets go last frees the native side.
 */
internal class KaraokeSession(
    val handle: Long,
    val sampleRate: Int,
) {
    private val holders = AtomicInteger(1)

    /** Seconds of this stretch already handed to the output. */
    @Volatile
    var playhead: Double = 0.0

    fun retain(): Boolean {
        while (true) {
            val count = holders.get()
            if (count == 0) return false
            if (holders.compareAndSet(count, count + 1)) return true
        }
    }

    fun release() {
        if (holders.decrementAndGet() == 0) KaraokeNative.nativeDestroy(handle)
    }
}

/** Runs the networks ahead of the music, on one thread, for every open [KaraokeSession]. */
internal object KaraokeBrain {
    /** Audio the sink takes ahead of what is heard. */
    const val LOOKAHEAD_SECONDS = 20.0

    /** Longest head start of a job: with more, its audio would never be there. */
    private const val MAX_LEAD_SECONDS = 8.5

    private const val TAG = "Karaoke"
    private const val IDLE_WAIT_MS = 40L
    private const val UNLOAD_AFTER_MS = 20_000L

    /** A job may take this share of the audio it covers before the model is judged too slow. */
    private const val MAX_LOAD = 0.8
    private const val SLOW_JOBS_LIMIT = 3

    private val lock = Object()
    private val sessions = ArrayList<KaraokeSession>()
    private var worker: Thread? = null

    private val networks = HashMap<KaraokeModel, Network>()
    private val failed: MutableSet<KaraokeModel> = ConcurrentHashMap.newKeySet()
    private val slowJobs = HashMap<KaraokeModel, Int>()
    private val lastJobSeconds = HashMap<KaraokeModel, Double>()

    fun open(session: KaraokeSession) {
        synchronized(lock) {
            sessions += session
            if (worker == null) {
                worker = Thread(::work, "karaoke-ai").also { it.start() }
            }
            lock.notifyAll()
        }
    }

    fun close(session: KaraokeSession) {
        synchronized(lock) { sessions -= session }
        session.release()
    }

    /** New audio arrived: there may be a job to do. */
    fun wake() {
        synchronized(lock) { lock.notifyAll() }
    }

    /** True when a model is there to answer, so waiting a moment for it after a seek is worth it. */
    fun canAnswer(): Boolean = models().isNotEmpty()

    private fun models(): List<KaraokeModel> =
        KaraokeModels.wanted(KaraokeMode.quality).filter {
            KaraokeModels.isReady(it) && !KaraokeModels.isTooSlow(it) && it !in failed
        }

    private fun work() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT)
        var idleSince = SystemClock.elapsedRealtime()
        while (true) {
            val open =
                synchronized(lock) {
                    sessions.filter { it.retain() }
                }
            var worked = false
            try {
                for (session in open) {
                    if (runJob(session)) {
                        worked = true
                        break
                    }
                }
            } catch (e: Throwable) {
                // OutOfMemoryError included: karaoke then goes on with the filter alone.
                Timber.tag(TAG).w(e, "Voice removal job failed")
            } finally {
                open.forEach { it.release() }
            }
            val now = SystemClock.elapsedRealtime()
            if (open.isNotEmpty()) idleSince = now
            if (worked) continue
            synchronized(lock) {
                if (sessions.isEmpty() && now - idleSince >= UNLOAD_AFTER_MS) {
                    networks.values.forEach { it.close() }
                    networks.clear()
                    failed.clear()
                    worker = null
                    return
                }
                lock.wait(if (sessions.isEmpty()) 1_000L else IDLE_WAIT_MS)
            }
        }
    }

    private fun runJob(session: KaraokeSession): Boolean {
        val models = models()
        if (models.isEmpty()) return false
        val playhead = session.playhead
        val covered = KaraokeNative.nativeCoveredUntil(session.handle, playhead)
        val best = models.first()
        // The small model fills the hole left by a seek, the large one then takes over ahead of it.
        val model = if (best == KaraokeModel.HIGH && covered < playhead + 0.5) models.last() else best
        val lead = if (playhead == 0.0) 0.0 else leadOf(model)
        if (runJob(session, model, playhead + lead, playhead)) return true
        return model != best && runJob(session, best, playhead + leadOf(best), playhead)
    }

    private fun leadOf(model: KaraokeModel): Double = ((lastJobSeconds[model] ?: 0.0) * 1.2).coerceAtMost(MAX_LEAD_SECONDS)

    private fun runJob(
        session: KaraokeSession,
        model: KaraokeModel,
        from: Double,
        playhead: Double,
    ): Boolean {
        val network =
            networks[model] ?: try {
                check(KaraokeModels.hasRoomFor(model)) { "Not enough free memory for $model" }
                Network(model).also { networks[model] = it }
            } catch (e: Throwable) {
                failed += model
                throw e
            }
        if (!KaraokeNative.nativeNext(session.handle, model.nativeId, from, playhead, network.input)) return false
        val start = SystemClock.elapsedRealtimeNanos()
        try {
            network.run()
        } catch (e: Throwable) {
            networks.remove(model)?.close()
            failed += model
            throw e
        }
        KaraokeNative.nativeFinish(session.handle, network.outputs[0], network.outputs.getOrNull(1))
        val seconds = (SystemClock.elapsedRealtimeNanos() - start) / 1e9
        if (lastJobSeconds.put(model, seconds) == null) Timber.tag(TAG).i("%s: first job took %.1f s", model, seconds)
        judge(model, seconds)
        return true
    }

    private fun judge(
        model: KaraokeModel,
        seconds: Double,
    ) {
        val budget = KaraokeNative.nativeStepSeconds(model.nativeId) * MAX_LOAD
        if (seconds <= budget) {
            slowJobs[model] = 0
            return
        }
        val count = (slowJobs[model] ?: 0) + 1
        slowJobs[model] = count
        Timber.tag(TAG).i("%s took %.1f s for %.1f s of audio", model, seconds, budget / MAX_LOAD)
        if (count >= SLOW_JOBS_LIMIT) {
            KaraokeModels.markTooSlow(model)
            networks.remove(model)?.close()
        }
    }

    /** ONNX Runtime sessions of a model with reusable input and output memory. */
    private class Network(model: KaraokeModel) : AutoCloseable {
        private val environment = OrtEnvironment.getEnvironment()
        private val shape =
            if (model == KaraokeModel.HIGH) longArrayOf(1, 4, 2048, 256) else longArrayOf(2, 1, 512, 1024)
        private val floats = KaraokeNative.nativeModelFloats(model.nativeId)

        val input: ByteBuffer = directFloats()
        val outputs: List<ByteBuffer> = model.files.map { directFloats() }

        private val sessions: List<OrtSession> =
            OrtSession.SessionOptions().use { options ->
                val cores = Runtime.getRuntime().availableProcessors()
                options.setIntraOpNumThreads(if (model == KaraokeModel.HIGH) 4 else (cores / 2).coerceIn(1, 3))
                options.setInterOpNumThreads(1)
                // The arena would keep the peak (hundreds of MB) between two jobs.
                options.setCPUArenaAllocator(false)
                options.setMemoryPatternOptimization(false)
                options.addConfigEntry("session.intra_op.allow_spinning", "0")
                model.files.map { environment.createSession(KaraokeModels.file(it).path, options) }
            }

        fun run() {
            tensor(input).use { x ->
                sessions.forEachIndexed { index, session ->
                    tensor(outputs[index]).use { y ->
                        session
                            .run(
                                mapOf(session.inputNames.first() to x),
                                mapOf(session.outputNames.first() to y),
                            ).close()
                    }
                }
            }
        }

        override fun close() {
            sessions.forEach { runCatching { it.close() } }
        }

        private fun tensor(buffer: ByteBuffer): OnnxTensor {
            val view = buffer.duplicate().order(ByteOrder.nativeOrder())
            view.clear()
            return OnnxTensor.createTensor(environment, view.asFloatBuffer(), shape)
        }

        private fun directFloats(): ByteBuffer = ByteBuffer.allocateDirect(floats * 4).order(ByteOrder.nativeOrder())
    }
}
