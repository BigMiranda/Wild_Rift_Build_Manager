"""A match's row in the history list: its date and time (read with digit models of the list's font) and its type
(Ranqueadas, Ranqueadas Lendárias, ...: a catalog of the label's image, since each queue has its own levels).

The date and time are the match's identity: the collector keys its index by them (the row's image is only the fallback
when the date cannot be read), and the app dedupes the imported matches by them.

  python tools/coletor/linha.py treinar <pasta-com-dNN.png> <gabarito.json>   # {"d00": "30/11/2026 23:51", ...}
  python tools/coletor/linha.py ler <print-da-lista.png>                      # every row's date, time and type
  python tools/coletor/linha.py tipos                                         # the catalog of types
  python tools/coletor/linha.py nomear tipo-3 "Normal"                        # names a type seen for the first time
  python tools/coletor/linha.py retrato Ornn <print-da-lista.png> 2            # the portrait of row 2 is Ornn's (a skin)
"""
import argparse
import datetime
import glob
import json
import os
import re
import sys

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
sys.path.insert(0, os.path.join(ROOT, 'tools', 'leitor'))
from ler_print import features, glyphs  # noqa: E402

MODELS = os.path.join(HERE, 'glifos-data.json')
TYPES = os.path.join(HERE, 'tipos.json')
TYPE_SIZE = (120, 14)
FORMAT = re.compile(r'^(\d\d)/(\d\d)/(\d{4})(\d\d):(\d\d)$')


def text_mask(img):
    """The list's text is a light warm gray; the panel is blue, and so are the streaks of light that cross it."""
    a = np.asarray(img.convert('RGB'), dtype=np.int16)
    r, b = a[:, :, 0], a[:, :, 2]
    level = (np.median(r) + max(int(r.max()), 60)) / 2
    return (r > level) & (b - r < 30)


def date_features(img):
    mask = text_mask(img)
    gs = [g for g in glyphs(mask) if (g[3] - g[2]) >= 3 or (g[1] - g[0]) >= 3]
    if not gs:
        return []
    top = min(g[2] for g in gs)
    h = max(g[3] for g in gs) - top
    return [features(mask, g, top, h) for g in gs]


def load_models():
    if not os.path.exists(MODELS):
        return None
    d = json.load(open(MODELS, encoding='utf-8'))
    return list(d['modelos'].keys()), np.array(list(d['modelos'].values()), dtype=np.float32)


def read_date(img, models=None):
    """'2026-11-30T23:51' from the row's date crop, or None when it does not read as a valid date and time."""
    models = models or load_models()
    if models is None:
        return None
    chars, m = models
    s = ''
    for f in date_features(img):
        s += chars[int(np.argmin(np.abs(m - f).sum(axis=1)))]
    g = FORMAT.match(s)
    if not g:
        return None
    day, month, year, hour, minute = (int(x) for x in g.groups())
    try:
        return datetime.datetime(year, month, day, hour, minute).isoformat(timespec='minutes')
    except ValueError:
        return None


def read_gold(img, models=None):
    """The player's gold (15003) from the row's gold crop, or None. The coin after the number is not a digit: the
    number is what comes before the first glyph that is far from every digit's model."""
    models = models or load_models()
    if models is None:
        return None
    chars, m = models
    digits = [i for i, c in enumerate(chars) if c.isdigit()]
    mask = text_mask(img)
    # the thousands' dot is too small to be a glyph here, and the coin is wider than any digit
    gs = [g for g in glyphs(mask) if (g[3] - g[2]) >= 12]
    gs = [g for g in gs if g[1] - g[0] <= 1.15 * (g[3] - g[2])]
    if not gs:
        return None
    top = int(np.median([g[2] for g in gs]))
    h = int(np.median([g[3] for g in gs])) - top
    s = ''
    for g in gs:
        f = features(mask, g, top, h)
        s += chars[digits[int(np.argmin(np.abs(m[digits] - f).sum(axis=1)))]]
    return int(s) if 3 <= len(s) <= 5 else None


