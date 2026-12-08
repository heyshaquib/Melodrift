<p align="center">
  <img src="assets/Logo.png" alt="Melodrift" width="320" />
</p>

<h4 align="center">
  An offline, local-only Android music player forked from BitChord — featuring frosted &amp; liquid glass UI, artwork-driven theming, and a hi-res audio engine, built exclusively for audio stored on your device.
</h4>

<hr>
<p align="center">
  <a href="#features">Features</a> &bull;
  <a href="#download">Download</a> &bull;
  <a href="#building">Building &amp; Signing</a> &bull;
  <a href="#credits">Credits</a> &bull;
  <a href="#disclaimer">Disclaimer</a> &bull;
  <a href="#license">License</a>
</p>
<hr>

<p align="center">
  <a href="https://github.com/heyshaquib/Melodrift/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/heyshaquib/Melodrift?style=for-the-badge&logo=github&label=latest&labelColor=0d1117"></a>
  <a href="LICENSE"><img alt="GPL-3.0 License" src="https://img.shields.io/badge/License-GPL--3.0-7A73C8?style=for-the-badge&labelColor=0d1117"></a>
  <a href="https://developer.android.com/"><img alt="Android 8.0+" src="https://img.shields.io/badge/Android-26%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white&labelColor=0d1117"></a>
  <a href="https://kotlinlang.org/"><img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-100%25-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white&labelColor=0d1117"></a>
  <a href="https://developer.android.com/compose"><img alt="Jetpack Compose" src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white&labelColor=0d1117"></a>
</p>

---

<div align="center">

<h1><a id="features"></a>Features</h1>

<table>
  <tr>
    <td width="50%" valign="top">

#### Local Library & Playback
- **Local-only music player** — scans device audio via MediaStore with filtering for short clips and non-music recordings.
- **Flexible browsing** — organize and browse by Songs, Artists, Albums, Device Playlists, and Folders, or launch audio directly via **Open with**.
- **On-device Replay stats** — local listening history across Weekly, Yearly, and Lifetime views with shareable posters.
- **Queue management** — swipe actions, undo support, multi-select, and queue history.
- **Android Auto & widgets** — home-screen widgets, Quick Settings playback tile, and Android Auto local browsing.

#### Audio Engine
- **Hi-Res Float32 pipeline** with loudness normalization and peak limiter.
- **Bit-perfect output** — Android 14 USB DAC mode, AAudio exclusive output, and direct USB audio driver.
- **FFmpeg & DSD decoding** — broad codec support including ALAC, AC-4, and DSD playback.
- **Gapless playback & crossfade** (0–12 seconds) plus bundled **offline Automix** beat-matched transitions.
- **Playback controls** — speed adjustment (0.5×–2.0×), skip silence, sleep timer with gradual fade, built-in/system equalizer, and **Stats for nerds**.

    </td>
    <td width="50%" valign="top">

#### Design & Experience
- **Frosted & Liquid Glass UI** — translucent navigation and sheets powered by Haze with configurable performance modes and iOS-inspired motion.
- **Artwork-driven theming** — dynamic palettes, mesh backgrounds, and selectable Now Playing themes extracted from local album art.
- **Synced local lyrics** — word/syllable-level highlighting and karaoke sweep read from local tags and `.lrc` files, complete with shareable lyric cards.
- **Custom app icons & localization** — selectable monochrome, neon, and liquid-glass icon variants alongside multi-language and RTL support.

#### Offline by Design
- **No streaming** — designed strictly for local files stored on your phone; no online catalogs, remote accounts, or cloud backups.
- **On-device processing** — artwork palette extraction, audio analysis, and Automix models are bundled locally and run entirely on-device.

    </td>
  </tr>
</table>

</div>

---

<div align="center">

<h1><a id="download"></a>Download</h1>

