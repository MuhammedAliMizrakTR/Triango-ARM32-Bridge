#!/usr/bin/env python3
"""Print top-level declarations of the Material3 files the app builds on.

Usage: api.py [latest|prev|prev2 ...]   (default: latest)
"""
import io
import os
import re
import sys
import urllib.request
import zipfile

G = "https://dl.google.com/dl/android/maven2/androidx/compose/material3/material3"

TARGETS = {
    "MaterialTheme.kt", "MaterialShapes.kt", "Shapes.kt", "Typography.kt", "MotionScheme.kt",
    "LoadingIndicator.kt", "ButtonGroup.kt", "FloatingToolbar.kt", "Buttons.kt",
    "ProgressIndicators.kt", "PullToRefresh.kt", "NavigationBar.kt", "SegmentedButton.kt",
    "Switch.kt", "Slider.kt", "Cards.kt", "ListItem.kt", "ModalBottomSheet.kt", "Snackbar.kt",
    "AppBar.kt", "FloatingActionButton.kt", "IconButton.kt", "Chips.kt", "Dialog.kt",
    "Tooltip.kt", "Tabs.kt", "Badge.kt", "Surface.kt", "Scaffold.kt", "SearchBar.kt",
    "Menus.kt", "Divider.kt", "Checkbox.kt", "RadioButton.kt", "Icon.kt", "Text.kt",
    "SplitButton.kt", "BottomAppBar.kt", "TopAppBar.kt", "ColorScheme.kt", "Theme.kt",
    "Expressive.kt", "Shape.kt", "Motion.kt", "Button.kt", "ProgressIndicator.kt",
    "MaterialExpressiveTheme.kt", "ShapeTokens.kt", "TypographyTokens.kt", "ColorTokens.kt",
    "Common.kt", "Util.kt", "BottomSheet.kt", "SheetState.kt", "SnackbarHost.kt",
}

START = re.compile(
    r"^(fun |class |object |val |var |interface |enum class |sealed |typealias |data class "
    r"|annotation class |abstract class |open class |value class |expect |actual )"
)


def stable(v):
    return not any(x in v for x in ("-alpha", "-beta", "-rc", "-dev", "-M", "-SNAPSHOT"))


def all_versions():
    raw = urllib.request.urlopen(f"{G}/maven-metadata.xml", timeout=30).read().decode()
    return [v for v in re.findall(r"<version>([^<]+)</version>", raw) if stable(v)]


def choose(vers, want):
    chosen = []
    if "latest" in want:
        chosen.append(vers[-1])
    lines = []
    for v in reversed(vers):
        minor = ".".join(v.split(".")[:2])
        if minor not in lines:
            lines.append(minor)
    for key in want:
        if key.startswith("prev"):
            idx = int(key[4:] or "1")
            if idx < len(lines):
                cand = [v for v in vers if ".".join(v.split(".")[:2]) == lines[idx]]
                chosen.append(cand[-1])
    return chosen


def declarations(src):
    out = []
    i = 0
    while i < len(src):
        line = src[i]
        if line and not line[0].isspace() and START.match(line):
            if re.match(r"^(internal|private) ", line):
                i += 1
                continue
            ann = []
            j = i - 1
            while j >= 0 and src[j].startswith("@"):
                ann.insert(0, src[j])
                j -= 1
            block = list(ann)
            depth = 0
            k = i
            while k < len(src) and len(block) - len(ann) < 14:
                block.append(src[k])
                depth += src[k].count("(") - src[k].count(")")
                s = src[k].rstrip()
                if depth <= 0 and (
                    s.endswith("{") or s.endswith("=") or s.endswith(")")
                    or s.endswith(":") or s.endswith(",")
                ):
                    break
                k += 1
            out.append("\n".join(block))
            i = k + 1
            continue
        i += 1
    return out


def main():
    want = sys.argv[1:] or ["latest"]
    vers = all_versions()
    for ver in choose(vers, want):
        url = f"{G}/{ver}/material3-{ver}-sources.jar"
        print(f"## material3 {ver} — API declarations")
        try:
            data = urllib.request.urlopen(url, timeout=120).read()
        except Exception as e:  # noqa: BLE001
            print(f"FAILED {e}")
            continue
        z = zipfile.ZipFile(io.BytesIO(data))
        names = sorted(n for n in z.namelist() if n.endswith(".kt") and os.path.basename(n) in TARGETS)
        print(f"files: {len(names)}")
        for n in names:
            src = z.read(n).decode("utf-8", "replace").split("\n")
            out = declarations(src)
            if out:
                print(f"### {n}")
                print("\n".join(out))
                print()


if __name__ == "__main__":
    main()
