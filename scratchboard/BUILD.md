# Build ani-gui in this Fedora PRoot checkout

From the project root, start each Bash session with

```bash
source android-env.sh
./gradlew :app:assembleDebug
apksigner verify --verbose app/build/outputs/apk/debug/app-debug.apk
```

The launcher displays the project name as a Compose smoke test. It does not invoke ani-cli yet.

The ignored .android-dev directory contains Corretto 21, Gradle 8.11.1, Android platform 35, Build Tools 35.0.0 and the Gradle cache. Keep it in place. A fresh clone needs its own SDK and JDK. The wrapper pins the Gradle checksum. The build uses AGP 8.9.2 and Kotlin 2.1.21.

For ARM64, the local SDK overlays native build utilities and adb from [android-sdk-tools 37.0.0](https://github.com/lzhiyong/android-sdk-tools/releases/tag/37.0.0). The local Gradle user properties point AAPT2 at this binary and limit workers to three. If moving the checkout, update the absolute AAPT2 path in .android-dev/cache/gradle.properties. Gradle may warn about the experimental override and missing official platform-tools package metadata.

For an already authorized wireless target, set ANDROID_SERIAL to its current IP and connection port. Use only the app package.

```bash
adb -s "${ANDROID_SERIAL:?Set the authorized device first}" install -r app/build/outputs/apk/debug/app-debug.apk
adb -s "${ANDROID_SERIAL:?}" shell am start -W -n dev.anigui/.MainActivity
```

## Phase 1 checks

Run `./gradlew :app:testDebugUnitTest` for offline fixtures. To include the live AniList request, run `ANI_LIVE_TEST=1 ./gradlew :app:testDebugUnitTest --rerun`. This sends a fixed Frieren search and an episode metadata request from the development host. The Phase 1 debug APK SHA-256 was `f4af1996d803de0ce7b4573ff4f03a66e7f061b74d2811e12fe201894813977f`.

### Native HTTP check

With the matching debug app installed, run the dedicated instrumentation probe. This sends one fixed Frieren query to Miruro using Android HTTPS. Only the test APK contains the probe. The current test runner is dedicated to this check.

```bash
./gradlew :app:assembleDebugAndroidTest
adb -s "${ANDROID_SERIAL:?}" install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s "${ANDROID_SERIAL:?}" shell am instrument -w -e live true dev.anigui.test/dev.anigui.CatalogProbe
```

On 2026-12-20 Android returned HTTP 200 and 24 candidate records in 190,750 characters. The test checks field layout within the first 4 million characters. It does not validate every ID, resolve episodes or start playback. Test APK SHA-256 was `2a2bf71bef924054b5a4b6f2079a159af25598813ce2c1cb3a5c7de18d3bcc48`.
