# HaCam Live Screen — Overlay Dock Design

**Date:** 2026-12-26
**Status:** Proposed, awaiting approval
**Style reference:** `docs/design/hacam-ui-exploration.html` (direction A)

## Intent

Replace the stacked button rows on the live screen with a camera-first, edge-to-edge layout. The 360° preview becomes the canvas; controls float over it in the thumb zone and are inset from Android's status and navigation bars.

The chosen direction is **A (Overlay dock)**. It keeps every capability visible without introducing B's Photo/Video/Live mode state. From B we borrow only its visual clarity: one large centered shutter and a clear primary-action hierarchy.

## Goals

- No control can sit behind the status bar, gesture bar, or display cutout.
- Capture actions are the largest, most reachable controls.
- Projection, resolution, and leveling stay one tap away as compact chips.
- Power-off moves out of the capture area into Settings (with confirmation).
- The app uses one coherent dark camera theme so overlay text and system bars are readable on any system theme.

## Non-goals

- No Photo/Video/Live mode tabs or mode state (rejected direction B).
- No expandable minimal-controls sheet (rejected direction C).
- No new gallery, thumbnail viewer, timer, or zoom controls.
- No settings-screen redesign beyond dark-theme compatibility, insets, and adding Power off.
- No change to camera protocol, recording, or settings behavior.

## Chosen layout

```text
┌────────────────────────────────────┐
│ [status bar inset]                 │
│  ● VSC010Z · 1920 · 30 fps     ⚙   │  status pill + Settings
│  [thermal warning when needed]     │
│                                    │
│          live 360° preview         │  preview draws under all bars
│        (drag / pinch / level)       │
│                                    │
│                                    │
│  (top scrim)                       │
│                                    │
│   [360°]  [1920]  [Level on]       │  chips: projection, resolution, level
│                                    │
│            ( PHOTO )   [● Record]  │  big centered shutter + record pill
│                                     │
│ [navigation bar inset]             │  dock padding, then gesture bar
└────────────────────────────────────┘
```

### Preview and scrims

- Preview fills the entire screen (`fillMaxSize`), including behind status and navigation bars.
- Top scrim: dark-to-transparent vertical gradient behind the status row for legibility.
- Bottom scrim: transparent-to-near-black vertical gradient behind chips and capture dock.
- Materials use translucent dark glass fills (`Color(0xB30C1018)` style). No real-time backdrop blur in v1; blur is approximated with scrims for API 29 compatibility and frame-rate stability.
- Existing drag, pinch, double-tap reset, and gravity leveling behavior is unchanged.

### Top row

- Left: glass status pill with live dot, camera model, current live resolution, fps, and recording state. While recording, include `REC` and elapsed seconds.
- Right: 48dp Settings icon button with content description "Camera settings".
- Positioned with `statusBarsPadding()` plus 14dp horizontal padding.
- If `thermalWarning` is active, show an amber glass banner under the pill: "Camera is warm — watch the temperature". The existing test tag stays `live_thermal_warning`.
- If `!isLive`, show a centered glass "Retry live" button (`live_retry_live`).

### Adjustment chips

A horizontally centered row of three glass chips above the capture dock:

| Chip | Label | Action | Disabled while recording |
|---|---|---|---|
| Projection | current projection label (`360°`, `Planet`, `Ball`, `Flat`) | cycle projection | No |
| Resolution | current live resolution (`1280`, `1920`, `4K`) | cycle live resolution | Yes |
| Leveling | `Level on` / `Level off`; accent styling when on | toggle gravity leveling | No |

- Chips must have at least 48dp touch targets and visible pressed/selected states.
- Keep existing test tags: `live_projection`, `live_resolution`, `live_level`.

### Capture dock

