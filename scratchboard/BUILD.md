# Build ani-gui in this Fedora PRoot checkout

From the project root, start each Bash session with

```bash
source android-env.sh
./gradlew :app:assembleDebug
apksigner verify --verbose app/build/outputs/apk/debug/app-debug.apk
```

The launcher opens Discover. Suggestions and submitted searches query Miruro. The playback probe is separate.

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

With the matching debug app installed, run the dedicated instrumentation probe. This searches Miruro for Frieren, loads the first episode and briefly decodes sub and dub video offscreen with Media3 muted. It uses network data. Only the test APK contains the probe. The current test runner is dedicated to this check.

```bash
./gradlew :app:assembleDebugAndroidTest
adb -s "${ANDROID_SERIAL:?}" install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s "${ANDROID_SERIAL:?}" shell am instrument -w -e live true dev.anigui.test/dev.anigui.CatalogProbe
```

Phase 1B passed on the paired phone. The probe requires at least three decoded frames and one second of playback progress in each mode. It does not listen to audio or check subtitle text. The app and test APK must come from the same build. Install the app first using the instructions above.

- App SHA-256 `d789bfa178c3c28893ab17e8fcb40e709eecb1faa193d8429880ea1936a86a19`
- Test SHA-256 `5446b26d90152b092ae8e2b6dc3a11135a28b4702832077b806b5fcd23e6ce65`

## Phase 3A phone checks

Use the [UI test build and install commands](phase2/README.md). Keep the app visible and the phone unlocked. Add the live search flag for the fixed Frieren request and metadata check.

```bash
adb -s "${ANDROID_SERIAL:?}" shell am instrument -w -e liveSearch true -e class dev.anigui.InterfaceTest dev.anigui.test/androidx.test.runner.AndroidJUnitRunner
```

The other UI tests use local fixtures. Search results show generated landscape placeholders. Phase 3C added persistent storage.

Debug APK SHA-256 `4f93e949b421abfb855b44c9e8b497c2004224d2907a510e469a3cf8f0f3da1e`

## Phase 3B

Use the same UI build and liveSearch command as 3A. The nine phone tests now include live episode availability for Frieren episodes 1 and 2, scrolling to episode 28, and a fixture for failed episode lookup and retry. No media is played by this UI suite.

Debug APK SHA-256 `712409a6a5f2da8ae71de0e5ba6691987d640f43871d656c8e57d49f026606fa`

### Search while typing

The liveSearch UI test types Frieren without submitting. Local virtual-clock tests verify the 500 ms delay, clearing, immediate submission and duplicate suppression. The updated debug APK SHA-256 is `c1736aee5534a879b25b998f94e69bf0f06f8d802206cb9f7ab8363eb529eab2`.

## Phase 3C

The UI suite uses in-memory fixtures for library changes. Build and install the UI test APK as above. Run the following two instrumentation sessions in sequence to verify the disk round trip. They use a dedicated restart-test file and leave the normal library untouched.

```bash
for action in write read; do
    adb -s "${ANDROID_SERIAL:?}" shell am instrument -w -e libraryTest "$action" -e class dev.anigui.RestartTest dev.anigui.test/androidx.test.runner.AndroidJUnitRunner
done
```

Debug APK SHA-256 `d730a922a6eb7a16d9926841f71433d0c2b1048df7a123ee34a3c573585b148d`

## Phase 4A

Build and install both APKs with the UI runner as in Phase 2. Use the following command for the connected suite. The live playback test streams a video with the test player muted and uses an in-memory library.

```bash
adb -s "${ANDROID_SERIAL:?}" shell am instrument -w -e liveSearch true -e livePlayback true -e class dev.anigui.InterfaceTest dev.anigui.test/androidx.test.runner.AndroidJUnitRunner
```

All 13 tests passed. The live test checks first-frame rendering, elapsed time, pause, forward seek, resume controls and return to the selected episode and mode. A separate fixture checks retry and exit on lookup failure. Actual audio and subtitle content were not verified.

Debug APK SHA-256 `121667658088c997849bd8471139f4491f306933f7f4f623e339633c8a09e7e3`

## Phase 4B

The latest UI suite passed 13 tests, including live playback. It entered and exited fullscreen, selected an advertised resolution, toggled subtitles, changed from Dub to Sub, and returned to the selected episode. Playback ran muted. Unit tests include provider scoped caption parsing. The currently tested Frieren stream exposed caption entries through its provider data and Media3 exposed its video quality tracks.

Debug APK SHA-256 `1863e2ccb10c016a49b05fd0bceb8589600a657c2b4ba448d626bac2f3677478`

## Phase 5A

Use the separate non-debuggable benchmark variant with debug signing and ART speed compilation. This measurement excludes R8. The offline environment lacked lint-gradle 31.9.2, so the local benchmark command skips lint. Run release lint separately before delivery.

```sh
source android-env.sh
./gradlew --offline -PuiTests -PmeasureFrames :app:packageBenchmark :app:assembleBenchmarkAndroidTest -x :app:lintVitalBenchmark
adb -s "$ANDROID_SERIAL" install -r app/build/outputs/apk/benchmark/app-benchmark.apk
adb -s "$ANDROID_SERIAL" install -r app/build/outputs/apk/androidTest/benchmark/app-benchmark-androidTest.apk
adb -s "$ANDROID_SERIAL" shell cmd package compile -m speed -f dev.anigui.benchmark
adb -s "$ANDROID_SERIAL" shell am instrument -w -e class dev.anigui.InterfaceTest#navigationFrames dev.anigui.benchmark.test/androidx.test.runner.AndroidJUnitRunner
```

Set ANDROID_SERIAL to the test device and repeat the final command three times. On the Edge 50 Fusion each run warmed up twice and measured six round trips between local search results and details at 390 dp.

| Artwork | Frames | Missed deadlines | Median of p50 (ms) | Median of p95 (ms) | Median final PSS (KiB) |
| --- | ---: | ---: | ---: | ---: | ---: |
| Original | 763 | 22 | 7.36 | 9.79 | 128658 |
| Batched | 758 | 23 | 6.77 | 8.99 | 124670 |

Window FrameMetrics measures frame duration. These runs do not establish the display refresh rate or sustained playback performance. PSS includes instrumentation and varies between launches. The browse and save test also passed on the updated benchmark build.

## Phase 5B

The Edge 50 Fusion debug run completed InterfaceTest with liveSearch and livePlayback enabled. Fifteen UI cases passed and the benchmark-only case was skipped. Local JVM tests had 22 passes and one skip. RestartTest passed in separate write and read instrumentation processes using an isolated DataStore file, including positions for two episodes.

Coverage included the 48 dp Back control and reachable Play action at 320 dp and 200% text, compact to wide and back at fixed density with reduced navigation motion, indeterminate loading semantics, simulated offline search and retry, and live playback with advancing time after landscape and portrait rotation. The tests used app fixtures for network failure and reduced motion. System settings were unchanged. Manual TalkBack and physical network disconnection were not tested.
