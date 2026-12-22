# ani-gui design guide · After the credits

The experimental branch is `experimental/after-the-credits`. Build the side-by-side preview with `./gradlew -PreleasePreview -Pcredits :app:assembleRelease` after loading the [Android environment](BUILD.md). Install the result as **ani-gui Credits** (`dev.anigui.credits`). It has its own history, preferences and downloads. The normal release preview uses the same APK output path, so check the package in output-metadata.json before installing.

This guide describes the design target. The experiment uses custom Compose layouts with Material components for controls and accessibility. The original [native Android plan](PLAN.md) documents the baseline.

## The idea

Design for someone who has just finished an episode in a dim room. They should be able to find the next one by shape and position, even if the artwork changes completely. Borrow the quiet margins, strong titles and small numbered sections of a printed film programme. Let the player feel like a set of physical transport controls.

Keep the violet play mark from the launcher. Give it one job throughout the app. **Violet shows where playback will start.** A thin violet line under a poster marks the saved position. The same line sits under a partially watched episode number and becomes the timeline in the player. A check marks completion only when playback actually ended.

## First impression

On a returning viewer’s phone, start with the last unfinished episode. Give its artwork the full width of the page, with a quiet strip of solid colour below for the title and action. A new viewer gets a real, currently featured series in that space, with “View series” in place of Resume. Keep search one tap away.

Example with fictional content, at 390 dp wide:

~~~text
  ani-gui                         ↓    ⚙
  ⌕  Search anime                      

┌──────────────────────────────────────┐
│                                      │
│          wide series artwork         │
│                                      │
└━━━━━━━━━━━━━━────────────────────────┘
  Night Train to Aster
  Episode 07     09:12 / 24:00
  [ ▶  Resume episode 7 ]    Episodes ›

  Airing now                     See all
  ┌──────────┐ ┌──────────┐ ┌──────────┐
  │          │ │          │ │          │
  │  poster  │ │  poster  │ │  poster  │
  └──────────┘ └──────────┘ └──────────┘
  Glass Sea    Second Sun   Signal Hill

     Discover        Saved       History
~~~

This is a hierarchy sketch. Draw the artwork edge to edge without the diagram’s border. Avoid a second hero, auto-advancing banners, floating badges over faces, and a container around every section. Show “See all” only when there is more to open.

## Visual vocabulary

| Role | Night | Day | Use |
| --- | --- | --- | --- |
| Canvas | #101016 | #FAF8FC | Continuous background |
| Raised surface | #20202B | #EFEDF5 | Open tools, menus and selected rows |
| Main text | #F6F3FC | #191721 | Titles, body and icons |
| Secondary text | #B9B6C8 | #575265 | Metadata and timestamps |
| Play accent | #C8ACFF | #6035A8 | Play, current episode and progress |
| Text on accent | #231139 | #FFFFFF | Primary action label |
| Error | #FFB4A8 | #9E3029 | Pair with an explanation and recovery action |

- Use the system sans family with native Japanese glyph fallback. Set series titles at 30/36 sp bold, section titles at 20/26 semibold, body at 16/23, controls at 15/20 medium and metadata at 13/18. Use tabular digits for clocks, episode numbers and percentages. Keep original title casing.
- Use a 4 dp spacing unit. Start with 20 dp phone gutters, 12 dp poster gaps, 8 dp between related labels and 28 dp between sections. Align the search field, title, play action and section headings on one vertical line.
- Give posters 8 dp corners, an action 14 dp corners and a floating panel 20 dp corners. Reserve circles for single icons. Use a continuous page with spacing and occasional hairlines. Reserve elevation for overlays.
- Draw icons on a 24 dp grid with 2 dp rounded strokes. Fill Play and Pause. Mirror the same skip glyph for Previous and Next. Use real text for −10 and +10. Keep the whole interactive area at least 48 × 48 dp.
- Use real banners at roughly 2.2:1 and covers at 2:3. If only a poster exists, place it intact beside the title on a tinted field. If both are missing, use the existing generated landscape and the title. Reserve image bounds during loading. Never stretch a cover to fill a banner.
- Keep the player black in either theme. Use local dark gradients behind white controls. If system colours are enabled, change the accent pair together and preserve contrast. Artwork can tint a background subtly, but it never determines text colour.

## Screens and decisions

### Discover, Saved and History

Keep three labelled destinations along the bottom and a persistent Downloads icon in the header. Give an active download a small progress arc. Search updates after a short typing pause. Keep focus and the keyboard when the query becomes empty. Show recently opened series under the focused empty field. History records opened series, and watch progress comes from the player.

Use poster shelves for browsing and compact rows for a known title. Each result needs its title, format and year when available. Let long titles wrap. Keep the year visible when two seasons share a title. Return to the same scroll position when backing out.

### Series

