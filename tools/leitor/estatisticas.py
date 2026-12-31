"""What the game itself counted for each item and rune of each player: the Item and Rune tabs' middle panel
(`30-item-<k>.webp`, `20-runa-<k>.webp`, one per player), until now kept only for its icons (partida.py).

The Item tab lists the player's items, one row each, with a sentence per passive on the right ("Causou 2.719 de Dano
Físico.", "Restaurou 5.815 de Vida."). The Rune tab lists the five runes, each with labelled numbers in a column
("Dano causado: 2.470"). Only the numbers are read, in reading order: each item and rune always writes the same
sentences in the same order, so the catalog (seed `estatisticas_partida.yml`, read by the app) says what the n-th number
of an item or rune is. The font is the game's small serif one, with its own models (glifos-estatisticas.json: digits,
separators, "%" and "x" for a letter next to a number), trained from screens with known numbers
(casos/gabarito-estatisticas.json).

The sentences on the right are centred on their passive's line, so a sentence that wraps runs into the next one ("Mágico
adicional." over "Reduziu 8.508 de"): the text is cut into connected glyphs and each glyph goes to the line of its
baseline, not to a band of rows. A number with a glyph that is not clearly a digit (it touches the other line's letters)
is not read that way. Two sentences of two lines each always fall in the same place, the third line over the second
("Mágico adicional." over "Reduziu 2.146 de"): `under` reads the number there by the digits' own pictures, taken from the
clean first lines, forgiving only extra ink and only where the other line's letters can be. What stays in doubt is None,
never guessed.

  python tools/leitor/estatisticas.py ler <pasta>                 # {a1: {itens: [{nome, numeros}], runas: [...]}, ...}
  python tools/leitor/estatisticas.py treinar                     # the models from casos/gabarito-estatisticas.json
  python tools/leitor/estatisticas.py digitos <pasta> ...         # the digits' pictures, from collected folders
  python tools/leitor/estatisticas.py avaliar [<gabarito>]        # the reading against casos/gabarito-estatisticas-teste.json
  python tools/leitor/estatisticas.py folha <saida.png> <pasta>:<tela> ...   # the panels side by side, to write a gabarito
"""
import argparse
import json
import os
import sys

import numpy as np
from PIL import Image, ImageDraw
from scipy import ndimage

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
MODELS = os.path.join(HERE, 'glifos-estatisticas.json')
TRUTH = os.path.join(HERE, 'casos', 'gabarito-estatisticas.json')
KEYS = ['a1', 'a2', 'a3', 'a4', 'a5', 'i1', 'i2', 'i3', 'i4', 'i5']
SIZE = (10, 16)
VERSION = 5   # 2: an item's name from its own icon in the panel; 3: a capital O is no 0, a tall dot is a letter;
#             4: an Item tab "decimal" is a number cut short; 5: a number under another line's letters (`under`)

# the middle panel (2756 x 1268): the Item tab's six rows (icon centres) and the box of their sentences; the Rune tab's
# five rows and the box of its numbers (right-aligned beside the labels). `linha` is the fewest glyphs that make a line
# (a sentence's line has many; a rune's number can be one digit).
LAYOUT = {
    'item': {'rows': (245, 395, 539, 684, 827, 971), 'half': 72, 'x': (1560, 1885), 'icon': (790, 900), 'linha': 3},
    'runa': {'rows': (257, 428, 613, 786, 959), 'half': 86, 'x': (1720, 1900), 'icon': (860, 1010), 'linha': 1},
}


class Glyph:
    __slots__ = ('x0', 'x1', 'y0', 'y1', 'ids')

    def __init__(self, x0, x1, y0, y1, ids):
        self.x0, self.x1, self.y0, self.y1, self.ids = x0, x1, y0, y1, ids

    @property
    def h(self):
        return self.y1 - self.y0


