"""The reader of the end-of-match screens (Rodada 23, part 3): turns a collected match folder
(capturas/coletadas/<AAAA-MM-DD_HHMMSS>/, its manifesto.json says what each file shows) into a compact record,
dados.json, next to the screenshots. Numbers are read with digit models cut from the game's own screenshots (the font
is fixed), not a generic OCR: each glyph of a number is compared with the models of tools/leitor/glifos.json.

  python tools/leitor/ler_print.py ler capturas/coletadas/2026-12-01_020352
  python tools/leitor/ler_print.py graficos                      # only the charts, of the folders read before version 5
  python tools/leitor/ler_print.py ler-tudo                      # every collected folder not read (or read by an older version)
  python tools/leitor/ler_print.py treinar <pasta> <gabarito.json>    # the digit models, from known values

What it reads now: the seven views of the Dados tab (each cell's number and %), the gold and XP difference
charts (minute by minute, by the dots' position), and the bars' tooltips (dicas.py: the damage to and from each
opponent split by type, the kills of each victim, and the labeled numbers). Every value carries its confidence (0..1). Players' names are kept
as the crops' file, never read as text.
"""
import argparse
import datetime
import json
import os
import sys

import numpy as np
import yaml
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import eventos  # noqa: E402
import dicas  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SCREENS = os.path.join(ROOT, 'tools', 'coletor', 'telas.yml')
GLYPHS = os.path.join(HERE, 'glifos.json')
# The charts' axis labels have a font of their own (thinner than the Dados tab's): their own digit models.
CHART_GLYPHS = os.path.join(HERE, 'glifos-grafico.json')
# The three labels above the zero line (2756 x 1268): the top one is 3 steps, the next 2, the last 1.
AXIS_LABELS = ((400, 3), (486, 2), (572, 1))
AXIS_X = (262, 378)
OLDEST = 4    # what ler-tudo does not read again whole: from here on only the charts changed (`graficos`)
VERSION = 5   # 2: the tooltips (dicas.py); 3: the broken "%" and the gold "1"; 4: the "%" in up to 7 pieces, "9.51 1"; 5: the marks under the chart (eventos.py), the curve by the second; ler-tudo reads again older readings
SIZE = (8, 14)


def screens():
    return yaml.safe_load(open(SCREENS, encoding='utf-8'))


def load(path):
    return Image.open(path).convert('RGB')


# ------------------------------------------------------------------ glyphs

def binary(img, threshold=135):
    """Text pixels: the bright ones (white, gray and the gold highlight) on the dark panel."""
    a = np.asarray(img, dtype=np.int16)
    return a.max(axis=2) > threshold


def glyphs(mask):
    """The glyphs of a text line, left to right: (x0, x1, y0, y1) boxes from the columns with ink; and the gaps."""
    cols = mask.any(axis=0)
    out = []
    x = 0
    w = len(cols)
    while x < w:
        if not cols[x]:
            x += 1
            continue
        x0 = x
        while x < w and cols[x]:
            x += 1
        rows = np.nonzero(mask[:, x0:x].any(axis=1))[0]
        if len(rows) and (x - x0) >= 1:
            out.append((x0, x, int(rows[0]), int(rows[-1]) + 1))
    return out


def features(mask, box, line_top, line_h):
    x0, x1, y0, y1 = box
    g = mask[y0:y1, x0:x1].astype(np.float32)
    img = Image.fromarray((g * 255).astype(np.uint8)).resize(SIZE, Image.BILINEAR)
    v = np.asarray(img, dtype=np.float32).ravel() / 255
    shape = np.array([(x1 - x0) / max(1, line_h) * 4, (y1 - y0) / max(1, line_h) * 4, (y0 - line_top) / max(1, line_h) * 4],
                     dtype=np.float32)
    return np.concatenate([v, shape])


