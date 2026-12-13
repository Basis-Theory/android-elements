# CameraX card scanning review

The optional scanner and sample target API 26 or later. The core library stays at API 21. Use JDK 17 and Android SDK 35. Set sdk.dir in local.properties and run from the repository root.

```sh
bash scanner/prepare.sh
./gradlew :scanner:testDebugUnitTest :scanner:assembleRelease :scan-demo:installDebug
adb shell am start -n com.basistheory.scan.demo/com.basistheory.scan.ScanActivity
```

Select **Try synthetic frames** for offline replay or **Scan card** on a phone for CameraX. Use synthetic test artwork for review. The sample has no Internet permission or payment submission. It disables BIN lookup, prevents screenshots for camera use and clears after 30 seconds or when stopped. For the embedded view, append --ez inlineScan true to the launch command. Debug-only --ez replayOnly true starts synthetic input without the camera button. That mode permits recording the generated fixture for review.

## Integration

Add the scanner module alongside lib. Delegate the runtime CAMERA permission request to the activity. Create one scanner per form before editing. Start it from a user action on the main thread.

```kotlin
val scanner = CardScanner(this, number, expiry, cvc) { status, fields ->
    updateScanStatus(status, fields)
}
scanner.start(previewIn = cameraSlot)
```

Omit previewIn for an SDK dialog. For an inline scanner use an attached, measured ViewGroup with space for a landscape preview and controls. Secure the hosting activity window with FLAG_SECURE. The session stops on detach or pause. Back and Cancel stop the dialog. The callback emits STARTING, SCANNING, PROGRESS and a terminal FILLED, CANCELLED, DENIED, UNAVAILABLE, TIMED_OUT or FAILED status. Only field names (number, expiry, cvc) accompany it. Use regular Elements change listeners for validity. Require user review before submission.

The optional module bundles the hash-checked PaddleOCR PP-OCRv5 mobile detector and PP-OCRv6 tiny recognizer (Apache-2.0) through ONNX Runtime (MIT). Review distribution notices and binary compatibility before shipping. The first scan loads both models locally. CameraX drops late frames. The detector locates text in the visible landscape crop and deskews lines. CardBrandEnricher, Luhn and brand-specific code length gate candidates. Keep the number visible with the details. Enter reverse-side details manually. Agreement requires two reads within 1.8 seconds per field. Allow up to 20 seconds for the number and 10 more for details. Confirmed fields may remain after partial capture. An edit interrupts recognition.

Native code shares a process with the app. No OCR result or pixels are passed to the callback. Avoid capture, recording or logging in the host. The detector differs from the browser implementation. Glare, adjacent digits and multiple cards can produce wrong matches. Emulated tests do not prove physical camera quality.

## Isolation review

Live scanning enables FLAG_SECURE on the activity. If the session ends before writing any fields, the scanner restores the original flag. After a confirmed fill, protection persists for the activity lifetime. Scanner fields disable view-state persistence, OS autofill and, on Android 11 or newer, content capture, clipboard copy, mirroring, digit metadata and BIN lookup. These protections apply to subsequent edits in those field instances too. Clear the fields on backgrounding and after use. The demo does this on stop.

The host still owns the Android process. App code can inspect or modify its own UI, camera and memory. SDK controls and event filtering cannot guarantee isolation from an untrusted app. Use a separately controlled payment surface if this is required.
