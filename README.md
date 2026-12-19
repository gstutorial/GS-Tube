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

**GS Tube** (`com.gstube.mobile`) is an independent, touch-first Android smartphone client built around a modern mobile video experience while keeping the battle-tested [`SmartTube`](https://github.com/yuliskov/SmartTube) streaming and InnerTube engine cleanly separated as an unmodified upstream submodule (`repos/SmartTube`).

- **Built by:** **Gobind Sharma**
- **Core Streaming Engine:** [`yuliskov/SmartTube`](https://github.com/yuliskov/SmartTube) (`MediaServiceCore` + `exoplayer-amzn-2.10.6` with SABR/DASH/HLS)
- **Package IDs:** `com.gstube.mobile` (Mobile) · `com.gstube.tv` (Android TV)
- **Privacy:** [Privacy Policy](PRIVACY.md) — zero developer telemetry, zero ad SDKs, on-device OAuth tokens only.
- **Automated Updates:** Automated 6-hour upstream sync, OTA client config delivery (`gs_remote_config.json`), and in-app signed APK upgrade popups for both Mobile (`update.json`) and TV (`update_tv.json`) via GitHub Actions.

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
- **Profile Picker & GS Kids Mode:** Cold-start `Who's watching?` profile picker supporting multiple Google accounts plus customizable child profiles (`GS Kids`) with custom names, mascot avatars, and age tiers.
- **TV-First Navigation & Playback:** Leanback D-Pad optimized sidebar (**Search** with TV QWERTY keyboard & Voice Search, **Home**, **Music** with auto-resume off & Up Next queue, **Kids**, **News** localized by Country & State, **Shorts**, **Subscriptions**, **Library**, **Live**, **Gaming**, **Podcasts**), high-quality ExoPlayer/SABR playback, infinite related rows, repeat modes, background audio, Picture-in-Picture, and local Wi-Fi phone media controls.

### Automated Upstream Sync & OTA Updates
- **Layer 1 — Instant OTA Engine Config (`RemoteConfigManager`):** Mobile and TV fetch [`gs_remote_config.json`](gs_remote_config.json) on startup (3-hour cache TTL) so routine YouTube InnerTube client version / API key updates roll out automatically without requiring an APK reinstall.
- **Layer 2 — In-App Release Popups (`UpdateManager`):**
  - **Mobile (`update.json`):** Checks [`update.json`](update.json) automatically on startup whenever upstream SmartTube commits trigger a new signed `GSTube-arm64-v8a-release.apk` / `GSTube-release.apk` build on GitHub Releases.
  - **Android TV (`update_tv.json`):** Checks [`update_tv.json`](update_tv.json) automatically on startup (ABI-aware `armeabi-v7a`, `arm64-v8a`, and universal `GSTubeTV-release.apk`) and shows a D-Pad focusable update popup on TV whenever SmartTube API or TV fixes ship.
- **CI/CD Sync Pipeline ([`sync-and-release.yml`](.github/workflows/sync-and-release.yml)):** Runs every 6 hours to fetch new `yuliskov/SmartTube` commits recursively, update client config values, compile both `:app:assembleRelease` and `:gs-tube-tv:assembleRelease`, and publish a signed GitHub Release—or automatically open a GitHub Issue if an upstream API refactor breaks compilation.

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

1. Download from [**GitHub Releases**](https://github.com/gstutorial/GS-Tube/releases/latest):
   - **Android Mobile:** **`GSTube-arm64-v8a-release.apk`** (recommended for modern 64-bit phones) or **`GSTube-release.apk`** (universal).
   - **Android TV:** **`GSTubeTV-armeabi-v7a-release.apk`** (32-bit Android TVs/sticks), **`GSTubeTV-arm64-v8a-release.apk`** (64-bit Android TVs), or **`GSTubeTV-release.apk`** (universal).
2. Allow **Install unknown apps** if prompted by Android and install the APK.
3. Open **You -> Settings -> Sign in** once to link your YouTube account for personalized Home, Music, Shorts, and Subscription feeds.

---

## Building from Source

```bash
git clone --recursive https://github.com/gstutorial/GS-Tube.git
cd GS-Tube

# Build debug APK
./gradlew :app:assembleDebug

# Build signed release APKs (Mobile + TV)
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
