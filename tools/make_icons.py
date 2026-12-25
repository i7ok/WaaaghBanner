"""App icon and status bar icon from source/ork_mask.png. Run from the repo root."""
import os
import numpy as np
from PIL import Image, ImageFilter
from scipy import ndimage as nd

RES = "app/src/main/res/"
N = 1024
SIZE, DOWN = .98, .07      # the ork on the app icon: share of the 108dp canvas, shift
mask = np.asarray(Image.open("source/ork_mask.png").convert("L")) / 255.0


def smooth(a, s): return nd.gaussian_filter(a, s)


# status bar: white silhouette
for d, n in (("mdpi", 24), ("hdpi", 36), ("xhdpi", 48), ("xxhdpi", 72), ("xxxhdpi", 96)):
    a = Image.fromarray((mask * 255).astype("uint8")).resize((n, n), Image.LANCZOS)
    im = Image.new("RGBA", (n, n), (255, 255, 255, 0))
    im.putalpha(a)
    os.makedirs(RES + "drawable-" + d, exist_ok=True)
    im.save(RES + f"drawable-{d}/ic_stat_waaagh.png")

# room around the head for its thickness and shadow
k = round(N * .88)
mask = np.pad(np.asarray(Image.open("source/ork_mask.png").convert("L").resize((k, k), Image.LANCZOS)) / 255.0, ((40, N - k - 40), ((N - k) // 2, N - k - (N - k) // 2)))

# separate pieces: two horns, skull, jaw
lab, n = nd.label(mask > .5)
big = sorted(range(1, n + 1), key=lambda i: -(lab == i).sum())[:4]
cy = {i: nd.center_of_mass(lab == i) for i in big}
print("pieces", {i: (int((lab == i).sum()), tuple(map(int, cy[i]))) for i in big})
jaw = max(big, key=lambda i: cy[i][0])
rest = sorted((i for i in big if i != jaw), key=lambda i: cy[i][1])
near = nd.distance_transform_edt(~np.isin(lab, big), return_distances=False, return_indices=True)
owner = lab[near[0], near[1]]

metal = np.asarray(Image.open("source/ui/plate_card.png").convert("L").crop((330, 200, 1210, 820)).resize((N, N), Image.LANCZOS)) / 255.0
rng = np.random.default_rng(40)
grain = smooth(rng.standard_normal((N, N)), (2, 9)); grain /= np.abs(grain).max()
blot = smooth(rng.standard_normal((N, N)), 16); blot /= np.abs(blot).max()

yy = np.linspace(0, 1, N)[:, None, None]
def ramp(a, b): return (np.array(a) * (1 - yy) + np.array(b) * yy) / 255.0 * np.ones((N, N, 1))

paint = {rest[0]: ramp((255, 240, 200), (196, 150, 92)), rest[2]: ramp((255, 240, 200), (196, 150, 92)),
         rest[1]: ramp((176, 232, 40), (58, 150, 18)), jaw: ramp((236, 52, 26), (150, 12, 8))}
col = np.zeros((N, N, 3))
for i, p in paint.items(): col[owner == i] = p[owner == i]
col *= (1 + .16 * grain + .22 * blot)[..., None]
# paint chipped down to iron along the edges
inside = nd.distance_transform_edt(mask > .5)
chip = smooth(((inside < 15) & (blot + .5 * grain > .12)).astype(float), 1.2)[..., None] * .75
col = col * (1 - chip) + np.array([.30, .20, .13]) * chip
# hard light from the top left, on a bevel
h = smooth(np.minimum(inside, 20) / 20, 2.5)
gy, gx = np.gradient(h)
light = np.clip((gx * .7 + gy) * 14, -1, 1)
col = col + np.clip(light, 0, 1)[..., None] * .42 - np.clip(-light, 0, 1)[..., None] * .38
col = np.clip(col, 0, 1)

# thickness: a dark side below and to the right
side = np.zeros_like(mask)
for k in range(0, 27): side = np.maximum(side, nd.shift(mask, (k, k * .55), order=0))
shadow = smooth(nd.shift(side, (18, 10), order=0), 18) * .8
sidecol = np.array([.17, .10, .06]) * (1 + .5 * blot[..., None])
alpha = mask + side * (1 - mask)
rgb = col * mask[..., None] + sidecol * (1 - mask[..., None])
# the round eye glows
holes, hn = nd.label(~(mask > .5) & nd.binary_fill_holes(mask > .5))
eye = max(range(1, hn + 1), key=lambda i: (holes == i).sum())
ey, ex = nd.center_of_mass(holes == eye)
er = np.sqrt((holes == eye).sum() / np.pi)
Y, X = np.mgrid[0:N, 0:N]
dist = np.hypot(Y - ey, X - ex) / er
inner = smooth((holes == eye).astype(float), 1.5)[..., None]
fire = np.clip(1 - dist, 0, 1)[..., None]
ember = np.clip(np.array([.30, .03, .0]) + fire * np.array([1.6, .75, .10]) + fire ** 3 * np.array([.4, .9, .5]), 0, 1)
rgb = rgb * (1 - inner) + ember * inner
alpha = np.maximum(alpha, inner[..., 0])
rim = np.clip(smooth((nd.distance_transform_edt(alpha < .5) < 13).astype(float), 2), 0, 1)   # dark outline: reads on yellow too
shadow = np.maximum(shadow, rim)
total = alpha + shadow * (1 - alpha)
rgb = rgb * (alpha / np.maximum(total, 1e-6))[..., None]
ork = Image.fromarray((np.dstack([np.clip(rgb, 0, 1), total]) * 255).astype("uint8"))

# background: worn yellow and black checks, darker towards the edges
CELL = N * 72 / 108 / 5                                  # five checks across the visible part
gx, gy = np.meshgrid(np.arange(N) - N / 2 + CELL / 2, np.arange(N) - N / 2 + CELL / 2)
wob = smooth(rng.standard_normal((N, N)), 7); wob *= 5 / np.abs(wob).max()          # hand-painted edges
yellow = (np.floor((gx + wob) / CELL) + np.floor((gy + wob.T) / CELL)) % 2 == 0
yellow = smooth(yellow.astype(float), 1.5)
worn = smooth(rng.standard_normal((N, N)), (3, 6)); worn /= np.abs(worn).max()
yellow *= 1 - .8 * smooth((worn + .6 * blot > .42).astype(float), 1.2)              # chipped to iron
bg = np.array([.06, .055, .05]) * (1 - yellow[..., None]) + np.array([.96, .69, .03]) * yellow[..., None]
tex = ((metal - metal.mean()) * 1.6)[..., None]
r = np.hypot(*np.meshgrid(np.linspace(-1, 1, N), np.linspace(-1, 1, N)))[..., None]
bg = (bg + tex * .35) * (1 + .10 * blot[..., None]) * np.clip(1.08 - .55 * r ** 2, .3, 1)
back = Image.fromarray((np.clip(bg, 0, 1) * 255).astype("uint8"))

# adaptive icon: 108dp canvas, launchers show the middle 72dp
def canvas(im, share, down=0.0):
    k = round(N * share)
    out = Image.new("RGBA", (N, N))
    out.paste(im.resize((k, k), Image.LANCZOS), ((N - k) // 2, (N - k) // 2 + round(N * down)))
    return out

fore = canvas(ork, SIZE, DOWN)
white = Image.new("RGBA", (N, N), (255, 255, 255, 0))
white.putalpha(Image.fromarray((mask * 255).astype("uint8")))
for d, k in (("mdpi", 1), ("hdpi", 1.5), ("xhdpi", 2), ("xxhdpi", 3), ("xxxhdpi", 4)):
    n = round(108 * k)
    m = RES + f"mipmap-{d}/"
    fore.resize((n, n), Image.LANCZOS).save(m + "ic_launcher_fore.webp", quality=92)
    back.resize((n, n), Image.LANCZOS).save(m + "ic_launcher_back.webp", quality=88)
    canvas(white, .5).resize((n, n), Image.LANCZOS).save(m + "ic_launcher_mono.webp", quality=90)
    whole = Image.alpha_composite(back.convert("RGBA"), fore)
    c = round(N / 6)
    whole.crop((c, c, N - c, N - c)).convert("RGB").resize((round(48 * k),) * 2, Image.LANCZOS).save(m + "ic_launcher.png")
os.makedirs(RES + "mipmap-anydpi-v26", exist_ok=True)
open(RES + "mipmap-anydpi-v26/ic_launcher.xml", "w").write('''<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@mipmap/ic_launcher_back" />
    <foreground android:drawable="@mipmap/ic_launcher_fore" />
    <monochrome android:drawable="@mipmap/ic_launcher_mono" />
</adaptive-icon>
''')
