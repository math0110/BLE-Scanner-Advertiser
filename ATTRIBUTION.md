# Source Attribution

This file lists code and content in this repository that was not written
entirely by the team, where it came from, and how we used or changed it.
AI tool use is described in more detail in `AI_USAGE_LOG.md`.

## Android app (`app/`)

| File / part | Source | How we used or changed it |
|---|---|---|
| Project skeleton: Gradle files, `ui/theme/` (`Color.kt`, `Theme.kt`, `Type.kt`), `ExampleUnitTest.kt`, `ExampleInstrumentedTest.kt` | Android Studio "Empty Activity" (Jetpack Compose) project template | Generated from the Android Studio template and used as the starting structure for the application. |
| BLE scanning (`startScan`, `ScanCallback`, `stopScan`) in `MainActivity.kt` | OpenAI Codex (AI-assisted implementation), using Android Bluetooth Low Energy APIs | Adapted for the project's experiment workflow: scan-mode selection, starting and stopping scans, handling scan callbacks, and displaying RSSI and elapsed-time information. |
| BLE advertising (`startAdvertising`, `AdvertiseSettings`, `AdvertiseData`) in `MainActivity.kt` | OpenAI Codex (AI-assisted implementation), using Android Bluetooth Low Energy APIs | Adapted for the application's advertiser workflow: dedicated advertiser mode, scanner/advertiser mode selection, configurable advertiser identifier and payload, advertising mode and transmission-power options, and start/stop controls. |
| Runtime permission handling in `MainActivity.kt` | OpenAI Codex (AI-assisted implementation), using Android permission and Bluetooth APIs | Adapted to request the runtime and manifest permissions needed for BLE scanning and connecting, including the Android 12+ Bluetooth permissions and relevant legacy permissions. |
| Pseudonymisation (`pseudonym()`, SHA-256) in `MainActivity.kt` | OpenAI Codex (AI-assisted implementation) | Used when recording advertiser observations, so experiment records store pseudonymized identifiers rather than the raw advertiser identifier. |
| CSV export (`buildCsv()`) in `MainActivity.kt` | OpenAI Codex (AI-assisted implementation) | Integrated into the experiment workflow to export recorded observations and session information as CSV. |
| Compose UI screens in `MainActivity.kt` | OpenAI Codex (AI-assisted implementation), using Jetpack Compose and Material 3 | Adapted to the project's requirements: experiment setup, scanner/advertiser mode selection, live scanning and advertising controls, session results, and experiment-history screens. |

## Libraries and references

| Item | Use |
|---|---|
| Android SDK BLE APIs (`BluetoothManager`, `BluetoothAdapter`, `BluetoothLeScanner`, `BluetoothLeAdvertiser`, `ScanSettings`, `ScanCallback`, `ScanResult`, `AdvertiseSettings`, `AdvertiseData`, `AdvertiseCallback`) | Scanning and advertising |
| Jetpack Compose, Material 3 | App user interface |
| pandas, NumPy, Matplotlib, SciPy | Data analysis, figures and statistical tests |
| Android Developers documentation (ScanSettings, Bluetooth permissions) | API behaviour and permissions; cited in the report |
