# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build & Test Commands

```bash
# Build the project
./gradlew assembleDebug

# Run unit tests
./gradlew test

# Run a single unit test class
./gradlew testDebugUnitTest --tests "com.samsung.android.contentintelligence.ExampleUnitTest"

# Run instrumented tests (requires connected device/emulator)
./gradlew connectedAndroidTest

# Install debug APK on connected device
./gradlew installDebug
```

## Architecture

This is an Android app that monitors file changes in the device's Download folder using two detection methods: a real-time MediaStore ContentObserver and periodic polling (3-second interval). Built with Kotlin, Jetpack Compose UI, and a foreground service.

### Key packages under `app/src/main/java/com/samsung/android/contentintelligence/`

- **`observer/`** — Core monitoring logic
  - `FileObserverService` — Foreground service (dataSync type) that runs both ContentObserver and polling. Queries MediaStore for file metadata and diffs snapshots to detect creation, deletion, rename, and modification events. Deduplicates when both methods detect the same change.
  - `ObserverState` — Singleton with `StateFlow<Boolean>` (observing status) and `StateFlow<List<FileChangeEvent>>` (event history). Shared between service and UI.
  - `FileChangeEvent` — Data class with `ChangeType` (CREATED_NEW, RENAMED, UPDATED, DELETED) and `DetectionSource` (CONTENT_OBSERVER, POLLING, BOTH) enums.

- **`settings/`** — `AppPreferences` wraps SharedPreferences to persist toggle state for each detection method.

- **`MainActivity`** — Entry point. Handles runtime permissions (READ_MEDIA_*, POST_NOTIFICATIONS, MANAGE_EXTERNAL_STORAGE), starts/stops the foreground service, and displays the Compose UI.

- **`SettingsActivity`** — Compose screen for toggling ContentObserver and polling on/off.

- **`ui/theme/`** — Material3 theme configuration.

### Data flow

1. `MainActivity` starts `FileObserverService` as a foreground service
2. Service registers a ContentObserver on `MediaStore.Files` and/or starts a polling coroutine based on `AppPreferences`
3. Detected changes are diffed against previous snapshots and posted to `ObserverState` as `FileChangeEvent`s
4. UI collects from `ObserverState` StateFlows to render status and event list

### Build configuration

- **minSdk 31**, targetSdk 36, compileSdk 36, Java 11 target
- Compose enabled via Compose BOM 2024.09.00
- Gradle 9.0.0-rc01, AGP 9.0.0-rc01, Kotlin 2.0.21
- Version catalog at `gradle/libs.versions.toml`
