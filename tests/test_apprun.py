"""The AppImage entry script must hand `pair` to the CLI like the other control commands (it once started a second app)."""
import os
import shutil
import stat
import subprocess
from pathlib import Path

APPRUN = Path(__file__).resolve().parent.parent / "packaging" / "AppRun"


def run_apprun(tmp_path, *args):
    shutil.copy(APPRUN, tmp_path / "AppRun")
    py = tmp_path / "usr" / "python" / "bin" / "python3"
    py.parent.mkdir(parents=True, exist_ok=True)
    py.write_text('#!/bin/sh\necho "$@"\n')              # stand-in interpreter: print its arguments
    py.chmod(py.stat().st_mode | stat.S_IEXEC)
    out = subprocess.run(["sh", str(tmp_path / "AppRun"), *args], capture_output=True, text=True, timeout=10,
                         env={**os.environ, "HOME": str(tmp_path)})
    return out.stdout.strip()


def test_control_commands_including_pair_go_straight_to_the_cli(tmp_path):
    for cmd in ("toggle", "start", "stop", "status", "pair"):
        assert run_apprun(tmp_path, cmd) == f"-m lmt {cmd}", cmd


def test_other_arguments_start_the_app_with_the_window(tmp_path):
    assert run_apprun(tmp_path, "--lan") == "-m lmt --overlay --lan"
