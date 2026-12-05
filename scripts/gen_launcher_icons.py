# -*- coding: utf-8 -*-
"""根据 CF BrandMark 同构图形生成各密度 mipmap WebP（API < 26 回退）。"""
from __future__ import annotations

from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "app" / "src" / "main" / "res"

# mdpi=48 … xxxhdpi=192
SIZES = {
    "mipmap-mdpi": 48,
    "mipmap-hdpi": 72,
    "mipmap-xhdpi": 96,
    "mipmap-xxhdpi": 144,
    "mipmap-xxxhdpi": 192,
}

BRAND = (0x3B, 0x5B, 0xFF, 255)
WHITE = (255, 255, 255, 255)
STROKE = (0xBF, 0xDB, 0xFE, 255)


def draw_mark(size: int) -> Image.Image:
    """viewBox 36×36 → size×size；圆角 10/36。"""
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    s = size / 36.0
    rx = 10 * s
    draw.rounded_rectangle((0, 0, size - 1, size - 1), radius=rx, fill=BRAND)

    # 顶栏轻描：M13,8 h10，strokeWidth 2
    y = 8 * s
    x0, x1 = 13 * s, 23 * s
    sw = max(1, round(2 * s))
    draw.line([(x0, y), (x1, y)], fill=STROKE, width=sw)

    # 主标记：M10 11.5 18 25 26 11.5 H21 L18 17 L15 11.5 Z
    poly = [
        (10 * s, 11.5 * s),
        (18 * s, 25 * s),
        (26 * s, 11.5 * s),
        (21 * s, 11.5 * s),
        (18 * s, 17 * s),
        (15 * s, 11.5 * s),
    ]
    draw.polygon(poly, fill=WHITE)
    return img


def main() -> None:
    for folder, size in SIZES.items():
        out_dir = RES / folder
        out_dir.mkdir(parents=True, exist_ok=True)
        icon = draw_mark(size)
        icon.save(out_dir / "ic_launcher.webp", "WEBP", quality=95)
        icon.save(out_dir / "ic_launcher_round.webp", "WEBP", quality=95)
        # 旧模板遗留的 foreground webp 不再使用（adaptive 指向 drawable）
        fg = out_dir / "ic_launcher_foreground.webp"
        if fg.exists():
            fg.unlink()
        print(f"ok {folder} {size}px")


if __name__ == "__main__":
    main()
