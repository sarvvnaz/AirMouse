package com.example.airmouse;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;

import java.util.List;
import java.util.Locale;

/** Minimal product UI; the existing motion pipeline and UDP protocol are unchanged. */
public class MainActivity extends Activity implements SensorReader.Listener {
    private static final String PREFS = "airmouse_ui";
    private static final int DEFAULT_PORT = 5000;
    private static final long UI_INTERVAL_MS = 200L;

    private final CalibrationData calibration = new CalibrationData();
    private final AirMouseController controller = new AirMouseController();
    private SensorReader sensorReader;
    private UdpMouseClient udpClient;
    private LaptopDiscovery discovery;
    private boolean verified = false;
    private int missedHeartbeats;
    private int connectionGeneration;
    private static final int MAX_MISSED_HEARTBEATS = 3;
    private final android.os.Handler heartbeatHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable heartbeat = new Runnable() {
        @Override public void run() {
            if (verified && discovery != null) {
                String ip = laptopIp; int port = laptopPort;
                int generation = connectionGeneration;
                discovery.probe(ip, port, ok -> {
                    if (!verified || generation != connectionGeneration || isDestroyed()) return;
                    if (ok) {
                        missedHeartbeats = 0;
                        return;
                    }
                    if (++missedHeartbeats >= MAX_MISSED_HEARTBEATS) {
                        if (sending) stopSending();
                        verified = false;
                        setStatus("Laptop unreachable. Check the receiver and reconnect.");
                        renderState();
                    }
                });
            }
            heartbeatHandler.postDelayed(this, 8000L);
        }
    };
    private boolean searching = false;
    private final List<LaptopDiscovery.Device> foundLaptops = new ArrayList<>();
    private volatile boolean sending = false;
    private volatile long lastUiUpdateMs = 0L;

    private String laptopIp = "";
    private int laptopPort = DEFAULT_PORT;

    private TextView connectionStatus, changeLaptop, startPauseButton, detailStatus;
    private TextView actionFeedback, sensitivityValue, idleHint;
    private View idleState, motionState;
    private MotionPreviewView previewView;

