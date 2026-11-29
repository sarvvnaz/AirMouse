# AirMouse: implementation and performance report

## Project summary

AirMouse is a four-person course project from the University of Tehran. It uses an Android phone as a handheld motion controller for a laptop pointer. Turning the phone moves the pointer. A short rotational gesture produces a click, and a quick linear motion produces scrolling. The Android app reads sensors and sends events over the local network. A Python program receives those events and operates the laptop mouse.

The project is interesting because the visible action is simple, while the path from a physical movement to a pointer event crosses several uncertain systems: noisy sensors, calibration, orientation estimation, gesture thresholds, Android scheduling, UDP delivery, and desktop input. The implementation had to make these pieces work together without letting sensor work freeze the app interface.

The source and the original project report document the course implementation. The attached demonstration video shows the current behavior. The app interface in the report and video may differ from the version that will ultimately be published. This report describes the implementation and evidence available now. Updated interface images and a downloadable APK are planned for a later revision.

## 1. Define the interaction

The phone is held in the hand and rotated in space. Yaw and pitch changes move the cursor horizontally and vertically. A rapid rotation around the third axis is interpreted as a click. A quick linear movement along that axis is interpreted as scrolling, with direction determining whether the page moves up or down.

This division gives the user continuous pointer control and two discrete actions without touching the screen. It also creates a classification problem: intentional gestures must be recognized while ordinary pointer movement and the hand's return motion should not trigger them accidentally.

## 2. Split the system across phone and laptop

The implementation has two executable parts:

- **Android sender:** a Java app that reads sensor events, calibrates and processes them, updates a motion preview, and sends commands.
- **Laptop receiver:** a Python UDP server that parses JSON messages and uses PyAutoGUI to move or click the system pointer and scroll.

Both devices use the same local network. The sender targets a configurable IP and port because the laptop's local IP may change. The default port in the course report is 5000.

The sender and receiver communicate with three kinds of messages: pointer movement, click, and scroll. Movement is relative. It is sent without acknowledgement because a later movement can make up for a dropped small update. Click and scroll commands are discrete actions, so the sender assigns sequence numbers and waits for acknowledgements before considering them delivered. This design treats the cost of losing a motion sample differently from the cost of losing a click.

## 3. Calibrate before mapping motion

Raw sensor values do not share a perfect neutral point. A stationary gyroscope can report a small bias, which becomes visible cursor drift after integration. Accelerometer and magnetometer readings also vary with the device and its surroundings.

The implementation uses separate calibration procedures for the available sensors:

- **Gyroscope:** hold the phone still and average a collection of samples to estimate bias. Subtract that offset from later readings.
- **Accelerometer:** place the phone in six orientations, corresponding to positive and negative X, Y, and Z. Compare the measured values with gravity at approximately 9.81 m/s² to estimate per-axis offset and scale.
- **Magnetometer:** rotate the phone through a figure-eight pattern. Use each axis's observed minimum and maximum to estimate offset and scale.

A separate neutral-pose step captures the phone's reference orientation. Later angles are expressed relative to this pose, so the user can choose a comfortable starting position instead of needing to hold the phone in one globally defined orientation.

The challenge was practical as much as mathematical. Sensor axes can feel reversed on a real phone, and small calibration errors can become noticeable during cursor control. The app therefore exposes axis inversion controls and lets the user adjust sensitivity and dead-zone behavior rather than requiring a code edit for every device or preference.

## 4. Filter sensor data and estimate orientation

Each sensor has a different failure mode. Gyroscope measurements respond quickly to rotation but accumulate bias and drift when integrated. Accelerometer orientation provides a long-term gravity reference, but it is noisy and mixes intentional movement with gravity. Magnetometer data helps establish heading, but nearby metal and electronics can distort it.

The controller applies a low-pass filter to gyroscope readings to reduce high-frequency noise. Accelerometer readings are separated into a slowly changing gravity estimate and a linear-acceleration component. The latter is used for scroll detection.

For orientation, the code integrates filtered gyroscope rates using the elapsed time between sensor samples. When accelerometer and magnetometer orientation is available, the implementation applies a complementary correction. The configured gyro weight is 0.985, so the fused orientation takes 98.5% of its update from integrated gyroscope motion and 1.5% from the absolute orientation estimate. This preserves the gyro's responsive short-term motion while allowing the slower reference to pull down accumulated drift over time.

