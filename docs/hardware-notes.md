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
