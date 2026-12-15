"""The account's elo: the profile's "Estatísticas da temporada" screen (the queue emblem at the bottom right of the
profile opens it), with the ranked queue and the legendary ranked queue one above the other in the left column: the
tier, its division, the marks (ranked) or points (legendary), the matches and the win rate of the season.

The numbers are read with digit models of that screen's font (glifos-elo.json, like the history row's date); the tier
by its emblem and the season by its label, in a catalog of their images (rotulos-elo.json, like the match types): one
not seen before becomes "elo-N" / "temporada-N", with its image in referencias/, until the user names it (elo.py nomear
or the app).
The division (I to V) is read from the glyphs' shapes, so "Mestre I" and "Mestre IV" are the same label "Mestre".

  python tools/coletor/elo.py ler <print>                        # the reading, as JSON
  python tools/coletor/elo.py treinar <gabarito.json>            # the digit models from screens with known values
  python tools/coletor/elo.py rotulos                            # the catalog
  python tools/coletor/elo.py reler                              # reads every saved capture again
  python tools/coletor/elo.py nomear elo-3 "Grão-Mestre"         # names a label seen for the first time
"""
import argparse
import json
import os
import re
import sys

import numpy as np
import yaml
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
sys.path.insert(0, os.path.join(ROOT, 'tools', 'leitor'))
from ler_print import features, glyphs  # noqa: E402

MODELS = os.path.join(HERE, 'glifos-elo.json')
LABELS = os.path.join(HERE, 'rotulos-elo.json')
REFS = os.path.join(HERE, 'referencias')
TITLE = os.path.join(HERE, 'titulo-temporada.png')   # versioned: the title's text mask, no phone in it
LABEL_SIZE = (160, 16)
QUEUES = ('ranqueada', 'lendaria')


def screen_map():
    return yaml.safe_load(open(os.path.join(HERE, 'telas.yml'), encoding='utf-8'))


# ---------- the text masks ----------

def gold_mask(a):
    """The labels' pale gold (the tier, the season): over the champion's splash, which is never this warm and bright."""
    r, g, b = a[:, :, 0], a[:, :, 1], a[:, :, 2]
    return (r > 165) & (g > 125) & (r - b > 45)


def light_mask(a):
    """The numbers' white and light gray; the queue icons beside them are blue (marks) or gold (points)."""
    r, g, b = a[:, :, 0], a[:, :, 1], a[:, :, 2]
    return ((r + g + b) / 3 > 150) & (np.abs(r - b) < 45) & (np.abs(r - g) < 40)


def gold_loose(a):
    r, g, b = a[:, :, 0], a[:, :, 1], a[:, :, 2]
    return (r > 110) & (g > 80) & (r - b > 25)


def light_loose(a):
    r, g, b = a[:, :, 0], a[:, :, 1], a[:, :, 2]
    return ((r + g + b) / 3 > 110) & (np.abs(r - b) < 50) & (np.abs(r - g) < 45)


def text_score(a, kind):
    """How much a pixel is text: the gold's warmth times its brightness, or the light text's brightness."""
    r, g, b = a[:, :, 0].astype(np.float32), a[:, :, 1].astype(np.float32), a[:, :, 2].astype(np.float32)
    if kind == 'ouro':
        return np.clip(r - b, 0, None) * r / 255
    return (r + g + b) / 3


def bands(mask, y0, least=8):
    """The text lines of a mask (rows with ink, in runs at least `least` rows tall): [(y0, y1)] in the mask's frame
    plus y0."""
    rows = mask.sum(axis=1) >= 2
    out, y = [], 0
    while y < len(rows):
        if rows[y]:
            start = y
            while y < len(rows) and rows[y]:
                y += 1
            if y - start >= least:
                out.append((start + y0, y + y0))
        y += 1
    return out


