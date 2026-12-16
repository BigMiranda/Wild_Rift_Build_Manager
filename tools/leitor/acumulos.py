"""The number the game draws over an item's icon in the Item tab's side columns (`30-item-*`): Coração de Aço's health
gained (973), Flechatroz de Yun Tal's stacks (9), Lágrima's mana (700), the Selo's stacks (10)...

The digits are white with a dark outline, of one size, right-aligned at a fixed place of the icon and one every 11 px
(2756 x 1268 screen): a four-digit number overflows the icon to the left. So the number is read cell by cell from the
right, each cell against the cells of hand-checked screens (glifos-acumulos.json: a digit or "" for no digit), until the
first empty cell. A cell with white in it that is near no model leaves the slot unread (None), never guessed. An icon
with no white where the units digit goes has no number.

The models come from casos/gabarito-acumulos.json ({screen folder: {player: {slot: number}}}; every other slot of a
listed folder has no number); the screens are copied to capturas/casos-leitor/acumulos/ (kept past the retention).

  python tools/leitor/acumulos.py ler <pasta>          # {a1: {slot: number}, ...}
  python tools/leitor/acumulos.py treinar              # the models from the gabarito
  python tools/leitor/acumulos.py avaliar              # leave-one-match-out over the gabarito
"""
import argparse
import hashlib
import json
import os
import sys

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
MODELS = os.path.join(HERE, 'glifos-acumulos.json')
TRUTH = os.path.join(HERE, 'casos', 'gabarito-acumulos.json')
VERSION = 1

# partida.py's geometry of the side columns (2756 x 1268)
SIDE_ROWS = (280, 455, 630, 805, 980)
ITEM_X = {'a': 365, 'i': 2280}
ITEM_STEP, SLOTS = 51, 6
# a cell: 11 px wide, the units' one from x + 29 to x + 40 of the icon's left edge, the digits from y + 2 to y + 15 of
# the row's middle; read with a pixel of margin and a pixel of play each way
PITCH, CELL_RIGHT, CELL_TOP, CELL_BOTTOM, CELLS = 11, 41, 0, 17, 4
SIZE = (12, 16)
SHIFTS = [(dx, dy) for dy in (-1, 0, 1) for dx in (-1, 0, 1)]
WHITE_MIN = 18      # white pixels a cell needs to hold a digit (a "1" has ~25, a digit ~45)
CUT = 0.55          # the farthest a cell may be from its nearest model (mean absolute difference of the features)
BLANK_KEEP = 800    # the empty cells kept as models (the icons' art); the digits are all kept


def screen_array(img):
    if img.size != (2756, 1268):
        img = img.resize((2756, 1268), Image.BILINEAR)
    return np.asarray(img.convert('RGB'), dtype=np.float32)


def slot_origin(key, slot):
    side, row = key[0], int(key[1]) - 1
    return ITEM_X[side] + ITEM_STEP * slot, SIDE_ROWS[row]


def cell_box(x, y, j, dx=0, dy=0):
    right = x + CELL_RIGHT - PITCH * j + dx
    return right - PITCH - 2, y + CELL_TOP + dy, right, y + CELL_BOTTOM + dy


def white(patch):
    lo = patch.min(axis=2)
    return (lo > 165) & (patch.max(axis=2) - lo < 55)


def features(patch):
    """A cell's gray levels (the white digit and its dark outline), normalized, and its white mask, both resized."""
    g = patch.mean(axis=2)
    v = np.asarray(Image.fromarray(g.astype(np.uint8)).resize(SIZE, Image.BILINEAR), dtype=np.float32).ravel()
    v = (v - v.mean()) / (v.std() + 1e-6)
    w = np.asarray(Image.fromarray(white(patch).astype(np.uint8) * 255).resize(SIZE, Image.BILINEAR),
                   dtype=np.float32).ravel() / 255
    return np.concatenate([v * 0.5, w * 2.0])


def cell(a, x, y, j, dx=0, dy=0):
    x0, y0, x1, y1 = cell_box(x, y, j, dx, dy)
    return a[y0:y1, x0:x1]


def load_models(path=MODELS):
    if not os.path.exists(path):
        return None
    d = json.load(open(path, encoding='utf-8'))
    chars, rows = [], []
    for ch, fs in d['amostras'].items():
        for f in fs:
            chars.append(ch)
            rows.append(f)
    return np.array(chars), np.array(rows, dtype=np.float32)


def imprint():
    h = hashlib.sha1(str(VERSION).encode())
    if os.path.exists(MODELS):
        h.update(open(MODELS, 'rb').read())
    return h.hexdigest()[:12]


def classify(a, x, y, j, models):
    """The cell's character ('' = empty) and its distance, the best over the small shifts."""
    chars, M = models
    best = ('', 9.0)
    for dx, dy in SHIFTS:
        f = features(cell(a, x, y, j, dx, dy))
        d = np.mean(np.abs(M - f), axis=1)
        i = int(d.argmin())
        if d[i] < best[1]:
            best = (str(chars[i]), float(d[i]))
    return best


def read_slot(a, x, y, models):
    """The number over the icon whose left edge is x and row middle y: an int, None when unsure, or False when there is
    no number."""
    if models is None:
        return False
    digits = ''
    for j in range(CELLS):
        if white(cell(a, x, y, j)).sum() < WHITE_MIN:
            break
        ch, d = classify(a, x, y, j, models)
        if d > CUT:
            return None
        if ch == '':
            break
        digits = ch + digits
    if not digits:
        return False
    if digits.startswith('0'):
        return None   # the game draws no leading zero, nor a count of 0: a digit beside it was lost in the art
    return int(digits)