def glyphs_of(a):
    """The connected glyphs of the white text of an RGB crop, an accent or the dot of an "i" joined to the letter under
    it: (labels, [Glyph]). The mask is loose (the thin strokes of the small font fall under a strict one and a letter
    breaks in two); a glyph must reach the white's brightness somewhere, so the grayer passive names and the
    item's description are left out."""
    m = a.mean(axis=2)
    mask = (m > 120) & ((a.max(axis=2) - a.min(axis=2)) < 45)
    lab, n = ndimage.label(mask, structure=np.ones((3, 3)))
    gs = []
    for i, sl in enumerate(ndimage.find_objects(lab)):
        ys, xs = sl
        own = lab[sl] == i + 1
        # a separator's dot is dimmer than a letter (antialiased): 150, still above the passive names' gray (~160 at
        # most, and never in the numbers' place)
        if own.sum() < 3 or m[sl][own].max() < (150 if ys.stop - ys.start <= 5 else 180):
            lab[sl][own] = 0
            continue
        gs.append(Glyph(xs.start, xs.stop, ys.start, ys.stop, [i + 1]))
    gs.sort(key=lambda g: -g.h)
    out = []
    for g in gs:
        host = None
        if g.h <= 6:
            cx = (g.x0 + g.x1) / 2
            for o in out:
                if o.x0 - 1 <= cx <= o.x1 + 1 and 0 <= o.y0 - g.y1 <= 3 and o.h >= 2 * g.h:
                    host = o
                    break
        if host is None:
            out.append(g)
        else:
            host.x0, host.x1, host.y0 = min(host.x0, g.x0), max(host.x1, g.x1), g.y0
            host.ids.append(g.ids[0])
    # a colon ("06:24") is two dots one over the other: one glyph, or its upper dot would belong to no line
    dots = sorted((g for g in out if g.h <= 6 and g.x1 - g.x0 <= 6), key=lambda g: g.y0)
    for top in dots:
        for low in dots:
            if low is top or top.ids is None or low.ids is None:
                continue
            if abs((top.x0 + top.x1) - (low.x0 + low.x1)) <= 4 and 1 <= low.y0 - top.y1 <= 10:
                low.y0, low.x0, low.x1 = top.y0, min(low.x0, top.x0), max(low.x1, top.x1)
                low.ids = low.ids + top.ids
                top.ids = None
    return lab, [g for g in out if g.ids is not None]


def baselines(gs, least):
    """The lines' baselines: the bottoms most glyphs share (a descender's bottom, 3 to 7 px under a busier baseline,
    is not a line)."""
    counts = {}
    for g in gs:
        if g.h >= 8:
            counts[g.y1] = counts.get(g.y1, 0) + 1
    near = {b: sum(counts.get(b + d, 0) for d in (-1, 0, 1)) for b in counts}
    out = []
    for b, c in sorted(near.items(), key=lambda kv: (-kv[1], kv[0])):
        if c < least:
            break
        if any(abs(b - o) <= 2 or 0 < b - o <= 7 for o in out):
            continue
        out.append(b)
    return sorted(out)


def lines_of(gs, least=3):
    """[(baseline, [Glyph] left to right)]: each glyph to the baseline its bottom sits on (a descender goes up to 7 px
    under it)."""
    bs = baselines(gs, least)
    by = {b: [] for b in bs}
    for g in gs:
        best = None
        for b in bs:
            d = g.y1 - b
            if -2 <= d <= 7 and g.y0 < b - 1:
                if best is None or abs(d) < abs(best[1]):
                    best = (b, d)
        if best is not None:
            by[best[0]].append(g)
    return [(b, sorted(by[b], key=lambda g: g.x0)) for b in bs if by[b]]


def cap_height(line):
    """The capitals' and digits' height in a line: the median of its glyphs clearly taller than its lowercase (the
    lowest quarter of its heights); None when none is (a line of lowercase only, or of digits only). The size changes by sentence: a short
    sentence is written bigger. Not the tallest glyph: one joined to the passive's name beside it is taller (the "C"
    of "Causou" stuck to "Colossal")."""
    hs = [g.h for g in line if g.h >= 8]
    if not hs:
        return None
    low = float(np.percentile(hs, 25))
    tall = [h for h in hs if h >= 1.15 * low]
    return float(np.median(tall)) if tall else None


def runs(gs, kind):
    """The runs that may be numbers, in reading order: [(baseline, cap height, [Glyph], the line's glyphs)]. A number starts a word (a
    space or the line's start before it); a digit is as tall as the line's capitals and sits on its baseline; a
    separator ("." "," ":" "/") is a smaller glyph between two of them. A run ends at a lowercase letter or a gap wider
    than a digit; it can still hold letters as tall as a digit ("2.719 de": the "d"), which the models call "x" and
    the reading drops from the end."""
    out = []
    lines = lines_of(gs, LAYOUT[kind]['linha'])
    caps = [cap_height(line) for _, line in lines]
    known = [c for c in caps if c is not None]
    for (b, line), cap in zip(lines, caps):
        if cap is None:
            # a line without lowercase: a rune's numbers (all of the same height), or the end of a sentence in
            # lowercase ("ouro."), which takes the size of the row's other lines
            hs = [g.h for g in line if g.h >= 8]
            cap = float(np.median(known)) if known else float(np.median(hs)) if hs else None
            if cap is None:
                continue
        cur = []
        for j, g in enumerate(line):
            # a bigger sentence's lowercase is only ~2 px under its capitals (11 against 13-14): tall is within 1.5
            tall = cap - 1.5 <= g.h <= cap + 2.5 and abs(g.y1 - b) <= 1 or (g.h >= cap - 1 and g.h <= cap + 5 and g.y1 - b <= 4 and (g.x1 - g.x0) <= 0.7 * cap)
            small = g.h < cap - 2.5 and (g.x1 - g.x0) <= 0.45 * cap and g.y0 >= b - cap and g.y1 <= b + 3
            near = cur and g.x0 - cur[-1].x1 <= 0.75 * cap
            starts = j == 0 or g.x0 - line[j - 1].x1 >= 0.4 * cap
            if cur and near and (tall or small):
                cur.append(g)
                continue
            if cur:
                out.append((b, cap, cur, line))
            cur = [g] if tall and starts else []
        if cur:
            out.append((b, cap, cur, line))
    return [(b, c, w, ln) for b, c, w, ln in out if any(abs(g.h - c) <= 2.5 for g in w)]


