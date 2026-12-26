# Hardware test checklist

Run these on a real Android 10+ arm64 phone with a CV60 camera. Record results
in [`hardware-notes.md`](hardware-notes.md).

## 1. Fresh install, no camera
- [ ] Launch HaCam: "Camera not connected" and Connect camera button shown.
- [ ] No crash or permission dialog.

## 2. Attach and permission
- [ ] Attach camera while app is open: USB permission dialog appears.
- [ ] Deny: gate shows a denial message; retry asks again.
- [ ] Grant: gate leaves, camera model/firmware appears, live preview starts.
- [ ] Check `adb logcat -s HaCam`: no `IOException` from `nativeOpen`, no SELinux denial.
- [ ] If `nusb` fd/claim fails, record the error and switch `CameraEngine` to Kotlin `bulkTransfer` fallback.

## 3. Live view
- [ ] Overlay dock: preview fills the screen; Settings sits below the status bar; `360°`, resolution, `Level`, shutter, and `Record` sit fully above the gesture/navigation bar.
- [ ] Idle overlay has no live badge, camera model, fps, glass blur, decorative chip icons, or Power button.
- [ ] Recording shows `REC 0:00`, dims/disables resolution, Settings, and shutter, keeps `Stop 0:00` reachable, and leaves projection/leveling usable.
- [ ] 1280x640 and 1920x960 start and look correct.
- [ ] 4K (3840x1920) works; if not, hide code 11 and default to 1920.
- [ ] 360°, little planet, crystal ball, and flat projections render; drag, pinch zoom, double-tap reset.
- [ ] Leveling toggles and keeps the horizon flat.
- [ ] Thermal status appears/changes; warm/hot shows the warning.

## 4. Photo
- [ ] Shutter while live captures a full-resolution JPEG (not a preview snapshot).
- [ ] File appears in `DCIM/HaCam` as `IMG_yyyyMMdd_HHmmss_SSS.jpg`; 5376x2688 or 3840x1920 per setting.
- [ ] JPEG has GPano XMP and opens as 360° in a viewer.
- [ ] Orientation matches display rotation; live view resumes.

## 5. Video
- [ ] First record asks for microphone permission; denial does not start.
- [ ] 10-second recording saves MP4 in `DCIM/HaCam` as `VID_yyyyMMdd_HHmmss.mp4` with audio.
- [ ] Audio/video are in sync and duration/frame count are consistent.
- [ ] Stop and record again immediately; live resumes at live resolution.
- [ ] Detach during recording: no saved corrupt file, recorder/AudioRecord released, app returns to gate.

## 6. Settings
- [ ] Top bar shows `Settings` with a back arrow; sections are `Camera`, `Solo capture`, and `Camera actions`.
- [ ] Photo resolution, video resolution, and photos per shutter use single-choice segmented buttons; selection persists after leaving/re-entering.
- [ ] White balance and filter use exposed Material dropdowns; selection persists after leaving/re-entering. Bitrate is hidden when the camera returns an unsupported value.
- [ ] Exposure compensation is a 13-step slider; `0.0` sends protocol code `0`, and dragging writes once on release.
- [ ] Each supported setting changes, persists after leaving/re-entering, and reads back.
- [ ] `Huawei logo` and `Save photo location` use switches; enabling Save location requests location permission when needed and the permission error appears inline.
- [ ] Turning `Huawei logo` on adds the watermark to captured photos/videos and turning it off removes it.
- [ ] The top-bar back arrow and the Android system Back button both return to the live screen.
- [ ] Sync camera clock updates timestamps on the next photo/video.
- [ ] `Power off camera` is a scrollable action row; Cancel does nothing; confirm powers off and returns to the disconnected gate.

## 7. Power and detach
- [ ] Power off powers down the camera and disconnects the app.
- [ ] Detach during live: no crash, connection closed, app returns to "Camera not connected".
- [ ] Background/foreground, rotation, and screen-off while live do not leak native handles.

## 8. Flipped phone (portrait + reverse portrait)
- [ ] With system auto-rotate off / rotation lock enabled, rotating the phone to 90°/270° keeps the app in portrait.
- [ ] With system auto-rotate off / rotation lock enabled, flipping the phone 180° (camera on top) rotates the UI upright on its own so the controls remain below the preview and above the navigation bar.
- [ ] Lying the phone flat or tilting it sideways keeps the last portrait orientation without flicker.
- [ ] Live preview horizon/leveling stays correct in 180°.
- [ ] Photo captured in 180° has the correct orientation (`Deg180`).

## 9. 16 KB pages (if a device is available)
- [ ] Install debug/release APK on a 16 KB-page device or emulator.
- [ ] App launches; live/photo/recording work without linker/RELRO crashes.
- [ ] `adb shell getconf PAGE_SIZE` reports 16384; record result.

## 10. Solo capture and photo geotagging
- [ ] Timer button cycles `Timer off` → `Timer 3s` → `Timer 10s` → `Timer 20s`; selection persists only for the session and resets to off after disconnect/session loss.
- [ ] Photo with 3s, 10s, and 20s timers shows a descending countdown overlay and captures one photo when it reaches zero.
- [ ] Record with 3s, 10s, and 20s timers shows a descending countdown and starts recording (with the REC clock starting at 0) when it reaches zero.
- [ ] `Cancel` during a photo or record countdown closes the overlay and neither captures a photo nor starts recording; shutter/Record/Settings stay reachable afterwards.
- [ ] Settings `Photos per shutter` = `3`: one shutter press shows `Photo 1 of 3` → `Photo 2 of 3` → `Photo 3 of 3`, saves 3 distinct JPEGs in `DCIM/HaCam`, and shows `Saved 3 photos`; `1` saves a single JPEG with `Saved <name>`.
- [ ] After a photo or video save, the save banner appears with `View`; tapping `View` opens the file in an external viewer via `ACTION_VIEW` with read permission.
- [ ] On a device with no handler for the saved file type, tapping `View` shows `No app can open this file` and the app does not crash.
- [ ] Saved photo/video banner auto-dismisses after about 4 seconds (while saving, the shutter shows a progress spinner; the sequence row shows `Photo n of 3` for multi-shot).
- [ ] Error notice (e.g., `Microphone permission required` or `No app can open this file`) stays visible until `Dismiss` is tapped.
- [ ] Settings `Save photo location` = `On` (permission granted): captured JPEG has GPS latitude/longitude (plus altitude/bearing/timestamp where available) and, if 2:1, GPano XMP; gallery treats it as a 360° photo and location metadata is intact.
- [ ] Settings `Save photo location` = `Off`: captured JPEG has no GPS EXIF tags (GPano XMP still present for 2:1 photos).
- [ ] First time enabling `Save photo location` asks for location permission; denying keeps the setting Off and shows `Location permission required`.
- [ ] Granting only approximate/coarse location enables `Save photo location`; capture succeeds and tags the photo using a network fix when available (or reports `Saved <name>` with the `no location` suffix if no fix arrives within about 5 seconds).
- [ ] `Save photo location` = `On` with no fix available still saves the photo, adds the `no location` suffix to the notice, and writes no GPS tags.
- [ ] Turning `Save photo location` off clears the preference and stops GPS tagging without asking for permission.
