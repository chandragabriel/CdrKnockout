#!/usr/bin/env python3
"""Real dedicated Paper process tests, with no player connections or production data."""
import argparse
import hashlib
import json
import os
import queue
import re
import shutil
import subprocess
import threading
import time
from pathlib import Path

parser = argparse.ArgumentParser()
parser.add_argument("--paper", required=True, type=Path)
parser.add_argument("--plugin", required=True, type=Path)
parser.add_argument("--workdir", required=True, type=Path)
parser.add_argument("--accept-eula", action="store_true")
args = parser.parse_args()
if not args.accept_eula:
    parser.error("Explicit acceptance of https://www.minecraft.net/eula required")
paper, plugin = args.paper.resolve(), args.plugin.resolve()
root = args.workdir.resolve()
if root.exists():
    raise SystemExit("Refusing existing workdir; use a new disposable directory")
root.mkdir(parents=True)
evidence = root / "evidence"
evidence.mkdir()
server = root / "server"
server.mkdir()
data = server / "plugins" / "CdrKnockout"
(server / "plugins").mkdir()
shutil.copy2(plugin, server / "plugins" / plugin.name)
shutil.copy2(paper, server / "paper.jar")
(server / "eula.txt").write_text("eula=true\n")
(server / "server.properties").write_text(
    "server-ip=127.0.0.1\nserver-port=25577\nonline-mode=true\n"
    "enable-rcon=false\nenable-query=false\nview-distance=3\nsimulation-distance=3\n"
    "level-type=minecraft:flat\nspawn-protection=0\nmax-players=2\n"
    "generate-structures=false\nallow-nether=false\n"
)

def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

result = {
    "paper_sha256": digest(paper), "plugin_sha256": digest(plugin),
    "java": subprocess.check_output(["java", "-version"], stderr=subprocess.STDOUT, text=True),
    "scope": "isolated real Paper without connected players",
    "cases": {}, "stable_release": "HOLD",
    "player_gameplay": "NOT_RUN", "third_party_plugins": "NOT_RUN",
    "process_kill_during_transfer": "NOT_RUN", "load_benchmark": "NOT_RUN",
}
ANSI = re.compile(r"\x1b\[[0-?]*[ -/]*[@-~]")
VERSION = "1.1.0-RC6"

