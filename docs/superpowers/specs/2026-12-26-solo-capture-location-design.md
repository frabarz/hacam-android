# Solo Capture and Photo Location — Design

**Date:** 2026-12-26
**Status:** Draft, awaiting approval

## Intent

HaCam is used for occasional vacations and visits to special places, not action
sports. The camera stays tethered to the phone, so the useful first additions
are controls for taking photos or starting video while the user is also in the
frame, plus optional location metadata for remembering where a photo was taken.

The user chose **A+B**: the solo shutter pack plus optional phone-based photo
geotagging. Advanced capture modes and an editing/gallery workflow are deferred
until later.

## Goals

- Add a self-timer for both **Photo** and **Record**, selectable on the live
  screen as `Off`, `3s`, `10s`, or `20s`.
- Show a visible countdown over the preview and let the user cancel it before
  capture starts.
- Allow `1` or `3` photos per shutter press. Multiple photos are captured
  sequentially, each after the previous camera capture and save finish; the
  camera cannot do a true high-speed burst.
- Replace invisible capture feedback with a visible saved/error banner and a
  `View` action that opens the saved item in the system viewer.
- Add an optional, off-by-default **Save photo location** preference. When
  enabled and permitted, write phone GPS coordinates and available fix details
  into photo JPEG EXIF while preserving the existing GPano XMP tagging.
- Persist `Photos per shutter` and `Save photo location`; reset the live timer
  to `Off` when the camera disconnects/reconnects or the app restarts.

## Non-goals

- Interval shooting, time-lapse, rapid burst, loop recording, pre-recording,
  dashcam mode, and scheduled capture.
- Live streaming, webcam mode, or firmware update.
- In-app gallery, editing, 360 playback, or flat reframing/export.
- Video geotagging. Only JPEG photos receive location metadata.
- Reverse geocoding, address/place names, location history, or a map UI.
- Background capture or retaining the camera connection while the app is
  stopped.
- Timer for power-off, settings sync, or any action other than photo and video
  capture.
- Camera protocol, Rust JNI, recording encoder, or settings-camera behavior
  changes.

## Constraints

- The pending `feat/settings-radio-slider` branch contains the segmented
  settings controls and EV slider that this work builds on. It must be merged
  into `main` before implementation starts.
- UI-smell guardrails from the overlay-dock design still apply: no live badge,
  fps/model telemetry, glassmorphism, or decorative icons; plain text controls
  in the live adjustment row; white = selected, amber = thermal warning, red =
  recording/error; no marketing copy.
- minSdk is 29, target/compile SDK 36. No Google Play Services dependency.
- Existing `MainActivity` owns permission launchers and external intents;
  `LiveViewModel` and `SettingsViewModel` remain testable with fakes.
- MediaStore saves remain permission-free on API 29+ under
  `Pictures/HaCam` and `Movies/HaCam`.
- `androidx.exifinterface:exifinterface:1.3.6` is already present in the local
  Gradle cache and will be added to the version catalog for GPS EXIF writing.

## Approaches considered

1. **A — Solo shutter pack only.** Self-timer, countdown/cancel, multi-shot
   photos, save banner, and external `View`. Smallest useful first step; no
   new permissions.
2. **B — A + phone location metadata.** Adds an opt-in geotag preference,
   location permission, and GPS EXIF writing. Chosen with A because travel
   photos benefit from location and the feature is independent.
3. **C — Travel capture toolkit.** Adds advanced modes, loop recording, and
   in-app gallery/editing. Rejected for now: larger risk, duplicates apps that
   already view/edit media, and the user does not shoot action footage.

## Design

### Live capture state

Add capture fields to `LiveUiState`:

```kotlin
enum class CaptureTarget { PHOTO, VIDEO }

data class CaptureCountdown(
    val target: CaptureTarget,
    val secondsRemaining: Int,
    val totalSeconds: Int,
)

data class SavedMedia(
    val name: String,
    val uri: Uri,
    val mimeType: String,
)
```

State fields:

- `timerSeconds: Int = 0` — `0`, `3`, `10`, or `20`; live-session state only.
- `countdown: CaptureCountdown? = null` — non-null while waiting to capture.
- `isSavingPhoto` — true for the entire single/multi-shot sequence, keeping the
  shutter progress indicator and disables in place.
