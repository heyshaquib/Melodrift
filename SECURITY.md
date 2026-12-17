# Security Policy

## Supported versions

Only the latest release gets security fixes. If you're on an older build, update from the [Releases](https://github.com/heyshaquib/Melodrift/releases) page before reporting.

| Version | Supported |
|---|---|
| Latest release | Yes |
| Older releases | No |
| Preview builds | Best effort |

## Reporting a vulnerability

**Please don't open a public issue, discussion or pull request for a security problem.**

Report it privately through GitHub: go to the repository's **Security** tab and click **Report a vulnerability**. Only the maintainers can see the report.

Please include:

- what the problem is and what an attacker could do with it
- the affected component (Android app, native audio/USB libraries, local media/URI handling, etc.) and version
- steps to reproduce, or a proof of concept
- anything you know about a fix

We aim to acknowledge reports promptly and resolve confirmed vulnerabilities in subsequent releases, crediting reporters in the release notes unless you prefer to stay anonymous.

## Scope

In scope:

- The Melodrift Android application (`app/`, `shared/`, `sharedUi/`)
- Native C/C++ audio decoders, DSD/DST, USB transport, and analysis components (`app/src/main/cpp/`, `native/`)
- Local URI (`ACTION_VIEW`, `content://`, `file://`), MediaStore, encrypted `melodrift_auth` storage, and any violation of Melodrift's allowlisted HTTPS-only network boundary (local-only audio playback and image loading, no streaming or telemetry)
- The build and release workflows in `.github/workflows`
- Official release artifacts published on this repository's Releases page

Out of scope:

- Builds from unofficial forks, mirrors, or third-party app stores this project doesn't publish
- Attacks that require a rooted device or physical access to an unlocked one
- Outdated dependencies without a working exploit against Melodrift

## Safe harbor

We won't pursue or support legal action against anyone who researches in good faith under this policy: stay within scope, don't access or change other users' data, and give us reasonable time to fix the problem before you disclose it.