def features(lab, g, base, cap):
    """A glyph's shape (its own pixels only, resized) and its place against the line."""
    part = np.isin(lab[g.y0:g.y1, g.x0:g.x1], g.ids).astype(np.uint8) * 255
    v = np.asarray(Image.fromarray(part).resize(SIZE, Image.BILINEAR), dtype=np.float32).ravel() / 255
    shape = np.array([(g.x1 - g.x0) / cap * 4, g.h / cap * 4, (base - g.y1) / cap * 4], dtype=np.float32)
    return np.concatenate([v, shape])


def panel(img, kind, crops=False):
    """The middle panel's rows that hold an icon: [(row index, labels, [Glyph])] (glyphs in the row's crop), and with
    `crops` the crop itself."""
    L = LAYOUT[kind]
    if img.size != (2756, 1268):
        img = img.resize((2756, 1268), Image.BILINEAR)
    # only the panel's box becomes an array (a whole screen as int16 took a third of the time)
    bx, by = L['icon'][0], L['rows'][0] - L['half']
    a = np.asarray(img.crop((bx, by, L['x'][1], L['rows'][-1] + L['half'])), dtype=np.int16)
    out = []
    for i, y in enumerate(L['rows']):
        y -= by
        icon = a[y - 40:y + 30, 0:L['icon'][1] - bx]
        if icon.std() < 16:   # an empty row is ~10, the dimmest icon seen 23 (15/12/2026)
            continue
        crop = a[y - L['half']:y + L['half'], L['x'][0] - bx:L['x'][1] - bx]
        lab, gs = glyphs_of(crop)
        out.append((i, lab, gs, crop) if crops else (i, lab, gs))
    return out


def imprint():
    """What a reading depends on: the reader's version and its models' bytes. A folder read with the same imprint is
    not read again (a folder takes ~7 s)."""
    import hashlib
    h = hashlib.sha1(str(VERSION).encode())
    if os.path.exists(MODELS):
        h.update(open(MODELS, 'rb').read())
    return h.hexdigest()[:12]


def load_models():
    if not os.path.exists(MODELS):
        return None
    d = json.load(open(MODELS, encoding='utf-8'))
    chars, rows = [], []
    for ch, fs in d['amostras'].items():
        for f in fs:
            chars.append(ch)
            rows.append(f)
    return chars, np.array(rows, dtype=np.float32)


def value(text):
    """The numbers of a run's text: '2.719' -> [2719], '10%' -> [10], '0,8' -> [0.8], '8/8' -> [8, 8] (stacks reached /
    at the end), '06:24' -> [384] (seconds); [] when it is not a number of the game's format."""
    s = text.rstrip('.,')
    if s.endswith('%'):
        s = s[:-1]
    if '/' in s:
        parts = [value(p) for p in s.split('/')]
        return [v[0] for v in parts] if len(parts) == 2 and all(len(v) == 1 for v in parts) else []
    if ':' in s:
        m, _, sec = s.partition(':')
        return [int(m) * 60 + int(sec)] if m.isdigit() and sec.isdigit() and len(sec) == 2 else []
    if not s or not s[0].isdigit() or not all(c.isdigit() or c in '.,' for c in s):
        return []
    parts = s.replace(',', '.').split('.')
    if len(parts) == 1:
        return [int(s)]
    if all(len(p) == 3 for p in parts[1:]) and 1 <= len(parts[0]) <= 3:
        return [int(''.join(parts))]
    if len(parts) == 2 and 1 <= len(parts[1]) <= 2:
        return [float(parts[0] + '.' + parts[1])]
    return []


