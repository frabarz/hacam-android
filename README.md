# HaCam

HaCam is an Android camera app for the Huawei EnVizion 360 (CV60, USB
`12D1:109B`). It provides a live 360° view, full-resolution photo capture, video
recording with phone-microphone audio, and control over the camera's settings.
A forked [hacam-lib-rs](https://github.com/timleg002/hacam-lib-rs) Rust driver
handles the USB protocol; the Android app is Kotlin and Jetpack Compose.

## Requirements

- Huawei EnVizion 360 camera (CV60, USB ID `12D1:109B`). Other cameras and
  phone cameras are not supported.
- Android 10 (API 29) or newer on an arm64 (`arm64-v8a`) phone with USB host/OTG
  support.
- A USB data cable or OTG adapter that lets the phone act as USB host.
- A microphone for video sound, location permission if you enable photo
  geotagging, and a viewer app for the in-app `View` action.

## Status

Early development (version 0.1.0). Connection through the Rust USB driver,
1920x960 and 4K live preview, recording start and stop, the live-screen
controls, settings access, power-off, and app-driven portrait flipping have
been checked on a Moto G84 5G. Several features still need manual device
checks, including photo saving, timers and multi-shot capture, GPS/GPano
metadata on saved files, the external viewer, audio/video sync, the Huawei
watermark, and 16 KB-page devices. [Hardware notes](docs/hardware-notes.md)
record the results so far and the [hardware checklist](docs/hardware-test-checklist.md)
lists the remaining checks.

Local release builds use the debug signing key unless the `HACAM_*` signing
variables are set. GitHub Releases are built and signed by the Release workflow;
see [docs/releasing.md](docs/releasing.md) for release-key setup, tagging, and
verification.

## Features

- Live preview at 1280x640, 1920x960, or 3840x1920, with `360°`, `Planet`
  (little planet), `Ball` (crystal ball), and `Flat` projections.
- Drag to look around, pinch to zoom, double tap to reset, and toggle gravity
  leveling.
- Photo capture at 5376x2688 or 3840x1920, saved as JPEG with GPano XMP metadata
  when the image is 2:1.
- Optional GPS EXIF metadata when `Save photo location` is on.
- Video recording at 1920x960 or 1280x640, muxed with AAC audio from the phone
  microphone.
- Self-timer for photos and videos (off, 3, 10, or 20 seconds) and 1 or 3 photos
  per shutter press.
- Save notice with `View` and `Dismiss`; `View` opens the saved file in another
  app.
- Settings for photo resolution, video resolution, exposure compensation (±2 EV
  in 1/3 stops), white balance, filter, Huawei logo watermark, camera clock
  sync, and power off.
- Thermal warning, app-driven portrait flip that works with rotation lock
  enabled, and cleanup when the camera is detached or the app closes.

## Not included

- Firmware updates.
- RTMP or live streaming.
- Video trimming, GIF export, or editing.
- 32-bit (`armeabi-v7a`) devices; the native library is built for `arm64-v8a`
  only.
- A working bitrate control. CV60 firmware accepts writes for this setting but
  reports a fixed value and does not apply changes, so HaCam hides the bitrate
  selector on this camera.

## Media files

Photos and videos are saved through Android's MediaStore:

- Photos: `DCIM/HaCam/IMG_yyyyMMdd_HHmmss_SSS.jpg`
- Videos: `DCIM/HaCam/VID_yyyyMMdd_HHmmss.mp4`

The millisecond suffix on photos keeps three-shot captures from colliding.
Both formats appear in the gallery and can be opened from the save notice. GPS
tags are added first when location is on, followed by GPano XMP metadata for
2:1 panoramas.

## Permissions and privacy

- USB access: Android asks for permission when the camera is connected. No
  storage permission is needed because files are written through MediaStore.
- Microphone (`RECORD_AUDIO`): requested the first time you start recording. If
  denied, recording does not start.
- Location (`ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`): requested when
  you enable `Save photo location`. With fine permission the app can use GPS and
  network fixes; with coarse permission it can use network fixes. Capture still
  saves the photo without GPS tags if no fix arrives within about 5 seconds, and
  the notice includes `no location`.
- The app declares no internet permission and has no analytics or crash
  reporting. It writes captures to the device's MediaStore and does not upload
  them; other apps may access media you share or back up.

## Build and install

Nix with flakes enabled provides everything needed, including JDK 17, Android
SDK 36, build-tools 36.0.0, NDK 29, Rust 1.95 with the `aarch64-linux-android`
target, and `cargo-ndk`.

```console
$ nix develop
$ gradle assembleRelease
$ adb install -r app/build/outputs/apk/release/app-release.apk
```

Outside Nix, `gradle` or `./gradlew` works if the same tools are installed.
Build and test commands:

```console
$ gradle test                  # JVM + Robolectric unit tests; no native library needed
$ gradle lint
$ gradle assembleDebug         # builds libhacam_jni.so via cargo-ndk, then the APK
$ gradle installDebug          # install on a connected phone
$ gradle connectedAndroidTest  # emulator/device; phone must be awake and unlocked
```

Verify that the release APK contains the 16 KB-aligned native library and the
JNI class it needs:

```console
$ scripts/verify-apk.sh app/build/outputs/apk/release/app-release.apk
```

Rust-only checks:

```console
$ cargo test --manifest-path rust/Cargo.toml -p hacam-lib-rs
$ cargo check --manifest-path rust/Cargo.toml -p hacam-jni
$ cargo ndk -t arm64-v8a -o app/build/generated/jniLibs build -p hacam-jni --release
```

Nix checks:

```console
$ nix flake check     # unit tests, lint, release build, APK/ELF checks
$ nix build .#default # debug APK in ./result
```

## Documentation

- [Architecture notes](docs/architecture.md): module layout, threading, USB
  lifecycle, and media pipeline.
- [Hardware notes](docs/hardware-notes.md): dated device test log and camera
  firmware behavior.
- [Hardware test checklist](docs/hardware-test-checklist.md): manual checks to
  run with a phone and CV60.
- [Releasing HaCam](docs/releasing.md): release key setup, GitHub secrets,
  tagging, APK verification, and F-Droid follow-up.
- [Third-party notices](THIRD_PARTY_NOTICES.md): licences and attribution for
  adapted code.

## Credits and licences

HaCam application code is licensed under GPL-3.0-or-later. The components
below retain their own licenses.

- HaCam application code: GPL-3.0-or-later. See [LICENSE](LICENSE).
  Copyright (C) 2026 HaCam contributors.
- `hacam-lib-rs`: forked from
  [timleg002/hacam-lib-rs](https://github.com/timleg002/hacam-lib-rs),
  dual-licensed Apache-2.0 OR BSD-2-Clause. Local Android changes are listed in
  `rust/hacam-lib-rs/UPSTREAM.md`.
- OpenGL 360° renderer, leveling math, and H.264 helpers: adapted from
  [cyrinux/ha360](https://github.com/cyrinux/ha360), MIT. See
  [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
- `nusb`: used by `hacam-lib-rs` under Apache-2.0 OR MIT.
