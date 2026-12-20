<div align="center">

<img src="app/src/main/res/drawable-nodpi/ic_gs_tube_badge.png" alt="GS Tube Logo" width="116" />

# GS Tube (`GS-Tube` / `gstube`)

**A touch-first Android smartphone client (`GS Tube`) and Leanback D-Pad Android TV client (`GS Tube TV`) built by Gobind Sharma on top of the SmartTube (`MediaServiceCore`) engine — official repository: [`github.com/gstutorial/GS-Tube`](https://github.com/gstutorial/GS-Tube).**

[![Latest Release](https://img.shields.io/github/v/release/gstutorial/GS-Tube?style=for-the-badge&color=FF0033&label=Latest%20Release)](https://github.com/gstutorial/GS-Tube/releases/latest)
[![Sync & Build](https://img.shields.io/github/actions/workflow/status/gstutorial/GS-Tube/sync-and-release.yml?branch=main&style=for-the-badge&label=CI%20Sync%20%26%20Build)](https://github.com/gstutorial/GS-Tube/actions/workflows/sync-and-release.yml)
[![Android](https://img.shields.io/badge/Android-7.0%2B%20(API%2024--34)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin & Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg?style=for-the-badge)](LICENSE)

</div>

---

## Overview

**GS Tube** includes two purpose-built, completely separate Android Jetpack Compose clients powered by the battle-tested [`SmartTube`](https://github.com/yuliskov/SmartTube) streaming and InnerTube engine (`repos/SmartTube`):

| Client | Package ID | Target Platform | Highlights |
| --- | --- | --- | --- |
| **GS Tube (Mobile)** | `com.gstube.mobile` | Android Smartphones & Tablets (`app/`) | Material 3 touch UI, swipe mini-player, vertical Shorts pager, SponsorBlock, DeArrow, RYD, PiP, channel notifications |
| **GS Tube TV** | `com.gstube.tv` | Android TV, Google TV & Fire TV (`GS-Tube TV/`) | Leanback D-Pad UI, `Who's watching?` multi-account & GS Kids profiles, localized News, Music auto-resume off, 4K SABR playback |

- **Built by:** **Gobind Sharma**
- **Core Streaming Engine:** [`yuliskov/SmartTube`](https://github.com/yuliskov/SmartTube) (`MediaServiceCore` + `exoplayer-amzn-2.10.6` with SABR/DASH/HLS)
- **Privacy:** [Privacy Policy](PRIVACY.md) — zero developer telemetry, zero ad SDKs, on-device OAuth tokens only.
- **Automated Updates & Security:** 6-hour upstream SmartTube sync, instant InnerTube remote config ([`gs_remote_config.json`](gs_remote_config.json)), in-app signed APK upgrade popups ([`update.json`](update.json) / [`update_tv.json`](update_tv.json)), release changelogs, and per-APK **VirusTotal + SHA-256** verification on every GitHub Release.

---

## Features

### Mobile Experience & Navigation
- **Material 3 Touch-First UI:** Dedicated smartphone layouts built in Jetpack Compose (`app/`) supporting **System**, **Light**, **Dark**, and **AMOLED** themes.
- **Personalized Home & Music Feeds:** Each signed-in user receives YouTube's account-personalized recommendations across **Home**, **Music** (`FEtopics_music`), **Subs**, **Live**, **Podcasts**, inline `2×2` Shorts grid, and pull-to-refresh.
- **Shorts Experience:** Vertical snapping pager with pre-warmed playback, looping, interactive drag-to-seek progress bar, and a `Shorts ⌄` picker transitioning smoothly across **Subscriptions**, **Live** (with live-chat overlay), and **Trends** (inspiration & trending audio shelves).
- **Subscriptions, Search & Library:** Channel avatar carousel, channel profile pages, search suggestions & filtering, playlists, synced watch history, comments (view, like, reply/post when signed in), deep links (`youtube.com`, `youtu.be`, `music.youtube.com`, `vnd.youtube://`), and safe history clearing (local-only default with explicit confirmation before touching account history).

### Playback & Background Services
- **Portrait, Landscape & Gestures:** Smooth mini-player drag to minimize/maximize, fullscreen swipe-down exit, swipe gestures for brightness, volume, and seeking, plus Picture-in-Picture (**PiP**).
- **Format & Audio Control:** Video quality, codec (`Auto`, AVC, VP9, AV1), and playback speed selection, with original upload audio language preserved by default.
- **Background Playback:** Foreground [`MediaPlaybackService`](app/src/main/java/com/utube/mobile/player/MediaPlaybackService.kt) with system media controls and lock-screen notification support.

### Community Integrations & Account Features
- **Account Sign-In:** OAuth / device-code YouTube sign-in via SmartTube `MediaServiceCore` for personalized feeds, subscriptions, playlists, and synced watch history.
- **SponsorBlock, DeArrow & Return YouTube Dislike:** Integrated through `MediaServiceCore` and toggleable in Settings.
- **Channel Upload Notifications:** Background polling via Android `WorkManager` ([`UploadNotificationWorker`](app/src/main/java/com/utube/mobile/notifications/UploadNotificationWorker.kt)) with per-channel notification bell toggles and boot rescheduling.

### Android TV Experience (`GS-Tube TV/`)
- **Who's Watching Profile Picker & GS Kids Mode:** Cold-start `Who's watching?` profile picker supporting multiple Google accounts, **Watch as guest**, animated profile launch preload, and a dedicated customizable **GS Kids** profile (custom name, mascot avatar, age tier, and parent-account binding across multiple accounts).
- **Custom Landing Page & Auto Resume Controls:** Per-account **Landing Page** selector (`Home`, `Music`, `Kids`, `News`, `Subscriptions`, etc.) and a dedicated **Auto Resume** Settings tab allowing independent on/off toggles per category (`Home`, `Music` off by default, `Kids`, `News`).
- **TV-First Navigation & Playback:** Leanback D-Pad sidebar (**Search** with TV QWERTY keyboard & Voice Search, **Home**, **Music** with Up Next queue & original track playback, **Kids**, **News** localized strictly to your selected Country National News & State News with one-tap location picker, **Shorts**, **Subscriptions** with deterministic Left/Right channel-to-video focus, **Library** synced with YouTube History/Watch Later/Playlists, **Live**, **Gaming**, **Podcasts**).
- **Official-Style Channel Pages & Player Controls:** Rich Channel view with banner artwork, avatar, `@handle`, subscriber count, **Play all**, **Subscribe / Subscribed** toggle, and `All / Videos / Shorts / Playlists` filter pills; full-screen player with D-Pad drawers for Settings & Comments, synced Like/Dislike, Repeat 1 / All, infinite related shelves, background audio mode without PiP, Picture-in-Picture, and local Wi-Fi mobile media remote control.

### Automated Upstream Sync, Releases & OTA Updates
- **Layer 1 — Instant OTA Engine Config (`RemoteConfigManager`):** Both Mobile and TV fetch [`gs_remote_config.json`](gs_remote_config.json) on startup (3-hour cache TTL) so routine YouTube InnerTube client version and API key updates roll out automatically without requiring an APK reinstall.
- **Layer 2 — In-App Signed Upgrade Popups (`UpdateManager`):**
  - **Mobile (`update.json`):** Checks [`update.json`](update.json) on startup (ABI-aware `arm64-v8a`, `armeabi-v7a`, and `universal`) whenever Mobile or upstream SmartTube updates ship.
  - **Android TV (`update_tv.json`):** Checks [`update_tv.json`](update_tv.json) on startup (ABI-aware `armeabi-v7a`, `arm64-v8a`, and `universal`) and opens a D-Pad-accessible upgrade popup on TV.
- **CI/CD Sync, What's New & VirusTotal Verification ([`sync-and-release.yml`](.github/workflows/sync-and-release.yml)):** Runs every 6 hours and on pushes to pull `yuliskov/SmartTube` commits, compile signed Mobile & TV APKs with versioned filenames, publish detailed **What's New** release notes, and attach live **VirusTotal** analysis badges & SHA-256 checksums for every APK (or open an Issue if an upstream API refactor breaks compilation).

---

## Architecture & Project Structure

```text
GS-Tube/
├── app/                                  # Standalone GS Tube Mobile App (Jetpack Compose)
│   └── src/main/java/com/utube/mobile/
│       ├── MainActivity.kt               # Navigation shell, mini-player transitions, PiP & deep links
│       ├── UTubeApplication.kt           # App initialization, SmartTube bootstrap & notifications
│       ├── engine/                       # UTubeRepository, RemoteConfigManager, UpdateManager, Prefs
│       ├── notifications/                # UploadNotificationWorker, NotificationBootReceiver
│       ├── player/                       # PlayerEngineController, ExoMediaFactory, SABR, MediaService
│       └── ui/                           # Home, Shorts, WatchPlayerOverlay, Channel, Search, Settings
├── GS-Tube TV/                           # Standalone GS Tube Android TV App (Compose + Leanback)
│   └── src/main/java/com/gstube/tv/
│       ├── MainActivity.kt               # TV navigation, Profile Picker, Update Popup, PiP & Search
│       ├── GSTubeTvApplication.kt        # TV initialization & RemoteConfig bootstrap
│       ├── engine/                       # TvRepository, UpdateManager, RemoteConfigManager, Prefs
│       ├── player/                       # TvPlayerController, TvExoMediaFactory, MediaService, DIAL
│       └── ui/                           # Browse, Shorts, WatchPlayer, Playlist/Channel, Settings
├── repos/
│   └── SmartTube/                        # Unmodified upstream SmartTube git submodule (MIT License)
│       ├── MediaServiceCore/             # youtubeapi & mediaserviceinterfaces (InnerTube, SponsorBlock, RYD)
│       ├── SharedModules/                # sharedutils & appupdatechecker2
│       └── exoplayer-amzn-2.10.6/        # Custom ExoPlayer with DASH, HLS, SABR, VP9, Opus, FFmpeg
├── .github/workflows/
│   └── sync-and-release.yml              # 6-hour upstream SmartTube sync & dual Mobile + TV release CI
├── update.json                           # Mobile in-app update manifest consumed by :appupdatechecker2
├── update_tv.json                        # TV in-app update manifest consumed by :appupdatechecker2
└── gs_remote_config.json                 # Lightweight OTA InnerTube client versions & key overrides
```

---

## Download & Installation

1. Download the versioned APK matching your device from [**GitHub Releases**](https://github.com/gstutorial/GS-Tube/releases/latest) (each release includes per-APK **What's New** notes, **VirusTotal** scan status, and **SHA-256** checksums):
   - **Android Mobile (`GS Tube`):**
     - **`GSTube_Mobile_v<version>-arm64-v8a-release.apk`** — Modern 64-bit Android smartphones (recommended)
     - **`GSTube_Mobile_v<version>-armeabi-v7a-release.apk`** — Older 32-bit Android phones
     - **`GSTube_Mobile_v<version>-universal-release.apk`** — Universal fallback (all phone ABIs)
   - **Android TV / Google TV (`GS Tube TV`):**
     - **`GSTubeTV_v<version>-armeabi-v7a-release.apk`** — 32-bit Android TVs, Fire TV Sticks & Mi TV (recommended for most TVs)
     - **`GSTubeTV_v<version>-arm64-v8a-release.apk`** — 64-bit Android TV boxes (Nvidia Shield / Android 12+ TV)
     - **`GSTubeTV_v<version>-universal-release.apk`** — Universal fallback (all TV ABIs)
2. Allow **Install unknown apps** if prompted by Android / Android TV and install the APK.
3. Sign in once via **You -> Settings -> Sign in** (Mobile) or **Who's watching? -> Add account** (TV) to sync your YouTube recommendations, playlists, history, and subscriptions.

---

## Building from Source

```bash
git clone --recursive https://github.com/gstutorial/GS-Tube.git
cd GS-Tube

# Build debug APKs
./gradlew :app:assembleDebug :gs-tube-tv:assembleDebug

# Build signed release APKs (Mobile + Android TV)
./gradlew :app:assembleRelease :gs-tube-tv:assembleRelease
```

---

## Credits & Third-Party Acknowledgements

- **[Gobind Sharma](https://github.com/gstutorial)** — Creator and maintainer of **GS Tube** (Material 3 smartphone UI, Shorts & player UX, gesture controls, channel upload notifications, OTA config/updater integration, and CI release automation).
- **[Yuriy Liskov (`yuliskov`) & SmartTube Contributors](https://github.com/yuliskov/SmartTube)** — Upstream **`SmartTube`** (`MediaServiceCore`, `SharedModules`, `appupdatechecker2`, InnerTube client engine, SponsorBlock/DeArrow/RYD integration, and ExoPlayer SABR patches) under the **MIT License**.
- **[`CodeSculptor/SmarterTube`](https://github.com/CodeSculptor/SmarterTube)** — Initial mobile adaptation reference explored during early architecture audits.
- **Open-Source Media, Community & Android Libraries:**
  - **[Google ExoPlayer (`exoplayer-amzn-2.10.6`)](https://github.com/google/ExoPlayer)** (Apache License 2.0) & FFmpeg/Opus/FLAC/VP9 extensions
  - **[SponsorBlock](https://sponsor.ajay.app/)**, **[DeArrow](https://dearrow.ajay.app/)**, and **[Return YouTube Dislike](https://returnyoutubedislike.com/)**
  - **[Jetpack Compose](https://developer.android.com/jetpack/compose)**, **AndroidX (`Core`, `Lifecycle`, `Media`, `WorkManager`, `Navigation`)**, **Material Components** (Apache License 2.0)
  - **[RxJava / RxAndroid](https://github.com/ReactiveX/RxJava)**, **[OkHttp](https://square.github.io/okhttp/)**, **[Conscrypt](https://conscrypt.org/)**, **[Coil](https://coil-kt.github.io/coil/)**, and **[Guava](https://github.com/google/guava)** (Apache License 2.0)

---

## Legal Disclaimer & Notices

- **Unofficial Independent Client:** **GS Tube** is an independent, open-source, third-party Android client. It is **not** affiliated with, endorsed by, sponsored by, or officially connected with **YouTube**, **Google LLC**, or **Alphabet Inc.**
- **Trademarks:** *YouTube*, the YouTube logo, and related marks are registered trademarks of Google LLC. All third-party product names, logos, and brands are property of their respective owners.
- **Personal & Lawful Use:** No copyrighted audio, video, or proprietary media assets are hosted, bundled, or redistributed in this repository. Users are solely responsible for ensuring their use of this software complies with applicable laws and service terms.

---

## License

This project is released under the [**MIT License**](LICENSE), preserving upstream copyrights from **`yuliskov` (SmartTube)** alongside **`Gobind Sharma` (GS Tube)**. Bundled third-party modules (such as ExoPlayer under Apache-2.0) remain governed by their respective licenses in `repos/SmartTube/`.
