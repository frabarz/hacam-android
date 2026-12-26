# Architecture notes

## Ownership and threading

- `MainActivity` owns the Compose UI and USB permission launcher.
- `DefaultAppContainer` owns an application-scoped `CameraSession`, a
  single-thread executor dispatcher named `hacam-camera`, `UsbAccess`, the
  media sink, and the recorder factory.
- `CameraSession` sends every engine call through `withContext(cameraDispatcher)`;
  only one USB transfer runs at a time. A keepalive coroutine sends the
  protocol keepalive after 500 ms without other activity.
- `LiveViewModel` owns the preview polling loop on `frameDispatcher` (default
  `Dispatchers.Default`). A frame is decoded by `VideoDecoder` and, while
  recording, written to `MediaMuxerVideoRecorder`.

## USB file-descriptor lifecycle

1. `UsbAccess.requestPermission()` asks Android for USB permission.
2. On grant, `UsbAccess.open(device)` calls `UsbManager.openDevice()` and keeps
   the `UsbDeviceConnection` alive inside `UsbCameraConnection`.
3. `CameraSession.connect(fd)` calls `RustCameraEngine.open(fd)`.
4. JNI `nativeOpen` calls `dup(fd)`, wraps the duplicate in an `OwnedFd`, and
   `hacam-lib-rs` calls `nusb::Device::from_fd()`, then claims interface 0,
   resets the device, opens communication, and reads identity strings.
5. JNI owns the duplicate; Kotlin owns the original `UsbDeviceConnection`.
   `nativeClose` drops the Rust session; `CameraConnection.close()` closes the
   Android connection exactly once. Do not close the Android connection while
   Rust is using its duplicate.

The Rust fd path works on the tested Moto G84 5G. If another phone rejects
`nusb` claim/wrap, implement a Kotlin `CameraEngine` using
`UsbDeviceConnection.bulkTransfer` (reference: ha360's
`BotTransport`/`HaCam`) and swap it in `DefaultAppContainer`; the rest of the
app is independent of the engine.

## Live screen UI

- The live screen is an edge-to-edge overlay: the 360° preview fills the screen
  behind transparent system bars, with top/bottom gradient scrims for legibility.
- Top row: Settings gear only (below `statusBarsPadding`). While recording, a
  plain `REC m:ss` label appears on the left and Settings is disabled. Capture,
  sequence (`Photo 1 of 3`), and notice rows sit below this row.
- Bottom dock: plain text controls (`projection`, `resolution`, `Level`, and a
  `Timer off`/`Timer 3s`/`Timer 10s`/`Timer 20s` cycle button) above a
  centered Photo shutter and a `Record`/`Stop` action, padded by
  `navigationBarsPadding()`. Controls are flat dark surfaces; no blur/glass.
- While a self-timer countdown is active, a centered countdown overlay shows the
  remaining seconds and a `Cancel` action; resolution, timer, shutter, Record,
  and Settings are disabled until it finishes or is cancelled.
- Power off lives in Settings behind a confirmation dialog, not in the live dock.
- The app uses a fixed dark camera theme and dark transparent system bars.
- `MainActivity` starts in fixed `android:screenOrientation="portrait"` so
  landscape stays blocked, and uses `PortraitOrientationSensor` (gravity, with
  accelerometer fallback) to request `SCREEN_ORIENTATION_PORTRAIT` or
  `SCREEN_ORIENTATION_REVERSE_PORTRAIT` itself. This app-driven flip does not
  depend on system auto-rotate/rotation lock; a middle deadband and axis check
  ignore flat or sideways readings. Photo orientation is read from display
  rotation at shutter tap.

## Media pipeline

- **Live**: camera Annex-B H.264 → `CameraSession.nextFrame()` → `VideoDecoder`
  (MediaCodec → SurfaceTexture) → `PanoRenderer` (OpenGL ES 2.0 ray-cast
  equirectangular viewer).
- **Photo**: `take_picture_and_get` in Rust → JPEG bytes → `PhotoMetadata.writeGps`
  if a location is available → `PhotoSphere.tag` adds GPano XMP if 2:1 →
  MediaStore `DCIM/HaCam` (returns `SavedMedia`).
- **Video**: read `VIDEO_RESOLUTION` setting (9=1920x960, 10=1280x640), stop
  live stream, `start_recording`, record frames through `RecordingGate` (wait
  for SPS/PPS + IDR), mux with `AudioRecorder` AAC → MediaStore
  `DCIM/HaCam`.
- **Settings**: read/write individual Rust `SettingType` values; clock sync
  reads all settings, replaces date/time with local time, writes back. The
  Material 3 settings screen groups rows under `Camera`, `Solo capture`, and
  `Camera actions`, uses a standard back icon, switches for boolean preferences,
  exposed dropdowns for longer option lists, and clickable action rows for
  sync/power-off. It hides a setting when its reported value is not in the
  known option list (CV60 firmware reports bitrate as raw `2` and ignores
  bitrate writes). The top-bar arrow and system Back both return to the live
  screen through `onBack` and `BackHandler`.

## Solo capture and photo geotagging

### State ownership: persisted vs session

