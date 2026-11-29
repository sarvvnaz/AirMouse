package com.example.airmouse;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/** Developer diagnostics; deliberately separate from everyday controls. */
public final class DiagnosticsActivity extends Activity implements SensorReader.Listener {
    private SensorReader reader;
    private TextView samples, hardware;
    private final float[] acc = new float[3], gyro = new float[3], mag = new float[3];
    private volatile long lastUiMs = 0;
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        reader = new SensorReader(this, this);
        LinearLayout root = UiKit.page(this);
        UiKit.header(this, root, "Diagnostics", "Live sensor measurements for troubleshooting.");
        LinearLayout card = UiKit.card(this);
        UiKit.add(this, card, UiKit.text(this, "RAW SENSOR DATA", 13, UiKit.MINT, true), 0);
        samples = UiKit.text(this, "Waiting for sensor updates…", 16, UiKit.TEXT, false);
        samples.setTypeface(android.graphics.Typeface.MONOSPACE);
        UiKit.add(this, card, samples, 20);
        UiKit.add(this, root, card, 22);
        LinearLayout details = UiKit.card(this);
        UiKit.add(this, details, UiKit.text(this, "Detected hardware", 17, UiKit.TEXT, true), 0);
        hardware = UiKit.text(this, reader.sensorSummary(), 12, UiKit.MUTED, false);
        UiKit.add(this, details, hardware, 12);
        UiKit.add(this, root, details, 16);
        UiKit.add(this, root, UiKit.text(this,
            "These are raw readings, before AirMouse calibration or filtering. Values update approximately five times per second on screen.",
            12, UiKit.MUTED, false), 16);
    }
    @Override protected void onResume() { super.onResume(); reader.start(); }
    @Override protected void onPause() { super.onPause(); reader.stop(); }
    @Override public void onAccelerometer(float[] v, long t) { System.arraycopy(v,0,acc,0,3); refresh(); }
    @Override public void onGyroscope(float[] v, long t, float dt) { System.arraycopy(v,0,gyro,0,3); refresh(); }
    @Override public void onMagnetometer(float[] v, long t) { System.arraycopy(v,0,mag,0,3); refresh(); }
    @Override public void onSensorStatus(String m) { }
    private void refresh() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastUiMs < 200) return;
        lastUiMs = now;
        String s = String.format(Locale.US,
            "ACC  %7.3f  %7.3f  %7.3f\n\nGYRO %7.3f  %7.3f  %7.3f\n\nMAG  %7.3f  %7.3f  %7.3f",
            acc[0],acc[1],acc[2],gyro[0],gyro[1],gyro[2],mag[0],mag[1],mag[2]);
        runOnUiThread(() -> samples.setText(s));
    }
}
