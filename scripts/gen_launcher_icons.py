# -*- coding: utf-8 -*-
"""生成各密度 mipmap WebP：品牌蓝底 + 白色字母 M（API < 26 回退）。"""
from __future__ import annotations

from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "app" / "src" / "main" / "res"
BRANDING = ROOT / "branding"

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

# Windows 粗体无衬线；找不到则回退默认位图字体
_FONT_CANDIDATES = (
    Path(r"C:\Windows\Fonts\arialbd.ttf"),
    Path(r"C:\Windows\Fonts\segoeuib.ttf"),
    Path(r"C:\Windows\Fonts\msyhbd.ttc"),
)


def _font(size_px: int) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    # 字母约占边长 58%，在圆角安全区内居中
    pt = max(12, int(size_px * 0.62))
    for path in _FONT_CANDIDATES:
        if path.exists():
            try:
                return ImageFont.truetype(str(path), pt)
            except OSError:
                continue
    return ImageFont.load_default()


def draw_mark(size: int) -> Image.Image:
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    rx = size * (10 / 36)
    draw.rounded_rectangle((0, 0, size - 1, size - 1), radius=rx, fill=BRAND)

    font = _font(size)
    # 略上移一点，视觉更居中
    draw.text(
        (size / 2, size / 2 - size * 0.02),
        "M",
        font=font,
        fill=WHITE,
        anchor="mm",
    )
    return img


def main() -> None:
    for folder, size in SIZES.items():
        out_dir = RES / folder
        out_dir.mkdir(parents=True, exist_ok=True)
        icon = draw_mark(size)
        icon.save(out_dir / "ic_launcher.webp", "WEBP", quality=95)
        icon.save(out_dir / "ic_launcher_round.webp", "WEBP", quality=95)
        fg = out_dir / "ic_launcher_foreground.webp"
        if fg.exists():
            fg.unlink()
        print(f"ok {folder} {size}px")

    BRANDING.mkdir(parents=True, exist_ok=True)
    big = draw_mark(512)
    big.save(BRANDING / "mqpay-icon-512.png", "PNG")
    # 旧对照源文件名若仍在，同步覆盖避免误用旧标
    legacy = BRANDING / "nairo-icon-512.png"
    if legacy.exists():
        big.save(legacy, "PNG")
    print("ok branding/mqpay-icon-512.png")


if __name__ == "__main__":
    main()
