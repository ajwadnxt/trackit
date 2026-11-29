# Trackit
Offline Android tracker (Kotlin, Jetpack Compose, Room). No network permission.

## Build
1. Install Android Studio or JDK 17 + Gradle 8.9, then run once: `gradle wrapper --gradle-version 8.9` and commit `gradlew`, `gradlew.bat`, `gradle/`.
2. `./gradlew assembleRelease` -> `app/build/outputs/apk/release/`

## Publish
- GitHub: push to `main`; Actions builds the APK. Tag `v1.0.0` + create a release to attach it.
- F-Droid: add a LICENSE file, tag `v1.0.0`, then open a merge request to gitlab.com/fdroid/fdroiddata with `metadata/com.ajwadnxt.trackit.yml`.
