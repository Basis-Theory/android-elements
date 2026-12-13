# Optional synthetic card scanner

The scanner and demo target API 26 or newer. The core library stays at API 21. This is a review build only. Use synthetic artwork and test numbers. Do not point the camera at real cards.

## Run

Use JDK 17 and Android SDK 35. Set sdk.dir in local.properties as described in the repository guide.

```sh
bash scanner/prepare.sh
./gradlew :scanner:testDebugUnitTest :scanner:assembleRelease :scan-demo:installDebug
adb shell am start -n com.basistheory.scan.demo/com.basistheory.scan.ScanActivity
```

Tap **Try synthetic frames** in Debug to exercise the bundled model on shifted, rendered images without granting camera access. Tap **Scan card** on a phone for the CameraX path. Align one number row and the date with the green guides. Cover any security code first. Try airplane mode, cancel, Back, a denied camera and replacing a populated card. Type the missing details. For optional tokenization build locally with the scanPublicKey Gradle property set to a public sandbox key with token creation permission. Do not distribute a configured build.

## Data flow and limitations

CameraX keeps the latest image. A single executor rotates frames, extracts two crops and runs ONNX Runtime Android 1.22.0 (MIT) against the bundled [PP-OCRv6 Tiny recognizer](https://huggingface.co/PaddlePaddle/PP-OCRv6_tiny_rec_onnx/tree/2612ab37152ae0a677521bae4e1e3d4fb4cf7c30) (Apache-2.0). The preparation script and runtime verify the model digest. Review distribution notices and native dependencies before packaging for external use.

Only three synthetic numbers are eligible. Two successive agreeing reads and a Luhn check are required. The date must also agree or remain blank. The scanner writes through existing Elements and returns status and field names. The camera dialog uses FLAG_SECURE. The synthetic debug preview permits recording. The demo disables BIN lookup and field state saving. No automatic submission, gallery, CVC extraction or image endpoint.

The host shares the process. Verify replay exclusions, app snapshots, dependency telemetry, native page alignment and camera behavior on target devices. Crops cannot protect content already in the sensor buffer or establish that two adjacent rows belong to the same card. Review field event ordering and cancellation on physical hardware before considering any pilot.

## Virtual rear camera test

For a portrait Pixel 6 AVD (API 34, default arm64 image), start the emulator from the repository root with `emulator -avd YOUR_AVD -no-snapshot -camera-back imagefile:"$PWD/scanner/test-camera.png"`. This padded synthetic PNG accounts for the emulator cropping the image. Other AVDs may need different alignment. Enable airplane mode, grant permission and tap Scan card. This exercises CameraX, ImageAnalysis, rotation, OCR and normal field updates. The camera surface should be hidden in recordings. The development video used a local debug build permitting recording of this synthetic input only. That change is excluded from this branch.
