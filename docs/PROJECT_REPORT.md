# AirMouse · From sensor prototype to a simpler pointing app

The first AirMouse prototype used an Android phone to control a laptop cursor over Wi-Fi. The redesign focuses on the steps a person has to take before they can point at anything: finding the laptop, choosing a comfortable grip, and knowing whether control is active.

## Part I · First version — the course prototype

The first version was a four-person University of Tehran course project. Its goal was to make pointing, clicking, and scrolling work with phone motion. The interface put connection setup, test buttons, motion feedback, and tuning controls on one screen. That made it a practical development tool: we could adjust a threshold or send a test command without leaving the screen.

<img src="media/report-main-screen.png" width="225" alt="Original movement preview and tuning controls"> <img src="media/report-connection-screen.png" width="225" alt="Original manual IP and neutral-pose setup">

### 1. Define the interaction

The phone is held in the hand and rotated in space. Yaw and pitch changes move the cursor horizontally and vertically. A rapid rotation around the third axis is interpreted as a click. A quick linear movement along that axis is interpreted as scrolling, with direction determining whether the page moves up or down.

This division gives the user continuous pointer control and two discrete actions without touching the screen. It also creates a classification problem: intentional gestures must be recognized while ordinary pointer movement and the hand's return motion should not trigger them accidentally.

### 2. Split the system across phone and laptop

The implementation has two executable parts:

- **Android sender:** a Java app that reads sensor events, calibrates and processes them, updates a motion preview, and sends commands.
- **Laptop receiver:** a Python UDP server that parses JSON messages and uses PyAutoGUI to move or click the system pointer and scroll.

Both devices use the same local network. The sender targets a configurable IP and port because the laptop's local IP may change. The default port in the course report is 5000.

The sender and receiver communicate with three kinds of messages: pointer movement, click, and scroll. Movement is relative. It is sent without acknowledgement because a later movement can make up for a dropped small update. Click and scroll commands are discrete actions, so the sender assigns sequence numbers and waits for acknowledgements before considering them delivered. This design treats the cost of losing a motion sample differently from the cost of losing a click.

### 3. Calibrate before mapping motion

Raw sensor values do not share a perfect neutral point. A stationary gyroscope can report a small bias, which becomes visible cursor drift after integration. Accelerometer and magnetometer readings also vary with the device and its surroundings.

The implementation uses separate calibration procedures for the available sensors:

- **Gyroscope:** hold the phone still and average a collection of samples to estimate bias. Subtract that offset from later readings.
- **Accelerometer:** place the phone in six orientations, corresponding to positive and negative X, Y, and Z. Compare the measured values with gravity at approximately 9.81 m/s² to estimate per-axis offset and scale.
- **Magnetometer:** rotate the phone through a figure-eight pattern. Use each axis's observed minimum and maximum to estimate offset and scale.

A separate neutral-pose step captures the phone's reference orientation. Later angles are expressed relative to this pose, so the user can choose a comfortable starting position instead of needing to hold the phone in one globally defined orientation.

The challenge was practical as much as mathematical. Sensor axes can feel reversed on a real phone, and small calibration errors can become noticeable during cursor control. The app therefore exposes axis inversion controls and lets the user adjust sensitivity and dead-zone behavior rather than requiring a code edit for every device or preference.

### 4. Filter sensor data and estimate orientation

Each sensor has a different failure mode. Gyroscope measurements respond quickly to rotation but accumulate bias and drift when integrated. Accelerometer orientation provides a long-term gravity reference, but it is noisy and mixes intentional movement with gravity. Magnetometer data helps establish heading, but nearby metal and electronics can distort it.

The controller applies a low-pass filter to gyroscope readings to reduce high-frequency noise. Accelerometer readings are separated into a slowly changing gravity estimate and a linear-acceleration component. The latter is used for scroll detection.

For orientation, the code integrates filtered gyroscope rates using the elapsed time between sensor samples. When accelerometer and magnetometer orientation is available, the implementation applies a complementary correction. The configured gyro weight is 0.985, so the fused orientation takes 98.5% of its update from integrated gyroscope motion and 1.5% from the absolute orientation estimate. This preserves the gyro's responsive short-term motion while allowing the slower reference to pull down accumulated drift over time.

The code also includes a dead zone for very small pointer changes and a maximum movement clamp per packet. These settings address two different problems: suppressing tiny movements that make a stationary pointer twitch, and preventing a single large sample from producing an abrupt cursor jump.

### 5. Detect movement, click, and scroll

