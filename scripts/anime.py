"""Pictures and GIFs worn as capes. Files: scripts/art/anime/.

Every crop is (x, y, height): the middle and the height of the 10:16 cut-out,
as parts of the picture. GIFs list crops by frame, so the cut-out follows the
face; between two entries it moves smoothly, unless the scene changes there.
"""
import os
from PIL import Image

DIR = os.path.join(os.path.dirname(__file__), "art", "anime")
P = 16  # pixels per cape unit
MOST = 30  # frames: old graphics chips stop at 8192 pixels

# file, name, coins, crop
STILL = [
    ("asuka 1", "Asuka Glare", 180, (.47, .5, 1)), ("asuka 2", "Asuka Classic", 160, (.42, .5, 1)),
    ("asuka 3", "Asuka Wink", 200, (.47, .5, 1)), ("asuka 4", "Asuka Bored", 120, (.48, .5, 1)),
    ("asuka 5", "Asuka Violin", 220, (.47, .5, 1)),
    ("hinata 1", "Hinata Lily", 240, (.45, .5, 1)), ("hinata 2", "Hinata Moon", 200, (.5, .5, 1)),
    ("hinata 3", "Hinata Blue Lily", 240, (.42, .5, 1)), ("hinata 4", "Hinata Ink", 180, (.62, .5, 1)),
    ("hinata 5", "Hinata Smile", 120, (.5, .5, 1)),
    ("makima 1", "Makima Smile", 200, (.49, .5, 1)), ("makima 2", "Makima Cafe", 140, (.6, .5, 1)),
    ("makima 3", "Makima Red", 160, (.475, .31, .62)), ("makima 4", "Makima Sunset", 220, (.46, .5, 1)),
    ("makima 5", "Makima Cat", 240, (.5, .5, 1)),
    ("megumin 1", "Megumin Thumbs Up", 140, (.45, .5, 1)), ("megumin 2", "Megumin Magic", 220, (.52, .5, 1)),
    ("megumin 3", "Megumin Stare", 160, (.56, .5, 1)), ("megumin 4", "Megumin Hat", 200, (.55, .5, 1)),
    ("megumin 5", "Megumin Hmph", 120, (.55, .5, 1)),
    ("mikasa 1", "Mikasa", 140, (.62, .5, 1)), ("mikasa 2", "Mikasa Scarf", 220, (.52, .5, 1)),
    ("mikasa 3", "Mikasa Wind", 180, (.52, .5, 1)), ("mikasa 4", "Mikasa Snow", 200, (.55, .45, .9)),
    ("mikasa 5", "Mikasa Eyes", 240, (.48, .5, 1)),
    ("nami 3", "Nami Smile", 160, (.45, .5, 1)), ("nami 4", "Nami Straw Hat", 220, (.5, .5, 1)),
    ("nami 5", "Nami Wano", 180, (.6, .5, .9)),
    ("nobara 1", "Nobara Peace", 160, (.47, .5, 1)), ("nobara 2", "Nobara Boba", 180, (.5, .5, 1)),
    ("nobara 3", "Nobara Glow", 200, (.5, .5, 1)), ("nobara 4", "Nobara Bow", 120, (.45, .5, 1)),
    ("nobara 5", "Nobara Star", 240, (.46, .5, 1)),
    ("rem 1", "Rem Smile", 160, (.53, .5, 1)), ("rem 2", "Rem", 120, (.55, .5, 1)),
    ("rem 3", "Rem Light", 180, (.51, .5, 1)), ("rem 4", "Rem Night", 240, (.52, .5, 1)),
    ("rem 5", "Rem Winter", 220, (.57, .4, .76)),
]
# file, name, coins, first frame, last frame, back and forth, {frame: crop}, frames where the scene changes
MOVING = [
    ("asuka gif 1", "Asuka Cockpit", 700, 44, 65, True, {44: (.48, .34, .66)}, ()),
    ("asuka gif 2", "Asuka Fired Up", 950, 0, 54, False, {0: (.47, .5, 1)}, ()),
    ("asuka gif 3", "Asuka Train Ride", 550, 0, 43, False, {0: (.47, .5, 1)}, ()),
    ("hinata gif 1", "Hinata Shadow", 650, 0, 17, True, {0: (.55, .5, 1), 17: (.52, .5, 1)}, ()),
    ("hinata gif 2", "Hinata Horizon", 550, 0, 29, False, {0: (.57, .5, 1)}, ()),
    ("hinata gif 3", "Hinata Turn", 600, 0, 14, True, {0: (.54, .38, .76), 14: (.5, .38, .76)}, ()),
    ("makima gif 1", "Makima Aim", 900, 3, 33, False, {3: (.62, .5, 1)}, ()),
    ("makima gif 2", "Makima Bang", 1300, 0, 20, False, {0: (.52, .5, 1)}, ()),
    ("makima gif 3", "Makima Divine", 1000, 0, 54, False, {0: (.5, .38, .76)}, ()),
    ("megumin gif 1", "Megumin Explosion", 1400, 0, 36, False, {0: (.6, .5, 1), 4: (.45, .5, 1), 8: (.58, .5, 1), 12: (.4, .5, 1), 18: (.4, .5, 1), 19: (.52, .5, 1)}, (19,)),
    ("megumin gif 2", "Megumin Laugh", 600, 0, 11, False, {0: (.48, .5, 1)}, ()),
    ("megumin gif 3", "Megumin Storm", 800, 0, 11, False, {0: (.5, .5, 1)}, ()),
    ("mikasa gif 1", "Mikasa Dusk", 750, 0, 35, False, {0: (.58, .5, 1)}, ()),
    ("mikasa gif 2", "Mikasa Hunt", 1200, 0, 42, False, {0: (.48, .5, 1)}, ()),
    ("mikasa gif 3", "Mikasa Gold", 600, 0, 9, False, {0: (.52, .5, 1)}, ()),
    ("nami gif 1", "Nami Wink", 700, 0, 15, False, {0: (.66, .5, 1)}, ()),
    ("nami gif 2", "Nami Shades", 850, 0, 39, False, {0: (.58, .5, 1), 8: (.55, .5, 1), 13: (.45, .5, 1)}, ()),
    ("nobara gif 1", "Nobara Nails", 1100, 0, 10, False, {0: (.48, .5, 1)}, ()),
    ("nobara gif 2", "Nobara Wind", 650, 0, 57, False, {0: (.68, .5, 1), 38: (.68, .5, 1), 46: (.5, .5, 1), 57: (.4, .5, 1)}, ()),
    ("nobara gif 3", "Nobara Blaze", 1000, 0, 21, False, {0: (.42, .5, 1)}, ()),
    ("rem gif 1", "Rem Petals", 900, 0, 22, False, {0: (.56, .5, 1)}, ()),
    ("rem gif 2", "Rem Wings", 1150, 0, 68, False, {0: (.55, .5, 1), 7: (.45, .5, 1), 22: (.45, .5, 1), 30: (.65, .5, 1), 37: (.5, .5, 1)}, ()),
    ("rem gif 3", "Rem Tears", 750, 0, 30, False, {0: (.38, .5, 1)}, ()),
]


