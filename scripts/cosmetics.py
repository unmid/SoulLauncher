"""Draws every Soul cosmetic and writes public/cosmetics/.

    python scripts/cosmetics.py

catalog.json is read by the launcher page, the launcher core and the game, so
an item added here shows up in all three. Drawn designs are our own, the
paintings in scripts/art are in the public domain. scripts/anime.py has the
anime pictures and GIFs, which belong to their makers.

Models are lists of colored boxes in skin pixels: x right, y up, z towards the
face. Head models start at the neck, back models at the top of the body.
"""
import glob, json, math, os, random
from PIL import Image, ImageDraw, ImageSequence
import anime, mythic

OUT = os.path.join(os.path.dirname(__file__), "..", "public", "cosmetics")
ART = os.path.join(os.path.dirname(__file__), "art")
os.makedirs(os.path.join(OUT, "capes", "small"), exist_ok=True)
for old in glob.glob(os.path.join(OUT, "capes", "**", "*.*"), recursive=True):
    os.remove(old)
ITEMS = []
RARITY = [(0, "common"), (2, "uncommon"), (10, "rare"), (25, "epic"), (100, "legendary")]


FREE = ("cape_soul", "hat_cap", "face_shades", "back_pack", "aura_motes", "badge_soul")


def cost(slot, hours, frames, art, wings):
    """How much an item is worth next to the others, before dear()."""
    if wings:
        price = 480 * hours ** .28  # 900 to 2600
    elif slot == "cape":
        price = hours * 10 if art or frames == 1 else 250 * hours ** .28  # 300 to 1400
    else:
        price = 12 * hours ** .68
    return max(10, price)


def dear(price):
    """Coins. Playing gives 10 an hour and the daily wheel about 6 a day, so two
    hours a day are 26 coins. The first things take a day, pictures one to two
    weeks, moving capes one to three months and the best wings half a year:
    cheap things cost 1.5 times their worth, the dearest 1.8 times."""
    price *= 1.5 + .3 * min(1, math.log(max(price, 10) / 10) / math.log(257))
    step = 5 if price < 200 else 10 if price < 1000 else 50
    return step * round(price / step)


def item(slot, id, name, hours=0, coins=None, wheel=False, art=False, wings=False, **data):
    """hours: how hard it is to get. coins: a price of its own. wheel: can only be won on the daily wheel."""
    id = f"{slot}_{id}"
    price = 0 if wheel or id in FREE else cost(slot, hours, data.get("frames", 0), art, wings)
    if coins is not None:
        price = coins
    worth, price = price, dear(price) if price else 0
    if wheel:
        rarity = "mythic"
    elif wings:
        rarity = "legendary" if worth > 1100 else "epic"
    elif slot == "cape" and price:
        rarity = "rare" if art else "uncommon" if data["frames"] == 1 else "legendary" if worth > 800 else "epic"
    else:
        rarity = [r for h, r in RARITY if hours >= h][-1]
    ITEMS.append(dict(id=id, slot=slot, name=name, rarity=rarity, price=price, **(dict(wheel=True) if wheel else {}), **(dict(wings=True) if wings else {}), **data))


def rgb(h, a=255):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (a,)


def mix(a, b, t):
    a, b = rgb(a), rgb(b)
    return "#%02x%02x%02x" % tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3))


# ---- capes -------------------------------------------------------------------
# The outside of a cape is 10 x 16. Drawn at 60 px per unit, stored at 10.
U, S = 60, 10
W, H = 10 * U, 16 * U


class Art:
    def __init__(self, bg):
        self.im = Image.new("RGBA", (W, H), rgb(bg))
        self.d = ImageDraw.Draw(self.im)

    def _pts(self, pts):
        return [(x * U, y * U) for x, y in pts]

    def poly(self, pts, c, a=255):
        self._over(lambda d: d.polygon(self._pts(pts), fill=rgb(c, a)), a)

    def circle(self, x, y, r, c, a=255):
        self._over(lambda d: d.ellipse([(x - r) * U, (y - r) * U, (x + r) * U, (y + r) * U], fill=rgb(c, a)), a)

    def ring(self, x, y, r, w, c, a=255):
        self._over(lambda d: d.ellipse([(x - r) * U, (y - r) * U, (x + r) * U, (y + r) * U], outline=rgb(c, a), width=max(1, round(w * U))), a)

    def rect(self, x, y, w, h, c, a=255):
        self._over(lambda d: d.rectangle([x * U, y * U, (x + w) * U - 1, (y + h) * U - 1], fill=rgb(c, a)), a)

    def line(self, pts, w, c, a=255):
        def go(d):
            d.line(self._pts(pts), fill=rgb(c, a), width=max(1, round(w * U)), joint="curve")
            for x, y in (pts[0], pts[-1]):
                r = w / 2
                d.ellipse([(x - r) * U, (y - r) * U, (x + r) * U, (y + r) * U], fill=rgb(c, a))
        self._over(go, a)

    def arc(self, x, y, r, a0, a1, w, c, a=255):
        self.line([(x + r * math.cos(math.radians(t)), y + r * math.sin(math.radians(t))) for t in frange(a0, a1, 3)], w, c, a)

    def star(self, x, y, r, c, n=5, inner=.42, turn=0, a=255):
        self.poly([(x + (r if i % 2 == 0 else r * inner) * math.sin(math.pi * i / n + turn),
                    y - (r if i % 2 == 0 else r * inner) * math.cos(math.pi * i / n + turn)) for i in range(2 * n)], c, a)

    def _over(self, draw, a):
        if a >= 255:
            draw(self.d)
            return
        layer = Image.new("RGBA", self.im.size, (0, 0, 0, 0))
        draw(ImageDraw.Draw(layer))
        self.im = Image.alpha_composite(self.im, layer)
        self.d = ImageDraw.Draw(self.im)


def frange(a, b, step):
    n = max(1, round(abs(b - a) / step))
    return [a + (b - a) * i / n for i in range(n + 1)]


def s_mark(a, x, y, r, c, w=.62):
    """The Soul S: two arcs."""
    a.line([(x + r * .5 * math.cos(math.radians(t)), y - r * .5 + r * .5 * math.sin(math.radians(t))) for t in frange(-35, -270, 4)]
           + [(x + r * .5 * math.cos(math.radians(t)), y + r * .5 + r * .5 * math.sin(math.radians(t))) for t in frange(-90, 145, 4)], w, c)


def card(id, faces):
    """A small film of a moving cape for the Locker cards: its frames below each
    other, 80 x 128 each. The full sheets would take 12 MB of memory apiece."""
    strip = Image.new("RGB", (80, 128 * len(faces)))
    for i, f in enumerate(faces):
        strip.paste(f.convert("RGB").resize((80, 128), Image.LANCZOS), (0, 128 * i))
    strip.save(os.path.join(OUT, "capes", "small", id + ".jpg"), quality=86, optimize=True)


def save_cape(id, name, bg, draw, frames=1, ms=100, inside=None, **need):
    sheet = Image.new("RGBA", (22 * S, 17 * S * frames))
    faces = []
    for f in range(frames):
        art = Art(bg)
        draw(art, f / frames) if frames > 1 else draw(art)
        face = art.im.resize((10 * S, 16 * S), Image.LANCZOS)
        faces.append(art.im)
        y = 17 * S * f
        sheet.paste(rgb(inside or mix(bg, "#000000", .25)), [0, y, 22 * S, y + 17 * S])
        sheet.paste(face, (S, y + S))
        # The thin edges continue the picture.
        sheet.paste(face.crop((0, 0, 1, 16 * S)).resize((S, 16 * S)), (0, y + S))
        sheet.paste(face.crop((10 * S - 1, 0, 10 * S, 16 * S)).resize((S, 16 * S)), (11 * S, y + S))
        sheet.paste(face.crop((0, 0, 10 * S, 1)).resize((10 * S, S)), (S, y))
        sheet.paste(face.crop((0, 16 * S - 1, 10 * S, 16 * S)).resize((10 * S, S)), (11 * S, y))
    if frames > 1:
        card(id, faces)
    path = f"capes/{id}.png"
    sheet.convert("RGB").quantize(128, dither=Image.Dither.NONE).save(os.path.join(OUT, path), optimize=True)
    item("cape", id, name, tex=path, frames=frames, ms=ms, **need)


