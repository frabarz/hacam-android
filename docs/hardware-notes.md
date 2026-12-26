# Hardware validation notes

This is a dated log of device testing. The entries at the bottom are the
newest. The quick summary below reflects the latest state as of 2026-12-26;
the full manual procedure is in
[`docs/hardware-test-checklist.md`](hardware-test-checklist.md).

## Current status (2026-12-26)

Checked on a Moto G84 5G (Android 14, arm64-v8a) with a CV60 reporting model
`VSC010Z`:

- Connection through the Rust `nusb` USB file-descriptor path, on debug and
  release builds.
- Live preview at 1920x960 (about 30 fps) and 3840x1920 (29-30 fps using the
  software H.264 decoder).
- Release APK checks: `libhacam_jni.so` is packaged for `arm64-v8a`, ELF loads
  are 16 KB aligned, and R8 keeps the `NativeFrame` constructor used by JNI.
- Live-screen overlay layout and controls, recording start/stop saving an MP4,
  opening Settings, confirmation and power-off, and the app-driven portrait
  flip.

Implemented and covered by JVM/Robolectric tests, but still needing a manual
pass with the camera:

- Photo capture and save to `DCIM/HaCam`, GPano XMP, and GPS EXIF/geotagging.
- Self-timer, three-shot capture, save notice, `View`/`Dismiss`, and the
  no-viewer fallback.
- Video audio, A/V sync, and detach during recording.
- Settings changes other than the camera logo read/write check, including EV
  slider dragging on the Material 3 screen.
- Full section 8 rotation checks, the Huawei watermark effect on saved media,
  and a 16 KB-page device.

Known camera limitations: CV60 firmware reports a fixed bitrate value and
ignores bitrate writes, so that row is hidden; `logo_type` is a capture
watermark, not a live-preview effect. 4K preview can fall back to software
decoding and is heavier on the phone than 1920x960.

## 2026-12-26 — Task 5 gate: not executed (superseded)

This early entry was recorded before a phone was available. The smoke test
below superseded it.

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

## 2026-12-26 — overlay dock UI verification (moto g84 5G)

Verified on the debug build with the CV60 connected:
- Live idle: preview is edge-to-edge, Settings gear sits below the status bar, and `360° / 1920 / Level`, the centered shutter, and `Record` all sit above the 3-button navigation bar. No live badge, model, fps, glass blur, or Power button appears.
- Recording: top-left `REC 0:04`; `1920` and Settings dim; shutter dims; `Stop 0:04` stays reachable. Stopping returned to idle and saved a 7.4 MB MP4 (now saved under `DCIM/HaCam`).
- Settings: dark theme loads, its bottom actions are above the navigation bar, and `Power off camera` opens the confirmation dialog. Confirming powered the camera off, disconnected, and returned to the disconnected gate. No crashes were logged.

Photo-save progress UI was covered by Compose tests only (camera had been powered off before taking a still).

## 2026-12-26 — portrait-only rotation

`MainActivity` now declares `android:screenOrientation="sensorPortrait"`, which permits
normal (0°) and reverse (180°) portrait from the device sensor but blocks 90°/270°
landscape. `MainActivityTest` asserts the manifest value on API 29 and 35.

A forced `wm user-rotation lock 2` on the moto g84 was ignored by the app (window stayed
at `ROTATION_0`) as expected for a sensor-driven portrait request. A physical 180° flip
has not been exercised yet; verify the gate, live preview leveling, photo orientation
(`Deg180`), and control/inset placement when flipping the phone.

## 2026-12-26 — settings radio groups and EV slider

Settings now uses single-choice segmented buttons for photo resolution, video
resolution, and logo (2 options each); dropdown selectors for white balance (5),
filter (9), and bitrate (4); and a 13-position slider for exposure compensation
(−2.0 to +2.0 in ⅓-stop steps). The EV slider writes on release and maps position 6
(`0.0`) to protocol EV code `0` (fixing the previous shifted EV labels).

Covered by `CameraSettingsTest` (EV mapping/round-trip), `SettingsScreenTest`
(segmented selection, dropdown selection, EV slider semantics, layout), plus `gradle test lint
assembleDebug assembleRelease` and `verify-apk.sh`. The phone was disconnected
from adb before this change, so on-device layout/slider drag verification is still
pending.

## 2026-12-26 — solo capture and photo geotagging (implementation only)

Implemented and unit/Compose-tested:
- Session self-timer (off/3s/10s/20s) with countdown overlay and Cancel for both
  photo capture and recording; timer resets on disconnect/session loss.
