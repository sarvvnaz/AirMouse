package com.example.airmouse;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Arrays;
import java.util.Locale;

/** Guided advanced sensor calibration, with the original averaging algorithms. */
public final class CalibrationActivity extends Activity implements SensorReader.Listener {
    private static final int GYRO_COUNT = 220, ACC_COUNT = 140, MAG_MIN_COUNT = 250;
    private static final float MAG_MIN_RANGE = 8f;
    private final CalibrationData calibration = new CalibrationData();
    private SensorReader sensors;
    private TextView status, gyroStatus, accelStatus, magStatus;
    private boolean collectingGyro, collectingAcc, collectingMag;
    private int gyroSamples, accSamples, magSamples, accAxis;
    private boolean accPositive;
    private final float[] gyroSum = new float[3], accSum = new float[3];
    private final float[] magMin = new float[3], magMax = new float[3];

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        calibration.load(this);
        sensors = new SensorReader(this, this);
        LinearLayout root = UiKit.page(this);
        UiKit.header(this, root, "Calibration", "Only calibrate when tracking feels unstable.");
        status = UiKit.text(this, "Ready. Keep your phone steady during each capture.", 13, UiKit.MINT, false);
        UiKit.add(this, root, status, 20);

        LinearLayout gyro = UiKit.card(this);
        UiKit.add(this, gyro, UiKit.text(this, "01   Gyroscope", 19, UiKit.TEXT, true), 0);
        UiKit.add(this, gyro, UiKit.text(this, "Place your phone flat on a table. Keep it completely still while we measure sensor bias.", 14, UiKit.MUTED, false), 9);
        gyroStatus = UiKit.text(this, "Not started", 12, UiKit.MUTED, false);
        UiKit.add(this, gyro, gyroStatus, 12);
        UiKit.add(this, gyro, UiKit.action(this, "Calibrate gyroscope", true, this::startGyro), 14);
        UiKit.add(this, root, gyro, 18);

        LinearLayout acc = UiKit.card(this);
        UiKit.add(this, acc, UiKit.text(this, "02   Accelerometer", 19, UiKit.TEXT, true), 0);
        UiKit.add(this, acc, UiKit.text(this, "Advanced · Capture all six orientations. Hold each side facing upward until capture finishes.", 14, UiKit.MUTED, false), 9);
        accelStatus = UiKit.text(this, "0 of 6 orientations captured", 12, UiKit.MINT, false);
        UiKit.add(this, acc, accelStatus, 12);
        String[] labels = {"Right edge up", "Left edge up", "Top edge up", "Bottom edge up", "Screen up", "Screen down"};
        int[] axes = {0, 0, 1, 1, 2, 2};
        boolean[] positives = {true, false, true, false, true, false};
        for (int i = 0; i < labels.length; i++) {
            final int axis = axes[i]; final boolean positive = positives[i];
            UiKit.add(this, acc, UiKit.action(this, labels[i] + "  ·  Capture", false,
                () -> startAcc(axis, positive)), 8);
        }
        UiKit.add(this, root, acc, 16);