After updating orientation, the controller compares the current and previous orientation to calculate cursor deltas. Yaw contributes to horizontal movement and pitch contributes to vertical movement. Sensitivity converts angular changes into pointer displacement.

Gesture detection uses different signals for click and scroll:

- A click is triggered by sufficiently fast gyroscope rotation around the selected axis.
- A scroll is triggered by sufficiently strong linear acceleration on that axis, with the axis required to dominate the other directions.

Using rotation for click and linear acceleration for scroll helps distinguish two gestures that otherwise involve movement around the same phone axis. Thresholds and cooldown intervals further reduce accidental repeats. A cooldown is important because the hand often returns toward its original pose after a gesture. Without it, the return movement could look like a second command.

The thresholds are practical tuning parameters. Too low, and ordinary movement causes unintended actions. Too high, and users must make exaggerated gestures. The project report describes testing these settings on a real phone. It does not provide a systematic participant study or a full distribution of gesture accuracy, so the video should be read as a functional demonstration rather than a quantified usability result.

### 6. Keep time-sensitive work away from the interface thread

Sensor callbacks run on a dedicated Android `HandlerThread` named `AirMouse-Sensor`. Network sending runs on a worker pool. The main thread handles the interface, while Android's `RenderThread` handles rendering. This separation prevents sensor processing and socket operations from directly blocking interface updates.

The app requests a sensor delay of 10,000 microseconds, corresponding to a nominal 100 Hz. The Android sensor hardware abstraction layer chooses the effective delivery rate, so the configured request is not an exact timing guarantee. The implementation uses event timestamps to calculate elapsed time for gyro integration and rejects invalid or implausibly large time differences to limit integration errors.

### 7. Instrument the pipeline with Perfetto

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
| App scheduled CPU time and sensor-thread scheduling | About 17.9 seconds across app threads; roughly 7,855 sensor-thread schedules | The report attributes about 8.9 seconds to the two larger cores and estimates roughly 236 schedules or wakeups per second for this capture. |
| Sensor event to UDP socket send | 14.36 ms average, 11.33 ms minimum, 36.28 ms maximum | This includes Android-side waiting and scheduling before the packet leaves the phone. It is not a measurement of pointer display latency on the laptop. |
| UDP send call duration | 699 microseconds average, 6.5 ms maximum across 2,666 sends | The socket call itself was a smaller part of the average sensor-to-send delay. |
| Slow-motion cursor delta | About 9–11 pixels average and 23–27 pixels maximum in the selected two-second buckets | Cursor updates were smaller during the segment classified as slow movement. |
| Sudden-motion cursor delta | About 17–30 pixels average and up to 59.4 pixels maximum in selected buckets | Larger hand movements produced larger pointer updates. The report found no clear increase in average sensor-to-UDP delay for the sudden-motion segment. |

The key performance lesson is that the filter itself was inexpensive in this capture. The average sensor-to-UDP interval was much larger than the average filter runtime, and the report points to queueing and thread scheduling as the more likely sources of delay. The Perfetto trace ends at the Android socket send. It does not include laptop packet receipt, PyAutoGUI execution, display refresh, or end-to-end user-perceived latency.

The trace also showed why sample rate is a design tradeoff. More frequent samples can make motion feel more responsive, but each sample wakes processing and often network work. The report identifies approximately 100 Hz as a reasonable balance for this implementation, based on the observed processing cost and responsiveness. A single trace does not prove that this is optimal across devices or users.

### 8. Challenges and what the team learned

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

### 9. Demonstration

The [original demo video](media/airmouse-demo.MOV) shows the phone and laptop together while the prototype is in use. The [original calibration screen](media/report-calibration-screen.png) and [magnetometer screen](media/report-magnetometer-screen.png) show how we exposed sensor setup during development.

### 10. Scope of the evidence

The project report and Perfetto analysis support claims about the implemented sensor pipeline, the gesture design, and measured Android-side timing in one captured run. The supplied material does not establish medical tremor detection, accessibility outcomes, comparative filter superiority, or general performance across devices. A future personal extension could explore calibration and filtering for steadier cursor control, then measure cursor jitter and responsiveness in repeatable tasks. That extension should be described separately from the four-person course implementation and evaluated with its own data.

## Part II · Redesigned Android app

| Task | First version | Redesigned version |
| --- | --- | --- |
| Connect | Enter the laptop IP and port on the main screen | Find receivers on Wi-Fi, choose a laptop, or fall back to manual IP |
| Start pointing | Set a neutral pose, then start sending | Start controlling captures the current grip as the neutral pose |
| Adjust during use | Tune alongside raw readings and test actions | Use sensitivity and Recenter on Home |
| Troubleshoot | Read live values and network counters near the main controls | Open Settings for raw sensors, motion preferences, calibration, and connection help |

