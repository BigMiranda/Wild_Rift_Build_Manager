"""The tooltips of the Dados tab's bars (Rodada 23, part 4.c): what each one says that the screen does not.

Three kinds, by the view and the column tapped (telas.yml, `estatisticas.dados.visoes.<view>.leitura_dicas`):
  barras   - a row per opponent: the portrait, a bar split by damage type and the total in yellow digits. The bar of the
             biggest total fills the track; each color's share of a bar splits that row's total:
             orange = physical, purple = magic, white = true (the game's colors for the damage types).
  abates   - a row per victim: the player's portrait, the victim's portrait (red or blue frame) and the count.
  rotulos  - fixed labels and their numbers, top to bottom (the labels in telas.yml, in the order shown).
Each opponent row is tied to a player of the other side (a1..a5 or i1..i5) by its portrait against the portraits of
the Dados view of the same match, never by a champion name.

The crops are the collector's (`11-dica-<view>-<a|i><n>-col<c>.webp`): only what changed on screen, at the phone's
resolution, so the tooltip's position inside the crop varies; everything is found by color.
"""
import itertools
import json
import os
import re

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
TIP_GLYPHS = os.path.join(HERE, 'glifos-dicas.json')

# the bar colors (RGB) and the empty part of the track
COLORS = {'fisico': (222, 145, 71), 'magico': (119, 108, 246), 'verdadeiro': (237, 230, 214), 'trilho': (28, 39, 51)}
BACKGROUND = (17, 20, 28)
# the Dados view's portraits (2756 x 1268): centers and radius
PORTRAIT_X = {'a': 317, 'i': 1485}
PORTRAIT_Y = (310, 469, 627, 786, 946)
PORTRAIT_R = 62
NAME = re.compile(r'11-dica-(\w+?)-([ai])(\d)-col(\d)')


def yellow(a):
    """The tooltip's numbers: yellow (the orange of the physical bar has less green, the white of the true one more blue)."""
    r, g, b = a[..., 0], a[..., 1], a[..., 2]
    return (r > 120) & (g > 0.74 * r) & (b < 0.62 * g) & (r - b > 60)


def number_spans(a):
    """The yellow numbers, top to bottom: (y0, y1, x0, x1). A line is a run of rows with yellow; inside it, groups of
    glyphs past the crop's middle (labels and portraits are to the left), each split again by its own rows."""
    m = yellow(a)
    w = a.shape[1]
    box = panel(a)   # a yellow speck of the screen around the tooltip is not one of its numbers
    rows = np.nonzero(m.sum(axis=1) >= 2)[0]
    lines = []
    for y in rows:
        if lines and y - lines[-1][1] <= 2:
            lines[-1][1] = y
        else:
            lines.append([y, y])
    out = []
    for y0, y1 in lines:
        cols = np.nonzero(m[y0:y1 + 1].any(axis=0))[0]
        groups = [[cols[0], cols[0]]]
        for x in cols[1:]:
            # the digits are a few pixels apart; the line may be much taller than them (a yellow portrait on it)
            if x - groups[-1][1] <= 12:
                groups[-1][1] = x
            else:
                groups.append([x, x])
        # every group with some ink past the middle is a candidate (a yellow speck of the screen behind may share
        # the line): the tooltip's frame and the column the numbers share pick the numbers
        for g0, g1 in groups:
            if g0 < 0.45 * w or m[y0:y1 + 1, g0:g1 + 1].sum() < 25:
                continue
            # the numbers' own rows (a yellow portrait on the line may join two rows' numbers into one line)
            ys = np.nonzero(m[y0:y1 + 1, g0:g1 + 1].sum(axis=1) >= 1)[0]
            runs = [[ys[0], ys[0]]]
            for y in ys[1:]:
                if y - runs[-1][1] <= 2:
                    runs[-1][1] = y
                else:
                    runs.append([y, y])
            for r0, r1 in runs:
                if r1 - r0 + 1 < 8:
                    continue
                sub = np.nonzero(m[y0 + r0:y0 + r1 + 1, g0:g1 + 1].any(axis=0))[0]
                span = (int(y0 + r0), int(y0 + r1), int(g0 + sub[0]), int(g0 + sub[-1]))
                if box[0] < span[2] and span[3] < box[2] and box[1] < span[0] and span[1] < box[3]:
                    out.append(span)
    out.sort()
    if len(out) > 1:
        # the numbers of a tooltip are one column of one size: the column most numbers start at (the rightmost of a
        # tie: the kills' header "Total de abates: 2" is left of the rows), and a yellow speck elsewhere is not one
        h = max(o[1] - o[0] + 1 for o in out)
        near = [sum(1 for q in out if abs(q[2] - o[2]) <= 0.6 * h) for o in out]
        x = max((n, o[2]) for n, o in zip(near, out))[1]
        out = [o for o in out if abs(o[2] - x) <= 0.6 * h]
        h = np.median([o[1] - o[0] + 1 for o in out])
        out = [o for o in out if 0.7 * h <= o[1] - o[0] + 1 <= 1.4 * h]
    return out


