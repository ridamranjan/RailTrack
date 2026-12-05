# RailTrack

RailTrack is an Android app for looking up Indian Railways stations and trains. It is built with Kotlin and Jetpack Compose.

- Search stations by name or code and trains by name or number.
- Select a suggestion to fill a search field, or swap the origin and destination.
- Reuse up to five recent searches stored on the device.

The app bundles an offline directory of 8,965 stations and 5,298 trains. **Show Trains** and **Search** currently show placeholder feedback.

## Build and test

Open the project in Android Studio with Android SDK Platform 37 installed and JDK 25 available for Gradle. RailTrack runs on Android 8.0 (API 26) and later.

On Windows, run this command from the project root.

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
```

On macOS or Linux, use the Unix wrapper from the project root.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Data and license

The railway directory is a snapshot and may omit newer services or station name changes. See the [railway data notice](app/src/main/assets/railway/NOTICE.txt) for sources and attribution.

RailTrack is released under the [MIT License](LICENSE.md).
