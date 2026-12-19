#!/usr/bin/env python3
"""
Deterministic pixel-art generator for the Quests CINEMATIC GUI texture kit.

Generates crisp Stoneborn-harmonized RGBA PNG assets (warm umbers, saddle leather, brass/gold,
aged parchment, and bespoke 32x32 pixel-art icons with zero blue pixels) under:
  src/main/resources/assets/mcaquests/textures/gui/cinematic/
and writes the coordinate/slice manifest:
  tools/cinematic_layout.json

Run from the repository root:
  python3 tools/gen_cinematic_textures.py [--preview <path>]
"""

import argparse
import json
import math
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
OUT_DIR = ROOT / "src/main/resources/assets/mcaquests/textures/gui/cinematic"
MANIFEST = Path(__file__).resolve().parent / "cinematic_layout.json"


def c(hex_str, a=255):
    hex_str = hex_str.lstrip("#")
    return (int(hex_str[0:2], 16), int(hex_str[2:4], 16), int(hex_str[4:6], 16), a)


TRANSPARENT = (0, 0, 0, 0)
OBSIDIAN = c("#111315")

# Warm dark umber-charcoal outer & inset frames
UMBER_DEEP = c("#181A1C", 246)
UMBER_MID = c("#242629", 245)
UMBER_SOFT = c("#313438", 244)
HEADER_BG = c("#1D2023", 244)
HEADER_INNER = c("#242629", 244)
PLAQUE_BG = c("#242629", 252)
PLAQUE_INNER = c("#313438", 252)
WELL_DARK = c("#181A1C", 250)
HUD_BG = c("#1D2023", 242)

# Bronze & gold borders
BRONZE_SHADOW = c("#3B2917")
BRONZE_DARK = c("#303336")
BRONZE_MID = c("#43474A")
GOLD_MID = c("#55595C")
GOLD_LIGHT = c("#646867")
GOLD_BRIGHT = c("#797C7B")
GOLD_HIGHLIGHT = c("#95958C")

# Warm parchment surfaces
SPEECH_BASE = c("#D6CDBA")
SPEECH_LIGHT = c("#E1D8C6")
SPEECH_EDGE = c("#ABA08D")

PARCHMENT_BASE = c("#D6CDBA")
PARCHMENT_LIGHT = c("#E1D8C6")
PARCHMENT_SPECK = c("#CFC5B1")
PARCHMENT_EDGE = c("#ABA08D")
PARCHMENT_FLOURISH = c("#918570")

CARD_BASE = c("#D6CDBA")
CARD_EDGE = c("#ABA08D")
CARD_INNER = c("#E1D8C6")

# Warm Stoneborn saddle-leather & luminous topaz-gold primary accents (replaces cyan)

PRIMARY_FACE = c("#393D42")
PRIMARY_HOVER = c("#474C51")
ACCENT_DARK = c("#373A3E")
ACCENT_MID = c("#626668")
ACCENT_BRIGHT = c("#858985")
ACCENT_GLOW = c("#A19D90")
ACCENT_WHITE = c("#C7B58E")

# Distinct muted charcoal-umber secondary, disabled & danger buttons
BTN_SEC_BG = c("#313438", 244)
BTN_SEC_INNER = c("#34373B")
BTN_SEC_HOVER_BG = c("#41454A", 248)
BTN_SEC_HOVER_INNER = c("#41454A")
BTN_OFF_BG = c("#212326", 232)
BTN_OFF_RIM = c("#2B2E30", 240)
BTN_DANGER_BG = c("#483033", 246)
BTN_DANGER_INNER = c("#684345", 246)
DANGER_BRIGHT = c("#BC7770")
DANGER_GLOW = c("#D69D96")

# Ready / emerald card & warm progress bars
READY_MID = c("#798D71")
READY_BRIGHT = c("#A9BBA2")
READY_DARK = c("#235828")
READY_PEAK = c("#8CE89A")
AMBER_MID = c("#9A896B")
AMBER_BRIGHT = c("#C7B58E")
COPPER_TOP = c("#F2BC62")
COPPER_MID = c("#CC7A28")
COPPER_DARK = c("#8C4814")

# Section ribbon
RIBBON_BG = c("#313438")
RIBBON_HI = c("#41454A")
RIBBON_LO = c("#181A1C")

# Keycaps & Scrollbar (zero blue)
KEYCAP_BG = c("#27292C", 252)
KEYCAP_INNER = c("#27292C", 255)
KEYCAP_RIM_LIGHT = c("#484C50")
KEYCAP_RIM_MID = c("#34373B")
KEYCAP_RIM_DARK = c("#181A1C")

SCROLL_TRACK_BG = c("#181A1C", 242)
SCROLL_THUMB_IDLE = c("#686D6F")
SCROLL_THUMB_HI = c("#797C7B")
SCROLL_THUMB_EDGE = c("#44484B")
SCROLL_THUMB_HOVER = c("#858985")
SCROLL_THUMB_HOVER_HI = c("#A7A9A4")

# Crest palette
CREST_DIM = c("#664829", 215)
CREST_MID = c("#8A6238", 225)
CREST_LIGHT = c("#B4854E", 230)

# Warm Stoneborn 32x32 icon ramps (deep, dark, mid, light, peak — zero blue dominance)
IC_OUTLINE = c("#140F0B")
IC_INK = c("#3E2816")

R_GOLD = (c("#504435"), c("#756248"), c("#9A896B"), c("#C7B58E"), c("#E0D1B1"))
R_BRONZE = (c("#4C2A12"), c("#703F1B"), c("#A25F2C"), c("#CD8649"), c("#EEB882"))
R_WOOD = (c("#3D2311"), c("#5E381B"), c("#88542D"), c("#B37949"), c("#D6A574"))
R_LEATHER = (c("#472616"), c("#6B3B22"), c("#945433"), c("#BC754E"), c("#DF9D74"))
R_PAPER = (c("#776954"), c("#A6987E"), c("#C2B59E"), c("#D6CDBA"), c("#E5DDCC"))
R_PEWTER = (c("#3E3832"), c("#5E564D"), c("#877D71"), c("#B4AA9B"), c("#DFD8CB"))
R_RUBY = (c("#482426"), c("#73383A"), c("#A35453"), c("#C67C74"), c("#E1A69D"))
R_EMERALD = (c("#293D30"), c("#405B46"), c("#68805D"), c("#95AE85"), c("#BCD0AC"))
R_VERDIGRIS = (c("#1B4031"), c("#2B614B"), c("#448B6D"), c("#70BA97"), c("#ACE2C4"))
R_AMBER = (c("#513424"), c("#805338"), c("#AA7650"), c("#CE9E69"), c("#E4C69A"))
R_PLUM = (c("#45182B"), c("#692642"), c("#973C60"), c("#C66589"), c("#EC9FB9"))
R_CHARCOAL = (c("#1B1612"), c("#2A221C"), c("#40352C"), c("#5C4E41"), c("#7B6B5B"))

# UV-stable public inventory. Rows 0..5 are the original 48 release icons; rows 6..7 use
# previously empty cells for objective semantics that must not be inferred from translated prose.
CINEMATIC_ICON_GRID = [
    ["scroll_crest", "objectives", "rewards_gift", "check", "cross", "box_empty", "box_checked", "box_failed"],
    ["profession", "heart", "settlement", "reputation", "kingdom", "crime", "title_star", "compass"],
    ["obj_combat", "obj_talk", "obj_explore", "obj_gather", "obj_escort", "obj_craft", "obj_defend", "obj_time"],
    ["xp_star", "coin", "ready_star", "paused", "locked", "chain", "branch_fork", "warning"],
    ["tab_quests", "tab_opportunities", "tab_journal", "tab_chronicle", "search", "ask", "project", "notice_board"],
    ["diff_easy", "diff_medium", "diff_hard", "map_pin", "conversations", "townstead", "activities", "clipboard"],
    ["obj_workplace", "obj_shift", "obj_lead", "obj_follow", "obj_protect", "obj_held", "obj_delivered", "obj_shown"],
    ["obj_missing_assignment", "obj_waiting", "obj_lost", "obj_build", "obj_trade", "obj_heal", "obj_rest", "obj_unknown"],
]

ICON_PURPOSES = {
    "obj_workplace": "assigned workstation arrival: pin framing a workbench",
    "obj_shift": "qualifying work shift: brass-capped hourglass",
    "obj_lead": "lead a resident: directional pennant",
    "obj_follow": "follow or accompany: paired footsteps",
    "obj_protect": "protect a subject: guarding shield",
    "obj_held": "goods held and ready: open hand with parcel",
    "obj_delivered": "goods committed: sealed parcel check",
    "obj_shown": "proof shown without transfer: eye over item",
    "obj_missing_assignment": "missing workstation assignment: hollow question pin",
    "obj_waiting": "temporarily unverifiable or paused: hourglass with pause bars",
    "obj_lost": "target or marker lost: broken location marker",
    "obj_build": "building or placement objective: mallet and blocks",
    "obj_trade": "trade or negotiation objective: balanced exchange arrows",
    "obj_heal": "healing or curing objective: bandaged heart",
    "obj_rest": "sleep, rest, or night objective: moon over bed",
    "obj_unknown": "safe third-party objective fallback: heraldic question scroll",
}


def new_img(w, h):
    return Image.new("RGBA", (w, h), TRANSPARENT)


def px(img, x, y, col):
    if 0 <= x < img.width and 0 <= y < img.height:
        img.putpixel((x, y), col)


def fill_rect(img, x0, y0, x1, y1, col):
    for y in range(max(0, y0), min(img.height, y1)):
        for x in range(max(0, x0), min(img.width, x1)):
            img.putpixel((x, y), col)


def hline(img, x0, x1, y, col):
    for x in range(x0, x1 + 1):
        px(img, x, y, col)


def vline(img, x, y0, y1, col):
    for y in range(y0, y1 + 1):
        px(img, x, y, col)


def stamp_4_corners(img, corner_pixels):
    w, h = img.width, img.height
    for (dx, dy), col in corner_pixels.items():
        px(img, dx, dy, col)
        px(img, w - 1 - dx, dy, col)
        px(img, dx, h - 1 - dy, col)
        px(img, w - 1 - dx, h - 1 - dy, col)


def draw_double_gold_frame(img, bg_col, inner_col=None):
    w, h = img.width, img.height
    fill_rect(img, 2, 2, w - 2, h - 2, bg_col)
    if inner_col is not None:
        fill_rect(img, 5, 5, w - 5, h - 5, inner_col)

    hline(img, 3, w - 4, 0, OBSIDIAN)
    hline(img, 3, w - 4, h - 1, OBSIDIAN)
    vline(img, 0, 3, h - 4, OBSIDIAN)
    vline(img, w - 1, 3, h - 4, OBSIDIAN)

    hline(img, 3, w - 4, 1, GOLD_MID)
    hline(img, 3, w - 4, h - 2, BRONZE_DARK)
    vline(img, 1, 3, h - 4, GOLD_MID)
    vline(img, w - 2, 3, h - 4, BRONZE_MID)

    hline(img, 3, w - 4, 2, GOLD_BRIGHT)
    hline(img, 3, w - 4, h - 3, GOLD_MID)
    vline(img, 2, 3, h - 4, GOLD_LIGHT)
    vline(img, w - 3, 3, h - 4, GOLD_MID)

    hline(img, 4, w - 5, 3, OBSIDIAN)
    hline(img, 4, w - 5, h - 4, OBSIDIAN)
    vline(img, 3, 4, h - 5, OBSIDIAN)
    vline(img, w - 4, 4, h - 5, OBSIDIAN)

    hline(img, 5, w - 6, 4, BRONZE_DARK)
    hline(img, 5, w - 6, h - 5, BRONZE_DARK)
    vline(img, 4, 5, h - 6, BRONZE_DARK)
    vline(img, w - 5, 5, h - 6, BRONZE_DARK)