def tokens(img, gap=0.55):
    """The glyphs of a cell and its words (runs of glyphs split by gaps of at least `gap` x the line's height: a narrow
    "1" leaves a wide gap that is not a space). Specks (less than a fifth of the line, with nothing after them) go."""
    mask = binary(img)
    gs = glyphs(mask)
    if not gs:
        return mask, [], []
    top = min(g[2] for g in gs)
    bottom = max(g[3] for g in gs)
    h = bottom - top
    while gs and (gs[-1][3] - gs[-1][2]) < 0.2 * h and (gs[-1][1] - gs[-1][0]) < 0.3 * h and len(gs) > 1 and gs[-1][0] - gs[-2][1] > 2:
        gs = gs[:-1]
    gap = max(3, gap * h)
    words = [[gs[0]]]
    for a, b in zip(gs, gs[1:]):
        if b[0] - a[1] >= gap:
            words.append([b])
        else:
            words[-1].append(b)
    return mask, [features(mask, g, top, h) for g in gs], words


class Reader:
    def __init__(self, models):
        self.chars = list(models.keys())
        self.m = np.array([models[c] for c in self.chars], dtype=np.float32)

    def char(self, f, exclude=''):
        d = np.abs(self.m - f).sum(axis=1)
        if exclude:
            d = np.where([c.split('_')[0] in exclude for c in self.chars], np.inf, d)
        i = int(np.argmin(d))
        srt = np.sort(d)
        conf = 1.0 if len(srt) < 2 else float(max(0.0, min(1.0, (srt[1] - srt[0]) / max(1e-6, srt[1]))))
        # several models of one character are "1", "1_1", "1_2"...; a model of two touching glyphs is "77"
        return self.chars[i].split('_')[0], conf

    def text(self, img):
        mask, feats, words = tokens(img)
        if not feats:
            return '', 0.0
        boxes = [b for w in words for b in w]
        top = min(b[2] for b in boxes)
        h = max(b[3] for b in boxes) - top
        out = []
        confs = []
        k = 0
        for w in words:
            s = ''
            pct, pct_conf = self.broken_percent(mask, w, top, h)
            for gi, box in enumerate(w[:len(w) - pct]):
                f = feats[k]
                if f[-1] > 0.5 * 4:
                    # a glyph that starts in the lower half of the line is a separator, never a digit
                    c, conf = '.', 1.0
                elif box[3] - box[2] >= 0.6 * h:
                    # nor is a glyph as tall as the line a separator: the gold "1" of a cell's best read as "." (12 -> ,2)
                    c, conf = self.char(f, exclude='.,')
                else:
                    c, conf = self.char(f)
                if c == '%' and gi > 0 and box[0] - w[gi - 1][1] <= 1 and s and s[-1] != '%':
                    s = s[:-1]   # the "%" broken in two glyphs: the piece stuck to it is no digit nor "k" (36k%)
                s += c
                confs.append(conf)
                k += 1
            if pct:
                s += '%'
                confs.append(pct_conf)
                k += pct
            s = separators(s)
            if '%' in s:
                s = s[:s.index('%') + 1].replace('.%', '%').replace(',%', '%')
            out.append(s)
            if '%' in s:
                break   # nothing comes after the share in a cell
        return ' '.join(out), float(min(confs))

    def broken_percent(self, mask, word, top, h):
        """How many glyphs at the end of a word are one "%" broken by the threshold into 3 to 7 pieces up to 4 px apart,
        one of them a ring shorter than the line (read as ",77" + "1" or "9.k,": 20% -> 20,771, 03/12/2026), and the
        "%"'s confidence; (0, 0) if none. The pieces together are at most as wide as a "%" (1.3 x the line): the most
        pieces that fit, so a "%" in 5 pieces is not cut at 4 (13% -> 13,1,3) nor a "%" in 3 swallows the digit
        before it (10% -> 1%, both 15/12/2026)."""
        if '%' not in self.chars:
            return 0, 0.0
        for n in (7, 6, 5, 4, 3):
            if len(word) <= n:
                continue
            tail = word[-n:]
            if tail[-1][1] - tail[0][0] > 1.3 * h:
                continue
            if any(b[0] - a[1] > 4 for a, b in zip(tail, tail[1:])) or all(b[3] - b[2] >= 0.6 * h for b in tail):
                continue
            box = (tail[0][0], tail[-1][1], min(b[2] for b in tail), max(b[3] for b in tail))
            c, conf = self.char(features(mask, box, top, h))
            if c == '%':
                return n, conf
        return 0, 0.0


