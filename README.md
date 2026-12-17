# SCANNER VAN

Android BLE and Wi-Fi signal scanner (Kotlin, Jetpack Compose Material 3, Hilt, Room). Package `com.scannervan.app`, minSdk 31, target/compile SDK 36.

Screens: RADAR, DETECTIONS, FIND, SWEEP, SETTINGS (navigation rail on tablets, bottom bar on phones).

Everything shown comes from real Bluetooth LE advertisements and Wi-Fi scan results that the device reports. Distances are estimates from signal strength unless explicitly labelled as a Wi-Fi RTT measurement. Android gives no direction for BLE/Wi-Fi, and the app never pretends it does.

## Build with GitHub Actions
1. Create a GitHub repo and upload the contents of this folder (including the hidden `.github` folder).
2. Open the Actions tab and run "Build" (it also runs on every push).
3. Download the `scanner-van-debug-apk` artifact and install the APK. Unit-test results are in the `build-reports` artifact.

## Build locally
`./gradlew :app:assembleDebug` (needs JDK 17 and the Android SDK). Unit tests: `./gradlew :app:testDebugUnitTest`.

## Layout
- `domain/`, `signal/`, `find/`, `radar/`, `sweep/` (pure logic with unit tests)
- `bluetooth/`, `wifi/`, `ranging/`, `sensors/`, `audio/`, `beacon/`, `service/` (Android integrations)
- `database/`, `data/`, `di/` (Room, repositories, Hilt)
- `ui/` (Compose screens, components, theme)