- `photoSequenceIndex: Int = 0`, `photoSequenceTotal: Int = 0` — when total > 1,
  display `Photo <index> of <total>` while the sequence is active.
- `lastSaved: SavedMedia? = null` — most recent saved photo or video; drives
  the `View` action.
- `message: String?` — reused for errors and saved notices. Connected screen
  must now display it. `lastSaved` is cleared when starting a new capture or
  when a later capture fails, so `View` only appears for the current notice.

`CapturePreferences` (SharedPreferences-backed app singleton in
`AppContainer`) persists:

- `photosPerShutter: StateFlow<Int>` — `1` or `3`, default `1`.
- `saveLocation: StateFlow<Boolean>` — default `false`.

`LiveViewModel` reads the current `photosPerShutter` at capture trigger and the
current `saveLocation` for geotagging. A snapshot is used for the whole
sequence.

### Timer and multi-shot behavior

- Add a fourth plain text control to the live adjustment row:
  `Timer off`, `Timer 3s`, `Timer 10s`, or `Timer 20s`. Tapping cycles
  `Off → 3s → 10s → 20s → Off`. White/selected underline when non-zero, like
  `Level`. Use `testTag("live_timer")`; keep existing tags.
- The timer control is disabled while recording, saving, or counting down.
  Resolution is also disabled while counting down; projection and leveling
  remain available.
- **Photo:** tapping the shutter with timer `0` starts capture immediately.
  With a timer, enter `CaptureCountdown(PHOTO, ...)`, update each second using
  an injectable one-second tick, then capture at zero. While counting down,
  shutter, Record, Settings, Resolution, and Timer are disabled; a plain
  `Cancel` action cancels the job and returns to idle without touching the
  camera.
- **Multi-shot:** after the countdown (or immediately when timer is off), take
  `photosPerShutter` photos one at a time. Each iteration waits for
  `session.takePhoto` to return, optionally gathers the shared location fix,
  then saves through `mediaSink.savePhoto`. The next capture starts only after
  the previous save completes. A camera or save failure stops the sequence and
  reports the error; earlier saved shots remain saved.
- **Record:** tapping Record with the microphone permission already handled:
  timer `0` starts recording immediately; timer > 0 shows
  `CaptureCountdown(VIDEO, ...)`, then calls the recording start path at zero.
  Cancelling the countdown does not start recording. Recording remains
  immediately stoppable once started.
- Timer selection persists for the connected session so repeated solo shots do
  not need resetting, but resets to `Off` on disconnect, power-off, or app
  restart.
- Countdown, photo sequence, and capture jobs are stored/cancelled on
  disconnect, power-off, detach, or `shutdown`; no capture or save continues
  after cancellation. Cancellation clears `countdown`, `isSavingPhoto`, and
  sequence fields.

### Countdown and status UI

- Countdown overlay centered over the preview: large white tabular numeral
  plus a plain `Cancel` text action on a flat dark surface/backdrop. Tags:
  `live_countdown`, `live_countdown_cancel`. No explanatory/marketing copy.
- Multi-shot status: compact flat dark strip showing `Photo 1 of 3` (and so on)
  while `photoSequenceTotal > 1` and the sequence is active. Tag:
  `live_sequence_status`.
- Saved/error notice: a flat dark banner below the top row (and thermal
  warning) displaying `uiState.message`; when `lastSaved != null`, show a plain
  `View` text button (`live_view_saved`) on the right. Tag the banner
  `live_saved_banner`. Successful saved notices auto-dismiss after 4 seconds
  using an injectable delay/clock. Error notices remain until the user taps a
  plain `Dismiss` text button (`live_dismiss_message`) or another capture/action
  replaces them. Starting a new capture clears the previous notice and cancels
  its dismissal. `LiveScreen` takes `onDismissMessage` wired to
  `LiveViewModel.dismissMessage()`.
- Exact success messages:
  - photo(s): `Saved <name>` for one photo, `Saved 3 photos` for a multi-shot;
  - video: `Saved <name>`;
  - geotag expected but unavailable: append ` — no location` to the notice.
