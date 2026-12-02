#!/usr/bin/env python3
"""Print AAR metadata (minCompileSdk / minAgpVersion) and the Compose BOM mapping."""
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


def latest_stable(path):
    return [v for v in versions(path) if stable(v)][-1]


def aar_meta(path, ver):
    art = path.split("/")[-1]
    url = f"{G}/{path}/{ver}/{art}-{ver}.aar"
    data = urllib.request.urlopen(url, timeout=60).read()
    z = zipfile.ZipFile(io.BytesIO(data))
    name = "META-INF/com/android/build/gradle/aar-metadata.properties"
    if name not in z.namelist():
        return "no aar-metadata"
    return z.read(name).decode().strip().replace("\n", " | ")


def main():
    paths = [
        "androidx/compose/material3/material3",
        "androidx/compose/ui/ui",
        "androidx/compose/foundation/foundation",
        "androidx/compose/runtime/runtime",
        "androidx/compose/animation/animation",
        "androidx/activity/activity-compose",
        "androidx/lifecycle/lifecycle-viewmodel-compose",
        "androidx/lifecycle/lifecycle-runtime-compose",
        "androidx/navigation/navigation-compose",
        "androidx/core/core-ktx",
        "androidx/compose/material/material-icons-extended",
    ]
    for p in paths:
        v = latest_stable(p)
        try:
            m = aar_meta(p, v)
        except Exception as e:  # noqa: BLE001
            m = f"FAILED {e}"
        print(f"### {p}  stable={v}")
        print(m)
        print()

    print("### material3 stable AAR metadata")
    for v in [v for v in versions("androidx/compose/material3/material3") if stable(v)][-8:]:
        try:
            m = aar_meta("androidx/compose/material3/material3", v)
        except Exception as e:  # noqa: BLE001
            m = f"FAILED {e}"
        print(f"- {v}: {m}")
    print()

    bv = latest_stable("androidx/compose/compose-bom")
    print(f"### compose-bom {bv} POM")
    pom = urllib.request.urlopen(
        f"{G}/androidx/compose/compose-bom/{bv}/compose-bom-{bv}.pom", timeout=30
    ).read().decode()
    for mm in re.finditer(r"<dependency>(.*?)</dependency>", pom, re.S):
        d = mm.group(1)
        a = re.search(r"<artifactId>([^<]+)</artifactId>", d)
        vv = re.search(r"<version>([^<]+)</version>", d)
        print(f"- {a.group(1)}: {vv.group(1)}")


if __name__ == "__main__":
    main()
