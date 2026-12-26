# HaCam Android Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a modern Android client for the Huawei EnVizion 360 (CV60) camera using the `highway` Kotlin/Compose template and a forked `hacam-lib-rs` Rust core bridged over JNI.

**Architecture:** Kotlin owns Compose UI, USB permission/open, MediaCodec/MediaMuxer/MediaStore, and the OpenGL 360 viewer. Rust owns the camera protocol and wraps a duplicated Android USB file descriptor through `nusb::Device::from_fd()`. A single-thread Kotlin dispatcher serializes all native camera calls; `LiveViewModel` feeds frames to the decoder and optional recorder.

**Tech Stack:** Kotlin 2.2.21, Jetpack Compose BOM 2026.06.01, Material 3, compile/target SDK 36, minSdk 29, JDK 17, Gradle 8.14.4, AGP 8.13.2, Rust 2024 edition, `nusb` 0.1.13, `jni` 0.21, NDK 29.0.14206865, `cargo-ndk` 4.1.2.

**Spec:** `docs/superpowers/specs/2026-12-26-hacam-android-design.md`

## Global Constraints

- Application id and namespace: `cl.frabarz.hacam`; debug application id suffix `.debug`.
- Project name: `hacam`; app display name: `HaCam`.
- Base template: `highway` `main` at `d1a77f8`, with Kotlin/Compose/SDK 36 versions unchanged.
- Camera USB identity: vendor `0x12D1` (4817), product `0x109B` (4251).
- Initial ABI: `arm64-v8a` only. `minSdk` is 29 (Android 10).
- Rust upstream: `hacam-lib-rs` `master` at `db5fd33`, Apache-2.0 OR BSD-2-Clause.
- Reference code from `cyrinux/ha360` is MIT; retain its copyright/license notice in any ported file.
- No storage permissions: use `MediaStore` (`Pictures/HaCam`, `Movies/HaCam`).
- Do not implement firmware update, RTMP, editing, or gallery playback in this plan.
- All Rust/Android integration tests that require the CV60 must be explicitly manual/hardware-gated; unit tests must pass without a device or native library.

## Review Focus

1. **Android fd ownership:** `UsbDeviceConnection` must stay open while Rust holds its duplicated fd, and both must be closed exactly once on detach, error, power-off, or activity teardown.
2. **nusb on Android:** `Device::from_fd` and `claim_interface` must work on a real phone; double-claiming or SELinux restrictions could reject the primary Rust path.
3. **Frame readiness:** the camera answers live-frame requests with "nothing ready yet" chunks; a naive parser treats that as an error and kills preview instead of polling.
4. **Video start/sync:** muxing must not start on a non-IDR frame or without SPS/PPS, and phone-mic AAC must remain time-aligned with the 30 fps camera stream.
5. **Media/native packaging:** the APK must contain the 16 KB-compatible `libhacam_jni.so`, and photo/video saves must use scoped-storage `MediaStore` paths on Android 10+.

---

### Task 1: Bootstrap the HaCam project from the highway template

**Files:**
- Copy from `highway` at `d1a77f8`:
  - `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`, `gradlew`, `gradlew.bat`, `gradle/`, `flake.nix`, `flake.lock`, `.github/workflows/ci.yml`, `.gitignore`
  - `app/build.gradle.kts`, `app/proguard-rules.pro`, `app/src/main/...`, `app/src/test/...`, `app/src/androidTest/...`
- Rename/create:
  - `app/src/main/java/cl/frabarz/hacam/HaCamApplication.kt`
  - `app/src/main/java/cl/frabarz/hacam/MainActivity.kt`
  - `app/src/main/java/cl/frabarz/hacam/di/AppContainer.kt`
  - `app/src/test/java/cl/frabarz/hacam/MainActivityTest.kt`
  - `app/src/test/resources/robolectric.properties`
- Remove sample feature files under `data/` and `ui/home/`; keep `ui/theme/`.

**Interfaces:**
- Consumes: template Gradle/Compose/Nix setup.
- Produces: `HaCamApplication`, `AppContainer`, `AppContainerProvider`, and a placeholder `MainActivity` showing `HaCam` plus `Camera not connected`.

- [ ] **Step 1: Copy the template and rename the project**

Copy the listed files from `/tmp/opencode/highway` (or a fresh clone of `https://tangled.org/frabarz.cl/highway` at `d1a77f8`). Replace package `cl.frabarz.highway` with `cl.frabarz.hacam`, namespace/applicationId with `cl.frabarz.hacam`, root project name with `hacam`, app name string with `HaCam`, and theme names with `Theme.HaCam`. Delete the sample `data/`, `ui/home/`, `ArrivalsRepository` tests, and sample launcher copy only if it references `highway`.

- [ ] **Step 2: Write the failing placeholder test**

Create `app/src/test/java/cl/frabarz/hacam/MainActivityTest.kt`:

```kotlin
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MainActivityTest {
    @get:Rule val composeRule = createAndroidComposeRule<MainActivity>()

    @Test fun `placeholder shows app name and disconnected state`() {
        composeRule.onNodeWithText("HaCam").assertIsDisplayed()
        composeRule.onNodeWithText("Camera not connected").assertIsDisplayed()
    }
}
```

- [ ] **Step 3: Run the test and verify it fails**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.MainActivityTest' --console=plain`  
Expected: FAIL because `MainActivity`/texts are not implemented yet.

- [ ] **Step 4: Implement the minimal app shell**

`HaCamApplication.kt`:

```kotlin
class HaCamApplication : Application(), AppContainerProvider {
    override val container: AppContainer by lazy { DefaultAppContainer() }
}
```

`AppContainer.kt`:

```kotlin
interface AppContainer
interface AppContainerProvider { val container: AppContainer }
class DefaultAppContainer : AppContainer
```

`MainActivity.kt` sets a Compose `Surface` with a `Column` containing `Text("HaCam")` and `Text("Camera not connected")`. Register `android:name=".HaCamApplication"` in the manifest.

- [ ] **Step 5: Run the test and then all template checks**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.MainActivityTest' --console=plain`  
Expected: PASS.  
Run: `nix develop -c gradle test lint --console=plain`  
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add .
git commit -m "chore: bootstrap HaCam from highway template"
```

---

### Task 2: Vendor the Rust driver and add Android-safe core changes

**Files:**
- Create: `rust/Cargo.toml`, `rust/Cargo.lock`
- Create: `rust/hacam-lib-rs/Cargo.toml`, `rust/hacam-lib-rs/README.md`, `rust/hacam-lib-rs/UPSTREAM.md`, licenses, and copied `src/` from `~/proyectos/hacam-lib-rs`
- Modify: `rust/hacam-lib-rs/src/cam.rs`, `rust/hacam-lib-rs/src/settings.rs`, `rust/hacam-lib-rs/src/lib.rs`
- Create: `rust/hacam-lib-rs/src/protocol.rs`
- Create tests inside `rust/hacam-lib-rs/src/cam.rs`, `protocol.rs`, `settings.rs`
- Modify: `flake.nix`

**Interfaces:**
- Consumes: upstream `hacam-lib-rs` API and source.
- Produces:
  - `HaCam::from_device(device: nusb::Device, interface_number: u8) -> CamResult<Self>`
  - `HaCam::from_owned_fd(fd: std::os::fd::OwnedFd) -> CamResult<Self>` (Unix/Android)
  - `LiveViewResolution::Ultra` with code `11`, 3840x1920
  - `HaCam::try_get_live_view_frame(&mut self) -> CamResult<Option<(ThermalStatus, LiveViewFrame)>>`
  - pure `parse_live_frame_chunk(&[u8]) -> CamResult<Option<LiveFrameChunk>>`

- [ ] **Step 1: Copy upstream and create the workspace**

Copy `~/proyectos/hacam-lib-rs/{src,Cargo.toml,LICENSE-*,README.md}` into `rust/hacam-lib-rs/`. Record `db5fd33` in `UPSTREAM.md`. Remove upstream `examples/` and `[dev-dependencies]` (desktop demo deps not needed for Android). Create `rust/Cargo.toml`:

```toml
[workspace]
members = ["hacam-lib-rs"]
resolver = "3"
```

Generate and keep `rust/Cargo.lock` with `nix develop -c cargo generate-lockfile --manifest-path rust/Cargo.toml`.

- [ ] **Step 2: Add Rust/NDK to the Nix flake**

In `flake.nix`:
- Add `includeNDK = true; ndkVersion = "29.0.14206865";` to `androidConfig`.
- Add `rustc`, `cargo`, `cargo-ndk`, and `binutils` (for ELF checks) to the dev shell and Gradle build `nativeBuildInputs`.
- Export `ANDROID_NDK_HOME`/`ANDROID_NDK_ROOT` from the installed NDK directory in both the shell hook and `mkGradleDerivation` build phase; set `CARGO_HOME=$TMPDIR/cargo-home` in the derivation.
- Add `rust/Cargo.toml`, `rust/Cargo.lock`, `rust/hacam-lib-rs/Cargo.toml`, `rust/hacam-lib-rs/src`, and later `rust/hacam-jni` to the Nix source allowlist.

Verify: `nix develop -c sh -c 'rustc --version && cargo --version && cargo ndk --version && test -n "$ANDROID_NDK_HOME"'`  
Expected: versions print and `ANDROID_NDK_HOME` is a valid NDK 29 directory.

- [ ] **Step 3: Write failing Rust tests for parsing and Android construction**

In `src/protocol.rs` tests (or `cam.rs` test module) assert:

```rust
#[test] fn header_encodes_cbw_fields() {
    let cmd = [0i8; 16];
    let buf = crate::cam::test_make_cmd_header(&cmd, 65536, true, 0x01020304).unwrap();
    assert_eq!(&buf[0..4], b"USBC");
    assert_eq!(&buf[4..8], &[1, 2, 3, 4]);
    assert_eq!(&buf[8..12], &[0, 0, 1, 0]); // 65536 little-endian
    assert_eq!(&buf[12..15], &[0x80, 0, 0x10]);
    assert_eq!(buf.len(), 31);
}

