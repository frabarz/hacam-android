# Solo Capture and Photo Location Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add solo-travel capture controls (photo/video self-timer, 1-or-3 photo sequences, visible saved/error notices with external viewer) and optional phone-based GPS EXIF photo geotagging.

**Architecture:** App-side only. `LiveViewModel` owns capture state machines (timer, sequence, notice, location fix); `CapturePreferences` stores two app preferences; `Gallery`/`PhotoMetadata` write GPS EXIF plus existing GPano XMP and return a `SavedMedia`; `LocationSource` hides Android `LocationManager`; `MainActivity` owns permission launchers and the external viewer intent.

**Tech Stack:** Kotlin 2.2.21, Jetpack Compose Material 3, coroutines, Android SDK 29/36, Robolectric/Compose UI tests, `androidx.exifinterface:exifinterface:1.3.6`.

**Spec:** `docs/superpowers/specs/2026-12-26-solo-capture-location-design.md`

## Global Constraints

- Camera protocol, Rust JNI, encoder, thermal, power-off, detach, and camera-settings behavior stay unchanged.
- Live UI guardrails: no live badge, fps/model telemetry, glassmorphism, decorative icons, or marketing copy. Plain text controls in the adjustment row; white = selected, amber = thermal warning, red = recording/error.
- Live timer labels exactly: `Timer off`, `Timer 3s`, `Timer 10s`, `Timer 20s`. Settings labels exactly: `Photos per shutter` (`1`/`3`) and `Save photo location` (`Off`/`On`).
- Capture notice copy: `Saved <name>`, `Saved 3 photos`, ` — no location` suffix when geotagging was expected but unavailable, and `Location permission required` when location permission is denied.
- `timerSeconds` is live-session state only (reset to `0` on disconnect/reconnect/power-off/app restart). `photos_per_shutter` and `save_location` persist in SharedPreferences; defaults `1` and `false`.
- Location fix: starts at **photo shutter tap** (before any countdown), shared across the whole sequence; wait at most 5 seconds (`locationWaitMs`) after the first JPEG is ready; if no fix, cancel and save all shots without location without waiting again. No stale last-known fixes.
- External viewing uses `Intent.ACTION_VIEW` with `FLAG_GRANT_READ_URI_PERMISSION`; failures become a dismissible capture notice.
- Use `nix develop -c gradle ...` and `nix develop -c scripts/verify-apk.sh ...`. Scoped Commits (`scope: description`), e.g. `prefs: add capture preferences`.
- Prerequisite: merge `feat/settings-radio-slider` into `main` and start work on a feature branch before Task 1. Keep the approved spec alongside the code.

## Review Focus

1. **Cancel/disconnect during countdown or sequence:** cancelling, detaching, powering off, or shutting down must never later start recording or capture/save another frame, and must clear countdown/busy/sequence state.
2. **Failure mid-sequence:** if shot 2 fails, shot 1 stays saved, the sequence stops, the error is shown with `Dismiss`, and no overlapping camera captures happen.
3. **Geotag timing/permission:** one fix is started at shutter tap and reused for all 3 shots; the save waits at most 5 seconds once; a missing/revoked permission or missing fix never blocks saving and appends ` — no location`; no location is written when the preference is off.
4. **Metadata integrity:** a 2:1 geotagged JPEG keeps both GPS EXIF and GPano XMP; malformed JPEG/metadata failure does not crash or lose the saved photo.
5. **Notice/viewer UX:** saved notices auto-dismiss after 4 seconds without clearing a newer notice, errors remain until `Dismiss`, and a missing viewer creates an error notice rather than crashing.

---

### Task 1: Capture preferences store

**Files:**
- Create: `app/src/main/java/cl/frabarz/hacam/prefs/CapturePreferences.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/di/AppContainer.kt`
- Test: `app/src/test/java/cl/frabarz/hacam/prefs/CapturePreferencesTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  interface CapturePreferences {
      val photosPerShutter: StateFlow<Int>
      val saveLocation: StateFlow<Boolean>
      fun setPhotosPerShutter(value: Int)
      fun setSaveLocation(enabled: Boolean)
  }
  class SharedCapturePreferences(context: Context) : CapturePreferences
  class InMemoryCapturePreferences(initialPhotos: Int = 1, initialLocation: Boolean = false) : CapturePreferences
  ```
- `AppContainer` gains `val capturePreferences: CapturePreferences`; `DefaultAppContainer` constructs `SharedCapturePreferences(context.applicationContext)`.

- [ ] **Step 1: Write the failing preference tests**

