# Hardware test checklist

Run these on a real Android 10+ phone with a CV60 camera. Record results in
`docs/hardware-notes.md`.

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
- [ ] File appears in `Pictures/HaCam`; 5376x2688 or 3840x1920 per setting.
- [ ] JPEG has GPano XMP and opens as 360° in a viewer.
- [ ] Orientation matches display rotation; live view resumes.

## 5. Video
- [ ] First record asks for microphone permission; denial does not start.
- [ ] 10-second recording saves MP4 in `Movies/HaCam` with audio.
- [ ] Audio/video are in sync and duration/frame count are consistent.
- [ ] Stop and record again immediately; live resumes at live resolution.
- [ ] Detach during recording: no saved corrupt file, recorder/AudioRecord released, app returns to gate.

## 6. Settings
- [ ] Photo resolution, video resolution, and logo use single-choice segmented buttons; selection persists after leaving/re-entering.
- [ ] White balance, filter, and bitrate use dropdown selectors; selection persists after leaving/re-entering.
- [ ] Exposure compensation is a 13-step slider; `0.0` sends protocol code `0`, and dragging writes once on release.
- [ ] Each of the seven settings changes, persists after leaving/re-entering, and reads back.
- [ ] Sync camera clock updates timestamps on the next photo/video.
- [ ] `Power off camera` sits above the navigation bar; Cancel does nothing; confirm powers off and returns to the disconnected gate.

## 7. Power and detach
- [ ] Power off powers down the camera and disconnects the app.
- [ ] Detach during live: no crash, connection closed, app returns to "Camera not connected".
- [ ] Background/foreground, rotation, and screen-off while live do not leak native handles.

## 8. Flipped phone (portrait + reverse portrait)
- [ ] Rotating the phone to 90°/270° keeps the app in portrait.
- [ ] Flipping the phone 180° (camera on top) rotates the UI upright so the controls remain below the preview and above the navigation bar.
- [ ] Live preview horizon/leveling stays correct in 180°.
- [ ] Photo captured in 180° has the correct orientation.

## 9. 16 KB pages (if a device is available)
- [ ] Install debug/release APK on a 16 KB-page device or emulator.
- [ ] App launches; live/photo/recording work without linker/RELRO crashes.
- [ ] `adb shell getconf PAGE_SIZE` reports 16384; record result.