def generate_window_frame():
    """48x48, 12px nine-slice corners. Dark umber-charcoal RPG frame with stepped bronze/gold ornate corners."""
    img = new_img(48, 48)
    draw_double_gold_frame(img, UMBER_DEEP, UMBER_MID)
    corner = {
        (0, 0): TRANSPARENT, (1, 0): TRANSPARENT, (2, 0): OBSIDIAN,
        (0, 1): TRANSPARENT, (1, 1): OBSIDIAN, (2, 1): GOLD_HIGHLIGHT,
        (0, 2): OBSIDIAN, (1, 2): GOLD_HIGHLIGHT, (2, 2): GOLD_BRIGHT,
        (3, 0): OBSIDIAN, (0, 3): OBSIDIAN,
        (3, 1): GOLD_BRIGHT, (1, 3): GOLD_BRIGHT,
        (3, 2): GOLD_LIGHT, (2, 3): GOLD_LIGHT,
        (3, 3): GOLD_MID, (4, 3): BRONZE_MID, (3, 4): BRONZE_MID,
        (4, 4): GOLD_LIGHT, (5, 4): GOLD_MID, (4, 5): GOLD_MID,
        (5, 5): BRONZE_DARK, (6, 5): BRONZE_MID, (5, 6): BRONZE_MID,
        (6, 4): OBSIDIAN, (4, 6): OBSIDIAN,
        (7, 4): GOLD_MID, (4, 7): GOLD_MID,
        (8, 4): BRONZE_DARK, (4, 8): BRONZE_DARK,
        (9, 4): BRONZE_DARK, (4, 9): BRONZE_DARK,
        (6, 6): BRONZE_DARK, (7, 5): BRONZE_DARK, (5, 7): BRONZE_DARK,
        (4, 2): GOLD_HIGHLIGHT, (2, 4): GOLD_HIGHLIGHT,
    }
    stamp_4_corners(img, corner)
    return img


def generate_header_box():
    """48x48, 8px nine-slice corners. Darker inset charcoal box with double bronze trim."""
    w, h = 48, 48
    img = new_img(w, h)
    fill_rect(img, 2, 2, w - 2, h - 2, HEADER_BG)
    fill_rect(img, 4, 4, w - 4, h - 4, HEADER_INNER)

    hline(img, 2, w - 3, 0, OBSIDIAN)
    hline(img, 2, w - 3, h - 1, OBSIDIAN)
    vline(img, 0, 2, h - 3, OBSIDIAN)
    vline(img, w - 1, 2, h - 3, OBSIDIAN)

    hline(img, 2, w - 3, 1, BRONZE_MID)
    hline(img, 2, w - 3, h - 2, BRONZE_DARK)
    vline(img, 1, 2, h - 3, BRONZE_MID)
    vline(img, w - 2, 2, h - 3, BRONZE_DARK)

    hline(img, 3, w - 4, 2, OBSIDIAN)
    hline(img, 3, w - 4, h - 3, OBSIDIAN)
    vline(img, 2, 3, h - 4, OBSIDIAN)
    vline(img, w - 3, 3, h - 4, OBSIDIAN)

    hline(img, 4, w - 5, 3, BRONZE_SHADOW)
    hline(img, 4, w - 5, h - 4, BRONZE_SHADOW)
    vline(img, 3, 4, h - 5, BRONZE_SHADOW)
    vline(img, w - 4, 4, h - 5, BRONZE_SHADOW)

    corner = {
        (0, 0): TRANSPARENT, (1, 0): OBSIDIAN, (0, 1): OBSIDIAN,
        (1, 1): GOLD_LIGHT, (2, 1): GOLD_MID, (1, 2): GOLD_MID,
        (2, 2): BRONZE_MID, (3, 3): GOLD_MID,
    }
    stamp_4_corners(img, corner)
    return img


def generate_title_plaque():
    """64x24, 10px nine-slice corners. Beveled dark-umber crest plaque with gold border."""
    w, h = 64, 24
    img = new_img(w, h)
    fill_rect(img, 3, 2, w - 3, h - 2, PLAQUE_BG)
    fill_rect(img, 4, 4, w - 4, h - 4, PLAQUE_INNER)

    hline(img, 4, w - 5, 0, OBSIDIAN)
    hline(img, 4, w - 5, h - 1, OBSIDIAN)
    vline(img, 0, 4, h - 5, OBSIDIAN)
    vline(img, w - 1, 4, h - 5, OBSIDIAN)

    hline(img, 4, w - 5, 1, GOLD_BRIGHT)
    hline(img, 4, w - 5, h - 2, GOLD_MID)
    vline(img, 1, 4, h - 5, GOLD_LIGHT)
    vline(img, w - 2, 4, h - 5, GOLD_MID)

    hline(img, 5, w - 6, 2, BRONZE_DARK)
    hline(img, 5, w - 6, h - 3, BRONZE_DARK)
    vline(img, 2, 5, h - 6, BRONZE_DARK)
    vline(img, w - 3, 5, h - 6, BRONZE_DARK)

    corner = {
        (0, 0): TRANSPARENT, (1, 0): TRANSPARENT, (2, 0): TRANSPARENT, (3, 0): OBSIDIAN,
        (0, 1): TRANSPARENT, (1, 1): TRANSPARENT, (2, 1): OBSIDIAN, (3, 1): GOLD_HIGHLIGHT,
        (0, 2): TRANSPARENT, (1, 2): OBSIDIAN, (2, 2): GOLD_HIGHLIGHT, (3, 2): GOLD_BRIGHT,
        (0, 3): OBSIDIAN, (1, 3): GOLD_HIGHLIGHT, (2, 3): GOLD_BRIGHT, (3, 3): GOLD_MID,
        (4, 2): GOLD_LIGHT, (2, 4): GOLD_LIGHT, (4, 3): BRONZE_DARK, (3, 4): BRONZE_DARK,
    }
    stamp_4_corners(img, corner)
    return img


def generate_portrait_frame():
    """48x48, 8px nine-slice corners. Warm deep espresso interior with ornate beveled gold/bronze frame."""
    w, h = 48, 48
    img = new_img(w, h)
    fill_rect(img, 3, 3, w - 3, h - 3, WELL_DARK)

    hline(img, 2, w - 3, 0, OBSIDIAN)
    hline(img, 2, w - 3, h - 1, OBSIDIAN)
    vline(img, 0, 2, h - 3, OBSIDIAN)
    vline(img, w - 1, 2, h - 3, OBSIDIAN)

    hline(img, 2, w - 3, 1, GOLD_BRIGHT)
    hline(img, 2, w - 3, h - 2, GOLD_MID)
    vline(img, 1, 2, h - 3, GOLD_BRIGHT)
    vline(img, w - 2, 2, h - 3, GOLD_MID)

    hline(img, 3, w - 4, 2, BRONZE_MID)
    hline(img, 3, w - 4, h - 3, BRONZE_DARK)
    vline(img, 2, 3, h - 4, BRONZE_MID)
    vline(img, w - 3, 3, h - 4, BRONZE_DARK)

    hline(img, 3, w - 4, 3, OBSIDIAN)
    hline(img, 3, w - 4, h - 4, OBSIDIAN)
    vline(img, 3, 3, h - 4, OBSIDIAN)
    vline(img, w - 4, 3, h - 4, OBSIDIAN)

    corner = {
        (0, 0): TRANSPARENT, (1, 0): OBSIDIAN, (0, 1): OBSIDIAN,
        (1, 1): GOLD_HIGHLIGHT, (2, 1): GOLD_HIGHLIGHT, (1, 2): GOLD_HIGHLIGHT,
        (2, 2): GOLD_BRIGHT, (3, 2): GOLD_LIGHT, (2, 3): GOLD_LIGHT,
        (3, 3): GOLD_MID, (4, 4): BRONZE_DARK,
    }
    stamp_4_corners(img, corner)
    return img


def generate_speech_ribbon():
    """48x24, 6px nine-slice corners. Warm parchment dialogue banner."""
    w, h = 48, 24
    img = new_img(w, h)
    fill_rect(img, 3, 3, w - 3, h - 3, SPEECH_BASE)

    hline(img, 2, w - 3, 0, OBSIDIAN)
    hline(img, 2, w - 3, h - 1, OBSIDIAN)
    vline(img, 0, 2, h - 3, OBSIDIAN)
    vline(img, w - 1, 2, h - 3, OBSIDIAN)

    hline(img, 2, w - 3, 1, GOLD_MID)
    hline(img, 2, w - 3, h - 2, BRONZE_DARK)
    vline(img, 1, 2, h - 3, GOLD_MID)
    vline(img, w - 2, 2, h - 3, BRONZE_MID)

    hline(img, 3, w - 4, 2, SPEECH_LIGHT)
    hline(img, 3, w - 4, h - 3, SPEECH_EDGE)
    vline(img, 2, 3, h - 4, SPEECH_LIGHT)
    vline(img, w - 3, 3, h - 4, SPEECH_EDGE)

    corner = {
        (0, 0): TRANSPARENT, (1, 0): OBSIDIAN, (0, 1): OBSIDIAN,
        (1, 1): GOLD_LIGHT, (2, 2): SPEECH_EDGE,
    }
    stamp_4_corners(img, corner)
    return img


def generate_speech_caret():
    """12x7 upward-pointing parchment speech bubble pointer matching speech_ribbon.png."""
    img = new_img(12, 7)
    spans = [(3, 4), (3, 5), (2, 6), (2, 7), (1, 8), (1, 9), (0, 10)]
    for y, (x0, x1) in enumerate(spans):
        for x in range(x0, x1 + 1):
            if y == 0 or x == x0 or x == x1:
                px(img, x, y, OBSIDIAN)
            elif x == x0 + 1:
                px(img, x, y, GOLD_LIGHT)
            elif x == x1 - 1:
                px(img, x, y, BRONZE_MID)
            elif y == 6:
                px(img, x, y, SPEECH_BASE)
            else:
                px(img, x, y, SPEECH_BASE if y > 2 else SPEECH_LIGHT)
    return img


def generate_parchment_sheet():
    """48x48, 12px nine-slice corners. Warm parchment quest sheet with subtle 4-corner scrollwork."""
    w, h = 48, 48
    img = new_img(w, h)
    fill_rect(img, 4, 4, w - 4, h - 4, PARCHMENT_BASE)

    for y in range(5, h - 5):
        for x in range(5, w - 5):
            in_border_band = (x < 12 or x >= w - 12) or (y < 12 or y >= h - 12)
            if in_border_band and (x * 7 + y * 13) % 19 == 0:
                px(img, x, y, PARCHMENT_SPECK)
            elif in_border_band and (x * 11 + y * 5) % 23 == 0:
                px(img, x, y, PARCHMENT_LIGHT)

    hline(img, 5, w - 6, 4, PARCHMENT_EDGE)
    hline(img, 5, w - 6, h - 5, PARCHMENT_EDGE)
    vline(img, 4, 5, h - 6, PARCHMENT_EDGE)
    vline(img, w - 5, 5, h - 6, PARCHMENT_EDGE)

    hline(img, 6, w - 7, 5, PARCHMENT_LIGHT)
    vline(img, 5, 6, h - 7, PARCHMENT_LIGHT)

    hline(img, 3, w - 4, 0, OBSIDIAN)
    hline(img, 3, w - 4, h - 1, OBSIDIAN)
    vline(img, 0, 3, h - 4, OBSIDIAN)
    vline(img, w - 1, 3, h - 4, OBSIDIAN)

    hline(img, 3, w - 4, 1, GOLD_MID)
    hline(img, 3, w - 4, h - 2, BRONZE_DARK)
    vline(img, 1, 3, h - 4, GOLD_MID)
    vline(img, w - 2, 3, h - 4, BRONZE_MID)

    hline(img, 3, w - 4, 2, GOLD_BRIGHT)
    hline(img, 3, w - 4, h - 3, GOLD_MID)
    vline(img, 2, 3, h - 4, GOLD_LIGHT)
    vline(img, w - 3, 3, h - 4, GOLD_MID)

    hline(img, 4, w - 5, 3, BRONZE_DARK)
    hline(img, 4, w - 5, h - 4, OBSIDIAN)
    vline(img, 3, 4, h - 5, BRONZE_DARK)
    vline(img, w - 4, 4, h - 5, BRONZE_DARK)

    corner = {
        (0, 0): TRANSPARENT, (1, 0): TRANSPARENT, (2, 0): OBSIDIAN,
        (0, 1): TRANSPARENT, (1, 1): OBSIDIAN, (2, 1): GOLD_HIGHLIGHT,
        (0, 2): OBSIDIAN, (1, 2): GOLD_HIGHLIGHT, (2, 2): GOLD_BRIGHT,
        (3, 1): GOLD_BRIGHT, (1, 3): GOLD_BRIGHT,
        (3, 3): GOLD_MID, (4, 3): BRONZE_MID, (3, 4): BRONZE_MID,
        (5, 5): PARCHMENT_FLOURISH, (6, 5): PARCHMENT_FLOURISH, (7, 5): PARCHMENT_FLOURISH,
        (8, 5): PARCHMENT_EDGE, (5, 6): PARCHMENT_FLOURISH, (5, 7): PARCHMENT_FLOURISH,
        (5, 8): PARCHMENT_EDGE, (6, 7): PARCHMENT_FLOURISH, (7, 6): PARCHMENT_FLOURISH,
        (8, 7): PARCHMENT_FLOURISH, (7, 8): PARCHMENT_FLOURISH,
        (9, 6): PARCHMENT_EDGE, (6, 9): PARCHMENT_EDGE,
    }
    stamp_4_corners(img, corner)
    return img