def cape(id, name, bg, **kw):
    return lambda draw: save_cape(id, name, bg, draw, **kw)


INK, PAPER = "#141416", "#ecebe7"


def loop_noise(x, t, seed, n=4):
    """Smooth and exactly periodic in t (0..1)."""
    r = random.Random(seed)
    return sum(math.sin(x * r.uniform(.5, 1.6) * (k + 1) * .7 + 2 * math.pi * t * r.choice([1, 2, -1]) + r.uniform(0, 6)) / (k + 1) for k in range(n)) / 1.8


# Simple ones that stand still: the first things to buy.
@cape("racer", "Racer", "#b3322b", hours=1.5)
def _(a):
    a.rect(3.1, 0, 1.6, 16, PAPER); a.rect(5.3, 0, 1.6, 16, PAPER)
    a.circle(5, 6, 2.5, INK); a.circle(5, 6, 2.15, PAPER)
    a.line([(4.3, 5), (5.7, 5), (4.7, 7.3)], .55, INK)


@cape("ace", "Ace", "#f4f1e8", hours=2)
def _(a):
    def spade(x, y, r, up=1):
        a.circle(x - r * .48, y + up * r * .25, r * .52, INK); a.circle(x + r * .48, y + up * r * .25, r * .52, INK)
        a.poly([(x, y - up * r), (x + r * .93, y + up * r * .08), (x - r * .93, y + up * r * .08)], INK)
        a.poly([(x, y), (x + r * .42, y + up * r * 1.15), (x - r * .42, y + up * r * 1.15)], INK)
    spade(5, 8, 2.7); spade(1.35, 3.1, .6); spade(8.65, 12.9, .6, -1)
    for x, y, k in ((1.35, 1.3, 1), (8.65, 14.7, -1)):
        a.line([(x - .5, y + .6 * k), (x, y - .6 * k), (x + .5, y + .6 * k)], .26, INK); a.line([(x - .28, y + .2 * k), (x + .28, y + .2 * k)], .22, INK)


@cape("volt", "Volt", "#1d2f4d", hours=2.5)
def _(a):
    a.circle(5, 7.6, 3.9, "#28426b")
    a.poly([(6.4, 2.2), (2.4, 8.6), (4.8, 8.6), (3.6, 13.2), (7.9, 6.6), (5.4, 6.6)], "#f2c53d")
    a.poly([(6.4, 2.2), (4.4, 7.4), (7.2, 7.2), (3.6, 13.2), (7.9, 6.6), (5.4, 6.6)], "#ffe08a")


@cape("compass", "Compass", "#1f4a44", hours=3)
def _(a):
    a.ring(5, 7.4, 3.9, .22, "#d9b65b"); a.ring(5, 7.4, 3.3, .1, "#d9b65b")
    a.star(5, 7.4, 2.6, "#8a6a26", 4, .22, math.pi / 4); a.star(5, 7.4, 3.7, "#d9b65b", 4, .2)
    for k in range(4):
        t = math.pi / 2 * k
        a.poly([(5, 7.4), (5 + 3.7 * math.sin(t), 7.4 - 3.7 * math.cos(t)), (5 + .74 * math.sin(t + math.pi / 4), 7.4 - .74 * math.cos(t + math.pi / 4))], "#fbeec2")


