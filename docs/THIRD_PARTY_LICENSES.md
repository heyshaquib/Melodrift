# Third-Party Licenses & Attributions

Melodrift is distributed under the **GNU General Public License v3.0** ([LICENSE](../LICENSE)), with combined and compatible third-party notices preserved in [NOTICE](../NOTICE). Below is the verified inventory of third-party code, native libraries, dependencies, models, and assets currently shipping in or building Melodrift.

## 1. Upstream Codebases & Source Adaptations

| Component / Project | Author / Upstream | License | Location / Role in Melodrift |
|---|---|---|---|
| **BitChord** | Kushagra Singh (`kushagrasinghx/BitChord`) | GPL-3.0-or-later | Upstream application architecture, Compose UI, audio pipeline, widgets, and localization base. |
| **Orchard** | `SFG545` (`SFG5453/Orchard`) | AGPL-3.0-or-later (combined under Section 13 with GPL-3.0-or-later) | `shared/.../playback/smart/` planners/trackers, `native/analyzer/`, and `app/src/main/cpp/jni/{analysis,mel,vocal}_jni.cpp` (plus `LoopMix.kt`). |
| **Mornye** | `zarzet` (`mornyeapp/Mornye`) | LGPL-3.0-only | Bit-perfect USB & AAudio exclusive audio output in `app/src/main/cpp/bitperfect/` and `app/.../playback/audio/bitperfect/` (and related playback helpers). |
| **Echo-Music** | `EchoMusicApp/Echo-Music` | GPL-3.0 | UI shell & backdrop integration adaptations in `GlassNavBar.kt`, `LiquidGlass.kt`, and `FloatingTabBar.kt`. |
| **Convx** | `cosmictaserdev-creator/Convx` | GPL-3.0 | Stretch overscroll physics in `app/src/main/java/dev/heyshaquib/melodrift/ui/utils/IosOverscroll.kt`. |
| **Kyant0/backdrop** | Kyant0 (`v2.0.0`) | Apache-2.0 | Vendored liquid-glass rendering layer in `app/src/main/java/dev/heyshaquib/melodrift/ui/components/backdrop/`. |
| **FloatingTabBar** | Elyes Mansour (`v1.0.1`) | Apache-2.0 | Vendored bottom tab bar layout in `app/src/main/java/dev/heyshaquib/melodrift/ui/components/floatingtabbar/FloatingTabBar.kt`. |
| **liquid_glass_easy** | Ahmed Gamil (`4.3.4`) | MIT | Selection pill motion constants ported into `GlassSelectionPill.kt`. |

## 2. Native C/C++ Libraries & Prebuilt Shared Objects

| Library / Target | Upstream & Version / Commit | License | Role |
|---|---|---|---|
| **librempeg / FFmpeg** (`libffmpegJNI.so`) | `librempeg` (`8e8b221e207f685119fcfe276ae28c94ff6f5aa0`), built via `native/ffmpeg/build.sh` (`--enable-gpl --enable-version3`); Java extension classes Copyright (C) 2016 The Android Open Source Project | GPL-3.0 (native) / Apache-2.0 (Java wrapper) | Local decoding for AC-4, ALAC, E-AC-3/AC-3, TrueHD, DTS, FLAC, and PCM fallback via `app/src/main/java/androidx/media3/decoder/ffmpeg/`. |
| **DST Decoder** (`libmelodrift_dst.so`) | Peter Ross (`wichers/dsd-nexus`, commit `b3f443d4c42ccf52806eb57def3b3a34805714bd`) | LGPL-2.1-or-later | Native DSD DST decoder (`app/src/main/cpp/dsd/dst/`). Rebuilt as an independent shared library per LGPL replacement terms. |
| **Signalsmith Stretch** | Signalsmith Audio (`1.3.2`) | MIT | Time-stretching for seamless loop/crossfade transitions (`native/third_party/signalsmith-stretch/`, compiled into `libmelodrift_loopmix.so`). |
| **Signalsmith Linear** | Signalsmith Audio (`0.6.6`) | MIT | STFT & linear DSP helpers (`native/third_party/signalsmith-linear/`, compiled into `libmelodrift_loopmix.so`). |
| **Oboe** | `google/oboe` (`1.11.0`) | Apache-2.0 | C++ low-latency audio transport fetched at native build time in `CMakeLists.txt` for `libmelodrift_exclusive.so`. |
| **libusb** | `libusb/libusb` (`1.0.27`) | LGPL-2.1-or-later | Direct USB host DAC communication fetched at native build time in `CMakeLists.txt` for `libmelodrift_usb.so`. |
| **ONNX Runtime** | `microsoft/onnxruntime` (`1.28.0`, commit `da9b5e364c465de65c49d91e696cd6485270757f`) | MIT | Reduced-operator CPU runtime (`app/libs/onnxruntime-android-1.28.0-automix.aar`) built via `native/onnxruntime/build.sh`. |