def train(folder, truth_path):
    truth = json.load(open(truth_path, encoding='utf-8'))
    samples = {}
    for stem, text in truth.items():
        chars = text.replace(' ', '')
        feats = date_features(Image.open(os.path.join(folder, stem + '.png')))
        if len(feats) != len(chars):
            print('pulei %s: %d glifos para %r' % (stem, len(feats), text))
            continue
        for ch, f in zip(chars, feats):
            samples.setdefault(ch, []).append(f)
    models = {ch: np.mean(fs, axis=0).round(4).tolist() for ch, fs in sorted(samples.items())}
    json.dump({'versao': 1, 'amostras': {ch: len(fs) for ch, fs in sorted(samples.items())}, 'modelos': models},
              open(MODELS, 'w', encoding='utf-8'))
    print('modelos de %s em %s' % (''.join(sorted(models)), MODELS))


# ---------- the match type ----------

RANKED = ('Ranqueadas', 'Ranqueadas Lendárias')   # what the collector takes, unless told to take everything
SAME_TYPE = 0.85   # of 191 collected rows: 0.96 or more with their own label, 0.69 or less with another name's


def type_light(img, dy=0):
    """The label as light on the panel, by the red channel (the text is a warm gray; the panel and its streaks are
    blue). Not a yes/no mask: on a row faded at the edge of the list the mask lost half of the letters, and a ranked
    match became a "tipo-N" (22/12/2026). `dy`: the text taken that many pixels lower than the crop has it."""
    red = img.convert('RGB').getchannel('R')
    if dy:
        red = Image.fromarray(np.roll(np.asarray(red), -dy, axis=0))
    return np.asarray(red.resize(TYPE_SIZE, Image.BILINEAR), dtype=np.float32)


def alike(a, b):
    """How alike two labels are (-1 to 1), whatever the brightness of each."""
    a, b = a - a.mean(), b - b.mean()
    return float((a * b).sum() / (np.linalg.norm(a) * np.linalg.norm(b) + 1e-6))


class Types:
    """The catalog of the type labels (tools/coletor/tipos.json): a label not seen before becomes "tipo-N", with its
    image in referencias/, until the user names it (linha.py nomear)."""

    def __init__(self, path=TYPES):
        self.path = path
        self.items = json.load(open(path, encoding='utf-8')) if os.path.exists(path) else []

    def name(self, img, learn=True):
        m = type_light(img)
        # a few pixels up and down: 3 off already unlike its own label, and a ranked match would be left out
        moved = [m] + [type_light(img, dy) for dy in range(-5, 6) if dy]
        likes = sorted(((max(alike(a, np.array(t['mascara'], dtype=np.float32)) for a in moved), t['nome']) for t in self.items), reverse=True)
        # a named type first: some "tipo-N" of the catalog are a named one read badly before
        for named in (True, False):
            for d, name in likes:
                if d >= SAME_TYPE and named != name.startswith('tipo-'):
                    return name
        if not learn:
            return None
        n = 1 + sum(1 for t in self.items if t['nome'].startswith('tipo-'))
        name = 'tipo-%d' % n
        low = np.percentile(m, 10)
        light = np.clip((m - low) / max(m.max() - low, 1), 0, 1)
        self.items.append({'nome': name, 'mascara': [[round(float(v), 2) for v in row] for row in light]})
        self.save()
        os.makedirs(os.path.join(HERE, 'referencias'), exist_ok=True)
        img.save(os.path.join(HERE, 'referencias', name + '.png'))
        return name

    def rename(self, old, new):
        for t in self.items:
            if t['nome'] == old:
                t['nome'] = new
        self.save()

    def save(self):
        json.dump(self.items, open(self.path, 'w', encoding='utf-8'), ensure_ascii=False)


# ---------- the champion played (its portrait: the skin, so one reference per skin) ----------

PORTRAITS = os.path.join(HERE, 'referencias', 'campeoes')


def portrait_features(img):
    """The portrait's middle (no ring, no level), normalized by its brightness: the rows fade in and out at the list's
    edges. 21 Ornn rows stayed within 0.33 of one reference; every other champion's row was 0.92 or more away."""
    v = np.asarray(img.convert('RGB').crop((15, 15, 75, 75)).resize((16, 16)), dtype=np.float32)
    v = v - v.mean(axis=(0, 1))
    return v / (v.std() + 1e-6)


