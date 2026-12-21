# ani-gui · Native Android plan

Build a Kotlin app using Jetpack Compose and Material 3 Expressive. The first milestone is a complete trip from typing a title to playing a chosen episode and returning to the same list.

## 0. Toolchain verified

The native debug APK builds in Fedora PRoot and launches on the paired Android phone. See [BUILD.md](BUILD.md). Commit each tested checkpoint locally. Do not push.

## 1A. Standalone feasibility checkpoint

Prefer a native Kotlin client with no Termux installation. Keep each provider isolated behind Catalog. The app now searches Miruro on submission.

- The standalone Kotlin backend follows [ani-cli 5.2.4](https://github.com/pystardust/ani-cli/blob/61606c9c73ef8bdee47fc35f47545d5e94914e48/ani-cli) for Miruro search and playback discovery. AniList remains a separate metadata prototype.

## 1B. Native playback proof

- The device parsed 24 matches, identified Frieren by AniList ID 154587 and found all 28 episodes. Episode 1 yielded 12 sub and 8 dub candidates. With server-supplied playback headers, Media3 decoded video in both modes on two runs.
- Offline tests cover malformed responses, retries, fractional episode labels, source filtering and language preservation. See BUILD.md for the live test.
- This proves feasibility for one episode. Phase 4A verified the visible controls. Audible language, subtitle rendering and long playback still need testing. No Termux or external player is required for this path.

## 2. Preview installed and tested

See [device checks](phase2/README.md). Live service status and recovery move to Phase 3. Phase 3C replaces the session-only preview settings.

- **Search** opens with a prominent search field and recent titles. Use readable text and episode counts where available. Avoid depending on artwork the CLI may lack.
- **Series** puts the primary play action above a sub/dub selector and episode list. Mark the last launched episode. Show playback progress only if the player reports it.
- **Setup** reports catalog and playback availability separately. Show a fix and retry action for each failed check.
- Use [Material 3 Expressive](https://developer.android.com/reference/kotlin/androidx/compose/material3/package-summary) typography, grouped shapes and spring motion for selection changes. Support dynamic color, a fallback palette, light and dark themes and reduced motion.
- Review screenshots with long titles, large fonts, narrow phones and tablets. Check TalkBack labels, contrast and 48 dp touch targets.

## 2B. Motion and interaction polish complete

Compact layouts use shared artwork, slide and fade navigation, and seekable predictive back. Wide layouts keep both panes visible. Search focus, filtered rows, save presses, language and episode choices use Material motion. Settings contains a loading preview for the future network state. See [motion QA](phase2/README.md).

## 3A. Live search and metadata

Search runs after 500 ms without a meaningful edit. Explicit submissions run immediately. Discover opens catalog recommendations directly by series ID. Clearing cancels pending searches. SearchModel owns the submitted query, current results, selection and library updates. Miruro IDs distinguish duplicates. Display format, year and episode counts only when provided. Episode selection is covered in 3B.

## 3B. Episodes and language verified

The phone displayed [28 episodes](phase3b/episodes.png) for Frieren. [Episode 2](phase3b/selected.png) retained Dub. The app checks the sources listed for each selection without starting playback. Recovery tests covered a fractional episode, missing language, malformed list, late responses and retry. Selections last while viewing the series. Phase 3C retains explicit audio choices.

## 3C. Persistence verified

Preferences DataStore keeps favorites, the last 20 distinct opened series, dynamic color and preferred audio in private non-backup storage. The History tab lists series by most recent opening from Discover, Saved or History. Searches alone do not add entries. The migration drops the previous query list while retaining favorites and the pause setting. Remove individual entries or clear the list from History. Settings can pause recording. The last explicit audio selection becomes the default until changed or reset to Auto.

## 4. Playback

- 4A verified. The embedded Media3 player resolves fresh sources for the selected episode and language, supports pause, seek, skip and replay, and returns to the series without changing the selection. The phone test used muted Dub playback for Frieren episode 1.
- 4B verified. The player shows provider subtitles through Media3, has a subtitle Off option, offers supported resolutions and audio tracks, lets you switch Sub/Dub and adjust player volume, and has fullscreen controls. The phone test confirmed live video, resolution selection and subtitle toggling. Actual spoken language and caption text were not checked by ear or reading.

- 4C implemented. Resume the selected episode from its saved position. Next follows catalog order and keeps the audio preference. History controls also manage progress. Unit tests passed. Connected playback and retry tests passed. The live test resumed episode 1 and started episode 2 in Sub mode using an in-memory library. Persistence across process restarts remains unverified.

## 5. Delivery

- 5A measured. Reused mountain geometry and batched tree drawing. Frame duration and sampled memory improved. Missed deadlines stayed near 3%. See [benchmark results](BUILD.md#phase-5a).
- 5B verified on debug. See [device checks](BUILD.md#phase-5b) for coverage and limitations.
- 5C. Finish release polish, packaging and documentation. Downloads are outside the initial release.

## Discover and artwork

The live Miruro airing list supplies up to four swipeable featured picks and the remaining Airing now rows. Picks favor banners and shuffle on launch or manual refresh. The feed uses catalog data and does not personalize by history. Search stays available when recommendations fail.

Wide cards prefer banners and rows prefer covers. Artwork is sampled to size with three concurrent downloads and a 16 MiB memory cache. Landscape illustrations remain loading and error fallbacks. Saved and recent entries store artwork URLs. Opening an older entry can resolve its artwork via an exact series ID match in title search.
