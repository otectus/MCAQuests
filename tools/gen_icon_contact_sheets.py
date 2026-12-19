#!/usr/bin/env python3
"""Build labeled visual-review sheets for the shipped Classic and Cinematic icon atlases."""

import argparse
import json
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
GUI = ROOT / "src/main/resources/assets/mcaquests/textures/gui"
REPORT = ROOT / "build/reports/art"

OLD_CINEMATIC = [
    "scroll_crest objectives rewards_gift check cross box_empty box_checked box_failed",
    "profession heart settlement reputation kingdom crime title_star compass",
    "obj_combat obj_talk obj_explore obj_gather obj_escort obj_craft obj_defend obj_time",
    "xp_star coin ready_star paused locked chain branch_fork warning",
    "tab_quests tab_opportunities tab_journal tab_chronicle search ask project notice_board",
    "diff_easy diff_medium diff_hard map_pin conversations townstead activities clipboard",
]


def font(size):
    for path in ("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
                 "/usr/share/fonts/truetype/liberation2/LiberationSans-Regular.ttf"):
        if Path(path).is_file():
            return ImageFont.truetype(path, size)
    return ImageFont.load_default()


def inventory(kind):
    manifest = json.loads((ROOT / "tools" / f"{'cinematic_' if kind == 'cinematic' else 'gui_'}layout.json").read_text())
    if kind == "classic":
        return manifest["icons"]
    if "icons" in manifest:
        return manifest["icons"]
    return {
        name: {"u": col * 32, "v": row * 32, "w": 32, "h": 32,
               "purpose": name.replace("_", " ")}
        for row, line in enumerate(OLD_CINEMATIC)
        for col, name in enumerate(line.split())
    }


def make_sheet(kind, phase, output):
    atlas = Image.open(GUI / ("cinematic/icons.png" if kind == "cinematic" else "icons.png")).convert("RGBA")
    entries = sorted(inventory(kind).items(), key=lambda item: (item[1]["v"], item[1]["u"]))
    cell_w, cell_h, columns = 190, 100, 8
    rows = (len(entries) + columns - 1) // columns
    header = 34
    sheet = Image.new("RGB", (cell_w * columns, header + rows * cell_h * 2), (28, 25, 22))
    draw = ImageDraw.Draw(sheet)
    title_font, label_font, tiny_font = font(18), font(11), font(9)
    draw.text((10, 7), f"MCA: Quests {kind.title()} icons — {phase} — native + 2x — light/dark", fill=(235, 218, 183), font=title_font)
    backgrounds = ((225, 215, 190), (34, 31, 29))
    for band, bg in enumerate(backgrounds):
        band_y = header + band * rows * cell_h
        for index, (name, meta) in enumerate(entries):
            col, row = index % columns, index // columns
            x, y = col * cell_w, band_y + row * cell_h
            draw.rectangle((x, y, x + cell_w - 1, y + cell_h - 1), fill=bg,
                           outline=(104, 85, 58) if band == 0 else (100, 92, 78))
            icon = atlas.crop((meta["u"], meta["v"], meta["u"] + meta["w"], meta["v"] + meta["h"]))
            native_y = y + 8
            sheet.paste(icon, (x + 8, native_y), icon)
            zoom = icon.resize((icon.width * 2, icon.height * 2), Image.Resampling.NEAREST)
            sheet.paste(zoom, (x + 48, y + 5), zoom)
            ink = (44, 34, 26) if band == 0 else (231, 219, 194)
            draw.text((x + 8, y + 70), name.upper(), fill=ink, font=label_font)
            purpose = meta.get("purpose", name.replace("_", " "))
            clipped = purpose if len(purpose) <= 27 else purpose[:26] + "…"
            draw.text((x + 8, y + 82), clipped, fill=ink, font=tiny_font)
    output.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(output, optimize=True)


def make_size_audit(kind, phase, output):
    atlas = Image.open(GUI / ("cinematic/icons.png" if kind == "cinematic" else "icons.png")).convert("RGBA")
    entries = sorted(inventory(kind).items(), key=lambda item: (item[1]["v"], item[1]["u"]))
    cell_w, cell_h, columns = 190, 64, 8
    rows = (len(entries) + columns - 1) // columns
    header = 34
    sheet = Image.new("RGB", (cell_w * columns, header + rows * cell_h * 2), (28, 25, 22))
    draw = ImageDraw.Draw(sheet)
    title_font, label_font, tiny_font = font(18), font(10), font(8)
    draw.text((10, 7), f"MCA: Quests {kind.title()} size audit — {phase} — 10/12/16/20 GUI pixels",
              fill=(235, 218, 183), font=title_font)
    for band, bg in enumerate(((225, 215, 190), (34, 31, 29))):
        band_y = header + band * rows * cell_h
        for index, (name, meta) in enumerate(entries):
            col, row = index % columns, index // columns
            x, y = col * cell_w, band_y + row * cell_h
            draw.rectangle((x, y, x + cell_w - 1, y + cell_h - 1), fill=bg,
                           outline=(104, 85, 58) if band == 0 else (100, 92, 78))
            icon = atlas.crop((meta["u"], meta["v"], meta["u"] + meta["w"], meta["v"] + meta["h"]))
            cursor = x + 8
            for size in (10, 12, 16, 20):
                scaled = icon.resize((size, size), Image.Resampling.NEAREST)
                sheet.paste(scaled, (cursor, y + 5), scaled)
                draw.text((cursor, y + 28), str(size), fill=(92, 73, 50) if band == 0 else (190, 177, 151),
                          font=tiny_font)
                cursor += size + 10
            draw.text((x + 8, y + 43), name.upper(),
                      fill=(44, 34, 26) if band == 0 else (231, 219, 194), font=label_font)
    output.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(output, optimize=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--phase", required=True, choices=("before", "after"))
    parser.add_argument("--out", type=Path, default=REPORT)
    args = parser.parse_args()
    for kind in ("classic", "cinematic"):
        make_sheet(kind, args.phase, args.out / f"{kind}-icons-{args.phase}.png")
        make_size_audit(kind, args.phase, args.out / f"{kind}-icons-size-audit-{args.phase}.png")
    print(f"wrote {args.phase} contact sheets to {args.out}")


if __name__ == "__main__":
    main()