def read_screen(img, models, slots=None):
    """{player: {slot: number or None}} of a whole Item tab screen (slots without a number left out); `slots` limits the
    reading to {player: [slot, ...]}."""
    a = screen_array(img)
    out = {}
    for side in 'ai':
        for n in range(5):
            key = '%s%d' % (side, n + 1)
            for s in (slots.get(key, []) if slots is not None else range(SLOTS)):
                x, y = slot_origin(key, s)
                v = read_slot(a, x, y, models)
                if v is not False:
                    out.setdefault(key, {})[str(s)] = v
    return out


def item_screen(folder):
    names = sorted(f for f in os.listdir(folder) if f.startswith('30-item-') and f.lower().endswith(('.webp', '.png', '.jpg', '.jpeg')))
    return Image.open(os.path.join(folder, names[0])).convert('RGB') if names else None


def samples(truth, folders=None):
    """(chars, features) of every cell of the gabarito's screens: the digits of each number from the right, '' for the
    cells past it (in the slots with a number) and for the units' cell of the slots without one."""
    chars, feats, blanks = [], [], []
    for folder, players in truth.items():
        if folders is not None and folder not in folders:
            continue
        img = item_screen(os.path.join(ROOT, folder))
        if img is None:
            continue
        a = screen_array(img)
        for side in 'ai':
            for n in range(5):
                key = '%s%d' % (side, n + 1)
                for s in range(SLOTS):
                    x, y = slot_origin(key, s)
                    num = players.get(key, {}).get(str(s))
                    text = str(num) if num is not None else ''
                    for j in range(CELLS):
                        ch = text[len(text) - 1 - j] if j < len(text) else ''
                        if ch == '' and j > len(text):
                            break
                        f = features(cell(a, x, y, j))
                        if ch:
                            chars.append(ch)
                            feats.append(f)
                        elif white(cell(a, x, y, j)).sum() >= WHITE_MIN // 2:
                            blanks.append(f)
    rng = np.random.default_rng(7)
    if len(blanks) > BLANK_KEEP:
        blanks = [blanks[i] for i in sorted(rng.choice(len(blanks), BLANK_KEEP, replace=False))]
    return chars + [''] * len(blanks), feats + blanks


def as_models(chars, feats):
    return np.array(chars), np.array(feats, dtype=np.float32)


def train(truth_path=TRUTH, out=MODELS):
    truth = json.load(open(truth_path, encoding='utf-8'))
    chars, feats = samples(truth)
    d = {}
    for c, f in zip(chars, feats):
        d.setdefault(c, []).append([round(float(v), 2) for v in f])
    json.dump({'versao': VERSION, 'amostras': d}, open(out, 'w', encoding='utf-8'), separators=(',', ':'))
    return {c: len(v) for c, v in d.items()}


def match_key(players):
    """Screens of the same match (the collector and a sent copy) hold the same numbers: they leave the training
    together."""
    return json.dumps(players, sort_keys=True) if players else None


def evaluate(truth_path=TRUTH):
    """Leave-one-match-out: each screen read with models from the other matches. (right slots, slots, wrong ones)."""
    truth = json.load(open(truth_path, encoding='utf-8'))
    groups = {}
    for folder, players in truth.items():
        groups.setdefault(match_key(players) or folder, []).append(folder)
    cache = {}
    for folder in truth:
        cache[folder] = samples(truth, {folder})
    ok = total = 0
    wrong = []
    for key, folders in groups.items():
        chars, feats = [], []
        for other, (c, f) in cache.items():
            if other not in folders:
                chars += c
                feats += f
        models = as_models(chars, feats)
        for folder in folders:
            img = item_screen(os.path.join(ROOT, folder))
            if img is None:
                continue
            got = read_screen(img, models)
            want = {k: {s: v for s, v in d.items()} for k, d in truth[folder].items() if d}
            keys = set(got) | set(want)
            for k in sorted(keys):
                for s in sorted(set(got.get(k, {})) | set(want.get(k, {}))):
                    total += 1
                    g, w = got.get(k, {}).get(s, False), want.get(k, {}).get(s, False)
                    if g == w:
                        ok += 1
                    else:
                        wrong.append((folder, k, s, w, g))
    return ok, total, wrong


def main():
    ap = argparse.ArgumentParser(description='Os números sobre os ícones da aba Item.')
    sub = ap.add_subparsers(dest='cmd', required=True)
    le = sub.add_parser('ler')
    le.add_argument('pasta')
    sub.add_parser('treinar')
    sub.add_parser('avaliar')
    a = ap.parse_args()
    if a.cmd == 'treinar':
        print(json.dumps(train(), ensure_ascii=False))
    elif a.cmd == 'avaliar':
        ok, total, wrong = evaluate()
        print(json.dumps({'certos': ok, 'total': total, 'erros': wrong}, ensure_ascii=False))
    else:
        folder = os.path.join(ROOT, a.pasta) if not os.path.isabs(a.pasta) else a.pasta
        img = item_screen(folder)
        print(json.dumps(read_screen(img, load_models()) if img is not None else {}, ensure_ascii=False))


if __name__ == '__main__':
    sys.exit(main())
