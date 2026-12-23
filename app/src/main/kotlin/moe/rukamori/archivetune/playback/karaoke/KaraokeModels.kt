/*
 * OpenMusix (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.playback.karaoke

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.StatFs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.utils.LiteMode
import moe.rukamori.archivetune.utils.TvPerformance
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal class KaraokeModelFile(
    val name: String,
    val bytes: Long,
    val sha256: String,
    val urls: List<String>,
)

/**
 * The networks that remove the voice, downloaded the first time karaoke is used.
 *
 * FAST is Deezer's Spleeter (MIT); HIGH is "UVR-MDX-NET Karaoke 2" from Ultimate Vocal Remover, which
 * keeps the backing vocals. Both come as ONNX exports published by the sherpa-onnx project.
 */
enum class KaraokeModel(
    internal val nativeId: Int,
    internal val files: List<KaraokeModelFile>,
) {
    FAST(
        KaraokeNative.MODEL_FAST,
        listOf(
            KaraokeModelFile(
                name = "spleeter-vocals.onnx",
                bytes = 19_681_017,
                sha256 = "24cef84aedcd1fe87c0b743ef3370ad34dc1fabf6c9014d6128a75a538c7b668",
                urls =
                    listOf(
                        "https://huggingface.co/csukuangfj/sherpa-onnx-spleeter-2stems-fp16/resolve/main/vocals.fp16.onnx",
                    ),
            ),
            KaraokeModelFile(
                name = "spleeter-accompaniment.onnx",
                bytes = 19_681_024,
                sha256 = "d14cea55793cc531a5875f5f4da08207d1c5ab9292e8e0099a104eecb014fcc0",
                urls =
                    listOf(
                        "https://huggingface.co/csukuangfj/sherpa-onnx-spleeter-2stems-fp16/resolve/main/accompaniment.fp16.onnx",
                    ),
            ),
        ),
    ),
    HIGH(
        KaraokeNative.MODEL_HIGH,
        listOf(
            KaraokeModelFile(
                name = "uvr-karaoke-2.onnx",
                bytes = 52_787_030,
                sha256 = "c05b3b7a3ab73362c85511dd0386ad173f28570e23ce1d8d3f87391396a85c08",
                urls =
                    listOf(
                        "https://github.com/k2-fsa/sherpa-onnx/releases/download/source-separation-models/UVR_MDXNET_KARA_2.onnx",
                        "https://huggingface.co/k2-fsa/sherpa-onnx-models/resolve/main/source-separation-models/UVR_MDXNET_KARA_2.onnx",
                    ),
            ),
        ),
    ),
    ;

    val totalBytes: Long get() = files.sumOf { it.bytes }
}

sealed interface KaraokeModelState {
    data object Missing : KaraokeModelState

    data class Downloading(val progress: Float) : KaraokeModelState

    data object Ready : KaraokeModelState

    data object Failed : KaraokeModelState
}

object KaraokeModels {
    private const val PREFS = "karaoke_models"
    private const val TOO_SLOW = "too_slow_"
    private const val FREE_SPACE_MARGIN = 150L * 1024 * 1024

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client by lazy {
        OkHttpClient
            .Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private val states = KaraokeModel.entries.associateWith { MutableStateFlow<KaraokeModelState>(KaraokeModelState.Missing) }
    private val jobs = HashMap<KaraokeModel, Job>()

    @Volatile
    private var appContext: Context? = null

    fun state(model: KaraokeModel): StateFlow<KaraokeModelState> = states.getValue(model).asStateFlow()

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        KaraokeModel.entries.forEach { model ->
            // Files only get their final name once their checksum was verified.
            if (model.files.all { file(it).length() == it.bytes }) states.getValue(model).value = KaraokeModelState.Ready
        }
    }

    internal fun file(file: KaraokeModelFile): File = File(directory(), file.name)

    fun isReady(model: KaraokeModel): Boolean = states.getValue(model).value == KaraokeModelState.Ready

    /** The network answered slower than the music plays on this device. */
    internal fun markTooSlow(model: KaraokeModel) {
        prefs().edit().putBoolean(TOO_SLOW + model.name, true).apply()
    }

    fun isTooSlow(model: KaraokeModel): Boolean = prefs().getBoolean(TOO_SLOW + model.name, false)

    /** Gives a model another chance, for instance after the person picked it by hand. */
    fun forgetTooSlow() {
        prefs().edit().clear().apply()
    }

    fun suitsDevice(model: KaraokeModel): Boolean = model == KaraokeModel.FAST || highSuitsDevice

    /** HIGH needs about 850 MB while it runs, so it is kept for phones with 8 GB of memory. */
    private val highSuitsDevice: Boolean by lazy {
        !TvPerformance.isTelevision &&
            !LiteMode.isLite &&
            Build.SUPPORTED_64_BIT_ABIS.isNotEmpty() &&
            Runtime.getRuntime().availableProcessors() >= 8 &&
            memory().totalMem >= 6_800L * 1024 * 1024
    }

