# Privacy Policy — GS Tube

**Last Updated:** December 2026

**GS Tube** (`com.gstube.mobile`) is a free, open-source Android client built by **Gobind Sharma** using the [`SmartTube`](https://github.com/yuliskov/SmartTube) (`MediaServiceCore`) engine.

## Data Handling & Account Security
- **No Telemetry or Analytics:** GS Tube does not include third-party advertising SDKs, analytics trackers, or crash-reporting servers operated by the developer.
- **On-Device OAuth Sign-In:** When you sign in to personalize your Home, Music, Subscriptions, and Shorts feeds, authentication runs directly via YouTube's official OAuth device-code flow (`yt.be/activate` / `google.com/device`). GS Tube never sees or stores your Google password, and OAuth tokens remain solely in private app storage on your device.
- **Local App Storage:** App preferences, search history, notification channel mutes, and resume timestamps are stored locally on your device. Clearing local history in **Settings -> Clear watch & search history** preserves your Google/YouTube account watch history unless you explicitly opt in to remote deletion.
- **Optional Community Integrations:** When enabled in Settings, SponsorBlock, DeArrow, and Return YouTube Dislike fetch video segment/title/dislike metadata using the video ID.
- **OTA Config & Update Checks:** On startup, GS Tube checks [`gs_remote_config.json`](https://raw.githubusercontent.com/gstutorial/GS-Tube/main/gs_remote_config.json) and [`update.json`](https://raw.githubusercontent.com/gstutorial/GS-Tube/main/update.json) on GitHub to keep engine parameters and APK releases current; no personal device or account identifiers are transmitted.