- `View` calls `onViewSaved: (SavedMedia) -> Unit` in `LiveScreen`; MainActivity
  starts `Intent.ACTION_VIEW` with the content URI and MIME type plus
  `FLAG_GRANT_READ_URI_PERMISSION`. If no activity handles it, report a normal
  error notice through the ViewModel rather than crashing. `View` is disabled
  while recording or saving.
- While photo saving is active, existing shutter progress, disabled Settings,
  disabled Record, and disabled shutter behaviors remain.

### MediaSink and saved-media result

Change `MediaSink` to return enough information to open the saved item:

```kotlin
data class SavedMedia(val name: String, val uri: Uri, val mimeType: String)

interface MediaSink {
    suspend fun savePhoto(jpeg: ByteArray, location: PhotoLocation? = null): SavedMedia
    suspend fun saveVideo(file: File): SavedMedia
}
```

`Gallery.savePhoto`/`saveVideo` insert into MediaStore and return the new row's
`ContentUris.withAppendedId(...)` URI and MIME type. `NoOpMediaSink` and test
fakes return a dummy URI/name but still implement the same shape.

Photo filenames remain `HaCam_<timestamp>.jpg`; include milliseconds in the
timestamp to prevent collisions across quick multi-shot saves (and use the
same helper for videos). The visible saved notice uses the returned name.

### Photo location metadata

Add a pure metadata layer:

- `data class PhotoLocation(val latitude: Double, val longitude: Double, val altitudeMeters: Double? = null, val bearingDegrees: Float? = null, val timestampMillis: Long? = null)`.
- `PhotoMetadata.writeGps(jpeg: ByteArray, location: PhotoLocation): ByteArray`
  uses `androidx.exifinterface.media.ExifInterface` via a temporary file in
  app cache (IO dispatcher), writes GPS latitude/longitude/ref, altitude/ref
  when present, image direction/ref `T` when present, and GPS timestamp/date
  when present, then returns updated JPEG bytes. It must preserve other EXIF
  and image bytes.
- `Gallery.savePhoto` applies GPS EXIF first when `location != null`, then
  applies existing `PhotoSphere.tag` for 2:1 images. GPano XMP and GPS EXIF
  must coexist; a 2:1 geotagged photo must still be recognized as an
  equirectangular photo sphere.
- No GPS fields are written when the preference is off or location is null.
  No location metadata is written to videos.

### Location preference and permission flow

- Manifest adds `ACCESS_FINE_LOCATION` and `ACCESS_COARSE_LOCATION`.
- Settings gains two app-preference controls after the camera setting rows,
  before the fixed bottom actions:
  - `Photos per shutter`: segmented buttons `1` / `3`.
  - `Save photo location`: segmented buttons `Off` / `On`.
  Tags: `settings_photos_per_shutter_1`, `settings_photos_per_shutter_3`,
  `settings_save_location_off`, `settings_save_location_on`.
- Preferences are read/updated through `SettingsViewModel` (or an injected
  preference object owned by `AppContainer`), so leaving/re-entering Settings
  and restarting the app retain their values.
- Turning `Save photo location` **On** requests fine+coarse location permission
  at that moment through an activity-result launcher in `MainActivity`. If
  either fine or coarse is granted, persist `true`; if denied, keep `false`
  and show `Location permission required` in Settings. Turning it **Off**
  persists `false` immediately with no prompt.
- Capture-time behavior:
  - When `saveLocation` is true, a photo capture action starts a single
    location fix request immediately at the shutter tap, concurrently with the
    countdown and camera capture. The request has no separate countdown-phase
    timeout, so a 10s/20s timer gives GPS time to lock; one fix is reused for
    all photos in a 3-shot sequence.
  - Use `LocationManager` directly (no Play Services): prefer GPS when fine
    permission is granted and the provider is enabled, otherwise network; use
    a fresh fix, never a stale last-known location.
  - When the first photo's JPEG is ready, wait at most 5 seconds
    (`locationWaitMs`, injectable) for the shared fix. If it has not arrived,
    cancel the request and save all shots in that sequence without location;
    do not wait again on later shots. If the fix already arrived during the
    countdown/capture, save immediately with no extra delay.
  - If the preference is off, permission was revoked, or no fix arrives within
    that wait, still save the photo without GPS metadata and append
    ` — no location` to the saved notice. Never fail or block the save beyond
    that single bounded wait.
  - `LocationSource` is an injected interface with an Android implementation
    (`AndroidLocationSource`) and a fake for tests. `PhotoLocation` is passed
    through `MediaSink.savePhoto` to `Gallery`/`PhotoMetadata`.
