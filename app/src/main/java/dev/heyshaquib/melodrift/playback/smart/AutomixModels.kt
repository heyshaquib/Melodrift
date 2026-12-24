package dev.heyshaquib.melodrift.playback.smart

import android.content.Context
import android.util.Log
import dev.heyshaquib.melodrift.data.settings.AppSettings
import dev.heyshaquib.melodrift.playback.karaoke.KaraokeDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest

/**
 * Automix's two ONNX models and Karaoke's stem separator, unpacked from the
 * APK's bundled `assets/` into `filesDir` completely offline — zero network requests.
 */
object AutomixModels {

    class Model(val fileName: String, val bytes: Long, val sha256: String)

    val BEAT = Model(
        BeatTracker.MODEL_ASSET,
        23_138_816,
        "7801f9c1adfd5ff193f37ececa3320bf1fda1ddee2bf7de341cea4c25ffd0acd",
    )
    val VOCALS = Model(
        VocalTracker.MODEL_ASSET,
        9_054_206,
        "a2be987b55a29bc149d3a6ae99b08175d81f85ee292a8ea21f96c3a473bc94cb",
    )
    val STEMS = Model(
        "stems_scnet_q8.onnx",
        26_844_182,
        "2b7ea1b451dc18a4c51d25ffbd4e4b3d4570bd9a1798425ba421f05b29abede5",
    )
    private val AUTOMIX = listOf(BEAT, VOCALS)
    private val EVERY = AUTOMIX + STEMS

    private val stemsEngine: Boolean
        get() = KaraokeDevice.engine.value == KaraokeDevice.Engine.Stems

    /** What Karaoke runs on here: the stem model, or (vocals only) Automix's bundled vocal model. */
    private fun karaoke(): List<Model> = listOf(if (stemsEngine) STEMS else VOCALS)

    /** The models this phone has a use for: the stems only once Karaoke is on in Settings, and only where they run. */
    private fun wanted(): List<Model> =
        if (AppSettings.karaokeFeature.value && stemsEngine) EVERY else AUTOMIX

    val totalBytes: Long get() = wanted().sumOf { it.bytes }
    val missingBytes: Long get() = wanted().filterNot(::isPresent).sumOf { it.bytes }
    val presentBytes: Long get() = EVERY.filter(::isPresent).sumOf { it.bytes }

    sealed interface State {
        data object Ready : State
        data object Missing : State
        data class Unpacking(val fraction: Float) : State
        data object Failed : State
    }

    private val _state = MutableStateFlow<State>(State.Missing)
    val state: StateFlow<State> = _state.asStateFlow()

    private const val TAG = "AutomixModels"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val fileLock = Any()
    @Volatile private var appContext: Context? = null
    @Volatile private var filesDir: File? = null
    private var job: Job? = null

    fun install(context: Context) {
        synchronized(lock) {
            if (appContext != null) return
            val app = context.applicationContext ?: return
            appContext = app
            filesDir = app.filesDir
        }
        settle()
        scope.launch {
            AppSettings.smartFadeEnabled.collect { on ->
                if (on) unpackModels(AUTOMIX)
            }
        }
        scope.launch {
            AppSettings.karaokeFeature.collect { on ->
                if (on) unpackModels(karaoke()) else settle()
            }
        }
    }

    fun path(model: Model): String {
        val file = fileFor(model) ?: throw FileNotFoundException("AutomixModels.install was never called")
        if (isPresent(model)) return file.absolutePath
        unpackSynchronously(model, file)
        if (isPresent(model)) return file.absolutePath
        throw FileNotFoundException("${model.fileName} is not unpacked")
    }

    /** Whether [model] is already unpacked and verified on disk. */
    fun isReady(model: Model): Boolean = isPresent(model)

    fun unpack() = unpackModels(wanted())

    fun unpackKaraoke() = unpackModels(karaoke())

    /**
     * Deletes the stem model only, once this phone has turned out too slow for it: the space goes
     * back and nothing unpacks it again (Karaoke goes on with the vocals alone). Left alone while
     * an unpack is running.
     */
    fun deleteStems() {
        synchronized(lock) {
            if (job?.isActive == true) return
            deleteFiles(listOf(STEMS))
            settle()
        }
    }

    fun delete(): Boolean {
        synchronized(lock) {
            if (job?.isActive == true) return false
            deleteFiles(EVERY)
            _state.value = State.Missing
        }
        Log.i(TAG, "Automix and Karaoke models deleted")
        return true
    }

    private fun deleteFiles(models: List<Model>) {
        synchronized(fileLock) {
            for (model in models) {
                fileFor(model)?.let { file ->
                    file.delete()
                    File(file.parentFile, "${model.fileName}.part").delete()
                }
            }
        }
    }

    private fun settle() {
        _state.value = if (wanted().all(::isPresent)) State.Ready else State.Missing
    }

    private fun fileFor(model: Model): File? = filesDir?.let { File(it, model.fileName) }

    private fun isPresent(model: Model): Boolean = fileFor(model)?.length() == model.bytes

    private fun unpackModels(models: List<Model>) {
        synchronized(lock) {
            if (appContext == null || filesDir == null || job?.isActive == true) return
            if (models.all(::isPresent)) {
                settle()
                return
            }
            job = scope.launch {
                val missing = models.filterNot(::isPresent)
                val total = missing.sumOf { it.bytes }.coerceAtLeast(1L).toFloat()
                var done = 0L
                _state.value = State.Unpacking(0f)
                try {
                    for (model in missing) {
                        val target = fileFor(model) ?: continue
                        unpackFromAssets(model, target) { read ->
                            _state.value = State.Unpacking(((done + read) / total).coerceIn(0f, 1f))
                        }
                        done += model.bytes
                    }
                    settle()
                    Log.i(TAG, "Models unpacked from APK assets: ${missing.joinToString { it.fileName }}")
                } catch (e: Exception) {
                    Log.w(TAG, "Model unpack failed", e)
                    _state.value = State.Failed
                }
            }
        }
    }

    private fun unpackSynchronously(model: Model, target: File) {
        runCatching {
            unpackFromAssets(model, target) {}
            settle()
        }.onFailure {
            Log.w(TAG, "On-demand unpack failed for ${model.fileName}", it)
        }
    }

    private fun unpackFromAssets(model: Model, target: File, progress: (Long) -> Unit) {
        synchronized(fileLock) {
            if (target.length() == model.bytes) {
                progress(model.bytes)
                return
            }
            val ctx = appContext ?: error("Missing context")
            val part = File(target.parentFile, "${model.fileName}.part")
            val digest = MessageDigest.getInstance("SHA-256")
            var read = 0L
            ctx.assets.open(model.fileName).use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var lastReport = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        read += n
                        if (read - lastReport >= 256 * 1024) {
                            lastReport = read
                            progress(read)
                        }
                    }
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if (read != model.bytes || hash != model.sha256) {
                part.delete()
                error("${model.fileName} asset verification failed ($read != ${model.bytes}, sha256=$hash)")
            }
            if (!part.renameTo(target)) {
                part.delete()
                error("Could not move ${model.fileName} into place")
            }
            progress(model.bytes)
        }
    }
}
