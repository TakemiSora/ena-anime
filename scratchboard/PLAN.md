# ani-gui · Native Android plan

Build a Kotlin app using Jetpack Compose and Material 3 Expressive. The first milestone is a complete trip from typing a title to playing a chosen episode and returning to the same list.

## 1. Prove the wrapper works

- Check the Fedora PRoot host architecture, JDK, Android SDK and Gradle build tools. Build and install a minimal debug APK on the Android device before committing to this build environment.
- Start with the [upstream Android setup](https://github.com/pystardust/ani-cli#android) using Termux and an external player. Keep Fedora as the development environment. A standalone runtime remains an open question.
- Pin an ani-cli release. Inspect prompts and output for zero, one and multiple matches. Prototype the Termux RUN_COMMAND intent and check permission and result handling. Pass search text as a separate argument, never as shell code.
- Prove that the app can list matches and episodes and launch playback without terminal interaction. Test sub/dub, quality and streams requiring a referrer. If interactive prompts block automation, assess a small versioned helper returning structured data. Document maintenance and licensing implications before distributing changes.

## 2. Design the first screens

- **Search** opens with a prominent search field and recent titles. Use readable text and episode counts where available. Avoid depending on artwork the CLI may lack.
- **Series** puts the primary play action above a sub/dub selector and episode list. Mark the last launched episode. Show playback progress only if the player reports it.
- **Setup** checks Termux, ani-cli and the player individually. Show a fix and retry action for each failed check.
- Use [Material 3 Expressive](https://developer.android.com/reference/kotlin/androidx/compose/material3/package-summary) typography, grouped shapes and spring motion for selection changes. Support dynamic color, a fallback palette, light and dark themes and reduced motion.
- Review screenshots with long titles, large fonts, narrow phones and tablets. Check TalkBack labels, contrast and 48 dp touch targets.

## 3. Connect and verify

Define an AnimeBackend interface for setup checks, search, episode listing and playback. Build screens against a fake implementation first. Use ViewModels and StateFlow for screen state, cancel stale searches and store preferences in DataStore.

1. Unit-test output parsing against recorded fixtures, including unexpected output and titles with punctuation.
2. Run Compose tests for setup, empty results, retry, episode selection and back navigation.
3. On the phone, test denied permissions, offline mode, missing player, rotation and return from playback. Verify a second episode can launch without repeating the search.
4. Deliver a debug APK with setup instructions, tested versions and known limitations. Defer downloads and embedded playback until the basic flow works reliably.

## Optional agent skills

Start with testing-setup from the [official Android skills catalog](https://github.com/android/skills). Review available Compose skills as screens take shape. Keep design decisions and reference screenshots in the project for future visual checks.