`CapturePreferencesTest` (`@RunWith(RobolectricTestRunner::class)`, `@Config(sdk = [35])`), using `ApplicationProvider.getApplicationContext<Context>()`:
- default `InMemoryCapturePreferences()` exposes `1` and `false`.
- `setPhotosPerShutter(3)` and `setSaveLocation(true)` update flows; values `2`/`0` normalize to `1`.
- a second `SharedCapturePreferences(context)` instance reads persisted `3` and `true`.

- [ ] **Step 2: Run tests to verify they fail**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.prefs.CapturePreferencesTest' --console=plain`  
Expected: FAIL (class missing).

- [ ] **Step 3: Implement preferences**

Use SharedPreferences name `"capture_prefs"`, keys `"photos_per_shutter"` and `"save_location"`. Normalize photos to `if (value == 3) 3 else 1`; use `apply()` and update `MutableStateFlow` immediately. Keep `InMemoryCapturePreferences` in main for constructors/tests. Add `capturePreferences` to `AppContainer`/`DefaultAppContainer`.

- [ ] **Step 4: Run tests to verify they pass**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.prefs.CapturePreferencesTest' --console=plain`  
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/cl/frabarz/hacam/prefs/CapturePreferences.kt app/src/main/java/cl/frabarz/hacam/di/AppContainer.kt app/src/test/java/cl/frabarz/hacam/prefs/CapturePreferencesTest.kt
git commit -m "prefs: add capture preferences"
```

---

### Task 2: Photo geotagging and saved-media results

**Files:**
- Modify: `gradle/libs.versions.toml`, `app/build.gradle.kts`
- Create: `app/src/main/java/cl/frabarz/hacam/media/PhotoLocation.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/media/SavedMedia.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/media/PhotoMetadata.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/media/MediaSink.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/media/AndroidMediaSink.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/media/Gallery.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/live/LiveViewModel.kt` (adapt `.name` only)
- Test: `app/src/test/java/cl/frabarz/hacam/media/PhotoMetadataTest.kt`
- Test: `app/src/test/java/cl/frabarz/hacam/media/PhotoSphereTest.kt` (combined metadata case)
- Test: `app/src/test/java/cl/frabarz/hacam/ui/live/FakeMediaSink.kt`, `LiveViewModelTest.kt` (Robolectric + SavedMedia adaptation)

**Interfaces:**
- Produces:
  ```kotlin
  data class PhotoLocation(
      val latitude: Double,
      val longitude: Double,
      val altitudeMeters: Double? = null,
      val bearingDegrees: Float? = null,
      val timestampMillis: Long? = null,
  )
  data class SavedMedia(val name: String, val uri: Uri, val mimeType: String)
  object PhotoMetadata { fun writeGps(jpeg: ByteArray, location: PhotoLocation): ByteArray }
  ```
- `MediaSink`:
  ```kotlin
  suspend fun savePhoto(jpeg: ByteArray, location: PhotoLocation? = null): SavedMedia
  suspend fun saveVideo(file: File): SavedMedia
  ```
- `Gallery.savePhoto(context, jpeg, location = null): SavedMedia`, `Gallery.saveVideo(context, file): SavedMedia`.
- `NoOpMediaSink` returns `SavedMedia("unsaved.jpg", Uri.parse("content://hacam/noop.jpg"), "image/jpeg")` and the matching video pair with `"content://hacam/noop.mp4"` / `"video/mp4"`.

- [ ] **Step 1: Write failing metadata tests**

Add version `exifinterface = "1.3.6"` and library `androidx-exifinterface` in the catalog; add `implementation(libs.androidx.exifinterface)` to `app/build.gradle.kts`.

`PhotoMetadataTest` (`@RunWith(RobolectricTestRunner::class)`, `@Config(sdk = [35])`, `@GraphicsMode(NATIVE)`):
- create an 8x8 JPEG via `Bitmap.createBitmap(...).compress(JPEG, 90, out)`.
- `writeGps` with `PhotoLocation(48.8566, 2.3522, altitudeMeters = 35.0, bearingDegrees = 123.5f, timestampMillis = 0L)` parsed with `ExifInterface(result.inputStream())` reports lat/lon within 1e-4, altitude 35.0, `TAG_GPS_IMG_DIRECTION` `"123.50"`, ref `"T"`, datestamp `"1970:01:01"`, timestamp `"00:00:00"`.
- null optional fields leave altitude/direction/time tags absent.
- non-JPEG bytes and a JPEG-like malformed input return the original bytes unchanged.
- apply `PhotoSphere.tag(gpsTagged, 100, 50)` to a 2:1 JPEG: `ExifInterface` still reads GPS and the XMP still contains `GPano:ProjectionType="equirectangular"`.

`FakeMediaSink` returns `SavedMedia` with `Uri.parse("content://hacam/test.jpg")`/`test.mp4`, keeps existing `savedPhoto`/`savedVideo`, and records `savedPhotos`, `savedLocations`. Annotate `LiveViewModelTest` with Robolectric `@Config(sdk = [35])` because it constructs `SavedMedia` URIs. Update existing `LiveViewModelTest` assertions to use `.name`/`.message` as needed.

- [ ] **Step 2: Run tests to verify they fail**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.media.PhotoMetadataTest' --console=plain`  
Expected: FAIL (PhotoMetadata missing).

