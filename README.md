# AirMouse

AirMouse lets you move a laptop cursor by turning an Android phone. The phone reads its motion sensors and sends movement, click, and scroll commands to a small Python program on the laptop.

This was a four-person course project at the University of Tehran. The detailed report walks through how we built it, what gave us trouble, and what the Perfetto trace showed.

## Demo and report

[Watch the demo video](docs/media/airmouse-demo.MOV) · [Read the implementation and Perfetto report](docs/PROJECT_REPORT.md)


## Run it

First version:

Download from [here](app-debug.apk)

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

