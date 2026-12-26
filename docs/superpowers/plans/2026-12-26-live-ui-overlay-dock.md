# Live Screen Overlay Dock Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the HaCam live screen’s stacked button rows with an edge-to-edge 360° preview and a safe-inset overlay dock, using a restrained dark camera UI.

**Architecture:** `LiveScreen` becomes a full-bleed `Box`: preview first, top/bottom scrims, inset-aware top row and bottom dock, and flat controls for projection, resolution, leveling, photo, and recording. `HaCamTheme` becomes dark-only; `MainActivity` forces dark transparent system bars. Power-off moves into `SettingsScreen` behind a confirmation dialog.

**Tech Stack:** Kotlin 2.2.21, Jetpack Compose, Material 3, Compose UI test + Robolectric, Android SDK 36, minSdk 29.

**Spec:** `docs/superpowers/specs/2026-12-26-live-ui-overlay-dock-design.md`

## Global Constraints

- UI-smell guardrails from the spec are binding: no live/status badge, no green dot, no camera model/fps in live UI, no backdrop blur/glassmorphism, no decorative icons in adjustment controls, no marketing copy, no nested cards/pills.
- White = selected/active; amber `#F6C344` = thermal warning only; red `#FF5A5F` = recording/error only; no green accent.
- Exact theme tokens: background `#090B10`, surface `#11151F`, surfaceVariant `#171C26`, onSurface `#F5F7FB`, onSurfaceVariant `#A1ABBB`, outline `#3B4452`, primary `#E8EDF5`, onPrimary `#151922`, error/record `#FF5A5F`, tertiary/warning `#F6C344`.
- Exact live labels: `360°`/`Planet`/`Ball`/`Flat` (projection), `1280`/`1920`/`4K` (resolution), `Level`, `Record`, `Stop 0:12`, `Camera settings`, `Retry live`, `Camera is warm`.
- Exact Settings copy: `Power off camera`, dialog title `Power off camera?`, body `HaCam will disconnect and turn the camera off.`, actions `Cancel` / `Power off`.
- No camera/protocol/recording behavior changes beyond routing Power off through Settings.
- Commit messages use Scoped Commits (`scope: description`), per repo convention.

## Review Focus

1. Gesture/status inset overlap in live idle, recording, saving, thermal-warning, and gate states — controls must never sit behind system bars.
2. Recording/saving state transitions — Stop remains reachable while recording, but resolution/Settings/shutter disable; saving shows progress and disables Settings.
3. No accidental UI-smell regressions — no model/fps/live dot/glass blur/decorative chip icons/Power button in the live overlay.
4. Power-off routing — Cancel must do nothing; confirm must call `powerOff()` exactly once and return to the live/disconnected state.
5. Dark theme and system-bar contrast — status/navigation icons stay readable over the preview and on Settings; no legacy light-theme surfaces remain.

---

### Task 1: Dark-only camera theme and dark system bars