Grab an APK from the [Releases](https://github.com/heyshaquib/Melodrift/releases) page (per-ABI split APKs for `arm64-v8a`, `armeabi-v7a`, `x86_64`, plus a `universal` APK).  
Installing outside a store requires enabling **Install unknown apps** for your browser or file manager.

</div>

---

<h1><a id="building"></a>Building, Signing &amp; Verification</h1>

### Prerequisites
- JDK 17 (`sourceCompatibility` / `targetCompatibility` 17)
- Android SDK (`compileSdk = 37`, `minSdk = 26`, `targetSdk = 36`), NDK (`27.0.12077973`), and CMake `3.22.1`

### Offline Verification &amp; Tests

```bash
# Verify zero network permissions, banned dependencies, or external endpoints
./gradlew :verifyOffline

# Run shared KMP, UI, and Android unit tests (including locale completeness across all languages)
./gradlew :shared:jvmTest :sharedUi:jvmTest :app:testDebugUnitTest :app:testReleaseUnitTest
```

### Debug &amp; Signed Release Builds

```bash
# Build debug APKs (applicationId dev.heyshaquib.melodrift.preview)
./gradlew :app:assembleDebug

# Build release APKs (unsigned if keystore.properties is absent)
./gradlew :app:assembleRelease
```

To sign release builds (and preview builds matching the release signature), copy [keystore.properties.example](keystore.properties.example) to gitignored `keystore.properties` and point it at your release keystore:

```bash
keytool -genkey -v -keystore melodrift-release.jks \
    -keyalg RSA -keysize 2048 -validity 10000 -alias melodrift
```

Then fill `storeFile`, `storePassword`, `keyAlias`, and `keyPassword` in `keystore.properties` (never commit `keystore.properties` or `.jks` files).

### Documentation
- [Fork Architecture &amp; Changes](docs/FORK.md)
- [Permissions &amp; Privacy Audit](docs/PERMISSIONS.md)
- [Third-Party Licenses &amp; Versions](docs/THIRD_PARTY_LICENSES.md)
- [Upstream Combined Notices](NOTICE)

---

<div align="center">

<h1><a id="credits"></a>Credits</h1>

**Melodrift** is an offline, local-only fork of **[BitChord](https://github.com/kushagrasinghx/BitChord)**, originally created and maintained by **[kushagrasinghx](https://github.com/kushagrasinghx)**.

Full credit goes to **kushagrasinghx** and the **BitChord** contributors for designing the UI, frosted/liquid glass system, and hi-res audio engine that this fork builds upon.  
Remaining third-party components include [Mornye](https://github.com/mornyeapp/Mornye), [Orchard](https://github.com/SFG5453/Orchard), librempeg/FFmpeg, DST Decoder (DSD-Nexus), Oboe, libusb, ONNX Runtime, Beat This!, open-unmix, Signalsmith Stretch &amp; Linear, Kyant0/backdrop, Haze, FloatingTabBar, Echo-Music, Convx, and Jetpack SF Symbols — see [NOTICE](NOTICE) and [docs/THIRD_PARTY_LICENSES.md](docs/THIRD_PARTY_LICENSES.md).

</div>

---

<div align="center">

<h1><a id="disclaimer"></a>Disclaimer &amp; Legal Notice</h1>

**Melodrift** is an independent, open-source **offline local media player**. It does **not** stream media, connect to any online music service, or support any type of third-party streaming platform.

- **Local Playback Only:** Melodrift only indexes and plays audio files already present on your device's local storage. It does not host, download, distribute, or fetch audio from remote servers.
- **No Third-Party Affiliation:** Melodrift is not affiliated with, endorsed by, or connected to any music streaming service, device manufacturer, or third-party platform.
- **User Responsibility:** You are solely responsible for the audio files stored on your device and for ensuring your usage complies with applicable local laws.
- **Copyleft (GPLv3):** Melodrift is free software licensed under the GNU General Public License v3.0. Any redistribution or modified release must remain licensed under GPLv3 and provide Corresponding Source.

</div>

---

<div align="center">

<h1><a id="license"></a>License</h1>

This project is licensed under the **GNU General Public License v3.0 (GPLv3)**. See [LICENSE](LICENSE) for full details.

</div>