def separators(word):
    """The game's number format fixes what a separator is: followed by 3 digits it is the thousands point, by 1 or 2 the
    decimal comma; a separator at the end is a speck."""
    w = word.rstrip('.,')
    out = ''
    for i, ch in enumerate(w):
        if ch in '.,':
            rest = ''
            for c in w[i + 1:]:
                if c.isdigit():
                    rest += c
                else:
                    break
            ch = '.' if len(rest) == 3 else ','
        out += ch
    return out


def number(text):
    """'27.377' -> 27377; '1,1' -> 1.1; '7,5k' -> 7500; None when it is not a number."""
    t = text.strip().replace('%', '')
    mult = 1
    if t.endswith('k'):
        mult = 1000
        t = t[:-1]
    if not t:
        return None
    t = t.replace('.', '').replace(',', '.')
    try:
        return float(t) * mult
    except ValueError:
        return None


# ------------------------------------------------------------------ the Dados tab

def cell_box(sc, view, side, row, col):
    d = sc['estatisticas']['dados']
    layout = d['layouts'][d['visoes'][view]['layout']]
    xs = layout['aliadas' if side == 'a' else 'inimigas']
    x0 = xs[col] - 62
    x1 = (xs[col + 1] - 66) if col + 1 < len(xs) else x0 + (xs[1] - xs[0]) - 6
    y = d['linhas'][row]
    return (x0, y - 36, x1, y - 12)


def read_view(reader, img, sc, view):
    """A Dados view: per player (a1..a5, i1..i5) the cells: text, value, % and confidence."""
    d = sc['estatisticas']['dados']
    layout = d['layouts'][d['visoes'][view]['layout']]
    titles = d['visoes'][view].get('titulos', [])
    sx, sy = img.size[0] / sc['resolucao'][0], img.size[1] / sc['resolucao'][1]
    out = {}
    for side in ('a', 'i'):
        for r in range(5):
            row = []
            for c in range(len(layout['aliadas'])):
                x0, y0, x1, y1 = cell_box(sc, view, side, r, c)
                crop = img.crop((int(x0 * sx), int(y0 * sy), int(x1 * sx), int(y1 * sy)))
                text, conf = reader.text(crop)
                parts = text.split(' ')
                if len(parts) == 2 and not any(q.endswith('%') for q in parts):
                    # a cell holds a number and its share, or one number: two words without a share are one number
                    # whose narrow "1" left a wide gap ("1 1" was 11, 02/12/2026); the separator is decided again on
                    # the whole number ("9.51 1" was 9,511, 15/12/2026)
                    parts = [separators(parts[0] + parts[1])]
                    text = parts[0]
                elif len(parts) > 2 and parts[-1].endswith('%') and all(q == '1' for q in parts[1:-1]):
                    # the same wide gap after a "1" inside the share ("1 1%" was 11%, 03/12/2026)
                    parts = [parts[0], ''.join(parts[1:])]
                    text = ' '.join(parts)
                value = number(parts[0]) if parts and parts[0] else None
                pct = number(parts[1]) if len(parts) > 1 and parts[1].endswith('%') else (number(parts[0]) if parts[0].endswith('%') else None)
                if parts and parts[0].endswith('%') and len(parts) == 1:
                    value = None
                row.append({'coluna': titles[c] if c < len(titles) else c + 1, 'texto': text, 'valor': value, 'pct': pct,
                            'confianca': round(conf, 3)})
            out['%s%d' % (side, r + 1)] = row
    return out


# ------------------------------------------------------------------ the charts

def axis_crop(img, y):
    sx, sy = img.size[0] / 2756, img.size[1] / 1268
    return img.crop((int(AXIS_X[0] * sx), int((y - 17) * sy), int(AXIS_X[1] * sx), int((y + 17) * sy)))


def chart_reader():
    return Reader(json.load(open(CHART_GLYPHS, encoding='utf-8'))) if os.path.exists(CHART_GLYPHS) else None


