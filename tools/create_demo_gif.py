from __future__ import annotations

import math
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont


ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "playstore" / "media" / "demo-object-follow.gif"
COVER = ROOT / "playstore" / "media" / "demo-object-follow-cover.png"

W, H = 480, 854
FRAMES = 84
DURATION_MS = 55


def font(size: int, bold: bool = False) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    candidates = [
        "C:/Windows/Fonts/segoeuib.ttf" if bold else "C:/Windows/Fonts/segoeui.ttf",
        "C:/Windows/Fonts/arialbd.ttf" if bold else "C:/Windows/Fonts/arial.ttf",
    ]
    for candidate in candidates:
        try:
            return ImageFont.truetype(candidate, size=size)
        except OSError:
            pass
    return ImageFont.load_default()


FONT_XS = font(14)
FONT_SM = font(18)
FONT_MD = font(24, bold=True)
FONT_LG = font(32, bold=True)


def ease(t: float) -> float:
    t = max(0.0, min(1.0, t))
    return t * t * (3.0 - 2.0 * t)


def lerp(a: float, b: float, t: float) -> float:
    return a + (b - a) * t


def rounded(draw: ImageDraw.ImageDraw, box, radius, fill, outline=None, width=1):
    draw.rounded_rectangle(box, radius=radius, fill=fill, outline=outline, width=width)


def draw_text_center(draw: ImageDraw.ImageDraw, xy, text: str, fill, fnt):
    x, y = xy
    bbox = draw.textbbox((0, 0), text, font=fnt)
    draw.text((x - (bbox[2] - bbox[0]) / 2, y - (bbox[3] - bbox[1]) / 2), text, fill=fill, font=fnt)


def scene_label(progress: float) -> str:
    if progress < 0.22:
        return "Tap object"
    if progress < 0.46:
        return "Calculate follow"
    if progress < 0.73:
        return "Keep centered"
    return "Export smooth clip"


def draw_video(draw: ImageDraw.ImageDraw, p: float):
    vx, vy, vw, vh = 28, 170, 424, 318
    rounded(draw, (vx, vy, vx + vw, vy + vh), 10, (17, 21, 30), (39, 45, 62), 1)

    clip = Image.new("RGBA", (vw, vh), (0, 0, 0, 0))
    cd = ImageDraw.Draw(clip)

    # Subtle moving outdoor background.
    for y in range(vh):
        sky_mix = y / vh
        r = int(36 + 26 * (1 - sky_mix))
        g = int(75 + 42 * (1 - sky_mix))
        b = int(103 + 52 * (1 - sky_mix))
        cd.line((0, y, vw, y), fill=(r, g, b, 255))
    horizon = int(vh * 0.57)
    cd.rectangle((0, horizon, vw, vh), fill=(38, 54, 48, 255))
    cd.polygon([(0, horizon + 36), (120, horizon - 12), (240, horizon + 22), (vw, horizon - 4), (vw, vh), (0, vh)], fill=(50, 65, 57, 255))
    for i in range(8):
        x = (i * 74 - int(p * 95)) % (vw + 80) - 40
        cd.ellipse((x, 32 + i % 3 * 18, x + 76, 62 + i % 3 * 18), fill=(210, 222, 229, 65))

    raw_x = lerp(42, 326, p) + math.sin(p * math.tau * 1.7) * 28
    raw_y = lerp(196, 116, p) + math.sin(p * math.tau * 2.4) * 18
    object_w = lerp(74, 118, ease(min(1, max(0, (p - 0.16) / 0.62))))
    object_h = object_w * 0.52

    follow_on = ease((p - 0.26) / 0.30)
    center_x, center_y = vw / 2, vh * 0.51
    tracked_x = lerp(raw_x, center_x - object_w / 2, follow_on)
    tracked_y = lerp(raw_y, center_y - object_h / 2, follow_on)

    zoom = 1 + 0.42 * math.sin(ease(min(1, max(0, (p - 0.28) / 0.56))) * math.pi)
    if p > 0.68:
        zoom = lerp(zoom, 1.05, ease((p - 0.68) / 0.24))
    shadow = (int(tracked_x + 5), int(tracked_y + object_h + 3), int(tracked_x + object_w - 5), int(tracked_y + object_h + 16))
    cd.ellipse(shadow, fill=(0, 0, 0, 75))
    body = (int(tracked_x), int(tracked_y + object_h * 0.23), int(tracked_x + object_w), int(tracked_y + object_h))
    roof = (
        int(tracked_x + object_w * 0.2),
        int(tracked_y),
        int(tracked_x + object_w * 0.74),
        int(tracked_y + object_h * 0.52),
    )
    cd.rounded_rectangle(body, radius=10, fill=(238, 93, 78, 255), outline=(255, 180, 132, 255), width=2)
    cd.rounded_rectangle(roof, radius=8, fill=(181, 60, 73, 255))
    cd.ellipse((tracked_x + object_w * 0.12, tracked_y + object_h * 0.73, tracked_x + object_w * 0.32, tracked_y + object_h * 1.03), fill=(16, 19, 24, 255))
    cd.ellipse((tracked_x + object_w * 0.68, tracked_y + object_h * 0.73, tracked_x + object_w * 0.88, tracked_y + object_h * 1.03), fill=(16, 19, 24, 255))

    # Apply a visual crop/zoom by scaling around the object after tracking starts.
    scaled = clip
    if follow_on > 0.05:
        sw, sh = int(vw * zoom), int(vh * zoom)
        scaled = clip.resize((sw, sh), Image.Resampling.BICUBIC)
        crop_x = int((sw - vw) / 2)
        crop_y = int((sh - vh) / 2)
        scaled = scaled.crop((crop_x, crop_y, crop_x + vw, crop_y + vh))
    return scaled, (vx, vy, vw, vh), (tracked_x + vx, tracked_y + vy, object_w, object_h), zoom