- Docked above the navigation bar with `navigationBarsPadding()` and 12dp bottom spacing.
- **Primary action:** large centered circular Photo shutter (78dp outer ring, 60dp inner circle, white fill). While `isSavingPhoto`, the inner circle is replaced by a progress indicator and the button is disabled. Keep test tag `live_shutter`.
- **Record action:** red-tinted pill to the right of the shutter: red dot + `Record`; while recording it becomes a filled red stop pill showing `Stop 0:12`, and resolution/settings/shutter are disabled. Keep test tag `live_record`.
- No duplicate Photo icon on the left; the centered shutter is the only photo action.
- No Power/Disconnect button in the live dock. Both power-off and disconnect behavior remain available through Settings.

### Gate states

- Disconnected, Connecting, and Error gates use `safeDrawingPadding()` and the same dark surface/glass visual language.
- Keep the existing behavior and test tags (`live_connect`, `live_progress`, `live_error`, `live_retry`); only styling and insets change.

## Settings additions

- Settings screen uses the dark theme and `navigationBarsPadding()` so its bottom content is reachable.
- Add a bottom `Power off camera` button (error/outlined style) that opens a confirmation dialog:
  - Title: "Power off camera?"
  - Body: "HaCam will disconnect and turn the camera off."
  - Actions: Cancel / Power off.
- Confirming calls the existing `LiveViewModel.powerOff()`, returns to the live screen, and leaves the camera disconnected.
- Settings button in the live top row is disabled while recording/photo-saving; opening Settings while idle already stops the GL surface and must not disturb the camera session.

## Theme and system bars

- Make HaCam dark-only in Compose (disable dynamic color) with tokens close to the exploration:
  - background `#090B10`, surface `#11151F`, surfaceVariant `#161B27`
  - onSurface `#F5F7FB`, onSurfaceVariant `#9AA6BA`
  - accent/primary `#F6C344`, live green `#6FF0A8`, error/record `#FF5A5F`
- MainActivity uses `enableEdgeToEdge` with `SystemBarStyle.dark(Color.TRANSPARENT)` for status and navigation bars, so system icons stay light over the preview and on dark screens.
- The XML theme remains a DayNight parent only as a splash/window base; Compose applies the dark scheme everywhere.

## Files likely touched

- `ui/live/LiveScreen.kt` — new layout, chips, dock, scrims, insets
- `ui/live/LiveUiState.kt` — only if a presentation field is needed (prefer derive from existing state)
- `ui/settings/SettingsScreen.kt` — dark styling, insets, power-off button + dialog
- `MainActivity.kt` — dark edge-to-edge system bar styles, pass `onPowerOff` into Settings/navigation
- `ui/theme/Color.kt`, `Theme.kt` — dark token palette
- `res/values/themes.xml` — window/status/nav base colors if needed
- Compose tests for live layout, chips, recording state, saving state, thermal warning, retry live, settings power-off confirmation, and existing gate states

## Testing and acceptance

- Unit/Robolectric tests:
  - connected state shows status pill, three chips, shutter, record button, Settings icon, and no Power button
  - chip callbacks fire for projection/resolution/leveling
  - recording state shows `Stop 0:12`, disables resolution and shutter, and still allows projection/leveling
  - saving state disables shutter and shows progress indicator
  - thermal warning and Retry live remain visible when applicable
  - Settings shows Power off camera, requires confirmation, and invokes callback only on confirm
  - existing disconnected/connecting/error gate tests still pass
- `gradle test lint assembleRelease` and `scripts/verify-apk.sh` pass.
- On-device check: on the moto g84, live 1920 and 4K controls sit fully above the gesture bar; status row is below the status bar/cutout; system icons are readable; Settings bottom button is reachable above the gesture bar.

## Acceptance criteria

- No interactive control is obscured by system bars at 1080×2400 or common gesture-nav insets.
- The preview remains edge-to-edge and interactive.
- Capture, record, projection, resolution, leveling, settings, retry, and power-off remain reachable with the same behavior as before (except power-off now lives in Settings behind confirmation).
- The app presents a consistent dark camera UI in both light and dark system themes.