def read_run(lab, b, cap, w, line, models):
    """A run's text up to its first letter ("x"): '' when it starts with a letter, or when the word goes on past it with
    more than one glyph close behind ("Dano" read "0" + "ano"; "93s", "116x." are numbers with a unit); '?' for a
    number cut short."""
    chars, m = models
    s = ''
    for g in w:
        d = np.abs(m - features(lab, g, b, cap)).sum(axis=1)
        c = chars[int(np.argmin(d))]
        if c == '0' and (g.x1 - g.x0) > 0.85 * cap:
            c = 'x'   # the capital O of "O Escudo absorveu": 0.93 of a capital wide, a digit 0 0.65-0.79 (15/12/2026)
        if c in '.,' and g.h > 0.55 * cap:
            c = 'x'   # a "." or "," is low; a tall thin one is a letter (the "s" of "33s", the "l" of "Bloqueou")
        if c == 'x':
            break
        s += c
    digits = s.rstrip('.,')
    if not digits:
        return ''
    if s != digits and digits[0].isdigit():
        # a separator then no digit, with something right after it: the rest of the number is under another line's
        # letters ("1." of 1.751; "1." of 1.272, its "272" joined to "Físico." above it). "112." ends its sentence.
        k = line.index(w[len(s) - 1]) + 1
        if k < len(line) and line[k].x0 - w[len(s) - 1].x1 <= 0.75 * cap:
            return '?'
    last = w[len(digits) - 1]
    k = line.index(last) + 1
    prev, glued = last, 0
    # letters of a word are 2-3 px apart, a space 6-7, at a capital of 14 px (15/12/2026)
    while k < len(line) and line[k].x0 - prev.x1 <= 0.25 * cap:
        if line[k].h > 0.5 * cap:
            glued += 1
        prev = line[k]
        k += 1
    return '' if glued > 1 else s


def overlapped(b, cap, w, lines):
    """Whether another line runs over a run: its baseline closer than 1.6 capitals (two lines of one sentence are 2
    apart; a wrapped sentence's second line over the next sentence, ~1.1) with a glyph over the run's width. Such a
    number is never read: its glyphs are mixed with the other line's ("1.272" under "Físico." read 1)."""
    x0, x1 = w[0].x0, w[-1].x1
    for b2, line in lines:
        if b2 != b and abs(b2 - b) < 1.6 * cap and any(g.x1 > x0 and g.x0 < x1 for g in line):
            return True
    return False


# where the lines of two wrapped sentences fall in a row's crop: the first one's baseline, and from it the third's
WRAPPED = (43, 47)
THIRD = (41, 44)
OVER = 30          # from the first baseline down to here there may be ink of the second line
UP, DOWN = 17, 3   # a digit's picture: rows above and under its baseline
GAPS = (1, 2, 3, 4, 5)      # two "1" are the farthest apart
DOTTED = (5, 6, 7, 8, 9, 10)
WORST, MARGIN, WHOLE = 0.3, 0.012, 0.06
_DIGITS = None


def light(a):
    """A row's crop as ink, 0 (the panel) to 1 (the text's white)."""
    m = a.mean(axis=2)
    bg = np.median(m)
    return np.clip((m - bg - 12) / (200 - bg), 0, 1)


def digits():
    """[(digit, picture)] of the models; [] while never trained."""
    global _DIGITS
    if _DIGITS is None:
        d = json.load(open(MODELS, encoding='utf-8')) if os.path.exists(MODELS) else {}
        _DIGITS = [(x['d'], np.array(x['tinta'], dtype=np.float32) / 9) for x in d.get('digitos', [])]
    return _DIGITS