def chart_scale(reader, img):
    """The top of the axis from its three labels: each one says the step (top / 3, middle / 2, last / 1); the step two of
    them agree on wins (a misread digit in one label does not move the scale), else the top label's."""
    reads = []
    for y, k in AXIS_LABELS:
        text, conf = reader.text(axis_crop(img, y))
        v = number(text)
        reads.append((text, conf, v / k if v else None))
    steps = [r[2] for r in reads if r[2]]
    agreed = [st for st in steps if sum(1 for o in steps if abs(o - st) < 1) >= 2]
    step = agreed[0] if agreed else (reads[0][2] or 2500.0)
    conf = 1.0 if agreed else reads[0][1]
    return 3 * step, ' | '.join(r[0] for r in reads), conf


def read_chart(reader, img, scale_reader=None):
    """The difference chart (gold or XP): the dots minute by minute, the scale by the axis labels (7,5k...)."""
    sx, sy = img.size[0] / 2756, img.size[1] / 1268
    a = np.asarray(img, dtype=np.int16)
    # the plot area and the zero line (2756 x 1268): the four grid steps of the axis are 86 px apart
    x0, x1 = int(390 * sx), int(2360 * sx)
    zero = 656 * sy
    step = 86 * sy
    top, text, conf = chart_scale(scale_reader or chart_reader() or reader, img)
    # the dots: near white pixels in the plot, grouped by column runs
    y0, y1 = eventos.PLOT
    region = a[int(y0 * sy):int(y1 * sy), x0:x1]
    white = (region.min(axis=2) > 225)
    cols = np.nonzero(white.any(axis=0))[0]
    dots = []
    if len(cols):
        run = [cols[0]]
        for c in cols[1:]:
            if c - run[-1] <= 2:
                run.append(c)
            else:
                dots.append(run)
                run = [c]
        dots.append(run)
    values = []
    for run in dots:
        if len(run) < 3:
            continue
        ys = np.nonzero(white[:, run[0]:run[-1] + 1].any(axis=1))[0]
        cy = ys.mean() + y0 * sy
        cx = (run[0] + run[-1]) / 2 + x0
        values.append({'x': float(cx), 'valor': round(float((zero - cy) / step * (top / 3)), 0)})
    values = [v['valor'] for v in values]
    at = eventos.times(eventos.dots(a)) if (sx, sy) == (1, 1) else None
    out = {'escala': top, 'escala_texto': text, 'confianca_escala': round(conf, 3), 'pontos': values}
    if at and len(at) == len(values):
        out['curva'] = [[t, v] for t, v in zip(at, values)]   # every dot with its second
        if at[2] == 60:
            out['pontos'] = values[::2]   # a dot every 30 s (a match under 15 minutes): `pontos` is one a minute everywhere
    return out


# ------------------------------------------------------------------ a folder

def read_charts(folder, files, reader=None):
    """{ouro, exp: the curves; eventos: the marks under them}."""
    out = {}
    for key, stem in (('ouro', '40-grafico-ouro'), ('exp', '41-grafico-exp')):
        name = next((f for f in files if f.startswith(stem)), None)
        if name:
            img = load(os.path.join(folder, name))
            out[key] = read_chart(reader, img)
            marks = eventos.read(img) if key == 'ouro' else None   # the two charts have the same marks
            if marks:
                out['eventos'] = marks
    return out


def reread_charts(folder):
    """Only the charts of a folder read by an older version, in its dados.json; True = there was something to read."""
    path = os.path.join(folder, 'dados.json')
    try:
        old = json.load(open(path, encoding='utf-8'))
        if not OLDEST <= old.get('leitor', 0) < VERSION:
            return False
        charts = read_charts(folder, sorted(os.listdir(folder)))
    except (OSError, ValueError):
        return False
    if charts:   # the screenshots are kept for 60 days: without them the old reading stays
        old['graficos'] = charts
    old['leitor'] = VERSION
    json.dump(old, open(path, 'w', encoding='utf-8'), ensure_ascii=False, indent=1)
    return bool(charts)