def generate_parchment_card(variant):
    """36x36, 8px nine-slice corners for journal list cards & nested callouts."""
    w, h = 36, 36
    img = new_img(w, h)
    if variant == "selected":
        bg = c("#E0D6C2")
        outer = OBSIDIAN
        rim_hi = ACCENT_BRIGHT
        rim_lo = ACCENT_DARK
        inner = ACCENT_GLOW
        corner_hi = ACCENT_WHITE
    elif variant == "ready":
        bg = c("#D3D8C6")
        outer = OBSIDIAN
        rim_hi = READY_BRIGHT
        rim_lo = READY_DARK
        inner = READY_MID
        corner_hi = READY_PEAK
    else:
        bg = CARD_BASE
        outer = BRONZE_SHADOW
        rim_hi = CARD_EDGE
        rim_lo = BRONZE_MID
        inner = CARD_INNER
        corner_hi = GOLD_LIGHT

    fill_rect(img, 2, 2, w - 2, h - 2, bg)
    hline(img, 2, w - 3, 0, outer)
    hline(img, 2, w - 3, h - 1, outer)
    vline(img, 0, 2, h - 3, outer)
    vline(img, w - 1, 2, h - 3, outer)

    hline(img, 2, w - 3, 1, rim_hi)
    hline(img, 2, w - 3, h - 2, rim_lo)
    vline(img, 1, 2, h - 3, rim_hi)
    vline(img, w - 2, 2, h - 3, rim_lo)

    hline(img, 3, w - 4, 2, inner)
    vline(img, 2, 3, h - 4, inner)

    corner = {
        (0, 0): TRANSPARENT, (1, 0): outer, (0, 1): outer,
        (1, 1): corner_hi, (2, 2): rim_hi,
    }
    stamp_4_corners(img, corner)
    return img


def generate_section_ribbon():
    """48x14 pointed espresso-brown section header ribbon (3-slice horizontal: left cap 6, right cap 10)."""
    w, h = 48, 14
    img = new_img(w, h)
    for y in range(h):
        dist = max(0, abs(y * 2 - (h - 1)) - 1) // 2
        right_end = w - 1 - dist * 2
        for x in range(0, right_end + 1):
            if y == 0 or y == h - 1 or x == 0 or x == right_end or x == right_end - 1:
                px(img, x, y, OBSIDIAN if (x == 0 or y == 0 or y == h - 1 or x == right_end) else GOLD_MID)
            elif y == 1:
                px(img, x, y, RIBBON_HI)
            elif y == h - 2:
                px(img, x, y, RIBBON_LO)
            elif x == 1:
                px(img, x, y, GOLD_MID)
            else:
                px(img, x, y, RIBBON_BG)
    return img