Show the banner, complete title, metadata and Save action, then the selected episode, audio choices and Play. Put Download beside Play. Keep the episode calendar anchored while availability changes. Measure the action area for its largest state at the current font scale. Center “Checking languages…” inside it. Preserve the selected number on failure and offer Retry in place.

Page the calendar in groups of 24. The range heading opens a direct page picker. Use six columns when cells fit, four on narrower screens, and fewer at large text sizes. Never squeeze the targets. Mark the selected number with a filled tile, a partial watch with an underline and a downloaded copy with a small arrow. Announce these states together.

### Downloads and offline series

The first level is a list of series. Show cover, title, ready episode count, bytes used and any active transfer. Above the list, show total space used and free space. Keep bulk deletion behind a clearly labelled action and confirm the number of copies and space reclaimed.

Open the same series layout using saved metadata and artwork. Show only playable episode numbers in the calendar. Keep original numbering, including specials and gaps. If 7 and 9 are saved, label the forward action “Next downloaded episode 9”. Do not silently fetch 8. Show queued, interrupted or failed transfers under Manage episodes. A series with no completed episodes still needs a usable progress and retry page.

Before saving, show the available quality, audio and subtitle choices. Put the defaults first and distinguish full captions from forced captions. Show an estimated size only if supported by the source. Avoid provider and storage implementation details. A notification opens the relevant download. The in-app queue must work when notification permission is denied.

### Player

Keep video full screen through rotation and episode changes. Controls fade in where they belong. Preserve the last frame or a black canvas during transitions. Show a small centered loading indicator after a short delay. Never flash the series page.

~~~text
  ‹  Night Train to Aster · 07                     HD
                                                    ♫
             [ ◀| ]  [    ▶ Play    ]  [ |▶ ]       CC
                                                    ◖
  −10                                              +10
  09:12  ━━━━━━━━━━━━━●──────────────────────  24:00
~~~

Center Play on the viewport. Reserve identical space for missing neighbors. Put the two seek targets at opposite ends above the timeline, clear of the tool rail. On short screens move tools into the header before they overlap transport controls.

Give each tool a distinct response. Volume unfolds into a short slider next to its icon. Quality reveals a list with resolution and a check mark. Audio lists spoken languages. Subtitles shows the active track, Off, size and vertical position with a live sample. Keep the sample clear of the panel and distinguish it from actual dialogue. Back closes the open tool first.

Carry choices between episodes. If a track disappears, fall back for that episode, name the affected setting briefly and retry the user’s preference on the next one.

## Motion rules

| Interaction | Choreography | Starting timing |
| --- | --- | --- |
| Press and hold Play | Widen the center by 24 dp total. Slide each neighbor outward 12 dp. Keep icon and text at their original size. | 110 ms press, 210 ms spring return |
| Reveal controls | Fade the entire overlay in place. No vertical travel. | 150 ms in, 120 ms out |
| Open a tool | Extend from the tapped icon toward the video. Volume reveals its track from the speaker end. | 180 ms, decelerating |
| Change calendar page | Move numbers one cell width in the navigation direction and crossfade. Keep the action area still. | 190 ms |
| Select a series on a tablet | Keep the list fixed. Fade the detail pane through a 24 dp horizontal shift. | 220 ms |
| Save a series | Fill the existing heart from bottom to top. Keep the outline steady. | 160 ms |

Reserve expansion space in the transport row before the press. Reduce the travel if space is tight. Animate from the current position on interruption and reverse on cancellation. With reduced motion, use immediate state changes and keep focus stable. Avoid continuous blur, per-frame image processing and resizing the video surface. Judge motion on a release build at the display’s actual refresh rate.

## Adaptive layout

Use available window width after insets. Below 600 dp, keep one reading column. From 600 dp, widen gutters to 32 dp and add poster columns. From 840 dp, use a 320–400 dp browsing pane and a flexible detail pane if both remain readable. Collapse to one pane when enlarged text needs it. Give Downloads the same behavior. Preserve the selected series, episode, scroll positions and active playback when resizing.

## Review before adopting a change

1. Can a returning viewer resume with one tap? Can a new viewer tell which series the artwork belongs to?
2. Try a missing banner, a three-line title, episode 1000, an unavailable dub and the first and last episodes. Check that controls stay put.
3. Check a narrow phone, short landscape, split screen and a wide tablet at normal and 200% text size. Verify TalkBack names, focus order, 48 dp targets and contrast of at least 4.5:1 for ordinary text and 3:1 for controls.
4. Reopen Downloads cold with network access unavailable. Open a saved series, play, seek near the end, switch saved episodes and restart. Verify artwork, captions, progress and deletion independently.
5. Compare still frames at rest, press and release. The center of Play should remain fixed. Test rapid taps, a canceled press and reduced motion.

For future implementation, start with a single vertical slice through Discover, a series page and playback. Use the same series components for offline viewing. Keep native Android back behavior, insets, text scaling, accessibility and notification permissions throughout.