#[test] fn not_ready_live_chunk_returns_none() {
    assert!(super::parse_live_frame_chunk(&[1]).unwrap().is_none());
}

#[test] fn ready_live_chunk_parses_header_and_payload() {
    let mut chunk = vec![0u8; 32 + 3];
    chunk[1] = 1;      // last chunk
    chunk[4] = 9;      // 1920x960
    chunk[20] = 1;     // warm
    chunk[28..32].copy_from_slice(&3u32.to_le_bytes());
    chunk[32..35].copy_from_slice(&[0xaa, 0xbb, 0xcc]);
    let c = super::parse_live_frame_chunk(&chunk).unwrap().unwrap();
    assert_eq!((c.thermal, c.resolution_code, c.is_last), (1, 9, true));
    assert_eq!(c.payload, vec![0xaa, 0xbb, 0xcc]);
}

#[test] fn live_chunk_with_truncated_payload_is_invalid() {
    let mut chunk = vec![0u8; 32];
    chunk[28..32].copy_from_slice(&10u32.to_le_bytes());
    assert!(super::parse_live_frame_chunk(&chunk).is_err());
}

#[test] fn ultra_live_resolution_is_code_11_at_3840x1920() {
    use crate::settings::{LiveViewResolution, Resolution};
    assert_eq!(LiveViewResolution::Ultra as i8, 11);
    assert_eq!((LiveViewResolution::Ultra.w(), LiveViewResolution::Ultra.h()), (3840, 1920));
}

#[test] fn settings_round_trip_keeps_values() { /* construct CamSettings, to_bytes -> from_bytes, compare fields */ }
```

- [ ] **Step 4: Run Rust tests and verify they fail**

Run: `nix develop -c cargo test --manifest-path rust/Cargo.toml -p hacam-lib-rs --console=plain`  
Expected: FAIL (missing `Ultra`, `parse_live_frame_chunk`, constructors/test hook).

- [ ] **Step 5: Implement the core changes**

- `settings.rs`: add `Ultra = 11` to `LiveViewResolution`, width 3840, height 1920.
- `protocol.rs`: implement `LiveFrameChunk { thermal: u8, resolution_code: u8, payload: Vec<u8>, is_last: bool }` and `parse_live_frame_chunk`; status `1` with short/no payload returns `Ok(None)`; status `0` requires `len >= 32`, reads LE payload length at `[28..32]`, checks length, copies payload; reads `resolution_code = data[4]`, `thermal = data[20]`, `is_last = data[1] == 1`.
- `cam.rs`:
  - Add `interface_number: u8` field; use it in `reset_usb`.
  - Make `from_device` public: claim the given interface and build `HaCam`.
  - Add `from_owned_fd` (`#[cfg(any(target_os = "android", target_os = "linux"))]`) using `nusb::Device::from_fd` + `from_device(..., 0)`.
  - Keep `new_custom` using `from_device(device, 0)`; default init tries become `20` (constant `DEFAULT_INIT_TRIES`).
  - Add `try_get_live_view_frame` using `parse_live_frame_chunk`: loop until `is_last`, accumulating payload; on `Ok(None)` return `Ok(None)`; return `(ThermalStatus, LiveViewFrame)`. Add `resolution_code: u8` to `LiveViewFrame`; keep its fields as `{ duration, data, resolution_code }` and carry thermal in the tuple.
  - Keep existing `get_live_view_frame` behavior, delegating to the new parser and looping past `None` only for desktop examples.
  - Expose a `#[cfg(test)] pub(crate) fn test_make_cmd_header(...)` wrapper around `make_cmd_header`.

- [ ] **Step 6: Run Rust tests and formatting**

Run: `nix develop -c cargo test --manifest-path rust/Cargo.toml -p hacam-lib-rs --console=plain`  
Expected: PASS.  
Run: `nix develop -c cargo fmt --manifest-path rust/Cargo.toml --check`  
Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add rust flake.nix
git commit -m "feat: vendor hacam-lib-rs with Android fd and live-frame support"
```

---

### Task 3: Add the JNI cdylib and Gradle native build

**Files:**
- Modify: `rust/Cargo.toml` (add `hacam-jni`)
- Create: `rust/hacam-jni/Cargo.toml`, `rust/hacam-jni/src/lib.rs`, `rust/hacam-jni/src/session.rs`
- Create: `app/src/main/java/cl/frabarz/hacam/camera/RustBridge.kt` (contains `internal object RustBridge` and top-level `class NativeFrame`)
- Modify: `app/build.gradle.kts`
- Modify: `flake.nix` allowlist for `rust/hacam-jni/src` and `Cargo.lock`

**Interfaces:**
- Consumes: Task 2 core API.
- Produces: `libhacam_jni.so` with the `RustBridge` external functions from the spec; `cargoBuildJni` Gradle task and generated `jniLibs` source dir.

- [ ] **Step 1: Create the JNI crate and Kotlin declarations**

`rust/hacam-jni/Cargo.toml`:

```toml
[package]
name = "hacam-jni"
version = "0.1.0"
edition = "2024"

[lib]
crate-type = ["cdylib"]