def read_folder(folder, reader=None):
    sc = screens()
    reader = reader or Reader(json.load(open(GLYPHS, encoding='utf-8')))
    manifest = json.load(open(os.path.join(folder, 'manifesto.json'), encoding='utf-8'))
    out = {'pasta': os.path.basename(os.path.normpath(folder)), 'leitor': VERSION, 'lido_em': datetime.datetime.now().isoformat(timespec='seconds'),
           'coletado_em': manifest.get('coletado_em'), 'data_hora': manifest.get('data_hora'), 'tipo': manifest.get('tipo'), 'dados': {}, 'graficos': {}, 'recortes': {}, 'avisos': []}
    files = {f['arquivo']: f for f in manifest.get('arquivos', []) if f.get('arquivo')}
    for i, view in enumerate(sc['estatisticas']['dados']['visoes']):
        name = next((f for f in files if f.startswith('10-dados-%d-%s' % (i, view))), None)
        if name is None:
            out['avisos'].append('falta a visão ' + view)
            continue
        out['dados'][view] = read_view(reader, load(os.path.join(folder, name)), sc, view)
    tips = dicas.load_models()
    if tips:
        name = next((f for f in files if f.startswith('10-dados-0')), None)
        out['dicas'], warnings = dicas.read_tips(folder, files, out['dados'], dicas.TipReader(Reader(tips)),
                                                 load(os.path.join(folder, name)) if name else None)
        out['avisos'] += warnings
    out['graficos'] = read_charts(folder, files, reader)
    # what is kept as crops (read later, or by a person): the scoreboard, the runes and items, the tooltips
    for f in files:
        if f.startswith(('01-', '11-', '20-', '30-')):
            out['recortes'].setdefault(f.split('-')[0], []).append(f)
    low = [(v, k, c['coluna']) for v, rows in out['dados'].items() for k, cells in rows.items() for c in cells if c['confianca'] < 0.2 and c['texto']]
    if low:
        out['avisos'].append('%d células com confiança baixa' % len(low))
    # what partida.py added from the other screens (the loadout, the Item and Rune tabs' numbers) stays
    path = os.path.join(folder, 'dados.json')
    if os.path.exists(path):
        old = json.load(open(path, encoding='utf-8'))
        for key in ('equipamento', 'estatisticas', 'estatisticas_leitor'):
            if key in old:
                out[key] = old[key]
    json.dump(out, open(path, 'w', encoding='utf-8'), ensure_ascii=False, indent=1)
    return out


# ------------------------------------------------------------------ uploaded screenshots

REFS = os.path.join(ROOT, 'tools', 'coletor', 'referencias')
SUBTITLE = (296, 66, 600, 96)   # under "ESTATÍSTICAS": Comparação de atributo | Runa | Item | Gráfico | Progresso


def similar(img, ref_path, box):
    if not os.path.exists(ref_path):
        return 999.0
    ref = Image.open(ref_path).convert('L')
    sx, sy = img.size[0] / 2756, img.size[1] / 1268
    part = img.crop((int(box[0] * sx), int(box[1] * sy), int(box[2] * sx), int(box[3] * sy))).convert('L').resize(ref.size)
    return float(np.mean(np.abs(np.asarray(part, dtype=np.float32) - np.asarray(ref, dtype=np.float32))))


def tab_refs(folder):
    """The references of the Estatísticas tabs' subtitles, cut from a collected folder (once)."""
    os.makedirs(REFS, exist_ok=True)
    for tab, stem in (('dados', '10-dados-0'), ('runa', '20-runa'), ('item', '30-item'), ('grafico', '40-grafico')):
        name = next((f for f in sorted(os.listdir(folder)) if f.startswith(stem)), None)
        if name:
            img = load(os.path.join(folder, name))
            sx, sy = img.size[0] / 2756, img.size[1] / 1268
            img.crop((int(SUBTITLE[0] * sx), int(SUBTITLE[1] * sy), int(SUBTITLE[2] * sx), int(SUBTITLE[3] * sy))).save(
                os.path.join(REFS, 'aba-%s.png' % tab))
    print('referências das abas salvas em', REFS)