def under(ink, over, base, most=6):
    """The number of the line on `base` with another line's ink allowed over its top, down to the row `over`; None when it is not sure. Right to
    left: every place where a digit may end, then digit by digit, each picture's missing ink always counted and the extra
    one only under the other line."""
    known = digits()
    if not known or base - UP < 0 or base + DOWN > ink.shape[0]:
        return None
    band = ink[base - UP:base + DOWN]
    clean = max(0, over - (base - UP))
    W = band.shape[1]
    cost = np.full((len(known), W + 1), 9.0)
    for k, (_, t) in enumerate(known):
        w = t.shape[1]
        # every place at once; column x1 = the one after the digit's last ink (one empty column on each side)
        d = np.lib.stride_tricks.sliding_window_view(band, w, axis=1).transpose(1, 0, 2) - t
        cost[k, w - 1:W] = (np.clip(-d, 0, 1).sum(axis=(1, 2)) + np.clip(d[:, clean:], 0, 1).sum(axis=(1, 2))) / (t.sum() + 4)
    empty = band[clean:UP + 1].max(axis=0) < 0.3
    done = []
    for end in range(8, W - 5):
        if not empty[end + 1:end + 5].all() or empty[max(0, end - 3):end].all():
            continue      # a number ends at a space
        beams = [(0.0, 0, '', end)]
        while beams:
            step = {}
            for total, n, text, x in beams:
                if n == most:
                    continue
                for gap in ((0,) if not n else DOTTED if n % 3 == 0 else GAPS):
                    for k in np.nonzero(cost[:, max(0, x - gap)] < 0.6)[0]:
                        d, t = known[k]
                        new = (total + cost[k, x - gap], n + 1, d + ('.' if n and n % 3 == 0 else '') + text, x - gap + 2 - t.shape[1])
                        if new[3] > 0 and (new[2:] not in step or step[new[2:]][0] > new[0]):
                            step[new[2:]] = new
            beams = sorted(step.values())[:40]
            done += [b for b in beams if empty[max(0, b[3] - 5):b[3] - 1].all()]
    best = {}
    for total, n, text, _ in done:
        worth = total / n - 0.02 * n        # of two that fit, the longer one: a number's end fits as well as the whole
        if total / n <= WORST and not (n > 1 and text[0] == '0') and worth < best.get(text, 9):
            best[text] = worth
    if not best:
        return None
    plain = {t: t.replace('.', '') for t in best}
    top = min(best, key=best.get)
    # a piece of the number fits by itself where two of its digits are far apart ("81" in 811): the whole one wins
    longer = [t for t in best if len(plain[t]) > len(plain[top]) and plain[top] in plain[t] and best[t] < best[top] + WHOLE]
    top = min(longer, key=best.get, default=top)
    if any(best[t] - best[top] < MARGIN and plain[t] not in plain[top] for t in best if t != top):
        return None
    return int(plain[top])


def agreed(a, b):
    """The number two readings of the same place tell: the one there is, the whole one when the other is a piece of it, None
    when they tell different ones."""
    if a is None or b is None:
        return b if a is None else a
    one, other = sorted((a, b), key=lambda v: -len(str(v)))
    return one if str(other) in str(one) else None


def read_panel(img, kind, models):
    """[(row, [number or None, ...])] of a screen, rows with an icon only; runs that are letters are left out, a number
    another line runs over is read by `under`, or None."""
    out = []
    for i, lab, gs, a in panel(img, kind, True):
        nums = []
        lines = lines_of(gs, LAYOUT[kind]['linha'])
        rs = runs(gs, kind)
        top = max((r[1] for r in rs), default=0)
        third = None   # the baseline of a number written under another line
        if kind == 'item' and lines and WRAPPED[0] <= lines[0][0] <= WRAPPED[1]:
            third = next((b for b, _ in lines if THIRD[0] <= b - lines[0][0] <= THIRD[1]), None)
        usual = {}     # {first line: numbers} of a wrapped row, by the glyphs
        cut = None   # (baseline, right edge) of an Item number cut short: the run right after it is its rest
        for b, cap, w, line in rs:
            if cap < 0.6 * top:
                continue   # a line of specks far smaller than the row's text (a "0" of 9 px under "15.0", 15/12/2026)
            if cut and cut[0] == b and w[0].x0 - cut[1] <= 1.5 * cap:
                cut = None
                continue   # the "4" of "8.754" read "8.7" + "4"
            cut = None
            text = read_run(lab, b, cap, w, line, models) if models else ''
            # only the Item tab's sentences run into each other (a rune's numbers are one per line, apart)
            if kind == 'item' and text and text != '?' and text[0].isdigit() and overlapped(b, cap, w, lines):
                text = '?'
            if third and (b == lines[0][0] or abs(b - third) <= 1):
                usual.setdefault(b == lines[0][0], []).extend([None] if text == '?' else value(text) if text and text[0].isdigit() else [])
                continue
            if kind == 'item' and '.' in text and any(isinstance(v, float) for v in value(text)):
                # the Item tab writes amounts only, the thousands with "." ("8.754"): a "decimal" with a point is one
                # cut short (a digit lost or two glued, 15/12/2026). The Rune tab does write "15.0".
                cut = (b, w[-1].x1)
                text = '?'
            if text == '?':
                nums.append(None)
            elif text and text[0].isdigit():
                v = value(text)
                nums.extend(v if v else [None])   # digits that are no number of the game's format: unread
        if third:
            ink = light(a)
            for top, base in ((True, lines[0][0]), (False, third)):
                n = under(ink, 0 if top else lines[0][0] + OVER, base)
                glyphs = usual.get(top, [])
                nums.append(agreed(n, glyphs[0] if len(glyphs) == 1 else None))
        out.append((i, nums))
    return out


# the Item tab's middle panel shows each row's own icon (x 845-950, 106 px tall around the row's centre), its price drawn
# over the bottom: only the top 70% is compared. Its name is the row's, not the side column's by position (that one
# leaves out a slot it is unsure of, and every later name moved up a row, 15/12/2026). Agreed with the side column on
# 1317 of 1317 rows where the side column read all; the farthest right one at 0.60.
ITEM_ICON = (845, 950, 53)
ICON_TOP = 0.70
ICON_CUT = 0.72
_ICONS = None