## 3. Bundled On-Device ML Models

| Model Asset | Source / Project | License / Notes | Purpose |
|---|---|---|---|
| `beat_this_final0_q8.onnx` | **Beat This!** | MIT | Quantized on-device beat and downbeat tracking (`app/src/main/assets/`). |
| `vocals_umxhq_int8.onnx` | **open-unmix** | Bundled quantized model (`app/src/main/assets/`) | On-device vocal-activity estimation for Automix transitions. |

## 4. Gradle & Kotlin Dependencies

| Artifact Group / Name | Version(s) | Verified License |
|---|---|---|
| Kotlin & Coroutines (`kotlin-stdlib`, `kotlinx-coroutines-core/android/guava`) | Kotlin `2.3.20`, Coroutines `1.9.0` / `1.10.2` (test) | Apache-2.0 |
| `org.jetbrains.kotlinx:kotlinx-serialization-json` | `1.11.0` (`app`), `1.7.3` (`shared`) | Apache-2.0 |
| AndroidX Core, AppCompat, Lifecycle, Activity, Navigation, ExifInterface, DocumentFile | Core `1.15.0`, AppCompat `1.7.0`, Lifecycle `2.8.7` / `2.8.4`, Activity `1.9.3`, Navigation `2.8.5` | Apache-2.0 |
| Jetpack Compose BOM, Foundation, Material 3, Material Icons | Compose BOM `2024.12.01`, Foundation `1.10.0`, Compose Multiplatform `1.10.3` (material3/icons `1.7.3`) | Apache-2.0 |
| AndroidX Media3 (`media3-exoplayer`, `media3-session`, `media3-common`, `media3-transformer`, `media3-effect`) | `1.11.0` | Apache-2.0 |
| AndroidX Room (`room-runtime`, `room-ktx`, `room-compiler`, `room-testing`) | `2.8.4` | Apache-2.0 |
| AndroidX Palette (`androidx.palette:palette-ktx`) | `1.0.0` | Apache-2.0 |
| Coil (`io.coil-kt.coil3:coil-compose`, `coil-svg`) | `3.0.4` | Apache-2.0 |
| Haze (`dev.chrisbanes.haze:haze`, `haze-materials`) | `1.3.1` | Apache-2.0 |
| Jetpack SF Symbols (`com.github.cosmictaserdev-creator.Jetpack_SF_Symbols:sfsymbols-android`) | `1.1.1` | Published via JitPack (`POM` lists `Other`) |
| Test stack (`junit:junit`, `androidx.test.ext:junit`, `androidx.test.espresso:espresso-core`) | `4.13.2`, `1.3.0`, `3.7.0` | EPL-1.0 / Apache-2.0 |

## 5. Bundled Typefaces

| Asset | Version / Copyright | License / Terms |
|---|---|---|
| `sharedUi/src/commonMain/composeResources/font/vazirmatn_regular.ttf` | Vazirmatn `33.003` (Copyright 2015 The Vazirmatn Project Authors) | SIL Open Font License 1.1 (`SIL OFL-1.1`) |
| `app/src/main/res/font/sf_pro_display_*.otf` | SF Pro Display `16.0d18e1` (Copyright 2015–2020 Apple Inc.) | Carried from upstream BitChord under the Apple San Francisco Font license terms |