The code also includes a dead zone for very small pointer changes and a maximum movement clamp per packet. These settings address two different problems: suppressing tiny movements that make a stationary pointer twitch, and preventing a single large sample from producing an abrupt cursor jump.

## 5. Detect movement, click, and scroll

After updating orientation, the controller compares the current and previous orientation to calculate cursor deltas. Yaw contributes to horizontal movement and pitch contributes to vertical movement. Sensitivity converts angular changes into pointer displacement.

Gesture detection uses different signals for click and scroll:

- A click is triggered by sufficiently fast gyroscope rotation around the selected axis.
- A scroll is triggered by sufficiently strong linear acceleration on that axis, with the axis required to dominate the other directions.

Using rotation for click and linear acceleration for scroll helps distinguish two gestures that otherwise involve movement around the same phone axis. Thresholds and cooldown intervals further reduce accidental repeats. A cooldown is important because the hand often returns toward its original pose after a gesture. Without it, the return movement could look like a second command.

The thresholds are practical tuning parameters. Too low, and ordinary movement causes unintended actions. Too high, and users must make exaggerated gestures. The project report describes testing these settings on a real phone. It does not provide a systematic participant study or a full distribution of gesture accuracy, so the video should be read as a functional demonstration rather than a quantified usability result.

## 6. Keep time-sensitive work away from the interface thread

Sensor callbacks run on a dedicated Android `HandlerThread` named `AirMouse-Sensor`. Network sending runs on a worker pool. The main thread handles the interface, while Android's `RenderThread` handles rendering. This separation prevents sensor processing and socket operations from directly blocking interface updates.

The app requests a sensor delay of 10,000 microseconds, corresponding to a nominal 100 Hz. The Android sensor hardware abstraction layer chooses the effective delivery rate, so the configured request is not an exact timing guarantee. The implementation uses event timestamps to calculate elapsed time for gyro integration and rejects invalid or implausibly large time differences to limit integration errors.

## 7. Instrument the pipeline with Perfetto

The project added named `android.os.Trace` sections around sensor callbacks, filtering, fusion, cursor-delta calculation, and UDP sending. It also recorded counters for gyro sample intervals, cursor movement, and sensor-to-UDP delay. This made it possible to query specific parts of the pipeline in Perfetto instead of estimating behavior from a screen recording.

The reported capture lasted 33.26 seconds and was approximately 71.6 MB. It covered a continuous run with slow movement, sudden movement, click, and scroll while the application sent pointer data to the laptop. The outputs below are from that capture, not averages across multiple phones or repeated trials.

### Perfetto outputs

| Measurement | Reported result | What it tells us |
| --- | ---: | --- |
| Requested sensor interval | 10 ms, nominally 100 Hz | The app's configured sampling target. |
| Observed gyroscope interval | 9.537 ms on average, about 104.9 Hz | The device delivered samples somewhat faster than the requested nominal rate. The report notes only about 2 microseconds of range in this capture. |
| Sensor callbacks | About 105 events per second | The sensor stream remained close to its measured interval during the captured run. |
| Filter and classification pipeline | 86.72 microseconds average per event | Approximately 0.91% of a 9.5 ms sample interval, so the measured computation was not the dominant time cost in this trace. |
| Sensor processing CPU bursts | About 366 microseconds average | Processing ran as short bursts on the dedicated sensor thread. The trace report found no sign of starvation. |
| Gyroscope-related CPU use | About 1.61 seconds total | Higher than the accelerometer and magnetometer paths because gyro updates drive the main filter, fusion, gesture, and cursor-delta pipeline. |
| Sensor-thread scheduled runtime | About 17.9 seconds total, across roughly 7,855 schedules | The report attributes about 8.9 seconds to the two larger cores and estimates roughly 236 schedules or wakeups per second for this capture. |
| Sensor event to UDP socket send | 14.36 ms average, 11.33 ms minimum, 36.28 ms maximum, across 2,666 sends | This includes Android-side waiting and scheduling before the packet leaves the phone. It is not a measurement of pointer display latency on the laptop. |
| UDP send call duration | 699 microseconds average, 6.5 ms maximum | The socket call itself was a smaller part of the average sensor-to-send delay. |
| Slow-motion cursor delta | About 9–11 pixels average and 23–27 pixels maximum in the selected two-second buckets | Cursor updates were smaller during the segment classified as slow movement. |
| Sudden-motion cursor delta | About 17–30 pixels average and up to 59.4 pixels maximum in selected buckets | Larger hand movements produced larger pointer updates. The report found no clear increase in average sensor-to-UDP delay for the sudden-motion segment. |