class Screen:
    """A screenshot of the season's screen, scaled to the reference resolution of telas.yml."""

    def __init__(self, img, screens=None):
        self.t = (screens or screen_map())
        ref = self.t['resolucao']
        img = img.convert('RGB')
        if list(img.size) != list(ref):
            img = img.resize(tuple(ref), Image.BILINEAR)
        self.a = np.asarray(img, dtype=np.int16)
        x0, x1 = self.t['temporada']['coluna_x']
        self.col = self.a[:, x0:x1]

    def lines(self, kind, ys, label=False):
        """The text lines in the rows ys. A label (label=True) is its first line and, when the name wraps, the next
        one just below it and as tall; the emblem under the label is not text. Each line's mask is cut at a share of
        its own brightest text: the screen fades in, and a screenshot taken earlier or later has dimmer letters
        (14/12/2026: fixed thresholds thinned them and the label no longer matched)."""
        win = self.col[ys[0]:ys[1]]
        loose = (gold_loose if kind == 'ouro' else light_loose)(win)
        found = bands(loose, ys[0])
        if label and found:
            first = found[0]
            h = first[1] - first[0]
            keep = [first]
            for b in found[1:]:
                if b[0] - keep[-1][1] <= 1.5 * h and (b[1] - b[0]) <= 1.4 * h:
                    keep.append(b)
                else:
                    break
            found = keep
        self.last_bands = found
        out = []
        for b0, b1 in found:
            part = win[b0 - ys[0]:b1 - ys[0]]
            score = text_score(part, kind)
            inside = score[loose[b0 - ys[0]:b1 - ys[0]]]
            share = 0.55 if kind == 'ouro' else 0.75   # the light text's blur closes the gaps between words
            cut = share * float(np.percentile(inside, 95)) if inside.size else 1e9
            out.append(loose[b0 - ys[0]:b1 - ys[0]] & (score >= cut))
        return out


# ---------- glyphs: digits, words, the division ----------

def line_glyphs(mask):
    # the text is centred in the column: what touches its edges is the splash behind (a trunk on the left, the
    # torch's platform on the right of the smurf's skin, 14/12/2026)
    w = mask.shape[1]
    gs = [g for g in glyphs(mask) if ((g[3] - g[2]) >= 3 or (g[1] - g[0]) >= 3) and g[0] > 1 and g[1] < w - 1]
    if not gs:
        return [], 0, 0
    # specks of the splash behind the text (a light dot after "III"): short and narrow against the line's letters
    tall = max(g[3] - g[2] for g in gs)
    gs = [g for g in gs if (g[3] - g[2]) >= 0.5 * tall or (g[1] - g[0]) >= 0.3 * tall]
    top = min(g[2] for g in gs)
    return gs, top, max(g[3] for g in gs) - top


def words(gs, h, gap=0.45):
    """Runs of glyphs split by gaps of `gap` x the glyphs' median height (the line's height counts the parentheses
    of "partida(s)": "65 partida" were 11 px apart, under 0.45 x 25, 14/12/2026)."""
    if not gs:
        return []
    mid = float(np.median([g[3] - g[2] for g in gs]))
    out = [[gs[0]]]
    for a, b in zip(gs, gs[1:]):
        (out.append([b]) if b[0] - a[1] >= max(3, gap * mid) else out[-1].append(b))
    return out


