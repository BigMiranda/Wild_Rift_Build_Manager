"""The two strips under the difference chart (Gráfico tab): when each team took the first tower, the dragons, the Herald and
Barons, and when each fight happened (docs/ao-vivo-analise.md, "A linha do tempo").

What the game draws, as measured on 267 screens (31/12/2026):
- above, one symbol per objective, in the color of the team that took it. Only the match's FIRST tower has one;
- below, crossed swords. They are not one per kill: kills close together are one mark, at the first of them, larger in the
  bigger fights. Against the live reader's clock (89 marks, 4 matches) every mark has a kill beside it (2 s later, its own
  delay) and every kill has its mark. So a mark is a fight, never a count of kills;
- the axis: marks at equal distances, three between two written times. The curve's dots tell how much time a mark is, without
  reading the numbers: a match under 15 minutes has a dot every 30 s (0:00, 0:30, 1:00...); a longer one has a dot a minute, on
  the half (0:00, 0:30, 1:30, 2:30...); the last dot is the end of the match. The first gap tells which: whole in the short match, half in the long one.

A symbol may cover part of another: the ones in front are taken first, and what they hide of the others is unknown, not absent.

The shapes (glifos-eventos.json, 0 to 9 = how solid each pixel is) are the middle value of dozens of symbols that stood alone.

    python tools/leitor/eventos.py ler <print> [<print> ...]
    python tools/leitor/eventos.py avaliar            # the piles checked by eye, over capturas/coletadas
"""
import argparse
import json
import os

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SHAPES = os.path.join(HERE, 'glifos-eventos.json')
TRUTH = os.path.join(HERE, 'casos', 'gabarito-eventos.json')

SIZE = (2756, 1268)
CELL = 44                          # a shape's square, centred on the symbol
STRIPS = {'objetivos': (1008, 1052), 'lutas': (1063, 1107)}   # the symbols' middle is each one's
KINDS = {'objetivos': ('torre', 'dragao', 'arauto', 'barao', 'anciao'), 'lutas': ('luta', 'grande')}
X = (380, 2392)                    # where a symbol may be
AXIS = 388.5                       # 0:00 on the strips
PLOT = (336, 982)                  # where the curve's dots may be: a lead at its biggest goes past the last line
TICKS = (1058, 1062)               # the marks of the axis, between the two strips


def colored(a):
    """{nos, eles}: the pixels of each team's color (the user's team is always the blue one in this chart). The symbols are as
    strong as each other in one screen, not from screen to screen: a pixel counts from half of their strength up."""
    r, g, b = (a[..., k].astype(int) for k in range(3))
    out = {}
    for team, c in (('nos', np.minimum(g, b) - r), ('eles', r - np.maximum(g, b))):
        lit = c[c > 40]
        out[team] = c > max(36, 0.5 * np.percentile(lit, 90)) if len(lit) > 60 else np.zeros(c.shape, bool)
    return out


def grown(m, by=2):
    out = m.copy()
    for dy in range(-by, by + 1):
        for dx in range(-by, by + 1):
            out |= np.roll(np.roll(m, dy, 0), dx, 1)
    return out


def load_shapes():
    if not os.path.exists(SHAPES):
        return None
    raw = json.load(open(SHAPES, encoding='utf-8'))
    return {k: [np.array([[int(c) / 9 for c in row] for row in s]) for s in v] for k, v in raw.items()}   # 0 to 9: how solid


def paint(a):
    """Each team's color in this screen (its strongest symbols), from both strips."""
    out = {}
    for team, k in (('nos', 1), ('eles', 0)):
        px = np.concatenate([a[y0:y1, X[0]:X[1]][colored(a[y0:y1, X[0]:X[1]])[team]] for y0, y1 in STRIPS.values()]).astype(float)
        if len(px) > 60:
            out[team] = np.median(px[px[:, k] >= np.percentile(px[:, k], 60)], axis=0)
    return out