- [ ] **Step 3: Implement metadata, Gallery, and MediaSink**

- `PhotoMetadata.writeGps`: validate `0xFFD8`; copy to a temp `.jpg`, open `ExifInterface(file)`, call `setLatLong`, `setAltitude` when non-null, set `TAG_GPS_IMG_DIRECTION` with `Locale.US` `"%.2f"` and ref `"T"`, set UTC `TAG_GPS_DATESTAMP` (`yyyy:MM:dd`) and `TAG_GPS_TIMESTAMP` (`HH:mm:ss`) from `timestampMillis`, call `saveAttributes()`, return bytes, delete temp in `finally`. On non-JPEG or I/O failure return original bytes unchanged.
- `Gallery.savePhoto`: apply `PhotoMetadata.writeGps` first when `location != null`, then existing `PhotoSphere.tag` for 2:1; save through MediaStore and return `SavedMedia(name, uri, "image/jpeg")` using the URI returned by `resolver.insert`. Same return shape for video with `"video/mp4"`.
- Change `Gallery.timestamp()` to `SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)` so multi-shot names do not collide.
- Update `MediaSink`, `AndroidMediaSink`, `NoOpMediaSink`, and only the `.name` usage in `LiveViewModel.capturePhoto`/`stopRecordingInternal` for this task.

- [ ] **Step 4: Run tests to verify they pass**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.media.*' --tests 'cl.frabarz.hacam.ui.live.LiveViewModelTest' --console=plain`  
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts app/src/main/java/cl/frabarz/hacam/media app/src/main/java/cl/frabarz/hacam/ui/live/LiveViewModel.kt app/src/test/java/cl/frabarz/hacam/media app/src/test/java/cl/frabarz/hacam/ui/live/FakeMediaSink.kt app/src/test/java/cl/frabarz/hacam/ui/live/LiveViewModelTest.kt
git commit -m "media: return saved media and write GPS EXIF"
```

---

### Task 3: Photo and video self-timer

**Files:**
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/live/LiveUiState.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/live/LiveViewModel.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/live/LiveScreen.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/MainActivity.kt`
- Test: `app/src/test/java/cl/frabarz/hacam/ui/live/LiveViewModelTest.kt`
- Test: `app/src/test/java/cl/frabarz/hacam/ui/live/LiveScreenTest.kt`

**Interfaces:**
- `LiveUiState` adds:
  ```kotlin
  enum class CaptureTarget { PHOTO, VIDEO }
  data class CaptureCountdown(val target: CaptureTarget, val secondsRemaining: Int, val totalSeconds: Int)
  // fields on LiveUiState:
  val timerSeconds: Int = 0
  val countdown: CaptureCountdown? = null
  ```
- `LiveViewModel` adds `fun cycleTimer()` and `fun cancelCountdown()`; append `private val countdownTick: suspend () -> Unit = { delay(1000) }` to the constructor.
- `LiveTestTags` adds `TIMER = "live_timer"`, `COUNTDOWN = "live_countdown"`, `COUNTDOWN_CANCEL = "live_countdown_cancel"`.

- [ ] **Step 1: Write failing timer tests**

`LiveViewModelTest` (use a `Channel<Unit>(UNLIMITED)` passed as `countdownTick = { tick.receive() }`):
- `timer cycles off 3s 10s 20s off`: `cycleTimer()` yields `0,3,10,20,0`.
- `photo timer counts down then captures after zero`: `capturePhoto(Deg90)` sets `countdown = CaptureCountdown(PHOTO, 3, 3)`, no photo yet; send three ticks → photoCalls once, countdown null, timerSeconds still 3.
- `video timer counts down then starts recording`: with timer 3 and mic true, `toggleRecording(true)` sets VIDEO countdown; ticks reach zero → `isRecording` true and engine calls contain `startRecording`.
- `cancel countdown prevents capture`: start photo countdown, `cancelCountdown()` clears it, send tick/runCurrent → no photo call.
- `busy timer cycle is ignored`: while `isSavingPhoto`, `isRecording`, or countdown active, `cycleTimer()` leaves `timerSeconds` unchanged.
- `disconnect resets timer and cancels countdown`: countdown active with timer 10 → `disconnect()` clears countdown, sets `timerSeconds = 0`, and no later photo/record occurs.
- `power off and shutdown reset timer and cancel countdown`: same cleanup via `powerOff()` and `shutdown()`; no capture occurs.

