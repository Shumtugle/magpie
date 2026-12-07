# The mark: a magpie on a branch, side on and facing left, black and white
# with the blue-green of its tail, carrying something bright in its beak.
#
#   python3 tools/icon.py res/drawable
#
# writes ic_fg.xml (the bird), ic_mono.xml (the bird in one ink, for themed
# icons) and ic_back.xml (the ground under it).
import math
import os
import sys

INK, NIGHT, SHEEN, SHEEN2, WHITE = "#101317", "#1B2740", "#1E6E7E", "#4A3F8C", "#F6F4EF"
GOLD, GOLD_DEEP, BARK, GROUND = "#F2B437", "#C9821C", "#6E5A44", "#E9E4D8"


def ell(cx, cy, rx, ry, turn=0.0, n=40):
    t = math.radians(turn)
    pts = []
    for i in range(n):
        a = 2 * math.pi * i / n
        x, y = rx * math.cos(a), ry * math.sin(a)
        pts.append((cx + x * math.cos(t) - y * math.sin(t), cy + x * math.sin(t) + y * math.cos(t)))
    return pts


# The bird is drawn on a free grid and then set into the round: a little
# smaller, and moved right, so the spark at its beak and the end of its tail
# both stay inside the part every launcher shows.
SET, DX, DY = 0.9, 6.0, 1.0


def poly(pts):
    return "M" + "L".join("%.2f,%.2f" % (54 + (x - 54) * SET + DX, 54 + (y - 54) * SET + DY) for x, y in pts) + "Z"


def bez(p0, p1, p2, p3, n=16):
    out = []
    for i in range(1, n + 1):
        t = i / n
        u = 1 - t
        out.append((u**3*p0[0] + 3*u*u*t*p1[0] + 3*u*t*t*p2[0] + t**3*p3[0],
                    u**3*p0[1] + 3*u*u*t*p1[1] + 3*u*t*t*p2[1] + t**3*p3[1]))
    return out


def star(cx, cy, r, k=0.36, turn=0.0):
    pts = []
    for i in range(8):
        a = math.radians(turn + i * 45 - 90)
        rr = r if i % 2 == 0 else r * k
        pts.append((cx + rr * math.cos(a), cy + rr * math.sin(a)))
    return pts


# ---- the bird, facing left
HEAD = (39.0, 43.0)
head = ell(HEAD[0], HEAD[1], 8.6, 8.0)
neck = [(36.5, 47.0), (45.5, 38.5), (55.5, 47.0), (46.0, 56.0)]
body = ell(53.0, 56.5, 15.5, 10.2, 18)
belly = ell(50.0, 61.0, 9.5, 6.0, 14)
wing = [(44.5, 50.0)] + bez((44.5, 50.0), (55.0, 45.5), (66.0, 50.0), (71.5, 60.0)) \
     + bez((71.5, 60.0), (63.0, 63.5), (52.0, 62.0), (44.5, 50.0))
scapular = ell(53.5, 51.5, 7.8, 2.6, 16)
tail = [(64.0, 58.5), (80.0, 70.0), (77.6, 74.0), (61.5, 64.5)]
tail_sheen = [(66.0, 60.5), (79.2, 70.2), (78.2, 72.0), (64.5, 63.0)]
beak = [(31.5, 41.5), (23.5, 44.2), (31.5, 46.2)]
eye = ell(35.8, 41.6, 1.25, 1.25)
eye_light = ell(35.5, 41.2, 0.45, 0.45)

# ---- what it carries, held at the beak's tip
SPARK = (21.5, 45.0)
spark = star(SPARK[0], SPARK[1], 6.2, 0.34, 0)
spark_core = ell(SPARK[0], SPARK[1], 1.5, 1.5)
glints = [star(26.0, 36.5, 2.0, 0.3, 0), star(17.0, 53.0, 1.6, 0.3, 0)]

# ---- the branch it stands on, and its feet
branch = [(36.0, 74.5), (74.0, 71.0), (74.4, 73.8), (36.4, 77.4)]
feet = [[(50.2, 65.0), (51.8, 65.0), (50.6, 74.6), (49.0, 74.6)],
        [(55.4, 65.2), (57.0, 65.2), (56.2, 74.2), (54.6, 74.2)]]


def path(color, d, alpha=None):
    a = '' if alpha is None else '\n        android:fillAlpha="%s"' % alpha
    return '    <path android:fillColor="%s"%s\n        android:pathData="%s" />\n' % (color, a, d)


head_xml = '''<?xml version="1.0" encoding="utf-8"?>
<!-- %s -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
'''

fg = head_xml % ("The mark: a magpie on a branch, facing left, black and white with the blue-green "
                 "and violet of its tail, carrying a bright four-pointed spark in its beak.")
fg += path(BARK, poly(branch))
for f in feet:
    fg += path(INK, poly(f))
fg += path(SHEEN, poly(tail))
fg += path(SHEEN2, poly(tail_sheen), "0.85")
fg += path(INK, poly(body))
fg += path(WHITE, poly(belly))
fg += path(NIGHT, poly(wing))
fg += path(WHITE, poly(scapular))
fg += path(INK, poly(neck))
fg += path(INK, poly(head))
fg += path(INK, poly(beak))
fg += path("#3A4250", poly(eye))
fg += path(WHITE, poly(eye_light))
fg += path(GOLD_DEEP, poly(star(SPARK[0] + 0.4, SPARK[1] + 0.6, 6.2, 0.34, 0)), "0.6")
fg += path(GOLD, poly(spark))
fg += path("#FFF4D6", poly(spark_core))
for g in glints:
    fg += path(GOLD, poly(g), "0.8")
fg += '</vector>\n'

mono = head_xml % "The bird in one ink, for themed icons: the white of it left out, the spark whole."
mono += path("#FFFFFF", poly(branch), "0.5")
for f in feet:
    mono += path("#FFFFFF", poly(f))
mono += path("#FFFFFF", poly(tail), "0.7")
mono += path("#FFFFFF", poly(body) + poly(head) + poly(neck) + poly(beak))
mono += path("#FFFFFF", poly(spark))
mono += '</vector>\n'

back = head_xml % "The ground: pale, as a winter field the bird stands out on."
back += path(GROUND, "M0,0H108V108H0Z")
back += '</vector>\n'

out = sys.argv[1] if len(sys.argv) > 1 else 'res/drawable'
open(os.path.join(out, 'ic_fg.xml'), 'w').write(fg)
open(os.path.join(out, 'ic_mono.xml'), 'w').write(mono)
open(os.path.join(out, 'ic_back.xml'), 'w').write(back)