FRAME = (127, 114, 86)   # the tooltip's thin golden frame


def runs(line, least):
    """The pixels of a boolean line that belong to runs of at least `least` True values."""
    out = np.zeros_like(line)
    x, n = 0, len(line)
    while x < n:
        if not line[x]:
            x += 1
            continue
        x0 = x
        while x < n and line[x]:
            x += 1
        if x - x0 >= least:
            out[x0:x] = True
    return out


def panel(a):
    """The tooltip's box inside the crop: the bounds of its thin golden frame, the long straight runs of the frame's
    color (at least 100 pixels across, 60 down). A side the crop cut (a tall tooltip's top is under the header) is
    the crop's edge, since the other sides' runs reach it."""
    f = np.abs(a - np.array(FRAME)).sum(axis=-1) < 50
    long = np.array([runs(row, 100) for row in f]) | np.array([runs(col, 60) for col in f.T]).T
    ys, xs = np.nonzero(long)
    if len(xs) < 100:
        return 0, 0, a.shape[1], a.shape[0]
    return int(xs.min()), int(ys.min()), int(xs.max()), int(ys.max())


def number_image(a, span, pad=3):
    """The number alone, white on black (what the digit reader expects)."""
    y0, y1, x0, x1 = span
    part = a[max(0, y0 - pad):y1 + pad + 1, max(0, x0 - pad):x1 + pad + 1]
    m = yellow(part)
    return Image.fromarray((m * 255).astype(np.uint8)).convert('RGB')


def classify(px):
    """Each pixel's nearest bar color, or None (anything else)."""
    names = list(COLORS) + ['fundo']
    ref = np.array([COLORS[n] for n in COLORS] + [BACKGROUND], dtype=np.float32)
    d = np.abs(px[..., None, :].astype(np.float32) - ref).sum(axis=-1)
    k = d.argmin(axis=-1)
    ok = d.min(axis=-1) < 70
    return np.where(ok, k, -1), names


def bar(a, span):
    """The bar left of a number, on the number's middle row (a median over 3 rows): the pixels of each color and of the
    empty track. Mixed pixels at a border count half to each side."""
    y0, y1, x0, _ = span
    yc = (y0 + y1) // 2
    band = np.median(a[max(0, yc - 1):yc + 2, :x0].astype(np.float32), axis=0)
    k, names = classify(band)
    bar_ids = {names.index(n) for n in COLORS}
    # from the number leftwards: skip the gap, then the bar is the run of bar colors (a few dark pixels next to the
    # number may look like the track: a run shorter than 20 pixels is not the bar, look further left)
    x = x0 - 1
    limit = x0 - 5 * (y1 - y0 + 1)
    while True:
        while x >= 0 and k[x] not in bar_ids:
            x -= 1
            if x < limit:
                return None
        end = start = x
        while x >= 0:
            if k[x] in bar_ids:
                start = x
            elif start - x > 5:
                break   # more than 5 pixels of something else: the bar began at `start`
            x -= 1
        if end - start >= 20:
            break
        x = start - 1
    seg = np.where(k[start:end + 1] == names.index('fundo'), -1, k[start:end + 1])
    counts = {n: 0.0 for n in COLORS}
    i = 0
    while i < len(seg):
        if seg[i] >= 0:
            counts[names[seg[i]]] += 1
            i += 1
            continue
        # a border between two colors (1 to 3 mixed pixels): split between the colors on each side
        j = i
        while j < len(seg) and seg[j] < 0:
            j += 1
        sides = [names[seg[q]] for q in (i - 1, j) if 0 <= q < len(seg) and seg[q] >= 0]
        for s in sides:
            counts[s] += (j - i) / len(sides)
        i = j
    return {'x0': int(start), 'x1': int(end), 'px': counts}