def generate_button(fill, inner, rim_top, rim_bot, corner_hi, outer=OBSIDIAN, gold_pips=False):
    """48x22, 7px nine-slice corners. Medieval Stoneborn leather/brass RPG action button."""
    w, h = 48, 22
    img = new_img(w, h)
    fill_rect(img, 2, 2, w - 2, h - 2, fill)
    fill_rect(img, 3, 3, w - 3, h // 2 + 2, inner)

    hline(img, 2, w - 3, 0, outer)
    hline(img, 2, w - 3, h - 1, outer)
    vline(img, 0, 2, h - 3, outer)
    vline(img, w - 1, 2, h - 3, outer)

    hline(img, 2, w - 3, 1, rim_top)
    hline(img, 2, w - 3, h - 2, rim_bot)
    vline(img, 1, 2, h - 3, rim_top)
    vline(img, w - 2, 2, h - 3, rim_bot)

    hline(img, 3, w - 4, 2, OBSIDIAN if not gold_pips else ACCENT_DARK)
    hline(img, 3, w - 4, h - 3, OBSIDIAN if not gold_pips else ACCENT_DARK)

    corner = {
        (0, 0): TRANSPARENT, (1, 0): outer, (0, 1): outer,
        (1, 1): corner_hi, (2, 1): corner_hi, (1, 2): corner_hi,
        (2, 2): rim_top, (3, 3): rim_bot,
    }
    stamp_4_corners(img, corner)
    if gold_pips:
        mid_y = h // 2
        for dy in (-1, 0, 1):
            px(img, 0, mid_y + dy, ACCENT_GLOW if dy == 0 else ACCENT_BRIGHT)
            px(img, w - 1, mid_y + dy, ACCENT_GLOW if dy == 0 else ACCENT_BRIGHT)
        px(img, 1, mid_y, ACCENT_WHITE)
        px(img, w - 2, mid_y, ACCENT_WHITE)
    return img


def generate_tab(variant):
    """36x22, 6px nine-slice corners for top bookmark tabs in warm browns & brass/gold."""
    w, h = 36, 22
    img = new_img(w, h)
    if variant == "active":
        bg, inner, top_rim, side_rim, hi = PRIMARY_FACE, PRIMARY_FACE, ACCENT_BRIGHT, GOLD_BRIGHT, ACCENT_GLOW
    elif variant == "hover":
        bg, inner, top_rim, side_rim, hi = BTN_SEC_HOVER_INNER, BTN_SEC_HOVER_INNER, GOLD_BRIGHT, GOLD_LIGHT, GOLD_HIGHLIGHT
    else:
        bg, inner, top_rim, side_rim, hi = BTN_SEC_BG, BTN_SEC_BG, GOLD_MID, BRONZE_MID, GOLD_LIGHT

    fill_rect(img, 2, 2, w - 2, h - 1, bg)
    fill_rect(img, 3, 4, w - 3, h - 2, inner)

    hline(img, 2, w - 3, 0, OBSIDIAN)
    vline(img, 0, 2, h - 1, OBSIDIAN)
    vline(img, w - 1, 2, h - 1, OBSIDIAN)

    hline(img, 2, w - 3, 1, top_rim)
    if variant == "active":
        hline(img, 2, w - 3, 2, ACCENT_MID)
    vline(img, 1, 2, h - 1, side_rim)
    vline(img, w - 2, 2, h - 1, side_rim)

    hline(img, 1, w - 2, h - 1, OBSIDIAN if variant != "active" else UMBER_MID)

    for dx, dy, col in [(0, 0, TRANSPARENT), (1, 0, OBSIDIAN), (0, 1, OBSIDIAN), (1, 1, hi)]:
        px(img, dx, dy, col)
        px(img, w - 1 - dx, dy, col)
    return img


def generate_hud_plate():
    """36x36, 8px nine-slice corners. Compact translucent dark umber plate for HUDs, toasts, and lenses."""
    w, h = 36, 36
    img = new_img(w, h)
    fill_rect(img, 2, 2, w - 2, h - 2, HUD_BG)

    hline(img, 2, w - 3, 0, OBSIDIAN)
    hline(img, 2, w - 3, h - 1, OBSIDIAN)
    vline(img, 0, 2, h - 3, OBSIDIAN)
    vline(img, w - 1, 2, h - 3, OBSIDIAN)

    hline(img, 2, w - 3, 1, GOLD_MID)
    hline(img, 2, w - 3, h - 2, BRONZE_DARK)
    vline(img, 1, 2, h - 3, GOLD_MID)
    vline(img, w - 2, 2, h - 3, BRONZE_DARK)

    corner = {
        (0, 0): TRANSPARENT, (1, 0): OBSIDIAN, (0, 1): OBSIDIAN,
        (1, 1): GOLD_BRIGHT, (2, 2): GOLD_HIGHLIGHT,
    }
    stamp_4_corners(img, corner)
    return img


def draw_crest_banner(img, ox, oy, mode):
    """52x34 medieval banner + laurel wreath crest in warm bronze."""
    leaf_coords = [
        (4, 14), (5, 13), (5, 15), (6, 17), (7, 19), (9, 21), (11, 23), (14, 24),
        (5, 10), (7, 8), (9, 7), (12, 6), (7, 12), (8, 15), (10, 18), (13, 21),
        (16, 25), (18, 25),
    ]
    for lx, ly in leaf_coords:
        col = CREST_LIGHT if ly < 16 else CREST_MID
        for dx, dy in [(0, 0), (1, 0), (0, 1)]:
            px(img, ox + lx + dx, oy + ly + dy, col)
            px(img, ox + 51 - lx - dx, oy + ly + dy, col)

    hline(img, ox + 17, ox + 34, oy + 6, CREST_LIGHT)
    hline(img, ox + 17, ox + 34, oy + 7, CREST_DIM)
    vline(img, ox + 19, oy + 4, oy + 25, CREST_MID)
    vline(img, ox + 32, oy + 4, oy + 25, CREST_MID)

    for y in range(8, 28):
        for x in range(21, 31):
            if y >= 24 and abs(x - 25.5) < (y - 23):
                continue
            if x == 21 or x == 30 or y == 8:
                px(img, ox + x, oy + y, CREST_LIGHT)
            elif x in (25, 26) and mode == "kingdom":
                px(img, ox + x, oy + y, GOLD_LIGHT)
            elif x in (25, 26) and mode == "crime":
                px(img, ox + x, oy + y, c("#A3423C", 225))
            else:
                px(img, ox + x, oy + y, CREST_MID if (x + y) % 3 != 0 else CREST_DIM)

    if mode == "kingdom":
        for x in range(23, 29):
            px(img, ox + x, oy + 15, GOLD_BRIGHT)
        for x in (23, 25, 28):
            px(img, ox + x, oy + 13, GOLD_HIGHLIGHT)
            px(img, ox + x, oy + 14, GOLD_BRIGHT)
    elif mode == "crime":
        hline(img, ox + 23, ox + 28, oy + 12, GOLD_LIGHT)
        vline(img, ox + 25, oy + 11, oy + 17, GOLD_LIGHT)
        px(img, ox + 23, oy + 14, GOLD_BRIGHT)
        px(img, ox + 28, oy + 14, GOLD_BRIGHT)


def generate_ornaments():
    """192x96 ornaments sheet tracked in cinematic_layout.json (zero blue)."""
    img = new_img(192, 96)

    # 1. Warm topaz-gold diamond stud (0, 0, 9, 9)
    for y in range(9):
        dy = abs(y - 4)
        for x in range(9):
            dx = abs(x - 4)
            d = dx + dy
            if d <= 1:
                px(img, x, y, ACCENT_WHITE if d == 0 else ACCENT_GLOW)
            elif d == 2:
                px(img, x, y, ACCENT_BRIGHT)
            elif d == 3:
                px(img, x, y, GOLD_LIGHT if y <= 4 else GOLD_MID)
            elif d == 4:
                px(img, x, y, OBSIDIAN)

    # 2. Gold diamond divider finial (10, 0, 7, 7)
    for y in range(7):
        dy = abs(y - 3)
        for x in range(7):
            dx = abs(x - 3)
            d = dx + dy
            if d == 0:
                px(img, 10 + x, y, GOLD_HIGHLIGHT)
            elif d == 1:
                px(img, 10 + x, y, GOLD_BRIGHT)
            elif d == 2:
                px(img, 10 + x, y, GOLD_MID)
            elif d == 3:
                px(img, 10 + x, y, BRONZE_DARK)

    # 3. Warm gold NEW sparkle pip (18, 0, 7, 7)
    for i in range(7):
        px(img, 18 + 3, i, ACCENT_BRIGHT if abs(i - 3) <= 2 else ACCENT_MID)
        px(img, 18 + i, 3, ACCENT_BRIGHT if abs(i - 3) <= 2 else ACCENT_MID)
    px(img, 18 + 3, 3, ACCENT_WHITE)
    for dx, dy in [(2, 2), (4, 2), (2, 4), (4, 4)]:
        px(img, 18 + dx, dy, GOLD_HIGHLIGHT)

    # 4. Keycap badge (0, 12, 16, 14) - 4px nine-slice
    kx, ky, kw, kh = 0, 12, 16, 14
    fill_rect(img, kx + 2, ky + 2, kx + kw - 2, ky + kh - 2, KEYCAP_BG)
    fill_rect(img, kx + 2, ky + 2, kx + kw - 2, ky + kh - 3, KEYCAP_INNER)
    hline(img, kx + 1, kx + kw - 2, ky, OBSIDIAN)
    hline(img, kx + 1, kx + kw - 2, ky + kh - 1, OBSIDIAN)
    vline(img, kx, ky + 1, ky + kh - 2, OBSIDIAN)
    vline(img, kx + kw - 1, ky + 1, ky + kh - 2, OBSIDIAN)
    hline(img, kx + 1, kx + kw - 2, ky + 1, KEYCAP_RIM_LIGHT)
    hline(img, kx + 1, kx + kw - 2, ky + kh - 2, KEYCAP_RIM_DARK)
    vline(img, kx + 1, ky + 1, ky + kh - 2, KEYCAP_RIM_MID)
    vline(img, kx + kw - 2, ky + 1, ky + kh - 2, KEYCAP_RIM_MID)
    px(img, kx, ky, TRANSPARENT)
    px(img, kx + kw - 1, ky, TRANSPARENT)
    px(img, kx, ky + kh - 1, TRANSPARENT)
    px(img, kx + kw - 1, ky + kh - 1, TRANSPARENT)

    # 5. Scrollbar track (18, 12, 10, 32)
    tx, ty, tw, th = 18, 12, 10, 32
    fill_rect(img, tx + 1, ty + 1, tx + tw - 1, ty + th - 1, SCROLL_TRACK_BG)
    hline(img, tx, tx + tw - 1, ty, OBSIDIAN)
    hline(img, tx, tx + tw - 1, ty + th - 1, OBSIDIAN)
    vline(img, tx, ty, ty + th - 1, OBSIDIAN)
    vline(img, tx + tw - 1, ty, ty + th - 1, OBSIDIAN)
    vline(img, tx + 1, ty + 1, ty + th - 2, BRONZE_DARK)
    vline(img, tx + tw - 2, ty + 1, ty + th - 2, BRONZE_DARK)

    # 6-7. Scrollbar thumb idle (30, 12, 8, 24) & hover (40, 12, 8, 24)
    for ox, base_col, hi_col in [(30, SCROLL_THUMB_IDLE, SCROLL_THUMB_HI),
                                 (40, SCROLL_THUMB_HOVER, SCROLL_THUMB_HOVER_HI)]:
        for y in range(24):
            sy = 12 + y
            px(img, ox, sy, OBSIDIAN)
            px(img, ox + 7, sy, OBSIDIAN)
            if y == 0 or y == 23:
                hline(img, ox + 1, ox + 6, sy, OBSIDIAN)
            elif y == 1:
                hline(img, ox + 1, ox + 6, sy, hi_col)
            elif y == 22:
                hline(img, ox + 1, ox + 6, sy, SCROLL_THUMB_EDGE)
            else:
                px(img, ox + 1, sy, hi_col)
                for rx in range(2, 6):
                    px(img, ox + rx, sy, base_col)
                px(img, ox + 6, sy, SCROLL_THUMB_EDGE)

    # 8-11. Scroll arrows (10x10 each)
    arrows = [(50, 12, True, False), (60, 12, True, True), (50, 24, False, False), (60, 24, False, True)]
    for ax, ay, is_up, hovered in arrows:
        fill_rect(img, ax + 1, ay + 1, ax + 9, ay + 9, UMBER_SOFT if hovered else HEADER_BG)
        hline(img, ax, ax + 9, ay, OBSIDIAN)
        hline(img, ax, ax + 9, ay + 9, OBSIDIAN)
        vline(img, ax, ay, ay + 9, OBSIDIAN)
        vline(img, ax + 9, ay, ay + 9, OBSIDIAN)
        rim = GOLD_BRIGHT if hovered else GOLD_MID
        hline(img, ax + 1, ax + 8, ay + 1, rim)
        hline(img, ax + 1, ax + 8, ay + 8, BRONZE_DARK)
        vline(img, ax + 1, ay + 1, ay + 8, rim)
        vline(img, ax + 8, ay + 1, ay + 8, BRONZE_DARK)
        chev = GOLD_HIGHLIGHT if hovered else GOLD_LIGHT
        pts = ([(4, 3), (5, 3), (3, 4), (4, 4), (5, 4), (6, 4), (2, 5), (3, 5), (6, 5), (7, 5), (2, 6), (7, 6)]
               if is_up else
               [(2, 3), (7, 3), (2, 4), (3, 4), (6, 4), (7, 4), (3, 5), (4, 5), (5, 5), (6, 5), (4, 6), (5, 6)])
        for dx, dy in pts:
            px(img, ax + dx, ay + dy, chev)

    # 12-16. Progress bars (72, y, 48, 6) - copper-amber replaces bar_cyan
    bars = [
        (0, c("#2A1F18"), c("#1B1410"), BRONZE_MID),
        (7, READY_BRIGHT, READY_MID, READY_DARK),
        (14, GOLD_HIGHLIGHT, GOLD_LIGHT, GOLD_MID),
        (21, COPPER_TOP, COPPER_MID, COPPER_DARK),
        (28, AMBER_BRIGHT, AMBER_MID, BRONZE_DARK),
    ]
    for by, top_c, mid_c, bot_c in bars:
        bx = 72
        hline(img, bx + 1, bx + 46, by, OBSIDIAN)
        hline(img, bx + 1, bx + 46, by + 5, OBSIDIAN)
        vline(img, bx, by + 1, by + 4, OBSIDIAN)
        vline(img, bx + 47, by + 1, by + 4, OBSIDIAN)
        hline(img, bx + 1, bx + 46, by + 1, top_c)
        hline(img, bx + 1, bx + 46, by + 2, mid_c)
        hline(img, bx + 1, bx + 46, by + 3, mid_c)
        hline(img, bx + 1, bx + 46, by + 4, bot_c)

    # 17. Reward 18x18 slot frame (124, 0, 18, 18)
    sx, sy = 124, 0
    fill_rect(img, sx + 2, sy + 2, sx + 16, sy + 16, c("#D8C59F"))
    hline(img, sx, sx + 17, sy, BRONZE_SHADOW)
    hline(img, sx, sx + 17, sy + 17, BRONZE_SHADOW)
    vline(img, sx, sy, sy + 17, BRONZE_SHADOW)
    vline(img, sx + 17, sy, sy + 17, BRONZE_SHADOW)
    hline(img, sx + 1, sx + 16, sy + 1, BRONZE_MID)
    hline(img, sx + 1, sx + 16, sy + 16, GOLD_LIGHT)
    vline(img, sx + 1, sy + 1, sy + 16, BRONZE_MID)
    vline(img, sx + 16, sy + 1, sy + 16, GOLD_LIGHT)

    # 18-20. Medieval crests (52x34)
    draw_crest_banner(img, 0, 48, "default")
    draw_crest_banner(img, 56, 48, "kingdom")
    draw_crest_banner(img, 112, 48, "crime")

    return img


# --- 32x32 Pixel-Art Engine ---------------------------------------------------------------------

class Layer32:
    """32x32 pixel-art rasterizer with ramp shading, SDF strokes, and crisp 4-connected outlines."""

    def __init__(self):
        self.buf = [[TRANSPARENT for _ in range(32)] for _ in range(32)]

    def set(self, x, y, col, erase=False):
        ix, iy = int(x), int(y)
        if 0 <= ix < 32 and 0 <= iy < 32 and (erase or col[3] > 0):
            self.buf[iy][ix] = col

    def get(self, x, y):
        if 0 <= x < 32 and 0 <= y < 32:
            return self.buf[y][x]
        return TRANSPARENT

    def hline(self, x0, x1, y, col):
        lo, hi = min(int(x0), int(x1)), max(int(x0), int(x1))
        erase = col[3] == 0
        for px_ in range(lo, hi + 1):
            self.set(px_, y, col, erase=erase)

    def vline(self, x, y0, y1, col):
        lo, hi = min(int(y0), int(y1)), max(int(y0), int(y1))
        erase = col[3] == 0
        for py in range(lo, hi + 1):
            self.set(x, py, col, erase=erase)

    def box(self, x, y, w, h, col):
        erase = col[3] == 0
        for py in range(y, y + h):
            for px_ in range(x, x + w):
                self.set(px_, py, col, erase=erase)

    def rbox(self, x, y, w, h, r, col):
        erase = col[3] == 0
        for py in range(y, y + h):
            for px_ in range(x, x + w):
                dx = max(0, (x + r) - px_, px_ - (x + w - 1 - r))
                dy = max(0, (y + r) - py, py - (y + h - 1 - r))
                if dx * dx + dy * dy <= r * r + 0.25:
                    self.set(px_, py, col, erase=erase)

    def shaded_rbox(self, x, y, w, h, r, ramp):
        deep, dark, mid, light, peak = ramp
        self.rbox(x, y, w, h, r, mid)
        for py in range(y, y + h):
            for px_ in range(x, x + w):
                if self.get(px_, py)[3] == 0:
                    continue
                if py == y or px_ == x:
                    self.set(px_, py, light)
                elif py == y + h - 1 or px_ == x + w - 1:
                    self.set(px_, py, dark)
                elif px_ + py <= x + y + 2 and (py == y + 1 or px_ == x + 1):
                    self.set(px_, py, peak)
                elif px_ >= x + w - 2 and py >= y + h - 2:
                    self.set(px_, py, deep)

    def shaded_box(self, x, y, w, h, ramp):
        self.shaded_rbox(x, y, w, h, 0, ramp)

    def disc(self, cx, cy, r, col):
        r2 = (r + 0.15) ** 2
        for py in range(max(0, int(cy - r - 1)), min(32, int(cy + r + 2))):
            for px_ in range(max(0, int(cx - r - 1)), min(32, int(cx + r + 2))):
                if (px_ - cx) ** 2 + (py - cy) ** 2 <= r2:
                    self.set(px_, py, col)

    def ellipse(self, cx, cy, rx, ry, col):
        for py in range(max(0, int(cy - ry - 1)), min(32, int(cy + ry + 2))):
            for px_ in range(max(0, int(cx - rx - 1)), min(32, int(cx + rx + 2))):
                if ((px_ - cx) / max(0.5, rx)) ** 2 + ((py - cy) / max(0.5, ry)) ** 2 <= 1.04:
                    self.set(px_, py, col)

    def shaded_disc(self, cx, cy, r, ramp):
        deep, dark, mid, light, peak = ramp
        r2 = (r + 0.15) ** 2
        for py in range(max(0, int(cy - r - 1)), min(32, int(cy + r + 2))):
            for px_ in range(max(0, int(cx - r - 1)), min(32, int(cx + r + 2))):
                d2 = (px_ - cx) ** 2 + (py - cy) ** 2
                if d2 <= r2:
                    nx = (px_ - cx) / max(1.0, r)
                    ny = (py - cy) / max(1.0, r)
                    lit = -0.58 * nx - 0.58 * ny
                    if math.sqrt(d2) > r - 1.1 and lit < -0.15:
                        col = deep
                    elif lit > 0.62 and (px_ - cx + r * 0.35) ** 2 + (py - cy + r * 0.35) ** 2 <= max(1.5, (r * 0.36) ** 2):
                        col = peak
                    elif lit > 0.18:
                        col = light
                    elif lit > -0.24:
                        col = mid
                    else:
                        col = dark
                    self.set(px_, py, col)

    def shaded_ellipse(self, cx, cy, rx, ry, ramp):
        deep, dark, mid, light, peak = ramp
        for py in range(max(0, int(cy - ry - 1)), min(32, int(cy + ry + 2))):
            for px_ in range(max(0, int(cx - rx - 1)), min(32, int(cx + rx + 2))):
                nx = (px_ - cx) / max(0.5, rx)
                ny = (py - cy) / max(0.5, ry)
                d = nx * nx + ny * ny
                if d <= 1.04:
                    lit = -0.58 * nx - 0.58 * ny
                    if d > 0.72 and lit < -0.15:
                        col = deep
                    elif d < 0.32 and lit > 0.32:
                        col = peak
                    elif lit > 0.18:
                        col = light
                    elif lit > -0.25:
                        col = mid
                    else:
                        col = dark
                    self.set(px_, py, col)

    def ring(self, cx, cy, r_out, r_in, col):
        for py in range(max(0, int(cy - r_out - 1)), min(32, int(cy + r_out + 2))):
            for px_ in range(max(0, int(cx - r_out - 1)), min(32, int(cx + r_out + 2))):
                d = math.hypot(px_ - cx, py - cy)
                if r_in - 0.2 <= d <= r_out + 0.15:
                    self.set(px_, py, col)

    def shaded_ring(self, cx, cy, r_out, r_in, ramp):
        deep, dark, mid, light, peak = ramp
        for py in range(max(0, int(cy - r_out - 1)), min(32, int(cy + r_out + 2))):
            for px_ in range(max(0, int(cx - r_out - 1)), min(32, int(cx + r_out + 2))):
                d = math.hypot(px_ - cx, py - cy)
                if r_in - 0.2 <= d <= r_out + 0.15:
                    nx = (px_ - cx) / max(1.0, r_out)
                    ny = (py - cy) / max(1.0, r_out)
                    lit = -0.58 * nx - 0.58 * ny
                    col = peak if lit > 0.55 else light if lit > 0.15 else mid if lit > -0.25 else dark if lit > -0.5 else deep
                    self.set(px_, py, col)

    def line(self, x0, y0, x1, y1, col, thickness=2):
        radius = (thickness - 1) * 0.5 + 0.35
        vx, vy = x1 - x0, y1 - y0
        l2 = vx * vx + vy * vy
        minx = max(0, int(min(x0, x1) - thickness - 1))
        maxx = min(31, int(max(x0, x1) + thickness + 1))
        miny = max(0, int(min(y0, y1) - thickness - 1))
        maxy = min(31, int(max(y0, y1) + thickness + 1))
        for py in range(miny, maxy + 1):
            for px_ in range(minx, maxx + 1):
                if l2 == 0:
                    d = math.hypot(px_ - x0, py - y0)
                else:
                    t = max(0.0, min(1.0, ((px_ - x0) * vx + (py - y0) * vy) / l2))
                    d = math.hypot(px_ - (x0 + t * vx), py - (y0 + t * vy))
                if d <= radius:
                    self.set(px_, py, col)

    def poly(self, pts, col):
        n = len(pts)
        minx = max(0, int(min(p[0] for p in pts)) - 1)
        maxx = min(31, int(max(p[0] for p in pts)) + 1)
        miny = max(0, int(min(p[1] for p in pts)) - 1)
        maxy = min(31, int(max(p[1] for p in pts)) + 1)
        for py in range(miny, maxy + 1):
            y = py + 0.15
            nodes = []
            j = n - 1
            for i in range(n):
                xi, yi = pts[i]
                xj, yj = pts[j]
                if (yi < y <= yj) or (yj < y <= yi):
                    nodes.append(xi + (y - yi) / (yj - yi) * (xj - xi))
                j = i
            nodes.sort()
            for k in range(0, len(nodes) - 1, 2):
                x_s = max(minx, int(math.ceil(nodes[k] - 0.5)))
                x_e = min(maxx, int(math.floor(nodes[k + 1] + 0.5)))
                for px_ in range(x_s, x_e + 1):
                    self.set(px_, py, col)

    def heart(self, cx, cy, rx, ry, ramp):
        deep, dark, mid, light, peak = ramp
        for py in range(1, 31):
            for px_ in range(1, 31):
                nx = (px_ - cx) / rx
                ny = -(py - cy) / ry + 0.15
                val = (nx * nx + ny * ny - 1.0) ** 3 - nx * nx * (ny ** 3)
                if val <= 0.0:
                    lit = -0.5 * nx + 0.5 * ny
                    if nx < -0.18 and ny > 0.28 and nx * nx + (ny - 0.45) ** 2 < 0.22:
                        col = peak
                    elif lit > 0.18:
                        col = light
                    elif lit > -0.25:
                        col = mid
                    elif val > -0.14:
                        col = deep
                    else:
                        col = dark
                    self.set(px_, py, col)

    def star(self, cx, cy, r_out, r_in, points, ramp, rot=-math.pi / 2):
        pts = []
        for i in range(points * 2):
            ang = rot + i * math.pi / points
            r = r_out if i % 2 == 0 else r_in
            pts.append((cx + math.cos(ang) * r, cy + math.sin(ang) * r))
        self.poly(pts, ramp[2])
        for py in range(1, 31):
            for px_ in range(1, 31):
                if self.get(px_, py)[3] > 0:
                    if (px_ - cx) + (py - cy) < -1.5:
                        self.set(px_, py, ramp[3] if math.hypot(px_ - cx, py - cy) > r_in * 0.6 else ramp[4])
                    elif (px_ - cx) + (py - cy) > r_out * 0.45:
                        self.set(px_, py, ramp[1])

    def diamond(self, cx, cy, rx, ry, ramp):
        self.poly([(cx, cy - ry), (cx + rx, cy), (cx, cy + ry), (cx - rx, cy)], ramp[2])
        self.poly([(cx, cy - ry), (cx, cy), (cx - rx, cy)], ramp[4])
        self.poly([(cx, cy - ry), (cx + rx, cy), (cx, cy)], ramp[3])
        self.poly([(cx, cy), (cx + rx, cy), (cx, cy + ry)], ramp[1])

    def outline(self, col=IC_OUTLINE, mode=4):
        src = [row[:] for row in self.buf]
        offsets = [(-1, 0), (1, 0), (0, -1), (0, 1)]
        if mode == 8:
            offsets += [(-1, -1), (1, -1), (-1, 1), (1, 1)]
        for y in range(32):
            for x in range(32):
                if src[y][x][3] == 0:
                    for dx, dy in offsets:
                        nx, ny = x + dx, y + dy
                        if 0 <= nx < 32 and 0 <= ny < 32 and src[ny][nx][3] > 0:
                            self.buf[y][x] = col
                            break
        return self

    def merge(self, other):
        for y in range(32):
            for x in range(32):
                col = other.buf[y][x]
                if col[3] > 0:
                    self.buf[y][x] = col
        return self

    def draw_into(self, atlas, col_idx, row_idx):
        ox, oy = col_idx * 32, row_idx * 32
        for y in range(32):
            for x in range(32):
                c_ = self.buf[y][x]
                if c_[3] > 0:
                    atlas.putpixel((ox + x, oy + y), c_)


def icon_compose(*layers, mode=4):
    out = Layer32()
    for fn in layers:
        l = Layer32()
        fn(l)
        l.outline(IC_OUTLINE, mode=mode)
        out.merge(l)
    return out


def draw_scroll(l, x, y, w, h, seal_ramp=None):
    l.shaded_box(x + 2, y + 3, w - 4, h - 6, R_PAPER)
    l.shaded_rbox(x, y, w, 5, 2, R_PAPER)
    l.box(x + 1, y + 1, 2, 3, R_GOLD[2])
    l.box(x + w - 3, y + 1, 2, 3, R_GOLD[2])
    l.shaded_rbox(x, y + h - 5, w, 5, 2, R_PAPER)
    l.box(x + 1, y + h - 4, 2, 3, R_GOLD[2])
    l.box(x + w - 3, y + h - 4, 2, 3, R_GOLD[2])
    l.hline(x + 3, x + w - 4, y + 4, R_PAPER[0])
    l.hline(x + 3, x + w - 4, y + h - 5, R_PAPER[0])
    if seal_ramp:
        l.shaded_disc(x + w - 5, y + h - 7, 3.5, seal_ramp)


def draw_speech_bubble(l, x, y, w, h, ramp, tail="left", dots=True, dot_col=IC_INK):
    l.shaded_rbox(x, y, w, h, 4, ramp)
    if tail == "left":
        l.poly([(x + 4, y + h - 1), (x + 11, y + h - 1), (x + 3, y + h + 5)], ramp[1])
        l.poly([(x + 5, y + h - 2), (x + 10, y + h - 2), (x + 4, y + h + 3)], ramp[2])
    else:
        l.poly([(x + w - 11, y + h - 1), (x + w - 4, y + h - 1), (x + w - 3, y + h + 5)], ramp[1])
        l.poly([(x + w - 10, y + h - 2), (x + w - 5, y + h - 2), (x + w - 4, y + h + 3)], ramp[2])
    if dots:
        cy, cx = y + h // 2, x + w // 2
        step = max(4, w // 5)
        for dx in (-step, 0, step):
            l.box(cx + dx - 1, cy - 1, 2, 2, dot_col)


def draw_sword(l, x0, y0, x1, y1, blade_ramp=R_PEWTER, hilt_ramp=R_GOLD):
    dx, dy = x1 - x0, y1 - y0
    mx, my = x0 + dx * 0.25, y0 + dy * 0.25
    l.line(mx, my, x1, y1, blade_ramp[2], 4)
    l.line(mx - 0.7, my - 0.7, x1 - 0.7, y1 - 0.7, blade_ramp[4], 1.6)
    l.line(mx + 0.7, my + 0.7, x1 + 0.7, y1 + 0.7, blade_ramp[1], 1.6)
    l.line(x0, y0, mx, my, R_LEATHER[1], 2.5)
    l.shaded_disc(x0, y0, 2.2, hilt_ramp)
    px_, py_ = -dy, dx
    plen = max(1.0, math.hypot(px_, py_))
    ux, uy = px_ / plen * 4.5, py_ / plen * 4.5
    l.line(mx - ux, my - uy, mx + ux, my + uy, hilt_ramp[3], 2.5)


def draw_shield(l, cx=16, cy=16, rx=10, ry=12, outer_ramp=R_GOLD, inner_ramp=R_PEWTER):
    def pts(sx, sy):
        return [
            (cx - sx, cy - sy + 1), (cx, cy - sy - 1), (cx + sx, cy - sy + 1),
            (cx + sx - 1, cy + sy * 0.2), (cx, cy + sy), (cx - sx + 1, cy + sy * 0.2),
        ]
    l.poly(pts(rx, ry), outer_ramp[2])
    l.poly(pts(rx - 2.5, ry - 2.5), inner_ramp[2])
    for py in range(max(1, int(cy - ry)), min(31, int(cy + ry))):
        for px_ in range(max(1, int(cx - rx)), cx):
            col = l.get(px_, py)
            if col == inner_ramp[2]:
                l.set(px_, py, inner_ramp[3])
            elif col == outer_ramp[2] and py < cy:
                l.set(px_, py, outer_ramp[4])


def generate_icons():
    """256x256 (8x8 grid of crisp 32x32 medieval quest icons, zero blue)."""
    atlas = new_img(256, 256)
    painters = {}

    def reg(col, row):
        def deco(fn):
            painters[(col, row)] = fn
            return fn
        return deco

    # --- Row 0: Core Quest & Checkbox Icons -----------------------------------------------------
    @reg(0, 0)  # SCROLL_CREST
    def _():
        def p(l):
            draw_scroll(l, 5, 4, 20, 24, seal_ramp=R_RUBY)
            l.hline(9, 19, 12, IC_INK)
            l.hline(9, 18, 16, IC_INK)
            l.hline(9, 15, 20, IC_INK)
        return icon_compose(p)

    @reg(1, 0)  # OBJECTIVES
    def _():
        def p(l):
            l.shaded_rbox(5, 4, 22, 24, 2, R_PAPER)
            for ry in (9, 15, 21):
                l.box(8, ry, 3, 3, R_BRONZE[1])
                l.hline(13, 23, ry + 1, IC_INK)
            l.box(9, 10, 1, 1, R_EMERALD[3])
        return icon_compose(p)

    @reg(2, 0)  # REWARDS_GIFT
    def _():
        def p(l):
            l.shaded_rbox(5, 11, 22, 16, 2, R_RUBY)
            l.shaded_rbox(4, 9, 24, 5, 1, R_RUBY)
            l.box(14, 9, 4, 18, R_GOLD[3])
            l.hline(5, 26, 14, R_RUBY[0])
            l.ring(13, 6, 3.0, 1.2, R_GOLD[3])
            l.ring(19, 6, 3.0, 1.2, R_GOLD[3])
            l.shaded_disc(16, 8, 2, R_GOLD)
        return icon_compose(p)

    @reg(3, 0)  # CHECK
    def _():
        def p(l):
            l.shaded_disc(16, 16, 10.5, R_EMERALD)
            l.line(10, 16, 14, 21, R_PAPER[4], 3.0)
            l.line(14, 21, 22, 11, R_PAPER[4], 3.0)
        return icon_compose(p)

    @reg(4, 0)  # CROSS
    def _():
        def p(l):
            l.shaded_disc(16, 16, 10.5, R_RUBY)
            l.line(11, 11, 21, 21, R_PAPER[4], 3.0)
            l.line(21, 11, 11, 21, R_PAPER[4], 3.0)
        return icon_compose(p)

    @reg(5, 0)  # BOX_EMPTY (crisp at 10px!)
    def _():
        def p(l):
            l.shaded_rbox(5, 5, 22, 22, 2, R_BRONZE)
            l.box(8, 8, 16, 16, R_PAPER[3])
            l.box(9, 9, 14, 14, R_PAPER[4])
        return icon_compose(p)

    @reg(6, 0)  # BOX_CHECKED
    def _():
        def p(l):
            l.shaded_rbox(5, 5, 22, 22, 2, R_EMERALD)
            l.line(10, 16, 14, 21, R_PAPER[4], 3.0)
            l.line(14, 21, 22, 10, R_PAPER[4], 3.0)
        return icon_compose(p)

    @reg(7, 0)  # BOX_FAILED
    def _():
        def p(l):
            l.shaded_rbox(5, 5, 22, 22, 2, R_RUBY)
            l.line(10, 10, 22, 22, R_PAPER[4], 3.0)
            l.line(22, 10, 10, 22, R_PAPER[4], 3.0)
        return icon_compose(p)

    # --- Row 1: Villager Header & Context Badges ------------------------------------------------
    @reg(0, 1)  # PROFESSION (forge hammer)
    def _():
        def p(l):
            l.line(7, 25, 21, 11, R_WOOD[2], 3)
            l.shaded_rbox(14, 5, 13, 8, 1, R_PEWTER)
            l.box(16, 6, 2, 6, R_GOLD[3])
        return icon_compose(p)

    @reg(1, 1)  # HEART
    def _():
        return icon_compose(lambda l: l.heart(16, 16, 10, 10, R_RUBY))

    @reg(2, 1)  # SETTLEMENT (banner house crest)
    def _():
        def p(l):
            l.shaded_box(7, 15, 18, 12, R_PAPER)
            l.shaded_box(13, 19, 6, 8, R_WOOD)
            l.poly([(5, 16), (16, 6), (27, 16)], R_RUBY[2])
            l.line(6, 15, 16, 6, R_RUBY[4], 2)
        return icon_compose(p)

    @reg(3, 1)  # REPUTATION (heraldic shield & star)
    def _():
        def p(l):
            draw_shield(l, outer_ramp=R_GOLD, inner_ramp=R_VERDIGRIS)
            l.star(16, 15, 5, 2, 5, R_GOLD)
        return icon_compose(p)

    @reg(4, 1)  # KINGDOM (royal crown)
    def _():
        def p(l):
            l.poly([(4, 23), (3, 10), (9, 16), (16, 7), (23, 16), (29, 10), (28, 23)], R_GOLD[2])
            l.shaded_rbox(4, 21, 24, 5, 1, R_GOLD)
            l.shaded_disc(16, 17, 2.2, R_RUBY)
            l.disc(16, 7, 1.5, R_GOLD[4])
        return icon_compose(p)

    @reg(5, 1)  # CRIME (justice scales)
    def _():
        def p(l):
            l.box(14, 5, 4, 21, R_GOLD[2])
            l.shaded_rbox(9, 25, 14, 4, 1, R_BRONZE)
            l.line(5, 8, 27, 8, R_GOLD[3], 2.5)
            l.line(7, 9, 4, 18, R_PEWTER[3], 1.2)
            l.line(7, 9, 10, 18, R_PEWTER[3], 1.2)
            l.shaded_rbox(3, 18, 8, 4, 2, R_GOLD)
            l.line(25, 9, 22, 18, R_PEWTER[3], 1.2)
            l.line(25, 9, 28, 18, R_PEWTER[3], 1.2)
            l.shaded_rbox(21, 18, 8, 4, 2, R_GOLD)
        return icon_compose(p)

    @reg(6, 1)  # TITLE_STAR
    def _():
        return icon_compose(lambda l: l.star(16, 16, 11, 4.8, 5, R_GOLD))

    @reg(7, 1)  # COMPASS (zero blue)
    def _():
        def p(l):
            l.shaded_disc(16, 16, 11, R_GOLD)
            l.shaded_disc(16, 16, 8, R_PAPER)
            l.poly([(16, 8), (19, 16), (13, 16)], R_RUBY[2])
            l.poly([(16, 24), (19, 16), (13, 16)], R_PEWTER[2])
            l.disc(16, 16, 1.5, R_GOLD[4])
        return icon_compose(p)

    # --- Row 2: Objective Categories ------------------------------------------------------------
    @reg(0, 2)  # OBJ_COMBAT
    def _():
        return icon_compose(lambda l: draw_sword(l, 6, 26, 25, 7, R_PEWTER, R_GOLD))

    @reg(1, 2)  # OBJ_TALK
    def _():
        return icon_compose(lambda l: draw_speech_bubble(l, 5, 6, 22, 15, R_PAPER, tail="left", dots=True))

    @reg(2, 2)  # OBJ_EXPLORE
    def _():
        def p(l):
            l.poly([(16, 28), (7, 15), (7, 8), (16, 4), (25, 8), (25, 15)], R_RUBY[2])
            l.shaded_disc(16, 12, 9, R_RUBY)
            l.shaded_disc(16, 12, 4, R_PAPER)
        return icon_compose(p)

    @reg(3, 2)  # OBJ_GATHER (pickaxe)
    def _():
        def handle(l):
            l.line(5, 26, 23, 8, R_WOOD[2], 3)
        def head(l):
            l.poly([(11, 5), (21, 5), (27, 11), (27, 21), (24, 19), (23, 12), (19, 9), (12, 8)], R_PEWTER[2])
            l.shaded_box(20, 7, 4, 4, R_PEWTER)
        return icon_compose(handle, head)

    @reg(4, 2)  # OBJ_ESCORT (travel boots)
    def _():
        def p(l):
            l.shaded_rbox(7, 6, 9, 14, 1, R_LEATHER)
            l.shaded_rbox(7, 18, 16, 6, 2, R_LEATHER)
            l.box(7, 23, 16, 3, R_CHARCOAL[1])
            l.box(7, 6, 9, 3, R_GOLD[2])
        return icon_compose(p)

    @reg(5, 2)  # OBJ_CRAFT (anvil)
    def _():
        def p(l):
            l.shaded_rbox(5, 10, 22, 5, 1, R_PEWTER)
            l.poly([(3, 11), (9, 11), (9, 14), (4, 13)], R_PEWTER[3])
            l.box(11, 15, 10, 6, R_CHARCOAL[2])
            l.shaded_rbox(6, 21, 20, 5, 1, R_PEWTER)
        return icon_compose(p)

    @reg(6, 2)  # OBJ_DEFEND (shield)
    def _():
        return icon_compose(lambda l: draw_shield(l, outer_ramp=R_GOLD, inner_ramp=R_PEWTER))

    @reg(7, 2)  # OBJ_TIME (deadline pocket clock)
    def _():
        def p(l):
            l.box(14, 3, 4, 3, R_GOLD[3])
            l.shaded_disc(16, 17, 10, R_GOLD)
            l.shaded_disc(16, 17, 7, R_PAPER)
            l.line(16, 17, 16, 12, IC_INK, 2)
            l.line(16, 17, 20, 19, R_RUBY[2], 2)
        return icon_compose(p)

    # --- Row 3: Status, Currency, Rewards, States -----------------------------------------------
    @reg(0, 3)  # XP_STAR (vibrant emerald gem star)
    def _():
        def p(l):
            l.star(16, 16, 11, 4.5, 4, R_EMERALD)
            l.disc(16, 16, 3.0, R_EMERALD[4])
        return icon_compose(p)

    @reg(1, 3)  # COIN
    def _():
        def p(l):
            l.shaded_disc(16, 16, 10, R_GOLD)
            l.ring(16, 16, 7.5, 6.2, R_GOLD[1])
            l.box(14, 11, 4, 10, R_GOLD[4])
        return icon_compose(p)

    @reg(2, 3)  # READY_STAR
    def _():
        def p(l):
            l.star(16, 16, 11, 4.5, 4, R_AMBER)
            l.disc(16, 16, 3.0, R_GOLD[4])
        return icon_compose(p)

    @reg(3, 3)  # PAUSED
    def _():
        def p(l):
            l.shaded_rbox(7, 6, 7, 20, 2, R_AMBER)
            l.shaded_rbox(18, 6, 7, 20, 2, R_AMBER)
        return icon_compose(p)

    @reg(4, 3)  # LOCKED
    def _():
        def p(l):
            l.ring(16, 12, 6, 3.3, R_PEWTER[3])
            l.shaded_rbox(7, 13, 18, 14, 2, R_GOLD)
            l.disc(16, 18, 2.0, IC_OUTLINE)
            l.box(15, 19, 2, 4, IC_OUTLINE)
        return icon_compose(p)

    @reg(5, 3)  # CHAIN
    def _():
        def l1(l):
            l.shaded_ring(12, 20, 6, 3.2, R_PEWTER)
        def l2(l):
            l.shaded_ring(20, 12, 6, 3.2, R_GOLD)
        return icon_compose(l1, l2)

    @reg(6, 3)  # BRANCH_FORK
    def _():
        def p(l):
            l.line(7, 16, 16, 16, R_GOLD[3], 3)
            l.line(15, 16, 22, 9, R_GOLD[3], 2.5)
            l.line(15, 16, 22, 23, R_GOLD[2], 2.5)
            l.poly([(20, 6), (26, 6), (26, 12)], R_GOLD[4])
            l.poly([(20, 26), (26, 26), (26, 20)], R_AMBER[3])
        return icon_compose(p)

    @reg(7, 3)  # WARNING
    def _():
        def p(l):
            l.poly([(16, 4), (28, 26), (4, 26)], R_AMBER[2])
            l.poly([(16, 7), (25, 24), (7, 24)], R_AMBER[3])
            l.box(15, 11, 2, 8, IC_OUTLINE)
            l.box(15, 21, 2, 2, IC_OUTLINE)
        return icon_compose(p)

    # --- Row 4: Navigation Tabs & Action Icons --------------------------------------------------
    @reg(0, 4)  # TAB_QUESTS (active scroll)
    def _():
        def p(l):
            draw_scroll(l, 5, 4, 20, 24, seal_ramp=R_GOLD)
            l.hline(9, 19, 12, IC_INK)
            l.hline(9, 17, 16, IC_INK)
        return icon_compose(p)

    @reg(1, 4)  # TAB_OPPORTUNITIES (sparkling scroll/star)
    def _():
        def s(l):
            draw_scroll(l, 4, 5, 18, 22)
            l.hline(8, 17, 13, IC_INK)
        def st(l):
            l.star(22, 10, 6, 2.3, 4, R_AMBER)
        return icon_compose(s, st)

    @reg(2, 4)  # TAB_JOURNAL (bound leather journal)
    def _():
        def p(l):
            l.shaded_rbox(6, 4, 20, 24, 2, R_LEATHER)
            l.vline(10, 5, 26, R_LEATHER[0])
            l.box(14, 9, 8, 5, R_PAPER[3])
            l.shaded_rbox(22, 13, 5, 6, 1, R_GOLD)
        return icon_compose(p)

    @reg(3, 4)  # TAB_CHRONICLE (open heirloom tome)
    def _():
        def p(l):
            l.shaded_rbox(3, 7, 26, 18, 2, R_GOLD)
            l.shaded_box(5, 6, 10, 17, R_PAPER)
            l.shaded_box(17, 6, 10, 17, R_PAPER)
            l.box(15, 22, 2, 5, R_RUBY[2])
            for ry in (10, 14, 18):
                l.hline(7, 13, ry, IC_INK)
                l.hline(19, 24, ry, IC_INK)
        return icon_compose(p)

    @reg(4, 4)  # SEARCH (warm glass magnifying lens)
    def _():
        def p(l):
            l.line(7, 25, 14, 18, R_WOOD[2], 3)
            l.shaded_ring(19, 13, 8, 5, R_GOLD)
            l.disc(19, 13, 5, R_PAPER[3])
            l.line(16, 10, 18, 10, R_PAPER[4], 1.5)
        return icon_compose(p)

    @reg(5, 4)  # ASK (gold question scroll)
    def _():
        def p(l):
            l.shaded_rbox(6, 4, 20, 24, 2, R_PAPER)
            l.ring(16, 12, 3.8, 1.6, R_BRONZE[0])
            l.box(12, 12, 3, 4, R_PAPER[2])
            l.box(15, 15, 2, 2, R_BRONZE[0])
            l.box(15, 19, 2, 2, R_BRONZE[0])
        return icon_compose(p)

    @reg(6, 4)  # PROJECT (stone tower battlements)
    def _():
        def p(l):
            l.shaded_rbox(7, 10, 18, 17, 1, R_PEWTER)
            for mx in (7, 13, 20):
                l.shaded_box(mx, 6, 4, 4, R_PEWTER)
            l.box(13, 18, 6, 9, R_WOOD[1])
            l.box(15, 12, 2, 3, IC_OUTLINE)
        return icon_compose(p)

    @reg(7, 4)  # NOTICE_BOARD (wooden board & pinned notes)
    def _():
        def p(l):
            l.shaded_rbox(4, 5, 24, 21, 2, R_WOOD)
            l.shaded_box(7, 8, 8, 11, R_PAPER)
            l.shaded_box(17, 10, 8, 12, R_PAPER)
            l.disc(11, 9, 1.5, R_RUBY[2])
            l.disc(21, 11, 1.5, R_GOLD[3])
        return icon_compose(p)

    # --- Row 5: Difficulty Pips & Integrations --------------------------------------------------
    @reg(0, 5)  # DIFF_EASY (1 emerald diamond)
    def _():
        return icon_compose(lambda l: l.diamond(16, 16, 7.5, 9, R_EMERALD))

    @reg(1, 5)  # DIFF_MEDIUM (2 gold diamonds)
    def _():
        def d1(l):
            l.diamond(10, 16, 5.5, 7.5, R_GOLD)
        def d2(l):
            l.diamond(22, 16, 5.5, 7.5, R_GOLD)
        return icon_compose(d1, d2)

    @reg(2, 5)  # DIFF_HARD (3 ruby diamonds)
    def _():
        def b(l):
            l.diamond(9, 19, 5, 6.5, R_RUBY)
            l.diamond(23, 19, 5, 6.5, R_RUBY)
        def t(l):
            l.diamond(16, 11, 5.5, 7, R_RUBY)
        return icon_compose(b, t)

    @reg(3, 5)  # MAP_PIN (map with pin)
    def _():
        def p(l):
            l.shaded_rbox(4, 7, 24, 19, 2, R_PAPER)
            l.vline(12, 7, 25, R_PAPER[0])
            l.vline(20, 7, 25, R_PAPER[0])
            l.shaded_disc(16, 14, 4, R_RUBY)
            l.disc(16, 14, 1.5, R_PAPER[4])
        return icon_compose(p)

    @reg(4, 5)  # CONVERSATIONS (twin parchment & gold bubbles)
    def _():
        def back(l):
            draw_speech_bubble(l, 11, 4, 17, 12, R_GOLD, tail="right", dots=False)
        def front(l):
            draw_speech_bubble(l, 3, 11, 19, 14, R_PAPER, tail="left", dots=True)
        return icon_compose(back, front)

    @reg(5, 5)  # TOWNSTEAD (amber townstead lantern)
    def _():
        def p(l):
            l.ring(16, 5, 3, 1.4, R_GOLD[2])
            l.shaded_rbox(10, 7, 12, 3, 1, R_CHARCOAL)
            l.shaded_rbox(10, 10, 12, 12, 1, R_AMBER)
            l.box(13, 12, 6, 8, R_AMBER[4])
            l.shaded_rbox(9, 22, 14, 4, 1, R_GOLD)
        return icon_compose(p)

    @reg(6, 5)  # ACTIVITIES
    def _():
        def p(l):
            l.star(14, 16, 9.5, 3.5, 4, R_GOLD)
            l.star(24, 8, 4.5, 1.8, 4, R_AMBER)
            l.star(7, 24, 4, 1.5, 4, R_PAPER)
        return icon_compose(p)

    @reg(7, 5)  # CLIPBOARD
    def _():
        def p(l):
            l.shaded_rbox(6, 6, 20, 22, 2, R_WOOD)
            l.shaded_box(9, 9, 14, 17, R_PAPER)
            l.shaded_rbox(12, 4, 8, 4, 1, R_GOLD)
            for ry in (13, 17, 21):
                l.hline(11, 20, ry, IC_INK)
        return icon_compose(p)

    # --- Row 6: Stable objective semantics -----------------------------------------------------
    @reg(0, 6)  # OBJ_WORKPLACE: pin framing a tiny workbench
    def _():
        def pin(l):
            l.shaded_disc(16, 12, 10, R_RUBY)
            l.poly([(10, 17), (22, 17), (16, 29)], R_RUBY[1])
            l.shaded_disc(16, 12, 6, R_PAPER)
        def bench(l):
            l.shaded_rbox(11, 10, 10, 4, 1, R_WOOD)
            l.box(12, 14, 2, 4, R_WOOD[1])
            l.box(18, 14, 2, 4, R_WOOD[1])
            l.line(14, 9, 19, 5, R_PEWTER[3], 2)
        return icon_compose(pin, bench)

    @reg(1, 6)  # OBJ_SHIFT: brass-capped hourglass
    def _():
        def p(l):
            l.shaded_rbox(7, 4, 18, 4, 1, R_GOLD)
            l.shaded_rbox(7, 24, 18, 4, 1, R_GOLD)
            l.poly([(10, 8), (22, 8), (19, 15), (22, 24), (10, 24), (13, 15)], R_PAPER[2])
            l.poly([(12, 9), (20, 9), (17, 14), (15, 14)], R_AMBER[3])
            l.poly([(15, 17), (17, 17), (20, 23), (12, 23)], R_AMBER[2])
        return icon_compose(p)

    @reg(2, 6)  # OBJ_LEAD: directional pennant
    def _():
        def p(l):
            l.line(8, 4, 8, 28, R_WOOD[3], 3)
            l.poly([(10, 5), (27, 10), (10, 16)], R_RUBY[2])
            l.poly([(11, 7), (23, 10), (11, 13)], R_RUBY[4])
            l.shaded_rbox(4, 27, 9, 3, 1, R_GOLD)
        return icon_compose(p)

    @reg(3, 6)  # OBJ_FOLLOW: paired footsteps
    def _():
        def left(l):
            l.shaded_disc(11, 20, 4.2, R_LEATHER)
            l.shaded_ellipse(9, 10, 3.2, 6.0, R_LEATHER)
        def right(l):
            l.shaded_disc(22, 12, 4.2, R_GOLD)
            l.shaded_ellipse(23, 22, 3.2, 6.0, R_GOLD)
        return icon_compose(left, right)

    @reg(4, 6)  # OBJ_PROTECT: guarding shield with subject
    def _():
        def shield(l):
            draw_shield(l, 17, 16, 11, 13, R_GOLD, R_PEWTER)
        def subject(l):
            l.shaded_disc(17, 12, 3.2, R_PAPER)
            l.shaded_rbox(13, 16, 8, 8, 3, R_VERDIGRIS)
        return icon_compose(shield, subject)

    @reg(5, 6)  # OBJ_HELD: open hand with parcel
    def _():
        def hand(l):
            l.poly([(4, 18), (8, 18), (11, 21), (22, 21), (27, 17), (29, 20),
                    (23, 27), (10, 27), (5, 24)], R_LEATHER[3])
        def parcel(l):
            l.shaded_rbox(10, 7, 14, 13, 2, R_WOOD)
            l.box(16, 7, 3, 13, R_GOLD[3])
            l.hline(11, 23, 12, R_GOLD[2])
        return icon_compose(hand, parcel)

    @reg(6, 6)  # OBJ_DELIVERED: sealed parcel with committed check
    def _():
        def parcel(l):
            l.shaded_rbox(5, 6, 22, 20, 2, R_WOOD)
            l.box(14, 6, 4, 20, R_GOLD[3])
            l.hline(6, 26, 12, R_GOLD[2])
            l.shaded_disc(22, 22, 5.5, R_EMERALD)
            l.line(19, 22, 21, 24, R_PAPER[4], 2)
            l.line(21, 24, 25, 19, R_PAPER[4], 2)
        return icon_compose(parcel)

    @reg(7, 6)  # OBJ_SHOWN: eye over an item
    def _():
        def p(l):
            l.poly([(3, 14), (9, 8), (16, 6), (23, 8), (29, 14), (23, 20), (16, 22), (9, 20)], R_PAPER[3])
            l.shaded_disc(16, 14, 6, R_VERDIGRIS)
            l.disc(16, 14, 2.5, IC_OUTLINE)
            l.shaded_rbox(12, 23, 8, 6, 1, R_WOOD)
        return icon_compose(p)

    # --- Row 7: blockers, recovery and additional stable families ------------------------------
    @reg(0, 7)  # OBJ_MISSING_ASSIGNMENT
    def _():
        def p(l):
            l.ring(14, 12, 8, 4.5, R_PEWTER[3])
            l.poly([(9, 17), (19, 17), (14, 28)], R_PEWTER[2])
            l.ring(23, 10, 4.5, 2.0, R_AMBER[3])
            l.box(21, 10, 3, 4, R_PAPER[0])
            l.disc(23, 17, 1.5, R_AMBER[4])
        return icon_compose(p)

    @reg(1, 7)  # OBJ_WAITING
    def _():
        def p(l):
            l.shaded_rbox(5, 6, 14, 4, 1, R_GOLD)
            l.shaded_rbox(5, 23, 14, 4, 1, R_GOLD)
            l.poly([(8, 10), (16, 10), (14, 16), (16, 23), (8, 23), (10, 16)], R_AMBER[2])
            l.shaded_rbox(21, 8, 4, 16, 1, R_PEWTER)
            l.shaded_rbox(27, 8, 4, 16, 1, R_PEWTER)
        return icon_compose(p)

    @reg(2, 7)  # OBJ_LOST
    def _():
        def left(l):
            l.shaded_disc(12, 12, 7, R_RUBY)
            l.poly([(7, 17), (13, 17), (10, 27)], R_RUBY[1])
            l.disc(12, 12, 2.5, R_PAPER[3])
        def fracture(l):
            l.line(15, 5, 13, 11, IC_OUTLINE, 2)
            l.line(13, 11, 18, 15, IC_OUTLINE, 2)
            l.line(18, 15, 15, 23, IC_OUTLINE, 2)
            l.poly([(21, 8), (28, 5), (26, 13)], R_RUBY[3])
        return icon_compose(left, fracture)

    @reg(3, 7)  # OBJ_BUILD
    def _():
        def blocks(l):
            l.shaded_box(4, 19, 9, 8, R_PEWTER)
            l.shaded_box(14, 15, 9, 12, R_PEWTER)
        def mallet(l):
            l.line(8, 23, 23, 8, R_WOOD[2], 3)
            l.shaded_rbox(18, 4, 11, 8, 2, R_GOLD)
        return icon_compose(blocks, mallet)

    @reg(4, 7)  # OBJ_TRADE
    def _():
        def p(l):
            l.line(5, 10, 25, 10, R_GOLD[3], 3)
            l.poly([(25, 5), (30, 10), (25, 15)], R_GOLD[3])
            l.line(27, 22, 7, 22, R_VERDIGRIS[3], 3)
            l.poly([(7, 17), (2, 22), (7, 27)], R_VERDIGRIS[3])
            l.shaded_disc(10, 10, 4, R_GOLD)
            l.shaded_disc(22, 22, 4, R_VERDIGRIS)
        return icon_compose(p)

    @reg(5, 7)  # OBJ_HEAL
    def _():
        def p(l):
            l.heart(16, 16, 10, 10, R_RUBY)
            l.shaded_rbox(7, 13, 18, 6, 2, R_PAPER)
            l.box(14, 13, 4, 6, R_PEWTER[2])
        return icon_compose(p)

    @reg(6, 7)  # OBJ_REST
    def _():
        def bed(l):
            l.shaded_rbox(4, 18, 24, 8, 2, R_WOOD)
            l.shaded_rbox(6, 15, 7, 6, 2, R_PAPER)
            l.box(4, 25, 3, 4, R_WOOD[1])
            l.box(25, 25, 3, 4, R_WOOD[1])
        def moon(l):
            l.shaded_disc(22, 9, 6, R_GOLD)
            l.poly([(23, 3), (28, 5), (27, 12), (22, 15), (19, 13), (23, 12), (25, 8)], R_CHARCOAL[0])
        return icon_compose(bed, moon)

    @reg(7, 7)  # OBJ_UNKNOWN
    def _():
        def p(l):
            draw_scroll(l, 5, 4, 20, 24, seal_ramp=R_AMBER)
            l.ring(16, 12, 4.5, 2, IC_INK)
            l.box(13, 12, 3, 4, R_PAPER[2])
            l.box(15, 18, 2, 2, IC_INK)
        return icon_compose(p)

    assert len(painters) == 64, f"expected 64 icons, got {len(painters)}"
    for row_idx in range(8):
        for col_idx in range(8):
            painters[(col_idx, row_idx)]().draw_into(atlas, col_idx, row_idx)
            # One transparent texel around every cell prevents nearest-neighbour atlas bleed.
            ox, oy = col_idx * 32, row_idx * 32
            for edge in range(32):
                atlas.putpixel((ox + edge, oy), TRANSPARENT)
                atlas.putpixel((ox + edge, oy + 31), TRANSPARENT)
                atlas.putpixel((ox, oy + edge), TRANSPARENT)
                atlas.putpixel((ox + 31, oy + edge), TRANSPARENT)
    return atlas


LAYOUT_METADATA = {
    "icon_atlas": {"file": "icons.png", "w": 256, "h": 256, "cell": 32, "rows": 8, "cols": 8},
    "icons": {
        name: {
            "u": col * 32, "v": row * 32, "w": 32, "h": 32,
            "purpose": ICON_PURPOSES.get(name, name.replace("_", " ")),
            "render_sizes": [10, 12, 16, 20],
            "consumers": "client UI, HUD, marker, toast, map, or Conversations shortcut",
        }
        for row, names in enumerate(CINEMATIC_ICON_GRID)
        for col, name in enumerate(names)
    },
    "nine_slices": {
        "window_frame": {"file": "window_frame.png", "w": 48, "h": 48, "corner": 12},
        "header_box": {"file": "header_box.png", "w": 48, "h": 48, "corner": 8},
        "title_plaque": {"file": "title_plaque.png", "w": 64, "h": 24, "corner": 10},
        "portrait_frame": {"file": "portrait_frame.png", "w": 48, "h": 48, "corner": 8},
        "speech_ribbon": {"file": "speech_ribbon.png", "w": 48, "h": 24, "corner": 6},
        "parchment_sheet": {"file": "parchment_sheet.png", "w": 48, "h": 48, "corner": 12},
        "parchment_card": {"file": "parchment_card.png", "w": 36, "h": 36, "corner": 8},
        "parchment_card_selected": {"file": "parchment_card_selected.png", "w": 36, "h": 36, "corner": 8},
        "parchment_card_ready": {"file": "parchment_card_ready.png", "w": 36, "h": 36, "corner": 8},
        "button_primary": {"file": "button_primary.png", "w": 48, "h": 22, "corner": 7},
        "button_primary_hover": {"file": "button_primary_hover.png", "w": 48, "h": 22, "corner": 7},
        "button_secondary": {"file": "button_secondary.png", "w": 48, "h": 22, "corner": 7},
        "button_secondary_hover": {"file": "button_secondary_hover.png", "w": 48, "h": 22, "corner": 7},
        "button_disabled": {"file": "button_disabled.png", "w": 48, "h": 22, "corner": 7},
        "button_danger": {"file": "button_danger.png", "w": 48, "h": 22, "corner": 7},
        "tab_active": {"file": "tab_active.png", "w": 36, "h": 22, "corner": 6},
        "tab_inactive": {"file": "tab_inactive.png", "w": 36, "h": 22, "corner": 6},
        "tab_hover": {"file": "tab_hover.png", "w": 36, "h": 22, "corner": 6},
        "hud_plate": {"file": "hud_plate.png", "w": 36, "h": 36, "corner": 8},
    },
    "sprites": {
        "speech_caret": {"file": "speech_caret.png", "u": 0, "v": 0, "w": 12, "h": 7, "texW": 12, "texH": 7},
        "section_ribbon": {"file": "section_ribbon.png", "u": 0, "v": 0, "w": 48, "h": 14, "texW": 48, "texH": 14, "capLeft": 6, "capRight": 10},
        "cyan_stud": {"file": "ornaments.png", "u": 0, "v": 0, "w": 9, "h": 9, "texW": 192, "texH": 96},
        "gold_finial": {"file": "ornaments.png", "u": 10, "v": 0, "w": 7, "h": 7, "texW": 192, "texH": 96},
        "new_pip": {"file": "ornaments.png", "u": 18, "v": 0, "w": 7, "h": 7, "texW": 192, "texH": 96},
        "keycap": {"file": "ornaments.png", "u": 0, "v": 12, "w": 16, "h": 14, "texW": 192, "texH": 96, "corner": 4},
        "scroll_track": {"file": "ornaments.png", "u": 18, "v": 12, "w": 10, "h": 32, "texW": 192, "texH": 96, "cap": 4},
        "scroll_thumb_idle": {"file": "ornaments.png", "u": 30, "v": 12, "w": 8, "h": 24, "texW": 192, "texH": 96, "cap": 3},
        "scroll_thumb_hover": {"file": "ornaments.png", "u": 40, "v": 12, "w": 8, "h": 24, "texW": 192, "texH": 96, "cap": 3},
        "scroll_up_idle": {"file": "ornaments.png", "u": 50, "v": 12, "w": 10, "h": 10, "texW": 192, "texH": 96},
        "scroll_up_hover": {"file": "ornaments.png", "u": 60, "v": 12, "w": 10, "h": 10, "texW": 192, "texH": 96},
        "scroll_down_idle": {"file": "ornaments.png", "u": 50, "v": 24, "w": 10, "h": 10, "texW": 192, "texH": 96},
        "scroll_down_hover": {"file": "ornaments.png", "u": 60, "v": 24, "w": 10, "h": 10, "texW": 192, "texH": 96},
        "bar_track": {"file": "ornaments.png", "u": 72, "v": 0, "w": 48, "h": 6, "texW": 192, "texH": 96, "cap": 3},
        "bar_emerald": {"file": "ornaments.png", "u": 72, "v": 7, "w": 48, "h": 6, "texW": 192, "texH": 96, "cap": 3},
        "bar_gold": {"file": "ornaments.png", "u": 72, "v": 14, "w": 48, "h": 6, "texW": 192, "texH": 96, "cap": 3},
        "bar_cyan": {"file": "ornaments.png", "u": 72, "v": 21, "w": 48, "h": 6, "texW": 192, "texH": 96, "cap": 3},
        "bar_amber": {"file": "ornaments.png", "u": 72, "v": 28, "w": 48, "h": 6, "texW": 192, "texH": 96, "cap": 3},
        "slot_frame": {"file": "ornaments.png", "u": 124, "v": 0, "w": 18, "h": 18, "texW": 192, "texH": 96},
        "crest_banner": {"file": "ornaments.png", "u": 0, "v": 48, "w": 52, "h": 34, "texW": 192, "texH": 96},
        "crest_kingdom": {"file": "ornaments.png", "u": 56, "v": 48, "w": 52, "h": 34, "texW": 192, "texH": 96},
        "crest_crime": {"file": "ornaments.png", "u": 112, "v": 48, "w": 52, "h": 34, "texW": 192, "texH": 96},
    },
}


def save_all(out_dir, manifest_path, preview_path=None):
    out_dir.mkdir(parents=True, exist_ok=True)
    generated = {
        "window_frame.png": generate_window_frame(),
        "header_box.png": generate_header_box(),
        "title_plaque.png": generate_title_plaque(),
        "portrait_frame.png": generate_portrait_frame(),
        "speech_ribbon.png": generate_speech_ribbon(),
        "speech_caret.png": generate_speech_caret(),
        "parchment_sheet.png": generate_parchment_sheet(),
        "parchment_card.png": generate_parchment_card("rest"),
        "parchment_card_selected.png": generate_parchment_card("selected"),
        "parchment_card_ready.png": generate_parchment_card("ready"),
        "section_ribbon.png": generate_section_ribbon(),
        "button_primary.png": generate_button(PRIMARY_FACE, PRIMARY_FACE, ACCENT_BRIGHT, ACCENT_MID, ACCENT_GLOW, gold_pips=True),
        "button_primary_hover.png": generate_button(PRIMARY_HOVER, PRIMARY_HOVER, ACCENT_GLOW, ACCENT_BRIGHT, ACCENT_WHITE, gold_pips=True),
        "button_secondary.png": generate_button(BTN_SEC_BG, BTN_SEC_INNER, GOLD_MID, BRONZE_DARK, GOLD_LIGHT),
        "button_secondary_hover.png": generate_button(BTN_SEC_HOVER_BG, BTN_SEC_HOVER_INNER, GOLD_BRIGHT, GOLD_MID, GOLD_HIGHLIGHT),
        "button_disabled.png": generate_button(BTN_OFF_BG, BTN_OFF_BG, BTN_OFF_RIM, BRONZE_SHADOW, BRONZE_MID),
        "button_danger.png": generate_button(BTN_DANGER_BG, BTN_DANGER_INNER, DANGER_BRIGHT, GOLD_MID, DANGER_GLOW),
        "tab_active.png": generate_tab("active"),
        "tab_inactive.png": generate_tab("inactive"),
        "tab_hover.png": generate_tab("hover"),
        "hud_plate.png": generate_hud_plate(),
        "ornaments.png": generate_ornaments(),
        "icons.png": generate_icons(),
    }
    for name, img in generated.items():
        img.save(out_dir / name, format="PNG", optimize=True)

    manifest_path.write_text(json.dumps(LAYOUT_METADATA, indent=2) + "\n", encoding="utf-8")

    if preview_path is not None:
        preview_path.parent.mkdir(parents=True, exist_ok=True)
        canvas = Image.new("RGBA", (1120, 820), (24, 19, 15, 255))
        for y in range(0, canvas.height, 16):
            for x in range(0, canvas.width, 16):
                if ((x // 16) + (y // 16)) % 2 == 0:
                    fill_rect(canvas, x, y, x + 16, y + 16, (32, 25, 20, 255))
        x_cursor, y_cursor, row_h = 16, 16, 0
        for name, img in generated.items():
            zoom = 1 if name == "icons.png" else 2 if name == "ornaments.png" else 3
            scaled = img.resize((img.width * zoom, img.height * zoom), Image.Resampling.NEAREST)
            if x_cursor + scaled.width + 16 > canvas.width:
                x_cursor = 16
                y_cursor += row_h + 20
                row_h = 0
            canvas.alpha_composite(scaled, (x_cursor, y_cursor))
            x_cursor += scaled.width + 16
            row_h = max(row_h, scaled.height)
        canvas.save(preview_path, format="PNG")
    return list(generated.keys())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=OUT_DIR)
    parser.add_argument("--manifest", type=Path, default=MANIFEST)
    parser.add_argument("--preview", type=Path, default=None)
    args = parser.parse_args()
    names = save_all(args.out, args.manifest, args.preview)
    print(f"Generated {len(names)} CINEMATIC textures in {args.out}")


if __name__ == "__main__":
    main()