        LinearLayout mag = UiKit.card(this);
        UiKit.add(this, mag, UiKit.text(this, "03   Magnetometer", 19, UiKit.TEXT, true), 0);
        UiKit.add(this, mag, UiKit.text(this,
            "Advanced · Move the phone in a large figure-eight, rotating through different directions. Tap Finish when done.",
            14, UiKit.MUTED, false), 9);
        magStatus = UiKit.text(this, "Not started", 12, UiKit.MUTED, false);
        UiKit.add(this, mag, magStatus, 12);
        UiKit.add(this, mag, UiKit.action(this, "Start / finish capture", false, this::toggleMag), 14);
        UiKit.add(this, root, mag, 16);
        UiKit.add(this, root, UiKit.action(this, "Reset calibration", false, this::confirmReset), 24);
        UiKit.add(this, root, UiKit.text(this, "The everyday Recenter action is on the main screen. Calibration values are saved automatically.", 12, UiKit.MUTED, false), 14);
        updateStatuses();
    }
    @Override protected void onResume() { super.onResume(); sensors.start(); }
    @Override protected void onPause() {
        super.onPause(); collectingGyro = collectingAcc = collectingMag = false; sensors.stop();
    }

    private void startGyro() {
        collectingAcc = collectingMag = false; collectingGyro = true;
        gyroSamples = 0; Arrays.fill(gyroSum, 0f);
        update("Keep the phone still. Measuring gyroscope bias…");
    }
    private void startAcc(int axis, boolean positive) {
        collectingGyro = collectingMag = false; collectingAcc = true;
        accAxis = axis; accPositive = positive; accSamples = 0;
        Arrays.fill(accSum, 0f);
        update("Hold this orientation steady until capture completes…");
    }
    private void toggleMag() {
        if (!collectingMag) {
            collectingAcc = collectingGyro = false; collectingMag = true; magSamples = 0;
            Arrays.fill(magMin, Float.POSITIVE_INFINITY); Arrays.fill(magMax, Float.NEGATIVE_INFINITY);
            update("Rotate the phone in a figure-eight, then tap Finish.");
        } else {
            collectingMag = false;
            boolean valid = magSamples >= MAG_MIN_COUNT;
            for (int i=0; i<3; i++)
                if (!Float.isFinite(magMax[i]-magMin[i]) || magMax[i]-magMin[i] < MAG_MIN_RANGE) valid = false;
            if (valid) {
                calibration.setMagCalibration(magMin, magMax);
                calibration.save(this);
                update("Magnetometer calibration saved.");
            } else update("Not enough coverage. Rotate through more angles and try again.");
            updateStatuses();
        }
    }
    private void confirmReset() {
        new AlertDialog.Builder(this).setTitle("Reset calibration?")
            .setMessage("Remove saved sensor corrections? You can recalibrate later.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Reset", (d,w) -> { calibration.reset(this); updateStatuses(); update("Calibration reset."); })
            .show();
    }
    private void update(String s) { runOnUiThread(() -> status.setText(s)); }
    private void updateStatuses() {
        gyroStatus.setText(calibration.gyroCalibrated ? "✓ Calibrated" : "Not calibrated");
        int captured = 0;
        for (int i=0;i<3;i++) for (int j=0;j<2;j++) if (calibration.accPoseSet[i][j]) captured++;
        accelStatus.setText(captured + " of 6 orientations captured");
        magStatus.setText(calibration.magCalibrated ? "✓ Calibrated" : "Not calibrated");
    }
    @Override public void onGyroscope(float[] values, long timestampNs, float dtSeconds) {
        if (!collectingGyro) return;
        for (int i=0;i<3;i++) gyroSum[i] += values[i];
        if (++gyroSamples >= GYRO_COUNT) {
            collectingGyro = false;
            float[] avg = new float[3];
            for(int i=0;i<3;i++) avg[i] = gyroSum[i] / gyroSamples;
            calibration.setGyroBiasFromAverage(avg); calibration.save(this);
            runOnUiThread(() -> { updateStatuses(); status.setText("Gyroscope calibrated. You're ready to recenter on Home."); });
        } else if (gyroSamples % 25 == 0) update("Gyroscope: " + gyroSamples + " / " + GYRO_COUNT + " samples");
    }
    @Override public void onAccelerometer(float[] values, long timestampNs) {
        if (!collectingAcc) return;
        for(int i=0;i<3;i++) accSum[i] += values[i];
        if (++accSamples >= ACC_COUNT) {
            collectingAcc = false;
            float avg = accSum[accAxis] / accSamples;
            int axis = accAxis; boolean positive = accPositive;
            calibration.setAccelerometerPose(axis, positive, avg);
            calibration.save(this);
            runOnUiThread(() -> { updateStatuses(); status.setText("Orientation captured. Select the next side."); });
        } else if (accSamples % 25 == 0) update("Orientation capture: " + accSamples + " / " + ACC_COUNT);
    }
    @Override public void onMagnetometer(float[] values, long timestampNs) {
        if (!collectingMag) return;
        magSamples++;
        for(int i=0;i<3;i++) { magMin[i]=Math.min(magMin[i],values[i]); magMax[i]=Math.max(magMax[i],values[i]); }
        if(magSamples % 50 == 0) update(String.format(Locale.US,"Magnetometer: %d samples · rotate in every direction", magSamples));
    }
    @Override public void onSensorStatus(String message) { }
}