**Files:**
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/theme/Color.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/theme/Theme.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/MainActivity.kt`
- Modify: `app/src/main/res/values/themes.xml`
- Test: `app/src/test/java/cl/frabarz/hacam/ui/theme/ThemeTest.kt`

**Interfaces:**
- Consumes: existing `HaCamTheme` entry point.
- Produces: `@Composable fun HaCamTheme(content: @Composable () -> Unit)` dark-only; fixed dark color scheme; `MainActivity` calls `enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))`.

- [ ] **Step 1: Write the failing theme test**

Create `app/src/test/java/cl/frabarz/hacam/ui/theme/ThemeTest.kt`:

```kotlin
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeTest {
    @get:Rule val composeRule = createComposeRule()

    @Test fun `theme uses dark camera background and surface tokens`() {
        var background: Color? = null
        var surface: Color? = null
        composeRule.setContent {
            HaCamTheme {
                background = MaterialTheme.colorScheme.background
                surface = MaterialTheme.colorScheme.surface
            }
        }
        assertEquals(Color(0xFF090B10), background)
        assertEquals(Color(0xFF11151F), surface)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.ui.theme.ThemeTest' --console=plain`  
Expected: FAIL because the current theme follows the system light/dark mode and dynamic colors.

- [ ] **Step 3: Implement the dark-only theme**

- `Color.kt`: define the exact tokens from Global Constraints (`HaCamBackground`, `HaCamSurface`, `HaCamSurfaceVariant`, `HaCamOnSurface`, `HaCamOnSurfaceVariant`, `HaCamOutline`, `HaCamPrimary`, `HaCamOnPrimary`, `HaCamError`, `HaCamWarning`).
- `Theme.kt`: remove `darkTheme`/`dynamicColor` branching and dynamic color; build `darkColorScheme(primary = HaCamPrimary, onPrimary = HaCamOnPrimary, secondary = HaCamOnSurfaceVariant, background = HaCamBackground, onBackground = HaCamOnSurface, surface = HaCamSurface, onSurface = HaCamOnSurface, surfaceVariant = HaCamSurfaceVariant, onSurfaceVariant = HaCamOnSurfaceVariant, error = HaCamError, onError = Color.White, outline = HaCamOutline, tertiary = HaCamWarning)`. Keep `HaCamTypography`.
- `MainActivity.kt`: use `enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))`; keep `HaCamTheme { ... }` call.
- `themes.xml`: set `android:windowBackground` to `#090B10`, keep transparent status/navigation colors, add `android:windowLightStatusBar=false` and `android:windowLightNavigationBar=false` (values are API-safe in the existing base theme).

- [ ] **Step 4: Run theme test and full unit suite**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.ui.theme.ThemeTest' --console=plain`  
Expected: PASS.  
Run: `nix develop -c gradle test --console=plain`  
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/cl/frabarz/hacam/ui/theme app/src/main/java/cl/frabarz/hacam/MainActivity.kt app/src/main/res/values/themes.xml app/src/test/java/cl/frabarz/hacam/ui/theme
git commit -m "theme: use dark camera palette and system bars"
```

---

### Task 2: Rebuild the live screen as the overlay dock

**Files:**
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/live/LiveScreen.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/MainActivity.kt`
- Modify: `app/src/test/java/cl/frabarz/hacam/ui/live/LiveScreenTest.kt`

**Interfaces:**
- Consumes: `LiveUiState` (`connection`, `cameraInfo`, `liveResolution`, `projection`, `levelEnabled`, `isLive`, `isRecording`, `recordingSeconds`, `isSavingPhoto`, `thermal`, `thermalWarning`, `message`, `error`) and existing callbacks.
- Produces: `LiveScreen(uiState, onConnect, onSurfaceReady, onStartLive, onCycleResolution, onCycleProjection, onToggleLeveling, onCapturePhoto, onToggleRecording, onOpenSettings, previewContent, modifier)`. Remove `onDisconnect` and `onPowerOff` parameters.
- Tags: keep `live_connect`, `live_progress`, `live_preview`, `live_error`, `live_retry`, `live_shutter`, `live_record`, `live_resolution`, `live_projection`, `live_level`, `live_settings`, `live_thermal_warning`, `live_retry_live`; add `live_recording_status = "live_recording_status"` and `live_shutter_progress = "live_shutter_progress"`; remove `live_power` and `live_status`.

- [ ] **Step 1: Rewrite the live UI tests first**

Update `LiveScreenTest` to cover:
- All gate states still show their text/tags.
- Connected idle state shows `live_preview`, `live_settings`, `live_shutter`, `live_record`, `live_projection`, `live_resolution`, `live_level`; `live_power` does not exist; no text contains `VSC010Z` or `fps`.
- Clicking projection/resolution/level invokes callbacks. `levelEnabled=true` exposes `assertIsSelected()` on `live_level`; `levelEnabled=false` exposes `assertIsNotSelected()`.
- Recording state (`isRecording = true`, `recordingSeconds = 12`, `isLive = true`): `live_recording_status` displays `REC 0:12`; `live_record` displays `Stop 0:12`; `live_resolution`, `live_settings`, `live_shutter` are disabled; `live_projection` and `live_level` remain enabled.
- Saving state (`isSavingPhoto = true`, `isLive = true`): `live_shutter` and `live_settings` are disabled; `live_shutter_progress` exists.
- Thermal warning shows `live_thermal_warning`; `isLive=false` shows `live_retry_live`.

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.ui.live.LiveScreenTest' --console=plain`  
Expected: FAIL (old layout/tags/controls).

- [ ] **Step 2: Implement the overlay layout**

In `LiveScreen.kt`:
- Root `Box(modifier.fillMaxSize())`; for connected state render `previewContent(uiState)` full size first, then overlays.
- Add top scrim (`height = 150.dp`, dark-to-transparent vertical gradient) and bottom scrim (`height = 300.dp`, transparent-to-near-black vertical gradient). No blur, no glass.
- Top column: `statusBarsPadding().fillMaxWidth()`, inner `Row` with 48dp height and 14dp horizontal padding. Idle: empty left, Settings `IconButton` right with `Icons.Default.Settings`, content description `Camera settings`, test tag `live_settings`; enabled only when `!isRecording && !isSavingPhoto`. Recording: left `Row` with red dot + `REC 0:12` (`fontVariantNumeric = tabular` via `TextStyle(fontFeatureSettings = "tnum")`) tagged `live_recording_status`.
- Thermal warning: flat near-opaque strip under top row with 3dp amber start rule and amber text `Camera is warm`, tagged `live_thermal_warning`; only when `uiState.thermalWarning`.
- Bottom scrim carries a bottom-aligned `Column` with `navigationBarsPadding().padding(horizontal = 14.dp, vertical = 12.dp)`:
  - Adjustment `Row` centered, `Arrangement.spacedBy(22.dp)`, three plain `TextButton`s (no icons, no pill backgrounds), 13sp medium. Projection label = `uiState.projection.label`; resolution label = `uiState.liveResolution.label`; level label = `Level`. Disabled resolution while recording; projection/level remain enabled. Colors: enabled white, unselected 62% white, disabled 28% white. Level uses `Modifier.semantics { selected = uiState.levelEnabled }` and a 2dp white underline under its text when on.
  - Capture `Box(fillMaxWidth().height(82.dp))`: centered 78dp shutter `Box` with 2dp white circular border, 60dp white inner circle, `clickable(enabled = !isSavingPhoto && !isRecording, role = Role.Button)`, tag `live_shutter`; while saving show `CircularProgressIndicator` (30dp, dark stroke, tag `live_shutter_progress`) inside. Record `Button` aligned `CenterEnd` with 4dp end padding, 46dp height, 12dp corner radius, test tag `live_record`, enabled when `!isSavingPhoto`; idle near-opaque dark fill with 9dp red dot + `Record`; recording solid `HaCamError` fill with white stop square + `Stop {seconds}`.
  - Retry live: centered plain `Button("Retry live")` tagged `live_retry_live` when `!uiState.isLive`.
- Gate composables: `Modifier.safeDrawingPadding().fillMaxSize().background(MaterialTheme.colorScheme.background)`, simple centered text + `Button`; keep existing text and tags. Remove glass/card styling.
- Keep `LaunchedEffect(uiState.connection)` starting live once when connected and `!uiState.isLive`.

- [ ] **Step 3: Update MainActivity call site**

Remove `onDisconnect`/`onPowerOff` arguments from `LiveScreen(...)`; keep `onConnect`, `onSurfaceReady`, `onStartLive`, `onCycleResolution`, `onCycleProjection`, `onToggleLeveling`, `onCapturePhoto`, `onToggleRecording`, `onOpenSettings`.

- [ ] **Step 4: Run live screen tests and full suite**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.ui.live.LiveScreenTest' --console=plain`  
Expected: PASS.  
Run: `nix develop -c gradle test --console=plain`  
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/cl/frabarz/hacam/ui/live/LiveScreen.kt app/src/main/java/cl/frabarz/hacam/MainActivity.kt app/src/test/java/cl/frabarz/hacam/ui/live/LiveScreenTest.kt
git commit -m "live: replace button rows with inset overlay dock"
```

---

### Task 3: Move Power off into Settings with confirmation

**Files:**
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/settings/SettingsScreen.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/MainActivity.kt`
- Modify: `app/src/test/java/cl/frabarz/hacam/ui/settings/SettingsScreenTest.kt`

**Interfaces:**
- Consumes: existing `SettingsScreen` callbacks and `LiveViewModel.powerOff()`.
- Produces: `SettingsScreen(uiState, onSettingChange, onSyncTime, onPowerOff, onBack, modifier)`; tag `settings_power_off`; confirmation dialog copy from Global Constraints. MainActivity passes `onPowerOff = { showSettings = false; viewModel.powerOff() }`.

- [ ] **Step 1: Write failing Settings power-off tests**

Add to `SettingsScreenTest`:
- Loaded state displays `settings_power_off` and `settings_sync_time` (both fixed below the scrolling list, visible above navigation inset).
- Clicking `settings_power_off` shows `Power off camera?` and `HaCam will disconnect and turn the camera off.`; `powerOffCalls` remains 0.
- Clicking `Cancel` dismisses the dialog and leaves `powerOffCalls == 0`.
- Reopening and clicking `Power off` calls `onPowerOff` exactly once and dismisses the dialog.

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.ui.settings.SettingsScreenTest' --console=plain`  
Expected: FAIL (parameter/tag/dialog missing).

- [ ] **Step 2: Implement Settings insets and confirmation**

- Add `onPowerOff: () -> Unit` to `SettingsScreen` (before `onBack`).
- Use `Scaffold(contentWindowInsets = WindowInsets.safeDrawing)`; content container `Modifier.padding(padding).fillMaxSize().navigationBarsPadding()`.
- Keep error/message text inside the `LazyColumn`; keep the fixed bottom column with `Sync camera clock` and add `OutlinedButton` `Power off camera` below it, error-colored content/border, full width, test tag `settings_power_off`.
- `var showPowerConfirm by remember { mutableStateOf(false) }`; button sets true.
- `AlertDialog`:
  - title `Power off camera?`
  - text `HaCam will disconnect and turn the camera off.`
  - confirm `TextButton` `Power off`: dismiss then `onPowerOff()`
  - dismiss `TextButton` `Cancel`: dismiss only
- Update `MainActivity` Settings call to pass `onPowerOff = { showSettings = false; viewModel.powerOff() }`.

- [ ] **Step 3: Run settings tests and full suite**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.ui.settings.SettingsScreenTest' --console=plain`  
Expected: PASS.  
Run: `nix develop -c gradle test lint --console=plain`  
Expected: PASS.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/cl/frabarz/hacam/ui/settings/SettingsScreen.kt app/src/main/java/cl/frabarz/hacam/MainActivity.kt app/src/test/java/cl/frabarz/hacam/ui/settings/SettingsScreenTest.kt
git commit -m "settings: add power-off confirmation above navigation inset"
```

---

### Task 4: Build, verify on device, and update docs

**Files:**
- Modify: `docs/hardware-notes.md`
- Modify: `docs/hardware-test-checklist.md`
- Modify: `docs/architecture.md`

**Interfaces:**
- Consumes: completed Tasks 1–3.
- Produces: verified debug/release APKs and updated UI/architecture notes.

- [ ] **Step 1: Run full build and checks**

Run: `nix develop -c gradle test lint assembleDebug assembleRelease --console=plain`  
Expected: PASS.  
Run: `nix develop -c scripts/verify-apk.sh app/build/outputs/apk/release/app-release.apk`  
Expected: `Verification successful` and `APK verification successful`.

- [ ] **Step 2: Verify on the connected moto g84**

- Install debug APK, launch, connect camera (unlock phone; camera may already have permission).
- Confirm idle live view: preview edge-to-edge; Settings gear at top-right below status bar; `360°`, `1920`, `Level` row and centered shutter/Record fully above gesture bar; no model/fps/live dot/glass/Power button.
- Start recording: `REC 0:00` visible; `Stop 0:00` reachable; resolution/Settings/shutter disabled; projection/leveling still work. Stop recording.
- Take a photo: shutter shows progress and Settings disables while saving.
- Open Settings from live: bottom `Power off camera` sits above the gesture bar; dialog Cancel does nothing; confirm powers off and returns disconnected.
- Capture screenshots (`adb exec-out screencap -p`) for idle and recording; record results in `docs/hardware-notes.md`.

- [ ] **Step 3: Update docs**

- `hardware-notes.md`: add dated UI verification entry with observed device behavior and any caveats.
- `hardware-test-checklist.md`: add live layout checks (overlay controls above gesture bar, status row below status bar, Settings power-off confirmation).
- `architecture.md`: describe overlay dock, dark system bars, and Power off living in Settings.
- Rebuild/verify if docs-only change: no rebuild required; run `git diff --check`.

- [ ] **Step 4: Commit**

```bash
git add docs/hardware-notes.md docs/hardware-test-checklist.md docs/architecture.md
git commit -m "docs: record live overlay dock verification"
```
