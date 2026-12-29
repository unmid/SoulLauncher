"""Capes that are only on the daily wheel. All of them move, in 30 seamless frames.

Sources: scripts/art/README.md. Holo capes need the originals in scripts/art/anime.
"""
import math, os, random
import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageSequence
import anime

ART = os.path.join(os.path.dirname(__file__), "art")
W, H, N = 160, 256, 30
TAU = 2 * math.pi
Y, X = np.mgrid[0:H * 2, 0:W * 2].astype(np.float32) / 2 + .25  # drawn at double size


def done(a):
    """Double-size float picture (0..1) to a cape face."""
    return Image.fromarray((np.clip(a, 0, 1) * 255).astype(np.uint8)).resize((W, H), Image.LANCZOS)


def load(name, box):
    im = Image.open(os.path.join(ART, name)).convert("RGB")
    return np.asarray(im.resize((W * 2, H * 2), Image.LANCZOS, tuple(v * s for v, s in zip(box, im.size * 2))), np.float32) / 255


def soft(a, r):
    if a.ndim == 3:
        return np.dstack([soft(a[..., i], r) for i in range(a.shape[2])])
    r = int(r)
    for axis in (0, 1, 0, 1):  # two box blurs each way
        pad = [(r + 1, r) if k == axis else (0, 0) for k in range(2)]
        c = np.cumsum(np.pad(a, pad, "edge"), axis, np.float64)
        n = c.shape[axis]
        a = (np.take(c, range(2 * r + 1, n), axis) - np.take(c, range(0, n - 2 * r - 1), axis)) / (2 * r + 1)
    return a.astype(np.float32)


def sample(a, x, y):
    """Smooth lookup, x and y in cape pixels."""
    x, y = np.clip(x * 2 - .5, 0, W * 2 - 1.01), np.clip(y * 2 - .5, 0, H * 2 - 1.01)
    i, j = x.astype(int), y.astype(int)
    u, v = (x - i)[..., None], (y - j)[..., None]
    return (a[j, i] * (1 - u) + a[j, i + 1] * u) * (1 - v) + (a[j + 1, i] * (1 - u) + a[j + 1, i + 1] * u) * v


def flow(a, vx, vy, t):
    """Paint that keeps running along (vx, vy) and still loops: two copies, half a loop apart."""
    p, q = t % 1, (t + .5) % 1
    k = (1 - abs(2 * p - 1))
    k = np.float32(k * k * (3 - 2 * k))
    return sample(a, X - vx * (p - .5), Y - vy * (p - .5)) * k + sample(a, X - vx * (q - .5), Y - vy * (q - .5)) * (1 - k)


def along(a, gx, gy):
    """Direction of the brush strokes, pointing the way (gx, gy) roughly does."""
    g = a.mean(2)
    dy, dx = np.gradient(soft(g, 1))
    xx, yy, xy = soft(dx * dx, 6), soft(dy * dy, 6), soft(dx * dy, 6)
    th = .5 * np.arctan2(2 * xy, xx - yy) + math.pi / 2
    vx, vy = np.cos(th), np.sin(th)
    s = np.sign(vx * gx + vy * gy) + 1e-3
    vx, vy = soft(vx * s, 5), soft(vy * s, 5)
    n = np.sqrt(vx * vx + vy * vy) + 1e-3
    return vx / n, vy / n


def screen(a, b):
    return 1 - (1 - np.clip(a, 0, 1)) * (1 - np.clip(b, 0, 1))


def dots(points):
    """Glowing points: x, y, size, colour (0..1), strength."""
    out = np.zeros((H * 2, W * 2, 3), np.float32)
    for x, y, r, col, k in points:
        if k > .01:
            d = (X - x) ** 2 + (Y - y) ** 2
            out += (np.exp(-d / (r * r)) + .35 * np.exp(-d / (r * r * 9)))[..., None] * np.array(col, np.float32) * k
    return out


def starry():
    a = load("starry.jpg", (.11, 0, .11 + .625 * 1014 / 1280, 1))
    # The sky turns around its two swirls; the village and the cypress stand still.
    gx, gy = np.zeros_like(X) + .25, np.zeros_like(X)
    for cx, cy, r, turn in ((118, 92, 46, 1), (150, 118, 26, -1)):
        d = np.exp(-((X - cx) ** 2 + (Y - cy) ** 2) / (r * r)) * 3
        gx += -(Y - cy) / r * d * turn
        gy += (X - cx) / r * d * turn
    vx, vy = along(a, gx, gy)
    dark = soft((a.mean(2) < .27).astype(np.float32), 5)
    sky = np.clip((166 - Y) / 14, 0, 1) * np.clip(1.25 - 2.2 * dark, 0, 1)
    warm = np.clip((a[..., 0] - a[..., 2]) * 3 + .1, 0, 1) * np.clip(a.mean(2) * 2.4 - .9, 0, 1)
    halo = soft(warm, 7)[..., None] * np.array([1, .82, .35], np.float32)
    phase = np.sin(X / 17) * 2 + np.cos(Y / 13) * 2
    for i in range(N):
        t = i / N
        b = flow(a, vx * sky * 13, vy * sky * 13, t)
        glow = .55 + .45 * np.sin(TAU * t + phase)
        yield done(screen(b * 1.04, halo * (glow * 1.1)[..., None]))