def portrait_box(a, limit, yc, h):
    """A row's portrait: the blob of non-background pixels nearest to `limit` on its left (the bar's start for barras,
    the number's for abates), on the row's band. Returns (cx, cy, r)."""
    lo, hi = max(0, int(yc - 2.6 * h)), min(a.shape[0], int(yc + 2.6 * h))
    band = a[lo:hi, :max(0, limit - 3)].astype(np.int16)
    other = np.abs(band - np.array(BACKGROUND)).sum(axis=-1) > 40
    cols = other.sum(axis=0) >= 0.15 * (hi - lo)
    x = len(cols) - 1
    while x >= 0 and not cols[x]:
        x -= 1
        if len(cols) - x > 3 * h:
            return None
    right = x
    left = x
    while x >= 0:
        if cols[x]:
            left = x
        elif left - x > max(3, 0.5 * h):
            break   # (a dark portrait has columns of background color inside it: gaps up to half a line)
        x -= 1
    if right - left < 2 * h:
        return None
    # a portrait is at most about 4.3 lines wide (the kills' swords icon, further left, may join it)
    left = max(left, right - 4.3 * h)
    cx, r = (left + right) / 2, (right - left) / 2
    mid = other[:, max(0, int(cx - r / 2)):int(cx + r / 2) + 1].mean(axis=1) > 0.5
    ys = np.nonzero(mid)[0]
    cy = lo + (ys[0] + ys[-1]) / 2 if len(ys) else yc
    return cx, cy, r


def face(img, cx, cy, r, inner=0.5):
    """The middle of a portrait (no ring, no frame), normalized by its brightness and color cast, 16 x 16."""
    box = (int(round(cx - inner * r)), int(round(cy - inner * r)), int(round(cx + inner * r)), int(round(cy + inner * r)))
    v = np.asarray(img.crop(box).resize((16, 16), Image.BILINEAR), dtype=np.float32)
    v = v - v.mean(axis=(0, 1))
    return v / (v.std() + 1e-6)


# The tooltips' portraits are drawn a little bigger or smaller and off center against the Dados view's: each row's
# portrait is compared at these scales and shifts (fractions of the radius), the closest one counts.
FACE_SCALES = (0.85, 0.95, 1.05, 1.15)
FACE_SHIFTS = (-0.08, 0.0, 0.08)


def face_set(img, cx, cy, r):
    return [face(img, cx + dx * r, cy + dy * r, r * k) for k in FACE_SCALES for dx in FACE_SHIFTS for dy in FACE_SHIFTS]


def view_faces(view_img):
    """The ten portraits of the Dados view: {'a1': face, ..., 'i5': face}."""
    sx, sy = view_img.size[0] / 2756, view_img.size[1] / 1268
    out = {}
    for side in 'ai':
        for n, y in enumerate(PORTRAIT_Y):
            out['%s%d' % (side, n + 1)] = face(view_img, PORTRAIT_X[side] * sx, y * sy, PORTRAIT_R * min(sx, sy))
    return out


