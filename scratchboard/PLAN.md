# ani-gui · Native Android plan

Build a Kotlin app using Jetpack Compose and Material 3 Expressive. The first milestone is a complete trip from typing a title to playing a chosen episode and returning to the same list.

## 0. Toolchain verified

The native debug APK builds in Fedora PRoot and launches on the paired Android phone. See [BUILD.md](BUILD.md). Commit each tested checkpoint locally. Do not push.

## 1A. Standalone feasibility checkpoint

Prefer a native Kotlin client with no Termux installation. Keep each provider isolated behind Catalog. The app currently shows an interactive sample catalog.

- The standalone Kotlin backend follows [ani-cli 5.2.4](https://github.com/pystardust/ani-cli/blob/61606c9c73ef8bdee47fc35f47545d5e94914e48/ani-cli) for Miruro search and playback discovery. AniList remains a separate metadata prototype.

## 1B. Native playback proof

- The device parsed 24 matches, identified Frieren by AniList ID 154587 and found all 28 episodes. Episode 1 yielded 12 sub and 8 dub candidates. With server-supplied playback headers, Media3 decoded video in both modes on two runs.
- Offline tests cover malformed responses, retries, fractional episode labels, source filtering and language preservation. See BUILD.md for the live test.
- This proves feasibility for one episode. Audible language, subtitle rendering, long playback and visible controls still need testing. No Termux or external player is required for this path.

## 2. Preview installed and tested

See [device checks](phase2/README.md). Live service status and recovery move to Phase 3. Saved titles and dynamic color are session-only.

- **Search** opens with a prominent search field and recent titles. Use readable text and episode counts where available. Avoid depending on artwork the CLI may lack.
- **Series** puts the primary play action above a sub/dub selector and episode list. Mark the last launched episode. Show playback progress only if the player reports it.
- **Setup** reports catalog and playback availability separately. Show a fix and retry action for each failed check.
- Use [Material 3 Expressive](https://developer.android.com/reference/kotlin/androidx/compose/material3/package-summary) typography, grouped shapes and spring motion for selection changes. Support dynamic color, a fallback palette, light and dark themes and reduced motion.
- Review screenshots with long titles, large fonts, narrow phones and tablets. Check TalkBack labels, contrast and 48 dp touch targets.

## 2B. Motion and interaction polish complete

Compact layouts use shared artwork, slide and fade navigation, and seekable predictive back. Wide layouts keep both panes visible. Search focus, filtered rows, save presses, language and episode choices use Material motion. Settings contains a loading preview for the future network state. See [motion QA](phase2/README.md).

## 3. Connect search and episodes

Connect the Miruro backend to the UI and keep playback separate. Build screens against a fake implementation first. Use ViewModels and StateFlow for screen state, cancel stale searches and store preferences in DataStore.

1. Unit-test output parsing against recorded fixtures, including unexpected output and titles with punctuation.
2. Run Compose tests for setup, empty results, retry, episode selection and back navigation.

## 4. Player interface and playback verification

Test one selected episode, language availability and player compatibility. Verify actual playback separately from a launch.

## 5. Device checks and delivery

On the phone, test denied permissions, offline mode, missing player, rotation and return from playback. Verify a second episode can launch without repeating the search.

Deliver a debug APK with setup instructions, tested versions and known limitations. Downloads are outside the initial release.

## Optional agent skills

Start with testing-setup from the [official Android skills catalog](https://github.com/android/skills). Review available Compose skills as screens take shape. Keep design decisions and reference screenshots in the project for future visual checks.
