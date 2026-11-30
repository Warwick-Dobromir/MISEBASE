#!/usr/bin/env python3
"""Generate every AVELOR launcher-icon resource from the approved source mark.

The transparent artwork in app/src/main/res/drawable-nodpi/avelor_mark.png is
the single source of truth. Do not redraw, approximate, or replace its outline.
"""

from __future__ import annotations

import argparse
import pathlib

BURGUNDY = "#572638"
WARM_WHITE = "#FBF7F0"
OUTLINE = "#E6DAC9"
DENSITIES = ("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")


def write(path: pathlib.Path, content: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content, encoding="utf-8")


def adaptive_icon_xml() -> str:
    return """<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
"""


def layer_list_xml(round_icon: bool) -> str:
    background = (
        "@drawable/ic_launcher_legacy_background_round"
        if round_icon
        else "@drawable/ic_launcher_legacy_background"
    )
    return f"""<?xml version="1.0" encoding="utf-8"?>
<layer-list xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:drawable="{background}" />
    <item android:drawable="@drawable/ic_launcher_legacy_foreground" />
</layer-list>
"""


def write_assets(repo: pathlib.Path) -> None:
    res = repo / "app" / "src" / "main" / "res"
    drawable = res / "drawable"

    write(
        drawable / "avelor_mark_tinted.xml",
        f"""<?xml version="1.0" encoding="utf-8"?>
<bitmap xmlns:android="http://schemas.android.com/apk/res/android"
    android:src="@drawable/avelor_mark"
    android:tint="{BURGUNDY}" />
""",
    )
    write(
        drawable / "ic_launcher_foreground.xml",
        """<?xml version="1.0" encoding="utf-8"?>
<inset xmlns:android="http://schemas.android.com/apk/res/android"
    android:drawable="@drawable/avelor_mark_tinted"
    android:inset="21dp" />
""",
    )
    write(
        drawable / "ic_launcher_monochrome.xml",
        """<?xml version="1.0" encoding="utf-8"?>
<bitmap xmlns:android="http://schemas.android.com/apk/res/android"
    android:src="@drawable/avelor_mark"
    android:tint="#FFFFFFFF" />
""",
    )
    write(
        drawable / "ic_launcher_legacy_foreground.xml",
        """<?xml version="1.0" encoding="utf-8"?>
<inset xmlns:android="http://schemas.android.com/apk/res/android"
    android:drawable="@drawable/avelor_mark_tinted"
    android:inset="9dp" />
""",
    )
    write(
        drawable / "ic_launcher_legacy_background.xml",
        f"""<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android"
    android:shape="rectangle">
    <solid android:color="{WARM_WHITE}" />
    <stroke android:width="1dp" android:color="{OUTLINE}" />
    <corners android:radius="11dp" />
</shape>
""",
    )
    write(
        drawable / "ic_launcher_legacy_background_round.xml",
        f"""<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android"
    android:shape="oval">
    <solid android:color="{WARM_WHITE}" />
    <stroke android:width="1dp" android:color="{OUTLINE}" />
</shape>
""",
    )

    write(
        res / "values" / "ic_launcher_background.xml",
        f"""<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="ic_launcher_background">{WARM_WHITE}</color>
</resources>
""",
    )

    adaptive = res / "mipmap-anydpi-v26"
    write(adaptive / "ic_launcher.xml", adaptive_icon_xml())
    write(adaptive / "ic_launcher_round.xml", adaptive_icon_xml())

    for density in DENSITIES:
        folder = res / f"mipmap-{density}"
        write(folder / "ic_launcher.xml", layer_list_xml(round_icon=False))
        write(folder / "ic_launcher_round.xml", layer_list_xml(round_icon=True))
        # Remove the superseded hand-drawn bitmap resources. The XML fallbacks
        # now reference the exact same AVELOR mark as the adaptive icon.
        (folder / "ic_launcher.png").unlink(missing_ok=True)
        (folder / "ic_launcher_round.png").unlink(missing_ok=True)

    print(f"AVELOR launcher resources updated: {res}")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--repo",
        default=str(pathlib.Path(__file__).resolve().parents[1]),
        help="Repository root",
    )
    parser.add_argument(
        "--assets",
        action="store_true",
        help="Write Android launcher resources",
    )
    args = parser.parse_args()

    if args.assets:
        write_assets(pathlib.Path(args.repo))


if __name__ == "__main__":
    main()