def match_faces(found, faces, side):
    """Ties each row's portrait to a player of `side` (distinct players): the assignment with the least total distance.
    Returns [(player, distance)] in the rows' order."""
    keys = [k for k in faces if k[0] == side]
    if len(found) > len(keys):
        return [(None, None)] * len(found)
    # each found row is a set of faces (face_set): its distance to a player is the closest of them
    d = np.array([[min(float(np.mean(np.abs(g - faces[k]))) for g in fs) for k in keys] for fs in found])
    best, cost = None, None
    for perm in itertools.permutations(range(len(keys)), len(found)):
        c = sum(d[i, j] for i, j in enumerate(perm))
        if cost is None or c < cost:
            best, cost = perm, c
    return [(keys[j], round(float(d[i, j]), 3)) for i, j in enumerate(best)]


def digit_boxes(mask):
    """The digits of a number, left to right. Two digits that touch (the bold font at the phone's scale: "64" read as
    one glyph, 02/12/2026) are split at their thinnest columns: a digit is about 0.78 of the line's height wide."""
    import ler_print as L
    gs = L.glyphs(mask)
    if not gs:
        return [], 0, 0
    top, bottom = min(g[2] for g in gs), max(g[3] for g in gs)
    h = bottom - top
    # the number is the last run of glyphs (a speck of a portrait may come first, well apart)
    run = [gs[-1]]
    for g in gs[-2::-1]:
        if run[0][0] - g[1] > 0.6 * h:
            break
        run.insert(0, g)
    typical = 0.78 * h
    out = []
    for x0, x1, y0, y1 in run:
        n = int(round((x1 - x0) / typical)) if (x1 - x0) > 1.35 * typical else 1
        if n <= 1:
            out.append((x0, x1, y0, y1))
            continue
        ink = mask[top:bottom, x0:x1].sum(axis=0)
        cuts = [x0]
        for k in range(1, n):
            c = int(round(k * (x1 - x0) / n))
            lo, hi = max(1, c - 3), min(x1 - x0 - 1, c + 4)
            cuts.append(x0 + lo + int(np.argmin(ink[lo:hi])))
        cuts.append(x1)
        for a, b in zip(cuts, cuts[1:]):
            rows = np.nonzero(mask[:, a:b].any(axis=1))[0]
            if len(rows):
                out.append((a, b, int(rows[0]), int(rows[-1]) + 1))
    return out, top, h


def split(total, parts):
    """A total split by shares, in whole numbers that add up to it (the biggest remainders get the leftover units)."""
    raw = {k: total * v for k, v in parts.items()}
    out = {k: int(v) for k, v in raw.items()}
    for k in sorted(raw, key=lambda q: raw[q] - out[q], reverse=True)[:int(round(total - sum(out.values())))]:
        out[k] += 1
    return out