def picture(id, name, faces, ms=100, small=False, **need):
    """A cape from finished 10:16 pictures, finer than drawn ones. Many moving
    pictures are stored as JPEG, a quarter of the size."""
    P = 16
    sheet = Image.new("RGB", (22 * P, 17 * P * len(faces)))
    for f, face in enumerate(faces):
        y = 17 * P * f
        sheet.paste(tuple(c // 3 for c in face.resize((1, 1), Image.BOX).getpixel((0, 0))), (0, y, 22 * P, y + 17 * P))
        sheet.paste(face, (P, y + P))
        sheet.paste(face.crop((0, 0, 1, 16 * P)).resize((P, 16 * P)), (0, y + P))
        sheet.paste(face.crop((10 * P - 1, 0, 10 * P, 16 * P)).resize((P, 16 * P)), (11 * P, y + P))
        sheet.paste(face.crop((0, 0, 10 * P, 1)).resize((10 * P, P)), (P, y))
        sheet.paste(face.crop((0, 16 * P - 1, 10 * P, 16 * P)).resize((10 * P, P)), (11 * P, y))
    if len(faces) > 1:
        card(id, faces)
    path = f"capes/{id}." + ("jpg" if small else "png")
    if small:
        sheet.save(os.path.join(OUT, path), quality=90, subsampling=0, optimize=True)
    else:
        sheet.quantize(256).save(os.path.join(OUT, path), optimize=True)
    item("cape", id, name, tex=path, frames=len(faces), ms=ms, **need)


def painting(id, name, hours):
    """Public-domain art, see scripts/art/README.md."""
    picture(id, name, [Image.open(os.path.join(ART, id + ".png")).convert("RGB")], art=True, hours=hours)


# Our logo, and one made from it.
picture("soul", "Soul", [Image.open(glob.glob(os.path.join(ART, "logo", "S1*"))[0]).convert("RGB").resize((160, 256), Image.LANCZOS)])
_logo = Image.open(glob.glob(os.path.join(ART, "logo", "S2*"))[0])
_ms = _logo.info.get("duration", 80)
picture("awakened", "Soul Awakened", [f.convert("RGB").resize((160, 256), Image.LANCZOS) for f in ImageSequence.Iterator(_logo)], _ms, True, coins=500)

for _id, _name, _coins, _faces, _ms in anime.capes():
    picture(_id, _name, _faces, _ms, True, coins=_coins, art=len(_faces) == 1)
for _id, _name, _faces, _ms in mythic.capes():
    picture(_id, _name, _faces, _ms, True, wheel=True)

painting("roses", "White Roses", 10)
painting("irises", "Irises", 11)
painting("oxbow", "Storm Valley", 12)
painting("shower", "Sudden Shower", 14)
painting("akasaka", "Evening Rain", 14)
painting("wheatfield", "Wheat Field", 16)
painting("stormfuji", "Thunder Peak", 17)
painting("tiger", "Tiger", 18)
painting("redfuji", "Red Fuji", 20)
painting("cypresses", "Cypresses", 22)
painting("greatwave", "The Great Wave", 25)


@cape("koi", "Koi", "#16323c", hours=12, frames=30, ms=80)
def _(a, t):
    for x, y, p in ((7.2, 3.4, 0), (2, 13.6, .5), (5.2, 8.4, .25)):
        for k in (0, .5):
            u = (t + p + k) % 1
            a.ring(x, y, .3 + 2.2 * u, .08, mix("#3f7584", "#16323c", u))

    def fish(cx, cy, s, start, c1, c2):
        # Swims a slow oval; every point of the body follows the one before it.
        def path(q):
            b = 6.283 * (start + t) - q
            return cx + 2.5 * math.cos(b), cy + 1.9 * math.sin(b)
        spine = [path(k * .062 * s) for k in range(21)]
        def side(k, w):
            (x0, y0), (x1, y1) = spine[max(0, k - 1)], spine[min(20, k + 1)]
            d = math.hypot(x1 - x0, y1 - y0) or 1
            wig = .16 * math.sin(12.566 * t * 2 - k * .35) * k / 20
            return spine[k][0] + (y1 - y0) / d * -(w + wig), spine[k][1] + (x1 - x0) / d * (w + wig)
        wide = lambda k: s * .55 * math.sin(math.pi * min(1, (k + 1.6) / 21)) ** .7
        a.poly([side(18, .05), side(20, .8 * s), side(19, 0), side(20, -.8 * s)], c1)
        for g in (1, -1):
            a.poly([side(5, g * .3 * s), side(9, g * 1.25 * s), side(9, g * .3 * s)], c1, 210)
        a.poly([side(k, wide(k)) for k in range(20)] + [side(k, -wide(k)) for k in range(19, -1, -1)], c1)
        for k, r in ((3, .33), (8, .4), (14, .24)):
            a.circle(*side(k, .1), r * s, c2)
        for g in (1, -1):
            a.circle(*side(1, g * .26 * s), .08 * s, INK)
    fish(5, 5.2, 1.15, 0, "#f3efe6", "#e0573f"); fish(5, 11, 1.0, .45, "#e98b4a", "#f3efe6")


@cape("sakura", "Sakura", "#f3dfe0", hours=14, frames=30, ms=80)
def _(a, t):
    a.circle(7.1, 4.2, 2.1, "#e8756a")
    a.poly([(0, 16)] + [(x, 13.4 + .4 * math.sin(x * .9)) for x in frange(0, 10, .2)] + [(10, 16)], "#b7c8bd")
    a.line([(-.5, 9.6), (2.2, 7.6), (4.4, 7.4), (6.4, 5.6)], .5, "#3f2a2c"); a.line([(2.2, 7.6), (3.2, 5)], .32, "#3f2a2c"); a.line([(4.4, 7.4), (5.8, 8.2)], .26, "#3f2a2c")
    r = random.Random(9)
    for bx, by in ((3.2, 5), (6.4, 5.6), (5.8, 8.2), (1.4, 8), (4.2, 7.2)):
        for _ in range(9):
            a.circle(bx + r.gauss(0, .7), by + r.gauss(0, .5) + .06 * math.sin(6.28 * t + bx), .42, r.choice(["#f0a3b1", "#e88a9d", "#f9c9d1"]))
    for _ in range(12):
        x, p, v = r.uniform(0, 10), r.random(), 1
        u = (t * v + p) % 1
        px, py, b = x + 1.1 * math.sin(6.28 * u + p * 5), 5 + 12.5 * u - 1, 6.28 * (u * 2 + p)
        a.poly([(px + .26 * math.cos(b), py + .26 * math.sin(b)), (px - .16 * math.sin(b), py + .16 * math.cos(b)), (px - .26 * math.cos(b), py - .26 * math.sin(b)), (px + .16 * math.sin(b), py - .16 * math.cos(b))], "#e88a9d")


@cape("rainwindow", "Neon City", "#0d0f1a", hours=30, frames=24, ms=90)
def _(a, t):
    r = random.Random(12)
    for row, c in enumerate(["#1b2038", "#141828"]):
        x = -.5
        while x < 10:
            w, h = r.uniform(1.2, 2.2), r.uniform(6, 11) - row * 3
            a.rect(x, 16 - h, w - .12, h, c)
            for wy in range(int(h / .7)):
                for wx in range(int(w / .5)):
                    if r.random() < .33:
                        on = r.random() > .16 or (t * 6 + r.random() * 6) % 6 < 3
                        a.rect(x + .15 + wx * .5, 16 - h + .3 + wy * .7, .24, .34, r.choice(["#f2c98a", "#f2c98a", "#56d6c4", "#e0607a"]) if on else c)
            x += w
    glow = "#ff5f7a" if (t * 24) % 24 not in (3, 4, 9) else "#5c2a3a"
    n = lambda x: a.line([(x, 3.4), (x, 2), (x + .9, 3.4), (x + .9, 2)], .18, glow)
    n(1.7); a.line([(4.3, 2), (3.4, 2), (3.4, 3.4), (4.3, 3.4)], .18, glow); a.line([(3.4, 2.7), (4.1, 2.7)], .18, glow); a.ring(5.7, 2.7, .75, .18, glow); n(7.2)
    for _ in range(22):
        x, p = r.uniform(0, 10), r.random()
        y = ((t * 2 + p) % 1) * 18 - 1.5
        a.line([(x, y), (x - .1, y + 1)], .05, "#6f86ad")


@cape("tempest", "Tempest", "#161b26", hours=60, frames=30, ms=70)
def _(a, t):
    r = random.Random(4)
    flash = max(0, 1 - abs(t - .3) * 14) + .6 * max(0, 1 - abs(t - .42) * 18) + max(0, 1 - abs(t - .8) * 14)
    a.rect(0, 0, 10, 16, mix("#161b26", "#6d7ea6", min(1, flash) * .6))
    for i in range(3):
        c = mix(["#3a455c", "#2b3447", "#1f2635"][i], "#c9d6f5", min(1, flash) * (.5 - .12 * i))
        for k in range(9):
            a.circle((k * 1.6 + r.random() + t * 14.4 * (1 if i % 2 else -1)) % 14.4 - 2, .4 + i * 1.3, 1.5 + r.random() * .6, c)
    for t0, seed, x in ((.3, 1, 3.4), (.42, 2, 6.8), (.8, 3, 5)):
        if abs(t - t0) < .055:
            q = random.Random(seed); pts = [(x, 3.6)]
            while pts[-1][1] < 14.5:
                pts.append((pts[-1][0] + q.uniform(-.9, .9), pts[-1][1] + q.uniform(.6, 1.3)))
            a.line(pts, .34, "#7d9cff"); a.line(pts, .15, "#ffffff")
            m = pts[len(pts) // 2]; a.line([m, (m[0] + 1.2, m[1] + 1), (m[0] + 1.6, m[1] + 2.4)], .12, "#dbe6ff")
    for _ in range(30):
        x, p = r.uniform(0, 12), r.random()
        y = ((t * 3 + p) % 1) * 18 - 1.5
        a.line([(x, y), (x - .35, y + 1)], .05, "#6b7c9c")


@cape("phoenix", "Phoenix", "#1b0f14", hours=120, frames=30, ms=70)
def _(a, t):
    r = random.Random(31)
    for _ in range(24):
        x, p = r.uniform(0, 10), r.random(); u = (t + p) % 1
        a.circle(x + .5 * math.sin(6.28 * u + p * 9), 15.5 - 15 * u, .15 * (1 - u) + .03, "#f29a3f")
    flap = math.sin(6.28 * t)
    for g in (1, -1):
        for i in range(9):
            b = math.radians(-62 + i * 15 + flap * 13 * (1 - i / 14)); l = 5.2 - i * .33
            x0, y0 = 5 + g * .3, 6.6 + i * .16
            tip = (x0 + g * l * math.cos(b), y0 + l * math.sin(b) * .95)
            mid = (x0 + g * l * .55 * math.cos(b - .25), y0 + l * .55 * math.sin(b - .25))
            low = (x0 + g * l * .55 * math.cos(b + .16), y0 + l * .55 * math.sin(b + .16))
            a.poly([(x0, y0), mid, tip, low], mix("#c4322a", "#f9c55a", i / 9 + .08 * math.sin(6.28 * t + i)))
    for i in range(5):
        x = (i - 2) * .55
        a.line([(5 + x * q * .8 + .35 * math.sin(6.28 * t - q * 2 + i) * q / 3, 8.6 + q * 2) for q in frange(0, 3.1 - abs(i - 2) * .4, .15)], .34, ["#c4322a", "#ec7a32", "#f9d071", "#ec7a32", "#c4322a"][i])
    a.poly([(5, 4), (5.75, 6), (5.6, 8.4), (5, 9.8), (4.4, 8.4), (4.25, 6)], "#f2913a"); a.poly([(5, 5.4), (5.35, 7), (5, 9), (4.65, 7)], "#fbe19a")
    a.circle(5, 4.2, .62, "#f2913a"); a.poly([(5.45, 4), (6.3, 4.4), (5.45, 4.6)], "#fbe19a"); a.circle(5.15, 4.1, .12, INK)
    for q in (-.35, 0, .35):
        a.line([(5, 3.7), (5 + q + .1 * flap, 2.7)], .13, "#f9d071")


@cape("rift", "The Rift", "#04050c", wheel=True, frames=40, ms=60)
def _(a, t):
    import numpy as np
    yy, xx = np.mgrid[0:320, 0:200] / 20.0
    dx, dy = xx - 5, (yy - 7.6) / 1.35
    rad, ang = np.hypot(dx, dy) + 1e-6, np.arctan2(dy, dx)
    tw = 2 * math.pi * t
    arms = .5 + .5 * np.sin(3 * ang + 5.2 * np.log(rad + .3) - 3 * tw / 3 * 3)
    fine = .5 + .5 * np.sin(7 * ang - 6 * np.log(rad + .2) + tw * 2 + 1.5 * np.sin(rad * 2 - tw))
    glow = np.exp(-((rad - 2.0) / .33) ** 2) * (1 + .25 * np.sin(5 * ang + tw))
    fall = np.exp(-(rad / 5.2) ** 2)
    out = np.zeros((320, 200, 3))
    for k, (c1, c2, c3) in enumerate(((22, 60, 235), (120, 205, 250), (175, 235, 255))):
        out[..., k] = 6 + c1 * arms ** 2 * fall + c2 * .55 * (arms * fine) ** 2 * fall + c3 * glow
    hole = 1 / (1 + np.exp((1.75 - rad) * 9)); out *= hole[..., None]
    im = Image.fromarray(np.clip(out, 0, 255).astype("uint8")).convert("RGBA").resize((W, H), Image.BICUBIC)
    a.im = im; a.d = ImageDraw.Draw(a.im)
    r = random.Random(8)
    for _ in range(70):
        b, p, z = r.uniform(0, 6.283), r.random(), r.uniform(.05, .12)
        u = (t + p) % 1; q = 1.8 + 7 * (1 - u) ** 1.4; b += 2.2 * u
        a.circle(5 + q * math.cos(b), 7.6 + 1.35 * q * math.sin(b), z * (1.2 - u), mix("#ffffff", "#7fc8ff", r.random()))
    s_mark(a, 5, 7.6, 1.25, mix("#8fdcff", "#ffffff", .5 + .5 * math.sin(tw)), .28)


@cape("dragon", "Dragon Eye", "#241013", hours=150, frames=24, ms=90)
def _(a, t):
    for row in range(14):
        for col in range(7):
            x, y = col * 1.7 + (.85 if row % 2 else 0) - .2, row * 1.25 + .2
            a.circle(x, y, .98, "#16090b"); a.circle(x, y - .1, .84, mix("#5c1f22", "#34131a", (row % 3) / 2))
    blink = max(0, 1 - abs(t - .8) / .06)
    o = 2.2 * (1 - blink)
    lid = lambda s: [(5 + 4 * math.cos(math.pi * k / 30), 7.4 - s * (o + .35) * math.sin(math.pi * k / 30)) for k in range(31)]
    a.poly(lid(1) + lid(-1)[::-1], "#0b0506")
    if o > .15:
        lens = lambda s, m: [(5 + 3.6 * math.cos(math.pi * k / 30), 7.4 - s * m * o * math.sin(math.pi * k / 30)) for k in range(31)]
        a.poly(lens(1, 1) + lens(-1, 1)[::-1], "#e9a13b")
        a.poly(lens(1, .72) + lens(-1, .72)[::-1], "#f4cf62")
        look = .7 * math.sin(6.28 * t)
        a.poly([(5 + look, 7.4 - o * .95), (5 + look + .42, 7.4), (5 + look, 7.4 + o * .95), (5 + look - .42, 7.4)], "#0b0506")
        a.circle(5 + look - .8, 7.4 - o * .4, .2, "#fff6d8")


# ---- models ------------------------------------------------------------------
class Model:
    def __init__(self, at):
        self.at, self.parts, self.pal, self.flap = at, [], [], False

    def color(self, c):
        if c not in self.pal:
            self.pal.append(c)
        return self.pal.index(c)

    def part(self, pivot=(0, 0, 0), rot=(0, 0, 0), glow=False, alpha=1, swing=None, spin=None, move=None, period=3, phase=0):
        p = dict(pivot=list(pivot), rot=list(rot), boxes=[])
        if glow: p["glow"] = True
        if alpha != 1: p["alpha"] = alpha
        if swing: p["swing"] = list(swing)
        if spin: p["spin"] = list(spin)
        if move: p["move"] = list(move)
        if swing or move:
            p["period"], p["phase"] = period, phase
        self.parts.append(p)
        self.cur = p
        return self

    def box(self, x, y, z, w, h, d, c):
        self.cur["boxes"].append([round(v, 3) for v in (x, y, z, w, h, d)] + [self.color(c)])
        return self

    def ring(self, y, r, h, t, c, z=0, half=False):
        """Square band around the head, outer half-width r."""
        self.box(-r, y, r - t + z, 2 * r, h, t, c)
        self.box(-r, y, -r + z, 2 * r, h, t, c)
        self.box(-r, y, -r + t + z, t, h, 2 * r - 2 * t, c)
        self.box(r - t, y, -r + t + z, t, h, 2 * r - 2 * t, c)
        return self

    def sprite(self, rows, colors, s, x0, y0, z0, d):
        """Pixel picture (top row first) with thickness, as few boxes as possible."""
        w = max(map(len, rows))
        g = [list(r.ljust(w)) for r in rows]
        for y in range(len(g)):
            for x in range(w):
                c = g[y][x]
                if c in " .":
                    continue
                x1 = x
                while x1 < w and g[y][x1] == c:
                    x1 += 1
                y1 = y + 1
                while y1 < len(g) and all(g[y1][k] == c for k in range(x, x1)):
                    y1 += 1
                for yy in range(y, y1):
                    for xx in range(x, x1):
                        g[yy][xx] = " "
                self.box(x0 + x * s, y0 - y1 * s, z0, (x1 - x) * s, (y1 - y) * s, d, colors[c])
        return self

    def mirrored(self):
        """Add every part again on the other side of the body."""
        def flip(q):
            q["pivot"][0] *= -1
            for k in ("rot", "swing", "spin"):
                if k in q:
                    q[k][1] *= -1; q[k][2] *= -1
            q["boxes"] = [[round(-b[0] - b[3], 3)] + b[1:] for b in q["boxes"]]
            for child in q.get("parts", []):
                flip(child)
            return q
        self.parts += [flip(json.loads(json.dumps(p))) for p in self.parts]
        return self

    def bend(self, joint, rot, swing, lag):
        """Split the current part at x = joint; the outer half hangs on it and follows late."""
        inner, outer = [], []
        for x, y, z, w, h, d, c in self.cur["boxes"]:
            if x < joint - .01:
                inner.append([x, y, z, round(min(w, joint - x), 3), h, d, c])
            if x + w > joint + .01:
                x0 = max(x, joint)
                outer.append([round(x0 - joint, 3), y, z, round(x + w - x0, 3), h, d, c])
        self.cur["boxes"] = inner
        self.cur["parts"] = [dict(pivot=[joint, 0, 0], rot=list(rot), boxes=outer, swing=list(swing), period=self.cur["period"], phase=-lag,
                                  **{k: self.cur[k] for k in ("glow", "alpha") if k in self.cur})]
        return self

    def data(self):
        return dict(at=self.at, colors=self.pal, parts=self.parts, **(dict(flap=True) if self.flap else {}))


def model(slot, id, name, m, **need):
    item(slot, id, name, model=m.data(), **need)


def head(**k): return Model("head").part(**k)


# hats
R = 4.65
m = head().box(-R, 7.2, -R, 2 * R, 1.9, 2 * R, "#2b2d33").box(-R + .5, 9.1, -R + .5, 2 * R - 1, .5, 2 * R - 1, "#2b2d33").box(-R + .3, 7.2, R, 2 * R - .6, .5, 3.2, "#1c1d21").box(-1.2, 7.8, R, 2.4, 1.1, .15, "#ecebe7").box(-.4, 9.6, -.4, .8, .3, .8, "#1c1d21")
model("hat", "cap", "Cap", m)
m = head().box(-R, 6.6, -R, 2 * R, 1.2, 2 * R, "#8e3a32").box(-R + .1, 7.8, -R + .1, 2 * R - .2, 1.6, 2 * R - .2, "#b04a3f").box(-R + .9, 9.4, -R + .9, 2 * R - 1.8, .8, 2 * R - 1.8, "#b04a3f").box(-1, 10.2, -1, 2, 1.7, 2, "#ecebe7")
model("hat", "beanie", "Beanie", m)
m = head().ring(5.6, R, 1.3, .5, "#c9443a").box(-.6, 5.4, -R - .4, 1.2, 1.2, .5, "#a8362d")
m.part((.4, 5.8, -R - .2), (18, 0, 14), swing=(8, 0, 5), period=2.4).box(-.4, -4.2, -.15, 1, 4.2, .25, "#c9443a")
m.part((-.4, 5.8, -R - .2), (24, 0, -10), swing=(9, 0, 4), period=2.9).box(-.6, -3.4, -.15, 1, 3.4, .25, "#a8362d")
model("hat", "headband", "Headband", m)
m = head().box(-R, 7.4, -R, 2 * R, 2.2, 2 * R, "#7f8a5c")
for i, (g, y) in enumerate(((1, 7), (1.9, 6.4))):
    m.ring(y, R + g, .65, 1.05, "#6b754c" if i else "#7f8a5c")
m.ring(7.5, R + .08, .5, .2, "#59623e")
model("hat", "bucket", "Bucket Hat", m, hours=2)
m = head().box(-R - 1.4, 7.6, -R - 1.4, 2 * R + 2.8, .6, 2 * R + 2.8, "#1c1d21").box(-R + .5, 8.2, -R + .5, 2 * R - 1, 5.4, 2 * R - 1, "#26272c").ring(8.2, R - .4, 1.1, .3, "#b3362c")
model("hat", "tophat", "Top Hat", m, hours=3)
m = head()
for i in range(7):
    r = 3.3 - i * .48
    m.box(-r, 8.1 + i, -r, 2 * r, 1, 2 * r, ["#e0573f", "#f2c53d", "#5fa8c9"][i % 3])
m.part((0, 15.6, 0), spin=(0, 90, 0)).box(-.9, -.9, -.9, 1.8, 1.8, 1.8, "#ecebe7")
model("hat", "party", "Party Hat", m, hours=2)
m = head().box(-R - .35, 8.35, -.6, 2 * R + .7, .8, 1.2, "#26272c")
for s in (-1, 1):
    m.box(s * (R + .1) - (.35 if s > 0 else .35), 5, -.6, .7, 3.4, 1.2, "#26272c")
    x = R if s > 0 else -R - 1.5
    m.box(x, 2.2, -1.9, 1.5, 3.8, 3.8, "#33353c").box(x + (1.5 if s > 0 else -.25), 2.9, -1.2, .25, 2.4, 2.4, "#e0573f")
model("hat", "headphones", "Headphones", m, hours=5)
CAT = ["...a...", "..aaa..", "..aba..", ".aabaa.", ".abbba.", "aabbbaa"]
m = head()
for s in (-1, 1):
    m.part((s * 2.9, 8, .6), (0, s * 12, -s * 8), swing=(0, 0, 4), period=2.2, phase=.25 * s).sprite(CAT, dict(a="#2b2b2f", b="#d98b93"), .5, -1.75, 3.1, -.5, 1)
model("hat", "cat", "Cat Ears", m, hours=6)
m = head()
for s in (-1, 1):
    m.part((s * 3.1, 8, 1), (0, 0, -s * 16)).box(-.9, -.4, -.9, 1.8, 1.8, 1.8, "#3a2a26").box(-.7 + s * .3, 1.4, -.7, 1.4, 1.7, 1.4, "#5a3b32").box(-.5 + s * .5, 3.1, -.5, 1, 1.4, 1, "#8c5a45").box(-.3 + s * .5, 4.5, -.3, .6, 1, .6, "#d9b28c")
model("hat", "horns", "Horns", m, hours=10)
m = head().ring(7.4, R + .1, 1.6, .55, "#e4b04a")
r = R + .1
for x in (-r, -1.6, .55, r - 1.05) if False else (-r, -.7, r - 1.4):
    for z in (-r, r - .55):
        m.box(x, 9, z, 1.4, 1.5, .55, "#f0c768")
for z in (-.7,):
    for x in (-r, r - .55):
        m.box(x, 9, z, .55, 1.5, 1.4, "#f0c768")
for x, z, w, d in ((-.6, r, 1.2, .2), (-.6, -r - .2, 1.2, .2), (r, -.6, .2, 1.2), (-r - .2, -.6, .2, 1.2)):
    m.box(x, 7.7, z, w, 1, d, "#c9443a")
model("hat", "crown", "Crown", m, hours=20)
m = head().box(-R - 1.8, 7.3, -R - 1.8, 2 * R + 3.6, .55, 2 * R + 3.6, "#2a3350").box(-R + .3, 7.85, -R + .3, 2 * R - .6, 2, 2 * R - .6, "#34406a").ring(7.85, R - .2, .8, .3, "#e4b04a")
m.box(-3.4, 9.85, -3.8, 6.8, 2, 6.8, "#34406a").box(-2.5, 11.85, -3.6, 5, 1.9, 5, "#2e395e").box(-1.6, 13.75, -3.9, 3.2, 1.7, 3.2, "#34406a").box(-.8, 15.2, -5, 1.6, 1.2, 2.2, "#2e395e")
for x, y, z in ((-1.4, 10.6, 3), (1.6, 12.6, 1.4), (-2, 8.9, R - .3)):
    m.box(x, y, z, .7, .7, .15, "#f0c768")
model("hat", "wizard", "Wizard Hat", m, hours=15)
ANT = ["......a....", ".a....a..a.", ".a...aa..a.", ".aa..a..aa.", "..a.aa.aa..", "..aaa.aa...", "....aaa....", ".....a.....", ".....a....."]
m = head()
for s in (-1, 1):
    rows = ANT if s > 0 else [r[::-1] for r in ANT]
    m.part((s * 2.4, 7.8, 0), (0, -s * 14, -s * 16)).sprite(rows, dict(a="#9c7650"), .75, -4.1, 6.6, -.45, .9)
model("hat", "antlers", "Antlers", m, hours=30)
m = head(pivot=(0, 11.2, 0), rot=(8, 0, 0), glow=True, move=(0, .35, 0), period=3)
r = 3.2
for x, z, w, d in ((-1.8, r - .7, 3.6, .7), (-1.8, -r, 3.6, .7), (-r, -1.8, .7, 3.6), (r - .7, -1.8, .7, 3.6), (-2.6, 1.8, .9, .9), (1.7, 1.8, .9, .9), (-2.6, -2.7, .9, .9), (1.7, -2.7, .9, .9)):
    m.box(x, 0, z, w, .6, d, "#ffe9a6")
model("hat", "halo", "Halo", m, hours=40)
m = head().box(-R, 6.6, -R, 2 * R, 2.4, 2 * R, "#30343c").box(-R + .7, 9, -R + .7, 2 * R - 1.4, .9, 2 * R - 1.4, "#3c414b").box(-R - .5, 6.2, R - .1, 2 * R + 1, .8, 1, "#22252c")
for i, y in enumerate((5.9, 4.7, 3.5)):
    g = .4 + i * .45
    m.box(-R - g, y, -R - g, 2 * R + 2 * g, .9, .7, "#a8362d")
    for s in (-1, 1):
        m.box(s * (R + g) - (.7 if s > 0 else 0), y, -R - g + .7, .7, .9, 6.4, "#a8362d")
for s in (-1, 1):
    m.part((s * .8, 8.2, R + .3), (0, 0, -s * 34)).box(-.45, 0, -.2, .9, 4.6, .4, "#e4b04a")
m.part().box(-1, 7.4, R, 2, 1.6, .5, "#e4b04a")
model("hat", "samurai", "Samurai", m, hours=60)
m = head()
for i in range(8):
    ang = math.pi / 4 * i
    m.part((3.6 * math.sin(ang), 8, 3.6 * math.cos(ang)), (0, 45 * i, 0), glow=True, move=(0, .25, 0), period=1.1, phase=i * .37).box(-1.2, -.2, -.5, 2.4, 1.6, 1, "#d3562c").box(-.8, 1.4, -.4, 1.6, 1.4, .8, "#ec8a3a").box(-.4, 2.8, -.3, .8, 1.3, .6, "#f9d071")
model("hat", "inferno", "Inferno Crown", m, hours=120)
m = head()
for i in range(3):
    m.part((0, 12.2, 0), (20 + i * 55, i * 60, i * 35), glow=True, spin=(0, 60 + i * 25, 0))
    r = 3.6 - i * .85
    for x, y, z, w, h, d in ((-r, -r, 0, 2 * r, .35, .35), (-r, r - .35, 0, 2 * r, .35, .35), (-r, -r, 0, .35, 2 * r, .35), (r - .35, -r, 0, .35, 2 * r, .35)):
        m.box(x, y, z, w, h, d, ["#d8e6ee", "#8fc3d8", "#5b93b5"][i])
m.part((0, 12.2, 0), glow=True, spin=(0, 120, 0)).box(-.6, -.6, -.6, 1.2, 1.2, 1.2, "#ffffff")
model("hat", "orbit", "Orrery", m, hours=300)

# faces
F = 4.55
m = head()
for s in (-1, 1):
    # Lens narrower at the bottom, in front of the eye (skin rows 3 to 5 above the chin).
    for y, x0, x1 in ((3.95, .45, 3.75), (3.35, .6, 3.6), (2.85, 1.0, 3.2)):
        h = {3.95: 1.15, 3.35: .6, 2.85: .5}[y]
        m.box(min(s * x0, s * x1), y, F + .12, x1 - x0, h, .28, "#0e0f12")
    m.box(s * 2.1 - 1.75, 5.05, F + .08, 3.5, .35, .42, "#1f2126")
    m.box(s * 2.1 - 1.25, 4.45, F + .4, .85, .3, .04, "#6e7687").box(s * 2.1 - .75, 4.1, F + .4, .45, .3, .04, "#474d5b")
    # Arms touch the frame and run back to the ear.
    m.box(4.1 if s > 0 else -4.55, 4.85, F - .1, .45, .5, .5, "#1f2126").box(4.15 if s > 0 else -4.5, 4.9, .2, .35, .4, F - .2, "#1f2126").box(4.15 if s > 0 else -4.5, 4.0, -.2, .35, 1.3, .5, "#1f2126")
    m.box(min(s * 3.8, s * 4.3), 5.05, F + .08, .5, .35, .3, "#1f2126")
m.box(-.6, 4.75, F + .1, 1.2, .4, .3, "#1f2126")
model("face", "shades", "Shades", m)
def bandana(id, name, c, dark, **need):
    m = head().box(-F, .1, F - .3, 2 * F, 3.4, .4, c).box(-F, .1, -F, .3, 3.2, 2 * F - .3, c).box(F - .3, .1, -F, .3, 3.2, 2 * F - .3, c).box(-F, .1, -F - .1, 2 * F, 3.2, .3, c)
    for x, y in ((-3.2, 2.2), (-1.1, 1.2), (1, 2.3), (2.9, 1.1)):
        m.box(x, y, F + .1, .6, .6, .06, dark)
    m.part((0, 2, -F - .1), (22, 0, 10), swing=(7, 0, 3), period=2.6).box(-1.1, -3.2, -.2, 1, 3.2, .3, c).box(.1, -2.6, -.2, 1, 2.6, .3, dark)
    model("face", id, name, m, **need)
bandana("bandana_red", "Red Bandana", "#a8362d", "#ecebe7")
bandana("bandana_black", "Black Bandana", "#222327", "#8b8d95", hours=2)
m = head()
for s in (-1, 1):
    x = s * 2.05
    for bx, by, w, h in ((-1.2, 1.1, 2.4, .35), (-1.2, -1.45, 2.4, .35), (-1.55, -1.1, .35, 2.2), (1.2, -1.1, .35, 2.2)):
        m.box(x + bx, 4 + by, F, w, h, .35, "#c9a24a")
    m.box(4.15 if s > 0 else -4.5, 4.4, -.2, .35, .35, F + .4, "#c9a24a").box(min(s * 3.6, s * 4.5), 4.4, F, .9, .35, .3, "#c9a24a")
m.box(-.5, 4.2, F, 1, .35, .35, "#c9a24a")
model("face", "round", "Round Glasses", m, hours=3)
m = head().box(.6, 2.9, F, 2.9, 2.6, .35, "#1c1d21")
m.ring(5.3, F + .05, .4, .3, "#1c1d21")
model("face", "eyepatch", "Eyepatch", m, hours=6)
m = head().box(-F - .1, 3, F - .2, 2 * F + .2, 2.6, .6, "#26272c").box(-F - .1, 3.2, 1, .4, 2.2, F - 1.2, "#26272c").box(F - .3, 3.2, 1, .4, 2.2, F - 1.2, "#26272c")
m.part((0, 4.3, F + .4), glow=True).box(-3.7, -.45, 0, 7.4, .9, .1, "#56d6c4")
model("face", "visor", "Visor", m, hours=12)
m = head().box(-2.8, .2, F - .2, 5.6, 3.2, 1.2, "#3a3d44").box(-1, .9, F + 1, 2, 1.8, .8, "#26272c").ring(2.2, F + .05, .5, .25, "#26272c")
for s in (-1, 1):
    m.box(s * 3.1 - .9, .2, F + .1, 1.8, 1.8, 1.8, "#26272c").box(s * 3.1 - .6, .5, F + 1.9, 1.2, 1.2, .15, "#7cc49a")
model("face", "respirator", "Respirator", m, hours=18)
m = head().box(-F, .1, F - .2, 2 * F, 7.6, .5, "#ece7da")
for s in (-1, 1):
    m.box(s * 2 - 1.1, 3.7, F + .3, 2.2, .7, .08, "#141416").box(s * 2 - .9, 5.3, F + .3, 1.8, .4, .08, "#a8362d").box(s * 3.4 - .45, 1.6, F + .3, .9, .9, .08, "#a8362d")
for s in (-1, 1):  # ears last: boxes after a part belong to that part
    m.part((s * 3.2, 7.3, F - .2), (0, 0, -s * 14)).sprite(["..a..", ".aba.", ".aba.", "aabaa", "aaaaa"], dict(a="#ece7da", b="#a8362d"), .55, -1.4, 2.6, 0, .5)
m.part().box(-.5, 2.2, F + .3, 1, .7, .25, "#141416").box(-1.3, 1.1, F + .3, 2.6, .35, .08, "#141416")
model("face", "kitsune", "Kitsune", m, hours=45)

# backs
B = 2.35
def back(**k): return Model("body").part(**k)
m = back().box(-3.4, -9.2, -B - 3, 6.8, 7.6, 3, "#a5622f").box(-3.7, -4.2, -B - 3.2, 7.4, 2.9, 3.4, "#7b4422").box(-2.5, -8.7, -B - 3.7, 5, 3.4, .7, "#7b4422").box(-.6, -4.8, -B - 3.5, 1.2, 1.2, .4, "#e4b04a").box(-3, -1.4, -B - 2.6, 6, 1.5, 1.9, "#5fa8a0")
for s in (-1, 1):
    m.box(s * 2.8 - .5, -8, B - .1, 1, 8.2, .25, "#7b4422").box(s * 2.8 - .5, .05, -B, 1, .25, 2 * B, "#7b4422")
model("back", "pack", "Backpack", m)
m = back(pivot=(0, -5, -B - .5), rot=(0, 0, 38)).box(-.45, -7.5, -.45, .9, 10.5, .9, "#26272c").box(-.5, 2.2, -.5, 1, .4, 1, "#e4b04a").box(-1, 3, -.7, 2, .4, 1.4, "#e4b04a").box(-.4, 3.4, -.4, .8, 3.6, .8, "#a8362d").box(-.45, 7, -.45, .9, .4, .9, "#e4b04a")
model("back", "katana", "Katana", m, hours=2)
m = back(pivot=(0, -5, -B - 1.2), rot=(0, 0, -24)).box(-1.4, -6, -1.1, 2.8, 9, 2.2, "#7b4422").box(-1.5, 2, -1.2, 3, .8, 2.4, "#e4b04a")
for i, x in enumerate((-.9, 0, .9)):
    m.box(x - .15, 3, -.2 + .3 * (i % 2), .3, 2.6 + .5 * (i % 2), .3, "#d9b28c").box(x - .4, 4.6 + .5 * (i % 2), -.3 + .3 * (i % 2), .8, 1.3, .5, ["#e0573f", "#ecebe7", "#5fa8c9"][i])
model("back", "quiver", "Quiver", m, hours=4)

def wings(id, name, rows, colors, s, z=.6, rot=(0, 22, 4), swing=(0, 13, 15), period=1.9, y=2.5, glow=False, alpha=1, x=.6, tip=(0, 15, 14), **need):
    """Two halves that beat: the tips trail behind, so the wing bends instead of swinging like a board."""
    m = Model("body")
    m.part((x, -2.4, -B - .35), rot, glow, alpha, swing=swing, period=period)
    m.sprite(rows, colors, s, 0, y, -z, z)
    m.bend(round(round(max(map(len, rows)) * .42) * s, 3), (0, 8, 0), tip, .17)
    m.flap = True
    m.mirrored()
    model("back", id, name, m, wings=True, **need)

wings("bat", "Bat Wings", [
    "...............a....", "..........aaaaaab...", "......aaaabbbbabbb..", "...aaabbbbbbbbabbbb.", "aaabbbbbbbbbbbabbbbb", "abbbbbabbbbbbbabbbbb", ".bbbbbabbbbbbbabbbbb", "..bbbbabbbbbbb.b.bbb",
    "..b.bbabb.bbbb...b.b", "....b.abb..bb......b", "......ab....b.......", "......a............."], dict(a="#1c1d21", b="#4a3038"), .85, hours=10, y=4.2)
wings("angel", "Angel Wings", [
    "........aaaaaa......", ".....aaaaaaaaaaaa...", "...aaaaaaaaaaaaaaaa.", "..aaaaaaaaaaaaaaaaaa", ".aaaabbaabbaabbaabaa", "aaaabbaabbaabbaabbab", "aaabaaabaaabaaabaaba", ".aaacaaacaaacaaacaac", "..aaaaaaaaaaaaaaaaa.",
    "..acaaacaaacaaacaac.", "...aaacaaacaaacaaa..", "....aa.aac.aac.aa...", "....a..aa..aa..a....", ".......a...a........"], dict(a="#f3f1ea", b="#dcd8cc", c="#c9c4b6"), .85, hours=25, y=5)
wings("butterfly", "Butterfly", [
    ".......aaaaaa...", "....aaabbbbbbaa.", "...abbbbccbbbbba", "..abbbccccbbdbba", ".abbbbccccbbbbba", ".abbbbbccbbdbba.", "aabbbbbbbbbbba..", "aaabbbbbbbaaa...", "..aaaaaaaa......", "..abbbbbbbaa....", "..abbccbbbbba...", "...abccbbdbba...", "...abbbbbbba....", "....aabbbaa.....", "......aaa......."],
    dict(a="#1c1d21", b="#e0813a", c="#f2c53d", d="#ecebe7"), .8, z=.35, swing=(0, 34, 6), rot=(0, 34, 0), tip=(0, 12, 0), period=.9, y=5, hours=20)
wings("mech", "Mech Wings", [
    "aaaaaaaaaaaaaaaa....", "abbbbbbbbbbbbbbbaaa.", "aaaaaaaaaaaaaaaaaaaa", "..cc...cc...cc...cc.", ".aaa..aaa..aaa..aaa.", ".aba..aba..aba..aba.", ".aba..aba..aba..aba.", ".aba..aba..aba...ba.", ".aba..aba...ba....a.", ".aba...ba....a......", "..ba....a...........", "...a................"],
    dict(a="#3a3d44", b="#8b93a1", c="#56d6c4"), .85, swing=(0, 13, 7), tip=(0, 20, 6), period=2.4, y=3.4, hours=50)
wings("dragon", "Dragon Wings", [
    "..........a.............", ".........aaa............", "........aabaaaa.........", ".......aabbbbbaaaaa.....", ".....aaabbbbbabbbbbaaa..", "...aaacbbbbbbabbbbbbbbaa", ".aaaccbbbbbbbabbbbbbbbba", "aaacccbbbbbbbabbbbbbbbb.", "aacccbbbbbbbbabbbbbbbb..", ".ccccbbbabbbbabbbb.bbb..", "..cc.bbbabbbbabbb...b...",
    ".....bb.abbb.abb........", ".....b..abb..ab.........", "........ab...a..........", "........a..............."], dict(a="#241013", b="#8e2b2b", c="#5c1f22"), .9, swing=(0, 14, 17), tip=(0, 18, 16), period=2.3, y=6.4, hours=100)
wings("crystal", "Crystal Wings", [
    "................aa..", "..........aa...aba..", ".....aa..aba..aba...", ".aa..aba.abba.aba...", ".aba.abbaabbaabba...", "..abaabbaabbaaba....", "..abbabbbabbabba....", "...abbabbabbaba.....", "...aabbabbabba......", "....aabbabaaa.......", "......aabba.........", "........aa.........."],
    dict(a="#bfe6f0", b="#7fc4dc"), .95, alpha=.72, glow=True, swing=(0, 13, 6), tip=(0, 14, 5), period=2.8, y=6, hours=200)
wings("wraith", "Wraith Wings", [
    "...........aaaa.....", ".......aaaaabbbaa...", "....aaaabbbbbbbbbaa.", "..aaabbbbbbbccbbbbba", ".aabbbbccbbbbbbcbbbb", "aabbbbbbbccbbbbbbcb.", "abbccbbbbbbbccbbbb..", "bbbbbbccbbbbbbbcb...", ".bbbbbbbbccbbbbb....", "..cbbb.bbbbb.cbb....", "...bb..cbbb...b.....", "....b...bb..........", ".........b.........."],
    dict(a="#dff7f2", b="#6fd3c6", c="#2f8f8a"), .95, alpha=.6, glow=True, swing=(0, 14, 15), tip=(0, 18, 14), period=2.5, y=6, hours=400)

m = head()
for i in range(10):
    ang = 6.283 * i / 10
    tall = 3.4 if i % 2 == 0 else 2.2
    m.part((4.4 * math.sin(ang), 9.2, 4.4 * math.cos(ang)), (-14, 36 * i, 0), glow=True, move=(0, .45, 0), period=2.6, phase=i * .2).box(-.55, 0, -.3, 1.1, tall * .6, .6, "#3f8cff").box(-.35, tall * .6, -.22, .7, tall * .4, .44, "#a8dcff").box(-.35, -.7, -.22, .7, .7, .44, "#1f4fb8")
m.part((0, 14.5, 0), (0, 0, 0), glow=True, spin=(40, 110, 0), move=(0, .5, 0), period=3.4).box(-.8, -.8, -.8, 1.6, 1.6, 1.6, "#e8f8ff")
for tilt, sp in ((24, 70), (-32, -95)):
    m.part((0, 14.5, 0), (tilt, 0, tilt), glow=True, alpha=.85, spin=(0, sp, 0))
    for x, z, w, d in ((-2.4, 2.15, 4.8, .25), (-2.4, -2.4, 4.8, .25), (-2.4, -2.15, .25, 4.3), (2.15, -2.15, .25, 4.3)):
        m.box(x, -.12, z, w, .25, d, "#7fc8ff")
model("hat", "riftcrown", "Rift Crown", m, wheel=True)

SERAPH = [
    "..........aaaaaaaa....", "......aaaabbbbbbbbaa..", "...aaabbbbbbbbbbbbbbaa", "..abbbbbbbbbccbbbbbbba", ".abbbbbccbbbbbccbbbbb.", "abbbccbbbccbbbbbccbb..", "abbbbbccbbbccbbbbbb...", ".abbbbbbccbbbccbb.....", "..aabbbbbbbbbbb.......", "....aabbbbbb..........", "......aaaa............"]
m = Model("body")
gold = dict(a="#fff4c9", b="#ffd36b", c="#ff9d3c")
for y0, up, scale, ph in ((5.5, 26, .82, 0), (1.5, 0, .95, .12), (-3.5, -28, .72, .24)):
    m.part((.6, -2.4 + (y0 - 1.5) * .35, -B - .35 - ph * 2), (0, 22, up), True, .88, swing=(0, 12, 13), period=2.4, phase=-ph)
    m.sprite(SERAPH, gold, scale, 0, 5 * scale, -.5, .5)
    m.bend(round(9 * scale, 3), (0, 8, 0), (0, 15, 13), .17 + ph)
m.flap = True
m.mirrored()
m.part((0, -3, -B - 1.6), (0, 0, 0), glow=True, spin=(0, 0, 45)).box(-1.6, -1.6, -.25, 3.2, 3.2, .5, "#ffd36b").box(-1, -1, -.45, 2, 2, .9, "#fffbe8")
model("back", "seraph", "Seraph", m, wings=True, wheel=True)

m = head().box(-F, .1, F - .2, 2 * F, 7.2, .5, "#17181d").box(-3.6, .5, F + .3, 7.2, 1.7, .25, "#0c0d10")
for s in (-1, 1):
    m.part((0, 0, 0), glow=True)
    m.box(s * 2.1 - 1.2, 3.8, F + .3, 2.4, .75, .12, "#5fe0ff").box(s * 2.9 - .5, 4.55, F + .3, 1.0, .5, .12, "#5fe0ff")
    for k in range(3):
        m.box(s * (.7 + k * 1.1) - .3, 1.0 + (k % 2) * .25, F + .55, .6, .8 - (k % 2) * .25, .1, "#5fe0ff")
    m.part((s * 3.1, 6.9, F - .1), (-16, 0, -s * 22)).box(-.65, 0, -.5, 1.3, 1.8, 1.1, "#24262e").box(-.45, 1.8, -.35, .9, 1.5, .8, "#3a3e4a")
    m.part((s * 3.1, 6.9, F - .1), (-16, 0, -s * 22), glow=True).box(-.25, 3.3, -.2, .5, 1.3, .45, "#5fe0ff")
m.part().box(-.5, 2.4, F + .3, 1, 1.0, .4, "#24262e")
model("face", "oni", "Oni", m, wheel=True)

# ---- auras -------------------------------------------------------------------
SPRITES = {
    "square": ["", "", "..aaaa", "..aaaa", "..aaaa", "..aaaa"],
    "dot": ["", "...aa", "..aaaa", ".aaaaaa", ".aaaaaa", "..aaaa", "...aa"],
    "heart": ["", ".aa..aa", "aaaaaaaa", "aaaaaaaa", ".aaaaaa", "..aaaa", "...aa"],
    "note": ["...aaaaa", "...aaaaa", "...a...a", "...a...a", "...a...a", ".aaa.aaa", ".aaa.aaa", "..a...a"],
    "petal": ["", "....aa", "..aaaaa", ".aaaaaa", ".aaaaa", "..aaa", "...a"],
    "star": ["...a", "...a", "..aaa", "aaaaaaa", "..aaa", "...a", "...a"],
    "flake": ["...a", ".a.a.a", "..aaa", "aaaaaaa", "..aaa", ".a.a.a", "...a"],
    "drop": ["...a", "...a", "..aaa", "..aaa", ".aaaaa", ".aaaaa", "..aaa"],
    "spark": ["", "", "...a", "...a", ".aaaaa", "...a", "...a"],
}
sheet = Image.new("RGBA", (8 * len(SPRITES), 8))
for i, rows in enumerate(SPRITES.values()):
    for y, r in enumerate(rows):
        for x, c in enumerate(r):
            if c == "a":
                sheet.putpixel((i * 8 + x, y), (255, 255, 255, 255))
sheet.save(os.path.join(OUT, "sprites.png"))


def aura(id, name, sprite, colors, move, n=14, r=.7, h=2.0, speed=.35, size=.11, turn=0, **need):
    """See Aura in the game and in cosmetics.js: position is a pure function of time."""
    item("aura", id, name, aura=dict(sprite=list(SPRITES).index(sprite), colors=colors, move=move, n=n, r=r, h=h, speed=speed, size=size, turn=turn), **need)


aura("motes", "Motes", "dot", ["#ecebe7", "#a9adb8"], "rise", n=10, speed=.22, size=.06)
aura("snow", "Snowfall", "flake", ["#ffffff", "#cfe3ef"], "fall", n=16, h=2.5, speed=.25, size=.09, hours=3)
aura("petals", "Petals", "petal", ["#f2b6c1", "#e58a9d", "#f9dbe0"], "fall", n=12, r=.9, h=2.4, speed=.22, size=.1, turn=40, hours=6)
aura("hearts", "Hearts", "heart", ["#e0573f", "#e58a90"], "rise", n=8, speed=.3, size=.12, hours=12)
aura("notes", "Melody", "note", ["#f2c53d", "#7cc49a", "#5fa8c9"], "rise", n=8, speed=.28, size=.13, turn=30, hours=12)
aura("embers", "Embers", "square", ["#f9d071", "#ec8a3a", "#c4432a"], "rise", n=22, r=.6, speed=.55, size=.055, hours=20)
aura("fireflies", "Fireflies", "dot", ["#dbe86a", "#f2e48a"], "drift", n=10, r=1, h=2, speed=.12, size=.07, hours=30)
aura("stardust", "Stardust", "star", ["#fff2c4", "#c9d4f5"], "helix", n=18, r=.75, h=2.1, speed=.25, size=.09, hours=50)
aura("rings", "Rings", "square", ["#ecebe7"], "orbit", n=24, r=.95, h=1.0, speed=.12, size=.05, hours=80)
aura("storm", "Storm", "spark", ["#ffffff", "#9fd3ff", "#5b93e5"], "burst", n=20, r=1, h=2, speed=.8, size=.12, hours=150)
aura("souls", "Souls", "drop", ["#dff7f2", "#6fd3c6", "#2f8f8a"], "helix", n=26, r=.9, h=2.3, speed=.3, size=.12, turn=-30, hours=250)
aura("supernova", "Supernova", "star", ["#ffffff", "#8fdcff", "#ffd36b", "#3f8cff"], "helix", n=48, r=1.25, h=2.5, speed=.22, size=.12, turn=70, wheel=True)

# ---- badges ------------------------------------------------------------------
BADGES = [
    ("soul", "Soul", "#ecebe7", ["..aaaa..", ".aaaaaa.", ".aa.....", ".aaaaa..", "..aaaaa.", ".....aa.", ".aaaaaa.", "..aaaa.."], {}),
    ("bolt", "Bolt", "#f2c53d", ["....aa..", "...aa...", "..aa....", ".aaaaaa.", "....aa..", "...aa...", "..aa....", ".a......"], dict(hours=4)),
    ("heart", "Heart", "#e0573f", ["........", ".aa..aa.", "aaaaaaaa", "aaaaaaaa", ".aaaaaa.", "..aaaa..", "...aa...", "........"], dict(hours=3)),
    ("star", "Star", "#f0c768", ["...aa...", "...aa...", "aaaaaaaa", ".aaaaaa.", "..aaaa..", ".aaaaaa.", ".aa..aa.", ".a....a."], dict(hours=15)),
    ("skull", "Skull", "#e6e2d6", [".aaaaaa.", "aaaaaaaa", "a..aa..a", "a..aa..a", "aaaaaaaa", ".aa..aa.", ".aaaaaa.", ".a.aa.a."], dict(hours=30)),
    ("gem", "Gem", "#7fc4dc", ["........", ".aaaaaa.", "aabaabaa", "aaabbaaa", ".aabbaa.", "..aaaa..", "...aa...", "........"], dict(hours=75)),
    ("flame", "Flame", "#ec8a3a", ["...a....", "...aa...", "..aaa.a.", ".aaaaaa.", ".aabaaa.", ".aabbaa.", ".abbbba.", "..abba.."], dict(hours=15)),
    ("crown", "Crown", "#f0c768", ["........", "a..aa..a", "aa.aa.aa", "aaaaaaaa", "aaaaaaaa", "aaaaaaaa", "........", "aaaaaaaa"], dict(hours=200)),
    ("void", "Eclipse", "#f6b866", ["..aaaa..", ".a....a.", "a......a", "a......a", "a......a", "a......a", ".a....a.", "..aaaa.."], dict(hours=500)),
    ("rift", "Rift", "#5fc8ff", ["...bb...", "..baab..", ".ba..ab.", "ba....ab", "ba....ab", ".ba..ab.", "..baab..", "...bb..."], dict(wheel=True)),
]
sheet = Image.new("RGBA", (8 * len(BADGES), 8))
for i, (id, name, c, rows, need) in enumerate(BADGES):
    for y, r in enumerate(rows):
        for x, ch in enumerate(r):
            if ch != ".":
                sheet.putpixel((i * 8 + x, y), rgb(c if ch == "a" else mix(c, "#ffffff", .55)))
    item("badge", id, name, badge=i, **need)
sheet.save(os.path.join(OUT, "badges.png"))

order = {r: i for i, (_, r) in enumerate(RARITY)}
order["mythic"] = 9
ITEMS.sort(key=lambda i: (order[i["rarity"]], i["price"]))
with open(os.path.join(OUT, "catalog.json"), "w", encoding="utf-8", newline="\n") as f:
    f.write('{"sprites":%d,"badges":%d,"items":[\n' % (len(SPRITES), len(BADGES)))
    f.write(",\n".join(json.dumps(i, separators=(",", ":")) for i in ITEMS))
    f.write("\n]}\n")
slots = {}
for i in ITEMS:
    slots[i["slot"]] = slots.get(i["slot"], 0) + 1
print(len(ITEMS), slots)