def identify(folder):
    """Uploaded screenshots: which screen each one is (the scoreboard, a Dados view, Runa, Item, a chart), named and
    listed in a manifesto.json as the collector would, so the same reading applies."""
    sc = screens()
    files = []
    counts = {}
    for name in sorted(os.listdir(folder)):
        if not name.lower().endswith(('.png', '.jpg', '.jpeg', '.webp')) or name.startswith(('0', '1', '2', '3', '4')) and '-' in name[:4]:
            continue
        img = load(os.path.join(folder, name))
        what = None
        if similar(img, os.path.join(REFS, 'estatisticas.png'), sc['conferir']['estatisticas']) < 30:
            tabs = {t: similar(img, os.path.join(REFS, 'aba-%s.png' % t), SUBTITLE) for t in ('dados', 'runa', 'item', 'grafico')}
            tab = min(tabs, key=tabs.get)
            if tab == 'dados':
                views = {v: similar(img, os.path.join(REFS, 'visao-%s.png' % v), sc['estatisticas']['dados']['rotulo'])
                         for v in sc['estatisticas']['dados']['visoes']}
                v = min(views, key=views.get)
                idx = list(sc['estatisticas']['dados']['visoes']).index(v)
                what = ('10-dados-%d-%s' % (idx, v), 'Dados, visão ' + v)
            elif tab == 'grafico':
                n = counts.get('g', 0)
                counts['g'] = n + 1
                what = ('40-grafico-ouro' if n == 0 else '41-grafico-exp', 'gráfico (o primeiro enviado é lido como o de ouro)')
            else:
                n = counts.get(tab, 0) + 1
                counts[tab] = n
                what = ('%s-%s-a%d' % ('20' if tab == 'runa' else '30', tab, n), 'aba ' + tab)
        elif similar(img, os.path.join(REFS, 'partida.png'), sc['conferir']['partida']) < 30:
            what = ('01-placar', 'placar da partida')
        if what is None:
            files.append({'arquivo': name, 'mostra': 'tela não reconhecida'})
            continue
        ext = os.path.splitext(name)[1].lower()
        target = what[0] + ext
        os.replace(os.path.join(folder, name), os.path.join(folder, target))
        files.append({'arquivo': target, 'mostra': what[1], 'enviada_como': name})
    manifest = {'coletado_em': datetime.datetime.now().isoformat(timespec='seconds'), 'origem': 'prints enviadas', 'arquivos': files}
    json.dump(manifest, open(os.path.join(folder, 'manifesto.json'), 'w', encoding='utf-8'), ensure_ascii=False, indent=1)
    return manifest


# ------------------------------------------------------------------ training

def train(folder, truth_path):
    """The digit models from a folder and its known values: {"vista": {"a1": ["27.377 25%", ...], ...}, "graficos": ...}."""
    sc = screens()
    truth = json.load(open(truth_path, encoding='utf-8'))
    acc = {}
    used = 0
    skipped = 0
    for i, view in enumerate(sc['estatisticas']['dados']['visoes']):
        if view not in truth:
            continue
        path = next((os.path.join(folder, f) for f in os.listdir(folder) if f.startswith('10-dados-%d-%s' % (i, view))), None)
        img = load(path)
        sx, sy = img.size[0] / sc['resolucao'][0], img.size[1] / sc['resolucao'][1]
        for key, cells in truth[view].items():
            side, r = key[0], int(key[1:]) - 1
            for c, text in enumerate(cells):
                if text is None:
                    continue
                x0, y0, x1, y1 = cell_box(sc, view, side, r, c)
                _, feats, words = tokens(img.crop((int(x0 * sx), int(y0 * sy), int(x1 * sx), int(y1 * sy))))
                chars = text.replace(' ', '')
                if len(feats) != len(chars) or len(words) != len(text.split(' ')):
                    skipped += 1
                    continue
                used += 1
                for ch, f in zip(chars, feats):
                    acc.setdefault(ch, []).append(f)
    for key, text in truth.get('graficos', {}).items():
        path = next((os.path.join(folder, f) for f in os.listdir(folder) if f.startswith(key)), None)
        img = load(path)
        sx, sy = img.size[0] / 2756, img.size[1] / 1268
        _, feats, _ = tokens(img.crop((int(290 * sx), int(385 * sy), int(380 * sx), int(415 * sy))))
        if len(feats) == len(text):
            for ch, f in zip(text, feats):
                acc.setdefault(ch, []).append(f)
    models = {ch: np.mean(fs, axis=0).round(4).tolist() for ch, fs in sorted(acc.items())}
    json.dump(models, open(GLYPHS, 'w', encoding='utf-8'))
    print('modelos de %d caracteres (%s), de %d células; %d puladas (a segmentação não bateu com o gabarito)'
          % (len(models), ''.join(models), used, skipped))