`LiveScreenTest`:
- idle screen shows `live_timer` with `Timer off` and invokes `onCycleTimer`.
- state `timerSeconds = 10` shows `Timer 10s` and selected semantics; `0` is unselected.
- `countdown = CaptureCountdown(PHOTO, 7, 10)` displays `7` via `live_countdown`, `Cancel` via `live_countdown_cancel` invokes callback, and shutter/record/settings/resolution/timer are disabled while projection/level stay enabled.

- [ ] **Step 2: Run tests to verify they fail**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.ui.live.LiveViewModelTest' --tests 'cl.frabarz.hacam.ui.live.LiveScreenTest' --console=plain`  
Expected: FAIL (new fields/methods/UI missing).

- [ ] **Step 3: Implement timer state machine and UI**

- `LiveViewModel`: `cycleTimer()` cycles `listOf(0, 3, 10, 20)` only when connected and not saving/recording/counting down. `capturePhoto` and `toggleRecording` (after mic permission check) enter `startCountdown(target)` when `timerSeconds > 0`; timer `0` keeps the existing immediate paths. Countdown emits `totalSeconds` then decrements after each `countdownTick()`; at zero clear `countdown` and dispatch to the existing photo/recording start path. `cancelCountdown()` cancels the countdown job and clears `countdown` without dispatching; disconnect/powerOff/shutdown cancel the job, clear `countdown`, and reset `timerSeconds = 0`. Snapshot the orientation at shutter tap.
- `LiveScreen`: add `onCycleTimer` and `onCancelCountdown` callbacks (default `{}`) and wire `MainActivity`. Add fourth `AdjustmentButton` with label `timerLabel(uiState.timerSeconds)` (`Timer off`, `Timer 3s`, `Timer 10s`, `Timer 20s`), selected when `timerSeconds > 0`, disabled while recording/saving/counting down; use compact spacing so four controls fit, keep 48dp touch targets. While `countdown != null`, show centered large tabular numeral + plain `Cancel` button tagged as above; disable shutter, record, settings, resolution, timer; keep projection/level enabled. Apply countdown state to existing disabled logic.

- [ ] **Step 4: Run tests to verify they pass**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.ui.live.*' --console=plain`  
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/cl/frabarz/hacam/ui/live/LiveUiState.kt app/src/main/java/cl/frabarz/hacam/ui/live/LiveViewModel.kt app/src/main/java/cl/frabarz/hacam/ui/live/LiveScreen.kt app/src/main/java/cl/frabarz/hacam/MainActivity.kt app/src/test/java/cl/frabarz/hacam/ui/live/LiveViewModelTest.kt app/src/test/java/cl/frabarz/hacam/ui/live/LiveScreenTest.kt
git commit -m "live: add photo and video self-timer"
```

---

### Task 4: Multi-shot photo sequence and shots preference

**Files:**
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/live/LiveUiState.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/live/LiveViewModel.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/live/LiveScreen.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/live/LiveViewModelFactory.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/settings/SettingsUiState.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/settings/SettingsViewModel.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/settings/SettingsViewModelFactory.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/settings/SettingsScreen.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/MainActivity.kt`
- Test: `LiveViewModelTest.kt`, `LiveScreenTest.kt`, `SettingsViewModelTest.kt`, `SettingsScreenTest.kt`, `FakeCameraEngine.kt`, `FakeMediaSink.kt`

