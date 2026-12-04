package dev.heyshaquib.melodrift.playback.smart

import android.content.Context
import android.util.Log
import dev.heyshaquib.melodrift.data.settings.AppSettings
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

/**
 * Automix's two ONNX models, unpacked from the APK's bundled `assets/` into
 * `filesDir` completely offline — zero network requests.
 */
object AutomixModels {

    class Model(val fileName: String, val bytes: Long)

    val BEAT = Model(BeatTracker.MODEL_ASSET, 23_138_816)
    val VOCALS = Model(VocalTracker.MODEL_ASSET, 9_054_206)
    private val ALL = listOf(BEAT, VOCALS)

    val totalBytes: Long = ALL.sumOf { it.bytes }

    sealed interface State {
        data object Ready : State
        data object Missing : State
        data class Downloading(val fraction: Float) : State
        data object Failed : State
    }

    private val _state = MutableStateFlow<State>(State.Missing)
    val state: StateFlow<State> = _state.asStateFlow()

    private const val TAG = "AutomixModels"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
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
        if (ALL.all(::isPresent)) {
            _state.value = State.Ready
        }
        scope.launch {
            AppSettings.smartFadeEnabled.collect { on ->
                if (on) unpackMissing()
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

    fun download() = unpackMissing()

    fun delete(): Boolean {
        synchronized(lock) {
            if (job?.isActive == true) return false
            for (model in ALL) {
                fileFor(model)?.let { file ->
                    file.delete()
                    File(file.parentFile, "${model.fileName}.part").delete()
                }
            }
            _state.value = State.Missing
        }
        Log.i(TAG, "Automix models deleted")
        return true
    }

    private fun fileFor(model: Model): File? = filesDir?.let { File(it, model.fileName) }

    private fun isPresent(model: Model): Boolean = fileFor(model)?.length() == model.bytes

    private fun unpackMissing() {
        synchronized(lock) {
            if (appContext == null || filesDir == null || job?.isActive == true) return
            if (ALL.all(::isPresent)) {
                _state.value = State.Ready
                return
            }
            job = scope.launch {
                val missing = ALL.filterNot(::isPresent)
                val total = missing.sumOf { it.bytes }.coerceAtLeast(1L).toFloat()
                var done = 0L
                _state.value = State.Downloading(0f)
                try {
                    for (model in missing) {
                        val target = fileFor(model) ?: continue
                        unpackFromAssets(model, target) { read ->
                            _state.value = State.Downloading(((done + read) / total).coerceIn(0f, 1f))
                        }
                        done += model.bytes
                    }
                    _state.value = State.Ready
                    Log.i(TAG, "Automix models unpacked from APK assets")
                } catch (e: Exception) {
                    Log.w(TAG, "Automix model unpack failed", e)
                    _state.value = State.Failed
                }
            }
        }
    }

    private fun unpackSynchronously(model: Model, target: File) {
        runCatching {
            unpackFromAssets(model, target) {}
            if (ALL.all(::isPresent)) _state.value = State.Ready
        }.onFailure {
            Log.w(TAG, "On-demand unpack failed for ${model.fileName}", it)
        }
    }

    private fun unpackFromAssets(model: Model, target: File, progress: (Long) -> Unit) {
        val ctx = appContext ?: error("Missing context")
        val part = File(target.parentFile, "${model.fileName}.part")
        var read = 0L
        ctx.assets.open(model.fileName).use { input ->
            part.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var lastReport = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    output.write(buffer, 0, n)
                    read += n
                    if (read - lastReport >= 256 * 1024) {
                        lastReport = read
                        progress(read)
                    }
                }
            }
        }
        if (read != model.bytes) {
            part.delete()
            error("${model.fileName} asset size mismatch ($read != ${model.bytes})")
        }
        if (!part.renameTo(target)) {
            part.delete()
            error("Could not move ${model.fileName} into place")
        }
        progress(model.bytes)
    }
}
