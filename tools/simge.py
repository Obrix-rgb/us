#!/usr/bin/env python3
"""Üs simgesi: koyu lacivert zemin üzerinde yükselen yaylar (sinyal/verici) ve altın çekirdek.
Yalnız PIL kullanır. Çıktı: mipmap-*/ikon.png + drawable/ikon_kucuk.png"""
from PIL import Image, ImageDraw
import os

N = 1024
KOK = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "res")


def kar(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


BG_UST = (11, 16, 32)
BG_ALT = (7, 10, 22)
MAVI = (90, 210, 244)
ALTIN = (245, 196, 81)


def arka():
    img = Image.new("RGB", (N, N))
    d = ImageDraw.Draw(img)
    for y in range(N):
        d.line([(0, y), (N, y)], fill=kar(BG_UST, BG_ALT, y / (N - 1)))
    for i in range(60):
        r = int(N * 0.60 * (1 - i / 60))
        d.ellipse([N / 2 - r, N / 2 - r + 120, N / 2 + r, N / 2 + r + 120],
                  fill=kar(BG_ALT, BG_UST, 0.5 + 0.5 * (i / 60)))
    return img


def yay(d, cx, cy, r, kalinlik, renk):
    """Yarım daire yay (üst yarı)."""
    d.arc([cx - r, cy - r, cx + r, cy + r], start=200, end=340, fill=renk, width=kalinlik)


def ciz():
    img = arka()
    buyuk = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    d = ImageDraw.Draw(buyuk)
    cx, cy = N // 2, int(N * 0.66)
    for i, r in enumerate((150, 260, 370)):
        soluk = 1.0 - i * 0.18
        renk = (MAVI[0], MAVI[1], MAVI[2], int(255 * soluk))
        yay(d, cx, cy, r, 46, renk)
    rr = 60
    d.ellipse([cx - rr, cy - rr, cx + rr, cy + rr], fill=(ALTIN[0], ALTIN[1], ALTIN[2], 255))
    d.rounded_rectangle([cx - 46, cy + 70, cx + 46, cy + 130], radius=18,
                        fill=(MAVI[0], MAVI[1], MAVI[2], 150))
    img = Image.alpha_composite(img.convert("RGBA"), buyuk).convert("RGB")
    return img


def yuvarlak_maske(boyut, oran=0.225):
    m = Image.new("L", (boyut, boyut), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, boyut - 1, boyut - 1],
                                        radius=int(boyut * oran), fill=255)
    return m


def main():
    img = ciz()
    for ad, px in (("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)):
        d = os.path.join(KOK, "mipmap-" + ad)
        os.makedirs(d, exist_ok=True)
        k = img.resize((px, px), Image.LANCZOS)
        k.putalpha(yuvarlak_maske(px))
        k.save(os.path.join(d, "ikon.png"))
    d = os.path.join(KOK, "drawable")
    os.makedirs(d, exist_ok=True)
    k = img.resize((72, 72), Image.LANCZOS)
    k.putalpha(yuvarlak_maske(72))
    k.save(os.path.join(d, "ikon_kucuk.png"))
    img.resize((256, 256), Image.LANCZOS).save(
        os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "simge-onizleme.png"))
    print("simge tamam")


if __name__ == "__main__":
    main()