**Interfaces:**
- `LiveUiState` adds `val photoSequenceIndex: Int = 0`, `val photoSequenceTotal: Int = 0`.
- `LiveViewModel` appends `private val capturePreferences: CapturePreferences = InMemoryCapturePreferences()`; `LiveViewModelFactory` takes/passes preferences; `MainActivity` passes `container.capturePreferences`.
- `SettingsUiState` adds `val photosPerShutter: Int = 1`; `SettingsViewModel(session, preferences)` adds `fun setPhotosPerShutter(value: Int)`; factory takes `CapturePreferences`.
- `SettingsScreen` adds `onPhotosPerShutterChange: (Int) -> Unit` and uses tags `settings_photos_per_shutter_1` / `_3`.
- `LiveTestTags` adds `SEQUENCE_STATUS = "live_sequence_status"`.
- Test fakes: `FakeCameraEngine` adds `var failPhotoAtCall: Int? = null` (1-based) and `var onTakePhoto: (Int) -> Unit = {}` (called after incrementing call count, before returning/throwing); `FakeMediaSink` adds `var beforeSave: suspend () -> Unit = {}` called before recording/saving a photo.

- [ ] **Step 1: Write failing multi-shot and settings tests**

`LiveViewModelTest`:
- `three-shot sequence saves three photos sequentially`: prefs 3, fake engine photo returns JPEG; `capturePhoto()` results in 3 `takePhoto` calls and 3 entries in `media.savedPhotos`; `message == "Saved 3 photos"`; sequence fields cleared after completion; `isSavingPhoto` false. Use `onTakePhoto = { call -> recordedIndices += vm.state.value.photoSequenceIndex }` and assert `recordedIndices == listOf(1, 2, 3)`.
- `failure on second shot stops sequence and reports error`: prefs 3, `failPhotoAtCall = 2`; only first saved; `isSavingPhoto` false; message non-null; exactly 2 `takePhoto` calls.
- `disconnect during in-flight save clears busy and sequence state`: prefs 3, `beforeSave = { gate.await() }`; trigger capture, then `disconnect()`; assert `savedPhotos` empty, `isSavingPhoto == false`, `photoSequenceTotal == 0`, and no later save after completing the gate.
- existing single-photo tests still save one photo and message `Saved HaCam_photo.jpg`.

`SettingsViewModelTest`:
- `photos per shutter updates preference and state`: set 3 → prefs flow 3, state 3; set 1 → 1.
- existing tests construct `SettingsViewModel(session, InMemoryCapturePreferences())`.

`LiveScreenTest`:
- state `photoSequenceTotal = 3, photoSequenceIndex = 2, isSavingPhoto = true` shows `Photo 2 of 3` via `live_sequence_status`; total 1 shows no sequence status.

`SettingsScreenTest`:
- `Photos per shutter` row shows both segmented buttons, selected state follows `photosPerShutter`, clicking 3 fires `onPhotosPerShutterChange(3)` and selected semantics update.

- [ ] **Step 2: Run tests to verify they fail**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.ui.live.*' --tests 'cl.frabarz.hacam.ui.settings.*' --console=plain`  
Expected: FAIL (sequence/preference UI missing).

- [ ] **Step 3: Implement sequence and settings preference UI**

- `LiveViewModel`: replace single-photo start with a sequence coroutine that snapshots `capturePreferences.photosPerShutter.value` (`1` or `3`) at photo trigger, sets `isSavingPhoto = true`, `photoSequenceIndex/Total`, clears previous notice/lastSaved, loops `takePhoto` → save sequentially, increments index before each shot, and on success sets `message` to `Saved <name>` (1) or `Saved <total> photos` (3). On failure report exception text and stop; in `finally` clear sequence fields and `isSavingPhoto`. Store/cancel the capture job on disconnect/power-off/shutdown. Keep existing live flag behavior.
- `LiveScreen`: when `isSavingPhoto && photoSequenceTotal > 1`, show flat dark strip `Photo <index> of <total>` tagged `live_sequence_status`.
- Settings: add `Photos per shutter` segmented row (`SingleChoiceSegmentedButtonRow`, options `1`/`3`) after camera settings rows in the LazyColumn; wire ViewModel prefs collection and setter; pass preferences through factory and MainActivity. `SettingsViewModel` collects `photosPerShutter` updates into state.