    internal fun hasRoomFor(model: KaraokeModel): Boolean {
        val memory = memory()
        return !memory.lowMemory && (model == KaraokeModel.FAST || memory.availMem >= 1_300L * 1024 * 1024)
    }

    private fun memory(): ActivityManager.MemoryInfo =
        ActivityManager.MemoryInfo().also {
            (checkNotNull(appContext).getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it)
        }

    /** Models to use for [quality], best first. HIGH always brings FAST, which answers right after a seek. */
    fun wanted(quality: KaraokeQuality): List<KaraokeModel> {
        val high =
            when (quality) {
                KaraokeQuality.AUTO -> suitsDevice(KaraokeModel.HIGH) && !isTooSlow(KaraokeModel.HIGH)
                KaraokeQuality.FAST -> false
                KaraokeQuality.HIGH -> suitsDevice(KaraokeModel.HIGH)
            }
        return if (high) listOf(KaraokeModel.HIGH, KaraokeModel.FAST) else listOf(KaraokeModel.FAST)
    }

    /**
     * Downloads what [quality] needs. On a metered connection AUTO only takes the small model; the
     * large one waits for Wi-Fi.
     */
    fun ensure(quality: KaraokeQuality) {
        val context = appContext ?: return
        val metered = (context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
        wanted(quality).asReversed().forEach { model ->
            if (model == KaraokeModel.HIGH && metered && quality == KaraokeQuality.AUTO) return@forEach
            download(model)
        }
    }

    fun download(model: KaraokeModel) {
        synchronized(jobs) {
            if (isReady(model) || jobs[model]?.isActive == true) return
            val state = states.getValue(model)
            state.value = KaraokeModelState.Downloading(0f)
            jobs[model] =
                scope.launch {
                    try {
                        fetch(model) { state.value = KaraokeModelState.Downloading(it) }
                        state.value = KaraokeModelState.Ready
                    } catch (e: CancellationException) {
                        state.value = KaraokeModelState.Missing
                        throw e
                    } catch (e: Exception) {
                        Timber.tag("Karaoke").w(e, "Model download failed: %s", model)
                        state.value = KaraokeModelState.Failed
                    }
                }
        }
    }

    fun delete(model: KaraokeModel) {
        synchronized(jobs) {
            jobs.remove(model)?.cancel()
            states.getValue(model).value = KaraokeModelState.Missing
        }
        scope.launch {
            model.files.forEach {
                file(it).delete()
                partial(it).delete()
            }
            prefs().edit().remove(TOO_SLOW + model.name).apply()
        }
    }

    private suspend fun fetch(
        model: KaraokeModel,
        onProgress: (Float) -> Unit,
    ) {
        val directory = directory()
        directory.mkdirs()
        val missing = model.files.filter { file(it).length() != it.bytes }
        val needed = missing.sumOf { it.bytes }
        if (StatFs(directory.path).availableBytes < needed + FREE_SPACE_MARGIN) throw IOException("Not enough free space")
        var finished = model.totalBytes - needed
        for (file in missing) {
            var failure: Exception? = null
            for (url in file.urls) {
                try {
                    fetchFile(file, url) { onProgress((finished + it).toFloat() / model.totalBytes) }
                    failure = null
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failure = e
                }
            }
            failure?.let { throw it }
            finished += file.bytes
        }
    }

    private suspend fun fetchFile(
        file: KaraokeModelFile,
        url: String,
        onBytes: (Long) -> Unit,
    ) {
        val partial = partial(file)
        val digest = MessageDigest.getInstance("SHA-256")
        val context = currentCoroutineContext()
        try {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.body ?: throw IOException("Empty answer")
                partial.outputStream().use { output ->
                    val input = body.byteStream()
                    val chunk = ByteArray(64 * 1024)
                    var total = 0L
                    var reported = 0L
                    while (true) {
                        context.ensureActive()
                        val read = input.read(chunk)
                        if (read < 0) break
                        total += read
                        if (total > file.bytes) throw IOException("Unexpected size")
                        digest.update(chunk, 0, read)
                        output.write(chunk, 0, read)
                        if (total - reported >= 256 * 1024) {
                            reported = total
                            onBytes(total)
                        }
                    }
                }
            }
            val sum = digest.digest().joinToString("") { "%02x".format(it) }
            if (sum != file.sha256) throw IOException("Checksum mismatch")
            if (!partial.renameTo(file(file))) throw IOException("Cannot store the model")
        } finally {
            partial.delete()
        }
    }

    private fun directory(): File = File(checkNotNull(appContext).filesDir, "karaoke")

    private fun partial(file: KaraokeModelFile): File = File(directory(), file.name + ".part")

    private fun prefs() = checkNotNull(appContext).getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
