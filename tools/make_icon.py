"""Draws the MicBridge icon ("В7": a tilted phone with a microphone and two sound waves,
violet-to-mint on a near-black tile) and writes the Windows .ico and a preview PNG.

The same drawing, on the same 128-unit grid, is in
android/app/src/main/res/drawable/ic_launcher_foreground.xml.

    python tools/make_icon.py
"""
import math
import os

import numpy as np
from PIL import Image, ImageDraw

S = 8                      # supersampling: draw at 1024 px, then scale down
N = 128 * S
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def u(v):
    return v * S


def gradient():
    """Linear gradient from (22,14) to (112,112): #A493FF → #7FB8F0 (55 %) → #3DDC97."""
    y, x = np.mgrid[0:N, 0:N].astype(np.float32) / S
    ax, ay, bx, by = 22, 14, 112, 112
    t = ((x - ax) * (bx - ax) + (y - ay) * (by - ay)) / ((bx - ax) ** 2 + (by - ay) ** 2)
    t = np.clip(t, 0, 1)
    stops = [(0.0, (0xA4, 0x93, 0xFF)), (0.55, (0x7F, 0xB8, 0xF0)), (1.0, (0x3D, 0xDC, 0x97))]
    out = np.zeros((N, N, 3), np.float32)
    for (t0, c0), (t1, c1) in zip(stops, stops[1:]):
        m = (t >= t0) & (t <= t1)
        k = ((t - t0) / (t1 - t0))[m][:, None]
        out[m] = np.array(c0) * (1 - k) + np.array(c1) * k
    return Image.fromarray(out.astype(np.uint8), 'RGB')


def arc(draw, cx, cy, r, a0, a1, width, fill):
    """Arc with round caps (PIL has none)."""
    box = [u(cx - r), u(cy - r), u(cx + r), u(cy + r)]
    draw.arc(box, a0, a1, fill=fill, width=int(round(u(width))))
    for a in (a0, a1):
        px = cx + (r - width / 2) * math.cos(math.radians(a))
        py = cy + (r - width / 2) * math.sin(math.radians(a))
        draw.ellipse([u(px - width / 2), u(py - width / 2), u(px + width / 2), u(py + width / 2)], fill=fill)


def wave_arc(draw, x, y0, y1, r, width, fill):
    """SVG 'M x,y0 A r,r 0 0 1 x,y1': the short arc bulging to the right."""
    half = (y1 - y0) / 2
    d = math.sqrt(r * r - half * half)
    cx, cy = x - d, (y0 + y1) / 2
    a = math.degrees(math.atan2(half, d))
    arc(draw, cx, cy, r, -a, a, width, fill)


def render():
    tile = Image.new('RGBA', (N, N), (0, 0, 0, 0))
    mask = Image.new('L', (N, N), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, N - 1, N - 1], radius=u(28), fill=255)
    base = Image.new('RGBA', (N, N), (0x0F, 0x11, 0x15, 255))

    # soft violet glow behind the phone
    y, x = np.mgrid[0:N, 0:N].astype(np.float32) / S
    dist = np.sqrt((x - 52) ** 2 + (y - 60) ** 2) / 62
    alpha = np.clip(1 - dist, 0, 1) * 0.38
    glow = np.zeros((N, N, 4), np.float32)
    glow[..., 0], glow[..., 1], glow[..., 2] = 0x6C, 0x5C, 0xE7
    glow[..., 3] = alpha * 255
    base = Image.alpha_composite(base, Image.fromarray(glow.astype(np.uint8), 'RGBA'))

    # the phone group, drawn upright then turned 14° anticlockwise around (56, 64)
    shape = Image.new('L', (N, N), 0)
    d = ImageDraw.Draw(shape)
    d.rounded_rectangle([u(30), u(15), u(82), u(113)], radius=u(14), fill=255)
    wave_arc(d, 92, 50, 78, 18, 8, 255)
    wave_arc(d, 103, 40, 88, 32, 8, 255)
    cut = Image.new('L', (N, N), 0)
    c = ImageDraw.Draw(cut)
    c.rounded_rectangle([u(48), u(34), u(64), u(64)], radius=u(8), fill=255)
    arc(c, 56, 58, 12 + 5.5 / 2, 0, 180, 5.5, 255)
    c.line([u(56), u(70), u(56), u(78)], fill=255, width=int(round(u(5.5))))
    for py in (70, 78):
        c.ellipse([u(56 - 2.75), u(py - 2.75), u(56 + 2.75), u(py + 2.75)], fill=255)
    colour = gradient().convert('RGBA')
    colour.putalpha(shape)
    dark = Image.new('RGBA', (N, N), (0x0F, 0x11, 0x15, 255))
    dark.putalpha(cut)
    group = Image.alpha_composite(colour, dark)
    group = group.rotate(14, resample=Image.BICUBIC, center=(u(56), u(64)))

    art = Image.alpha_composite(base, group)
    tile.paste(art, (0, 0), mask)
    return tile


def main():
    big = render()
    sizes = [16, 20, 24, 32, 40, 48, 64, 128, 256]
    images = [big.resize((s, s), Image.LANCZOS) for s in sizes]
    ico = os.path.join(ROOT, 'windows', 'MicBridge', 'Assets', 'app.ico')
    images[-1].save(ico, format='ICO', sizes=[(s, s) for s in sizes], append_images=images[:-1])
    big.resize((512, 512), Image.LANCZOS).save(os.path.join(ROOT, 'docs', 'icon.png'))
    print('wrote', ico)


if __name__ == '__main__':
    main()