- [ ] **Step 4: Run tests to verify they pass**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.ui.live.*' --tests 'cl.frabarz.hacam.ui.settings.*' --console=plain`  
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/cl/frabarz/hacam/ui/live app/src/main/java/cl/frabarz/hacam/ui/settings app/src/main/java/cl/frabarz/hacam/MainActivity.kt app/src/test/java/cl/frabarz/hacam/ui/live app/src/test/java/cl/frabarz/hacam/ui/settings
git commit -m "live: add multi-shot photo sequences"
```

---

### Task 5: Capture notices, auto-dismiss, and external viewer

**Files:**
- Create: `app/src/main/java/cl/frabarz/hacam/media/MediaViewer.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/live/LiveUiState.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/live/LiveViewModel.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/live/LiveScreen.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/MainActivity.kt`
- Test: `app/src/test/java/cl/frabarz/hacam/media/MediaViewerTest.kt`
- Test: `LiveViewModelTest.kt`, `LiveScreenTest.kt`

**Interfaces:**
- `LiveUiState` adds `val lastSaved: SavedMedia? = null`.
- `LiveViewModel` appends `private val noticeDelay: suspend () -> Unit = { delay(4000) }`, adds `fun openFailed()` setting message `No app can open this file` with `lastSaved = null`; `dismissMessage()` clears message and lastSaved and cancels auto-dismiss.
- `LiveScreen` adds `onViewSaved: (SavedMedia) -> Unit = {}` and `onDismissMessage: () -> Unit = {}`.
- `MediaViewer`:
  ```kotlin
  object MediaViewer {
      fun intent(saved: SavedMedia): Intent
  }
  ```
- `LiveTestTags` adds `SAVED_BANNER = "live_saved_banner"`, `VIEW_SAVED = "live_view_saved"`, `DISMISS_MESSAGE = "live_dismiss_message"`.

- [ ] **Step 1: Write failing notice/viewer tests**

`LiveViewModelTest` (with `noticeDelay = { noticeGate.receive() }`):
- photo success sets `lastSaved` to the saved `SavedMedia` and message `Saved HaCam_photo.jpg`; video success sets video `lastSaved` and `Saved HaCam_video.mp4`.
- sending the notice gate clears `message`/`lastSaved`; a new capture cancels the previous dismiss job so an old gate cannot clear the new notice.
- `dismissMessage()` clears notice and `lastSaved`.
- save failure sets error message and `lastSaved == null`; `openFailed()` sets error message and clears `lastSaved`.
- `Saved 3 photos` notice carries the last saved media URI.

`MediaViewerTest` (Robolectric): intent action `ACTION_VIEW`, data URI, MIME type, and `FLAG_GRANT_READ_URI_PERMISSION`.

`LiveScreenTest`:
- saved state shows `live_saved_banner` with message and `live_view_saved`; clicking View passes `SavedMedia`; no Dismiss button on saved state.
- error state (`message` non-null, `lastSaved = null`) shows banner and `Dismiss` tag; clicking calls `onDismissMessage`; View does not exist.
- with `isRecording = true` or `isSavingPhoto = true`, `live_view_saved` is disabled (given a `lastSaved` state).
- banner does not render when `message == null`.

- [ ] **Step 2: Run tests to verify they fail**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.media.MediaViewerTest' --tests 'cl.frabarz.hacam.ui.live.*' --console=plain`  
Expected: FAIL (notice/viewer missing).

- [ ] **Step 3: Implement notice state, banner, and viewer intent**

- `LiveViewModel`: maintain a notice auto-dismiss job; schedule only for saved media using `noticeDelay`, clear only if the current message still matches; cancel it on new capture/dismiss/disconnect/power-off/shutdown. Set `lastSaved` on successful photo/video saves; clear it on failure/new capture. Starting a new photo capture or recording start clears the previous message, `lastSaved`, and dismissal job. Photo/video failure keeps an error message and no View.
- `MediaViewer.intent`: `Intent(ACTION_VIEW).setDataAndType(saved.uri, saved.mimeType).addFlags(FLAG_GRANT_READ_URI_PERMISSION)`.
- `MainActivity`: `onViewSaved = { saved -> try { startActivity(MediaViewer.intent(saved)) } catch (e: ActivityNotFoundException) { viewModel.openFailed() } }`; pass `onDismissMessage = viewModel::dismissMessage`.
- `LiveScreen`: show a flat dark banner under top row/thermal warning when `message != null`; text left, `View` text button when `lastSaved != null` else `Dismiss` text button. `View` is disabled while `isRecording || isSavingPhoto`. Keep constraints (no glass/icons). Ensure banner doesn't collide with thermal strip; tests verify tags.