def piles(a, strip, shapes):
    """[(x of its middle, team, kind, how much of the picture it explains)] of one strip, by x. Marks of the same moment lie one
    over the other: each group of touching ink is read as a whole, as the pile of symbols (from the front to the back) whose
    drawing is the nearest to what is there."""
    y0, y1 = STRIPS[strip]
    y0, y1 = y0 - 6, y1 + 2
    band = a[y0:y1, X[0] - 2 * CELL:X[1] + 2 * CELL].astype(np.float32)
    colors = paint(a)
    masks = colored(band)
    ink = masks['nos'] | masks['eles']
    ink[:, :2 * CELL] = ink[:, -2 * CELL:] = False
    cols = np.nonzero(ink.sum(axis=0) >= 2)[0]
    out = []
    if not len(cols) or not colors:
        return out
    for g in np.split(cols, np.nonzero(np.diff(cols) > 4)[0] + 1):
        x0, x1 = int(g[0]), int(g[-1]) + 1
        if x1 - x0 < 9:
            continue
        near = band[:, x0 - CELL:x1 + CELL]
        free = ~grown(ink, 3)[:, x0 - CELL:x1 + CELL]
        back = np.stack([np.median(near[y][free[y]], axis=0) if free[y].any() else np.median(near[y], axis=0) for y in range(near.shape[0])])
        back = np.repeat(back[:, None, :], near.shape[1], axis=1).astype(np.float32)
        img = near.copy()   # a neighbour's ink is not this group's
        img[:, :CELL - 2], img[:, CELL + x1 - x0 + 2:] = back[:, :CELL - 2], back[:, CELL + x1 - x0 + 2:]
        like, found = pile(img, back, colors, [(k, s) for k in KINDS[strip] for s in shapes.get(k, [])], x1 - x0, strip == 'lutas')
        out += [(float(x + x0 - 3 * CELL + X[0]), team, kind, round(like, 2)) for team, kind, x in found]
    return sorted(out)