- `CapturePreferences` (`SharedCapturePreferences`, SharedPreferences file
  `capture_prefs`) persists `photosPerShutter` (normalized to 1 or 3) and
  `saveLocation` (default off). `DefaultAppContainer` exposes one
  application-scoped instance; `MainActivity` passes it to both
  `LiveViewModel` and `SettingsViewModel`.
- `LiveViewModel` owns all session-only capture state in `LiveUiState`:
  `timerSeconds` (0/3/10/20, not persisted), `countdown`, `isSavingPhoto`,
  `photoSequenceIndex`/`photoSequenceTotal`, `lastSavedPhoto`, `message`
  (notice text), and `lastSaved` (`SavedMedia` for the View action). Countdown
  and notice auto-dismiss jobs are cancelled, the timer resets to off, and
  in-flight photo work is cancelled on disconnect/session loss, power off, and
  shutdown; USB permission denial resets the timer, drops the saved media, and
  shows `USB permission denied`.
- `SettingsViewModel` mirrors `CapturePreferences` flows in `SettingsUiState`
  and writes preference changes back through the interface. Camera settings
  remain Rust-side `SettingType` values, separate from capture preferences.

### Self-timer and multi-shot photos

- `LiveViewModel.capturePhoto()` starts a location fix if Save location is on,
  then either starts a countdown or captures immediately. The countdown is a
  `CaptureCountdown(target = PHOTO|VIDEO, secondsRemaining, totalSeconds)` driven
  by an injectable `countdownTick`; `cancelCountdown()` cancels the job and
  clears the location fix without capturing. `toggleRecording()` uses the same
  countdown with `target = VIDEO` before calling `startRecordingInternal()`.
- Photo capture reads `photosPerShutter` at capture start and runs 1 or 3
  sequential `session.takePhoto()` + `mediaSink.savePhoto()` calls in one
  cancellable job, updating `photoSequenceIndex` before each frame so the UI
  shows `Photo n of total`. The notice reports `Saved <name>`, `Saved 3 photos`,
  or appends `— no location` when location was requested but unavailable.
- Recording start/photo capture clear the previous notice. Settings, timer,
  shutter, and Record are disabled while a countdown, photo save, or recording
  is active; resolution is disabled during recording/countdown but stays enabled
  during photo save (Stop stays available while recording).

### Notices and external viewer

- `LiveViewModel.showNotice(message, saved)` updates `message`/`lastSaved`.
  When `saved != null`, an injectable `noticeDelay` (default 4000 ms) job
  auto-dismisses the notice only if the same message is still showing; error
  notices with `saved == null` stay until `Dismiss`.
- The live `CaptureNotice` shows `View` when `lastSaved != null` (disabled while
  recording or saving) and `Dismiss` otherwise. `MainActivity`'s
  `onViewSaved` launches `MediaViewer.intent(saved)` (`Intent.ACTION_VIEW` with
  the MediaStore URI, MIME type, and `FLAG_GRANT_READ_URI_PERMISSION`). If no
  activity handles it (`ActivityNotFoundException`), `openFailed()` replaces
  the notice with `No app can open this file`.

### Metadata ordering

- `Gallery.savePhoto(context, jpeg, location)` writes GPS tags first with
  `PhotoMetadata.writeGps(jpeg, location)` using `ExifInterface` on a temp
  file: latitude/longitude, optional altitude, GPS image direction as a
  hundredths rational (ref `T`), and UTC GPS date/time; invalid JPEGs or IO
  failures return the original bytes unchanged.
- It then decodes bounds; for 2:1 equirectangular JPEGs `PhotoSphere.tag`
  inserts the GPano XMP APP1 segment immediately after SOI. Doing GPS EXIF first
  and GPano XMP second keeps the EXIF segment intact while adding panorama
  metadata. Both happen before the MediaStore insert/write with `IS_PENDING`.

### Location source and permission flow

- `LocationSource.currentLocation(): PhotoLocation?` abstracts fixes;
  `NoLocationSource` is the test/default no-op and `AndroidLocationSource`
  uses `LocationManagerCompat.getCurrentLocation` across enabled providers.
  GPS is queried only when `ACCESS_FINE_LOCATION` is granted; network provider
  needs either fine or coarse permission. The first fix wins and cancels other
  requests; missing permission/provider or failure returns `null`.
- `LiveViewModel` starts the fix at shutter press (so it overlaps the
  countdown), captures the `saveLocation` value for that shot, and waits up to
  `locationWaitMs` (5 s) once before saving the first frame; all frames in a
  sequence share the fix. A missing fix still saves the photo with no GPS tags
  and the `— no location` suffix.
- `MainActivity` owns the `RequestMultiplePermissions` launcher for
  `ACCESS_FINE_LOCATION` + `ACCESS_COARSE_LOCATION` (manifest declares both).
  Turning Save location On in Settings checks existing permission first; if
  neither is granted it requests both, enables the preference if either is
  granted (approximate/coarse is accepted), and otherwise shows
  `Location permission required` in Settings. Turning it Off clears the
  preference without a dialog.

## Protocol notes

`hacam-lib-rs` is forked at `db5fd33`; local changes are listed in
`rust/hacam-lib-rs/UPSTREAM.md`. `try_get_live_view_frame()` maps status 1 to
`Ok(None)` so Android can poll without treating "not ready" as an error.