def icon_library():
    """The seed's item icons, the top 70% of each (as the panel's), as partida.py's vectors."""
    global _ICONS
    if _ICONS is None:
        import partida  # noqa: E402 (partida imports this module)
        items = json.load(open(os.path.join(partida.SEED, 'icones', 'manifest.json'), encoding='utf-8'))
        names, vs = [], []
        for name, f in items.items():
            ic = Image.open(os.path.join(partida.SEED, 'icones', f)).convert('RGB')
            w = ic.size[0]
            for inset in (0.0, 0.05, 0.1):
                k = int(w * inset)
                names.append(name)
                vs.append(partida.vec(ic.crop((k, k, w - k, k + int((w - 2 * k) * ICON_TOP)))))
        _ICONS = (names, np.stack(vs))
    return _ICONS


def item_name(img, row):
    """The item of one row of the Item tab's middle panel, by its icon; None when no icon is close enough."""
    import partida  # noqa: E402
    if img.size != (2756, 1268):
        img = img.resize((2756, 1268), Image.BILINEAR)
    y = LAYOUT['item']['rows'][row]
    x0, x1, half = ITEM_ICON
    qs = []
    for inset in (4, 7, 10):
        a, b = x0 + inset, x1 - inset
        top = y - half + inset
        qs.append(partida.vec(img.crop((a, top, b, top + int((b - a) * ICON_TOP)))))
    name, d, _ = partida.nearest(icon_library(), qs)
    return name if d <= ICON_CUT else None


def read_folder(folder, gear=None, models=None):
    """{a1: {itens: [{nome, numeros}], runas: [{nome, numeros}]}} of a match folder. An item's name comes from its own
    icon in the panel (item_name); a rune's from the loadout partida.py read from the side columns (the keystone and
    the four runes, always five places, so the panel's rows follow them)."""
    models = models or load_models()
    if gear is None:
        import partida  # noqa: E402 (partida imports this module)
        gear = partida.loadout(folder, partida.icon_library())
    out = {}
    for k in KEYS:
        entry = {}
        for kind, prefix, key in (('item', '30-item-', 'itens'), ('runa', '20-runa-', 'runas')):
            path = os.path.join(folder, prefix + k + '.webp')
            if not os.path.exists(path):
                continue
            img = Image.open(path).convert('RGB')
            rows = read_panel(img, kind, models)
            names = [x.get('nome') if isinstance(x, dict) else None for x in ((gear or {}).get(k, {}).get(key) or [])]
            if kind == 'item':
                entry[key] = [{'nome': item_name(img, i), 'numeros': nums} for i, nums in rows]
            else:
                entry[key] = [{'nome': names[j] if j < len(names) else None, 'numeros': nums} for j, (_, nums) in enumerate(rows)]
        if entry:
            out[k] = entry
    return out


def sheet(out_path, screens):
    """The middle panels of several screens side by side, each run boxed and numbered (row.run), to write a gabarito."""
    tiles = []
    for spec in screens:
        folder, screen = spec.rsplit(':', 1)
        folder = folder if os.path.isabs(folder) else os.path.join(ROOT, folder)
        kind = 'runa' if screen.startswith('20-') else 'item'
        L = LAYOUT[kind]
        img = Image.open(os.path.join(folder, screen + '.webp')).convert('RGB').resize((2756, 1268))
        x0, x1 = L['x'][0] - (380 if kind == 'runa' else 0), L['x'][1]
        y0, y1 = L['rows'][0] - L['half'], L['rows'][-1] + L['half']
        tile = img.crop((x0, y0, x1, y1))
        d = ImageDraw.Draw(tile)
        for i, lab, gs in panel(img, kind):
            ry = L['rows'][i] - L['half'] - y0
            for n, (b, cap, w, _) in enumerate(runs(gs, kind)):
                bx = (min(g.x0 for g in w) + L['x'][0] - x0, min(g.y0 for g in w) + ry, max(g.x1 for g in w) + L['x'][0] - x0, b + ry)
                d.rectangle([bx[0] - 1, bx[1] - 1, bx[2] + 1, bx[3] + 1], outline=(255, 60, 60))
                d.text((bx[0] - 1, bx[3] + 1), '%d.%d' % (i, n), fill=(255, 220, 0))
        d.text((4, 4), os.path.basename(folder) + ' ' + screen, fill=(0, 255, 120))
        tiles.append(tile)
    W = sum(t.size[0] for t in tiles) + 8 * len(tiles)
    H = max(t.size[1] for t in tiles)
    out = Image.new('RGB', (W, H), (0, 0, 0))
    x = 0
    for t in tiles:
        out.paste(t, (x, 0))
        x += t.size[0] + 8
    out.save(out_path)


