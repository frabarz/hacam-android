# HaCam Android Design

**Date:** 2026-12-26
**Status:** Draft for implementation planning

## Goal

Build a maintained Android client for the Huawei EnVizion 360 camera (CV60, USB
`12D1:109B`). The app starts from the `highway` Kotlin template and uses a
forked `hacam-lib-rs` Rust core for the camera protocol, bridged to Android over
JNI and an Android USB file descriptor.

## Inputs

- `highway` template: `https://tangled.org/frabarz.cl/highway`, `main` at
  `d1a77f8` (Kotlin 2.2.21, Compose BOM 2026.06.01, compile/target SDK 36,
  minSdk 29, Gradle 8.14.4, AGP 8.13.2, JDK 17, Nix flake).
- Rust driver: `https://github.com/timleg002/hacam-lib-rs`, `master` at
  `db5fd33` (Apache-2.0 OR BSD-2-Clause).
- Reference Android client: `https://github.com/cyrinux/ha360`, main as of
  2026-12-26 (MIT). Used only as a reference/port source for the GL renderer,
  H.264 helpers, GPano tagging, and USB details; attribution is retained.
- Stock APK: `huawei360-camera-1.9.12.20.apk`, package
  `com.huawei.cvIntl60`, targetSdk 28, minSdk 23.

## Non-goals for v1

- Firmware update.
- RTMP/live streaming.
- Video trimming, GIF creation, flat-photo projection/export editing, cloud
  sync, social login, in-app media browser.
- 32-bit ABIs. `arm64-v8a` is the initial target; `armeabi-v7a` can be added
  later if needed.
- Android 17/API 37 and AGP 9. The template's `sdk37` branch is a follow-up,
  not part of this plan.

## Product requirements

1. **USB access**
   - Discover the camera by vendor/product ID `0x12D1:0x109B`.
   - Request USB permission with an explicit mutable PendingIntent; react to
     permission grant/denial, attach, detach, and power-off.
   - Keep the `UsbDeviceConnection` alive for the whole native session; pass
     its file descriptor to Rust, which duplicates it.
2. **Live view**
   - Start/stop live view at 1280x640 (`code 10`), 1920x960 (`code 9`), and
     3840x1920 (`code 11`, labelled "4K" and verified on hardware).
   - Decode H.264 with `MediaCodec` into a `SurfaceTexture` and render the
     equirectangular frame with OpenGL ES 2.0.
   - Support 360°, little planet, crystal ball, and flat projections, drag to
     look, pinch to zoom, gravity leveling, and thermal indication.
   - Keep the camera alive with a 500 ms keepalive when no other transfer has
     happened in the last 500 ms.
3. **Photos**
   - Capture a full-resolution still through the camera command
     (`take_picture_and_get`), not a preview snapshot.
   - Support orientation codes 0/90/180/270.
   - Save JPEGs to `MediaStore` under `Pictures/HaCam` with GPano XMP metadata.
4. **Video**
   - Record the camera's H.264 stream plus phone microphone audio (AAC, 44.1
     kHz mono) into an MP4 using `MediaMuxer`.
   - Start video muxing on an IDR keyframe with SPS/PPS available; drop
     leading non-key frames.
   - Request `RECORD_AUDIO` at the point of recording; save to
     `Movies/HaCam` through `MediaStore`.
5. **Settings**
   - Read and write individual settings: photo resolution, video resolution,
     exposure compensation, white balance, filter, bitrate, logo.
   - Sync the camera clock to the phone clock.
6. **Safety**
   - Show a warning for warm/hot thermal states.
   - Stop recording cleanly before power-off or disconnect.
   - All native handles, fd duplicates, `MediaCodec`, `MediaMuxer`,
     `AudioRecord`, and GL resources are released exactly once.

## Architecture

### Kotlin layers

```text
MainActivity
  -> LiveViewModel (screen state, preview loop, photo/record actions)
       -> CameraSession (suspend camera API, keepalive, single dispatcher)
       -> UsbAccess (permission, broadcast receiver, open connection)
       -> FrameSink (MediaCodec decoder)
       -> MediaSink (MediaStore save)
       -> VideoRecorder (MediaMuxer + AudioRecord/AAC)
  -> Compose LiveScreen / SettingsScreen
  -> GLSurfaceView + PanoRenderer (OpenGL 360 viewer)
```

Package root: `cl.frabarz.hacam`; application id `cl.frabarz.hacam`; debug id
suffix `.debug`.

### Rust layers

```text
rust/hacam-lib-rs   forked protocol core (camera commands, parsing, settings)
rust/hacam-jni      cdylib: JNI functions and session handles
```

`hacam-jni` is loaded as `libhacam_jni.so`. Rust never enumerates USB devices on
Android. Kotlin obtains the fd from `UsbDeviceConnection.getFileDescriptor()`;
JNI duplicates it with `dup(2)`, wraps it in an `OwnedFd`, and calls
`nusb::Device::from_fd()`. Rust owns the duplicate; Kotlin owns the
`UsbDeviceConnection`.

