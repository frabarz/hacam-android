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

If `nusb` cannot claim/wrap the fd on a real device, implement a Kotlin
`CameraEngine` using `UsbDeviceConnection.bulkTransfer` (reference: ha360's
`BotTransport`/`HaCam`) and swap it in `DefaultAppContainer`; the rest of the
app is independent of the engine.

## Live screen UI

- The live screen is an edge-to-edge overlay: the 360° preview fills the screen
  behind transparent system bars, with top/bottom gradient scrims for legibility.
- Top row: Settings gear only (below `statusBarsPadding`). While recording, a
  plain `REC m:ss` label appears on the left and Settings is disabled.
- Bottom dock: plain text controls (`projection`, `resolution`, `Level`) above a
  centered Photo shutter and a `Record`/`Stop` action, padded by
  `navigationBarsPadding()`. Controls are flat dark surfaces; no blur/glass.
- Power off lives in Settings behind a confirmation dialog, not in the live dock.
- The app uses a fixed dark camera theme and dark transparent system bars.
- `MainActivity` uses `android:screenOrientation="sensorPortrait"`: only 0° and
  180° portrait are allowed, so the camera can be flipped to the top edge of the phone
  without exposing landscape orientations.

## Media pipeline

- **Live**: camera Annex-B H.264 → `CameraSession.nextFrame()` → `VideoDecoder`
  (MediaCodec → SurfaceTexture) → `PanoRenderer` (OpenGL ES 2.0 ray-cast
  equirectangular viewer).
- **Photo**: `take_picture_and_get` in Rust → JPEG bytes → `Gallery` adds GPano
  XMP if 2:1 → MediaStore `Pictures/HaCam`.
- **Video**: read `VIDEO_RESOLUTION` setting (9=1920x960, 10=1280x640), stop
  live stream, `start_recording`, record frames through `RecordingGate` (wait
  for SPS/PPS + IDR), mux with `AudioRecorder` AAC → MediaStore
  `Movies/HaCam`.
- **Settings**: read/write individual Rust `SettingType` values; clock sync
  reads all settings, replaces date/time with local time, writes back.

## Protocol notes

`hacam-lib-rs` is forked at `db5fd33`; local changes are listed in
`rust/hacam-lib-rs/UPSTREAM.md`. `try_get_live_view_frame()` maps status 1 to
`Ok(None)` so Android can poll without treating "not ready" as an error.