def roman(mask, word, h):
    """The division of a word made only of I and V glyphs (I: a narrow bar; V: wide at the top, narrow at the bottom),
    else None."""
    value = []
    for x0, x1, y0, y1 in word:
        if (y1 - y0) < 0.7 * h:
            return None
        g = mask[y0:y1, x0:x1]
        if (x1 - x0) <= 0.3 * h:
            value.append(1)
            continue
        k = max(1, (y1 - y0) // 4)
        top = np.count_nonzero(g[:k].any(axis=0))
        bottom = np.count_nonzero(g[-k:].any(axis=0))
        if top >= 2 * max(1, bottom):
            value.append(5)
        else:
            return None
    if not value:
        return None
    total = 0
    for i, v in enumerate(value):
        total += -v if i + 1 < len(value) and value[i + 1] > v else v
    return total if 1 <= total <= 5 else None


def load_models():
    """Every sample of every character (nearest sample, not the mean: the marks' bold white font and the matches'
    light gray one are both in the set)."""
    if not os.path.exists(MODELS):
        return None
    d = json.load(open(MODELS, encoding='utf-8'))
    chars, rows = [], []
    for ch, fs in d['amostras'].items():
        for f in fs:
            chars.append(ch)
            rows.append(f)
    return chars, np.array(rows, dtype=np.float32)


def read_chars(mask, gs, top, h, models):
    chars, m = models
    return ''.join(chars[int(np.argmin(np.abs(m - features(mask, g, top, h)).sum(axis=1)))] for g in gs)


def number_lines(mask, models):
    """The marks / points line: its number (the icon beside it is not in the mask, or reads as no digit)."""
    gs, top, h = line_glyphs(mask)
    if not gs or models is None:
        return None
    gs = words(gs, h)[-1]   # the number is the last word: the icon before it can be in the mask
    digits = re.sub(r'\D', '', read_chars(mask, gs, top, h, models))
    return int(digits) if digits else None


def matches_line(mask, models):
    """'351 partida(s) 53%': the matches (the first word) and the win rate (the last one, without the %)."""
    gs, top, h = line_glyphs(mask)
    ws = words(gs, h)
    if len(ws) < 2 or models is None:
        return None, None
    first = re.sub(r'\D', '', read_chars(mask, ws[0], top, h, models))
    last = re.sub(r'\D', '', read_chars(mask, ws[-1], top, h, models))
    return (int(first) if first else None), (int(last) if last and int(last) <= 100 else None)


# ---------- the tier: its emblem ----------

def emblem_shape(s, q, label_bottom):
    """The queue's emblem under its label, as a 16 x 16 colour signature (a disc, normalized by its brightness): the
    same tier stayed within 0.12 across captures and accounts' backgrounds, different tiers were 0.43 or more apart
    (14/12/2026). The label's text was not this stable (the splash's snow and light leak into it)."""
    E = s.t['temporada']['emblema_lido']
    cx, r = E['x'], E['raio']
    cy = E['ranqueada_y'] if q == 'ranqueada' else label_bottom + E['lendaria_abaixo_do_rotulo']
    a = s.a[max(0, cy - r):cy + r, cx - r:cx + r].astype(np.float32)
    if a.shape[0] != 2 * r:
        return None
    yy, xx = np.mgrid[-r:r, -r:r]
    a = a * ((yy ** 2 + xx ** 2) < (0.9 * r) ** 2)[:, :, None]
    v = np.asarray(Image.fromarray(a.astype(np.uint8)).resize((16, 16), Image.BILINEAR), dtype=np.float32)
    v = v - v.mean(axis=(0, 1))
    return v / (v.std() + 1e-6)


# ---------- the labels' catalog ----------

def label_shape(lines):
    """The signature of a label (one or two lines of gold text), with the division taken off its last word: each
    line's ink resized to LABEL_SIZE. Returns (signature, division)."""
    shapes, division = [], None
    for i, mask in enumerate(lines):
        gs, top, h = line_glyphs(mask)
        if not gs:
            continue
        ws = words(gs, h)
        if i == len(lines) - 1 and len(ws) > 1:
            d = roman(mask, ws[-1], h)
            if d is not None:
                division = d
                gs = [g for w in ws[:-1] for g in w]
        x0, x1 = min(g[0] for g in gs), max(g[1] for g in gs)
        part = mask[top:top + h, x0:x1].astype(np.uint8) * 255
        shapes.append(np.asarray(Image.fromarray(part).resize(LABEL_SIZE, Image.BILINEAR), dtype=np.float32) / 255)
    return shapes, division


class Labels:
    """The catalog of the tier and season labels (rotulos-elo.json): {tipo, nome, linhas: [mask]}."""

    def __init__(self, path=LABELS):
        self.path = path
        self.items = json.load(open(path, encoding='utf-8')) if os.path.exists(path) else []

    LIMIT = {'elo': 0.25, 'temporada': 0.12}

    def distance(self, kind, shapes):
        """The nearest sample of the catalog: (distance, name), or None."""
        best = None
        for t in self.items:
            if t['tipo'] != kind or len(t['linhas']) != len(shapes):
                continue
            d = float(np.mean([np.mean(np.abs(s - np.array(r, dtype=np.float32))) for s, r in zip(shapes, t['linhas'])]))
            if best is None or d < best[0]:
                best = (d, t['nome'])
        return best

    def name(self, kind, shapes, learn=True, img=None):
        """kind 'elo': shapes = [the emblem's signature]; 'temporada': the label's lines."""
        if not shapes or any(x is None for x in shapes):
            return None
        best = self.distance(kind, shapes)
        if best is not None and best[0] < self.LIMIT[kind]:
            return best[1]
        if not learn:
            return None
        prefix = 'elo' if kind == 'elo' else 'temporada'
        n = 1 + sum(1 for t in self.items if t['nome'].startswith(prefix + '-'))
        name = '%s-%d' % (prefix, n)
        self.add(kind, name, shapes)
        if img is not None:
            os.makedirs(REFS, exist_ok=True)
            img.save(os.path.join(REFS, name + '.png'))
        return name

    def add(self, kind, name, shapes):
        """One more sample (a name can have several: the same emblem seen in other captures)."""
        self.items.append({'tipo': kind, 'nome': name, 'linhas': [np.round(s, 2).tolist() for s in shapes]})
        self.save()

    def rename(self, old, new):
        found = False
        for t in self.items:
            if t['nome'] == old:
                t['nome'] = new
                found = True
        self.save()
        return found

    def save(self):
        json.dump(self.items, open(self.path, 'w', encoding='utf-8'), ensure_ascii=False)


# ---------- the screen ----------

def is_season_screen(img, screens=None):
    """The title "ESTATÍSTICAS DA TEMPORADA" (the history tab's is "TEMPORADA ANTERIOR"): its gold-and-white mask
    against titulo-temporada.png's (the splash behind it changes with the account)."""
    t = screens or screen_map()
    ref = np.asarray(Image.open(TITLE).convert('L'), dtype=np.float32) / 255
    s = Screen(img, t)
    x0, y0, x1, y1 = t['conferir']['temporada']
    part = s.a[y0:y1, x0:x1]
    m = (light_mask(part) | gold_mask(part)).astype(np.uint8) * 255
    m = np.asarray(Image.fromarray(m).resize(ref.shape[::-1], Image.BILINEAR), dtype=np.float32) / 255
    return float(np.mean(np.abs(m - ref))) < 0.08


def title_reference(img, screens=None):
    t = screens or screen_map()
    s = Screen(img, t)
    x0, y0, x1, y1 = t['conferir']['temporada']
    part = s.a[y0:y1, x0:x1]
    m = (light_mask(part) | gold_mask(part)).astype(np.uint8) * 255
    Image.fromarray(m).save(TITLE)


def read(img, screens=None, labels=None, models=None, learn=True):
    """{temporada, ranqueada: {elo, divisao, pontos, partidas, vitorias_pct}, lendaria: {...}}: what reads; a label
    not in the catalog comes as "elo-N" (learn) or None."""
    t = screens or screen_map()
    labels = labels if labels is not None else Labels()
    models = models if models is not None else load_models()
    s = Screen(img, t)
    T = t['temporada']
    out = {'temporada': None}
    season = s.lines('ouro', T['temporada_y'], label=True)
    if season:
        out['temporada'] = labels.name('temporada', label_shape(season[:1])[0], learn, crop_lines(s, T['temporada_y']))
    for q in QUEUES:
        Q = T[q]
        tier = s.lines('ouro', Q['rotulo_y'], label=True)
        _, division = label_shape(tier)
        bottom = s.last_bands[-1][1] if tier else Q['rotulo_y'][1]
        emblem = emblem_shape(s, q, bottom)
        nums = s.lines('claro', Q['numeros_y'])
        row = {'elo': labels.name('elo', [emblem], learn, crop_tier(s, q, bottom)) if tier and emblem is not None else None,
               'divisao': division, 'pontos': None, 'partidas': None, 'vitorias_pct': None}
        if len(nums) >= 2:
            row['pontos'] = number_lines(nums[-2], models)
            row['partidas'], row['vitorias_pct'] = matches_line(nums[-1], models)
        out[q] = row
    return out


def crop_tier(s, q, label_bottom):
    """The label and the emblem, for the user to name a tier seen for the first time."""
    x0, x1 = s.t['temporada']['coluna_x']
    top = s.t['temporada'][q]['rotulo_y'][0]
    E = s.t['temporada']['emblema_lido']
    bottom = (E['ranqueada_y'] if q == 'ranqueada' else label_bottom + E['lendaria_abaixo_do_rotulo']) + E['raio']
    return Image.fromarray(s.a[top:bottom, x0:x1].astype(np.uint8))


def crop_lines(s, ys):
    x0, x1 = s.t['temporada']['coluna_x']
    return Image.fromarray(s.a[ys[0]:ys[1], x0:x1].astype(np.uint8))


def label_text(row):
    """'Mestre II' from {elo: 'Mestre', divisao: 2}."""
    if not row or not row.get('elo'):
        return None
    d = row.get('divisao')
    return row['elo'] + (' ' + 'I II III IV V'.split()[d - 1] if d else '')


# ---------- training ----------

def train(truth_path):
    """gabarito.json: {"<print>": {"ranqueada": {"pontos": 95, "partidas": 255, "vitorias_pct": 52,
    "elo": "Desafiante"}, "lendaria": {...}, "temporada": "S23"}} (paths relative to the gabarito). The digit models
    from the number lines; the labels named in the catalog."""
    truth = json.load(open(truth_path, encoding='utf-8'))
    base = os.path.dirname(os.path.abspath(truth_path))
    t = screen_map()
    samples = {}
    labels = Labels()
    for name, want in truth.items():
        s = Screen(Image.open(os.path.join(base, name)), t)
        T = t['temporada']
        if want.get('temporada'):
            season = s.lines('ouro', T['temporada_y'], label=True)
            shapes = label_shape(season[:1])[0]
            if shapes and labels.name('temporada', shapes, learn=False) != want['temporada']:
                labels.add('temporada', want['temporada'], shapes)
        for q in QUEUES:
            w = want.get(q)
            if not w:
                continue
            Q = T[q]
            tier = s.lines('ouro', Q['rotulo_y'], label=True)
            bottom = s.last_bands[-1][1] if tier else Q['rotulo_y'][1]
            emblem = emblem_shape(s, q, bottom)
            if w.get('elo') and emblem is not None and labels.name('elo', [emblem], learn=False) != w['elo']:
                labels.add('elo', w['elo'], [emblem])
            nums = s.lines('claro', Q['numeros_y'])
            if len(nums) < 2:
                print('%s %s: sem as linhas dos números' % (name, q))
                continue
            learn_line(samples, nums[-2], [str(w['pontos'])], name + ' ' + q)
            learn_line(samples, nums[-1], [str(w['partidas']), '%d%%' % w['vitorias_pct']], name + ' ' + q)
        # other lines of the same font on the screen (the champions' cards: "60 partida(s) 50%")
        for extra in want.get('linhas', []):
            x0, y0, x1, y1 = extra['caixa']
            m = light_mask(s.a[y0:y1, x0:x1])
            found = bands(m, y0)
            if not found:
                print('%s: nada em %s' % (name, extra['caixa']))
                continue
            b0, b1 = found[0]
            learn_line(samples, m[b0 - y0:b1 - y0], extra['texto'].split(' '), name + ' ' + extra['texto'])
    json.dump({'versao': 2, 'amostras': {ch: [np.round(f, 3).tolist() for f in fs] for ch, fs in sorted(samples.items())}},
              open(MODELS, 'w', encoding='utf-8'))
    print('amostras de %s em %s' % (' '.join('%s:%d' % (ch, len(fs)) for ch, fs in sorted(samples.items())), MODELS))


def learn_line(samples, mask, texts, where):
    """The samples of a line whose words are known: texts = [first word] or [first word, last word] ("partida(s)"
    between them is not learned)."""
    gs, top, h = line_glyphs(mask)
    ws = words(gs, h)
    pairs = [(ws[-1], texts[0])] if len(texts) == 1 else [(ws[0], texts[0]), (ws[-1], texts[-1])]
    for word, text in pairs:
        if len(word) != len(text):
            print('%s: %d glifos para %r' % (where, len(word), text))
            continue
        for ch, g in zip(text, word):
            samples.setdefault(ch, []).append(features(mask, g, top, h))


def rename_readings(old, new):
    """The captures already read (capturas/coletadas/elo/elo.json) take the new name too."""
    path = os.path.join(ROOT, 'capturas', 'coletadas', 'elo', 'elo.json')
    if not os.path.exists(path):
        return
    items = json.load(open(path, encoding='utf-8'))
    for it in items:
        r = it.get('leitura') or {}
        if r.get('temporada') == old:
            r['temporada'] = new
        for q in QUEUES:
            if (r.get(q) or {}).get('elo') == old:
                r[q]['elo'] = new
    json.dump(items, open(path, 'w', encoding='utf-8'), ensure_ascii=False, indent=1)


def reread():
    """Reads again every capture of capturas/coletadas/elo/elo.json from its screenshot (after the models or the
    catalog improved); the app takes the new readings at its next import."""
    folder = os.path.join(ROOT, 'capturas', 'coletadas', 'elo')
    path = os.path.join(folder, 'elo.json')
    if not os.path.exists(path):
        return
    items = json.load(open(path, encoding='utf-8'))
    labels, models, t = Labels(), load_models(), screen_map()
    for it in items:
        f = os.path.join(folder, it.get('arquivo') or '')
        if not os.path.isfile(f):
            continue
        it['leitura'] = read(Image.open(f), t, labels, models, learn=True)
        r = it['leitura']
        print(it['coletado_em'], it['conta'], r.get('temporada'), [label_text(r.get(q)) for q in QUEUES])
    json.dump(items, open(path, 'w', encoding='utf-8'), ensure_ascii=False, indent=1)


def main():
    ap = argparse.ArgumentParser(description='O elo da conta: a tela "Estatísticas da temporada" do perfil.')
    sub = ap.add_subparsers(dest='cmd', required=True)
    r = sub.add_parser('ler')
    r.add_argument('print_')
    t = sub.add_parser('treinar')
    t.add_argument('gabarito')
    sub.add_parser('rotulos')
    sub.add_parser('reler', help='lê de novo todas as prints de capturas/coletadas/elo')
    n = sub.add_parser('nomear')
    n.add_argument('rotulo')
    n.add_argument('nome')
    f = sub.add_parser('referencia', help='o título da tela, de uma print dela (a conferência do coletor)')
    f.add_argument('print_')
    a = ap.parse_args()
    if a.cmd == 'ler':
        print(json.dumps(read(Image.open(a.print_), learn=False), ensure_ascii=False))
    elif a.cmd == 'treinar':
        train(a.gabarito)
    elif a.cmd == 'reler':
        reread()
    elif a.cmd == 'rotulos':
        for t in Labels().items:
            print(t['tipo'], t['nome'], len(t['linhas']))
    elif a.cmd == 'nomear':
        if not Labels().rename(a.rotulo, a.nome):
            sys.exit('não há o rótulo %s' % a.rotulo)
        rename_readings(a.rotulo, a.nome)
    elif a.cmd == 'referencia':
        title_reference(Image.open(a.print_))


if __name__ == '__main__':
    main()
