# Material 3 Settings Screen Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Restructure the HaCam Settings screen around Material 3 settings patterns while keeping the dark camera palette and existing behavior.

**Architecture:** `SettingsScreen` remains the single Compose entry point. It uses a Material 3 `Scaffold`/`TopAppBar` with back icon, grouped `LazyColumn` sections, `ListItem` action/switch rows, `ExposedDropdownMenuBox` dropdowns, existing segmented controls and EV slider. `SettingsViewModel`, protocol, and preferences stay unchanged.

**Tech Stack:** Kotlin 2.2.21, Jetpack Compose Material 3, Robolectric/Compose UI tests.

**Spec:** `docs/superpowers/specs/2026-12-26-material-settings-design.md`

## Global Constraints

- Fixed dark camera palette/theme; no dynamic color or light mode.
- Exact section titles: `Camera`, `Solo capture`, `Camera actions`; top bar title `Settings`; back content description `Back`.
- Keep existing test tags for settings controls/actions where applicable:
  `settings_back`, `settings_list`, `settings_loading`, `settings_photo_resolution_*`, `settings_video_resolution_*`, `settings_ev`, `settings_white_balance`, `settings_filter`, `settings_logo_*`, `settings_photos_per_shutter_*`, `settings_sync_time`, `settings_power_off`, `settings_location_error`.
- `Save photo location` becomes a Material switch row (`settings_save_location`) with switch semantics; retain error copy `Location permission required`.
- Keep existing power-off confirmation copy and callback behavior.
- Use `nix develop -c gradle ...`; scoped commits.

## Task 1: Restructure the Settings screen

**Files:**
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/settings/SettingsScreen.kt`
- Modify: `app/src/test/java/cl/frabarz/hacam/ui/settings/SettingsScreenTest.kt`
- Modify: `docs/architecture.md`, `docs/hardware-notes.md` (brief notes)

**Interfaces:**
- `SettingsScreen` signature unchanged.
- Test helper `content(...)` gains `onBack` parameter; save-location tests use switch toggle semantics/tag.

- [ ] **Step 1: Update Compose tests first**

Update `SettingsScreenTest`:
- assert top bar title `Settings` and standard `settings_back` click invokes `onBack` (no `Back` text button assertion).
- assert section headers `Camera`, `Solo capture`, `Camera actions` when scrolling.
- keep existing segmented/dropdown/EV/permission-error/generic-error/sync/power tests working; update sync/power to clickable rows and keep bottom actions absent wording replaced with action rows.
- replace Off/On segmented tests with switch tests: `settings_save_location` `assertIsOff()`, click -> `assertIsOn()` and callback, error inline under row; `assertIsOn/Off` from Compose test.
- add loading state test: `settings_loading` displayed.
- keep hidden unsupported bitrate test.

- [ ] **Step 2: Run tests to verify they fail**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.ui.settings.SettingsScreenTest' --console=plain`  
Expected: FAIL on new Material UI assertions.

- [ ] **Step 3: Implement Material 3 screen**

In `SettingsScreen.kt`:
- `Scaffold`/`TopAppBar` with `IconButton` + `Icons.AutoMirrored.Filled.ArrowBack`, title `Settings`, `settings_back` tag.
- `LazyColumn` content padding, optional top error/message item, section headers `Camera`, `Solo capture`, `Camera actions`.
- Keep visible camera settings filtering and existing segmented/slider behavior; use 16dp horizontal padding and Material typography.
- Replace dropdown trigger with `ExposedDropdownMenuBox` + `OutlinedTextField` (`menuAnchor(MenuAnchorType.PrimaryNotEditable)`), keeping tags and item selection.
- Replace Save location segmented row with `ListItem` + `Switch` toggle semantics (`settings_save_location`), inline error tag `settings_location_error`.
- Replace fixed bottom buttons with `ListItem` action rows (`settings_sync_time`, `settings_power_off`), preserve dialog.
- Keep loading spinner and safe insets.

- [ ] **Step 4: Run tests and full gates**

Run: `nix develop -c gradle test lint assembleDebug assembleRelease --console=plain`  
Run: `nix develop -c scripts/verify-apk.sh app/build/outputs/apk/release/app-release.apk`  
Expected: all pass.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/cl/frabarz/hacam/ui/settings/SettingsScreen.kt app/src/test/java/cl/frabarz/hacam/ui/settings/SettingsScreenTest.kt docs/architecture.md docs/hardware-notes.md
git commit -m "settings: align screen with Material 3 patterns"
```