[dependencies]
hacam-lib-rs = { path = "../hacam-lib-rs" }
jni = "0.21"
libc = "0.2"
tokio = { version = "1.47.1", features = ["rt", "time"] }
```

Add `"hacam-jni"` to `rust/Cargo.toml`.

Create `RustBridge.kt` in package `cl.frabarz.hacam.camera` with `NativeFrame` and exactly the `external fun native...` declarations listed in the spec. Use `System.loadLibrary("hacam_jni")` in `init`.

- [ ] **Step 2: Implement the JNI session and functions**

Implement `session.rs`:
- `Session { runtime: tokio::runtime::Runtime, cam: std::sync::Mutex<HaCam>, model: String, firmware: String, protocol_version: String }`.
- Use `Builder::new_current_thread().enable_time().build()`.
- `open_from_fd(fd: i32)` calls `libc::dup(fd)`, rejects `< 0`, wraps `OwnedFd::from_raw_fd`, calls `HaCam::from_owned_fd`, then blocks on `reset_usb()`, `initialize_comm()`, `get_camera_info()`, `get_scsi_version()`, and `get_camera_status()`.
- Every command method locks the mutex, calls the core async method through `runtime.block_on`, and updates no shared state beyond the core camera.
- `readSetting`/`writeSetting` convert `SettingType::try_from(code as i8)`; `syncDateTime` reads `CamSettings`, sets `date_time = chrono::Local::now().naive_local()`, writes it back.
- Map all `CamError` values to `env.throw_new("java/io/IOException", e.to_string())`; `nativeClose` never throws.
- `nativeNextFrame` calls `try_get_live_view_frame`, returns `null` for `None`, otherwise creates `NativeFrame(byte[], int, int)` via `NewObject` and JNI signature `([BII)V`.
- `nativeTakePhoto` converts orientation code with `PictureOrientation::try_from` and calls `CamUtil::take_picture_and_get(orientation, None::<fn(Vec<u8>)>, was_live_view_initialized)`.

Implement JNI exports in `lib.rs` with names:

```text
Java_cl_frabarz_hacam_camera_RustBridge_nativeOpen
Java_cl_frabarz_hacam_camera_RustBridge_nativeClose
Java_cl_frabarz_hacam_camera_RustBridge_nativeModel
Java_cl_frabarz_hacam_camera_RustBridge_nativeFirmware
Java_cl_frabarz_hacam_camera_RustBridge_nativeProtocolVersion
Java_cl_frabarz_hacam_camera_RustBridge_nativeThermal
Java_cl_frabarz_hacam_camera_RustBridge_nativeStartLive
Java_cl_frabarz_hacam_camera_RustBridge_nativeStopLive
Java_cl_frabarz_hacam_camera_RustBridge_nativeNextFrame
Java_cl_frabarz_hacam_camera_RustBridge_nativeTakePhoto
Java_cl_frabarz_hacam_camera_RustBridge_nativeStartRecording
Java_cl_frabarz_hacam_camera_RustBridge_nativeStopRecording
Java_cl_frabarz_hacam_camera_RustBridge_nativePowerOff
Java_cl_frabarz_hacam_camera_RustBridge_nativeKeepAlive
Java_cl_frabarz_hacam_camera_RustBridge_nativeReadSetting
Java_cl_frabarz_hacam_camera_RustBridge_nativeWriteSetting
Java_cl_frabarz_hacam_camera_RustBridge_nativeSyncDateTime
```

- [ ] **Step 3: Check host compilation**

Run: `nix develop -c cargo check --manifest-path rust/Cargo.toml -p hacam-jni`  
Expected: PASS. `nativeClose(nullHandle)` behavior is covered by a Rust unit test on `Session` pointer handling only if no device is opened; otherwise skip.

- [ ] **Step 4: Wire Gradle to `cargo ndk`**

In `app/build.gradle.kts`, register `cargoBuildJni`:
- `workingDir = rootProject.file("rust")`
- outputs `layout.buildDirectory.dir("generated/jniLibs")`
- inputs: all Rust manifests, `Cargo.lock`, and both crates' `src` dirs
- command: `cargo ndk -t arm64-v8a -o <generated/jniLibs> build -p hacam-jni --release`
- add `generated/jniLibs` to `android.sourceSets["main"].jniLibs.srcDir`
- make tasks whose names start with `merge` and end with `JniLibFolders` depend on `cargoBuildJni`
- ensure `assembleDebug`/`assembleRelease` depend on it through the merge task; plain `testDebugUnitTest` must not need Rust.

- [ ] **Step 5: Build and inspect the APK**

Run: `nix develop -c gradle assembleDebug --console=plain`  
Expected: PASS; `app/build/generated/jniLibs/arm64-v8a/libhacam_jni.so` exists.

Run: `unzip -l app/build/outputs/apk/debug/app-debug.apk | grep libhacam_jni.so`  
Expected: one `arm64-v8a/libhacam_jni.so` entry.

Run: `nix develop -c sh -c 'readelf -lW app/build/generated/jniLibs/arm64-v8a/libhacam_jni.so | grep LOAD'`  
Expected: every LOAD line has alignment at least `0x4000` (`2**14`).

Run: `nix develop -c sh -c '"$ANDROID_HOME"/build-tools/36.0.0/zipalign -c -P 16 -v 4 app/build/outputs/apk/debug/app-debug.apk'`  
Expected: `Verification successful`.

- [ ] **Step 6: Commit**

```bash
git add rust app/build.gradle.kts flake.nix app/src/main/java/cl/frabarz/hacam/camera/RustBridge.kt
git commit -m "feat: add JNI bridge and Gradle native build"
```

---

### Task 4: Kotlin camera contracts and CameraSession

**Files:**
- Create: `app/src/main/java/cl/frabarz/hacam/camera/CameraModels.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/camera/CameraEngine.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/camera/RustCameraEngine.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/camera/CameraSession.kt`
- Test: `app/src/test/java/cl/frabarz/hacam/camera/FakeCameraEngine.kt`
- Test: `app/src/test/java/cl/frabarz/hacam/camera/CameraSessionTest.kt`

**Interfaces:**
- Consumes: `RustBridge`/`NativeFrame` from Task 3.
- Produces exact models and `CameraEngine` from the spec; `CameraSession` public suspend API and `state: StateFlow<CameraSessionState>`.

- [ ] **Step 1: Write the fake engine and failing session tests**

`FakeCameraEngine` records calls (`openedFds`, `closedHandles`, `liveCodes`, `photoCalls`, `settingWrites`, `keepaliveCount`) and returns programmable `nextFrames: ArrayDeque<NativeFrame?>` and `info`. `CameraSessionTest`:

```kotlin
@Test fun `connect opens fd and exposes camera info`() = runTest {
    val engine = FakeCameraEngine(model = "ABILITY", firmware = "v1", protocol = "v2")
    val session = CameraSession(engine, backgroundScope, StandardTestDispatcher(testScheduler))
    val info = session.connect(42)
    assertEquals("ABILITY", info.model)
    assertEquals(listOf(42), engine.openedFds)
    assertEquals(CameraSessionState.Connected(info), session.state.value)
}

@Test fun `keepalive runs after five hundred milliseconds idle`() = runTest {
    var now = 0L
    val engine = FakeCameraEngine()
    val session = CameraSession(engine, backgroundScope, StandardTestDispatcher(testScheduler), clock = { now })
    session.connect(7)
    advanceTimeBy(450); runCurrent()
    assertEquals(0, engine.keepaliveCount)
    now = 500
    advanceTimeBy(100); runCurrent()
    assertEquals(1, engine.keepaliveCount)
}

@Test fun `recent activity suppresses keepalive`() = runTest {
    var now = 0L
    val engine = FakeCameraEngine(nextFrames = ArrayDeque(listOf(null)))
    val session = CameraSession(engine, backgroundScope, StandardTestDispatcher(testScheduler), clock = { now })
    session.connect(7)
    now = 300; session.nextFrame()
    now = 700; advanceTimeBy(300); runCurrent()
    assertEquals(0, engine.keepaliveCount)
}

@Test fun `nextFrame maps thermal and resolution metadata`() = runTest {
    val engine = FakeCameraEngine(nextFrames = ArrayDeque(listOf(NativeFrame(byteArrayOf(1), 1, 9))))
    val session = CameraSession(engine, backgroundScope, StandardTestDispatcher(testScheduler))
    session.connect(7)
    val f = session.nextFrame()!!
    assertEquals(ThermalStatus.WARM, f.thermal)
    assertEquals(9, f.resolutionCode)
}

@Test fun `takePhoto forwards orientation and live flag`() = runTest {
    val engine = FakeCameraEngine(photo = byteArrayOf(0xff.toByte(), 0xd8.toByte()))
    val session = CameraSession(engine, backgroundScope, StandardTestDispatcher(testScheduler))
    session.connect(7)
    val jpeg = session.takePhoto(PhotoOrientation.Deg90, wasLiveViewInitialized = true)
    assertArrayEquals(engine.photo, jpeg)
    assertEquals(listOf(Triple(3, true, 7)), engine.photoCalls)
}

@Test fun `startRecording stops live before recording and stopRecording releases`() = runTest {
    val engine = FakeCameraEngine()
    val session = CameraSession(engine, backgroundScope, StandardTestDispatcher(testScheduler))
    session.connect(7)
    session.startLive(LiveResolution.R1920)
    session.startRecording()
    assertEquals(listOf("stopLive", "startRecording"), engine.calls.takeLast(2))
    session.stopRecording()
    assertEquals("stopRecording", engine.calls.last())
}

@Test fun `disconnect closes exactly once and is idempotent`() = runTest {
    val engine = FakeCameraEngine()
    val session = CameraSession(engine, backgroundScope, StandardTestDispatcher(testScheduler))
    session.connect(7)
    session.disconnect(); session.disconnect()
    assertEquals(listOf(7L), engine.closedHandles)
    assertEquals(CameraSessionState.Disconnected, session.state.value)
}
```

Use `backgroundScope` for the session's keepalive scope so `runTest` cancels it at the end of each test.

- [ ] **Step 2: Run tests and verify they fail**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.camera.CameraSessionTest' --console=plain`  
Expected: FAIL (missing classes).

- [ ] **Step 3: Implement models, engine, and session**

- `CameraModels.kt`: `CameraInfo`, `LiveFrame`, `LiveResolution`, `VideoResolution`, `PhotoOrientation`, `ThermalStatus` (with `fromCode` fallback `OK`), `CameraSetting`, `CameraSessionState` (`Disconnected`, `Connected(info)`, `Failed(message)`).
- `CameraEngine.kt`: exact interface from spec.
- `RustCameraEngine.kt`: `CameraEngine` delegating each method to `RustBridge.native...`.
- `CameraSession.kt`:
  - Constructor `(engine, scope, dispatcher, clock: () -> Long = System::currentTimeMillis)`.
  - `connect(fd)` on dispatcher: if already connected, disconnect first; `handle = engine.open(fd)`; read model/firmware/protocol; set state `Connected`; start keepalive job.
  - Keepalive job runs on `scope` with `dispatcher`, checks every 100 ms; when `clock() - lastActivity >= 500`, calls `engine.keepAlive(handle)` and updates `lastActivity`. Ignore transient keepalive failures (the next command reopens communication on power-save); after 3 consecutive failures set state `Failed` and cancel the job; reset the failure count on success.
  - `nextFrame` updates `lastActivity`, calls `engine.nextFrame(handle)`, maps to `LiveFrame`; returns null if no handle or native null.
  - `takePhoto` stores `liveStarted` from `startLive`; engine call includes orientation code and `wasLiveViewInitialized`; updates `lastActivity`.
  - `startLive` records `activeResolution` and `liveStarted = true`; `stopLive` calls engine and `liveStarted = false`; `startRecording` stops live if started, then calls engine; `stopRecording` calls engine.
  - `disconnect` cancels keepalive, closes handle once, sets handle 0, state Disconnected. It never throws for double close.
  - All engine calls in `withContext(dispatcher)`; exceptions propagate to callers.

- [ ] **Step 4: Run tests and commit**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.camera.CameraSessionTest' --console=plain`  
Expected: PASS.  
Run: `nix develop -c gradle test --console=plain`  
Expected: PASS.

```bash
git add app/src/main/java/cl/frabarz/hacam/camera app/src/test/java/cl/frabarz/hacam/camera
git commit -m "feat: add camera engine contract and session with keepalive"
```

---

### Task 5: USB access, app container, and connection gate UI

**Files:**
- Create: `app/src/main/java/cl/frabarz/hacam/usb/UsbEvent.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/usb/UsbAccess.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/usb/CameraConnection.kt`
- Create: `app/src/main/res/xml/device_filter.xml`
- Modify: `app/src/main/AndroidManifest.xml`
- Modify: `app/src/main/java/cl/frabarz/hacam/di/AppContainer.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/ui/live/LiveUiState.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/ui/live/LiveViewModel.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/ui/live/LiveViewModelFactory.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/ui/live/LiveScreen.kt`
- Modify: `MainActivity.kt`, `HaCamApplication.kt`, `strings.xml`
- Create: `docs/hardware-notes.md` (filled in during the hardware gate)
- Test: `app/src/test/java/cl/frabarz/hacam/usb/UsbFilterTest.kt`
- Test: `app/src/test/java/cl/frabarz/hacam/ui/live/LiveViewModelTest.kt`
- Test: `app/src/test/java/cl/frabarz/hacam/ui/live/LiveScreenTest.kt`
- Modify: `MainActivityTest.kt`

**Interfaces:**
- Consumes: `CameraSession`, `CameraEngine`, `CameraSessionState`.
- Produces:
  - `interface CameraConnection : AutoCloseable { val fd: Int }`
  - `class UsbCameraConnection(connection: UsbDeviceConnection) : CameraConnection`
  - `internal object UsbFilter { fun isCamera(vendorId: Int, productId: Int): Boolean }`
  - `sealed interface UsbEvent { Attached(device), Detached(device), PermissionResult(device, granted) }`
  - `class UsbAccess(context: Context)` with `events: SharedFlow<UsbEvent>`, `findCamera()`, `hasPermission(device)`, `requestPermission(device)`, `open(device): CameraConnection?`, `register()`, `unregister()`
  - `LiveViewModel(session: CameraSession)` with `state: StateFlow<LiveUiState>`, `onCameraChanged(present: Boolean)`, `onPermissionDenied()`, `connect(connection: CameraConnection?)`, `disconnect()`, `shutdown()`.

- [ ] **Step 1: Write failing tests**

`UsbFilterTest`: assert true for `(0x12D1, 0x109B)` and false for `(0x12D1, 0x107E)`, `(0x18D1, 0x4EE7)`.

`LiveViewModelTest` with a real `CameraSession(FakeCameraEngine, testScope, testDispatcher)` and `FakeCameraConnection(fd = 42)`:
- `connect opens session and enters connected state`: after `connect(fakeConnection)`, assert state `Connected` and fake engine opened `42`.
- `permission denied shows a message and stays disconnected`.
- `connect failure reports error and closes connection once`: engine configured to throw `IOException("open failed")`; assert connection closed once and state has error.
- `disconnect closes connection and session`: assert closed once.

`LiveScreenTest` uses `createComposeRule()` and renders `LiveScreen` with explicit states:
- Disconnected: shows `Camera not connected`, `Connect camera` button (tag `live_connect`).
- Connecting: shows progress and `Connecting…`.
- Connected: shows live container tag `live_preview` and settings/power controls.
- Error: shows message and retry button.

- [ ] **Step 2: Run tests and verify they fail**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.usb.UsbFilterTest' --tests 'cl.frabarz.hacam.ui.live.*' --console=plain`  
Expected: FAIL (missing classes).

- [ ] **Step 3: Implement USB layer**

- `CameraConnection.kt`: `CameraConnection` interface; `UsbCameraConnection` wraps `UsbDeviceConnection`; `fd` returns `connection.fileDescriptor`; `close()` is idempotent.
- `UsbAccess.kt`:
  - Permission action `cl.frabarz.hacam.USB_PERMISSION`; request via `PendingIntent.getBroadcast(context, 0, Intent(action).setPackage(context.packageName), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)`.
  - Register receiver with `ContextCompat.registerReceiver(..., ContextCompat.RECEIVER_NOT_EXPORTED)` for permission + attach + detach; unregister safely.
  - Filter all events with `UsbFilter.isCamera`; emit `Attached`, `Detached`, `PermissionResult`.
  - `open(device)` returns `UsbCameraConnection(manager.openDevice(device) ?: return null)`; do not claim the interface in Java.
  - `requestPermission` does nothing if already granted; if so, emit `PermissionResult(granted = true)` or let activity connect directly.
- `device_filter.xml`: `<usb-device vendor-id="4817" product-id="4251" />`.

- [ ] **Step 4: Wire the app container and connection gate**

- `AndroidManifest.xml`: add `uses-feature usb.host` and `glEsVersion 0x00020000` required; add `RECORD_AUDIO` permission; add USB attach intent filter + meta-data to `MainActivity`; set `launchMode="singleTask"` and `configChanges="orientation|screenSize|screenLayout|keyboardHidden"`.
- `DefaultAppContainer(context)` creates a single-thread `Executors.newSingleThreadExecutor().asCoroutineDispatcher()` named `hacam-camera`, an `appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)`, `RustCameraEngine`, `CameraSession`, and `UsbAccess(context)`; it does not register the USB receiver.
- `LiveViewModel` minimal: holds `session`, `connection`; observes `session.state` to update `LiveUiState`; `connect(connection)` on `viewModelScope` closes any old connection, calls `session.connect(connection.fd)`, sets connected state, closes connection on failure; `disconnect` closes session and connection; `shutdown` cancels jobs and disconnects.
- `MainActivity`: register `usbAccess` in `onStart` and unregister in `onStop`. In `onCreate`, collect `usbAccess.events` with `lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { ... } }`:
  - `Attached` → `viewModel.onCameraChanged(true)`; if permission already held, open and connect.
  - `PermissionResult(granted = true)` → `usbAccess.open(device)` then `viewModel.connect(...)`.
  - `PermissionResult(granted = false)` → `viewModel.onPermissionDenied()`.
  - `Detached` → `viewModel.disconnect()`.
  - Also on start, `viewModel.onCameraChanged(usbAccess.findCamera() != null)`.
  - Connect button calls `usbAccess.findCamera()?.let { if (hasPermission) ... else requestPermission(it) }`.
- `LiveScreen`: gate states with test tags; connected state shows placeholder preview box until Task 6.

- [ ] **Step 5: Run JVM tests**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.usb.UsbFilterTest' --tests 'cl.frabarz.hacam.ui.live.*' --tests 'cl.frabarz.hacam.MainActivityTest' --console=plain`  
Expected: PASS.

- [ ] **Step 6: Hardware gate for the Rust fd path (manual)**

Install the debug APK on an Android phone, attach the CV60, launch HaCam, grant USB permission.  
Expected: UI leaves the gate and shows connected/live placeholder; logcat has no `claim_interface`, `from_fd`, or `IOException` errors. Check logcat tag `HaCam`.

If this fails specifically in `nusb::Device::from_fd`/`claim_interface`, stop and switch the implementation of `CameraEngine` to a Kotlin `UsbDeviceConnection.bulkTransfer` engine (reference: `ha360`'s `BotTransport` and `HaCam`); all later UI/media tasks and tests stay unchanged. Record the result in `docs/hardware-notes.md`.

- [ ] **Step 7: Commit**

```bash
git add app/src/main app/src/test docs/hardware-notes.md
git commit -m "feat: connect camera over Android USB and add connection gate"
```

---

### Task 6: Live preview pipeline (Rust frames → MediaCodec → OpenGL 360)

**Files:**
- Create: `app/src/main/java/cl/frabarz/hacam/video/H264.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/video/VideoDecoder.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/gl/Projection.kt`, `ViewState.kt`, `Level.kt`, `GravityLeveler.kt`, `PanoRenderer.kt`, `PanoTouch.kt`, `Shaders.kt`
- Create: `THIRD_PARTY_NOTICES.md` (ha360 MIT notice)
- Modify: `ui/live/LiveViewModel.kt`, `LiveUiState.kt`, `LiveScreen.kt`, `LiveViewModelFactory.kt`
- Modify: `MainActivity.kt`
- Test: `video/H264Test.kt`, `gl/ProjectionTest.kt`, extend `LiveViewModelTest.kt`, `LiveScreenTest.kt`

**Interfaces:**
- Consumes: `CameraSession.startLive/stopLive/nextFrame`, `LiveResolution`.
- Produces:
  - `object H264` (pure): `nalTypes(au: ByteArray): List<Int>`, `isKeyFrame(au: ByteArray): Boolean`, `sps(au: ByteArray): ByteArray?`, `pps(au: ByteArray): ByteArray?`; `sps`/`pps` return Annex-B NAL units including their start code (ready for `MediaFormat` csd-0/csd-1).
  - `interface FrameSink { fun configure(surface: Surface?, width: Int, height: Int); fun feed(accessUnit: ByteArray); fun close() }`
  - `class VideoDecoder : FrameSink`
  - `LiveViewModel` expanded constructor `(session, frameSink, frameDispatcher: CoroutineDispatcher = Dispatchers.Default, clock: () -> Long = System::currentTimeMillis)`; methods `onSurfaceReady(surface: Surface?)`, `setLiveResolution(resolution)`, `cycleResolution()`, `cycleProjection()`, `toggleLeveling()`, `startLive()`, `stopLive()`; `LiveUiState` adds `liveResolution`, `projection`, `fps`, `thermal`, `isLive`. Tests inject `frameDispatcher = StandardTestDispatcher(testScheduler)` and a mutable test clock.

- [ ] **Step 1: Port pure GL/360 code and H.264 helpers from ha360**

Copy/adapt `gl/*` from `cyrinux/ha360` (MIT) into `cl.frabarz.hacam.gl`; keep the same `Projection`, `ViewState`, `Level`, `GravityLeveler`, `PanoRenderer`, `PanoTouch`, `Shaders` behavior. Add `THIRD_PARTY_NOTICES.md` with the ha360 MIT license text/copyright.

Implement `H264` from ha360's `H264.kt` plus `sps`/`pps` extraction. A NAL unit starts at `00 00 01` or `00 00 00 01`; `nalTypes` scans both forms; type is `byte and 0x1f`.

- [ ] **Step 2: Write failing tests for H.264 and projection**

`H264Test`:
- `nalTypes handles three byte start codes` with `00 00 01 67 42 ... 00 00 01 65 ...` → `[7,5]`.
- `isKeyFrame is true for SPS and IDR, false for PPS only` → SPS `[0x67]` true, IDR `[0x65]` true, PPS `[0x68]` false.
- `sps and pps return Annex-B NAL units including start codes`.
- `empty or malformed buffers produce empty lists and null parameter sets`.

`ProjectionTest`:
- `next cycles sphere planet ball flat` across `Projection.entries`.
- `defaults match the stock geometry` (`SPHERE.distance == 0f`, `LITTLE_PLANET.distance == 1f`, `CRYSTAL_BALL.distance == 2.6f`, `CRYSTAL_BALL.nearHit`).
- `leveling identity rotation leaves vectors unchanged`.

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.video.H264Test' --tests 'cl.frabarz.hacam.gl.ProjectionTest' --console=plain`  
Expected: FAIL (missing code).

- [ ] **Step 3: Implement H.264 helpers and pass pure tests**

Implement `H264` and `Projection`/`Level` (pure parts). Run the same command; expected PASS.

- [ ] **Step 4: Implement VideoDecoder**

`VideoDecoder` implements `FrameSink`:
- `configure(surface, width, height)`: close old codec; if surface null return; create `MediaFormat.createVideoFormat(MIMETYPE_VIDEO_AVC, width, height)`, set `KEY_MAX_INPUT_SIZE = 4 MiB`, `KEY_LOW_LATENCY = 1` on API 30+, configure with surface, start.
- `feed(au)`: if codec null, start it only when `H264.isKeyFrame(au)`; queue input buffer with PTS incrementing by 33,333 µs; drain output with `releaseOutputBuffer(idx, true)`; drop frames if input queue full instead of blocking.
- `close`: stop/release codec once; idempotent.

- [ ] **Step 5: Extend LiveViewModel with preview loop**

- Add `frameSink`, `previewJob`, `previewSurface`, `liveStarted`.
- `onSurfaceReady(surface)`: save surface; if live, `frameSink.configure(surface, currentResolution.width, currentResolution.height)`; if surface becomes null, `frameSink.close()`.
- `startLive()`: `session.startLive(resolution)`, `frameSink.configure(surface, resolution.width, resolution.height)`, start `previewJob = viewModelScope.launch(frameDispatcher) { while (isActive) { val frame = session.nextFrame(); if (frame == null) { delay(8); continue }; frameSink.feed(frame.data); update fps/thermal/live state } }`.
- `stopLive()`: cancel/join preview job, `session.stopLive()`, `frameSink.close()`, `isLive = false`.
- `setLiveResolution(res)`: ignore if recording (later); stop live, update state, start live; reconfigure decoder.
- `cycleProjection()` updates `LiveUiState.projection`; `toggleLeveling()` flips `levelEnabled`.
- Errors from `startLive`/frame loop set `message` and stop live; preview loop must not die on a single `nextFrame` exception without surfacing it.

- [ ] **Step 6: Build the live UI**

`LiveScreen` connected state:
- `AndroidView` hosting `GLSurfaceView` with `PanoRenderer`; set EGL context 2, render mode `RENDERMODE_WHEN_DIRTY`, preserve context on pause; `PanoTouch` attached; `GravityLeveler` started/stopped with lifecycle; renderer callback forwards `Surface` to `viewModel.onSurfaceReady(surface)`.
- On `uiState.projection` change, set `renderer.state = renderer.state.projected(projection)` and request render.
- On leveling state change, set `leveler.enabled`.
- Overlay: status text `model · res · fps · thermal` (tag `live_status`), buttons with tags: `live_resolution`, `live_projection`, `live_level`, `live_settings`, `live_power`, `live_shutter`, `live_record`.
- Gate: disconnected shows `live_connect`; connecting shows `live_progress`; error shows `live_error` + `live_retry`.

- [ ] **Step 7: Extend ViewModel/UI tests**

Add `FakeFrameSink` (records configured surfaces/resolution and frames). Tests:
- `startLive configures sink and forwards frames`: fake engine returns one frame then null; start live, advance test time, assert sink received frame bytes and `fps/thermal` updated.
- `resolution change restarts live with new code`: assert engine calls `[stopLive, startLive]` and live code changed 9→10.
- `preview loop failure reports message and clears live` with fake engine throwing.
- `LiveScreen shows connected controls and cycles projection label` on fake state.

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.video.H264Test' --tests 'cl.frabarz.hacam.gl.*' --tests 'cl.frabarz.hacam.ui.live.*' --console=plain`  
Expected: PASS.

- [ ] **Step 8: Hardware validation (manual)**

Install debug APK, attach camera, grant permission. Expected: live 360 preview, drag/zoom, projections, level toggle; 1920 works; 1280 works; test 4K — if code 11 fails, add a capability constant that hides 4K and default to 1920, and note it in `docs/hardware-notes.md`.

- [ ] **Step 9: Commit**

```bash
git add THIRD_PARTY_NOTICES.md app/src/main app/src/test
git commit -m "feat: add live 360 preview with hardware H.264 decoding"
```

---

### Task 7: Full-resolution photo capture and MediaStore save

**Files:**
- Create: `app/src/main/java/cl/frabarz/hacam/media/PhotoSphere.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/media/Gallery.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/media/MediaSink.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/media/AndroidMediaSink.kt`
- Modify: `LiveViewModel.kt`, `LiveUiState.kt`, `LiveViewModelFactory.kt`, `LiveScreen.kt`, `AppContainer.kt`, `MainActivity.kt`
- Test: `media/PhotoSphereTest.kt`, `camera/PhotoOrientationTest.kt`, extend `LiveViewModelTest.kt`, `LiveScreenTest.kt`

**Interfaces:**
- Consumes: `CameraSession.takePhoto(PhotoOrientation, Boolean)`, `PhotoOrientation`.
- Produces:
  - `object PhotoSphere { fun xmp(w: Int, h: Int): String; fun tag(jpeg: ByteArray, w: Int, h: Int): ByteArray }`
  - `interface MediaSink { suspend fun savePhoto(jpeg: ByteArray): String; suspend fun saveVideo(file: File): String }`
  - `class AndroidMediaSink(context: Context) : MediaSink`
  - `LiveViewModel` constructor adds `mediaSink`; method `capturePhoto(orientation: PhotoOrientation = PhotoOrientation.Deg0)`; state gains `isSavingPhoto`, `lastSavedPhoto`.
  - `PhotoOrientation.fromDisplayRotation(rotation: Int): PhotoOrientation`.

- [ ] **Step 1: Write failing tests**

`PhotoSphereTest`:
- `tag inserts APP1 after SOI and preserves original bytes`: input `FF D8 ... FF D9`; output starts `FF D8 FF E1`, contains `GPano:ProjectionType="equirectangular"`, contains `FullPanoWidthPixels="5376"`, `FullPanoHeightPixels="2688"`, and ends with original body.
- `tag rejects non JPEG`.
- `orientation maps display rotation`: 0→Deg0(code 2), 90→Deg90(code 3), 180→Deg180(code 0), 270→Deg270(code 1).

Extend `LiveViewModelTest` with fake `MediaSink`:
- `capturePhoto sends live flag and saves jpeg`: while live, call `capturePhoto(Deg90)`; assert engine photo orientation 3, `wasLiveViewInitialized = true`, media sink received exact jpeg, state message contains saved name, `isSavingPhoto` returns false.
- `capturePhoto without live uses false flag`.
- `photo failure clears busy state and reports message`.

`LiveScreenTest`: connected state has `live_shutter`; clicking calls `onCapturePhoto`.

- [ ] **Step 2: Run tests and verify they fail**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.media.PhotoSphereTest' --tests 'cl.frabarz.hacam.camera.PhotoOrientationTest' --tests 'cl.frabarz.hacam.ui.live.LiveViewModelTest' --console=plain`  
Expected: FAIL.

- [ ] **Step 3: Implement PhotoSphere, Gallery, and AndroidMediaSink**

- Port `PhotoSphere.kt` logic from ha360 (MIT). Add tests for bounds.
- `Gallery.kt` object:
  - `savePhoto(context, jpeg)`: decode bounds with `BitmapFactory.Options.inJustDecodeBounds`; if width/height are 2:1 add GPano XMP; insert into `MediaStore.Images.Media.EXTERNAL_CONTENT_URI` with `DISPLAY_NAME = "HaCam_yyyyMMdd_HHmmss.jpg"`, `MIME_TYPE = image/jpeg`, `RELATIVE_PATH = Environment.DIRECTORY_PICTURES + "/HaCam"`, `IS_PENDING = 1`; write bytes, then `IS_PENDING = 0`; delete row on failure.
  - `saveVideo(context, file)`: insert into `MediaStore.Video.Media.EXTERNAL_CONTENT_URI` with `DISPLAY_NAME = "HaCam_yyyyMMdd_HHmmss.mp4"`, `MIME_TYPE = video/mp4`, `RELATIVE_PATH = Environment.DIRECTORY_MOVIES + "/HaCam"`; copy file bytes/stream, clear pending; delete row on failure.
  - `savePhoto`/`saveVideo` return display name; do not require storage permissions.
- `AndroidMediaSink` delegates on `Dispatchers.IO`.

- [ ] **Step 4: Wire capture into LiveViewModel and LiveScreen**

- `LiveViewModel.capturePhoto`: if not connected or recording, ignore/return; set `isSavingPhoto = true`; `val jpeg = session.takePhoto(orientation, wasLiveViewInitialized = liveStarted)`; `val name = mediaSink.savePhoto(jpeg)`; update `lastSavedPhoto`; set `message = "Saved $name"`; in `finally` clear busy. Catch `IOException`/`Exception` into `message`.
- In `MainActivity`/`LiveScreen`, compute display rotation from `LocalView.current.display?.rotation ?: Surface.ROTATION_0` and pass `PhotoOrientation.fromDisplayRotation(...)` to `viewModel.capturePhoto`.
- `DefaultAppContainer` constructs `AndroidMediaSink(context)` and passes it to `LiveViewModelFactory`.
- Disable shutter button while saving or recording; show progress indicator when `isSavingPhoto`.

- [ ] **Step 5: Run tests**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.media.PhotoSphereTest' --tests 'cl.frabarz.hacam.camera.PhotoOrientationTest' --tests 'cl.frabarz.hacam.ui.live.*' --console=plain`  
Expected: PASS.

- [ ] **Step 6: Hardware validation (manual)**

Take a photo with live preview active. Expected: file appears in `Pictures/HaCam`, JPEG is 5376x2688 or 3840x1920 depending on setting, has GPano XMP, opens as a 360 photo in a viewer; no crash when returning to live.

- [ ] **Step 7: Commit**

```bash
git add app/src/main app/src/test
git commit -m "feat: capture full-resolution photos and save as 360 JPEGs"
```

---

### Task 8: Video recording with phone microphone audio

**Files:**
- Create: `app/src/main/java/cl/frabarz/hacam/video/RecordingGate.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/video/AudioRecorder.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/video/VideoRecorder.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/video/VideoRecorderFactory.kt`
- Modify: `LiveViewModel.kt`, `LiveUiState.kt`, `LiveViewModelFactory.kt`, `LiveScreen.kt`, `MainActivity.kt`, `AppContainer.kt`
- Test: `video/RecordingGateTest.kt`, extend `LiveViewModelTest.kt`, `LiveScreenTest.kt`

**Interfaces:**
- Consumes: `H264`, `LiveFrame`, `MediaSink.saveVideo`, `CameraSession.startRecording/stopRecording/startLive`.
- Produces:
  - `data class GatedSample(val accessUnit: ByteArray, val isKeyFrame: Boolean, val sps: ByteArray?, val pps: ByteArray?)`
  - `class RecordingGate { fun offer(accessUnit: ByteArray): GatedSample?; fun reset() }`
  - `interface VideoRecorder : AutoCloseable { fun start(width: Int, height: Int); fun writeVideo(accessUnit: ByteArray); fun stop() }`
  - `class MediaMuxerVideoRecorder(file: File) : VideoRecorder`
  - `fun interface VideoRecorderFactory { fun create(output: File): VideoRecorder }`
  - `LiveViewModel` constructor adds `recorderFactory`, `createRecordingFile: () -> File`; state adds `isRecording`, `recordingSeconds`; methods `toggleRecording(hasAudioPermission: Boolean)`.

- [ ] **Step 1: Write failing tests for RecordingGate**

Use minimal Annex-B sequences:
```kotlin
private val SPS = byteArrayOf(0,0,0,1,0x67,0x42,0x00,0x1f)
private val PPS = byteArrayOf(0,0,0,1,0x68,0xce,0x3c,0x80)
private val IDR = byteArrayOf(0,0,0,1,0x65,0x88,0x84,0x00)
private val P   = byteArrayOf(0,0,0,1,0x41,0x9a,0x22,0x11)
```
Tests:
- `drops frames until SPS PPS and IDR arrive`: offer `P` → null; offer `PPS+IDR` (no SPS yet) → null; offer `SPS` → null; offer `PPS+IDR` → non-null with `isKeyFrame`, `sps`, `pps` non-null.
- `combined SPS PPS IDR frame starts immediately`: one AU with SPS+PPS+IDR → sample with SPS/PPS.
- `subsequent P frames pass through with cached parameter sets`.
- `reset clears started state and parameter sets`.
- `new SPS updates cached parameter set for later IDRs`.

- [ ] **Step 2: Run tests and verify they fail**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.video.RecordingGateTest' --console=plain`  
Expected: FAIL.

- [ ] **Step 3: Implement RecordingGate and AudioRecorder**

- `RecordingGate.offer`: use `H264.sps/pps/nalTypes`; cache latest sps/pps; if not started, return null until `sps != null && pps != null && isKeyFrame`; then mark started and return sample for this AU (if AU lacks SPS/PPS, still include cached in `GatedSample`); after started return every AU with cached parameter sets.
- `AudioRecorder`:
  - `AudioRecord` source `MediaRecorder.AudioSource.CAMCORDER` (or `MIC`), 44100 Hz, mono, PCM 16-bit.
  - `MediaCodec` AAC LC encoder 44100 mono 128 kbps; feed PCM from `AudioRecord`, drain encoded AAC to callback `onSample(data: ByteArray, ptsUs: Long, flags: Int)`; expose `start()`, `stop()` (sends EOS, drains, releases once).
  - Use a dedicated thread; ignore `AudioRecord` read errors without crashing; callback may be invoked before muxer starts.

- [ ] **Step 4: Implement `MediaMuxerVideoRecorder`**

- `start(width, height)`: create temp `MediaMuxer(file.absolutePath, MUXER_OUTPUT_MPEG_4)`, start `AudioRecorder`, add audio track with `MediaFormat.createAudioFormat("audio/mp4a-latm", 44100, 1)` + AAC LC + 128 kbps, start a muxer lock; video track is added on the first `GatedSample`.
- `writeVideo(au)`: under lock, call `gate.offer(au)`; ignore null; on first sample add video track with `MediaFormat.createVideoFormat("video/avc", width, height)`, `csd-0`/`csd-1` from `sps`/`pps`; start muxer once both tracks exist; write video sample with PTS `videoIndex * 33_333L`, flags `BUFFER_FLAG_KEY_FRAME` for the first sample; increment index.
- Audio callback: under lock; if muxer started, write audio sample with the encoder PTS adjusted by `audioBaseUs`; otherwise buffer `(data, ptsUs)` in a list capped at e.g. 5 seconds; on muxer start, drain buffer (drop samples older than first video PTS if needed) and remove.
- `stop()`: stop audio recorder (joins thread), stop muxer/release; idempotent. On exceptions, release all resources and rethrow as `IOException`.
- `close()`: calls `stop()` and deletes nothing (ViewModel handles temp cleanup).

- [ ] **Step 5: Wire recording into LiveViewModel and UI**

- Add `recorderFactory`, `createRecordingFile` to constructor; `recordingFile`, `recorder`, `recordingJob`.
- `toggleRecording(hasAudioPermission)`:
  - If recording: `stopRecording()`.
  - If not recording and connected and not saving: if `!hasAudioPermission`, set `message = "Microphone permission required"` and return; else `startRecording()`.
  - Add `VideoResolution.fromCode(code: Int): VideoResolution` (9 → R1920, 10 → R1280, otherwise R1280).
- `startRecording`:
  - Read the camera's video resolution setting (`VideoResolution.fromCode(session.readSetting(VIDEO_RESOLUTION))`; code 9 = 1920x960, 10 = 1280x640), save the current `liveResolution`, cancel/join preview job, `session.stopLive()` (ignore not-live error), `session.startRecording()`; create `recorder = recorderFactory.create(createRecordingFile())`; `recorder.start(recordingRes.width, recordingRes.height)` and `frameSink.configure(surface, recordingRes.width, recordingRes.height)` so preview and recorder use the same 1920x960 or 1280x640 dimensions as the camera stream; set `isRecording = true`, `recordingStartMs = clock()`, restart preview loop with a flag so each non-null frame calls `recorder.writeVideo(frame.data)` and `frameSink.feed(frame.data)`; start timer coroutine updating `recordingSeconds` every second.
  - On any failure: clean up recorder/temp, attempt `session.stopRecording()`, restart live if possible, set message.
- `stopRecording`:
  - Cancel/join preview job, cancel timer; `session.stopRecording()`; `recorder.stop()`; `recorder.close()`; `val file = recordingFile`; `val name = mediaSink.saveVideo(file)`; delete temp file; clear recording state; `session.startLive(liveResolution)`, `frameSink.configure(surface, liveResolution.width, liveResolution.height)` and restart preview loop; message `Saved $name`.
  - On detach/power-off/shutdown: stop recorder without saving (delete temp) and release.
- `LiveScreen`:
  - Record button (`live_record`) toggles label/icon; while recording shows timer (tag `live_recording_timer`) and disables resolution and shutter.
  - Request `RECORD_AUDIO` in `LiveScreen` using `rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission())`; on result call `viewModel.toggleRecording(granted)`.
  - On record click when not recording: launch permission request if not granted (`ContextCompat.checkSelfPermission`), else `viewModel.toggleRecording(true)`.
- `DefaultAppContainer`: construct `VideoRecorderFactory { file -> MediaMuxerVideoRecorder(file) }` (the concrete `VideoRecorder` implementation in `VideoRecorder.kt`) and `createRecordingFile = { File(cacheDir, "recording-${System.currentTimeMillis()}.mp4") }`; pass them through `LiveViewModelFactory`.

- [ ] **Step 6: Extend ViewModel tests with fake recorder and media sink**

- `startRecording stops live, starts recorder, and feeds frames`: fake engine returns frames; after start, assert `stopLive` before `startRecording`, recorder started with resolution dimensions, frame loop calls `recorder.writeVideo`.
- `stopRecording finalizes, saves video, restarts live`: assert recorder stopped, `mediaSink.saveVideo` called, `startLive` called, recording state false.
- `recording without microphone permission reports message and does not start`.
- `detach during recording discards temp file and releases recorder` (with `shutdown`/disconnect).
- `LiveScreen record button requests permission callback` via Compose test with fake `onToggleRecording`.

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.video.*' --tests 'cl.frabarz.hacam.ui.live.*' --console=plain`  
Expected: PASS.

- [ ] **Step 7: Hardware validation (manual)**

Record 10 seconds with sound. Expected: MP4 in `Movies/HaCam`, plays in gallery, audio present, A/V in sync, final frame count matches duration; stop and immediately record again; detach during recording leaves no corrupt saved file and app returns to disconnected state.

- [ ] **Step 8: Commit**

```bash
git add app/src/main app/src/test
git commit -m "feat: record H.264 video with microphone AAC audio"
```

---

### Task 9: Settings screen and camera clock sync

**Files:**
- Create: `app/src/main/java/cl/frabarz/hacam/camera/CameraSettings.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/ui/settings/SettingsUiState.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/ui/settings/SettingsViewModel.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/ui/settings/SettingsViewModelFactory.kt`
- Create: `app/src/main/java/cl/frabarz/hacam/ui/settings/SettingsScreen.kt`
- Modify: `MainActivity.kt`, `LiveScreen.kt`, `strings.xml`
- Test: `camera/CameraSettingsTest.kt`, `ui/settings/SettingsViewModelTest.kt`, `ui/settings/SettingsScreenTest.kt`

**Interfaces:**
- Consumes: `CameraSession.readSetting/writeSetting/syncDateTime`, `CameraSetting`.
- Produces:
  - `data class SettingOption(val value: Int, val label: String)`
  - `object SettingsOptions` with lists for each `CameraSetting` (photo resolution 3/4, video 9/10, EV 0..12, WB 0..4, filter 0..8, bitrate 0/4/8/16, logo 0/1).
  - `data class CameraSettings(...)` default values: photo 4, video 10, ev 0, wb 0, filter 0, bitrate 0, logo 0.
  - `SettingsViewModel(session: CameraSession)` with `state: StateFlow<SettingsUiState>`, `load()`, `update(setting, value)`, `syncTime()`, `clearMessage()`.
  - `SettingsUiState(isLoading, settings, error, message)`.

- [ ] **Step 1: Write failing tests**

`CameraSettingsTest`:
- `setting codes match Rust SettingType`: photo 3, video 4, EV 7, WB 8, filter 9, bitrate 12, logo 17.
- `option lists include exact protocol values`: EV contains 0, 1, 12; bitrate contains 0, 4, 8, 16; filter 0..8; WB 0..4; logo 0,1; photo 3,4; video 9,10.
- `default settings use low photo and low video codes`.

`SettingsViewModelTest` using real `CameraSession` with `FakeCameraEngine` configured with responses:
- `load reads each setting into state`: `readSettingValues` map; after `load()`, state values match.
- `update writes only changed setting and updates state`: call `update(FILTER, 5)`; assert engine write `(9,5)`, state filter 5.
- `update failure keeps old value and sets error`.
- `syncTime calls engine syncDateTime`.
- `load failure sets error and loading false`.

`SettingsScreenTest`:
- Loading shows progress; loaded shows rows by tag `settings_photo_resolution`, `settings_video_resolution`, `settings_ev`, `settings_white_balance`, `settings_filter`, `settings_bitrate`, and `settings_logo`; selecting an option triggers `onSettingChange`; sync button tag `settings_sync_time` triggers callback.

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.camera.CameraSettingsTest' --tests 'cl.frabarz.hacam.ui.settings.*' --console=plain`  
Expected: FAIL.

- [ ] **Step 2: Implement options and SettingsViewModel**

- `CameraSettings.kt`: `SettingOption`, `SettingsOptions`, `CameraSettings`, and `fun CameraSettings.value(setting): Int` / `fun CameraSettings.with(setting, value): CameraSettings` (tested).
- `SettingsViewModel.load`: sequentially read all seven settings on `viewModelScope` (session serializes on camera dispatcher); collect into `CameraSettings`; catch exceptions into `error`.
- `SettingsViewModel.update`: call `session.writeSetting(setting.code, value)`; on success update state; on error keep value and set message.
- `syncTime`: call `session.syncDateTime()`; set message.

- [ ] **Step 3: Implement SettingsScreen and navigation**

- `SettingsScreen`: `Scaffold` top bar with back; `LazyColumn`; for each setting a row with label from strings and a dropdown/`FilterChip` showing current `SettingOption.label`; test tags as above; `Sync camera clock` button; loading/error states; `Snackbar` or inline message; callbacks `onSettingChange(setting, value)`, `onSyncTime`, `onBack`.
- `MainActivity`: add `var showSettings by rememberSaveable { mutableStateOf(false) }`; when false render `LiveScreen(onOpenSettings = { showSettings = true })`; when true render `SettingsScreen` with `SettingsViewModel` created via `viewModel(factory = SettingsViewModelFactory(container.cameraSession))`; back returns. `LiveViewModel` continues running while settings is open; when GL surface is disposed, `onSurfaceReady(null)` closes decoder; on return it reconfigures.
- Add `live_settings` button callback.

- [ ] **Step 4: Run tests**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.camera.CameraSettingsTest' --tests 'cl.frabarz.hacam.ui.settings.*' --tests 'cl.frabarz.hacam.ui.live.*' --console=plain`  
Expected: PASS.

- [ ] **Step 5: Hardware validation (manual)**

Change each setting, leave/re-enter settings to confirm read-back; sync clock and verify photo/video timestamps; ensure settings persist while live preview runs.

- [ ] **Step 6: Commit**

```bash
git add app/src/main app/src/test
git commit -m "feat: add camera settings and clock sync"
```

---

### Task 10: Robustness, power-off, detach cleanup, and hardware checklist

**Files:**
- Modify: `LiveViewModel.kt`, `UsbAccess.kt`, `MainActivity.kt`, `LiveScreen.kt`
- Create: `docs/hardware-test-checklist.md`
- Test: extend `LiveViewModelTest.kt`, `LiveScreenTest.kt`

**Interfaces:**
- Consumes: all previous session/USB/media pieces.
- Produces: idempotent `shutdown`, detach-while-recording discard, thermal warning state, power-off flow, and a manual hardware checklist.

- [ ] **Step 1: Write failing tests for cleanup edge cases**

Extend `LiveViewModelTest`:
- `powerOff invokes session powerOff then disconnects and closes connection once`: fake engine records `powerOff`; assert order and connection close count 1.
- `shutdown while recording closes recorder without saving and deletes temp`: fake recorder stopped/closed, `mediaSink.saveVideo` never called, temp file deleted, connection closed.
- `detach while live stops preview loop and closes connection`: after connect+live with one pending frame, call disconnect; assert no more frame sink calls after suspension completes.
- `thermal hot sets warning state`: frame thermal 2 -> `thermal == HOT` and `thermalWarning == true`.
- `LiveScreen shows thermal warning when hot`: text/tag `live_thermal_warning`.

- [ ] **Step 2: Run tests and verify they fail**

Run: `nix develop -c gradle testDebugUnitTest --tests 'cl.frabarz.hacam.ui.live.*' --console=plain`  
Expected: FAIL for new cases.

- [ ] **Step 3: Implement cleanup and power-off**

- `LiveViewModel.powerOff()`: if recording, stop/discard; cancel live loop; attempt `session.powerOff()`; then `session.disconnect()`; close connection; set state disconnected; set message "Camera powered off".
- `shutdown()`: same cleanup without power-off; idempotent. Called from `onCleared` and detach.
- On `session.state Failed` or frame-loop exception: stop live, close frame sink, set error state; keep connection open only if a retry can reuse it, otherwise close (choose close to avoid stale fd).
- `LiveUiState`: `thermalWarning = thermal == WARM || thermal == HOT`; show "Camera is warm/hot" overlay tag `live_thermal_warning`; add `isLevelEnabled` state.
- `UsbAccess`: ensure `unregister` safe; add detached handling in `MainActivity` that closes connection through ViewModel and updates camera-present flag.

- [ ] **Step 4: Write `docs/hardware-test-checklist.md`**

Include exact steps and expected results for:
1. Fresh install, launch with no camera: gate message; Connect disabled/not found.
2. Attach camera while app open: permission dialog; grant; model/firmware shown; live preview.
3. Deny permission: message; retry works.
4. Live: 1280/1920; 4K or documented fallback; projections; drag/zoom; gravity leveling; thermal indicator.
5. Photo: full-res JPEG, GPano metadata, correct orientation, gallery path.
6. Video: 10s with audio, gallery path, A/V sync, second recording, stop while recording, record during warm state.
7. Settings: each value read/write/read-back; clock sync.
8. Detach during live, during photo, during recording: no crash, no leaked recorder, app returns to gate.
9. Power off: camera powers down, app disconnects.
10. 16 KB-page device if available: install/launch/live/photo.
11. `adb logcat -s HaCam` has no uncaught exceptions/SELinux denials.

- [ ] **Step 5: Run tests**

Run: `nix develop -c gradle testDebugUnitTest --console=plain`  
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add app/src/main app/src/test docs/hardware-test-checklist.md
git commit -m "fix: harden disconnect, recording cleanup, and thermal handling"
```

---

### Task 11: Nix checks, release build, APK verification, and docs

**Files:**
- Create: `scripts/verify-apk.sh`
- Modify: `flake.nix`, `.github/workflows/ci.yml`, `README.md`, `app/build.gradle.kts` (versionName/release settings if needed)
- Create: `docs/architecture.md` or update README link

**Interfaces:**
- Consumes: all Gradle/Rust tasks and the hardware checklist.
- Produces: reproducible `nix flake check` gates including native library presence/alignment, release APK, and updated developer docs.

- [ ] **Step 1: Add APK verification script**

`scripts/verify-apk.sh <apk>`:
- `unzip -l "$apk" | grep -q 'lib/arm64-v8a/libhacam_jni.so'`
- extract `.so` to a temp dir; `readelf -lW` LOAD lines must all have `0x4000` minimum alignment; verify no `LOAD` alignment below `0x4000`.
- `zipalign -c -P 16 -v 4 "$apk"` with `zipalign` from `$ANDROID_HOME/build-tools/36.0.0/`.
- exit nonzero with a clear message on any failure.

- [ ] **Step 2: Wire script into Nix release check and verify**

In `flake.nix` `release-build` install phase, copy the APK to `$out` and run `scripts/verify-apk.sh` on it (add `binutils`/`unzip` to build inputs if missing). Ensure `scripts/` is in the Nix source allowlist.

Run: `nix develop -c gradle assembleRelease --console=plain`  
Expected: PASS; `app/build/outputs/apk/release/app-release.apk` exists (template release is signed with the debug key until a real release key is configured).

Run: `nix develop -c scripts/verify-apk.sh app/build/outputs/apk/release/app-release.apk`  
Expected: PASS.

- [ ] **Step 3: Run the full local gate**

Run: `nix develop -c cargo test --manifest-path rust/Cargo.toml --workspace --console=plain`  
Expected: PASS.  
Run: `nix develop -c gradle test lint --console=plain`  
Expected: PASS.  
Run: `nix flake check --print-build-logs`  
Expected: `unit-tests`, `lint`, and `release-build` all pass.

- [ ] **Step 4: Update docs and CI**

- README: requirements (Nix, phone, camera), `nix develop` commands, hardware test link, architecture summary, limitations (no firmware update, 4K conditional), attribution/licenses.
- `docs/architecture.md`: component/data-flow diagram, fd lifecycle, thread model, media pipeline, fallback if nusb path fails.
- CI: keep `flake-check`; update instrumented emulator job if package/test names changed; do not require physical camera in CI. Ensure Nix check includes Rust sources in allowlist so CI rebuilds when Rust changes.
- `THIRD_PARTY_NOTICES.md`: ha360 MIT, hacam-lib-rs Apache/BSD, nusb licenses.

- [ ] **Step 5: Final verification and commit**

Run: `nix develop -c gradle test lint assembleRelease --console=plain`  
Expected: PASS.  
Run: `nix flake check --print-build-logs`  
Expected: PASS.

```bash
git add README.md docs scripts flake.nix .github/workflows/ci.yml THIRD_PARTY_NOTICES.md app/build.gradle.kts
git commit -m "build: add native APK verification, release checks, and documentation"
```

---

## Execution notes

- Run tasks in order. Task 5 is the hardware gate: do not continue to the media pipeline until the real phone shows a connected camera session.
- If a task changes a Kotlin constructor or interface used by earlier tests, update those fakes and tests in the same task; the `Interfaces` block of each task is the source of truth.
- Keep hardware-only verification in `docs/hardware-notes.md` and `docs/hardware-test-checklist.md`; never make CI depend on a CV60.
- If the camera rejects live-view code 11, remove `LiveResolution.R3840` from the visible cycle (keep the enum/code behind a capability check) and record the result.
