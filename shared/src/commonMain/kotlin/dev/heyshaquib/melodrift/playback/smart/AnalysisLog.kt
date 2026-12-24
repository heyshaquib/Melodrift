package dev.heyshaquib.melodrift.playback.smart

/** Where the analyser's diagnostics go, without it having to know the platform. */
object AnalysisLog {

    private var debugSink: ((String) -> Unit)? = null
    private var warnSink: ((String, Throwable?) -> Unit)? = null

    fun install(sink: (String, Throwable?) -> Unit) {
        this.warnSink = sink
    }

    fun install(
        debug: (String) -> Unit,
        warn: (String, Throwable?) -> Unit,
    ) {
        this.debugSink = debug
        this.warnSink = warn
    }

    fun d(message: String) {
        debugSink?.invoke(message)
    }

    fun warn(message: String, error: Throwable? = null) {
        warnSink?.invoke(message, error)
    }
}
