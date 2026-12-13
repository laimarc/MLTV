#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Genere l'icone adaptative MLTV (fond + symbole) depuis une image source carree."""
import sys, os
from PIL import Image
import numpy as np

SRC = sys.argv[1]
RES = "/home/claude/MLTV/app/src/main/res"

img = Image.open(SRC).convert("RGB")
w, h = img.size
s = min(w, h)
img = img.crop(((w - s) // 2, (h - s) // 2, (w - s) // 2 + s, (h - s) // 2 + s)).resize((1024, 1024), Image.LANCZOS)
arr = np.asarray(img).astype(np.float32)

# Couleur de fond (bleu nuit) = mediane des 4 coins
patches = []
for (x, y) in [(0, 0), (1024 - 40, 0), (0, 1024 - 40), (1024 - 40, 1024 - 40)]:
    patches.append(arr[y:y + 40, x:x + 40].reshape(-1, 3))
bg = np.median(np.concatenate(patches, 0), 0)

# Decoupe du symbole : transparent la ou c'est le fond navy (le calque fond derriere est le meme navy)
dist = np.sqrt(((arr - bg) ** 2).sum(2))
t0, t1 = 26.0, 72.0
alpha = np.clip((dist - t0) / (t1 - t0), 0, 1)
rgba = np.dstack([arr, alpha * 255]).astype(np.uint8)
fg_full = Image.fromarray(rgba, "RGBA")

ys, xs = np.where(alpha > 0.35)
x0, x1, y0, y1 = int(xs.min()), int(xs.max()), int(ys.min()), int(ys.max())
sym = fg_full.crop((x0, y0, x1 + 1, y1 + 1))

bg_center = np.clip(bg * 1.35 + 8, 0, 255)
bg_edge = np.clip(bg * 0.80, 0, 255)

def make_fg(size, frac=0.70):
    safe = int(size * frac)
    sw, sh = sym.size
    sc = min(safe / sw, safe / sh)
    nw, nh = max(1, int(sw * sc)), max(1, int(sh * sc))
    r = sym.resize((nw, nh), Image.LANCZOS)
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    canvas.paste(r, ((size - nw) // 2, (size - nh) // 2), r)
    return canvas

def make_bg(size):
    yy, xx = np.mgrid[0:size, 0:size]
    cx = cy = (size - 1) / 2.0
    d = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2) / ((size / 2.0) * 1.25)
    d = np.clip(d, 0, 1)[..., None]
    col = bg_center * (1 - d) + bg_edge * d
    return Image.fromarray(col.astype(np.uint8), "RGB").convert("RGBA")

def make_legacy(size):
    base = make_bg(size)
    base.alpha_composite(make_fg(size, frac=0.66))
    return base

dens = {"mdpi": 1.0, "hdpi": 1.5, "xhdpi": 2.0, "xxhdpi": 3.0, "xxxhdpi": 4.0}
for name, mult in dens.items():
    d = os.path.join(RES, f"mipmap-{name}"); os.makedirs(d, exist_ok=True)
    side = int(round(108 * mult))
    make_fg(side).save(os.path.join(d, "ic_fg.png"))
    make_bg(side).save(os.path.join(d, "ic_bg.png"))
    leg = int(round(48 * mult))
    make_legacy(leg).save(os.path.join(d, "ic_launcher.png"))
    make_legacy(leg).save(os.path.join(d, "ic_launcher_round.png"))

d = os.path.join(RES, "mipmap-anydpi-v26"); os.makedirs(d, exist_ok=True)
xml = ('<?xml version="1.0" encoding="utf-8"?>\n'
       '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
       '    <background android:drawable="@mipmap/ic_bg"/>\n'
       '    <foreground android:drawable="@mipmap/ic_fg"/>\n'
       '</adaptive-icon>\n')
open(os.path.join(d, "ic_launcher.xml"), "w").write(xml)
open(os.path.join(d, "ic_launcher_round.xml"), "w").write(xml)

# Apercu masque rond pour verif
prev = make_legacy(432)
mask = Image.new("L", (432, 432), 0)
from PIL import ImageDraw
ImageDraw.Draw(mask).ellipse((0, 0, 431, 431), fill=255)
out = Image.new("RGBA", (432, 432), (0, 0, 0, 0)); out.paste(prev, (0, 0), mask)
out.save("/home/claude/MLTV/_preview_round.png")
make_legacy(432).save("/home/claude/MLTV/_preview_square.png")
print("OK  bg navy =", bg.astype(int).tolist(), " bbox =", (x0, y0, x1, y1))