def champion_refs(name):
    files = sorted(glob.glob(os.path.join(PORTRAITS, name + '.png')) + glob.glob(os.path.join(PORTRAITS, name + '-*.png')))
    return [portrait_features(Image.open(f)) for f in files]


def is_champion(img, refs):
    f = portrait_features(img)
    return any(float(np.mean(np.abs(f - r))) < 0.6 for r in refs)


def save_portrait(name, img):
    os.makedirs(PORTRAITS, exist_ok=True)
    n = len(champion_refs(name))
    path = os.path.join(PORTRAITS, name + ('' if n == 0 else '-%d' % (n + 1)) + '.png')
    img.save(path)
    return path


def portrait_crop(screens, img, y, sx=1.0, sy=1.0):
    L = screens['lista']
    box = (L['retrato']['x'][0], y + L['retrato']['dy'][0], L['retrato']['x'][1], y + L['retrato']['dy'][1])
    if box[1] < L['y_visivel'][0] or box[3] > L['y_visivel'][1]:
        return None
    return img.crop((int(box[0] * sx), int(box[1] * sy), int(box[2] * sx), int(box[3] * sy)))


def row_crops(screens, img, y, sx=1.0, sy=1.0):
    """The date and the type crops of the row whose details button is at y (reference pixels); None off the list."""
    L = screens['lista']
    out = []
    for k in ('data', 'tipo'):
        box = (L[k]['x'][0], y + L[k]['dy'][0], L[k]['x'][1], y + L[k]['dy'][1])
        if box[1] < L['y_visivel'][0] or box[3] > L['y_visivel'][1]:
            return None, None
        out.append(img.crop((int(box[0] * sx), int(box[1] * sy), int(box[2] * sx), int(box[3] * sy))))
    return out


def main():
    ap = argparse.ArgumentParser(description='A linha da partida no histórico: data, hora e tipo.')
    sub = ap.add_subparsers(dest='cmd', required=True)
    t = sub.add_parser('treinar')
    t.add_argument('pasta')
    t.add_argument('gabarito')
    r = sub.add_parser('ler')
    r.add_argument('print_')
    sub.add_parser('tipos')
    n = sub.add_parser('nomear')
    n.add_argument('tipo')
    n.add_argument('nome')
    rp = sub.add_parser('retrato', help='guarda o retrato da linha N (1 = a de cima) de uma print da lista como o do campeão')
    rp.add_argument('campeao')
    rp.add_argument('print_')
    rp.add_argument('linha', type=int)
    a = ap.parse_args()
    if a.cmd == 'treinar':
        train(a.pasta, a.gabarito)
    elif a.cmd == 'tipos':
        for t in Types().items:
            print(t['nome'])
    elif a.cmd == 'nomear':
        Types().rename(a.tipo, a.nome)
    elif a.cmd == 'retrato':
        import yaml
        import coletor
        screens = yaml.safe_load(open(os.path.join(HERE, 'telas.yml'), encoding='utf-8'))
        img = Image.open(a.print_).convert('RGB')
        sx, sy = img.size[0] / screens['resolucao'][0], img.size[1] / screens['resolucao'][1]
        ys = coletor.find_buttons(screens, img, Image.open(os.path.join(coletor.REFS, 'botao.png')), sx, sy)
        crop_ = portrait_crop(screens, img, ys[a.linha - 1], sx, sy)
        if crop_ is None:
            sys.exit('a linha %d está cortada nesta print' % a.linha)
        print('retrato salvo em', save_portrait(a.campeao, crop_))
    else:
        import yaml
        import coletor
        screens = yaml.safe_load(open(os.path.join(HERE, 'telas.yml'), encoding='utf-8'))
        img = Image.open(a.print_).convert('RGB')
        sx, sy = img.size[0] / screens['resolucao'][0], img.size[1] / screens['resolucao'][1]
        button = Image.open(os.path.join(coletor.REFS, 'botao.png'))
        types = Types()
        for y in coletor.find_buttons(screens, img, button, sx, sy):
            d, k = row_crops(screens, img, y, sx, sy)
            if d is not None:
                print(y, read_date(d), types.name(k, learn=False))


if __name__ == '__main__':
    main()