def is_small(g, cap):
    return g.h < cap - 2.5


def fits(w, text, cap):
    """Whether a run can be the number `text` as written on screen: as many glyphs at least, the separators small and
    the rest not."""
    if len(w) < len(text):
        return False
    return all(is_small(g, cap) == (ch in '.,:') for g, ch in zip(w, text))


def collect(truth, models=None):
    """The labelled glyphs of a gabarito: ({char: [features]}, numbers used, [skipped]). Without models each number
    goes to the first run after the previous one that fits it (pass 1: only rows where as many runs fit as there are
    numbers, so no letter word is taken for a number); with models (pass 2), to the fitting run whose glyphs are
    nearest the number's characters ("Vid" of "Vida" fits "348" as well as the number does)."""
    samples, used, skipped = {}, 0, []
    chars, m = models if models else (None, None)

    def cost(lab, b, cap, w, text):
        total = 0.0
        for g, ch in zip(w, text):
            f = features(lab, g, b, cap)
            d = np.abs(m - f).sum(axis=1)
            own = [k for k, c in enumerate(chars) if c == ch]
            total += float(d[own].min()) if own else 99.0
        return total
    for folder, screens in truth.items():
        base = folder if os.path.isabs(folder) else os.path.join(ROOT, folder)
        for screen, rows in screens.items():
            kind = 'runa' if screen.startswith('20-') else 'item'
            path = os.path.join(base, screen + '.webp')
            if not os.path.exists(path):
                skipped.append('%s/%s: falta a print' % (folder, screen))
                continue
            for i, lab, gs in panel(Image.open(path).convert('RGB'), kind):
                known = rows.get(str(i))
                if known is None:
                    continue
                partial = '?' in known
                known = [t for t in known if t != '?']
                rs = runs(gs, kind)
                fitting = [[n for n in range(len(rs)) if fits(rs[n][2], t, rs[n][1])] for t in known]
                if models is None and sum(len(f) for f in fitting) != len(known):
                    continue
                match, k = {}, 0
                for q, (t, cands) in enumerate(zip(known, fitting)):
                    cands = [n for n in cands if k <= n < len(rs) - (len(known) - q - 1)]
                    if not cands:
                        break
                    n = min(cands, key=lambda n: cost(lab, rs[n][0], rs[n][1], rs[n][2], t)) if models else cands[0]
                    match[n] = t
                    k = n + 1
                if len(match) != len(known):
                    skipped.append('%s/%s linha %d: "%s" sem trecho' % (folder, screen, i, known[len(match)]))
                    continue
                for n, (b, cap, w, _) in enumerate(rs):
                    if partial and n not in match:
                        continue
                    text = match.get(n, '')
                    for j, g in enumerate(w):
                        ch = text[j] if j < len(text) else ('.' if is_small(g, cap) else 'x')
                        samples.setdefault(ch, []).append(np.round(features(lab, g, b, cap), 3).tolist())
                used += len(match)
    return samples, used, skipped


def train(truth_path=TRUTH):
    """The models from the gabarito: {pasta: {"30-item-a1": {"0": ["2.719"], "1": ["3.028", "5.815"]}}}, each row (by
    its index on screen) with its numbers as written, in reading order (top to bottom, left to right). What is left of a
    number's run after it is "x" (a letter as tall as a digit) or "." (the sentence's end), and every other run of the
    row is "x". "?" stands for a number not to learn from (another line's letters run over it): its row teaches only
    its other numbers, no "x". Two passes (see collect); a row with a number no run fits is skipped and reported."""
    truth = json.load(open(truth_path, encoding='utf-8'))
    first, _, _ = collect(truth)
    chars, rows = [], []
    for ch, fs in first.items():
        chars += [ch] * len(fs)
        rows += fs
    samples, used, skipped = collect(truth, (chars, np.array(rows, dtype=np.float32)))
    kept = json.load(open(MODELS, encoding='utf-8')).get('digitos', []) if os.path.exists(MODELS) else []
    json.dump({'versao': VERSION, 'amostras': samples, 'digitos': kept}, open(MODELS, 'w', encoding='utf-8'))
    return {'numeros': used, 'pulados': skipped, 'caracteres': {k: len(v) for k, v in sorted(samples.items())}}