def pile(img, back, colors, kinds, wide, fights=False, beam=12):
    """(likeness, [(team, kind, x)]) of a group; one more symbol has to earn its place. Each symbol is drawn with its
    transparency under those already placed: what is behind shows through the gaps. An objective is there once at most (there is
    one dragon, one Baron, one Herald at a time); the fights are side by side, never one behind another. Likeness = the part of
    the picture the drawing explains."""
    h, w = img.shape[:2]
    half, mid = CELL // 2, h // 2
    alpha = np.stack([s.ravel() for _, s in kinds]).astype(np.float32).T
    alpha2 = alpha ** 2
    at = [(x, y) for x in range(CELL - 12, CELL + wide + 12) for y in range(mid - 3, mid + 4) if y >= half and y + half <= h]
    index = np.stack([(np.arange(y - half, y + half)[:, None] * w + np.arange(x - half, x + half)).ravel() for x, y in at])
    total = float(((img - back) ** 2).sum()) or 1.0
    # (what is left unexplained, symbols, the picture left, how much of what is behind still shows)
    line, best = [(total, [], img - back, np.ones((h, w), np.float32))], (0.0, [])
    for depth in range(6 if fights else 3):
        nexts = []
        for n, (wrong, placed, rest, shows) in enumerate(line):
            for team, c in colors.items():
                d = c.astype(np.float32) - back
                gain = (shows * (rest * d).sum(axis=2)).ravel()[index] @ alpha
                cost = (shows ** 2 * (d * d).sum(axis=2)).ravel()[index] @ alpha2
                left = wrong - 2 * gain + cost
                for k in range(len(kinds)):
                    if not fights and kinds[k][0] in [q[1] for q in placed]:
                        continue
                    for i in np.argpartition(left[:, k], 4)[:4]:
                        nexts.append((float(left[i, k]), n, team, k, int(i)))
        nexts.sort(key=lambda c: c[0])
        after, names = [], set()
        for wrong, n, team, k, i in nexts:
            x, y = at[i]
            placed = line[n][1] + [(team, kinds[k][0], x)]
            name = tuple((t, kind, px // 3) for t, kind, px in placed)
            if name in names:
                continue
            names.add(name)
            area = (slice(y - half, y + half), slice(x - half, x + half))
            s = kinds[k][1].astype(np.float32)
            rest, shows = line[n][2].copy(), line[n][3].copy()
            rest[area] -= (shows[area] * s)[..., None] * (colors[team].astype(np.float32) - back[area])
            shows[area] *= 1 - s
            after.append((wrong, placed, rest, shows))
            if len(after) >= beam:
                break
        line = after
        like = 1 - line[0][0] / total
        if like - best[0] > (0.25 * (1 - best[0]) if depth else 0):   # a quarter of what was left to explain
            best = (like, line[0][1])
        elif best[0] > 0.93:
            break
        if best[0] > (0.95 if fights else 0.985):
            break
        if best[0] > 0.93:   # nearly all explained: one more look, only behind the likeliest ones
            line = line[:3]
    return best


def dots(a):
    """The curve's dots (x), as ler_print.read_chart finds them."""
    white = a[PLOT[0]:PLOT[1], 390:2362].min(axis=2) > 225
    runs = []
    for c in np.nonzero(white.any(axis=0))[0]:
        if runs and c - runs[-1][1] <= 2:
            runs[-1][1] = c
        else:
            runs.append([c, c])
    return [390 + (p + q) / 2 for p, q in runs if q - p >= 2]


def times(x):
    """The seconds of each of the curve's dots, by where they are; None = too few to tell (a remake's chart)."""
    if len(x) < 6:
        return None
    step = float(np.median(np.diff(x[1:-1])))
    short = x[1] - x[0] > 0.75 * step
    out = [30 * k if short else max(0, 60 * k - 30) for k in range(len(x))]
    out[-1] = round(out[-2] + (30 if short else 60) * (x[-1] - x[-2]) / step)   # the last one is the match's end, off the step
    return out


def minute(a):
    """The strips' pixels a minute; None = the axis was not read."""
    x = dots(a)
    at = times(x)
    if at is None:
        return None
    step = float(np.median(np.diff(x[1:-1]))) * (60 / (at[3] - at[2]))   # the curve's pixels a minute
    line = a[TICKS[0]:TICKS[1], :].astype(float).sum(axis=2).mean(axis=0)
    lit = line - np.minimum(np.roll(line, 6), np.roll(line, -6))
    # the distance between marks that finds a mark at every multiple of it
    best = None
    for p in np.arange(130, 175, 0.25):
        at = AXIS + p * np.arange(1, int((2340 - AXIS) / p) + 1)
        v = np.mean([lit[int(round(c)) - 1:int(round(c)) + 2].max() for c in at])
        if best is None or v > best[0]:
            best = (v, p)
    if best is None or best[0] < 12:
        return None
    ten = round(6 * best[1] / step)   # a mark is a whole number of 10 s
    return best[1] / (ten / 6)


def read(img, shapes=None):
    """{objetivos: [{t (s), lado: nos | eles, oque}], lutas: [{t, lado, grande}]} of a chart; None = no axis to tell the time."""
    shapes = shapes or load_shapes()
    a = np.asarray(img.convert('RGB') if img.size == SIZE else img.convert('RGB').resize(SIZE, Image.BILINEAR))
    per = minute(a)
    if per is None or shapes is None:
        return None
    t = lambda x: max(0, round(60 * (x - AXIS) / per))
    return {'objetivos': [{'t': t(x), 'lado': team, 'oque': kind} for x, team, kind, _ in piles(a, 'objetivos', shapes)],
            'lutas': [{'t': t(x), 'lado': team, 'grande': kind == 'grande'} for x, team, kind, _ in piles(a, 'lutas', shapes)]}


LETTERS = {'torre': 'T', 'dragao': 'D', 'arauto': 'A', 'barao': 'B', 'anciao': 'X'}


def check(job):
    """(folder, minute, by eye, read) of the piles that differ, and how many there were; None = no such print here."""
    folder, truth = job
    path = os.path.join(ROOT, 'capturas', 'coletadas', folder, '40-grafico-ouro.webp')
    if not os.path.exists(path):
        return None
    marks = (read(Image.open(path)) or {}).get('objetivos', [])
    wrong = []
    for m, seen in truth:
        got = sorted(e['lado'][0] + LETTERS[e['oque']] for e in marks if abs(e['t'] / 60 - m) < 0.5)
        if got != sorted(seen.split()):
            wrong.append((folder, m, seen, ' '.join(got)))
    return wrong, len(truth)


def evaluate():
    from multiprocessing import Pool
    truth = json.load(open(TRUTH, encoding='utf-8'))['pilhas']
    with Pool(4) as p:
        done = [r for r in p.map(check, truth.items()) if r]
    for w in (x for r in done for x in r[0]):
        print('  %s %.1f: era %s, leu %s' % w)
    n = sum(r[1] for r in done)
    print('pilhas: %d de %d' % (n - sum(len(r[0]) for r in done), n))


def main():
    ap = argparse.ArgumentParser(description='As faixas de objetivos e de combates do gráfico do fim da partida.')
    sub = ap.add_subparsers(dest='cmd', required=True)
    sub.add_parser('ler').add_argument('prints', nargs='+')
    sub.add_parser('avaliar')
    a = ap.parse_args()
    if a.cmd == 'avaliar':
        evaluate()
        return
    for p in a.prints:
        print(json.dumps(read(Image.open(p)), ensure_ascii=False))


if __name__ == '__main__':
    main()
