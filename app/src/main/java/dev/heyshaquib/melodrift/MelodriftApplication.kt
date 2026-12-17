package dev.heyshaquib.melodrift

import android.app.Application
import android.os.StrictMode
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.ComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.media3.common.util.UnstableApi
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import dev.heyshaquib.melodrift.auth.AuthStore
import dev.heyshaquib.melodrift.data.DebugLog
import dev.heyshaquib.melodrift.data.lyrics.LyricsTranslation
import dev.heyshaquib.melodrift.data.scrobbling.LibreFM
import dev.heyshaquib.melodrift.data.scrobbling.ScrobbleRetry
import dev.heyshaquib.melodrift.data.settings.AppSettings
import dev.heyshaquib.melodrift.data.settings.SearchHistory
import dev.heyshaquib.melodrift.data.stats.ListeningStats
import dev.heyshaquib.melodrift.playback.BoundedContextPersistence
import dev.heyshaquib.melodrift.playback.LastPlayed
import dev.heyshaquib.melodrift.playback.audio.LosslessOutput
import dev.heyshaquib.melodrift.playback.smart.AutomixModels
import dev.heyshaquib.melodrift.ui.player.AndroidPlayerHost
import dev.heyshaquib.melodrift.ui.player.PlayerPlatform

class MelodriftApplication : Application(), SingletonImageLoader.Factory, Configuration.Provider {

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    @OptIn(UnstableApi::class)
    @kotlin.OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectNetwork()
                    .penaltyLog()
                    .penaltyDeathOnNetwork()
                    .build(),
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectCleartextNetwork()
                    .penaltyLog()
                    .penaltyDeathOnCleartextNetwork()
                    .build(),
            )
            DebugLog.sink = DebugLog.Sink { level, tag, message, error ->
                when (level) {
                    'D' -> android.util.Log.d(tag, message, error)
                    'I' -> android.util.Log.i(tag, message, error)
                    'W' -> android.util.Log.w(tag, message, error)
                    else -> android.util.Log.e(tag, message, error)
                }
            }
        } else {
            androidx.media3.common.util.Log.setLogLevel(androidx.media3.common.util.Log.LOG_LEVEL_OFF)
            java.util.logging.LogManager.getLogManager().reset()
            java.util.logging.Logger.getLogger("").level = java.util.logging.Level.OFF
        }
        // The player is drawn by the shared UI module; this is what it reads underneath.
        PlayerPlatform.install(AndroidPlayerHost(this))
        dev.heyshaquib.melodrift.ui.AppUi.install(dev.heyshaquib.melodrift.ui.AndroidAppUiHost)
        ComposeUiFlags.isAdaptiveRefreshRateEnabled = false
        LyricsTranslation.cacheDir = cacheDir
        migrateScriptOnlyAppLocale()
        val authStore = AuthStore.open(this)
        AppSettings.init(this, authStore)
        ScrobbleRetry.install(this)
        initLibreFm()
        dev.heyshaquib.melodrift.data.profile.LocalProfileStore.init(this)
        dev.heyshaquib.melodrift.data.HomeSnapshotStore.init(this)
        dev.heyshaquib.melodrift.data.localdb.LocalIndexStore.init(this)
        dev.heyshaquib.melodrift.playback.karaoke.KaraokeDevice.install(this)
        AutomixModels.install(this)
        LosslessOutput.init(this)
        SearchHistory.init(this)
        LastPlayed.init(this)
        BoundedContextPersistence.init(this)
        ListeningStats.init(this)
        dev.heyshaquib.melodrift.data.stats.ListeningRhythmStore.init(this)
        dev.heyshaquib.melodrift.data.library.LocalArtistPictureStore.init(this)
        if (AppSettings.consumeVersionUpdate(BuildConfig.VERSION_CODE)) {
            SingletonImageLoader.get(this).let { loader ->
                loader.memoryCache?.clear()
                loader.diskCache?.clear()
            }
        }
        ScrobbleRetry.flushAsync()
    }

    private fun initLibreFm() {
        val sessionKey = AppSettings.librefmSessionKey.value
        val endpoint = AppSettings.librefmEndpoint.value.ifBlank { LibreFM.DEFAULT_API_ENDPOINT }
        val apiKey = AppSettings.librefmApiKey.value.ifBlank { LibreFM.DEFAULT_CLIENT_KEY }
        val secret = AppSettings.librefmSecret.value.ifBlank { LibreFM.DEFAULT_CLIENT_SECRET }
        runCatching {
            LibreFM.configure(
                endpoint = endpoint,
                apiKey = apiKey,
                secret = secret,
                sessionKey = sessionKey.ifBlank { null },
            )
        }
    }

    /** Artwork loading locked to local/asset/embedded sources only (no HTTP fetcher). */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(dev.heyshaquib.melodrift.ui.artwork.LocalAudioArtFetcher.Factory(this@MelodriftApplication))
                add(SvgDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(100L * 1024 * 1024)
                    .build()
            }
            // Covers arriving with a hard cut read as the list flickering as
            // it scrolls; a short fade reads as them developing.
            .crossfade(200)
            .allowHardware(!emulatedGpu)
            .build()

    /**
     * Whether graphics here go through an emulator's GL translator rather than
     * a real GPU driver — see [newImageLoader].
     *
     * On BlueStacks (Android 9) uploading a hardware bitmap aborts the whole
     * process: the renderer turns a cover into a texture, the translator
     * answers GL_INVALID_ENUM, and hwui's own error check kills the app —
     * `glGenTextures error! GL_INVALID_ENUM`, from RenderThread, each time the
     * app came back to the foreground with a 640px cover to decode. Covers in
     * ordinary bitmaps never take that path.
     *
     * Asked of the driver on disk rather than of build properties, because
     * emulators spoof those — BlueStacks reports itself as a Qualcomm Galaxy
     * S22. `libEGL_emulation` is the AOSP emulator's translator, which no
     * phone ships.
     */
    private val emulatedGpu: Boolean by lazy {
        listOf("/vendor/lib64", "/vendor/lib", "/system/lib64", "/system/lib")
            .any { java.io.File("$it/egl/libEGL_emulation.so").exists() }
    }

    companion object {

        /**
         * One-time move from region-less script tags to regional ones.
         *
         * Early builds of the Simplified/Traditional picker stored `zh-Hant` /
         * `zh-Hans`. Android Views resolve those (script qualifiers), but the
         * shared Compose resources only match language + region — so Settings
         * read Traditional while the player read Simplified. Regional tags
         * match on both systems. Bare `zh` is left alone: it historically
         * meant Simplified.
         */
        private fun migrateScriptOnlyAppLocale() {
            val current = AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
            val replacement = when (current) {
                "zh-Hant" -> "zh-TW"
                "zh-Hans" -> "zh-CN"
                else -> return
            }
            AppCompatDelegate.setApplicationLocales(
                androidx.core.os.LocaleListCompat.forLanguageTags(replacement),
            )
        }
    }
}
