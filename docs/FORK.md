# Melodrift Fork Notes

**Melodrift** (`dev.heyshaquib.melodrift`) is an independent, offline, local-only Android fork of **[BitChord](https://github.com/kushagrasinghx/BitChord)** (GPL-3.0), originally created and maintained by **kushagrasinghx**.

## 1. Upstream Fork Base

- **Upstream repository:** `https://github.com/kushagrasinghx/BitChord`
- **Audited fork base commit:** `a085ac6fa7690f017f10ad49a22992c68061cd5f` (`main`, ahead of `v1.10.1` / `f4170ce2`)
- **Melodrift baseline version:** `versionName = "0.1.0"`, `versionCode = 1`

## 2. What Was Removed vs. Upstream BitChord

Melodrift turns BitChord into a pure on-device audio player with zero networking or companion backends:

1. **All network stacks & scrapers:**
   - Removed YouTube / InnerTube (`NewPipeExtractor`, `nanojson`, Kotlin HTTP/scraping code), JioSaavn, QuickJS / Rhino source addons, Apple Music catalog/artist-art APIs, Spotify/Apple/Tidal/Community Canvas fetchers & WebView canvases, Google Translate / Input Tools network lyric translators, and WebDAV / SMB remote libraries (`smbj`, `OkHttp`, `Ktor`, `Coil` network fetchers).
2. **All accounts, sync, streaming playback & cloud backup:**
   - Removed Google Sign-In, YouTube OAuth, Google Drive backup/sync, Listen Together rooms, live listener presence pings, HLS/DASH adaptive Media3 extractors, online audio downloader / `DownloadService`, and WorkManager background network tasks.
3. **Excluded targets & services:**
   - Removed `:tv`, `:wearos`, `BundleWearApk`, `backend/` (Go presence/listen-together server), and `web/` (web app & browser extensions).
   - Stripped Chromecast (`play-services-cast-framework`), Google Play Services auth/data-transport telemetry, `INTERNET` permission, and `ACCESS_NETWORK_STATE` (blocked at manifest merge via `tools:node="remove"`).

## 3. What Was Kept & Adapted

- **Audio engine & bit-perfect pipeline:** Kept the Hi-Res Float32 DSP chain, EBU R128 loudness normalization + limiter, DSD/DST native decoding (`libmelodrift_dsd.so`, `libmelodrift_dst.so`), vendored FFmpeg/librempeg decoding (`libffmpegJNI.so` for AC-4, ALAC, FLAC, etc.), Android 14 USB DAC mode, AAudio exclusive output (`libmelodrift_exclusive.so` via Oboe), direct USB host DAC driver (`libmelodrift_usb.so` via libusb), spatial audio, equalizer, and speed/silence skipping.
- **UI & theming:** Preserved the frosted & liquid glass UI (`Kyant0/backdrop`, `Haze`, `FloatingTabBar`, `IosOverscroll`), artwork-driven palettes, Now Playing themes, synced karaoke/syllable lyrics rendering, custom launcher icon aliases (`AppIcon`), and Android Auto / Home Widgets / Quick Settings tile.
- **Local-only parity implementations:**
  - **Local Room index (`LocalIndexStore`)** with MediaStore library scanning, SAF folder scanning/relinking, persisted audio metadata, loudness/ReplayGain analysis, and offline Automix analysis (`Beat This!` & `open-unmix` ONNX models bundled in `app/src/main/assets/` + Signalsmith loop mixer `libmelodrift_loopmix.so`).
  - **Local SAF JSON Backup & Restore (`Backup`)** exporting/importing `Melodrift` settings, listening history, local playlists, favorites, and imported lyrics.
  - **Offline lyrics & share cards (`LyricsShareVideo`)** rendering lyrics cards and local `Transformer` video clips strictly from on-device `content://`/`file://` URIs.
  - **Complete localization sync** across `app/src/main/res` and `sharedUi/src/commonMain/composeResources` enforced by `LocaleStringsTest`.

## 4. Offline Enforcement (`:verifyOffline`)

The root `build.gradle.kts` defines the `:verifyOffline` verification task, which inspects:
1. Merged manifests (`debug`, `release`, `benchmark`) for zero network permissions (`INTERNET`, `ACCESS_NETWORK_STATE`, etc.), cleartext traffic disabled, and zero removed download/WorkManager components.
2. Resolved runtime classpaths across `:shared`, `:sharedUi`, and `:app` to reject any HTTP, WebSocket, scraping, SMB, JS-engine, or Play Services network artifacts.
3. All Kotlin/Java production source files (outside comments) to forbid `java.net`, `javax.net`, `WebView`, `ConnectivityManager`, `OkHttp`, `Ktor`, and any external URLs other than `ExternalLinks.REPO_URL` (`https://github.com/heyshaquib/melodrift`, opened only on explicit user tap) and standard XML namespace URIs.
