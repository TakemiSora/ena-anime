# ani-gui · Native Android plan

Build a Kotlin app using Jetpack Compose and Material 3 Expressive. The first milestone is a complete trip from typing a title to playing a chosen episode and returning to the same list.

## 0. Toolchain verified

The native debug APK builds in Fedora PRoot and launches on the paired Android phone. See [BUILD.md](BUILD.md). Commit each tested checkpoint locally. Do not push.

## 1. Standalone feasibility checkpoint

Prefer a native Kotlin client with no Termux installation. Keep each provider isolated behind Catalog. The app currently shows only its starter screen.

- [ani-cli 5.2.4 source](https://github.com/pystardust/ani-cli/blob/61606c9c73ef8bdee47fc35f47545d5e94914e48/ani-cli) uses Miruro HTML for search and episode discovery. A Fedora search returned HTTP 403. Synthetic test probes cover the format only. The native Android probe returned HTTP 200 and found 24 records matching the expected field layout. Full parsing and episode lookup remain unverified.
- AniList is an alternative metadata prototype. The live JVM test searched for Frieren and retrieved episode titles for ID 154587. Episode listings can be incomplete. Provider links are not direct media streams.
- Seven tests passed including one live lookup. The signed APK installed and cold-launched. Android networking was verified separately through instrumentation. No playback was attempted.
- Decide whether an independent metadata catalog fits the wrapper goal before proceeding. Keep playback feasibility open until a compatible source is tested. Avoid sending a search to multiple services automatically.

## 2. Design the first screens

- **Search** opens with a prominent search field and recent titles. Use readable text and episode counts where available. Avoid depending on artwork the CLI may lack.
- **Series** puts the primary play action above a sub/dub selector and episode list. Mark the last launched episode. Show playback progress only if the player reports it.
- **Setup** reports catalog and playback availability separately. Show a fix and retry action for each failed check.
- Use [Material 3 Expressive](https://developer.android.com/reference/kotlin/androidx/compose/material3/package-summary) typography, grouped shapes and spring motion for selection changes. Support dynamic color, a fallback palette, light and dark themes and reduced motion.
- Review screenshots with long titles, large fonts, narrow phones and tablets. Check TalkBack labels, contrast and 48 dp touch targets.

## 3. Connect search and episodes

Connect Catalog to the UI and keep playback separate. Build screens against a fake implementation first. Use ViewModels and StateFlow for screen state, cancel stale searches and store preferences in DataStore.

1. Unit-test output parsing against recorded fixtures, including unexpected output and titles with punctuation.
2. Run Compose tests for setup, empty results, retry, episode selection and back navigation.

## 4. Playback feasibility

Test one selected episode, language availability and player compatibility. Verify actual playback separately from a launch.

## 5. Device checks and delivery

On the phone, test denied permissions, offline mode, missing player, rotation and return from playback. Verify a second episode can launch without repeating the search.

Deliver a debug APK with setup instructions, tested versions and known limitations. Defer downloads and embedded playback until the basic flow works reliably.

## Optional agent skills

Start with testing-setup from the [official Android skills catalog](https://github.com/android/skills). Review available Compose skills as screens take shape. Keep design decisions and reference screenshots in the project for future visual checks.