Only the Rust JNI call boundary is exposed to Kotlin. All Rust calls happen on
one dedicated Android thread/dispatcher; live frames are polled with a
non-blocking `nextFrame()` call.

### Data flow

- **Live**: `LiveViewModel` loop calls `CameraSession.nextFrame()`, passes the
  Annex-B access unit to `FrameSink.feed()`, and optionally to
  `VideoRecorder.writeVideo()`. The decoder renders into `PanoRenderer`.
- **Photo**: `CameraSession.takePhoto()` calls the Rust helper; the returned
  JPEG is saved by `MediaSink`.
- **Recording**: read the camera's video-resolution setting (1920x960 or
  1280x640), stop the live stream, `startRecording()`, configure preview and
  `VideoRecorder` to that resolution, feed each access unit to both, then
  `stopRecording()`, finalize/save the MP4, and restart live view at the live
  resolution.

## Exact interfaces

### Kotlin camera contracts

```kotlin
data class CameraInfo(val model: String, val firmware: String, val protocolVersion: String)
data class LiveFrame(val data: ByteArray, val thermal: ThermalStatus, val resolutionCode: Int)
class NativeFrame(val data: ByteArray, val thermal: Int, val resolutionCode: Int)

enum class LiveResolution(val code: Int, val width: Int, val height: Int, val label: String) {
    R1280(10, 1280, 640, "1280"),
    R1920(9, 1920, 960, "1920"),
    R3840(11, 3840, 1920, "4K"),
}

enum class PhotoOrientation(val code: Int, val degrees: Int) {
    Deg0(2, 0), Deg90(3, 90), Deg180(0, 180), Deg270(1, 270)
}

enum class ThermalStatus(val code: Int) { OK(0), WARM(1), HOT(2), COLD(3) }

enum class CameraSetting(val code: Int) {
    PHOTO_RESOLUTION(3), VIDEO_RESOLUTION(4), EV(7),
    WHITE_BALANCE(8), FILTER(9), BITRATE(12), LOGO(17)
}
```

```kotlin
interface CameraEngine {
    fun open(fd: Int): Long
    fun close(handle: Long)
    fun model(handle: Long): String
    fun firmware(handle: Long): String
    fun protocolVersion(handle: Long): String
    fun thermal(handle: Long): Int
    fun startLive(handle: Long, resolutionCode: Int)
    fun stopLive(handle: Long)
    fun nextFrame(handle: Long): NativeFrame?
    fun takePhoto(handle: Long, orientationCode: Int, wasLiveViewInitialized: Boolean): ByteArray
    fun startRecording(handle: Long)
    fun stopRecording(handle: Long)
    fun powerOff(handle: Long)
    fun keepAlive(handle: Long)
    fun readSetting(handle: Long, settingCode: Int): Int
    fun writeSetting(handle: Long, settingCode: Int, value: Int)
    fun syncDateTime(handle: Long)
}
```

`CameraSession` takes `CameraEngine`, a `CoroutineScope`, a single-thread
`CoroutineDispatcher`, and a clock. It exposes `connect(fd): CameraInfo`,
`disconnect()`, `startLive(resolution)`, `stopLive()`, `nextFrame()`,
`takePhoto(orientation, wasLiveViewInitialized)`, `startRecording()`,
`stopRecording()`, `readSetting`, `writeSetting`, `syncDateTime`, `powerOff`,
and `state: StateFlow<CameraSessionState>`.

### JNI boundary

Kotlin object `cl.frabarz.hacam.camera.RustBridge`:

```kotlin
internal object RustBridge {
    init { System.loadLibrary("hacam_jni") }
    external fun nativeOpen(fd: Int): Long
    external fun nativeClose(handle: Long)
    external fun nativeModel(handle: Long): String
    external fun nativeFirmware(handle: Long): String
    external fun nativeProtocolVersion(handle: Long): String
    external fun nativeThermal(handle: Long): Int
    external fun nativeStartLive(handle: Long, resolutionCode: Int)
    external fun nativeStopLive(handle: Long)
    external fun nativeNextFrame(handle: Long): NativeFrame?
    external fun nativeTakePhoto(handle: Long, orientationCode: Int, wasLiveViewInitialized: Boolean): ByteArray
    external fun nativeStartRecording(handle: Long)
    external fun nativeStopRecording(handle: Long)
    external fun nativePowerOff(handle: Long)
    external fun nativeKeepAlive(handle: Long)
    external fun nativeReadSetting(handle: Long, settingCode: Int): Int
    external fun nativeWriteSetting(handle: Long, settingCode: Int, value: Int)
    external fun nativeSyncDateTime(handle: Long)
}
```

All methods except `nativeClose` throw `java.io.IOException` with the Rust
error text on failure. `nativeOpen` duplicates the fd, calls `from_fd`, claims
interface 0, resets the device, initializes communication with more retries
than upstream, reads model/firmware/protocol/status, and returns a non-zero
handle.

### Rust core changes

