# SINOVA

A custom Android movie & series discovery/streaming app starter built with Kotlin and Jetpack Compose.

## Current status
This repository contains the first Android app foundation and a dark blue / violet SINOVA interface. The catalogue currently uses sample metadata only. Real films, episodes, artwork, subtitles, dubbing and playback sources must be supplied with the appropriate distribution and streaming rights.

## Tech stack
- Kotlin
- Android Gradle Plugin
- Jetpack Compose + Material 3
- Material icons

## Open in Android Studio
1. Open this repository as a project.
2. Allow Gradle sync to finish.
3. Run the `app` configuration on an emulator or Android device.

To build a debug APK:
```bash
./gradlew assembleDebug
``
The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Planned modules
- Home catalogue and search
- Genre filters
- Title details
- Seasons and episodes
- Player with audio/subtitle selection
- Favorites and watch history
- Admin/content API integration

Content delivery and account/admin services will be added in later iterations.
