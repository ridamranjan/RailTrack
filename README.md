# RailTrack

RailTrack is a Kotlin and Jetpack Compose app for searching and tracking Indian Railways trains.

<img src="app/src/main/res/mipmap-xxxhdpi/ic_railtrack_round.webp" width="96" alt="RailTrack launcher logo">

- Search stations by name or code and trains by name or number.
- Select a suggestion to fill a search field, or swap the origin and destination.
- Reuse up to five recent searches stored on the device.
- Search for services between two stations or open a train to see its route, timetable, and available live information.
- Use the bundled directory and previously cached railway responses when connectivity is limited.

The bundled directory contains 8,965 stations and 5,298 trains. A configured backend supplies live and uncached results.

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

## Configure the railway backend

Set the HTTPS origin of your RailTrack Worker in the ignored root `local.properties`:

```properties
railtrack.apiOrigin=https://railtrack.example.com
```

CI can set `RAILTRACK_API_ORIGIN` as an environment variable. It takes precedence over the local property. The origin is included in the APK because the Android client needs it to reach the Worker. Keep all API tokens and upstream credentials in [Cloudflare Worker secrets](https://developers.cloudflare.com/workers/configuration/secrets/). Without an origin, the offline directory and existing cached results remain available.

The [Worker guide](cloudflare/README.md) describes the bindings, credential handling, and backend tests.

## Android startup branding

`RailTrackActivity` installs Android's system splash with the adaptive launcher mark and navy background. The Compose splash uses [the railway illustration](app/src/main/res/drawable-nodpi/railtrack_splash_art.webp).

## Data and license

The railway directory is a snapshot and may omit newer services or station name changes. See the [railway data notice](app/src/main/assets/railway/NOTICE.txt) for sources and attribution.

RailTrack is released under the [MIT License](LICENSE.md).
