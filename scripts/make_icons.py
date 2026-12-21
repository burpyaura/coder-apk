from PIL import Image, ImageDraw
import os

SRC = os.environ.get("MASCOT", "art/mascot.jpg")
ROOT = os.environ.get("RES", "work/res")
img = Image.open(SRC).convert("RGB")

gray = img.convert("L")
mask = gray.point(lambda p: 255 if p > 18 else 0)
bbox = mask.getbbox()
print("bbox", bbox)
x0, y0, x1, y1 = bbox
cx, cy = (x0 + x1) // 2, (y0 + y1) // 2
half = max(x1 - x0, y1 - y0) // 2 + 14
sq = Image.new("RGB", (half * 2, half * 2), (0, 0, 0))
sq.paste(img.crop((max(0, cx - half), max(0, cy - half), min(img.width, cx + half), min(img.height, cy + half))), (0, 0))
char = sq


def rounded(im, radius_ratio=0.22):
    im = im.convert("RGBA")
    w, h = im.size
    m = Image.new("L", (w, h), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, w - 1, h - 1], radius=int(w * radius_ratio), fill=255)
    out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    out.paste(im, (0, 0), m)
    return out


# legacy mipmaps
for d, size in [("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)]:
    p = f"{ROOT}/mipmap-{d}"
    os.makedirs(p, exist_ok=True)
    ic = char.resize((size, size), Image.LANCZOS)
    rounded(ic, 0.2).save(f"{p}/ic_launcher.png", optimize=True)

# adaptive icon layers
bg = Image.new("RGBA", (512, 512), (0, 0, 0, 255))
bg.save(f"{ROOT}/drawable-nodpi/ic_launcher_background.png", optimize=True)

inner = char.resize((int(512 * 0.60), int(512 * 0.60)), Image.LANCZOS).convert("RGBA")
canvas = Image.new("RGBA", (512, 512), (0, 0, 0, 255))
canvas.paste(inner, ((512 - inner.width) // 2, (512 - inner.height) // 2))
fg = Image.new("RGBA", (512, 512), (0, 0, 0, 0))
fg.paste(canvas, (0, 0), rounded(canvas, 0.12).split()[3])
fg.save(f"{ROOT}/drawable-nodpi/ic_launcher_foreground.png", optimize=True)

# monochrome: white silhouette
l = char.resize((int(512 * 0.60), int(512 * 0.60)), Image.LANCZOS).convert("L")
alpha = l.point(lambda p: min(255, int(p * 1.9)) if p > 10 else 0)
mono = Image.new("RGBA", (512, 512), (0, 0, 0, 0))
white = Image.new("RGBA", alpha.size, (255, 255, 255, 255))
mono.paste(white, ((512 - alpha.width) // 2, (512 - alpha.height) // 2), alpha)
mono.save(f"{ROOT}/drawable-nodpi/ic_launcher_monochrome.png", optimize=True)

# in-app brand logo
brand = char.resize((512, 512), Image.LANCZOS)
rounded(brand, 0.22).save(f"{ROOT}/drawable-nodpi/ic_brand_logo.png", optimize=True)

print("icons done")