- [ ] **Step 4: Run tests to verify they pass**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.media.MediaViewerTest' --tests 'cl.frabarz.hacam.ui.live.*' --console=plain`  
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/cl/frabarz/hacam/media/MediaViewer.kt app/src/main/java/cl/frabarz/hacam/ui/live app/src/main/java/cl/frabarz/hacam/MainActivity.kt app/src/test/java/cl/frabarz/hacam/media/MediaViewerTest.kt app/src/test/java/cl/frabarz/hacam/ui/live
git commit -m "live: show capture notices and viewer action"
```

---

### Task 6: Location source, Save photo location setting, and geotag capture flow

**Files:**
- Create: `app/src/main/java/cl/frabarz/hacam/location/LocationSource.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/location/AndroidLocationSource.kt`
- Modify: `app/src/main/AndroidManifest.xml`
- Modify: `app/src/main/java/cl/frabarz/hacam/di/AppContainer.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/live/LiveViewModel.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/live/LiveViewModelFactory.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/settings/SettingsUiState.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/settings/SettingsViewModel.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/ui/settings/SettingsScreen.kt`
- Modify: `app/src/main/java/cl/frabarz/hacam/MainActivity.kt`
- Test: `FakeLocationSource.kt` (new test helper), `LiveViewModelTest.kt`, `SettingsViewModelTest.kt`, `SettingsScreenTest.kt`, `MainActivityTest.kt`, `AndroidLocationSourceTest.kt`

**Interfaces:**
- Produce:
  ```kotlin
  interface LocationSource { suspend fun currentLocation(): PhotoLocation? }
  object NoLocationSource : LocationSource { override suspend fun currentLocation(): PhotoLocation? = null }
  class AndroidLocationSource(context: Context) : LocationSource
  internal fun locationProviderCandidates(
      fineGranted: Boolean,
      coarseGranted: Boolean,
      gpsEnabled: Boolean,
      networkEnabled: Boolean,
  ): List<String>
  ```
- `AppContainer` gains `val locationSource: LocationSource`; default constructs `AndroidLocationSource(appContext)`.
- `LiveViewModel` appends `private val locationSource: LocationSource = NoLocationSource`, `private val locationWaitMs: Long = 5_000L`; `LiveViewModelFactory` takes/passes location source.
- `SettingsUiState` adds `val saveLocation: Boolean = false`; `SettingsViewModel` adds `fun setSaveLocation(enabled: Boolean)` and `fun reportLocationPermissionDenied()` setting `error = "Location permission required"`.
- `SettingsScreen` adds `onSaveLocationChange: (Boolean) -> Unit`; tags `settings_save_location_off` / `settings_save_location_on`.

- [ ] **Step 1: Write failing location/settings/live tests**

`AndroidLocationSourceTest`: test `locationProviderCandidates` returns `listOf(GPS_PROVIDER, NETWORK_PROVIDER)` for fine+coarse+gps+network, `listOf(NETWORK_PROVIDER)` for coarse-only with both enabled, and `emptyList()` when neither permission or providers enabled.

`LiveViewModelTest` with `FakeLocationSource(var location: PhotoLocation? = ..., var calls = 0, var suspendForever = false)`:
- `location off does not request fix and passes null`: prefs saveLocation=false → location source calls 0, `media.savedLocations` `[null]`, message no `no location`.
- `location on passes fix and reuses one fix for three shots`: prefs `photos=3, saveLocation=true`; source returns `PhotoLocation(48.8566, 2.3522)`; 3 saved locations all equal it, source calls 1, message `Saved 3 photos` without suffix.
- `location request starts at shutter tap before countdown ends`: timer 10 + saveLocation on; after `capturePhoto()` location source calls 1 immediately while countdown active.
- `missing location saves with suffix and clears request`: prefs saveLocation on, source suspends/cancels or returns null, `locationWaitMs = 0`; photo saved with null location, message ends with ` — no location`, busy false.
- `cancel/disconnect during countdown cancels location request`: source suspended; `cancelCountdown()`/`disconnect()` clears countdown and does not save.
- `one fix timing out is not awaited again`: 3-shot with source suspending and `locationWaitMs = 0`; all 3 save with null and source calls 1.

`SettingsViewModelTest`:
- `save location updates preference and state`; `permission denied message` `Location permission required`; existing tests pass `InMemoryCapturePreferences`.
`SettingsScreenTest`:
- `Save photo location` row shows `Off`/`On`, selected semantics, clicking On calls callback.
`MainActivityTest`:
- manifest declares `ACCESS_FINE_LOCATION` and `ACCESS_COARSE_LOCATION`.

- [ ] **Step 2: Run tests to verify they fail**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.location.*' --tests 'cl.frabarz.hacam.ui.settings.*' --tests 'cl.frabarz.hacam.ui.live.*' --tests 'cl.frabarz.hacam.MainActivityTest' --console=plain`  
Expected: FAIL (location source/permission/geotag missing).

- [ ] **Step 3: Implement location source, permission UX, and geotag integration**

