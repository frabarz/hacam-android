# Material 3 Settings Screen Design

**Date:** 2026-12-26
**Status:** Draft, awaiting approval

## Intent

Make the Settings screen follow standard Material 3 settings patterns while
preserving HaCam's fixed dark camera theme and all existing camera, capture,
and location behavior.

## Goals

- Standard Material 3 `Scaffold` + `TopAppBar`: title `Settings`, navigation
  icon `ArrowBack` with content description `Back`.
- Group settings into scannable sections with section headers instead of a
  flat list with fixed bottom buttons:
  - **Camera**: photo resolution, video resolution, exposure compensation,
    white balance, filter, logo (bitrate only when its value is supported).
  - **Solo capture**: photos per shutter, save photo location.
  - **Camera actions**: sync camera clock, power off camera.
- Use controls appropriate to each setting:
  - Single-choice segmented buttons for short option sets: photo resolution,
    video resolution, photos per shutter.
  - Material `Switch` rows for booleans: `Huawei logo` watermark and
    `Save photo location`.
  - Slider for exposure compensation.
  - `ExposedDropdownMenuBox` for longer lists: white balance, filter, and
    supported bitrate.
  - Clickable action rows for sync clock and power off instead of fixed
    full-width bottom buttons.
- Use Material spacing/typography tokens: 16dp horizontal padding, section
  headers, clear label/supporting-text hierarchy, 48dp minimum touch targets,
  and visible inline errors.
- Keep the dark palette and all current behavior: loading spinner, location
  permission error inline under Save photo location, generic error near the
  top, confirmation dialog copy/actions for power-off, unsupported camera
  values hidden, and all existing callbacks.
- Keep back navigation accessible via the standard icon and test tag
  `settings_back`.

## Non-goals

- No camera protocol, Rust/JNI, preference, or capture behavior changes.
- No light theme, dynamic color, or new accent palette.
- No change to the live screen or power-off confirmation wording.
- No settings search, sub-screens, or new preferences.

## Approaches considered

1. **Restyle only** — keep the flat list and fixed bottom buttons, improve
   padding/colors. Too shallow; does not address Material settings structure,
   switch semantics, or action placement.
2. **Material settings structure with existing control choices (chosen)** —
   grouped sections, top-bar back icon, switch for the boolean, Material
   dropdowns, action rows, and existing segmented/slider choices. Balanced
   change with clear Material alignment.
3. **Full Pixel-style settings rewrite** — cards/tonal surfaces for every
   group and platform-default colors. Overreaches and conflicts with the fixed
   dark camera theme and existing control decisions.

## Layout sketch

```text
┌────────────────────────────────────┐
│ ←  Settings                         │  TopAppBar, back icon
├────────────────────────────────────┤
│ Camera                              │  section header
│  Photo resolution                   │
│  [ 5376x2688 ][ 3840x1920 ]         │  segmented buttons
│  Video resolution                   │
│  [ 1920x960 ][ 1280x640 ]           │
│  Exposure compensation       0.0    │
│  ─────────●─────────                │  slider
│  White balance                      │
│  [ Auto                         ▾ ] │  exposed dropdown
│  Filter                             │
│  [ None                         ▾ ] │
│  Huawei logo               [switch] │  row + switch
│                                     │
│ Solo capture                        │  section header
│  Photos per shutter                 │
│  [ 1 ][ 3 ]                         │
│  Save photo location       [switch] │  row + switch
│                                     │
│ Camera actions                      │  section header
│  Sync camera clock                  │  clickable row
│  Power off camera                   │  destructive clickable row
└────────────────────────────────────┘
```

## What is left to the builder

- Exact Material typography/spacing values within the palette tokens.
- Whether the switch row uses `ListItem`/`toggleable` with `Switch`
  (`onCheckedChange = null`) or an equivalent semantics-preserving arrangement.
- Any minor API adjustment needed for `ExposedDropdownMenuBox` in the project's
  Compose BOM.

## Testing and acceptance

- Compose tests for section headers, standard back icon/callback, segmented
  choices, switch semantics/toggle callback, dropdown selection, EV slider,
  photos-per-shutter, location error inline, generic error, loading, sync
  action, power-off confirmation, and hidden unsupported bitrate row.
- `gradle test lint assembleDebug assembleRelease` and `verify-apk.sh` pass.
- Existing tests are updated for the new Save location switch semantics and
  action rows without changing behavior.
