"""AirMouse laptop receiver + local-network discovery (UDP port 5000).

Use only on a trusted private Wi-Fi network: version 1 has no pairing/authentication.
Run: python3 receiver.py    (install pyautogui to enable pointer control)
"""
import json
import platform
import socket
from collections import deque

try:
    import pyautogui
except Exception as exc:
    pyautogui = None
    print("Mouse control unavailable:", exc)

# Avoid PyAutoGUI's sleep after each action. It blocks this same loop
# from receiving more movement packets and answering connection probes.
if pyautogui is not None:
    pyautogui.PAUSE = 0

HOST = "0.0.0.0"
PORT = 5000
VERSION = 1
# Deduplicate reliable click/scroll messages; bound memory growth.


def reply(sock, addr, payload):
    sock.sendto(json.dumps(payload).encode("utf-8"), addr)


def main(stop=None, status=None):
    processed = set()
    recent_keys = deque(maxlen=2048)
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
        sock.bind((HOST, PORT))
        if stop is not None:
            sock.settimeout(0.25)
        if status is not None:
            status("Ready to connect")
        print(f"AirMouse receiver ready on UDP {PORT}")
        print("Connect phone and laptop to the same private Wi-Fi network.")
        if pyautogui is None:
            print("Install pyautogui to enable mouse movement: python3 -m pip install pyautogui")
        else:
            print("On macOS: grant Terminal/Python Accessibility permission if prompted.")
        name = platform.node() or "Laptop"
        while stop is None or not stop.is_set():
            try:
                data, addr = sock.recvfrom(2048)
            except socket.timeout:
                continue
            try:
                msg = json.loads(data.decode("utf-8"))
                if not isinstance(msg, dict):
                    continue
                kind = msg.get("type")
                if kind == "airmouse_discover":
                    reply(sock, addr, {"type": "airmouse_here", "name": name, "port": PORT, "version": VERSION})
                elif kind == "airmouse_probe":
                    reply(sock, addr, {"type": "airmouse_ready", "version": VERSION})
                    if status is not None:
                        status("Phone reached the receiver")
                elif kind == "move":
                    if pyautogui is not None:
                        pyautogui.moveRel(float(msg.get("dx", 0)), float(msg.get("dy", 0)), duration=0)
                elif kind in ("click", "scroll"):
                    seq = int(msg.get("seq", -1))
                    if seq < 0:
                        continue
                    # Include sender address, which avoids cross-device sequence collisions.
                    key = (addr[0], addr[1], kind, seq)
                    if key not in processed:
                        if len(recent_keys) == recent_keys.maxlen:
                            processed.discard(recent_keys.popleft())
                        recent_keys.append(key)
                        processed.add(key)
                        if pyautogui is not None:
                            if kind == "click":
                                pyautogui.click()
                            else:
                                pyautogui.scroll(int(msg.get("amount", 0)))
                    reply(sock, addr, {"type": "ack", "seq": seq})
            except (ValueError, TypeError, UnicodeDecodeError, json.JSONDecodeError) as ex:
                print("Ignoring invalid packet:", ex)
            except Exception as ex:
                print("Mouse operation failed:", ex)
                if status is not None:
                    status(f"Input failed: {ex}")


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        print("\nAirMouse receiver stopped")
