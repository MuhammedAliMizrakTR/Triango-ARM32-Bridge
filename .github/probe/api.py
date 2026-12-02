#!/usr/bin/env python3
"""Print Material3 API declarations + selected full sources.

Usage: api.py <version> [<version> ...]     e.g. api.py 1.4.0
"""
import io
import os
import re
import sys
import urllib.request
import zipfile

G = "https://dl.google.com/dl/android/maven2/androidx/compose/material3/material3-android"

TARGETS = {
    "MaterialTheme.kt", "MaterialShapes.kt", "Shapes.kt", "Typography.kt", "MotionScheme.kt",
    "LoadingIndicator.kt", "ButtonGroup.kt", "FloatingToolbar.kt", "Buttons.kt", "Button.kt",
    "ProgressIndicator.kt", "ProgressIndicators.kt", "PullToRefresh.kt", "NavigationBar.kt",
    "SegmentedButton.kt", "Switch.kt", "Slider.kt", "Cards.kt", "Card.kt", "ListItem.kt",
    "ModalBottomSheet.kt", "BottomSheet.kt", "Snackbar.kt", "SnackbarHost.kt", "AppBar.kt",
    "FloatingActionButton.kt", "IconButton.kt", "Chips.kt", "Dialog.kt", "Tooltip.kt", "Tabs.kt",
    "Badge.kt", "Surface.kt", "Scaffold.kt", "SearchBar.kt", "Menus.kt", "Divider.kt",
    "Checkbox.kt", "RadioButton.kt", "Icon.kt", "Text.kt", "SplitButton.kt", "BottomAppBar.kt",
    "TopAppBar.kt", "ColorScheme.kt", "Theme.kt", "Expressive.kt", "Shape.kt", "Motion.kt",
    "MaterialExpressiveTheme.kt", "ShapeTokens.kt", "TypographyTokens.kt", "ColorTokens.kt",
    "Common.kt", "Util.kt", "SheetState.kt", "NavigationRail.kt", "NavigationDrawer.kt",
    "TextField.kt", "Carousel.kt", "WavyProgressIndicator.kt", "CircularWavyProgressIndicator.kt",
}

FULL = {"MaterialTheme.kt", "MaterialShapes.kt", "MotionScheme.kt"}

START = re.compile(
    r"^(fun |class |object |val |var |interface |enum class |sealed |typealias |data class "
    r"|annotation class |abstract class |open class |value class |expect |actual )"
)


def declarations(src, max_lines=24):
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
            while k < len(src) and len(block) - len(ann) < max_lines:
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
    for ver in sys.argv[1:] or ["1.4.0"]:
        url = f"{G}/{ver}/material3-android-{ver}-sources.jar"
        print(f"## material3-android {ver}")
        try:
            data = urllib.request.urlopen(url, timeout=180).read()
        except Exception as e:  # noqa: BLE001
            print(f"FAILED {e}")
            continue
        z = zipfile.ZipFile(io.BytesIO(data))
        kt = sorted(n for n in z.namelist() if n.endswith(".kt"))
        print(f"kt files: {len(kt)}")
        print("basenames: " + ", ".join(sorted({os.path.basename(n) for n in kt})))
        print()
        for n in kt:
            base = os.path.basename(n)
            if base not in TARGETS:
                continue
            text = z.read(n).decode("utf-8", "replace")
            src = text.split("\n")
            if base in FULL:
                print(f"### FULL {n} ({len(src)} lines)")
                print(text)
                print()
                continue
            out = declarations(src)
            if out:
                print(f"### {n}")
                print("\n".join(out))
                print()


if __name__ == "__main__":
    main()