class PaperProcess:
    def __init__(self, label):
        self.lines = queue.Queue()
        self.all_lines = []
        self.log = evidence / (label + ".log")
        self.process = subprocess.Popen(
            ["java", "-Xms512M", "-Xmx2G", "-Dterminal.jline=false",
             "-Dterminal.ansi=false", "-jar", "paper.jar", "--nogui"],
            cwd=server, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace", bufsize=1)
        self.reader = threading.Thread(target=self._read, daemon=True)
        self.reader.start()

    def _read(self):
        with self.log.open("w", encoding="utf-8") as out:
            for raw in self.process.stdout:
                line = ANSI.sub("", raw)
                out.write(line)
                out.flush()
                self.all_lines.append(line)
                self.lines.put(line)

    def wait(self, expected, timeout=90):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            try:
                line = self.lines.get(timeout=1)
                if expected in line:
                    return
            except queue.Empty:
                if self.process.poll() is not None:
                    raise RuntimeError(f"Paper exited while waiting for {expected}")
        raise TimeoutError(f"Missing {expected}; inspect {self.log.name}")

    def command(self, command, expected):
        self.process.stdin.write(command + "\n")
        self.process.stdin.flush()
        self.wait(expected)

    def start(self, enabled=True):
        self.wait("Done (", 360)
        if enabled:
            assert any(f"CdrKnockout v{VERSION} enabled." in line for line in self.all_lines), "Plugin did not enable"

    def stop(self):
        if self.process.poll() is None:
            self.process.stdin.write("stop\n")
            self.process.stdin.flush()
            try:
                self.process.wait(timeout=90)
            except subprocess.TimeoutExpired:
                self.process.kill()
                self.process.wait()
                raise RuntimeError("Paper did not stop cleanly")
        self.reader.join(timeout=10)
        if self.process.returncode != 0:
            raise RuntimeError(f"Paper exit code {self.process.returncode}")

    def cleanup(self):
        if self.process.poll() is None:
            self.process.kill()
            self.process.wait()
        self.reader.join(timeout=10)

active = None
case = "BOOT"
def mark(name):
    result["cases"][name] = "PASS"
    print(name + " PASS", flush=True)

try:
    active = PaperProcess("01-clean-start")
    active.start()
    assert (data / "LICENSE.txt").is_file()
    config = data / "config.yml"
    messages = data / "messages.yml"
    assert config.is_file() and messages.is_file()
    license_hash = digest(data / "LICENSE.txt")
    active.command("cdrko doctor", "Loot recovery journal: CLEAR")
    mark(case)

    case = "CONFIG_MIGRATION_RELOAD"
    old = config.read_text()
    missing, count = re.subn(r"(?m)^  protect-custom-items: true\s*\n", "", old)
    assert count == 1, "Expected bundled config flag"
    missing, count = re.subn(r"(?m)^  search-duration-seconds: 3(?:\.0)?\s*$",
                             "  search-duration-seconds: 4.25", missing)
    assert count == 1, "Expected default search duration"
    missing, count = re.subn(r"(?m)^    gateway-worlds:[ \t]*(?:\[worldrp\]|\n[ ]+- worldrp)[ \t]*$", "    gateway-worlds: [worldrp, arena_rp]", missing)
    assert count == 1
    missing, count = re.subn(r"(?m)^    excluded:[ \t]*(?:\[lobby\]|\n[ ]+- lobby)[ \t]*$", "    excluded: [lobby, hub_rc6]", missing)
    assert count == 1
    config.write_text(missing)
    active.command("cdrko reload", "Config dan messages berhasil direload.")
    assert re.search(r"(?m)^  protect-custom-items: true\s*$", config.read_text())
    assert re.search(r"(?m)^  search-duration-seconds: 4\.25\s*$", config.read_text())
    assert "hub_rc6" in config.read_text() and "arena_rp" in config.read_text()
    assert any(p.read_text() == missing for p in (data / "config-backups").glob("*/config.yml"))
    mark(case)

    case = "INVALID_CONFIG_REJECT"
    good = config.read_bytes()
    broken = good + b"\ninvalid-smoke: [unclosed\n"
    config.write_bytes(broken)
    active.command("cdrko reload", "Sinkronisasi konfigurasi gagal.")
    assert config.read_bytes() == broken
    config.write_bytes(good)
    active.command("cdrko reload", "Config dan messages berhasil direload.")
    mark(case)

    case = "CLEAN_RESTART"
    active.stop()
    active = PaperProcess("02-restart")
    active.start()
    active.command("cdrko doctor", "Loot recovery journal: CLEAR")
    assert digest(data / "LICENSE.txt") == license_hash
    assert config.read_bytes() == good
    active.stop()
    mark(case)

    case = "PENDING_JOURNAL_RESTART"
    journal = data / "loot-recovery" / "pending.properties"
    journal.parent.mkdir(exist_ok=True)
    # Deliberate synthetic evidence, no real inventory was mutated.
    journal.write_text("id=smoke-fixture-no-player-data\n")
    journal_bytes = journal.read_bytes()
    active = PaperProcess("03-pending-journal")
    active.start()
    active.command("cdrko doctor", "Loot recovery journal: PENDING_REVIEW")
    assert any("LOOT_RECOVERY PENDING_REVIEW" in l for l in active.all_lines)
    assert journal.read_bytes() == journal_bytes
    active.stop()
    assert journal.read_bytes() == journal_bytes
    journal.rename(evidence / "synthetic-pending.properties")
    mark(case)

    case = "MALFORMED_KO_STORAGE"
    storage = data / "knockouts.yml"
    storage.write_text("sessions: [unclosed\n")
    corrupt = storage.read_bytes()
    active = PaperProcess("04-malformed-ko")
    active.start(enabled=False)
    assert any("Invalid knockouts.yml; original retained" in l for l in active.all_lines)
    assert not any(f"CdrKnockout v{VERSION} enabled." in l for l in active.all_lines)
    active.stop()
    assert storage.read_bytes() == corrupt
    mark(case)
    result["runtime_smoke"] = "PASS"
except Exception as exc:
    result["cases"][case] = "FAIL"
    result["runtime_smoke"] = "FAIL"
    result["error"] = repr(exc)
    raise
finally:
    if active:
        active.cleanup()
    (evidence / "runtime-smoke.json").write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(result, indent=2), flush=True)