def train_chart(folder, truth_path):
    """The axis font's models: {"<crop file>": "10,5k", ...} with the crops of the axis labels (axis_crop)."""
    truth = json.load(open(truth_path, encoding='utf-8'))
    acc = {}
    for name, text in truth.items():
        _, feats, _ = tokens(load(os.path.join(folder, name)))
        if len(feats) != len(text):
            print('pulei', name, len(feats), text)
            continue
        for ch, f in zip(text, feats):
            acc.setdefault(ch, []).append(f)
    models = {ch: np.mean(fs, axis=0).round(4).tolist() for ch, fs in sorted(acc.items())}
    json.dump(models, open(CHART_GLYPHS, 'w', encoding='utf-8'))
    print('modelos do eixo: %s' % ''.join(models))


def stale(folder):
    """A folder to read: never read, or read by an older version of the reader."""
    path = os.path.join(folder, 'dados.json')
    if not os.path.exists(path):
        return True
    try:
        return json.load(open(path, encoding='utf-8')).get('leitor', 0) < OLDEST
    except ValueError:
        return True


def main():
    ap = argparse.ArgumentParser(description='Leitor das telas do fim da partida (Rodada 23).')
    sub = ap.add_subparsers(dest='cmd', required=True)
    r = sub.add_parser('ler')
    r.add_argument('pasta')
    sub.add_parser('ler-tudo')
    sub.add_parser('graficos')
    i = sub.add_parser('identificar', help='prints enviadas: reconhece cada tela, escreve o manifesto e lê')
    i.add_argument('pasta')
    ra = sub.add_parser('referencias-abas', help='as referências das abas de Estatísticas, de uma pasta coletada')
    ra.add_argument('pasta')
    tg = sub.add_parser('treinar-grafico', help='os dígitos do eixo dos gráficos, de recortes e do gabarito')
    tg.add_argument('pasta')
    tg.add_argument('gabarito')
    t = sub.add_parser('treinar')
    t.add_argument('pasta')
    t.add_argument('gabarito')
    a = ap.parse_args()
    if a.cmd == 'treinar':
        train(a.pasta, a.gabarito)
    elif a.cmd == 'graficos':
        from multiprocessing import Pool
        base = os.path.join(ROOT, 'capturas', 'coletadas')
        with Pool(max(1, min(4, (os.cpu_count() or 2) // 2))) as pool:
            print('gráficos lidos de novo: %d' % sum(pool.map(reread_charts, [os.path.join(base, d) for d in sorted(os.listdir(base))], chunksize=4)))
    elif a.cmd == 'referencias-abas':
        tab_refs(a.pasta)
    elif a.cmd == 'identificar':
        m = identify(a.pasta)
        out = read_folder(a.pasta)
        print(json.dumps({'pasta': out['pasta'], 'telas': [f['mostra'] for f in m['arquivos']], 'avisos': out['avisos']}, ensure_ascii=False))
    elif a.cmd == 'ler':
        out = read_folder(a.pasta)
        print(json.dumps({'pasta': out['pasta'], 'avisos': out['avisos'], 'visoes': list(out['dados'])}, ensure_ascii=False))
    else:
        base = os.path.join(ROOT, 'capturas', 'coletadas')
        reader = Reader(json.load(open(GLYPHS, encoding='utf-8')))
        for name in sorted(os.listdir(base)):
            folder = os.path.join(base, name)
            # "titulos" holds the Dados columns' titles (coletor.py titulos), not a match
            if name != 'titulos' and os.path.isfile(os.path.join(folder, 'manifesto.json')) and stale(folder):
                try:
                    out = read_folder(folder, reader)
                    print('lida:', name, out['avisos'])
                except Exception as e:  # a broken folder does not stop the others
                    print('falhou:', name, e)


if __name__ == '__main__':
    sys.exit(main())
