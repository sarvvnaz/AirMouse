# AirMouse

AirMouse lets you move a laptop cursor by turning an Android phone. The phone reads its motion sensors and sends movement, click, and scroll commands to a small Python program on the laptop.

This was a four-person course project at the University of Tehran. The detailed report walks through how we built it, what gave us trouble, and what the Perfetto trace showed.

## Demo and report

[Watch the demo video](docs/media/airmouse-demo.MOV) · [Read the implementation and Perfetto report](docs/PROJECT_REPORT.md)

## Screenshots

These screenshots are from the submitted project report. They show an earlier version of the app, so the interface may look different from the version we add later.

| Main screen | Connection setup |
| --- | --- |
| ![AirMouse movement controls and preview](docs/media/report-main-screen.png) | ![AirMouse connection setup](docs/media/report-connection-screen.png) |

| Sensor calibration | Magnetometer calibration |
| --- | --- |
| ![Sensor calibration steps](docs/media/report-calibration-screen.png) | ![Magnetometer calibration screen](docs/media/report-magnetometer-screen.png) |


## Run it

The Android app needs Android 10 or later. Start the receiver on a laptop with Python and PyAutoGUI installed, connect the phone and laptop to the same Wi-Fi network, then enter the laptop's local IP address and port `5000` in the app.

```bash
python -m pip install pyautogui
python receiver/receiver.py
```

Build the Android app from the `sender` directory with the included Gradle wrapper:

```bash
cd sender
./gradlew assembleDebug
```

The repository ZIP does not include a built APK. We can add one after the updated UI is ready.