def storm():
    a = load("greatwave-full.jpg", (.06, 0, .06 + .625 * 403 / 600, 1))
    g = a.mean(2)
    vx, vy = along(a, np.ones_like(X), -np.clip((140 - Y) / 60, -.2, 1))
    sea = np.clip((Y - 60) / 40, 0, 1) * np.clip((.8 - g) * 4, 0, 1)
    foam = np.clip((g - .72) * 4, 0, 1) * np.clip((Y - 25) / 40, 0, 1)
    night = np.array([.30, .46, .84], np.float32) * (.45 + .55 * np.clip((Y - 20) / 110, 0, 1))[..., None]
    r = random.Random(4)
    spray = [(r.random() * W, r.random() * H, .5 + r.random() * .9, r.choice([1, 1, 2]), r.random()) for _ in range(46)]
    bolts = []
    for x, seed in ((126, 1), (96, 8)):
        q, pts = random.Random(seed), [(x, -4)]
        while pts[-1][1] < 118:
            pts.append((pts[-1][0] + q.uniform(-9, 8), pts[-1][1] + q.uniform(6, 13)))
        im = Image.new("L", (W * 2, H * 2)); d = ImageDraw.Draw(im)
        d.line([(u * 2, v * 2) for u, v in pts], fill=255, width=4)
        k = len(pts) // 2
        side = [pts[k]]
        for _ in range(5):
            side.append((side[-1][0] + q.uniform(3, 9), side[-1][1] + q.uniform(4, 10)))
        d.line([(u * 2, v * 2) for u, v in side], fill=170, width=2)
        b = np.asarray(im, np.float32) / 255
        bolts.append(b + soft(b, 5) * 1.6 + soft(b, 16) * 1.5)
    behind = np.clip(1 - soft((g < .55).astype(np.float32), 1) * 1.2, .12, 1)
    for i in range(N):
        t = i / N
        b = flow(a, vx * sea * 11, vy * sea * 11, t)
        flash = max(0, 1 - abs(i - 7) / 2.5) if i != 8 else .25
        flash2 = max(0, 1 - abs(i - 20) / 2.5)
        lit = b * night * (.62 + .75 * max(flash, flash2)) + b * foam[..., None] * np.array([.42, .60, .74], np.float32) * (.7 + .3 * np.sin(TAU * t + X / 9))[..., None]
        for k, bolt in ((flash, bolts[0]), (flash2, bolts[1])):
            lit = screen(lit, (bolt * behind * k)[..., None] * np.array([.80, .90, 1], np.float32))
        drops = [((x + 26 * ((p + t * s) % 1)) % W, (y - 40 * ((p + t * s) % 1)) % H, z, (.75, .9, 1), math.sin(math.pi * ((p + t * s) % 1)) * .7) for x, y, z, s, p in spray]
        yield done(screen(lit, dots(drops)))


