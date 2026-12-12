"""Generate the SetemyOS boot animation (bootanimation.zip, 30 fps, looping)."""
import math
import os
import shutil
import zipfile

import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

W, H = 540, 1200
FPS = 30
FRAMES = 60
OUT = os.path.join(os.path.dirname(__file__), "..", "system", "overlay", "media")
FRAME_DIR = os.path.join(OUT, "part0")

VIOLET = (108, 76, 255)
TEAL = (35, 211, 192)
INK = (7, 7, 13)

os.makedirs(FRAME_DIR, exist_ok=True)


def base_background():
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    # vertical gradient
    t = (yy / H)[..., None]
    top = np.array([16, 16, 28], dtype=np.float32)
    bot = np.array([5, 5, 9], dtype=np.float32)
    img = top * (1 - t) + bot * t
    # aurora glow
    for cx, cy, rad, col, strength in (
        (W * 0.30, H * 0.32, W * 1.05, VIOLET, 0.34),
        (W * 0.80, H * 0.55, W * 0.95, TEAL, 0.16),
        (W * 0.20, H * 0.78, W * 0.80, (255, 77, 122), 0.10),
    ):
        d = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2) / rad
        fall = np.clip(1 - d, 0, 1) ** 2.2 * strength
        img += np.array(col, dtype=np.float32) * fall[..., None]
    return np.clip(img, 0, 255).astype(np.uint8)


BASE = Image.fromarray(base_background()).filter(ImageFilter.GaussianBlur(0.6))

font_path = None
for cand in (
    "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
    "/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf",
    r"C:\Windows\Fonts\seguisb.ttf",
    r"C:\Windows\Fonts\segoeuil.ttf",
    r"C:\Windows\Fonts\arial.ttf",
):
    if os.path.exists(cand):
        font_path = cand
        break


def font(size):
    return ImageFont.truetype(font_path, size) if font_path else ImageFont.load_default()


def ease(p):
    return 1 - (1 - p) ** 3


for i in range(FRAMES):
    p = i / FRAMES
    img = BASE.copy()
    layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)

    cx, cy = W / 2, H * 0.44
    r = 118

    # static thin ring
    d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=(255, 255, 255, 28), width=2)

    # sweeping arc
    start = -90 + p * 360 * 1.6
    for k in range(70):
        a0 = math.radians(start + k)
        a1 = math.radians(start + k + 2.2)
        alpha = int(230 * (k / 70) ** 0.7)
        d.arc([cx - r, cy - r, cx + r, cy + r], start + k, start + k + 2.2,
              fill=(*VIOLET, alpha), width=3)

    # inner pulse
    pulse = 0.5 + 0.5 * math.sin(p * math.pi * 2)
    rr = 26 + 4 * pulse
    d.ellipse([cx - rr, cy - rr, cx + rr, cy + rr], fill=(*TEAL, 235))
    d.ellipse([cx - 44, cy - 44, cx + 44, cy + 44], outline=(255, 255, 255, 40), width=2)

    # wordmark fades in over the second half
    a = int(255 * ease(max(0.0, (p - 0.35) / 0.45)) if p > 0.35 else 0)
    if a > 0:
        f = font(34)
        text = "SETEMY OS"
        tw = d.textlength(text, font=f)
        d.text((cx - tw / 2, cy + r + 64), text, font=f, fill=(255, 255, 255, a))
        f2 = font(15)
        sub = "A U R O R A"
        sw = d.textlength(sub, font=f2)
        d.text((cx - sw / 2, cy + r + 112), sub, font=f2, fill=(255, 255, 255, int(a * 0.55)))

    # progress line
    lw = 190
    ly = H * 0.80
    prog = ease(min(1.0, p * 1.15))
    d.rounded_rectangle([cx - lw / 2, ly, cx + lw / 2, ly + 2], 1, fill=(255, 255, 255, 34))
    d.rounded_rectangle([cx - lw / 2, ly, cx - lw / 2 + lw * prog, ly + 2], 1, fill=(*VIOLET, 235))

    img = Image.alpha_composite(img.convert("RGBA"), layer).convert("RGB")
    img.save(os.path.join(FRAME_DIR, f"frame_{i:03d}.png"), optimize=True)

with open(os.path.join(OUT, "desc.txt"), "w", newline="\n") as fh:
    fh.write(f"{W} {H} {FPS}\n")
    fh.write("p 1 0 part0\n")
    fh.write("c 0 0 part0\n")

zip_path = os.path.join(OUT, "bootanimation.zip")
if os.path.exists(zip_path):
    os.remove(zip_path)
with zipfile.ZipFile(zip_path, "w", zipfile.ZIP_STORED) as z:
    z.write(os.path.join(OUT, "desc.txt"), "desc.txt")
    for name in sorted(os.listdir(FRAME_DIR)):
        z.write(os.path.join(FRAME_DIR, name), f"part0/{name}")

print("frames:", FRAMES, "zip MB:", round(os.path.getsize(zip_path) / 1048576, 2))
