"""Compatibility entry point for the AirMouse laptop receiver."""
from pathlib import Path
from runpy import run_path


if __name__ == "__main__":
    receiver = Path(__file__).resolve().parents[2] / "receiver" / "receiver.py"
    run_path(str(receiver), run_name="__main__")