- Persisted `Photos per shutter` (1 or 3) with sequential multi-shot capture and
  `Photo n of 3` status; persisted `Save photo location` preference.
- Capture notices with `View` (`ACTION_VIEW` + read grant), no-handler fallback
  (`No app can open this file`), error `Dismiss`, and ~4 s auto-dismiss for saved
  media.
- GPS EXIF written before GPano XMP in `Gallery.savePhoto`; `AndroidLocationSource`
  (fine/coarse permission handling, GPS only with fine, network with either),
  location wait up to 5 s, and `— no location` notice when no fix is available.
- `MainActivity` location permission launcher for fine + coarse; denial shows
  `Location permission required` in Settings.

Covered by `CapturePreferencesTest`, `PhotoMetadataTest`, `PhotoSphereTest`,
`MediaViewerTest`, `AndroidLocationSourceTest`, `SettingsViewModelTest`,
`SettingsScreenTest`, `LiveViewModelTest`, and `LiveScreenTest`.
`nix develop -c gradle test lint assembleDebug assembleRelease --console=plain`
passed (166 unit tests, 0 failures; lint and both APKs built), and
`nix develop -c scripts/verify-apk.sh app/build/outputs/apk/release/app-release.apk`
reported `APK verification successful`.

On-device verification of timers, multi-shot, notices/viewer (including the
no-viewer fallback), and photo geotagging is pending until the phone/CV60 camera
is connected (`adb devices` listed none on 2026-12-26). Run section 10 of
`docs/hardware-test-checklist.md` and record results here.

## 2026-12-26 — app-driven portrait flip (supersedes `sensorPortrait`)

Relying on `android:screenOrientation="sensorPortrait"` did not reliably flip
when the system rotation lock was enabled: the activity requested
`SCREEN_ORIENTATION_SENSOR_PORTRAIT` and Android's display rotation stayed at
`ROTATION_0` while auto-rotate was off.

`MainActivity` now starts in fixed `portrait` and uses a gravity sensor
(`TYPE_GRAVITY`, accelerometer fallback) to request `PORTRAIT` or
`REVERSE_PORTRAIT` explicitly. `PortraitOrientationTracker` uses the phone Y
axis with a centre deadband and dominance check so flat/sideways readings keep
the last portrait orientation; photo orientation reads display rotation at
shutter tap. Unit tests cover the tracker and manifest/requested orientation.
The basic portrait/reverse-portrait flip was confirmed on the test phone; the
remaining section 8 checks (90°/270° lock behavior and `Deg180` photo
orientation) still need a manual pass.

## 2026-12-26 — bitrate setting unsupported by camera firmware

Reading bitrate individually (`setting code 12`) returns a fixed `2` regardless
of writes, while the full-settings block reports byte 35 as `0`. Writing byte
35 directly or through the single-setting command (tested with 0/1/2/3/4/8/16/32)
does not change the camera's read-back. The settings screen now hides any
setting whose reported value is not in its known option list, so the broken
bitrate row no longer shows a raw `2`; the camera firmware does not expose a
usable bitrate control.

## 2026-12-26 — Material 3 settings screen

Settings now uses a Material 3 Scaffold/TopAppBar with back arrow, grouped
sections (`Camera`, `Solo capture`, `Camera actions`), a switch row for Save
photo location, exposed dropdowns, and clickable action rows for sync/power-off
in place of fixed bottom buttons. Existing settings/preferences behavior and
dark palette are unchanged. Covered by updated `SettingsScreenTest`; on-device
visual check is still pending.

## 2026-12-26 — Huawei logo setting

`logo_type` (setting code 17) reads and writes correctly on the camera
(`0` = none, `1` = Huawei logo) and persists across reads. The value is likely a
capture watermark (the stock app labels the concept "Watermarks"), so it is not
expected to change the live preview. An A/B photo comparison was not completed
because the camera stalled during that capture probe; verify the watermark on a
saved photo/video when convenient. The setting is now a Material switch row.

## 2026-12-26 — standard camera filenames and DCIM location

MediaStore saves now follow standard camera conventions: photos are
`DCIM/HaCam/IMG_yyyyMMdd_HHmmss_SSS.jpg` and videos are
`DCIM/HaCam/VID_yyyyMMdd_HHmmss.mp4`. Milliseconds remain on photos so a
three-shot sequence cannot collide. Existing GPS EXIF/GPano metadata and
MediaStore `IS_PENDING` handling are unchanged; `GalleryTest` covers names and
path.
