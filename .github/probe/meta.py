#!/usr/bin/env python3
"""Print released versions of the Maven artifacts the Android app depends on."""
import re
import urllib.request
import xml.etree.ElementTree as ET

REPOS = {
    "google": "https://dl.google.com/dl/android/maven2",
    "central": "https://repo1.maven.org/maven2",
}
COORDS = [
    ("google", "com/android/tools/build/gradle", "AGP", 45),
    ("google", "androidx/compose/material3/material3", "material3", 45),
    ("google", "androidx/compose/compose-bom", "compose-bom", 30),
    ("google", "androidx/compose/ui/ui", "compose-ui", 25),
    ("google", "androidx/activity/activity-compose", "activity-compose", 25),
    ("google", "androidx/lifecycle/lifecycle-viewmodel-compose", "lifecycle-viewmodel-compose", 25),
    ("google", "androidx/lifecycle/lifecycle-runtime-compose", "lifecycle-runtime-compose", 25),
    ("google", "androidx/navigation/navigation-compose", "navigation-compose", 25),
    ("google", "androidx/core/core-ktx", "core-ktx", 25),
    ("google", "androidx/compose/material/material-icons-extended", "material-icons-extended", 25),
    ("google", "androidx/annotation/annotation", "annotation", 15),
    ("google", "androidx/graphics/graphics-shapes", "graphics-shapes", 15),
    ("central", "org/jetbrains/kotlin/kotlin-gradle-plugin", "kotlin", 45),
    ("central", "org/jetbrains/kotlinx/kotlinx-coroutines-android", "coroutines-android", 25),
    ("central", "org/jetbrains/kotlinx/kotlinx-coroutines-core", "coroutines-core", 25),
]


def stable(v):
    return not any(x in v for x in ("-alpha", "-beta", "-rc", "-dev", "-M", "-SNAPSHOT"))


def main():
    for repo, path, label, n in COORDS:
        url = f"{REPOS[repo]}/{path}/maven-metadata.xml"
        print(f"### {label}  ({path})")
        try:
            raw = urllib.request.urlopen(url, timeout=30).read()
        except Exception as e:  # noqa: BLE001
            print(f"FAILED: {e}")
            continue
        root = ET.fromstring(raw)
        vers = [v.text for v in root.iter("version")]
        latest = root.findtext("latest") or ""
        release = root.findtext("release") or ""
        st = [v for v in vers if stable(v)]
        print(f"- latest={latest} release={release} count={len(vers)}")
        print(f"- last stable: {st[-8:]}")
        print(f"- tail: {vers[-n:]}")
        if label == "AGP":
            for major in ("8.", "9."):
                line = [v for v in st if v.startswith(major)]
                print(f"- stable {major}x ({len(line)}): {line[-14:]}")
        if label == "kotlin":
            for major in ("2.2.", "2.3.", "2.4."):
                line = [v for v in vers if v.startswith(major) and stable(v)]
                print(f"- stable {major}x: {line[-8:]}")
        print()


if __name__ == "__main__":
    main()