def hole():
    """A black hole: the far side of its disk is bent up and around the shadow."""
    cx, cy, R = 80, 116, 31
    ca, sa = math.cos(-.30), math.sin(-.30)
    x, y = (X - cx) * ca - (Y - cy) * sa, (X - cx) * sa + (Y - cy) * ca
    r = np.sqrt(x * x + y * y) + 1e-3
    noise = np.random.default_rng(3).random((3, 64, 256)).astype(np.float32)

    def streaks(ang, rad, t):
        """Gas: long arcs, turning a whole number of times per loop."""
        v = 0
        for k, (turns, rows) in enumerate(((1, 9), (2, 17), (1, 31))):
            u = ((ang / TAU + t * turns) % 1) * 24
            w = np.clip(rad * rows, 0, 62.9)
            i, j = u.astype(int), w.astype(int)
            f, h = u - i, w - j
            f, h = f * f * (3 - 2 * f), h * h * (3 - 2 * h)
            n = noise[k]
            i2 = (i + 1) % 24
            v = v + ((n[j, i] * (1 - f) + n[j, i2] * f) * (1 - h) + (n[j + 1, i] * (1 - f) + n[j + 1, i2] * f) * h) / (k + 1.5)
        return np.clip(v / 1.35 * 1.5 - .35, 0, 1.3)

    def fire(k, side):
        k = np.clip(k * (1 + .55 * side), 0, 1.6)[..., None]
        return k * np.array([1.05, .52, .16], np.float32) + k ** 2.6 * np.array([.35, .55, .55], np.float32)
    q = random.Random(12)
    sky = [(q.random() * W, q.random() * H, .45 + .5 * q.random() ** 3, q.choice([(1, .95, .85), (.7, .85, 1), (1, .75, .6)]), .3 + .7 * q.random(), q.random()) for _ in range(120)]
    neb = np.zeros((H * 2, W * 2, 3), np.float32)
    for _ in range(16):
        u, v, s = q.random() * W, q.random() * H, 24 + 34 * q.random()
        neb += np.exp(-((X - u) ** 2 + (Y - v) ** 2) / (s * s))[..., None] * np.array(q.choice([(.10, .03, .05), (.03, .05, .12), (.09, .05, .02)]), np.float32)
    side = -x / (r + 6)
    for i in range(N):
        t = i / N
        b = neb + .012 + dots([(u, v, s, c, k * (.65 + .35 * math.sin(TAU * (t + p)))) for u, v, s, c, k, p in sky])
        # bent light of the far side
        rad = (r - R * 1.10) / 32
        ring = np.where((rad > 0) & (rad < 1), (1 - np.clip(rad, 0, 1)) ** 1.6, 0)
        ring *= np.clip(.42 + .58 * np.clip(-y / (r + 1) + .35, 0, 1) * 1.3, 0, 1)
        b = screen(b, fire(ring * (.35 + 1.0 * streaks(np.arctan2(y, x), np.clip(rad, 0, 1), t)), side))
        b *= np.clip((r - R) / 1.2, 0, 1)[..., None]
        b = screen(b, (np.exp(-((r - R * 1.045) / 1.1) ** 2) * (1 + .5 * side))[..., None] * np.array([1, .86, .62], np.float32))
        # the near side crosses in front
        ye = y / .16
        e = np.sqrt(x * x + ye * ye) + 1e-3
        rad = (e - R * 1.35) / 78
        disk = np.where((rad > 0) & (rad < 1), np.clip(rad * 9, 0, 1) * (1 - np.clip(rad, 0, 1)) ** 1.3, 0)
        near = np.clip((y + 1.5) / 2.5, 0, 1) + np.where(np.abs(x) > R * 1.02, 1, 0) * np.clip(1 - (y + 1.5) / 2.5, 0, 1)
        k = disk * np.clip(near, 0, 1)
        b = b * (1 - np.clip(k * 1.5, 0, .92))[..., None]
        b = screen(b, fire(k * (.45 + 1.15 * streaks(np.arctan2(ye, x), np.clip(rad, 0, 1), t)), -x / (e + 1)))
        light = soft(np.clip(b - .35, 0, 1), 7)
        yield done(screen(b, light * .9))


