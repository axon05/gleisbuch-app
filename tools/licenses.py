#!/usr/bin/env python3
"""Turns the library list of the release build into the files the app and the website show.

  ./gradlew :app:exportLibraryDefinitionsRelease && python3 tools/licenses.py

Run it after every dependency change. Stops if a library has no licence or no licence text.
"""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).parent.parent
SOURCE = ROOT / "app/build/generated/aboutLibraries/aboutlibraries.json"
TARGET = ROOT / "app/src/main/assets/licenses"
# BSD and MIT texts name their authors, so these come from the projects themselves (tools/licenses).
OWN_TEXT = {
    "androidx.datastore:datastore-preferences-external-protobuf": "Protobuf.txt",
    "androidx.glance:glance-appwidget-external-protobuf": "Protobuf.txt",
    "org.slf4j:slf4j-api": "SLF4J.txt",
}

data = json.loads(SOURCE.read_text())
libraries = []
used = set()
for lib in data["libraries"]:
    if not lib["licenses"]:
        sys.exit(f"no licence: {lib['uniqueId']}")
    text = OWN_TEXT.get(lib["uniqueId"])
    if text:
        (TARGET / text).write_text((ROOT / "tools/licenses" / text).read_text())
    elif lib["licenses"] == ["Apache-2.0"]:
        text = "Apache-2.0.txt"
        used.add("Apache-2.0")
    else:
        sys.exit(f"add the licence text of {lib['uniqueId']} to tools/licenses and OWN_TEXT")
    names = " / ".join(data["licenses"][k]["name"] for k in lib["licenses"])
    libraries.append({"name": lib["uniqueId"], "version": lib["artifactVersion"], "license": names, "text": text})
for key in sorted(used):
    text = data["licenses"][key].get("content")
    if not text:
        sys.exit(f"no licence text: {key}")
    (TARGET / f"{key}.txt").write_text(text.strip() + "\n")
libraries.sort(key=lambda l: l["name"].lower())
(TARGET / "libraries.json").write_text(json.dumps(libraries, indent=1, ensure_ascii=False) + "\n")
print(f"{len(libraries)} libraries")