def draw_timeline(draw: ImageDraw.ImageDraw, p: float):
    panel = (0, 510, W, 760)
    draw.rectangle(panel, fill=(19, 20, 25))
    rounded(draw, (24, 536, W - 24, 548), 6, (77, 66, 105))
    draw.rectangle((24, 536, 24 + int((W - 48) * p), 548), fill=(126, 92, 214))
    x = 24 + int((W - 48) * p)
    draw.line((x, 520, x, 565), fill=(154, 117, 255), width=4)

    curve_top = 606
    curve_h = 92
    base = curve_top + curve_h
    points_zoom = []
    points_speed = []
    for i in range(54):
        t = i / 53
        xx = 36 + t * (W - 72)
        z = math.sin(ease(min(1, max(0, (t - 0.20) / 0.58))) * math.pi)
        if t > 0.70:
            z *= 1 - ease((t - 0.70) / 0.25) * 0.72
        s = 0.25 + 0.50 * math.sin(ease(min(1, max(0, (t - 0.10) / 0.78))) * math.pi)
        points_zoom.append((xx, base - z * curve_h))
        points_speed.append((xx, base - s * curve_h))

    end = max(2, int(len(points_zoom) * min(1, p * 1.25)))
    draw.line(points_zoom[:end], fill=(178, 107, 255), width=5, joint="curve")
    draw.line(points_speed[:end], fill=(255, 138, 61), width=4, joint="curve")
    draw.text((36, 578), "Zoom", font=FONT_XS, fill=(197, 158, 255))
    draw.text((116, 578), "Speed", font=FONT_XS, fill=(255, 174, 114))
    draw.text((36, 714), "smooth curves", font=FONT_SM, fill=(230, 232, 240))


def frame(i: int) -> Image.Image:
    p = i / (FRAMES - 1)
    img = Image.new("RGB", (W, H), (9, 10, 14))
    draw = ImageDraw.Draw(img)

    draw.rectangle((0, 0, W, 86), fill=(27, 28, 34))
    draw.text((24, 31), "openVideo", font=FONT_LG, fill=(238, 235, 247))
    draw_text_center(draw, (W - 42, 45), "+", (222, 218, 232), FONT_LG)

    draw.text((24, 112), scene_label(p), font=FONT_MD, fill=(247, 247, 251))
    draw.text((24, 144), "Local object follow and smooth zoom", font=FONT_XS, fill=(170, 175, 190))

    video, (vx, vy, vw, vh), obj, zoom = draw_video(draw, p)
    img.paste(video.convert("RGB"), (vx, vy))

    od = ImageDraw.Draw(img)
    ox, oy, ow, oh = obj
    if p < 0.20:
        radius = 18 + 8 * math.sin(p * math.tau * 5)
        od.ellipse((ox + ow / 2 - radius, oy + oh / 2 - radius, ox + ow / 2 + radius, oy + oh / 2 + radius), outline=(70, 255, 132), width=4)
    if p >= 0.16:
        alpha_step = min(1, (p - 0.16) / 0.12)
        box = (ox - 8, oy - 14, ox + ow + 8, oy + oh + 10)
        od.rounded_rectangle(box, radius=7, outline=(70, 255, 132), width=4)
        od.rounded_rectangle((box[0], box[1] - 28, box[0] + 82, box[1]), radius=4, fill=(70, 255, 132))
        od.text((box[0] + 8, box[1] - 25), "object", font=FONT_XS, fill=(8, 20, 10))
        if 0.24 < p < 0.50:
            pct = int(ease((p - 0.24) / 0.26) * 100)
            rounded(od, (36, 445, W - 36, 474), 12, (16, 19, 27), (67, 74, 98), 1)
            od.rectangle((48, 456, 48 + int((W - 96) * pct / 100), 463), fill=(45, 226, 197))
            draw_text_center(od, (W / 2, 431), f"Calculating follow {pct}%", (229, 235, 246), FONT_SM)
        if alpha_step > 0:
            draw_text_center(od, (W / 2, 496), f"{zoom:.2f}x", (230, 232, 245), FONT_SM)

    draw_timeline(od, p)

    rounded(od, (46, 782, W - 46, 824), 21, (45, 226, 197))
    cta = "Export ready" if p > 0.76 else "Subject stays centered"
    draw_text_center(od, (W / 2, 803), cta, (3, 26, 25), FONT_SM)

    return img


def main() -> None:
    OUT.parent.mkdir(parents=True, exist_ok=True)
    frames = [frame(i).convert("P", palette=Image.Palette.ADAPTIVE, colors=128) for i in range(FRAMES)]
    frames[0].save(
        OUT,
        save_all=True,
        append_images=frames[1:],
        duration=DURATION_MS,
        loop=0,
        optimize=True,
        disposal=2,
    )
    frame(38).save(COVER)
    print(OUT)
    print(COVER)


if __name__ == "__main__":
    main()