    private final float[] lastAcc = new float[3];
    private final float[] lastGyro = new float[3];
    private final float[] lastMag = new float[3];
    private String latestStatus = "Ready";

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        calibration.load(this);
        sensorReader = new SensorReader(this, this);
        discovery = new LaptopDiscovery();
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        laptopIp = sp.getString("laptop_ip", "");
        laptopPort = sp.getInt("laptop_port", DEFAULT_PORT);
        setContentView(R.layout.activity_main);
        wireUi();
        renderState();
        if (!sensorReader.hasRequiredSensors()) setStatus("Accelerometer and gyroscope required");
        else setStatus("On your laptop, run the AirMouse receiver. Use the same Wi-Fi network.");
        scanLaptops(false);
        heartbeatHandler.postDelayed(heartbeat, 8000L);
    }

    private void wireUi() {
        connectionStatus = findViewById(R.id.connectionStatus);
        changeLaptop = findViewById(R.id.changeLaptop);
        startPauseButton = findViewById(R.id.startPauseButton);
        detailStatus = findViewById(R.id.detailStatus);
        actionFeedback = findViewById(R.id.actionFeedback);
        sensitivityValue = findViewById(R.id.sensitivityValue);
        idleHint = findViewById(R.id.idleHint);
        idleState = findViewById(R.id.idleState);
        motionState = findViewById(R.id.motionState);
        previewView = findViewById(R.id.movementPreview);

        findViewById(R.id.laptopCard).setOnClickListener(v -> openConnection());
        findViewById(R.id.settingsButton).setOnClickListener(v -> openSettings());
        findViewById(R.id.advancedButton).setOnClickListener(v -> openSettings());
        startPauseButton.setOnClickListener(v -> {
            if (sending) stopSending(); else startSending();
        });
        findViewById(R.id.recenterButton).setOnClickListener(v -> recenter());

        SeekBar sensitivity = findViewById(R.id.sensitivitySlider);
        int saved = getSharedPreferences(PREFS, MODE_PRIVATE).getInt("sensitivity_pct", 43);
        sensitivity.setProgress(saved);
        applySensitivity(saved);
        sensitivity.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean user) {
                applySensitivity(progress);
                if (user) getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt("sensitivity_pct", progress).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
    }

    private void applySensitivity(int progress) {
        // Preserve original 1300 px/rad at the default setting (43%).
        controller.getConfig().pointerSensitivity = 200f + 25.58f * progress;
        if (sensitivityValue != null) sensitivityValue.setText(progress + "%");
    }

    private void renderState() {
        boolean hasAddress = !laptopIp.trim().isEmpty();
        if (verified) {
            connectionStatus.setText("●  " + (sending ? "Controlling" : "Connected") + " · " + laptopIp);
            connectionStatus.setTextColor(0xFF83EBC9);
        } else if (searching) {
            connectionStatus.setText("●  Searching local Wi-Fi…");
            connectionStatus.setTextColor(0xFFAAA9C4);
        } else {
            connectionStatus.setText("●  No laptop connected");
            connectionStatus.setTextColor(0xFFFFAFAD);
        }
        changeLaptop.setText(verified ? "Change  ›" : "Find  ›");
        startPauseButton.setText(sending ? "Ⅱ   Pause" : "▶   Start controlling");
        idleState.setVisibility(sending ? View.GONE : View.VISIBLE);
        motionState.setVisibility(sending ? View.VISIBLE : View.GONE);
        idleHint.setText(!verified ? "Run the AirMouse receiver on your laptop, then tap Find." :
            "Hold your phone comfortably, then tap Start.");
    }

    private static final int CONNECT_REQUEST = 101;
    private void openConnection() {
        if (sending) { toast("Pause control before changing laptops"); return; }
        startActivityForResult(new Intent(this, ConnectionActivity.class), CONNECT_REQUEST);
    }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == CONNECT_REQUEST && resultCode == RESULT_OK && data != null) {
            laptopIp = data.getStringExtra("laptop_ip");
            laptopPort = data.getIntExtra("laptop_port", DEFAULT_PORT);
            verified = true;
            searching = false;
            setStatus("Laptop verified. Hold your phone and tap Start.");
            renderState();
        }
    }

    private void scanLaptops(boolean showResults) {
        if (sending) { toast("Pause control before switching laptops"); return; }
        if (showResults) { openConnection(); return; }
        if (searching) return;
        searching = true;
        renderState();
        setStatus("Looking for the AirMouse receiver on local Wi-Fi…");
        discovery.scan(devices -> runOnUiThread(() -> {
            searching = false;
            foundLaptops.clear();
            foundLaptops.addAll(devices);
            // Reconnect only to the previously verified target if it is advertised again.
            LaptopDiscovery.Device saved = null;
            for (LaptopDiscovery.Device d : devices) {
                if (d.address.equals(laptopIp) && d.port == laptopPort) { saved = d; break; }
            }
            if (saved != null && !verified) verifyLaptop(saved.address, saved.port, false);
            if (showResults) showDiscoveryDialog();
            else if (devices.isEmpty() && !verified)
                setStatus("No laptop found. Start receiver.py on your laptop and use the same Wi-Fi.");
            renderState();
        }));
    }

    private void showDiscoveryDialog() {
        ArrayList<String> items = new ArrayList<>();
        for (LaptopDiscovery.Device d : foundLaptops) items.add(d.name + "  ·  " + d.address);
        items.add("Scan again");
        items.add("Enter IP manually (advanced)");
        new AlertDialog.Builder(this)
            .setTitle("Find your laptop")
            .setMessage(foundLaptops.isEmpty()
                ? "No receiver found yet. On your laptop, start receiver.py, then connect both devices to the same Wi-Fi network. You can rescan below."
                : "Choose the laptop running AirMouse receiver:")
            .setItems(items.toArray(new String[0]), (d, which) -> {
                if (which < foundLaptops.size()) {
                    LaptopDiscovery.Device device = foundLaptops.get(which);
                    verifyLaptop(device.address, device.port, true);
                } else if (which == foundLaptops.size()) scanLaptops(true);
                else showLaptopDialog();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void verifyLaptop(String ip, int port, boolean notifyUser) {
        int generation = ++connectionGeneration;
        missedHeartbeats = 0;
        setStatus("Checking receiver on " + ip + "…");
        discovery.probe(ip, port, reachable -> runOnUiThread(() -> {
            if (generation != connectionGeneration || isDestroyed()) return;
            if (reachable) {
                laptopIp = ip;
                laptopPort = port;
                verified = true;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putString("laptop_ip", ip).putInt("laptop_port", port).apply();
                setStatus("Laptop verified. Hold your phone and tap Start controlling.");
                if (notifyUser) toast("Laptop connected");
            } else {
                verified = false;
                setStatus("Could not reach AirMouse receiver. Check its firewall and Wi-Fi.");
                if (notifyUser) toast("Laptop did not respond");
            }
            renderState();
        }));
    }

    private void showLaptopDialog() {
        if (sending) { toast("Pause control before changing laptops."); return; }
        LinearLayout box = dialogColumn();
        TextView help = dialogText("Advanced: enter the laptop IP if automatic discovery does not work. First run receiver.py on the laptop; both devices need the same local network.");
        box.addView(help);
        EditText ip = new EditText(this);
        ip.setSingleLine(true);
        ip.setHint("192.168.1.100");
        ip.setText(laptopIp);
        ip.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        box.addView(ip);
        EditText port = new EditText(this);
        port.setSingleLine(true);
        port.setText(String.valueOf(laptopPort));
        port.setInputType(InputType.TYPE_CLASS_NUMBER);
        box.addView(port);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("Connect to laptop")
            .setView(box)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create();
        dialog.setOnShowListener(v -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
            String candidate = ip.getText().toString().trim();
            int p;
            try { p = Integer.parseInt(port.getText().toString().trim()); }
            catch (NumberFormatException ex) { port.setError("Enter a valid port"); return; }
            if (candidate.isEmpty()) { ip.setError("Enter the laptop IP address"); return; }
            if (p < 1 || p > 65535) { port.setError("Port must be 1–65535"); return; }
            dialog.dismiss();
            verifyLaptop(candidate, p, true);
        }));
        dialog.show();
    }

    private void recenter() {
        boolean ok = controller.setNeutralPose();
        if (!ok) {
            toast("Orientation not ready. Try again in a moment.");
            return;
        }
        previewView.resetCursor();
        setAction("Centered");
        toast("Center position set");
    }

    private void startSending() {
        if (!sensorReader.hasRequiredSensors()) { toast("Required motion sensors unavailable"); return; }
        if (!verified) { openConnection(); return; }
        // Center automatically at Start, so there isn't a separate required setup button.
        if (!controller.setNeutralPose()) {
            toast("Hold your phone steady and try again (orientation not ready)");
            return;
        }
        try {
            closeUdp();
            udpClient = new UdpMouseClient(laptopIp, laptopPort,
                message -> runOnUiThread(() -> setStatus(message)));
            sensorReader.start();
            sending = true;
            previewView.resetCursor();
            setAction("Move");
            setStatus("Controlling laptop. Pause to switch devices.");
            renderState();
        } catch (Exception ex) {
            closeUdp();
            setStatus("Could not start: " + ex.getMessage());
            toast("Start failed: " + ex.getMessage());
        }
    }

    private void stopSending() {
        sending = false;
        closeUdp();
        setStatus("Paused");
        renderState();
    }

    private void closeUdp() {
        if (udpClient != null) {
            udpClient.close();
            udpClient = null;
        }
    }

    private void openSettings() {
        if (sending) stopSending();
        startActivity(new Intent(this, SettingsActivity.class));
    }

    private void showAdvancedMenu() {
        String[] options = {"Sensor calibration", "Live diagnostics", "Gesture tests", "Motion settings", "Find laptop", "Manual IP (advanced)"};
        new AlertDialog.Builder(this).setTitle("Settings & diagnostics")
            .setItems(options, (d, which) -> {
                switch (which) {
                    case 0: startActivity(new Intent(this, CalibrationActivity.class)); break;
                    case 1: showDiagnostics(); break;
                    case 2: showGestureTests(); break;
                    case 3: showMotionSettings(); break;
                    case 4: scanLaptops(true); break;
                    default: showLaptopDialog(); break;
                }
            }).setNegativeButton("Close", null).show();
    }

    private void showDiagnostics() {
        String detail = String.format(Locale.US,
            "ACC  [%.3f, %.3f, %.3f]\nGYRO [%.3f, %.3f, %.3f]\nMAG  [%.3f, %.3f, %.3f]\n\n" +
            "Sensor types:\n%s\n\nPending ACK: %d\n\nCalibration:\n%s\n\nStatus: %s",
            lastAcc[0], lastAcc[1], lastAcc[2], lastGyro[0], lastGyro[1], lastGyro[2],
            lastMag[0], lastMag[1], lastMag[2], sensorReader.sensorSummary(),
            udpClient == null ? 0 : udpClient.getPendingCount(), calibration.summary(), latestStatus);
        new AlertDialog.Builder(this).setTitle("Diagnostics (snapshot)")
            .setMessage(detail).setPositiveButton("Close", null).show();
    }

    private void showGestureTests() {
        String[] actions = {"Test click", "Test scroll up", "Test scroll down"};
        new AlertDialog.Builder(this).setTitle("Gesture tests")
            .setItems(actions, (d, which) -> {
                if (!sending || udpClient == null) { toast("Start controlling first"); return; }
                if (which == 0) { udpClient.sendClick(); previewView.showClick(); setAction("Click"); }
                else {
                    int amount = controller.getConfig().scrollAmount * (which == 1 ? 1 : -1);
                    udpClient.sendScroll(amount); previewView.showScroll(amount);
                    setAction(which == 1 ? "Scroll up" : "Scroll down");
                }
            }).setNegativeButton("Close", null).show();
    }

    private void showMotionSettings() {
        LinearLayout box = dialogColumn();
        AirMouseController.Config c = controller.getConfig();
        CheckBox invertX = checkbox("Invert horizontal direction", c.invertX);
        CheckBox invertY = checkbox("Invert vertical direction", c.invertY);
        CheckBox invertClick = checkbox("Invert click gesture", c.invertClick);
        CheckBox invertScroll = checkbox("Invert scroll direction", c.invertScroll);
        CheckBox fusion = checkbox("Complementary sensor fusion", c.useComplementaryFusion);
        box.addView(invertX); box.addView(invertY); box.addView(invertClick);
        box.addView(invertScroll); box.addView(fusion);
        new AlertDialog.Builder(this).setTitle("Motion settings").setView(box)
            .setNegativeButton("Cancel", null).setPositiveButton("Apply", (d, w) -> {
                c.invertX = invertX.isChecked(); c.invertY = invertY.isChecked();
                c.invertClick = invertClick.isChecked(); c.invertScroll = invertScroll.isChecked();
                c.useComplementaryFusion = fusion.isChecked();
            }).show();
    }

    private LinearLayout dialogColumn() {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setPadding(dp(24), dp(10), dp(24), dp(6));
        return ll;
    }
    private TextView dialogText(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(13);
        t.setPadding(0, 0, 0, dp(8));
        return t;
    }
    private CheckBox checkbox(String text, boolean checked) {
        CheckBox b = new CheckBox(this); b.setText(text); b.setChecked(checked); return b;
    }
    private int dp(int n) { return (int) (n * getResources().getDisplayMetrics().density + 0.5f); }
    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }
    private void setAction(String action) {
        if (actionFeedback != null) actionFeedback.setText("Current action: " + action);
    }
    private void setStatus(String message) {
        latestStatus = message;
        if (detailStatus != null) detailStatus.setText(message);
    }

    @Override protected void onResume() {
        super.onResume();
        calibration.load(this);
        // Calibration screen can modify stored bias while main screen is paused.
        controller.resetRuntimeState();
        controller.clearNeutralPose();
        android.content.SharedPreferences motion = getSharedPreferences("airmouse_motion", MODE_PRIVATE);
        AirMouseController.Config cfg = controller.getConfig();
        cfg.invertX = motion.getBoolean("invertX", false);
        cfg.invertY = motion.getBoolean("invertY", true);
        cfg.invertClick = motion.getBoolean("invertClick", false);
        cfg.invertScroll = motion.getBoolean("invertScroll", false);
        cfg.useComplementaryFusion = motion.getBoolean("fusion", true);
        sensorReader.start();
        renderState();
    }
    @Override protected void onPause() {
        super.onPause();
        if (sending) stopSending();
        sensorReader.stop();
    }
    @Override protected void onDestroy() {
        heartbeatHandler.removeCallbacks(heartbeat);
        closeUdp();
        if (discovery != null) discovery.close();
        super.onDestroy();
    }

    @Override public void onAccelerometer(float[] values, long timestampNs) {
        System.arraycopy(values, 0, lastAcc, 0, 3);
        controller.updateAccelerometer(calibration.correctAcc(values));
    }
    @Override public void onMagnetometer(float[] values, long timestampNs) {
        System.arraycopy(values, 0, lastMag, 0, 3);
        controller.updateMagnetometer(calibration.correctMag(values));
    }
    @Override public void onGyroscope(float[] values, long timestampNs, float dtSeconds) {
        System.arraycopy(values, 0, lastGyro, 0, 3);
        if (!sending || udpClient == null) return;
        List<AirMouseController.Event> events = controller.updateGyroscope(calibration.correctGyro(values), dtSeconds);
        for (AirMouseController.Event event : events) {
            if (event instanceof AirMouseController.Event.Move) {
                AirMouseController.Event.Move m = (AirMouseController.Event.Move) event;
                udpClient.sendMove(m.dx, m.dy, timestampNs);
                runOnUiThread(() -> { previewView.addMovement(m.dx, m.dy); setAction("Move"); });
            } else if (event instanceof AirMouseController.Event.Click) {
                udpClient.sendClick();
                runOnUiThread(() -> { previewView.showClick(); setAction("Click"); });
            } else if (event instanceof AirMouseController.Event.Scroll) {
                int amount = ((AirMouseController.Event.Scroll) event).amount;
                udpClient.sendScroll(amount);
                runOnUiThread(() -> {
                    previewView.showScroll(amount);
                    setAction(amount < 0 ? "Scroll down" : "Scroll up");
                });
            }
        }
    }
    @Override public void onSensorStatus(String message) {
        // Keep per-sensor status chatter out of the primary screen.
        latestStatus = message;
    }
}
