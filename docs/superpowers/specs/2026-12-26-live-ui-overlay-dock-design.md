# HaCam Live Screen — Overlay Dock Design

**Date:** 2026-12-26
**Status:** Revised, awaiting approval

## Intent

Replace the stacked button rows on the live screen with a camera-first, edge-to-edge layout. The 360° preview becomes the canvas; controls sit over it in the thumb zone and are inset from Android's status and navigation bars.

The chosen direction is **A (Overlay dock)**. It keeps every capability accessible without introducing B's Photo/Video/Live mode state. From B we borrow only the large centered shutter and a clear primary-action hierarchy.

## UI-smell guardrails

These are hard constraints for the live camera UI, not suggestions:

- **No live/status badge.** A running camera is the normal state. Do not show a green dot, "LIVE", camera model, resolution, or fps in the live overlay.
- **Only non-default states get status text.** Recording shows `REC` and elapsed time. Thermal warning, Retry live, and connection errors appear only when active. Everything else is quiet.
- **No glassmorphism.** Do not use backdrop blur, frosted cards, or glowing borders. Use the preview scrim plus flat, near-opaque dark controls where a surface is needed.
- **No decorative icons.** Projection, resolution, and leveling are plain text controls. No globe, rectangle, plus, or camera glyphs in that row. Icons are reserved for Settings, the record dot/state, and the warning rule.
- **No marketing or explanatory copy in the app.** Labels are literal: `360°`, `1920`, `Level`, `Record`, `Stop 0:12`, `Camera settings`, `Retry live`, `Camera is warm`.
- **Single accent purpose.** White is the selected/active control color. Amber is only for the thermal warning. Red is only for recording/errors. Green is not used in the live UI.
- **No nested cards or pills.** The adjustment row has no enclosing card. Only the Record action uses a compact rounded rectangle because it is an action button.
- **Camera identity and fps are not live-screen data.** They are not actionable while framing a shot. If desired later, camera model/firmware can live in Settings as plain text.

## Goals

- No control can sit behind the status bar, gesture bar, or display cutout.
- Capture actions are the largest, most reachable controls.
- Projection, resolution, and leveling stay one tap away as compact text controls.
- Power-off moves out of the capture area into Settings, behind confirmation.
- The live screen is legible over any camera frame using scrims and flat surfaces.
- The app uses one coherent dark camera theme.

## Non-goals

- No Photo/Video/Live mode tabs or mode state (rejected direction B).
- No expandable minimal-controls sheet (rejected direction C).
- No new gallery, thumbnail viewer, timer, or zoom controls.
- No settings-screen redesign beyond dark theme, navigation-bar safety, and Power off.
- No change to camera protocol, recording, or settings behavior.
- No camera identity/fps display on the live screen.

## Chosen layout

```text
┌────────────────────────────────────┐
│ [status bar inset]                 │
│                                ⚙   │  Settings; REC timer only while recording
│  Camera is warm                    │  only when thermal warning is active
│                                    │
│          live 360° preview         │  preview draws under all bars
│        (drag / pinch / level)       │
│                                    │
│                                    │
│  (bottom scrim)                    │
│    360°       1920       Level     │  plain text controls, selected = white underline
│                                    │
│            ( PHOTO )    [● Record] │  centered shutter; Record on the right
│                                     │
│ [navigation bar inset]             │  dock padding, then gesture bar
└────────────────────────────────────┘
```

### Preview and scrims

- Preview fills the entire screen (`fillMaxSize`), including behind status and navigation bars.
- Top scrim: short dark-to-transparent gradient behind the Settings/recording row for legibility.
- Bottom scrim: transparent-to-near-black gradient behind the adjustment and capture rows.
- Existing drag, pinch, double-tap reset, and gravity leveling behavior is unchanged.
- The preview is never blurred or dimmed except by the two scrims.

### Top row

- **Idle:** only a 48dp Settings icon button on the right, with content description "Camera settings". Nothing on the left.
- **Recording:** plain `REC 0:12` text with a small red dot on the left; elapsed time uses tabular numerals. Settings is disabled (dimmed) while recording.
- **Photo saving:** Settings is disabled while a photo is being saved, so navigation cannot interrupt the save.
- Positioned with `statusBarsPadding()` plus 14dp horizontal padding.
- **Thermal warning:** a flat near-opaque dark strip with a 3dp amber left rule and amber text `Camera is warm`, directly below the top row. Only rendered when `thermalWarning` is true. Test tag stays `live_thermal_warning`.
- **Not live:** a centered filled button `Retry live` (`live_retry_live`). No floating glass treatment.

### Adjustment controls

A centered row of three plain text buttons above the capture dock, over the bottom scrim. No enclosing card, no icons, no pill backgrounds.