- Manifest adds both location permissions (no location request at app launch).
- `AndroidLocationSource`: check `ACCESS_FINE_LOCATION`/`ACCESS_COARSE_LOCATION` via `ContextCompat.checkSelfPermission`; use `LocationManager` (no Play Services) and `LocationManagerCompat.getCurrentLocation` with `CancellationSignal` on each candidate provider; race eligible providers (GPS requires fine + enabled; network when enabled), return the first fix as `PhotoLocation` (lat, lon, altitude if `hasAltitude`, bearing if `hasBearing`, `time`), cancel other requests/cleanup via `suspendCancellableCoroutine`; return null on permission/provider/failure. Never call `getLastKnownLocation`.
- Settings add `Save photo location` segmented row (`Off`/`On`) after `Photos per shutter`; `SettingsViewModel` collects `saveLocation` from preferences and setter; permission denied message.
- `MainActivity`: inside the Settings branch create location permission launcher via `rememberLauncherForActivityResult(RequestMultiplePermissions())`; `onSaveLocationChange`: turning Off calls `setSaveLocation(false)`; turning On with fine/coarse already granted calls `setSaveLocation(true)`, otherwise launches both permissions; on result grant `fine || coarse` → true, else `reportLocationPermissionDenied()`.
- `LiveViewModel`: in `capturePhoto` when photo target and `capturePreferences.saveLocation.value` is true, start a single `Deferred<PhotoLocation?>` via `locationSource.currentLocation()` before any countdown; store it for the sequence, cancel it on cancel/disconnect/power-off/shutdown or if capture is abandoned. When saving, on the first shot await `withTimeoutOrNull(locationWaitMs) { fix.await() }` (only if the fix is not already resolved); if null/timeout cancel the deferred and mark location unavailable; reuse resolved location (including null) for later shots without waiting. Pass location to `mediaSink.savePhoto(jpeg, location)` when available. If `saveLocation` was true and final location is null, append ` — no location` to the saved notice (for `Saved 3 photos` append `Saved 3 photos — no location`). If preference false, never call location source, pass null, no suffix.
- Wire `container.locationSource` through `AppContainer` and `LiveViewModelFactory`.

- [ ] **Step 4: Run tests to verify they pass**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.location.*' --tests 'cl.frabarz.hacam.ui.settings.*' --tests 'cl.frabarz.hacam.ui.live.*' --tests 'cl.frabarz.hacam.MainActivityTest' --console=plain`  
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/AndroidManifest.xml app/src/main/java/cl/frabarz/hacam/location app/src/main/java/cl/frabarz/hacam/di/AppContainer.kt app/src/main/java/cl/frabarz/hacam/ui/live app/src/main/java/cl/frabarz/hacam/ui/settings app/src/main/java/cl/frabarz/hacam/MainActivity.kt app/src/test/java/cl/frabarz/hacam/location app/src/test/java/cl/frabarz/hacam/ui/live app/src/test/java/cl/frabarz/hacam/ui/settings app/src/test/java/cl/frabarz/hacam/MainActivityTest.kt
git commit -m "location: add optional photo geotagging"
```

---

### Task 7: Documentation and whole-project verification

**Files:**
- Modify: `docs/architecture.md`
- Modify: `docs/hardware-notes.md`
- Modify: `docs/hardware-test-checklist.md`

**Interfaces:**
- Consumes all prior tasks; no code interface changes.

- [ ] **Step 1: Update docs**

- `docs/architecture.md`: document timer/countdown/multi-shot ownership in `LiveViewModel`, `CapturePreferences`, notice/viewer flow, `PhotoMetadata` GPS EXIF + GPano ordering, `LocationSource`, permission launcher, and persisted vs session state.
- `docs/hardware-notes.md`: record implementation/unit-test status and that on-device verification of timer, multi-shot, notifications/viewer, and geotagging is pending until the phone/camera is connected.
- `docs/hardware-test-checklist.md`: add `## 10. Solo capture and photo geotagging` with checks for 3s/10s/20s photo & record timers, cancel, 3-shot sequence, save banner/View (including no-viewer fallback), GPS EXIF/GPano when On, no GPS when Off, denied permission, approximate permission, and auto-dismiss/Dismiss.

- [ ] **Step 2: Run full gates**

Run: `nix develop -c gradle test lint assembleDebug assembleRelease --console=plain`  
Expected: BUILD SUCCESSFUL.

Run: `nix develop -c scripts/verify-apk.sh app/build/outputs/apk/release/app-release.apk`  
Expected: `Verification successful` / `APK verification successful`.

- [ ] **Step 3: Commit docs**

```bash
git add docs/architecture.md docs/hardware-notes.md docs/hardware-test-checklist.md
git commit -m "docs: record solo capture and geotagging behavior"
```
