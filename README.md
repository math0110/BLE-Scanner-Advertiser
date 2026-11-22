
# BLE Scanner & Advertiser

An Android application for Bluetooth Low Energy (BLE) scanning,
advertiser detection, and experimental performance analysis.

This application is developed as part of the CS4473 Mobile
Computing group research project.

## Project Overview

The project investigates how BLE scan modes, physical distance,
and observation window duration affect advertiser detection
performance in Android devices.

The application provides a controlled experimental environment
for collecting and analyzing BLE advertisement data.

## Research Objectives

- Compare LOW_POWER and LOW_LATENCY scanning modes.
- Investigate the effect of distance on advertiser detection.
- Evaluate detection performance across different observation windows.
- Measure received signal strength (RSSI).
- Analyze time to first detection.
- Evaluate device detection accuracy.
- Collect experimental data for statistical analysis.

## Current Features

### BLE Scanner

- Real-time BLE device discovery.
- LOW_POWER and LOW_LATENCY scanning modes.
- Known advertiser identification using the TEST01 identifier.
- Real-time RSSI monitoring.
- Unique device identification.
- Pseudonymized device identifiers.
- Advertisement timestamp recording.

### Experiment Management

- Configurable scanning mode.
- Distance selection: 1 m, 5 m, and 10 m.
- Experiment trial selection.
- Automatic 60-second scanning sessions.
- Real-time experiment progress monitoring.
- Manual experiment termination.

### Results and Data Collection

- Total advertisement count.
- Known advertiser detection count.
- Time to first detection.
- Mean RSSI measurement.
- Observation window analysis: 5, 10, 30, and 60 seconds.
- Invalid RSSI handling.
- CSV data export.
- Persistent experiment history.

## Experimental Methodology

The controlled experiment consists of the following configurations:

| Parameter | Configuration |
|---|---|
| Scan modes | LOW_POWER, LOW_LATENCY |
| Distances | 1 m, 5 m, 10 m |
| Trials per configuration | 3 |
| Session duration | 60 seconds |
| Observation windows | 5, 10, 30, 60 seconds |
| Total experimental sessions | 18 |

The collected data will be analyzed to evaluate the relationship
between scanning configuration, distance, observation duration,
and BLE advertiser detection performance.

## Technology Stack

| Technology | Purpose |
|---|---|
| Kotlin | Android application development |
| Jetpack Compose | User interface development |
| Android BLE API | Bluetooth device scanning |
| Material Design 3 | User interface components |
| SharedPreferences | Persistent experiment history |
| CSV | Experimental data storage and export |
| Python | Planned experimental data analysis |
| Git and GitHub | Version control and collaboration |

## System Requirements

- Android 7.0 (API Level 24) or later.
- Bluetooth Low Energy supported Android device.
- Required Bluetooth and location permissions.
- Android Studio for development.
- A separate BLE advertiser for controlled experiments.

## Installation

1. Clone the repository:

   ```bash
   git clone https://github.com/math0110/BLE-Scanner-Advertiser.git
   ```

2. Open the cloned project in Android Studio.
3. Allow Gradle synchronization to complete.
4. Connect a BLE-supported Android device.
5. Build and run the application.
6. Grant the required permissions.

## How to Use

1. Enable Bluetooth on the Android device.
2. Configure a separate BLE advertiser with the TEST01 identifier.
3. Open the BLE Scanner application.
4. Select the scanning mode.
5. Select the experimental distance and trial number.
6. Start the experiment.
7. Monitor the live scanning dashboard.
8. Allow the experiment to complete automatically.
9. Review the experimental results.
10. Export the collected data as a CSV file.

## Development Roadmap

### Phase 1 - BLE Scanner

- [x] BLE scanning functionality
- [x] Multiple scanning modes
- [x] Known advertiser identification
- [x] RSSI monitoring
- [x] Experiment configuration
- [x] Live scanning dashboard
- [x] Session results
- [x] CSV data export
- [x] Persistent experiment history
- [x] Live RSSI visualization
- [x] Advanced RSSI statistics
- [x] Final application validation

### Phase 2 - BLE Advertiser

- [x] Dedicated advertiser mode
- [x] Scanner and advertiser mode selection
- [x] Configurable advertiser identifier
- [x] Configurable advertising payload
- [x] Advertising mode selection
- [x] Transmission power selection
- [x] Start and stop advertising controls
- [x] Advertising status dashboard
- [x] Advertising hardware capability checks

### Phase 3 - Experimental Analysis

- [ ] Controlled experimental data collection
- [ ] Data preprocessing and validation
- [ ] Detection probability analysis
- [ ] Detection latency analysis
- [ ] RSSI analysis
- [ ] Device count error analysis
- [ ] Scan mode performance comparison
- [ ] Research report and presentation

## Privacy and Data Handling

The application uses pseudonymized device identifiers to reduce
the exposure of Bluetooth device addresses.

Experimental data is collected for academic research purposes.
Raw experimental data should be reviewed before being shared
publicly.

## Project Status

The BLE Scanner module is currently functional and under active
development. The BLE Advertiser module is planned for a future
release.

## Academic Purpose

This project is developed for educational and research purposes
as part of the CS4473 Mobile Computing course.
