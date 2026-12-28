#!/usr/bin/env python3
"""Validate real Surefire XML and distinguish CI from live qualification."""
import json
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

required = {
    "MenuSettingsTest": 9,
    "MedicalServiceTest": 16,
    "VanillaHudTest": 4,
    "KnockoutIntegrationTest": 14,
    "RecoveryPolicyTest": 6,
    "ConfigSyncTest": 7,
    "InteractionLocksTest": 1,
    "LootAllocationTest": 5,
    "LootRecoveryJournalTest": 4,
    "LootTransactionTest": 9,
    "KnockoutSessionTest": 6,
}
reports = Path(sys.argv[1])
output = Path(sys.argv[2])
counts = {}
failed = []
for path in sorted(reports.glob("TEST-*.xml")):
    root = ET.parse(path).getroot()
    name = root.attrib["name"].split(".")[-1]
    cases = root.findall("testcase")
    counts[name] = counts.get(name, 0) + len(cases)
    for case in cases:
        if any(case.find(tag) is not None for tag in ("failure", "error", "skipped")):
            failed.append(name + "." + case.attrib.get("name", "?"))
for suite, minimum in required.items():
    if counts.get(suite, 0) < minimum:
        failed.append(f"{suite}: expected >= {minimum}, got {counts.get(suite, 0)}")
record = {
    "ci_regression": "FAIL" if failed else "PASS",
    "test_cases": sum(counts.values()),
    "suites": counts,
    "issues": failed,
    "live_paper": "NOT_RUN",
    "live_protection_plugins": "NOT_RUN",
    "live_process_kill": "NOT_RUN",
    "live_load_benchmark": "NOT_RUN",
    "stable_release": "HOLD",
}
output.parent.mkdir(parents=True, exist_ok=True)
output.write_text(json.dumps(record, indent=2) + "\n", encoding="utf-8")
print(json.dumps(record, indent=2))
sys.exit(1 if failed else 0)
