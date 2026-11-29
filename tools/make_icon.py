#!/usr/bin/env python3
"""덜누름 테이블 아이콘(2026-11-29): 덜누름 통일 아이콘 — 캐러멜 바탕 + 덜누름 로고(막대 셋) + "Table".
적응형 아이콘(바탕 · 앞 · 테마용 단색)과 예전 기기용 ic_launcher.png를 함께 만든다. 사이트 media/icons/table.png와 같은 그림.
다른 덜누름 앱(데스크 1.6.7 등)과 같은 비율: 모서리 0.22, 막대 폭 30/256 · 간격 6/256 · 바닥 143/256, 글자 높이 43/256,
적응형 앞 그림은 256 그림 전체를 캔버스의 0.57 크기로 가운데에."""
import os, sys
from PIL import Image, ImageDraw, ImageFont
S = 1024
FONT = "/usr/share/fonts/opentype/noto/NotoSansCJK-Black.ttc"
C1, C2 = (205, 152, 88), (160, 106, 44)   # 캐러멜
LABEL = "Table"

def gradient(n):
    bg = Image.new("RGB", (n, n)); px = bg.load()
    for y in range(n):
        for x in range(n):
            t = (x + y) / (2 * n)
            px[x, y] = tuple(round(a + (b - a) * t) for a, b in zip(C1, C2))
    return bg

def logo(n, scale=1.0):
    """흰 로고(막대 셋 + 글자)만 투명 바탕에. scale: 256 그림 전체를 캔버스의 몇 배 크기로 둘지"""
    im = Image.new("RGBA", (n, n), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
    k = n * scale / 256; ox = oy = n * (1 - scale) / 2
    w = 30 * k; gap = 6 * k; bottom = oy + 143 * k
    x0 = n / 2 - (3 * w + 2 * gap) / 2
    for i, top in enumerate((93, 69, 42)):
        x = x0 + i * (w + gap)
        d.rounded_rectangle([x, oy + top * k, x + w, bottom], radius=w / 2, fill=(255, 255, 255, 255))
    cap = 43 * k; fs = int(cap * 1.32)
    f = ImageFont.truetype(FONT, fs, index=1)
    while True:
        b = d.textbbox((0, 0), LABEL, font=f)
        if b[2] - b[0] <= 158 * k: break
        fs -= 2; f = ImageFont.truetype(FONT, fs, index=1)
    hb = d.textbbox((0, 0), "T", font=f)
    d.text((n / 2 - (b[2] - b[0]) / 2 - b[0], oy + 167 * k - hb[1]), LABEL, font=f, fill=(255, 255, 255, 255))
    return im

def full(n=S):
    bg = gradient(S)
    mask = Image.new("L", (S, S), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, S - 1, S - 1], radius=round(0.22 * S), fill=255)
    icon = Image.new("RGBA", (S, S), (0, 0, 0, 0)); icon.paste(bg, (0, 0), mask)
    lg = logo(S); icon.alpha_composite(lg)
    # 둥근 바깥은 투명하게 유지
    out = Image.new("RGBA", (S, S), (0, 0, 0, 0)); out.paste(icon, (0, 0), mask)
    return out if n == S else out.resize((n, n), Image.LANCZOS)

if __name__ == "__main__":
    res = sys.argv[1] if len(sys.argv) > 1 else "app/src/main/res"
    dens = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}
    big_fg = logo(S, 0.57); big_bg = gradient(S)
    for d, m in dens.items():
        p = os.path.join(res, "mipmap-" + d); os.makedirs(p, exist_ok=True)
        full(round(48 * m)).save(os.path.join(p, "ic_launcher.png"))
        n = round(108 * m)
        big_fg.resize((n, n), Image.LANCZOS).save(os.path.join(p, "ic_launcher_foreground.png"))
        big_bg.resize((n, n), Image.LANCZOS).save(os.path.join(p, "ic_launcher_background.png"))
    a = os.path.join(res, "mipmap-anydpi-v26"); os.makedirs(a, exist_ok=True)
    open(os.path.join(a, "ic_launcher.xml"), "w").write('''<?xml version="1.0" encoding="utf-8"?>
<!-- 덜누름 테이블 아이콘(2026-11-29): 캐러멜 바탕 + 덜누름 로고(막대 셋) + Table -->
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@mipmap/ic_launcher_background" />
    <foreground android:drawable="@mipmap/ic_launcher_foreground" />
    <monochrome android:drawable="@mipmap/ic_launcher_foreground" />
</adaptive-icon>
''')
    full(512).save("/tmp/table-icon-512.png")
    print("ok")
