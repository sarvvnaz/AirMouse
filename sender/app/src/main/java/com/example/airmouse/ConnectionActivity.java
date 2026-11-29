package com.example.airmouse;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;

/** Dedicated guided laptop discovery and connection screen. */
public final class ConnectionActivity extends Activity {
    private LaptopDiscovery discovery;
    private LinearLayout devicesList;
    private TextView state;
    private boolean scanning;
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        discovery = new LaptopDiscovery();
        LinearLayout root = UiKit.page(this);
        UiKit.header(this, root, "Connect laptop", "Wireless cursor control over local Wi-Fi.");

        LinearLayout instructions = UiKit.card(this);
        UiKit.add(this, instructions, UiKit.text(this, "BEFORE CONNECTING", 12, UiKit.MINT, true), 0);
        UiKit.add(this, instructions, UiKit.text(this, "1   Start AirMouse receiver on your laptop", 15, UiKit.TEXT, true), 14);
        UiKit.add(this, instructions, UiKit.text(this, "Open Terminal in the receiver folder and run:", 13, UiKit.MUTED, false), 5);
        TextView command = UiKit.text(this, "python3 receiver.py", 15, UiKit.MINT, true);
        command.setTypeface(android.graphics.Typeface.MONOSPACE);
        UiKit.add(this, instructions, command, 9);
        UiKit.add(this, instructions, UiKit.text(this, "2   Use the same private Wi-Fi on both devices", 15, UiKit.TEXT, true), 17);
        UiKit.add(this, instructions, UiKit.text(this, "Keep the receiver running while controlling the cursor.", 13, UiKit.MUTED, false), 6);
        UiKit.add(this, root, instructions, 20);

        UiKit.add(this, root, UiKit.text(this, "Available laptops", 19, UiKit.TEXT, true), 26);
        state = UiKit.text(this, "Looking for your laptop…", 13, UiKit.MUTED, false);
        UiKit.add(this, root, state, 8);
        devicesList = new LinearLayout(this); devicesList.setOrientation(LinearLayout.VERTICAL);
        UiKit.add(this, root, devicesList, 6);
        UiKit.add(this, root, UiKit.action(this, "Scan again", true, this::scan), 16);
        UiKit.add(this, root, UiKit.action(this, "Enter IP manually", false, this::manual), 10);
        UiKit.add(this, root, UiKit.text(this, "Can't find it? Allow UDP port 5000 through your laptop firewall. Guest Wi-Fi and VPNs may block device discovery.",
            12, UiKit.MUTED, false), 19);
        scan();
    }
    private void scan() {
        if (scanning) return;
        scanning = true;
        state.setText("Searching local Wi-Fi…");
        devicesList.removeAllViews();
        discovery.scan(devices -> {
            if (isFinishing() || isDestroyed()) return;
            scanning = false;
            if (devices.isEmpty()) {
                state.setText("No AirMouse receiver detected. Check the steps above and scan again.");
            } else {
                state.setText(devices.size() + (devices.size() == 1 ? " laptop found. Tap to connect." : " laptops found. Choose yours."));
                for (LaptopDiscovery.Device device : devices) addDevice(device);
            }
        });
    }
    private void addDevice(LaptopDiscovery.Device d) {
        LinearLayout row = UiKit.card(this);
        UiKit.add(this, row, UiKit.text(this, "▣  " + d.name + "   ›", 17, UiKit.TEXT, true), 0);
        UiKit.add(this, row, UiKit.text(this, d.address, 12, UiKit.MUTED, false), 5);
        row.setClickable(true); row.setFocusable(true);
        row.setOnClickListener(v -> verify(d.address, d.port));
        UiKit.add(this, devicesList, row, 10);
    }
    private void verify(String address, int port) {
        state.setText("Checking AirMouse receiver at " + address + "…");
        discovery.probe(address, port, ok -> {
            if (isFinishing() || isDestroyed()) return;
            if (!ok) {
                state.setText("The laptop didn't respond. Check receiver and firewall, then retry.");
                return;
            }
            getSharedPreferences("airmouse_ui", MODE_PRIVATE).edit()
                .putString("laptop_ip", address).putInt("laptop_port", port).apply();
            Intent result = new Intent().putExtra("laptop_ip", address).putExtra("laptop_port", port);
            setResult(RESULT_OK, result);
            finish();
        });
    }
    private void manual() {
        LinearLayout fields = new LinearLayout(this); fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(UiKit.dp(this, 22), 0, UiKit.dp(this, 22), 0);
        EditText ip = new EditText(this); ip.setHint("Laptop IP, e.g. 192.168.1.5");
        ip.setSingleLine(true); ip.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        ip.setText(getSharedPreferences("airmouse_ui", MODE_PRIVATE).getString("laptop_ip", ""));
        fields.addView(ip);
        EditText port = new EditText(this); port.setHint("Port"); port.setSingleLine(true);
        port.setInputType(InputType.TYPE_CLASS_NUMBER); port.setText("5000"); fields.addView(port);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Manual connection")
            .setView(fields).setNegativeButton("Cancel", null).setPositiveButton("Connect", null).create();
        dialog.setOnShowListener(v -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
            String address = ip.getText().toString().trim(); int p;
            try { p = Integer.parseInt(port.getText().toString().trim()); }
            catch (Exception e) { port.setError("Enter a port number"); return; }
            if (address.isEmpty()) { ip.setError("Enter the IP address"); return; }
            if (p < 1 || p > 65535) { port.setError("Port must be 1–65535"); return; }
            dialog.dismiss(); verify(address, p);
        }));
        dialog.show();
    }
    @Override protected void onDestroy() { if (discovery != null) discovery.close(); super.onDestroy(); }
}