The key performance lesson is that the filter itself was inexpensive in this capture. The average sensor-to-UDP interval was much larger than the average filter runtime, and the report points to queueing and thread scheduling as the more likely sources of delay. The Perfetto trace ends at the Android socket send. It does not include laptop packet receipt, PyAutoGUI execution, display refresh, or end-to-end user-perceived latency.

The trace also showed why sample rate is a design tradeoff. More frequent samples can make motion feel more responsive, but each sample wakes processing and often network work. The report identifies approximately 100 Hz as a reasonable balance for this implementation, based on the observed processing cost and responsiveness. A single trace does not prove that this is optimal across devices or users.

## 8. Challenges and what the team learned

### Stationary drift

A small gyroscope bias becomes visible when integrated over time. Calibration, low-pass filtering, complementary correction, and a dead zone work together to reduce it. No one technique solves all of the problem: calibration handles a repeatable bias, filtering reduces noise, fusion corrects long-term drift, and the dead zone prevents tiny residual changes from reaching the cursor.

### Separating gestures that share an axis

Click and scroll both depend on movement around the same general direction, so a single threshold would confuse them. Using angular velocity for click and linear acceleration for scroll gave the classifier different evidence for each action. Dominant-axis checks and cooldowns further reduced overlap and repeated triggers.

### A requested sample rate is not a guaranteed sample rate

The app requests 100 Hz, but the observed rate in the trace was about 104.9 Hz. That difference matters when integrating angular velocity. Using actual event timestamps makes the estimate respond to the phone's delivered timing instead of assuming every sample arrives exactly 10 ms apart.

### Network reliability depends on the action

A dropped movement update is usually recoverable from the next relative movement. A lost click is not. The sender therefore uses fire-and-forget movement packets and acknowledged, sequenced click and scroll packets. This reflects a broader design lesson: reliability policy should match the semantics of the message.

### Low average compute time does not mean zero latency

The measured filter pipeline took 86.72 microseconds on average, but the average time from the sensor event to UDP send was 14.36 milliseconds. Looking only at the filter would have missed the larger delay elsewhere in the Android-side path. Instrumenting separate stages made that distinction visible.

### Device and environment differences remain

The magnetometer can be affected by nearby electronics and metal. Android scheduling can vary under load. Euler-angle conversion can become less reliable near particular orientations, including pitch near 90 degrees. The intended phone posture makes that case uncommon, but the implementation does not eliminate it. A broader evaluation should repeat the trace on multiple phones and under different UI and CPU loads.

## 9. Demonstration and current deliverables

The demonstration video shows AirMouse operating the laptop pointer while the phone is visible. It is included at [`media/airmouse-demo.MOV`](media/airmouse-demo.MOV). The four interface screenshots in the project report are also included in `media/`. They document the earlier course-project UI. The video demonstrates pointer movement and gesture interaction. It is not a controlled performance test.

The supplied source archive contains the Android sender, Python receiver, Gradle wrapper, and source-level Perfetto trace markers. It does not contain a built APK. The current repository version also has a different interface from the interface shown in parts of the original report. Updated UI screenshots and an installable APK can be added after the UI is finalized and the APK is built and verified.

## 10. Scope of the evidence

The project report and Perfetto analysis support claims about the implemented sensor pipeline, the gesture design, and measured Android-side timing in one captured run. The supplied material does not establish medical tremor detection, accessibility outcomes, comparative filter superiority, or general performance across devices. A future personal extension could explore calibration and filtering for steadier cursor control, then measure cursor jitter and responsiveness in repeatable tasks. That extension should be described separately from the four-person course implementation and evaluated with its own data.

## Screenshots

These screenshots are from the submitted project report. They show an earlier version of the app, so the interface may look different from the version we add later.

| Main screen | Connection setup |
| --- | --- |
| ![AirMouse movement controls and preview](docs/media/report-main-screen.png) | ![AirMouse connection setup](docs/media/report-connection-screen.png) |

| Sensor calibration | Magnetometer calibration |
| --- | --- |
| ![Sensor calibration steps](docs/media/report-calibration-screen.png) | ![Magnetometer calibration screen](docs/media/report-magnetometer-screen.png) |


