# AI Usage Log: BLE Scanner and Advertiser Research Project

**Course:** CS4473 Mobile Computing  
**Project:** BLE Advertiser Detection — Effects of Scan Mode, Distance and Observation Window  


## AI Tools Used

- **ChatGPT (OpenAI):** Used as a development and documentation assistant for project planning, Android BLE concepts, and implementation guidance.
- **OpenAI Codex:** Used as a coding assistant during Android application development, including implementation of the BLE advertiser functionality and its configuration and control options.

## Purpose and Scope of AI Assistance

ChatGPT was used to explain technical concepts, help plan the implementation and generate and revise code. The project requirements and research direction came from the project work and decisions made by the student. AI-generated suggestions and code were used during application development.

AI assistance did not replace the need to understand, build, run, test, and validate the application. The student remained responsible for the project decisions, experimental setup, collection of measurements, and interpretation of results.

## 1. Project Planning and Technical Guidance

| No. | AI tool | Purpose of use | How the AI output was used |
|---|---|---|---|
| 1 | ChatGPT | Implementation planning | Helped break the BLE research project into development stages: Android BLE scanner, advertiser setup, controlled experiments, Python analysis, and final reporting. The proposed plan was used as a guide for organizing the work. |
| 2 | ChatGPT | Android development environment | Explained Android Studio installation and project setup, including choosing a non-system drive for Android Studio, the Android SDK, Gradle files, and project files. |
| 3 | ChatGPT | Platform and API guidance | Explained the Android BLE APIs and the purpose of `BluetoothManager`, `BluetoothAdapter`, `BluetoothLeScanner`, `ScanSettings`, `ScanCallback`, and `ScanResult`. |
| 4 | ChatGPT | Research and experiment guidance | Helped outline the LOW_POWER and LOW_LATENCY comparison, the 1 m, 5 m, and 10 m distances, three repetitions per configuration, 60-second sessions, and the 5-, 10-, 30-, and 60-second observation windows. |

## 2. Android Application Development Assistance

| No. | AI tool | Purpose of use | How the AI output was used |
|---|---|---|---|
| 5 | OpenAI Codex | Android project configuration | Guided the creation of the Kotlin Android project in Android Studio using Jetpack Compose and helped explain the project configuration and minimum SDK choice. |
| 6 | OpenAI Codex | Android application development | Used as a coding assistant to support the development and implementation of Android application features. Codex-assisted code was incorporated into the Android project. |
| 13 | OpenAI Codex | Bluetooth permissions | Provided and explained the Android manifest permissions for BLE scanning, including legacy Bluetooth and location permissions and the Android 12+ `BLUETOOTH_SCAN` and `BLUETOOTH_CONNECT` permissions. The manifest was adjusted in Android Studio and checked for XML and IDE errors. |
| 7 | OpenAI Codex | Initial BLE scanner implementation | Generated a Kotlin scanner prototype using Android BLE APIs. It included runtime permission handling, LOW_POWER and LOW_LATENCY mode selection, start/stop controls, detection callbacks, RSSI display, and elapsed-time tracking. The code was adapted in the project. |
| 8 | OpenAI Codex | Application feature development | Helped extend the scanner towards the research workflow, including known advertiser identification (`TEST01`), experiment configuration, distance and trial selection, 60-second scan sessions, timestamped observations, pseudonymized identifiers, result summaries, and CSV export. |
| 9 | OpenAI Codex | User interface guidance | Helped plan and refine the Jetpack Compose interface, including the experiment setup, live scanning dashboard, session results, and experiment history screens. |
| 10 | OpenAI Codex | Persistent experiment history | Helped prepare an updated implementation for storing and viewing experiment-session summaries. The student later confirmed that the experiment history feature was working. |
| 11 | OpenAI Codex | RSSI statistics and visualization planning | Discussed a live RSSI graph and additional signal-strength statistics, including minimum, maximum, mean, and standard deviation. These were proposed as further improvements; the conversation does not establish that the graph was completed. |
| 13 | OpenAI Codex | BLE advertiser implementation | Assisted with coding a dedicated advertiser mode, scanner/advertiser mode selection, configurable advertiser identifier and payload, advertising mode options, transmission power options, and start/stop advertising controls. The generated or modified code was reviewed and integrated into the application by the student. |
## 3. Testing and Development Workflow

| No. | AI tool | Purpose of use | How the AI output was used |
|---|---|---|---|
| 14 | ChatGPT | Device deployment guidance | Explained how to enable Developer Options and USB debugging, connect a physical Android phone, select it in Android Studio, and run the application. The conversation shows the Samsung SM-S918B (Galaxy S23 Ultra) being recognized as the selected device. |
| 15 | ChatGPT | Feature verification and next steps | Helped create checklists for verifying scan modes, session timing, CSV metadata, zero-detection sessions, experiment history, and application behavior before conducting controlled experiments. |

## Summary

ChatGPT and OpenAI Codex supported the BLE Scanner and Advertiser research project. ChatGPT assisted with project planning, technical explanations, device deployment guidance, and feature-verification checklists. OpenAI Codex was used for the Android application development activities listed in Section 2, including Kotlin BLE scanner development, Bluetooth permission configuration, UI and feature implementation, and the dedicated BLE advertiser mode with its configuration and control options.