- Add `HaCam::from_device(nusb::Device, interface_number: u8)` and
  `HaCam::from_owned_fd(OwnedFd)`; keep `HaCam::new()` for desktop.
- Store `interface_number` in `HaCam` so `reset_usb` uses the actual interface.
- Raise initialization retries for the Android path (20 attempts, 100 ms apart)
  and call reset before opening communication in the JNI session.
- Add `LiveViewResolution::Ultra = 11` (3840x1920).
- Add a pure `parse_live_frame_chunk` function and
  `try_get_live_view_frame() -> CamResult<Option<(ThermalStatus, LiveViewFrame)>>`.
  Status `1` means "no frame ready" and returns `Ok(None)`; status `0` parses
  header/payload and accumulates until the last chunk. Add
  `resolution_code: u8` to `LiveViewFrame` alongside `duration` and `data`.
- Keep `get_live_view_frame()` behavior for desktop examples.
- Add unit tests for command-header encoding, CSW detection, live-frame chunk
  parsing (ready, not-ready, multi-chunk, malformed lengths), and settings
  round-trip.

## Android permissions and manifest

- `android.hardware.usb.host`, required.
- OpenGL ES 2.0, required.
- `RECORD_AUDIO`, runtime.
- `USB_DEVICE_ATTACHED` intent filter on `MainActivity` plus
  `res/xml/device_filter.xml` with vendor `4817` (0x12D1) and product `4251`
  (0x109B).
- No storage permissions: photos/videos go through `MediaStore`.
- `MainActivity` singleTask; `configChanges` includes orientation, screen size,
  screen layout, keyboard hidden.

## Build and toolchain

- Keep `highway` main stack: JDK 17, Gradle 8.14.4, AGP 8.13.2, Kotlin 2.2.21,
  compile/target SDK 36, minSdk 29.
- Add to the flake: NDK `29.0.14206865`, `rustc`, `cargo`, `cargo-ndk` 4.1.2.
- Add `rust/` sources and `Cargo.lock` to the flake source allowlist. The Nix
  Gradle derivations already run unsandboxed with network access; Cargo must
  use a writable `CARGO_HOME` under `$TMPDIR`.
- Gradle registers a `cargoBuildJni` task that builds `hacam-jni` for
  `arm64-v8a` with `cargo ndk` into
  `app/build/generated/jniLibs/arm64-v8a/libhacam_jni.so`; JNI merge tasks
  depend on it. Unit tests do not load the native library.
- NDK r29 + AGP 8.13 produce 16 KB-aligned native libraries and uncompressed
  page-aligned APK entries. Verify: LOAD alignment >= `2**14`, RELRO end
  aligned or no writable data after it, and `zipalign -c -P 16 -v 4`.
- Nix checks remain `unit-tests`, `lint`, `release-build`; extend
  `release-build`/package check to assert the native library is present and
  aligned.

## Testing strategy

- **Rust host tests** (`cargo test`): pure protocol parsing, settings, header
  encoding, live frame state machine.
- **Kotlin JVM tests** (`gradle test`): CameraSession with fake engine,
  LiveViewModel with fake session/sink/recorder/media sink, ViewModel state
  transitions, H.264 helpers, RecordingGate, PhotoSphere, projection math,
  Compose UI tests via Robolectric.
- **Instrumented tests** (emulator, no camera): activity launch, edge-to-edge,
  lifecycle.
- **Hardware smoke/manual tests** (real CV60): JNI open/info, live frames,
  photo, video with audio, settings, detach, power-off, 16 KB device if
  available. A hardware test is skipped unless VID/PID is present.
- Unit tests must not call `System.loadLibrary`; native loading happens only
  when the real engine is constructed.

## Risks and fallback

- The primary risk is the nusb `from_fd`/`claim_interface` path on Android.
  Early task in the plan validates it on hardware. If it fails, the
  `CameraEngine` boundary allows a Kotlin USB implementation (reference:
  `ha360`'s `BotTransport`) without changing UI, media, or tests.
- 4K live view is supported by stock-app protocol mapping but not verified on
  the available camera. If code 11 fails, hide it behind a capability flag and
  default to 1920.
- Camera audio does not exist in the protocol; phone mic audio is part of the
  recorder, not the Rust driver.
- Firmware update is intentionally excluded.

## Acceptance criteria

- On Android 10+ with a CV60 attached, the app requests permission, connects,
  shows live 360 video, switches projection/resolution, captures a full-res
  photo to `Pictures/HaCam`, records an MP4 with sound to `Movies/HaCam`,
  applies settings, syncs time, and powers off cleanly.
- Detaching the camera at any time leaves no native handle, fd, codec, muxer,
  or audio record open; the app returns to the disconnected state.
- `gradle test`, `gradle lint`, `gradle assembleRelease`, `cargo test
  --workspace`, and `nix flake check` pass.
- The release APK contains only `arm64-v8a/libhacam_jni.so`, with 16 KB-aligned
  ELF LOAD segments and compatible RELRO.
