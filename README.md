# FENRIR Manager

A private Play Store-style Android app vault with a dark Nordic / Norse mythology-inspired interface (`com.fenrir.manager`).

## Architecture Overview
- **UI**: Kotlin + Jetpack Compose + Material 3 + Navigation Compose (edge-to-edge for Android 13–16 / Realme P4 Power 5G)
- **Theme Engine**: 5 Nordic theme presets, 7 accent colors, procedural Canvas wallpapers + custom image wallpaper with dim scrim, font/scale/density controls, 4 switchable launcher icons (`<activity-alias>`), JSON preset save/restore
- **Home Dashboard**: Fenrir wolf crest, live backend/vault status, installed & update counts, featured carousel, categories, recently updated & added apps
- **Private App Store**: Searchable, filterable, sortable catalogue with dedicated App Detail screens (screenshots gallery + fullscreen viewer, changelog, release history, SHA-256 card)
- **APK Management**: Real SAF `.apk` import + metadata & icon extraction (`PackageManager.getPackageArchiveInfo`), OkHttp streaming downloader with live progress/speed/cancel/retry, SHA-256 integrity verification (blocks install on mismatch), official Android `FileProvider` + `ACTION_VIEW` installer, `REQUEST_INSTALL_PACKAGES` settings prompt, installed version comparison
- **Admin Panel**: Owner passcode setup/unlock protected by PBKDF2WithHmacSHA256 + lockout cooldown, Android Keystore-encrypted API Bearer token, app CRUD, APK/icon/screenshot pickers, new release publisher, category manager, catalogue JSON import/export, backend configuration, announcement broadcaster
- **Notifications**: Android 13+ runtime permission, 3 notification channels, in-app notification center, WorkManager periodic background update checks, preferences & test alert button
- **Backend Options**: Local Vault (works immediately), Remote HTTPS `catalogue.json`, GitHub Releases feed, or optional Supabase/custom HTTPS API. See [`backend/README.md`](backend/README.md).

## Automated Build
GitHub Actions (`.github/workflows/android-build.yml`) runs on every push to `rewrite`, executes unit tests (`testDebugUnitTest`), builds `app-debug.apk`, and uploads the APK artifact.
