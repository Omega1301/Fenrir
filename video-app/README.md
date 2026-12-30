# FENRIR Video

A minimal Android video client focused on Facebook Reels and Watch.

## Build

From the repository root:

```bash
./gradlew -p video-app :app:assembleDebug
```

The GitHub Actions workflow `.github/workflows/fenrir-video.yml` builds a debug APK and uploads it as an artifact.

## Current implementation

- Opens Facebook's mobile Reels and Watch experiences in an Android WebView.
- Blocks a small set of known third-party advertising hosts.
- Hides feed cards whose visible labels identify them as sponsored or promoted.
- Tracks HTML video playback and exposes Android media notification controls.
- Requests Picture-in-Picture while a video is playing and the app is backgrounded.

## Important limitations

Facebook can change its web interface, labels, login restrictions, and video delivery at any time. First-party sponsored content may not always be detectable. Background playback and PiP depend on Facebook's current player behavior and Android device restrictions. This app does not bypass Facebook authentication, paywalls, or access controls.
