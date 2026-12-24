# Contributing to Melodrift

Thank you for contributing to Melodrift. Follow these guidelines to ensure an efficient development and review process.

## Proposing Contributions
- Substantial features, refactors, or UI redesigns should normally be discussed before implementation. Open an issue on GitHub to outline your proposal.
- Straightforward bug fixes, documentation improvements, or minor corrections can be submitted directly as a Pull Request.
- Keep project scope in mind: Melodrift is a **local-first music player**. Audio indexing and playback are strictly local-only, and network access is restricted to the allowlisted HTTPS boundary for optional lyrics lookup, live translation, and Libre.fm / ListenBrainz scrobbling (enforced by `:verifyOffline`). Contributions that add streaming sources, ads, third-party accounts, telemetry, or unauthorized network hosts/libraries are out of scope.

## Branch and Pull Request Workflow
New work should normally target `main`, unless maintainers explicitly instruct otherwise.

When contributing:
- Fork the repository and create a descriptive branch (e.g., `fix/crossfade-timing`, `docs/local-library`).
- Keep pull requests focused on a single change or bug fix. Avoid mixing unrelated refactors, cosmetic tweaks, or mass reformatting with functional changes.
- Keep your branch reasonably synchronized with `main`.
- Provide a clear PR description explaining what was changed and why.
- Include relevant testing and validation details with your PR.
- Address review feedback promptly and keep discussions focused on technical merits.

## Development Setup
The project requires the following tools:
- **JDK**: Java Development Kit 17 (Eclipse Temurin 17 recommended).
- **Android SDK**: `compileSdk = 37`, `targetSdk = 36`, `minSdk = 26`.
- **C/C++ NDK & CMake**: CMake 3.22.1+ and Android NDK (for native audio DSP and Automix components configured under `app/src/main/cpp` and `native/`).

## Build and Test Commands
Run Gradle commands from the repository root.

Build:
```bash
./gradlew assembleDebug
```

Windows:
```powershell
.\gradlew.bat assembleDebug
```

Tests & boundary checks:
```bash
./gradlew :verifyOffline
./gradlew :shared:allTests :sharedUi:check :app:check
```

Windows:
```powershell
.\gradlew.bat :verifyOffline
.\gradlew.bat :shared:allTests :sharedUi:check :app:check
```

Run a specific test:
```bash
./gradlew testDebugUnitTest --tests "dev.heyshaquib.melodrift.playback.audio.DirectAudioStreamingRegressionTest"
```

## Code Quality
- Follow idiomatic Kotlin and Jetpack Compose conventions.
- Maintain the project's existing architecture and separation of concerns (UI, domain logic, playback services, and data repositories).
- Write unit tests for new logic, fixes, and edge cases.
- Contributors should run relevant tests, must not introduce new failures, and should document known pre-existing failures when applicable.
- Keep diffs focused and minimal. Avoid unnecessary third-party dependencies.

## Audio Changes and Telemetry
For audio changes: application telemetry must not be presented as proof of physical hardware behavior unless that hardware behavior was actually verified.

Distinguish clearly between source metadata, decoder format, internal DSP format, AudioTrack output, AudioFlinger/HAL state, advertised device capability, and external physical endpoint behavior.

## Review Process
All pull requests require review and approval by repository maintainers before merging. Maintainers review changes for correctness, architecture fit, and maintainability.

## Dependencies and Licensing
Melodrift is licensed under the **GNU General Public License v3.0 (GPLv3)**.

All contributed code and dependencies must be strictly compatible with GPLv3 and preserve upstream license/attribution notices. Avoid introducing external dependencies unless strictly necessary; any new dependency must be evaluated for necessity, binary size, `:verifyOffline` boundary compliance, and license compliance.