def golden():
    """Our logo as living gold: the pixels of the picture, lit by a light that runs over them."""
    logo = Image.open(os.path.join(ART, "logo", "logo.png")).convert("RGB")
    c = [[logo.getpixel((int((x + .5) * logo.width / 10), int((y + .5) * logo.height / 20))) for x in range(10)] for y in range(20)]
    q = random.Random(9)
    grain = [[q.random() for _ in range(20)] for _ in range(32)]
    fall = [(q.randrange(W), q.random(), q.choice([1, 1, 2]), q.choice([3, 4, 6]), q.random()) for _ in range(34)]
    for i in range(N):
        t = i / N
        im = Image.new("RGB", (W, H)); d = ImageDraw.Draw(im); g = Image.new("RGB", (W, H)); e = ImageDraw.Draw(g)
        for y in range(32):
            for x in range(20):
                n = grain[y][x]
                sweep = max(0, 1 - abs(((x * .5 + y * .55) / 22 - t * 1 + n * .05) % 1 - .5) * 7)
                k = .16 + .16 * n + .55 * sweep
                d.rectangle((x * 8, y * 8, x * 8 + 7, y * 8 + 7), fill=(int(255 * k), int(176 * k), int(52 * k)))
        for y in range(20):
            for x in range(10):
                r, gg, b = c[y][x]
                if r > 150 and b < 90:
                    continue
                light = (r * .3 + gg * .59 + b * .11) / 255
                pulse = .82 + .18 * math.sin(TAU * t + y * .3)
                col = tuple(int(v * pulse) for v in (255, 246, 214)) if light > .55 else (int(60 + 150 * light), int(28 + 100 * light), int(4 + 20 * light))
                box = (x * 16, 48 + y * 8, x * 16 + 15, 55 + y * 8)
                d.rectangle(box, fill=col)
                if light > .55:
                    e.rectangle(box, fill=(210, 150, 60))
        for x, y0, s, z, p in fall:
            f = (y0 - t * s) % 1
            a = math.sin(math.pi * f)
            box = (x, f * H, x + z, f * H + z)
            e.rectangle(box, fill=(int(255 * a), int(225 * a), int(130 * a)))
        yield ImageChops.screen(ImageChops.screen(im, g.filter(ImageFilter.GaussianBlur(7))), g.filter(ImageFilter.GaussianBlur(.6)).point(lambda v: v // 3))


def holo(file):
    """Like a rare card: rainbow foil that runs over the picture, sparkles, a shining edge."""
    crop = next(c for f, _, _, c in anime.STILL if f == file)
    face = anime.cut(Image.open(os.path.join(anime.DIR, file + ".jpg")), *crop)
    a = np.asarray(face.resize((W * 2, H * 2), Image.LANCZOS), np.float32) / 255
    lum = a.mean(2)
    q = random.Random(file)
    stars = [(6 + q.random() * (W - 12), 6 + q.random() * (H - 12), 1.5 + 3.5 * q.random() ** 2, q.random()) for _ in range(26)]
    edge = np.minimum(np.minimum(X, W - X), np.minimum(Y, H - Y))
    frame = np.clip((5.5 - edge) / .8, 0, 1)
    inner = np.exp(-((edge - 6.4) / .7) ** 2)
    cells = (np.sin((X + Y) * TAU / 11) * np.sin((X - Y) * TAU / 11) + 1) / 2

    def hue(h):
        return np.dstack([np.clip(np.abs(((h + s) % 1) * 6 - 3) - 1, 0, 1) for s in (0, 2 / 3, 1 / 3)]).astype(np.float32)
    for i in range(N):
        t = i / N
        d = (X * .9 + Y * .55) / 120
        band = np.exp(-(((d - t * 2 + .5) % 1 - .5) / .17) ** 2) + .55 * np.exp(-(((d * 1 - t * 2 + .12) % 1 - .5) / .06) ** 2)
        foil = hue(d * 1.6 - t * 2 + cells * .12) * (band * (.20 + .28 * lum) * (.65 + .6 * cells))[..., None]
        b = screen(a * (1 - .10 * band)[..., None], foil)
        gold = .55 + .45 * np.sin(TAU * (d * 1.4 - t * 2))
        ring = np.dstack([.72 + .28 * gold, .52 + .40 * gold, .18 + .55 * gold ** 3])
        b = b * (1 - frame)[..., None] + ring * frame[..., None]
        b = b * (1 - .7 * inner)[..., None]
        for x, y, s, p in stars:
            k = max(0, math.sin(TAU * (t + p))) ** 5
            if k > .02:
                u, v = np.abs(X - x), np.abs(Y - y)
                b = screen(b, (np.exp(-(u * 3.2 + v * .55) / s) + np.exp(-(v * 3.2 + u * .55) / s))[..., None] * np.float32(k))
        yield done(b)


def miku():
    for f in ImageSequence.Iterator(Image.open(os.path.join(ART, "miku.gif"))):
        yield f.convert("RGB").resize((W, H), Image.LANCZOS)


CAPES = [
    ("starry", "Living Starry Night", 100, starry), ("storm", "The Great Storm", 80, storm), ("hole", "Event Horizon", 80, hole),
    ("golden", "Golden Soul", 80, golden), ("holo_makima", "Holo Makima", 90, lambda: holo("makima 5")),
    ("holo_rem", "Holo Rem", 90, lambda: holo("rem 4")), ("miku", "Miku Live", 80, miku),
]


def capes():
    """(id, name, frames, milliseconds). Drawing takes minutes, so finished ones
    are kept in scripts/art/mythic; delete one there to draw it again."""
    keep = os.path.join(ART, "mythic")
    os.makedirs(keep, exist_ok=True)
    for id, name, ms, draw in CAPES:
        path = os.path.join(keep, id + ".jpg")
        if not os.path.exists(path):
            strip = Image.new("RGB", (W * N, H))
            for i, f in enumerate(draw()):
                strip.paste(f, (W * i, 0))
            strip.save(path, quality=95, subsampling=0)
        strip = Image.open(path).convert("RGB")
        yield id, name, [strip.crop((W * i, 0, W * i + W, H)) for i in range(N)], ms