def cut(im, x, y, h):
    w, h = h * im.height * 10 / 16, h * im.height
    a = min(max(x * im.width - w / 2, 0), im.width - w)
    b = min(max(y * im.height - h / 2, 0), im.height - h)
    return im.convert("RGB").resize((10 * P, 16 * P), Image.LANCZOS, (a, b, a + w, b + h))


def at(crops, cuts, f):
    keys = sorted(crops)
    a = max([k for k in keys if k <= f], default=keys[0])
    b = min([k for k in keys if k > f], default=a)
    if a == b or b in cuts:
        return crops[a]
    t = (f - a) / (b - a)
    return tuple(p + (q - p) * t for p, q in zip(crops[a], crops[b]))


def capes():
    """(id, name, coins, frames, milliseconds) of each, picture by picture."""
    for file, name, coins, crop in STILL:
        yield file.replace(" ", "_"), name, coins, [cut(Image.open(os.path.join(DIR, file + ".jpg")), *crop)], 100
    for file, name, coins, first, last, back, crops, cuts in MOVING:
        im = Image.open(os.path.join(DIR, file + ".gif"))
        have = last - first + 1
        n = min(have, MOST // 2 + 1 if back else MOST)
        pick = [first + round(i * (have - 1) / max(1, n - 1)) for i in range(n)]
        im.seek(first)
        ms = round(im.info.get("duration", 80) * have / n)
        out = []
        for f in pick:
            im.seek(f)
            out.append(cut(im, *at(crops, cuts, f)))
        yield file.replace(" ", "_"), name, coins, out + out[-2:0:-1] if back else out, ms
