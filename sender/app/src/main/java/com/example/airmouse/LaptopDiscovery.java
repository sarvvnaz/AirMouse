package com.example.airmouse;

import android.os.Handler;
import android.os.Looper;
import org.json.JSONObject;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Local Wi-Fi UDP discovery; not a secure authentication protocol. */
public final class LaptopDiscovery {
    public interface DevicesCallback { void done(List<Device> devices); }
    public interface ProbeCallback { void done(boolean reachable); }
    public static final class Device {
        public final String name, address;
        public final int port;
        public Device(String name, String address, int port) {
            this.name = name; this.address = address; this.port = port;
        }
    }
    private static final int PORT = 5000;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    public void scan(DevicesCallback callback) {
        executor.execute(() -> {
            LinkedHashMap<String, Device> found = new LinkedHashMap<>();
            try (DatagramSocket socket = new DatagramSocket(null)) {
                socket.setReuseAddress(true);
                socket.bind(new InetSocketAddress(0));
                socket.setBroadcast(true);
                socket.setSoTimeout(250);
                byte[] request = "{\"type\":\"airmouse_discover\",\"version\":1}".getBytes(StandardCharsets.UTF_8);
                // Sending to every Wi-Fi broadcast is not guaranteed on guest/AP-isolated networks.
                send(socket, request, InetAddress.getByName("255.255.255.255"), PORT);
                long deadline = android.os.SystemClock.elapsedRealtime() + 1700L;
                while (android.os.SystemClock.elapsedRealtime() < deadline) {
                    try {
                        byte[] buf = new byte[1024];
                        DatagramPacket response = new DatagramPacket(buf, buf.length);
                        socket.receive(response);
                        JSONObject data = new JSONObject(new String(response.getData(), response.getOffset(), response.getLength(), StandardCharsets.UTF_8));
                        if (!"airmouse_here".equals(data.optString("type"))) continue;
                        if (data.optInt("version", -1) != 1) continue;
                        int port = data.optInt("port", PORT);
                        if (port < 1 || port > 65535) continue;
                        String ip = response.getAddress().getHostAddress();
                        String name = data.optString("name", "Laptop");
                        found.put(ip + ":" + port, new Device(name, ip, port));
                    } catch (SocketTimeoutException ignored) { }
                }
            } catch (Exception ignored) { }
            List<Device> result = new ArrayList<>(found.values());
            main.post(() -> callback.done(result));
        });
    }

    public void probe(String ip, int port, ProbeCallback callback) {
        executor.execute(() -> {
            boolean ok = false;
            try (DatagramSocket socket = new DatagramSocket()) {
                socket.setSoTimeout(800);
                byte[] req = "{\"type\":\"airmouse_probe\",\"version\":1}".getBytes(StandardCharsets.UTF_8);
                InetAddress addr = InetAddress.getByName(ip);
                send(socket, req, addr, port);
                byte[] buf = new byte[1024];
                DatagramPacket response = new DatagramPacket(buf, buf.length);
                socket.receive(response);
                if (response.getAddress().equals(addr)) {
                    JSONObject data = new JSONObject(new String(response.getData(), response.getOffset(), response.getLength(), StandardCharsets.UTF_8));
                    ok = "airmouse_ready".equals(data.optString("type")) && data.optInt("version", -1) == 1;
                }
            } catch (Exception ignored) { }
            boolean result = ok;
            main.post(() -> callback.done(result));
        });
    }
    private static void send(DatagramSocket socket, byte[] bytes, InetAddress address, int port) throws Exception {
        socket.send(new DatagramPacket(bytes, bytes.length, address, port));
    }
    public void close() { executor.shutdownNow(); }
}
