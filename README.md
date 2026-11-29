# AirMouse

AirMouse lets you move a laptop cursor by turning an Android phone. The phone reads its motion sensors and sends movement, click, and scroll commands to a small Python program on the laptop.

This was a four-person course project at the University of Tehran. The detailed report walks through how we built it, what gave us trouble, and what the Perfetto trace showed.

## Screenshots

These screenshots are from the submitted project report. They show an earlier version of the app, so the interface may look different from the version we add later.

| Main screen | Connection setup |
| --- | --- |
| ![AirMouse movement controls and preview](docs/media/report-main-screen.png) | ![AirMouse connection setup](docs/media/report-connection-screen.png) |

| Sensor calibration | Magnetometer calibration |
| --- | --- |
| ![Sensor calibration steps](docs/media/report-calibration-screen.png) | ![Magnetometer calibration screen](docs/media/report-magnetometer-screen.png) |

## Demo and report

[Watch the demo video](docs/media/airmouse-demo.MOV) · [Read the implementation and Perfetto report](docs/PROJECT_REPORT.md)

## Run it

The Android app needs Android 10 or later. Connect the phone and laptop to the same private Wi-Fi network, start the laptop receiver, then tap **Find laptop** in the app. Select the laptop, hold the phone steady, and start controlling the cursor. If discovery fails, use the manual IP option in settings with UDP port `5000`.

```bash
python3 -m pip install pyautogui
python3 receiver/receiver.py
```

If the app says **Laptop unreachable**, check that the receiver is still running and can receive UDP traffic on port 5000. Control pauses when you leave the app or open its settings.

Build the Android app from the `sender` directory with the included Gradle wrapper:

```bash
cd sender
./gradlew assembleDebug
```

The debug APK is built at `sender/app/build/outputs/apk/debug/app-debug.apk` relative to the repository root.

## Desktop receiver

The receiver window starts listening as soon as it opens. On the phone, tap **Find laptop** and pick the name shown in the window. Choose **Stop and close** when you finish.

- **Windows:** Open the receiver EXE. If Windows Firewall asks, allow it on private networks.
- **Mac (Apple silicon):** Extract the Mac ZIP and open the app. Give it Accessibility permission so it can control the cursor. This build is unsigned.

To make the downloads, run **Build desktop receivers** from the repository's **Actions** tab. The Windows EXE and Mac app ZIP are attached to the completed run. To run the window from source, install PyAutoGUI and run `python3 receiver/desktop.py`.
