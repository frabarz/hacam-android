# HaCam

Android client for the Huawei EnVizion 360 camera (CV60, USB `12D1:109B`).

HaCam is built from the [highway](https://tangled.org/frabarz.cl/highway)
Kotlin/Compose template and drives the camera through a forked
[hacam-lib-rs](../) Rust core over JNI. Kotlin owns USB permission/open,
MediaCodec/MediaMuxer/MediaStore, and the OpenGL 360° viewer.

## Features

- Live 360° view at 1280x640, 1920x960, and experimental 4K (3840x1920).
- 360°, little planet, crystal ball, and flat projections; drag/pinch/leveling.
- Full-resolution photo capture (not preview snapshots), saved to
  `Pictures/HaCam` with GPano XMP metadata.
- H.264 + phone-microphone AAC recording to `Movies/HaCam`.
- Camera settings (photo/video resolution, EV, white balance, filter, bitrate,
  logo) and camera clock sync.
- Thermal warning, power-off, and detach/recording cleanup.

Not included yet: firmware update, RTMP streaming, video trimming/GIFs,
recording on `armeabi-v7a`.

## Build

Requirements: Nix with flakes enabled, a phone with USB host support, and the
CV60 camera. The flake installs JDK 17, Android SDK 36 / build-tools 36.0.0,
NDK 29, Rust 1.95 with the `aarch64-linux-android` target, and `cargo-ndk`.

```console
$ nix develop
$ gradle test                 # JVM + Robolectric unit tests; no native library needed
$ gradle lint
$ gradle assembleDebug        # builds libhacam_jni.so via cargo-ndk, then the APK
$ gradle installDebug         # install on a connected phone
$ gradle connectedAndroidTest # emulator/device; phone must be awake and unlocked
```

Outside Nix, `gradle` or `./gradlew` works if JDK 17, Android SDK 36, NDK 29,
Rust 1.95 + `aarch64-linux-android` target, and `cargo-ndk` are available.

Rust-only checks:

```console
$ cargo test --manifest-path rust/Cargo.toml -p hacam-lib-rs
$ cargo check --manifest-path rust/Cargo.toml -p hacam-jni
$ cargo ndk -t arm64-v8a -o app/build/generated/jniLibs build -p hacam-jni --release
```

Nix gates:

```console
$ nix flake check            # unit-tests, lint, release-build + APK/ELF checks
$ nix build .#default        # debug APK in ./result
```

## Hardware validation

Parts that need a real phone/camera are listed in
[`docs/hardware-test-checklist.md`](docs/hardware-test-checklist.md).
Results and known limitations go in [`docs/hardware-notes.md`](docs/hardware-notes.md).
The most important first check is the Rust fd path: if `nusb::Device::from_fd`
or `claim_interface` fails on the phone, replace `RustCameraEngine` with a
Kotlin `UsbDeviceConnection.bulkTransfer` engine behind the same `CameraEngine`
interface.

## Layout

```text
app/src/main/java/cl/frabarz/hacam/
├── MainActivity.kt / HaCamApplication.kt
├── camera/       CameraEngine, RustCameraEngine, CameraSession, models
├── usb/          UsbAccess permission/connection, CameraConnection
├── video/        VideoDecoder, H264, RecordingGate, AudioRecorder, MediaMuxer recorder
├── gl/           OpenGL 360° renderer (adapted from ha360, MIT)
├── media/        MediaStore gallery + GPano photo-sphere tagging
├── ui/live/      LiveViewModel, LiveScreen, PanoPreview
└── ui/settings/  SettingsViewModel, SettingsScreen
rust/
├── hacam-lib-rs/ forked protocol core (Apache-2.0 OR BSD-2-Clause)
└── hacam-jni/    JNI cdylib (libhacam_jni.so)
docs/
├── hardware-test-checklist.md / hardware-notes.md
└── superpowers/specs + plans
```

## Licence / attribution

- App code: see repository licence if added by the owner.
- `hacam-lib-rs`: Apache-2.0 OR BSD-2-Clause (licences in `rust/hacam-lib-rs/`).
- OpenGL renderer/leveling/H.264 helpers adapted from
  [cyrinux/ha360](https://github.com/cyrinux/ha360), MIT: see
  [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
