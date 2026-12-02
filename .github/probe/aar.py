#!/usr/bin/env python3
"""Print AAR metadata (minCompileSdk / minAgpVersion), BOM mappings, wrapper hashes."""
import hashlib
import io
import re
import urllib.request
import zipfile

G = "https://dl.google.com/dl/android/maven2"


def stable(v):
    return not any(x in v for x in ("-alpha", "-beta", "-rc", "-dev", "-M", "-SNAPSHOT"))


def versions(path):
    raw = urllib.request.urlopen(f"{G}/{path}/maven-metadata.xml", timeout=30).read().decode()
    return re.findall(r"<version>([^<]+)</version>", raw)


def aar_meta(path, ver):
    art = path.split("/")[-1]
    url = f"{G}/{path}/{ver}/{art}-{ver}.aar"
    data = urllib.request.urlopen(url, timeout=60).read()
    z = zipfile.ZipFile(io.BytesIO(data))
    name = "META-INF/com/android/build/gradle/aar-metadata.properties"
    if name not in z.namelist():
        return "no aar-metadata"
    return z.read(name).decode().strip().replace("\n", " | ")


def aar_versions():
    print("### AAR metadata for candidate versions")
    cands = [
        ("androidx/compose/material3/material3-android", ["1.4.0", "1.5.0"]),
        ("androidx/compose/ui/ui-android", ["1.9.0", "1.9.1", "1.10.0", "1.11.0"]),
        ("androidx/compose/foundation/foundation-android", ["1.9.0", "1.10.0"]),
        ("androidx/compose/runtime/runtime-android", ["1.9.0", "1.10.0"]),
        ("androidx/compose/animation/animation-android", ["1.9.0", "1.10.0"]),
        ("androidx/activity/activity-compose", ["1.10.1", "1.11.0", "1.12.0"]),
        ("androidx/lifecycle/lifecycle-viewmodel-compose-android", ["2.9.4", "2.10.0", "2.11.1"]),
        ("androidx/lifecycle/lifecycle-runtime-compose-android", ["2.9.4", "2.10.0", "2.11.1"]),
        ("androidx/navigation/navigation-compose-android", ["2.9.8", "2.10.2"]),
        ("androidx/core/core-ktx", ["1.15.0", "1.16.0", "1.17.0", "1.18.0"]),
        ("androidx/compose/material/material-icons-extended-android", ["1.7.8"]),
        ("androidx/annotation/annotation", ["1.9.1", "1.10.0"]),
    ]
    for p, vs in cands:
        for v in vs:
            try:
                m = aar_meta(p, v)
            except Exception as e:  # noqa: BLE001
                m = f"FAILED {e}"
            print(f"- {p}:{v} -> {m}")
    print()


def bom_mappings():
    print("### Compose BOM mappings (material3 / ui / foundation / runtime / animation)")
    keep = ("material3", "material3-window-size-class", "material3-adaptive-navigation-suite",
            "ui", "foundation", "runtime", "animation", "material-icons-extended")
    for bv in [v for v in versions("androidx/compose/compose-bom") if stable(v)][-16:]:
        pom = urllib.request.urlopen(
            f"{G}/androidx/compose/compose-bom/{bv}/compose-bom-{bv}.pom", timeout=30
        ).read().decode()
        got = {}
        for mm in re.finditer(r"<dependency>(.*?)</dependency>", pom, re.S):
            d = mm.group(1)
            a = re.search(r"<artifactId>([^<]+)</artifactId>", d).group(1)
            vv = re.search(r"<version>([^<]+)</version>", d)
            if a in keep and vv:
                got[a] = vv.group(1)
        print(f"- {bv}: {got}")
    print()


def wrapper_hashes():
    print("### Gradle distribution SHA-256")
    for v in ("8.14.8", "8.14.3", "8.13"):
        url = f"https://services.gradle.org/distributions/gradle-{v}-bin.zip"
        try:
            h = hashlib.sha256()
            with urllib.request.urlopen(url, timeout=300) as r:
                while True:
                    b = r.read(1 << 20)
                    if not b:
                        break
                    h.update(b)
            print(f"- {v}: {h.hexdigest()}")
        except Exception as e:  # noqa: BLE001
            print(f"- {v}: FAILED {e}")
    print()


def agp_gradle_requirement():
    print("### AGP -> minimum Gradle (strings in plugin jar)")
    for v in ("8.13.2", "8.13.1", "8.13.0", "8.12.3", "8.12.0", "8.11.1", "8.10.1"):
        url = f"{G}/com/android/tools/build/gradle/{v}/gradle-{v}.jar"
        try:
            data = urllib.request.urlopen(url, timeout=120).read()
        except Exception as e:  # noqa: BLE001
            print(f"- {v}: FAILED {e}")
            continue
        z = zipfile.ZipFile(io.BytesIO(data))
        hits = []
        for n in z.namelist():
            if not n.endswith(".class"):
                continue
            raw = z.read(n)
            if b"Minimum supported Gradle version" in raw:
                strs = re.findall(rb"[\x20-\x7e]{3,}", raw)
                vers = [s.decode() for s in strs if re.fullmatch(rb"[0-9]+\.[0-9]+(\.[0-9]+)?", s)]
                hits.append((n, sorted(set(vers))))
        print(f"- {v}: {hits[:6]}")
    print()


def main():
    aar_versions()
    bom_mappings()
    wrapper_hashes()
    agp_gradle_requirement()


if __name__ == "__main__":
    main()