### 1. Make connecting a guided task

Home now shows connection status in the laptop card. **Find** opens a page that explains how to start the receiver and puts the same-network requirement next to the scan. A discovered laptop is listed by name and IP. Selecting it checks for a reply before Home shows **Connected**. **Scan again** handles discovery retries, while **Enter IP manually** gives a route when local broadcast discovery fails.

The Android app sends a UDP discovery broadcast. The Python receiver replies with its name, port, and protocol version. A separate unicast probe checks the chosen address. This matters because knowing an IP and knowing that a compatible receiver is responding are two different steps. The receiver still needs to be running on the laptop. The screenshots show the Python setup flow.

<img src="media/v2/screen-1.jpg" width="225" alt="Home before connecting"> <img src="media/v2/screen-2.jpg" width="225" alt="Discovery page listing an available laptop"> <img src="media/v2/screen-3.jpg" width="225" alt="Home after verifying the receiver">

### 2. Let the user start from a comfortable grip

On the first screen, the user had to set a neutral pose explicitly. In the redesign, **Start controlling** captures the reference orientation from the user's current grip and begins sending input when the controller is ready. The main action becomes **Pause** while controlling. **Recenter** captures a fresh reference when the grip changes. The sensitivity slider keeps the most likely adjustment close to the pointer controls.

Recenter is an interaction reset. Sensor calibration estimates physical sensor bias or scale. Keeping the two actions distinct means a user who shifts their grip can resume pointing without repeating calibration.

### 3. Make calibration easier to follow

The redesigned page starts with the stationary gyroscope capture. It labels accelerometer and magnetometer calibration as advanced steps. The six accelerometer positions are described in terms of the phone's edges and screen, and a counter shows how many have been captured. For the magnetometer, the screen describes the figure-eight motion and shows the saved state after capture. The screen also offers a reset.

The underlying procedures come from the first prototype. The change is in the guidance and feedback: the user gets a physical instruction, progress, and a clear completion state before moving on.

<img src="media/v2/screen-5.jpg" width="225" alt="Calibration instructions and starting state"> <img src="media/v2/screen-6.jpg" width="225" alt="Six accelerometer orientations and magnetometer instructions"> <img src="media/v2/screen-7.jpg" width="225" alt="Completed calibration with six of six orientations captured">

### 4. Move technical controls to Settings

Settings brings together **Sensor calibration**, **Motion preferences**, **Live diagnostics**, and **How to connect**. Motion preferences keeps direction inversion and complementary sensor fusion configurable. Diagnostics shows detected hardware and raw accelerometer, gyroscope, and magnetometer readings before AirMouse calibration or filtering. The roughly five updates per second shown in Diagnostics are display updates. Sensor sampling and pointer processing have their own cadence.

<img src="media/v2/screen-4.jpg" width="225" alt="Settings page"> <img src="media/v2/screen-9.jpg" width="225" alt="Direction and fusion preferences"> <img src="media/v2/screen-10.jpg" width="225" alt="Raw readings and detected sensor hardware">

### 5. Handle loss of contact with the laptop

The screenshots capture a real failure state: Home returns to **No laptop connected** and displays **Laptop unreachable**. In the first redesign build, an unanswered periodic probe immediately stopped control. The receiver also handled pointer actions and probe replies in the same loop, where PyAutoGUI's default pause could hold up replies during movement.

A follow-up source patch waits for three consecutive missed probes, removes the receiver's per-action pause, and routes the older launcher through the current receiver. Localhost checks confirmed discovery, probe replies, and click acknowledgements. Sustained phone-to-laptop use with the patched Android build still needs verification. The failure screenshot shows the earlier behavior.

<img src="media/v2/screen-12.jpg" width="225" alt="AirMouse showing Laptop unreachable">

### 6. What the two versions demonstrate

The first version established the sensor-to-cursor pipeline and measured its Android-side performance. The redesigned screenshots document the guided connection flow, the connected state, calibration completion, and diagnostics. The Perfetto numbers above belong to the first version's single 33.26-second capture. There is no comparable trace or controlled usability comparison for the redesigned app in the supplied materials.

A later desktop receiver window also exists in source, with build packaging for Windows and Apple silicon Macs. Its native packages still need platform validation. The updated Android screenshots show the receiver being started from the terminal.