def learn_digits(folders):
    """The digits' pictures for `under`: the mean of each digit (by its width) in the clean first line of the rows with
    two wrapped sentences, where the usual reading is sure of the number."""
    models = load_models()
    seen = {}
    for folder in folders:
        for k in KEYS:
            path = os.path.join(folder, '30-item-' + k + '.webp')
            if not os.path.exists(path):
                continue
            for _, lab, gs, a in panel(Image.open(path).convert('RGB'), 'item', True):
                lines = lines_of(gs)
                if not lines or not WRAPPED[0] <= lines[0][0] <= WRAPPED[1]:
                    continue
                ink = light(a)
                for b, cap, w, line in runs(gs, 'item'):
                    text = read_run(lab, b, cap, w, line, models) if b == lines[0][0] else ''
                    if not text or not text[0].isdigit() or not value(text):
                        continue
                    for g, ch in zip(w, text):
                        if ch.isdigit() and g.x0 > 0 and 12.5 <= cap <= 15:
                            seen.setdefault(ch, {}).setdefault(g.x1 - g.x0 + 2, []).append(ink[b - UP:b + DOWN, g.x0 - 1:g.x1 + 1])
    out = []
    for d in sorted(seen):
        every = sum(len(v) for v in seen[d].values())
        for w, crops in sorted(seen[d].items()):
            if len(crops) >= max(2, 0.1 * every):
                out.append({'d': d, 'tinta': np.round(np.mean(crops, axis=0) * 9, 1).tolist()})
    kept = json.load(open(MODELS, encoding='utf-8'))
    json.dump({**kept, 'versao': VERSION, 'digitos': out}, open(MODELS, 'w', encoding='utf-8'))
    return {d: sum(len(v) for v in seen[d].values()) for d in sorted(seen)}


def evaluate(truth_path):
    """The reading against a gabarito: (right, total, [what went wrong]). A "?" is not counted; a row read with more or
    fewer numbers than it has counts each of its numbers as wrong."""
    truth = json.load(open(truth_path, encoding='utf-8'))
    models = load_models()
    ok = total = 0
    wrong = []
    for folder, screens in truth.items():
        base = folder if os.path.isabs(folder) else os.path.join(ROOT, folder)
        for screen, rows in screens.items():
            kind = 'runa' if screen.startswith('20-') else 'item'
            got = dict(read_panel(Image.open(os.path.join(base, screen + '.webp')).convert('RGB'), kind, models))
            for i, known in rows.items():
                want = []
                for t in known:
                    want += [None] if t == '?' else value(t)
                read = got.get(int(i), [])
                n = sum(1 for v in want if v is not None)
                total += n
                sure = [v for v in want if v is not None]
                if len(read) == len(want):
                    good = sum(1 for a, b in zip(read, want) if b is not None and a == b)
                    if any(b is None and a is not None for a, b in zip(read, want)):
                        good = 0   # a number under another line read as something
                elif [v for v in read if v is not None] == sure:
                    good = n   # what is under another line was left out
                else:
                    good = 0
                ok += good
                if good < n:
                    wrong.append('%s/%s linha %s: %s, leu %s' % (os.path.basename(folder), screen, i, known, read))
    return ok, total, wrong


def main():
    ap = argparse.ArgumentParser(description='Os números das abas Item e Runa.')
    sub = ap.add_subparsers(dest='cmd', required=True)
    le = sub.add_parser('ler')
    le.add_argument('pasta')
    sub.add_parser('treinar')
    dg = sub.add_parser('digitos')
    dg.add_argument('pastas', nargs='+')
    av = sub.add_parser('avaliar')
    av.add_argument('gabarito', nargs='?', default=os.path.join(HERE, 'casos', 'gabarito-estatisticas-teste.json'))
    fo = sub.add_parser('folha')
    fo.add_argument('saida')
    fo.add_argument('telas', nargs='+', help='<pasta>:<tela>, e.g. capturas/coletadas/2026-12-02_174509:30-item-a1')
    a = ap.parse_args()
    if a.cmd == 'ler':
        folder = a.pasta if os.path.isabs(a.pasta) else os.path.join(ROOT, a.pasta)
        path = os.path.join(folder, 'dados.json')
        d = json.load(open(path, encoding='utf-8')) if os.path.exists(path) else {}
        print(json.dumps(read_folder(folder, d.get('equipamento')), ensure_ascii=False))
    elif a.cmd == 'treinar':
        print(json.dumps(train(), ensure_ascii=False, indent=1))
    elif a.cmd == 'digitos':
        print(json.dumps(learn_digits(a.pastas), ensure_ascii=False))
    elif a.cmd == 'avaliar':
        ok, total, wrong = evaluate(a.gabarito)
        print(json.dumps({'certos': ok, 'total': total, 'erros': wrong}, ensure_ascii=False, indent=1))
    elif a.cmd == 'folha':
        sheet(a.saida, a.telas)


if __name__ == '__main__':
    sys.exit(main())
