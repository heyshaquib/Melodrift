<div align="center">

<br/>

<img src="assets/Logo.png" alt="Melodrift" width="320" />

### Local-First Android Music Player

<p>
  Forked from BitChord — featuring frosted &amp; liquid glass UI, artwork-driven theming, and a hi-res native audio engine, built for local audio on your device with optional online lyrics, live translation, and Libre.fm / ListenBrainz scrobbling.
</p>

<br/>

[![Latest release](https://img.shields.io/github/v/release/heyshaquib/Melodrift?style=for-the-badge&logo=github&label=latest&labelColor=0d1117)](https://github.com/heyshaquib/Melodrift/releases/latest)
[![License](https://img.shields.io/badge/License-GPL--3.0-7A73C8?style=for-the-badge&labelColor=0d1117)](LICENSE)
[![Downloads](https://img.shields.io/github/downloads/heyshaquib/Melodrift/total?style=for-the-badge&labelColor=0d1117)](https://github.com/heyshaquib/Melodrift/releases)
[![Android 8.0+](https://img.shields.io/badge/Android-26%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white&labelColor=0d1117)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-100%25-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white&labelColor=0d1117)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white&labelColor=0d1117)](https://developer.android.com/compose)

<br/>

[**Features**](#features) · [**Download**](#download) · [**Building**](#building) · [**Contributing**](#contributing) · [**Credits**](#credits) · [**Disclaimer**](#disclaimer) · [**License**](#license)

</div>

<br/>

> [!IMPORTANT]
> **Local-first by design:** Melodrift only indexes and plays audio stored on your device. `INTERNET` and `ACCESS_NETWORK_STATE` are strictly scoped to optional, allowlisted HTTPS requests (online lyrics, live translation, and Libre.fm / ListenBrainz scrobbling) enforced by `:verifyOffline` — never audio streaming, ads, telemetry, or third-party media services.

---

<div align="center">

<h1><a id="features"></a>Features</h1>

<table>
  <tr>
    <td width="50%" valign="top">

#### Local Library & Playback
- **Room-backed local library** — scans device audio with incremental `MediaStore` diffing, optional SAF folder scoping, and short-clip filtering.
- **Customizable Home & Library** — show, hide, and reorder Home shelves (`Top Picks`, `Recents`, `Recently added`, `Listen again`, `From your library`) alongside Mornye-inspired **Edit Sections** in Library.
- **Multi-artist local credits & Unified Star (`★`)** — open any credited artist from track collaborations via the **Artist Picker**, with a single consistent Star (`★`) control across player, sheets, and rows.
- **Recently Added & Quick Play** — responsive local artwork grids alongside Home **`Top Picks for You`** mixes and smart shelves.
- **On-device Replay & Listener Profile** — Weekly, Yearly, and Lifetime history, 22 computed listener traits, local photo/name profile, and offline **9:16 & 1:1 share posters** (with RTL badge layout support).
- **Redesigned Queue & system integration** — 4-pill queue bar (**Shuffle / Repeat / AutoPlay / AutoMix**), swipe & multi-select actions, queue history, Bluetooth auto-play, optional haptic feedback, Android Auto browsing, widgets, Quick Settings tile, and **Open with** playback.

#### Audio Engine
- **Real-time Karaoke [BETA]** — isolate **Vocals, Drums, Bass, and Instruments** on-device using bundled **SCNet (`stems_scnet_q8.onnx`)** & **ONNX Runtime** with individual stem sliders and mute toggles, plus automatic **Vocals-Only** fallback via **open-unmix** on lighter hardware.
- **Hi-Res Float32 pipeline** with EBU R128 loudness normalization, ReplayGain analysis, and peak limiter.
- **Bit-perfect output** — Android 14+ USB DAC mode, AAudio exclusive transport, and direct `libusb` USB audio path, adapted from [Mornye](https://github.com/mornyeapp/Mornye).
- **Bluetooth LDAC guidance** — optional codec awareness and quality hints for wireless hi-res listening.
- **FFmpeg, DSD & Dolby AC-4 decoding** — broad local format support (`librempeg`, `DSD-Nexus` DST, and Dolby Atmos AC-4 routing) including FLAC, ALAC, WAV, AIFF, OPUS, and DSD.
- **Gapless playback, crossfade & Automix** — true **0–12s** crossfade plus offline on-device **Automix** (`Beat This!` & `open-unmix` ONNX analysis models unpacked straight from APK assets, `MixPlanner` style-driven beat transitions with a 3-band EQ & filter engine, and optional **Mix album tracks** control).
- **Playback controls & DSP** — built-in equalizer with Tone XY pad & L/R balance, playback speed (`0.5×–2.0×`), skip silence, sleep timer with gradual fade, and **Stats for nerds**.

    </td>
    <td width="50%" valign="top">

#### Design & Experience
- **Frosted & Liquid Glass UI** — translucent bars and sheets powered by Haze & `Backdrop`, iOS-inspired overscroll physics, and scroll-aware top-bar actions.
- **Grouped Settings UI & About page** — Mornye-inspired grouped Settings in pure-black Dark and Light themes with instant in-app search and a dedicated **About & Licenses** sub-page.
- **Lock Screen Player** — opt-in full-screen player over the lock screen (`Display over other apps`) with compact or large clock styles, optional tall 3:4 artwork, and flashlight / quick-open actions while keeping PIN, pattern, and biometric unlock intact.
- **Themes, accents & full-bleed artwork** — selectable **Red** and **Monochrome** accents alongside dynamic artwork palettes, animated mesh or classic **Legacy** backdrops, optional **Legacy** font pairing, **4:3 cover art**, and full-bleed tablet/landscape artwork.
- **Player chrome controls** — expandable controls with synced lyrics marquee strip, configurable `Hide player handle` / volume bar / status bar toggles, and **Keep screen on** while Now Playing is open.
- **Synced lyrics, online lookup & 60fps share cards** — embedded tag / `.lrc` / `.ttml` / `v1:` duet parsing with `[bg:]` backing vocals and instrumental gap indicators, plus ISRC-matched & metadata online lyrics (including Genius fallback) with bounded offline caching, live translation & romanization, timing offset, and exportable **60fps video or image Lyrics Share Cards**.
- **Libre.fm & ListenBrainz scrobbling** — opt-in secret-free scrobbling with encrypted local token storage (`EncryptedSharedPreferences`) and durable offline outbox delivery via `WorkManager`.
- **Local JSON backup & restore** — export and restore playlists, starred tracks, settings (excluding credentials), and your local Listener Profile via Android's Storage Access Framework (SAF).
- **Custom app icons & 20 languages** — selectable monochrome, neon, and liquid-glass launcher icons alongside **20 app localizations** including **Swedish** and full **RTL** layouts (**Persian** with bundled **Vazirmatn** font, and **Hebrew**).

#### Privacy & Allowlisted Network Boundary
- **Local-only playback & artwork** — media playback and Coil image loading remain strictly offline; cleartext HTTP traffic is disabled (`usesCleartextTraffic="false"`).
- **Allowlisted HTTPS only** — network calls are confined strictly to configurable online lyrics providers, live translation/romanization, and Libre.fm / ListenBrainz scrobbling (with zero telemetry or ads).
- **Automated boundary verification** — Gradle's `:verifyOffline` task checks manifests, dependencies, runtime classpaths, and production sources against the strict host and package allowlist.
- **100% on-device audio processing** — artwork palette extraction, EBU R128 loudness scans, Replay analytics, listener traits, Automix, and 4-stem Karaoke models unpack from bundled assets and run strictly on-device.

    </td>
  </tr>
</table>

</div>

---

<div align="center">

<h1><a id="download"></a>Download</h1>

<a href="https://github.com/heyshaquib/Melodrift/releases/latest" target="_blank" rel="noopener noreferrer"><img src="https://cdn.jsdelivr.net/gh/JMcrafter26/badges@main/src/assets/supported/android/cozy.svg" alt="Download for Android" height="55"/></a>

Grab the latest APK for **Android 8.0+ (API 26+)** from the [Releases](https://github.com/heyshaquib/Melodrift/releases/latest) page (per-ABI split APKs for `arm64-v8a` [recommended], `armeabi-v7a`, `x86_64`, plus a `universal` APK).  
Sideloading outside an app store requires enabling **Install unknown apps** for your browser or file manager.

</div>

---

<h1><a id="building"></a>Building</h1>

### Prerequisites
- **JDK 17** (`sourceCompatibility` / `targetCompatibility` 17)
- **Android SDK** (`compileSdk = 37`, `minSdk = 26`, `targetSdk = 36`)
- **Android NDK** and **CMake `3.22.1+`**

### Boundary Verification & Tests

```bash
# Verify manifests, classpaths, and sources comply with the allowlisted HTTPS network boundary
./gradlew :verifyOffline

# Run all shared KMP, UI, and Android checks (unit tests, locale completeness, and lint)
./gradlew :shared:allTests :sharedUi:check :app:check
```

### Debug, Benchmark & Release Builds

```bash
# Build debug APKs (applicationId dev.heyshaquib.melodrift.preview — "Melodrift Preview")
./gradlew :app:assembleDebug

# Build R8-optimized benchmark APKs signed with the debug key for profiling
./gradlew :app:assembleBenchmark

# Build release APKs (unsigned if keystore.properties is absent)
./gradlew :app:assembleRelease
```

### Release Signing

To sign release builds (and preview builds matching the release signature), copy [keystore.properties.example](keystore.properties.example) to gitignored `keystore.properties` and point it at your release keystore:

```bash
keytool -genkey -v -keystore melodrift-release.jks \
    -keyalg RSA -keysize 2048 -validity 10000 -alias melodrift
```

Then fill `storeFile`, `storePassword`, `keyAlias`, and `keyPassword` in `keystore.properties` (never commit `keystore.properties` or `.jks` files).

---

<div align="center">

<h1><a id="contributing"></a>Contributing</h1>

Contributions that keep Melodrift's audio playback strictly **local-only** and free of telemetry or streaming scrapers are welcome — pull requests that add streaming backends, ads, or analytics are out of scope.

[**Contributing Guide**](CONTRIBUTING.md) · [**Code of Conduct**](CODE_OF_CONDUCT.md) · [**Maintainers**](MAINTAINERS.md) · [**Security Policy**](SECURITY.md)

</div>

---

<div align="center">

<h1><a id="credits"></a>Credits</h1>

**Melodrift** is a local-first fork of **[BitChord](https://github.com/TeamBitChord/BitChord)**, originally created and maintained by **[kushagrasinghx](https://github.com/kushagrasinghx)**.

Full credit goes to **kushagrasinghx** and the **BitChord** contributors for designing the UI, frosted/liquid glass system, and hi-res audio architecture that this fork builds upon.  
Additional open-source inspirations and third-party components include **[Mornye](https://github.com/mornyeapp/Mornye)**, **[Orchard](https://github.com/SFG5453/Orchard)**, librempeg/FFmpeg, DST Decoder (DSD-Nexus), Google Oboe, libusb, ONNX Runtime, Beat This!, open-unmix, SCNet, Kyant0/backdrop, Haze, FloatingTabBar, Echo-Music, Convx, Jetpack SF Symbols, and Vazirmatn — see [NOTICE](NOTICE) for full copyright and license notices.

</div>

---

<div align="center">

<h1><a id="disclaimer"></a>Disclaimer &amp; Legal Notice</h1>

**Melodrift** is an independent, open-source **local media player**. It does **not** stream music, download audio, or support any third-party audio streaming platform.

- **Local Playback Only:** Melodrift only indexes and plays audio files already present on your device's local storage. It does not host, download, distribute, or fetch audio from remote servers.
- **No Third-Party Affiliation:** Melodrift is not affiliated with, endorsed by, or connected to YouTube, Google, any music streaming service, device manufacturer, or third-party platform.
- **User Responsibility:** You are solely responsible for the audio files stored on your device and for ensuring your usage complies with applicable local laws.
- **Copyleft (GPLv3):** Melodrift is free software licensed under the GNU General Public License v3.0. Any redistribution or modified release must remain licensed under GPLv3 and provide Corresponding Source.

</div>

---

<div align="center">

<h1><a id="license"></a>License</h1>

This project is licensed under the **GNU General Public License v3.0 (GPLv3)**. See [LICENSE](LICENSE) for full details.

</div>
