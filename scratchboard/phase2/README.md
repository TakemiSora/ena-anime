# Phase 2 · Interface preview

The launcher uses MaterialExpressiveTheme, a violet fallback palette, optional Android dynamic color and original landscape illustrations. The preview filters five sample titles. Save and appearance changes are session-only. The player is disabled until integration.

Four connected tests passed on the paired phone. They cover discovery, search with no matches, clearing, saving, back navigation, episode and audio choices, dynamic color and adaptive layouts. Dark-mode review exposed black headings and icons. Applying the theme surface content color fixed them. The tests simulated density and font scale inside the app. Actual tablet hardware, TalkBack, reduced motion and rotation with a keyboard remain unchecked.

[Discover](home.png) · [Series](series.png) · [Dynamic color](dynamic.png) · [320 dp at 200%](large.png) · [900 dp](wide.png)

These are downscaled app-only captures for review. The UI test runner is separate from the live playback probe. With the build environment loaded and ANDROID_SERIAL set to the authorized phone, use

```bash
./gradlew -PuiTests :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest
adb -s "${ANDROID_SERIAL:?}" install -r app/build/outputs/apk/debug/app-debug.apk
adb -s "${ANDROID_SERIAL:?}" install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s "${ANDROID_SERIAL:?}" shell am instrument -w -e class dev.anigui.InterfaceTest dev.anigui.test/androidx.test.runner.AndroidJUnitRunner
```

Debug APK SHA-256 `564763d2d514bba902238a4ffd8bd483195262fe2a96f01df769ebeef1f661b5`
