# Hardware validation notes

## 2026-12-26 — Task 5 gate: not executed

No Android phone or CV60 camera was attached during implementation (`adb devices`
listed no devices). The Rust fd path (`UsbDeviceConnection.getFileDescriptor()` →
`dup()` → `nusb::Device::from_fd` → `claim_interface`) has therefore been compiled
and unit-tested around the boundary, but not exercised on hardware yet.

Run the steps in `docs/hardware-test-checklist.md` when a device is available.
If `claim_interface` fails on the real phone, switch `CameraEngine` to a Kotlin
`UsbDeviceConnection.bulkTransfer` implementation (reference: `ha360`) without
changing the rest of the app.

## 2026-12-26 — real-device smoke test (moto g84 5G, Android 14 / SDK 34)

Device: `moto_g84_5G` (`bangkk`), Android 14, arm64-v8a. Camera reported as
`VSC010Z` ("HA CAM"). The Rust fd path works on this phone:
`UsbDeviceConnection.getFileDescriptor()` → JNI `dup()` → `nusb::Device::from_fd`
→ `claim_interface(0)` → reset/open/info all succeeded.

Found and fixed:
- **Release crash on Connect:** R8 shrunk `NativeFrame` to an abstract class with
  no constructor, so JNI `NewObject("([BII)V")` failed with `NoSuchMethodError`.
  Added keep rules for `RustBridge`/`NativeFrame` and a `dexdump` check in
  `scripts/verify-apk.sh`. Release APK now connects and shows live view.
- **Debug crash switching to 4K:** two separate issues. (1) The pre-fix debug
  build closed/reopened `MediaCodec` while the preview thread was still calling
  `dequeueInputBuffer`; current synchronized decoder + `cancelAndJoin` removes
  that race. (2) Moto G84's hardware AVC decoder is capped at 1920x1088, so
  configuring `c2.qti.avc.decoder` for 3840x1920 fails with `BAD_VALUE`.
  `VideoDecoder` now queries codec caps, prefers hardware when it fits, and falls
  back to the software `c2.android.avc.decoder` for 4K.

Verified on device:
- release build: Connect → 1920x960 live view at 30 fps; switch to 4K → 3840x1920
  live view at 29–30 fps via software decoder, no crash.
- debug build: same 1920 and 4K live paths pass.

Still pending on hardware: photo capture/save, video recording with audio,
settings read/write, power-off/detach at each state, 16 KB-page device.
