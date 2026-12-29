"""Cuts source/ui/*.png (metal on pure black) into transparent drawables. Run from the repo root."""
from PIL import Image, ImageChops, ImageDraw, ImageFilter

SRC, OUT = "source/ui/", "app/src/main/res/drawable-nodpi/"


def cut(im, holes=False):
    """Black connected to the frame becomes transparent; with `holes`, enclosed pure black too."""
    im = im.convert("RGB")
    r, g, b = im.split()
    top = ImageChops.lighter(ImageChops.lighter(r, g), b)
    dark = top.point(lambda v: 255 if v < 14 else 0)
    big = Image.new("L", (im.width + 2, im.height + 2), 255)      # a black frame joins all outside areas
    big.paste(dark, (1, 1))
    ImageDraw.floodfill(big, (0, 0), 128)
    outside = big.crop((1, 1, im.width + 1, im.height + 1)).point(lambda v: 255 if v == 128 else 0)
    if holes:
        deep = top.point(lambda v: 255 if v < 5 else 0).filter(ImageFilter.MinFilter(7)).filter(ImageFilter.MaxFilter(7))
        outside = ImageChops.lighter(outside, deep)
    alpha = ImageChops.invert(outside).filter(ImageFilter.MedianFilter(5)).filter(ImageFilter.MinFilter(3)).filter(ImageFilter.GaussianBlur(1))
    out = im.convert("RGBA")
    out.putalpha(alpha)
    return out


def box(im):
    return im.getchannel("A").point(lambda v: 255 if v > 60 else 0).getbbox()


def parts(im):
    """Objects standing side by side, left to right."""
    a = im.getchannel("A").point(lambda v: 255 if v > 60 else 0)
    cols = [a.crop((x, 0, x + 1, im.height)).getbbox() is not None for x in range(im.width)]
    out, start = [], None
    for x, on in enumerate(cols + [False]):
        if on and start is None:
            start = x
        if not on and start is not None:
            if x - start > 40:
                piece = im.crop((start, 0, x, im.height))
                out.append(piece.crop(box(piece)))
            start = None
    return out


def save(im, name, height):
    im = im.resize((round(im.width * height / im.height), height), Image.LANCZOS)
    im.save(f"{OUT}{name}.webp", quality=90)
    print(name, im.size)


# one frame for all three, so the same button never jumps when its paint changes
buttons = {c: cut(Image.open(f"{SRC}button_{c}.png")) for c in ("red", "green", "iron")}
boxes = [box(b) for b in buttons.values()]
frame = (min(b[0] for b in boxes), min(b[1] for b in boxes), max(b[2] for b in boxes), max(b[3] for b in boxes))
for c, b in buttons.items():
    save(b.crop(frame), f"ui_button_{c}", 300)

card = cut(Image.open(SRC + "plate_card.png"))
save(card.crop(box(card)), "ui_card", 720)

for name, icon in zip(("alarm", "sleep", "settings"), parts(cut(Image.open(SRC + "icons.png"), holes=True))):
    side = max(icon.size)
    square = Image.new("RGBA", (side, side))
    square.paste(icon, ((side - icon.width) // 2, (side - icon.height) // 2))
    save(square, f"ui_icon_{name}", 144)

# the countdown: the same clock without bells and feet, a quarter of its face painted red
clock = Image.open(SRC + "icons.png").convert("RGB").crop((60, 270, 460, 750))
cx, cy, r = 197.5, 283, 181                                      # centre and radius of the rim inside this crop
face = Image.new("L", clock.size, 0)
d = ImageDraw.Draw(face)
d.pieslice((cx - 133, cy - 133, cx + 133, cy + 133), -90, 0, fill=255)
red = ImageChops.multiply(clock, Image.new("RGB", clock.size, (214, 44, 26)))
clock.paste(red, (0, 0), face.filter(ImageFilter.GaussianBlur(1)))
shape = Image.new("L", clock.size, 0)
d = ImageDraw.Draw(shape)
d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=255)
d.rectangle((168, 50, 230, 110), fill=255)                       # the button on top
clock = clock.convert("RGBA")
clock.putalpha(ImageChops.darker(shape.filter(ImageFilter.GaussianBlur(1)), cut(clock).getchannel("A")))
clock = clock.crop(box(clock))
side = max(clock.size)
square = Image.new("RGBA", (side, side))
square.paste(clock, ((side - clock.width) // 2, (side - clock.height) // 2))
save(square, "ui_icon_timer", 144)

slot, bolt = parts(cut(Image.open(SRC + "switch.png")))
save(slot, "ui_switch_off", 120)
save(bolt, "ui_switch_bolt", 120)
# "on": the dark inside of the slot glows ork green
w, h = slot.size
inside = Image.new("L", slot.size, 0)
m, c = h * .21, h * .12
x0, y0, x1, y1 = w * .095, m, w * .905, h - m
ImageDraw.Draw(inside).polygon([(x0 + c, y0), (x1 - c, y0), (x1, y0 + c), (x1, y1 - c), (x1 - c, y1), (x0 + c, y1), (x0, y1 - c), (x0, y0 + c)], fill=255)
inside = inside.filter(ImageFilter.GaussianBlur(3))
rgb = slot.convert("RGB")
green = ImageChops.add(rgb, Image.new("RGB", slot.size, (62, 138, 14)))
on = Image.composite(green, rgb, inside).convert("RGBA")
on.putalpha(slot.getchannel("A"))
save(on, "ui_switch_on", 120)
