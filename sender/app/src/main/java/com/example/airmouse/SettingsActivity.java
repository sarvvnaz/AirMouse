package com.example.airmouse;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Minimal settings hub; no technical controls on the main dashboard. */
public final class SettingsActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = UiKit.page(this);
        UiKit.header(this, root, "Settings", "Tune the experience only when you need to.");
        addEntry(root, "Sensor calibration", "Correct sensor bias and drift", () ->
            startActivity(new Intent(this, CalibrationActivity.class)));
        addEntry(root, "Motion preferences", "Invert directions and change fusion mode", this::motionSettings);
        addEntry(root, "Live diagnostics", "Check sensor measurements and availability", () ->
            startActivity(new Intent(this, DiagnosticsActivity.class)));
        addEntry(root, "How to connect", "Laptop setup and troubleshooting", this::help);
        UiKit.add(this, root, UiKit.text(this,
            "AirMouse uses your phone's motion sensors and local Wi-Fi. Connection and recenter controls are on the Home screen.",
            13, UiKit.MUTED, false), 25);
    }
    private void addEntry(LinearLayout root, String title, String detail, Runnable click) {
        LinearLayout card = UiKit.card(this);
        UiKit.add(this, card, UiKit.text(this, title + "   ›", 17, UiKit.TEXT, true), 0);
        UiKit.add(this, card, UiKit.text(this, detail, 13, UiKit.MUTED, false), 6);
        card.setClickable(true); card.setFocusable(true);
        card.setOnClickListener(v -> click.run());
        UiKit.add(this, root, card, 14);
    }
    private void help() {
        new AlertDialog.Builder(this).setTitle("Connect AirMouse")
            .setMessage("1. Run receiver.py on your laptop.\n\n" +
                "2. Connect your phone and laptop to the same private Wi-Fi.\n\n" +
                "3. Open AirMouse and tap Find on the laptop card.\n\n" +
                "If no laptop appears, check your laptop firewall or choose Manual IP on the discovery screen.\n\n" +
                "Note: This prototype does not authenticate devices. Use it only on a trusted local network.")
            .setPositiveButton("Got it", null).show();
    }
    private void motionSettings() {
        // Settings affect the live controller in MainActivity via shared preferences.
        android.content.SharedPreferences prefs = getSharedPreferences("airmouse_motion", MODE_PRIVATE);
        LinearLayout content = new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(UiKit.dp(this, 20), 0, UiKit.dp(this, 20), 0);
        String[] keys = {"invertX", "invertY", "invertClick", "invertScroll", "fusion"};
        String[] labels = {"Invert horizontal direction", "Invert vertical direction", "Invert click gesture", "Invert scroll direction", "Use complementary sensor fusion"};
        boolean[] defaults = {false, true, false, false, true};
        CheckBox[] checks = new CheckBox[keys.length];
        for (int i = 0; i < keys.length; i++) {
            CheckBox box = new CheckBox(this); box.setText(labels[i]);
            box.setTextColor(UiKit.TEXT); box.setTextSize(14);
            box.setChecked(prefs.getBoolean(keys[i], defaults[i]));
            content.addView(box); checks[i] = box;
        }
        new AlertDialog.Builder(this).setTitle("Motion preferences").setView(content)
            .setNegativeButton("Cancel", null).setPositiveButton("Save", (d, w) -> {
                android.content.SharedPreferences.Editor editor = prefs.edit();
                for (int i = 0; i < keys.length; i++) editor.putBoolean(keys[i], checks[i].isChecked());
                editor.apply();
            }).show();
    }
}
