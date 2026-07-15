# ShareApp

ShareApp is a file-transfer project with a desktop codebase and an Android client for sending and receiving files on a local network.

## Repository Layout

- `android/` - Android app module
- `src/` - desktop Java/Kotlin sources
- `gradle/` - Gradle wrapper files
- `pom.xml` - Maven build definition for the desktop sources

## Requirements

- JDK 17
- Android Studio or the Android SDK for the mobile module
- Gradle Wrapper included in the repository

## Build Android App

```bash
./gradlew :android:app:assembleDebug
```

On Windows PowerShell:

```powershell
./gradlew.bat :android:app:assembleDebug
```

## Notes

- `local.properties` is intentionally ignored because it is machine-specific.
- Generated folders such as `build/`, `target/`, and `.gradle/` should not be committed.