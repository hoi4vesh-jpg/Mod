#!/usr/bin/env python3
"""Verify the installable remapped JAR, not just the build exit code."""
import json
import re
import sys
import zipfile
from pathlib import Path

root = Path(__file__).resolve().parents[1]
version = re.search(r"(?m)^version\s*=\s*'([^']+)'", (root / "build.gradle").read_text()).group(1)
jar = Path(sys.argv[1]) if len(sys.argv) > 1 else root / "build/libs" / f"craft-assistant-mc1.20-{version}.jar"
assert jar.name == f"craft-assistant-mc1.20-{version}.jar", f"Unexpected jar name: {jar.name}"
with zipfile.ZipFile(jar) as archive:
    assert archive.testzip() is None, "Corrupt JAR"
    metadata = json.loads(archive.read("fabric.mod.json"))
    assert metadata["id"] == "craft_assistant"
    assert metadata["version"] == version
    assert metadata["environment"] == "client"
    assert metadata["depends"]["minecraft"] == "1.20"
    assert metadata["depends"]["java"] == ">=17"
    entrypoint = metadata["entrypoints"]["client"][0].replace(".", "/") + ".class"
    assert entrypoint in archive.namelist(), "Missing compiled client entrypoint"
    assert "com/example/craftassistant/automation/CraftAutomation.class" in archive.namelist()
    assert "com/example/craftassistant/diagnostics/DiagnosticTrace.class" in archive.namelist()
    assert not any(n.startswith(("org/junit/", "org/jacoco/", "org/spotbugs/")) for n in archive.namelist()), "Test tooling packaged into mod"
print(f"Verified installable JAR: {jar.name} ({jar.stat().st_size} bytes)")
