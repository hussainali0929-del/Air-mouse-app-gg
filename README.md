# AirMouse Pro

Android Bluetooth HID mouse controller. The phone acts as a Bluetooth mouse and the tablet is the host.

## Build
Push to `main` or run the **Build AirMouse Pro APK** workflow from the Actions tab. Download the `AirMousePro-debug-apk` artifact from a successful run.

## Compatibility note
Bluetooth HID Device support depends on the phone's Android build and vendor Bluetooth stack. A successful APK build does not guarantee that the phone firmware exposes the HID Device profile. Pairing and pointer movement must be tested on the actual phone and tablet.
