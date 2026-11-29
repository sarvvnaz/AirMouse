"""Double-click desktop interface for the AirMouse receiver."""
import platform
import threading
import tkinter as tk
from queue import Empty, Queue
from tkinter import ttk

import receiver


def main():
    window = tk.Tk()
    window.title("AirMouse Receiver")
    window.resizable(False, False)
    panel = ttk.Frame(window, padding=20)
    panel.grid()
    status = tk.StringVar(value="Starting…")
    ttk.Label(panel, text=platform.node() or "Laptop").pack(anchor="w")
    ttk.Label(panel, textvariable=status, wraplength=350).pack(anchor="w", pady=(8, 0))
    ttk.Label(
        panel, text="On your phone, open AirMouse and tap Find laptop.",
        wraplength=350,
    ).pack(anchor="w", pady=(8, 0))
    if platform.system() == "Darwin":
        ttk.Label(
            panel, text="Allow AirMouse Receiver in Privacy & Security → Accessibility.",
            wraplength=350,
        ).pack(anchor="w", pady=(8, 0))

    stop = threading.Event()
    messages = Queue()

    def receive():
        if receiver.pyautogui is None:
            messages.put("Mouse control unavailable. Restart the app after checking desktop permissions.")
            return
        try:
            receiver.main(stop=stop, status=messages.put)
        except OSError as exc:
            messages.put(f"Receiver stopped on UDP port {receiver.PORT}: {exc}")

    def refresh():
        try:
            while True:
                status.set(messages.get_nowait())
        except Empty:
            pass
        window.after(100, refresh)

    def close():
        stop.set()
        window.destroy()

    ttk.Button(panel, text="Stop and close", command=close).pack(anchor="e", pady=(14, 0))
    window.protocol("WM_DELETE_WINDOW", close)
    worker = threading.Thread(target=receive)
    worker.start()
    window.after(100, refresh)
    window.mainloop()
    stop.set()
    worker.join()


if __name__ == "__main__":
    main()