- The phone's current display orientation continues to be captured at shutter
  tap for photo orientation.

### Interaction with existing behaviors

- Photo capture during real camera recording remains impossible; Record and
  Shutter remain mutually excluded as today.
- Mic permission still gates recording; timer never bypasses it.
- Thermal warning, live resolution cycling, projection, leveling, settings
  navigation, power-off, detach cleanup, and recording muxing behavior remain
  unchanged apart from disabling controls during countdown/sequence as above.
- External `View` opens the system viewer/gallery; returning to HaCam keeps the
  connected camera session alive. No in-app media browser is added.

## Files likely touched

- `AndroidManifest.xml` — location permissions.
- `gradle/libs.versions.toml`, `app/build.gradle.kts` — ExifInterface dependency.
- `di/AppContainer.kt` — location source, capture preferences.
- `prefs/CapturePreferences.kt` — SharedPreferences-backed preferences.
- `location/LocationSource.kt`, `location/AndroidLocationSource.kt`.
- `media/PhotoLocation.kt`, `media/PhotoMetadata.kt`, `media/Gallery.kt`,
  `media/MediaSink.kt`, `media/AndroidMediaSink.kt`.
- `ui/live/LiveUiState.kt`, `LiveViewModel.kt`, `LiveScreen.kt`,
  `MainActivity.kt`.
- `ui/settings/SettingsUiState.kt`, `SettingsViewModel.kt`,
  `SettingsViewModelFactory.kt`, `SettingsScreen.kt`.
- Tests: `PhotoMetadataTest`, `CapturePreferencesTest` (if practical),
  `LiveViewModelTest`, `LiveScreenTest`, `SettingsViewModelTest`,
  `SettingsScreenTest`, manifest test, fakes.
- Docs: `docs/architecture.md`, `docs/hardware-notes.md`,
  `docs/hardware-test-checklist.md`.

## Testing and acceptance

- Unit/Robolectric tests:
  - Timer cycles `Off → 3s → 10s → 20s → Off`; countdown updates and cancels
    without calling camera; photo/record start only after zero; timer control
    disabled during recording/saving/countdown.
  - Multi-shot 3 takes three sequential photos and saves all three; progress
    shows `Photo 1 of 3` …; failure aborts and reports; disconnect cancels
    countdown/sequence and leaves no busy state.
  - `Save location` writes no GPS when off; writes lat/lon/altitude/bearing/UTC
    EXIF when on and a fix exists; one fix is shared across a 3-shot sequence;
    missing permission/fix still saves with ` — no location`.
  - Geotagged 2:1 JPEG retains both GPS EXIF and GPano XMP; metadata writer
    rejects/handles malformed JPEG safely.
  - Settings segmented controls update preferences and expose selected states;
    permission denial keeps `Off` and shows the message.
  - Live screen renders the timer label, countdown + Cancel, sequence status,
    saved banner + View, and fires callbacks without live telemetry/glass/icons.
  - Manifest declares fine and coarse location permissions.
- `gradle test lint assembleDebug assembleRelease` and
  `scripts/verify-apk.sh` pass.
- On-device checklist (queued for when the phone/camera is connected):
  - Solo photo with 10s countdown; cancel; 3-shot sequence feedback and files
    in `Pictures/HaCam`.
  - Timer-started video and immediate Stop; audio/video playback still works.
  - Save location on: permission prompt, GPS EXIF in saved JPEG (verify with a
    metadata viewer), GPano sphere opening; off: no GPS fields.
  - Save notice + View opens the system viewer; no-handler fallback does not
    crash; all controls remain above system bars on the moto g84.

## What is left to the builder

- Exact Compose spacing for four adjustment controls on narrow portrait screens
  while keeping 48dp touch targets.
- Exact `LocationManager`/`LocationManagerCompat` call sequence for API 29–36
  and provider fallback details behind `AndroidLocationSource`.
- ExifInterface temp-file/copy mechanics and a small valid JPEG test fixture.
- Whether `CapturePreferencesTest` uses Robolectric SharedPreferences or a
  simple in-memory fake; preference behavior is covered either way.