class TipReader:
    def __init__(self, reader):
        self.reader = reader   # a ler_print.Reader over the tooltips' digit models

    def number(self, img):
        """A tooltip number (no separators): its text and the lowest confidence of its digits."""
        import ler_print as L
        mask = L.binary(img)
        boxes, top, h = digit_boxes(mask)
        text, confs = '', []
        for box in boxes:
            c, conf = self.reader.char(L.features(mask, box, top, h))
            text += c
            confs.append(conf)
        return text, (min(confs) if confs else 0.0)

    def numbers(self, a):
        out = []
        for span in number_spans(a):
            text, conf = self.number(number_image(a, span))
            digits = re.sub(r'[^0-9]', '', text)
            out.append((span, int(digits) if digits else None, text, round(conf, 3)))
        return out

    def read(self, img, kind, labels=None, faces=None, side=None):
        """One tooltip. `side` is the side of the players its rows are about (the opponents for barras / abates)."""
        a = np.asarray(img.convert('RGB'), dtype=np.int16)
        nums = self.numbers(a)
        if kind == 'rotulos':
            vals = [n for n in nums]
            out = {'tipo': kind, 'valores': {}, 'confianca': min([n[3] for n in vals], default=0.0)}
            if labels is None or len(vals) != len(labels):
                out['aviso'] = '%d números para %d rótulos' % (len(vals), len(labels or []))
                out['lidos'] = [n[1] for n in vals]
                return out
            out['valores'] = {lab: n[1] for lab, n in zip(labels, vals)}
            return out
        rows = []
        for span, value, text, conf in nums:
            row = {'valor': value, 'texto': text, 'confianca': conf}
            limit = span[2]
            if kind == 'barras':
                b = bar(a, span)
                if b is None:
                    continue
                row['barra'] = b
                limit = b['x0']
            p = portrait_box(a, limit, (span[0] + span[1]) // 2, span[1] - span[0] + 1)
            if p is None:
                if kind == 'abates':
                    continue   # the header ("Total de abates: 2")
            else:
                row['_retrato'] = p
            rows.append(row)
        if kind == 'barras' and rows:
            # the biggest bar fills the track: each color's share of the filled part splits that row's total
            track = max(r['barra']['x1'] - r['barra']['x0'] + 1 for r in rows)
            top = max((r['valor'] or 0) for r in rows) or 1
            for r in rows:
                px = r['barra']['px']
                filled = px['fisico'] + px['magico'] + px['verdadeiro']
                r['preenchido'] = round(filled / track, 4)
                r['esperado'] = round((r['valor'] or 0) / top, 4)
                parts = {k: (px[k] / filled if filled else 0.0) for k in ('fisico', 'magico', 'verdadeiro')}
                r['partes'] = {k: round(v, 4) for k, v in parts.items()}
                if r['valor'] is not None and filled:
                    r['dano'] = split(r['valor'], parts)
        if faces is not None and side:
            found = [r for r in rows if '_retrato' in r]
            if found:
                fs = [face_set(img, *r['_retrato']) for r in found]
                for r, (who, dist) in zip(found, match_faces(fs, faces, side)):
                    r['jogador'], r['distancia_retrato'] = who, dist
        for r in rows:
            r.pop('_retrato', None)
            r.pop('texto', None)
            if 'barra' in r:
                # the pixels of each color, to measure again without the screenshot
                r['barra_px'] = {k: round(v, 1) for k, v in r.pop('barra')['px'].items()}
        return {'tipo': kind, 'linhas': rows, 'confianca': min([r['confianca'] for r in rows], default=0.0)}


def tip_files(folder):
    """The tooltip crops of a folder: [(file, view, side, row, column)]."""
    out = []
    for f in sorted(os.listdir(folder)):
        m = NAME.match(f)
        if m:
            out.append((f, m.group(1), m.group(2), int(m.group(3)), int(m.group(4))))
    return out


def load_models():
    return json.load(open(TIP_GLYPHS, encoding='utf-8')) if os.path.exists(TIP_GLYPHS) else None


# What each tooltip shows (view, column): its kind, and the labels of a "rotulos" one in the order shown (02/12/2026).
KINDS = {
    ('geral', 1): ('barras', None),          # damage dealt to each enemy champion, by type
    ('geral', 2): ('barras', None),          # damage taken from each enemy champion (after mitigation), by type
    ('geral', 3): ('rotulos', ['Autocura', 'Cura em aliados', 'Escudo em si', 'Escudos em aliados']),
    ('geral', 5): ('rotulos', ['Renda Passiva', 'Abates de tropas', 'Abates de Campeões', 'Abates de monstros',
                               'Torres destruídas', 'Ouro de outras fontes']),
    ('equipe', 3): ('rotulos', ['Controle de Grupo forte', 'Controle de Grupo leve']),
    ('equipe', 4): ('rotulos', ['Dragões Elementais', "Barão Na'Shor", 'Dragão Ancião', 'Arauto do Vale']),
    ('equipe', 5): ('rotulos', ['Dragões Elementais', "Barão Na'Shor", 'Dragão Ancião', 'Arauto do Vale']),
    ('dano_causado', 3): ('abates', None),   # kills of each enemy
    ('dano_causado', 4): ('abates', None),   # solo kills of each enemy
    ('dano_causado', 5): ('rotulos', ['Dano a torres', 'Dano à base']),
    ('dano_sofrido', 2): ('barras', None),   # damage taken from each enemy champion before mitigation, by type
    ('ouro', 2): ('rotulos', ['Ouro por abate de Campeão', 'Recompensa por abate de Campeão', 'Assistências']),
    ('ouro', 3): ('rotulos', ['Ouro por abate de tropas', 'Ouro por abates que não são de tropas']),
    ('ouro', 4): ('rotulos', ['Monstros épicos', 'Outros monstros']),
    ('ouro', 5): ('rotulos', ['Ouro das torres', 'Objetivos estratégicos']),
    ('visao', 2): ('rotulos', ['Sentinelas de Controle', 'Sentinelas']),
    ('visao', 3): ('rotulos', ['Sentinelas de Controle', 'Sentinelas']),
}
# How a tooltip's numbers meet the Dados cell they explain (measured on 22 matches, 02/12/2026): their sum is the
# cell ('igual'), at most the cell ('no_maximo': the damage taken also counts what minions, towers and monsters dealt,
# which no row shows), or the first number is the cell ('primeiro': the towers' gold, without the objectives').
# The others are not sums of the cell (crowd control counts against its seconds, the gold sources against the total).
SUMS = {('geral', 1): 'igual', ('geral', 2): 'no_maximo', ('dano_sofrido', 2): 'no_maximo',
        ('dano_causado', 3): 'igual', ('dano_causado', 4): 'igual', ('dano_causado', 5): 'igual',
        ('geral', 3): 'igual', ('equipe', 4): 'igual', ('equipe', 5): 'igual', ('ouro', 2): 'igual',
        ('ouro', 3): 'igual', ('ouro', 4): 'igual', ('ouro', 5): 'primeiro', ('visao', 2): 'igual'}


def read_tips(folder, files, dados, reader, view_img):
    """Every tooltip of a folder: {player: {view: {column title: tooltip}}}, and the warnings.
    `files` is the manifest's {file: entry} (its crop box finds a tooltip saved twice); `dados` the Dados views read."""
    import ler_print as L
    faces = view_faces(view_img) if view_img is not None else None
    titles = {v: c.get('titulos', []) for v, c in L.screens()['estatisticas']['dados']['visoes'].items()}
    out, warnings = {}, []
    seen = {}
    for name, view, side, row, col in tip_files(folder):
        kind, labels = KINDS.get((view, col), (None, None))
        player = '%s%d' % (side, row)
        title = titles.get(view, [])[col - 1] if col - 1 < len(titles.get(view, [])) else str(col)
        if kind is None:
            continue
        img = L.load(os.path.join(folder, name))
        # a tooltip that did not close: the next bar's tap fell on it and the same tooltip was saved again
        box = tuple((files.get(name) or {}).get('recorte') or ())
        key = (view, col, box)
        thumb = np.asarray(img.convert('L').resize((48, 48)), dtype=np.float32)
        if box and key in seen and float(np.mean(np.abs(thumb - seen[key][1]))) < 3:
            out.setdefault(player, {}).setdefault(view, {})[title] = {'tipo': kind, 'arquivo': name, 'repetida_de': seen[key][0]}
            warnings.append('dica repetida: %s é a de %s' % (name, seen[key][0]))
            continue
        seen[key] = (player, thumb)
        other = 'i' if side == 'a' else 'a'
        tip = reader.read(img, kind, labels=labels, faces=faces, side=other)
        tip['arquivo'] = name
        rule = SUMS.get((view, col))
        values = [r.get('valor') for r in tip['linhas']] if 'linhas' in tip else list(tip.get('valores', {}).values())
        if rule and values:
            total = values[0] or 0 if rule == 'primeiro' else sum(v or 0 for v in values)
            cell = ((dados.get(view) or {}).get(player) or [None] * col)[col - 1]
            want = cell.get('valor') if cell else None
            tip['soma'] = total
            if want is not None:
                tip['confere'] = total <= want + 1 if rule == 'no_maximo' else abs(total - want) < 1
                if not tip['confere']:
                    warnings.append('dica %s: a soma %d não confere com %s' % (name, total, cell.get('texto')))
        if tip.get('aviso'):
            warnings.append('dica %s: %s' % (name, tip['aviso']))
        out.setdefault(player, {}).setdefault(view, {})[title] = tip
    return out, warnings