| Control | Label | Behavior | Disabled while recording |
|---|---|---|---|
| Projection | current projection label (`360°`, `Planet`, `Ball`, `Flat`) | cycle projection | No |
| Resolution | current live resolution (`1280`, `1920`, `4K`) | cycle live resolution | Yes |
| Level | `Level` | toggle gravity leveling; white text + 2dp bottom underline when on; muted when off | No |

- Each control has at least a 48dp touch target with at least 22dp spacing between controls.
- Text is 13sp medium; selected/on is white; unselected/off is 62% white; disabled is 28% white.
- No amber or green on these controls.
- Keep existing test tags: `live_projection`, `live_resolution`, `live_level`.

### Capture dock

- Docked above the navigation bar with `navigationBarsPadding()` and 12dp extra bottom spacing.
- **Photo shutter:** large centered circular button, 78dp outer ring with white 2dp stroke and 60dp white inner circle. While `isSavingPhoto`, replace the inner circle with a progress indicator and disable the button. Keep test tag `live_shutter`.
- **Record:** compact 46dp-tall rounded rectangle (12dp corner radius) to the right of the shutter, aligned to the right edge with 8dp inset:
  - Idle: near-opaque dark fill, subtle outline, 9dp red dot, white text `Record`.
  - Recording: solid red fill, white square/stop mark, white text `Stop 0:12`; resolution, Settings, and shutter are disabled.
- Keep test tag `live_record`.
- No left-side Photo icon and no Power/Disconnect button in the dock.

### Gate states

- Disconnected, Connecting, and Error gates use `safeDrawingPadding()`, the dark background, and simple centered text/buttons. No glass cards.
- Keep existing behavior and test tags (`live_connect`, `live_progress`, `live_error`, `live_retry`).

## Settings additions

- Settings uses the dark theme and `navigationBarsPadding()` so its bottom content is reachable.
- Add a bottom `Power off camera` button (error-colored text/outline) that opens a confirmation dialog:
  - Title: "Power off camera?"
  - Body: "HaCam will disconnect and turn the camera off."
  - Actions: Cancel / Power off.
- Confirming calls the existing `LiveViewModel.powerOff()`, returns to the live screen, and leaves the camera disconnected.
- While recording or saving a photo, the live Settings button is disabled; no settings navigation is opened mid-capture.

## Theme and system bars

- Make HaCam dark-only in Compose and disable dynamic color:
  - background `#090B10`, surface `#11151F`, surfaceVariant `#171C26`
  - onSurface `#F5F7FB`, onSurfaceVariant `#A1ABBB`, outline `#3B4452`
  - primary `#E8EDF5` with dark onPrimary; error/record `#FF5A5F`; warning `#F6C344` (warning only)
- MainActivity uses `enableEdgeToEdge` with `SystemBarStyle.dark(Color.TRANSPARENT)` for status and navigation bars, so system icons stay light over the preview and dark screens.
- Compose applies the dark scheme everywhere; the XML DayNight theme is only the splash/window base.

## Files likely touched

- `ui/live/LiveScreen.kt` — new layout, scrims, text controls, capture dock, insets
- `ui/live/LiveUiState.kt` — presentation fields only if needed (prefer deriving from existing state)
- `ui/settings/SettingsScreen.kt` — dark styling, navigation inset, Power off button + confirmation
- `MainActivity.kt` — dark system-bar style, pass `onPowerOff` to Settings/navigation
- `ui/theme/Color.kt`, `Theme.kt` — dark neutral palette
- `res/values/themes.xml` — window/status/nav base colors if needed
- Compose tests for live layout, controls, recording, saving, thermal warning, retry live, gate states, and settings power-off confirmation

## Testing and acceptance

- Unit/Robolectric tests:
  - connected idle state shows Settings, three adjustment controls, shutter, Record, and **no** Power button, live dot, model, or fps text
  - control callbacks fire for projection, resolution, and leveling
  - Level on has selected state; Level off is unselected
  - recording shows `REC 0:00`, `Stop 0:00`, disables resolution/Settings/shutter, and still allows projection/leveling
  - saving shows progress in the shutter and disables Settings/shutter
  - thermal warning and Retry live appear only when their state is active
  - Settings shows Power off camera, requires confirmation, and invokes callback only on confirm
  - existing disconnected/connecting/error gate tests still pass
- `gradle test lint assembleRelease` and `scripts/verify-apk.sh` pass.
- On-device check on the moto g84: 1920 and 4K controls sit fully above the gesture bar; top row sits below the status bar/cutout; system icons are readable; Settings Power off is reachable above the gesture bar; no overlapping controls in recording or warm-warning states.

## Acceptance criteria

- No interactive control is obscured by system bars at 1080×2400 or common gesture-nav insets.
- The preview remains edge-to-edge and interactive.
- Capture, record, projection, resolution, leveling, settings, retry, and power-off remain reachable with the same behavior as before (except power-off now lives in Settings behind confirmation).
- No live badge, fps/model telemetry, glass blur, decorative control icons, or redundant status text appears in the live UI.
- The app presents a consistent dark camera UI in both light and dark system themes.
