"""Rodada 24, parts 1 and 3: what the end screens say about the match itself, for the batch import and the confirmation.

  - the result: the scoreboard's title is red for DERROTA and blue for VITÓRIA (read by its color, not its letters);
  - who the user is: the scoreboard marks the profile's player (the collector opens the user's profile) with a yellow
    bar on the left of the row; the user's team is always the left one;
  - the ten portraits: cropped from the Dados view (where dicas.py already finds them) into `<pasta>/retratos/a1.png`...
    for the confirmation screen, and matched against two libraries:
      * the references the user confirmed (`capturas/retratos/`, one crop per confirmed player: a skin is learned the
        first time it is confirmed), the stronger one;
      * the champions' default icons of the seed (`seed/campeoes/`), which only recognize the default skin.
    A field is suggested only when the closest reference is near enough (or clearly ahead of the second one); the three
    closest are always given as options;
  - each player's loadout (part 3), by the icons against the seed's: the items of the side columns of the Item tab
    (`30-item-*`, every player's end items in one screen), the keystone and four runes of the Rune tab's side columns
    (`20-runa-*`) and the two summoner spells of the scoreboard. A stack count drawn over an item (552, 700) only
    raises its distance a little; an empty slot is far from every item. That count is read too (acumulos.py: the
    health Coração de Aço gave, a Mejai's stacks...) as the item's `acumulos`. The numbers the same two tabs show in their
    middle panel (what each item and rune did) are estatisticas.py's, kept beside the loadout, each counted item with
    its icon's count as `icone`.

  python tools/leitor/partida.py lote <pasta> [<pasta> ...]     # one JSON line per folder: result, user, suggestions
  python tools/leitor/partida.py ensinar <pasta> '{"a1": "Ornn", ...}'   # the confirmed champions become references
  python tools/leitor/partida.py ensinar-lote @pedido.json       # {pasta: {"a1": "Ornn", ...}, ...}: several folders at once
  python tools/leitor/partida.py grupos @pedido.json             # the unconfirmed portraits in groups of the same face

A JSON argument may come as `@arquivo` (the app passes them so: Windows' command line loses the quotes).
"""
import argparse
import json
import os
import shutil
import sys

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import acumulos  # noqa: E402
import dicas  # noqa: E402
import estatisticas  # noqa: E402

STATS_MODELS = estatisticas.load_models()
STATS_IMPRINT = estatisticas.imprint()
STACK_MODELS = acumulos.load_models()


def bare(gear):
    """The loadout without the numbers over the icons (what the Item and Rune tabs' reading depends on)."""
    return {k: {kind: [{n: v for n, v in i.items() if n != 'acumulos'} if isinstance(i, dict) else i for i in rows]
                for kind, rows in (g or {}).items()} for k, g in (gear or {}).items()}


def counted(folder, gear):
    """The Item and Rune tabs' numbers of a folder: the kept ones when read with the same imprint and the same loadout
    (the names come from it), else read now."""
    path = os.path.join(folder, 'dados.json')
    if os.path.exists(path):
        d = json.load(open(path, encoding='utf-8'))
        if d.get('estatisticas_leitor') == STATS_IMPRINT and bare(d.get('equipamento')) == bare(gear) and 'estatisticas' in d:
            return with_icons(d['estatisticas'], gear)
    return with_icons(estatisticas.read_folder(folder, gear, STATS_MODELS), gear)


def with_icons(stats, gear):
    """Each counted item gets the number over its icon in the side column (`icone`, acumulos.py), when one was read:
    the first item of the same name in the player's loadout that has one."""
    for k, st in (stats or {}).items():
        side = [i for i in (gear or {}).get(k, {}).get('itens', []) if isinstance(i, dict) and 'acumulos' in i]
        for it in st.get('itens', []) if isinstance(st, dict) else []:
            it.pop('icone', None)
            for i in side:
                if i.get('nome') == it.get('nome'):
                    it['icone'] = i['acumulos']
                    side.remove(i)
                    break
    return stats

ROOT = os.path.dirname(os.path.dirname(HERE))
LIBRARY = os.path.join(ROOT, 'capturas', 'retratos')
INDEX = os.path.join(LIBRARY, 'indice.json')
SEED = os.path.join(ROOT, 'backend', 'src', 'main', 'resources', 'seed')
ICONS = os.path.join(SEED, 'campeoes')
KEYS = ['a1', 'a2', 'a3', 'a4', 'a5', 'i1', 'i2', 'i3', 'i4', 'i5']

# the scoreboard (2756 x 1268): the title's box, the yellow bar's columns and the five rows' middles
TITLE = (1180, 55, 1580, 125)
BAR_X = (214, 230)
ROW_Y = (262, 432, 600, 770, 938)
# the cut of a suggestion: a confirmed reference (the same skin) is close; a default icon only for the default skin
REF_CUT = 0.30
ICON_CUT = 0.35
ICON_FAR = 0.60     # past ICON_CUT, an icon is suggested only below this and clearly ahead of the second champion
ICON_GAP = 0.15
CROP = 124          # the saved portrait: twice the Dados view's radius

# the loadout (2756 x 1268): the side columns' rows, the item slots, the rune circles, the scoreboard's spells
SIDE_ROWS = (280, 455, 630, 805, 980)
ITEM_X = {'a': 365, 'i': 2280}      # the first slot's left edge; slots every 51 px, 41 px wide
ITEM_STEP, ITEM_SIZE, ITEM_SLOTS = 51, 41, 6
RUNE_X = {'a': (390, 450, 504, 558, 614), 'i': (2299, 2357, 2411, 2465, 2520)}   # keystone, then the four runes
RUNE_R = (30, 25, 25, 25, 25)
SPELL_X = {'a': 754, 'i': 1882}
SPELL_Y = (270, 440, 610, 780, 950)  # the first spell; the second 66 px below
SPELL_GAP = 66
ITEM_CUT, ITEM_FAR, ITEM_GAP = 0.55, 0.72, 0.10
# the review screen's groups: crops of the same view, so the same champion and skin are at most ~0.12 apart and two
# champions at least ~0.5 (measured on 120 confirmed players); a group is suggested from a confirmed portrait under REF_CUT
GROUP_CUT = 0.25
RUNE_CUT = 0.60
SPELL_CUT = 0.60


def screen(folder, prefix):
    """The folder's screen whose file name starts with `prefix` (the collector's names; sent prints are renamed so)."""
    names = sorted(f for f in os.listdir(folder) if f.startswith(prefix) and f.lower().endswith(('.webp', '.png', '.jpg', '.jpeg')))
    return Image.open(os.path.join(folder, names[0])).convert('RGB') if names else None


def scoreboard(img):
    """(result, user's key) from the scoreboard: 'vitoria' | 'derrota' | None, 'a1'..'a5' | None."""
    if img is None:
        return None, None
    a = np.asarray(img, dtype=np.float32)
    sx, sy = img.size[0] / 2756, img.size[1] / 1268
    t = a[int(TITLE[1] * sy):int(TITLE[3] * sy), int(TITLE[0] * sx):int(TITLE[2] * sx)]
    bright = t[t.sum(axis=2) > 300]
    result = None
    if len(bright) > 500:
        r, _, b = bright.mean(axis=0)
        result = 'derrota' if r > b + 50 else 'vitoria' if b > r + 50 else None
    bars = []
    for y in ROW_Y:
        band = a[int((y - 20) * sy):int((y + 20) * sy), int(BAR_X[0] * sx):int(BAR_X[1] * sx)]
        yellow = (band[..., 0] > 180) & (band[..., 1] > 120) & (band[..., 2] < 120)
        bars.append(float(yellow.mean()))
    best = int(np.argmax(bars))
    me = 'a%d' % (best + 1) if bars[best] > 0.3 and sorted(bars)[-2] < 0.1 else None
    return result, me


def crops(view):
    """The ten portraits of the Dados view, CROP x CROP: {'a1': Image, ...}."""
    sx, sy = view.size[0] / 2756, view.size[1] / 1268
    out = {}
    for side in 'ai':
        for n, y in enumerate(dicas.PORTRAIT_Y):
            cx, cy, r = dicas.PORTRAIT_X[side] * sx, y * sy, dicas.PORTRAIT_R * min(sx, sy)
            box = tuple(int(round(v)) for v in (cx - r, cy - r, cx + r, cy + r))
            out['%s%d' % (side, n + 1)] = view.crop(box).resize((CROP, CROP), Image.BILINEAR)
    return out


def variants(img):
    """A portrait's faces at the scales and shifts dicas.py compares (a crop of CROP x CROP, centered)."""
    w, h = img.size
    return np.stack(dicas.face_set(img, w / 2, h / 2, min(w, h) / 2))


def center(img):
    w, h = img.size
    return dicas.face(img, w / 2, h / 2, min(w, h) / 2)


def load_index():
    if os.path.exists(INDEX):
        return json.load(open(INDEX, encoding='utf-8'))
    return {}


def save_index(idx):
    os.makedirs(LIBRARY, exist_ok=True)
    json.dump(idx, open(INDEX, 'w', encoding='utf-8'), ensure_ascii=False, indent=1, sort_keys=True)


def references():
    """[(champion, face)] of the confirmed portraits."""
    out = []
    for key, ref in load_index().items():
        path = os.path.join(LIBRARY, ref['arquivo'])
        if os.path.exists(path):
            out.append((ref['campeao'], center(Image.open(path).convert('RGB'))))
    return out


def icons():
    """[(champion, faces)] of the seed's default icons (the same scales and shifts as the tooltips' portraits)."""
    manifest = json.load(open(os.path.join(ICONS, 'manifest.json'), encoding='utf-8'))
    out = []
    for name, f in sorted(manifest.items()):
        path = os.path.join(ICONS, f)
        if os.path.exists(path):
            out.append((name, variants(Image.open(path).convert('RGB'))))
    return out


def distances(query, library):
    """{champion: distance} of a portrait's variants to a library [(champion, face or faces)]: the closest pair."""
    out = {}
    for name, faces in library:
        f = faces if faces.ndim == 4 else faces[None]
        d = float(np.min(np.mean(np.abs(query[:, None] - f[None]), axis=(2, 3, 4))))
        if name not in out or d < out[name]:
            out[name] = d
    return out


def suggest(portrait, refs, icon_lib):
    """The suggestion of one portrait: {campeao, distancia, fonte, opcoes: [3 closest]} (campeao None under the cut)."""
    # a reference is a crop of the same view: the portrait's variants against it; an icon has its own variants
    q = np.concatenate([center(portrait)[None], variants(portrait)])
    near = [(d, n, 'referencia') for n, d in distances(q, refs).items()]
    near += [(d, n, 'icone') for n, d in distances(center(portrait)[None], icon_lib).items()]
    best = {}
    for d, n, src in sorted(near):
        best.setdefault(n, (d, n, src))
    ranked = sorted(best.values())
    options = [{'campeao': n, 'distancia': round(d, 3), 'fonte': src} for d, n, src in ranked[:3]]
    out = {'campeao': None, 'distancia': None, 'fonte': None, 'opcoes': options}
    if not ranked:
        return out
    d, n, src = ranked[0]
    second = ranked[1][0] if len(ranked) > 1 else 9.0
    ok = d <= REF_CUT if src == 'referencia' else (d <= ICON_CUT or (d <= ICON_FAR and second - d >= ICON_GAP))
    if ok:
        out.update(campeao=n, distancia=round(d, 3), fonte=src)
    return out


def vec(img):
    v = np.asarray(img.resize((16, 16), Image.BILINEAR), dtype=np.float32)
    v = v - v.mean(axis=(0, 1))
    return v / (v.std() + 1e-6)


def icon_library():
    """The seed's icons as small normalized vectors: {'itens': (names, array), 'runas': ..., 'feiticos': ...}."""
    out = {}
    items = json.load(open(os.path.join(SEED, 'icones', 'manifest.json'), encoding='utf-8'))
    names, vs = [], []
    for name, f in items.items():
        ic = Image.open(os.path.join(SEED, 'icones', f)).convert('RGB')
        w = ic.size[0]
        for inset in (0.0, 0.05, 0.1):
            k = int(w * inset)
            names.append(name)
            vs.append(vec(ic.crop((k, k, w - k, w - k))))
    out['itens'] = (names, np.stack(vs))
    runes = json.load(open(os.path.join(SEED, 'runas', 'manifest.json'), encoding='utf-8'))
    names, vs = [], []
    for name, f in runes.items():
        if 'cinza' in f or f.startswith('arvore'):
            continue
        ic = Image.open(os.path.join(SEED, 'runas', f)).convert('RGB')
        w = ic.size[0]
        names.append(name)
        vs.append(vec(ic.crop((int(w * 0.146), int(w * 0.146), int(w * 0.854), int(w * 0.854)))))
    out['runas'] = (names, np.stack(vs))
    import yaml  # noqa: E402 (only the spells' names need the seed's YAML)
    spells = yaml.safe_load(open(os.path.join(SEED, 'feiticos_7_3h.yml'), encoding='utf-8'))
    table = spells.get('feiticos', spells)
    names, vs = [], []
    for name, d in table.items():
        f = (d or {}).get('icone') if isinstance(d, dict) else None
        if f and os.path.exists(os.path.join(SEED, 'feiticos', f)):
            ic = Image.open(os.path.join(SEED, 'feiticos', f)).convert('RGB')
            w = ic.size[0]
            names.append(name)
            vs.append(vec(ic.crop((int(w * 0.1), int(w * 0.1), int(w * 0.9), int(w * 0.9)))))
    out['feiticos'] = (names, np.stack(vs))
    return out


def nearest(lib, queries):
    """The closest name to any of the query vectors, its distance and the second name's distance."""
    names, L = lib
    best = {}
    for q in queries:
        d = np.mean(np.abs(L - q), axis=(1, 2, 3))
        for n, x in zip(names, d):
            if n not in best or x < best[n]:
                best[n] = float(x)
    ranked = sorted(best.items(), key=lambda kv: kv[1])
    return ranked[0][0], ranked[0][1], ranked[1][1] if len(ranked) > 1 else 9.0


def read_items(img, libs):
    """{player: [{nome, distancia, acumulos}]} from the Item tab's side columns (slots in order; empty slots left out;
    `acumulos` only where a number is drawn over the icon, None when it is there but unread)."""
    sx, sy = img.size[0] / 2756, img.size[1] / 1268
    a = np.asarray(img, dtype=np.float32)
    at_size = a if img.size == (2756, 1268) else acumulos.screen_array(img)
    out = {}
    for side in 'ai':
        for n, y in enumerate(SIDE_ROWS):
            row = []
            for k in range(ITEM_SLOTS):
                x = ITEM_X[side] + ITEM_STEP * k
                box = [int(round(v)) for v in (x * sx, (y - 20) * sy, (x + ITEM_SIZE) * sx, (y + 21) * sy)]
                if a[box[1]:box[3], box[0]:box[2]].std() < 25:
                    continue
                qs = [vec(img.crop((box[0] + i, box[1] + i, box[2] - i, box[3] - i))) for i in (2, 4, 6)]
                name, d, second = nearest(libs['itens'], qs)
                if d <= ITEM_CUT or (d <= ITEM_FAR and second - d >= ITEM_GAP):
                    item = {'nome': name, 'distancia': round(d, 3)}
                    # the number drawn over the icon (health gained, stacks...): None = there but unread
                    n_over = acumulos.read_slot(at_size, *acumulos.slot_origin('%s%d' % (side, n + 1), k), STACK_MODELS)
                    if n_over is not False:
                        item['acumulos'] = n_over
                    row.append(item)
            out['%s%d' % (side, n + 1)] = row
    return out


def circle_queries(img, x, y, r, sx, sy, shifts):
    out = []
    for dy in shifts:
        for dx in (-3, 0, 3):
            cx, cy, rr = (x + dx) * sx, (y + dy) * sy, r * min(sx, sy)
            out.append(vec(img.crop((int(cx - rr), int(cy - rr), int(cx + rr), int(cy + rr)))))
    return out


def read_runes(img, libs):
    """{player: [keystone, rune, rune, rune, rune]} from the Rune tab's side columns (None where unsure)."""
    sx, sy = img.size[0] / 2756, img.size[1] / 1268
    out = {}
    for side in 'ai':
        for n, y in enumerate(SIDE_ROWS):
            row = []
            for x, r in zip(RUNE_X[side], RUNE_R):
                # the seed's icons are the rune's whole circle; the crop is the inner 70% of the screen's circle
                name, d, _ = nearest(libs['runas'], circle_queries(img, x, y, r * 0.708, sx, sy, (0, 3, 6, 9)))
                row.append({'nome': name, 'distancia': round(d, 3)} if d <= RUNE_CUT else None)
            out['%s%d' % (side, n + 1)] = row
    return out


def read_spells(img, libs):
    """{player: [spell, spell]} from the scoreboard (None where unsure)."""
    sx, sy = img.size[0] / 2756, img.size[1] / 1268
    out = {}
    for side in 'ai':
        for n, y in enumerate(SPELL_Y):
            row = []
            for yy in (y, y + SPELL_GAP):
                qs = []
                for dy in (-4, -2, 0, 2):
                    for dx in (-2, 0, 2):
                        cx, cy, rr = (SPELL_X[side] + dx) * sx, (yy + dy) * sy, 20 * min(sx, sy)
                        qs.append(vec(img.crop((int(cx - rr), int(cy - rr), int(cx + rr), int(cy + rr)))))
                name, d, _ = nearest(libs['feiticos'], qs)
                row.append({'nome': name, 'distancia': round(d, 3)} if d <= SPELL_CUT else None)
            out['%s%d' % (side, n + 1)] = row
    return out


def loadout(folder, libs):
    """Every player's end items, runes and spells: {a1: {itens, runas, feiticos}, ...} (a screen missing: left out)."""
    out = {k: {} for k in KEYS}
    for key, prefix, reader in (('itens', '30-item-', read_items), ('runas', '20-runa-', read_runes), ('feiticos', '01-', read_spells)):
        img = screen(folder, prefix)
        if img is None:
            continue
        for k, v in reader(img, libs).items():
            out[k][key] = v
    return out


def write_loadout(folder, gear, stats=None):
    """Keeps the loadout in the folder's dados.json (`equipamento`), where the app reads each player's numbers, and
    what the Item and Rune tabs counted for each of them (`estatisticas`, estatisticas.py)."""
    path = os.path.join(folder, 'dados.json')
    if not os.path.exists(path):
        return
    d = json.load(open(path, encoding='utf-8'))
    d['equipamento'] = gear
    if stats is not None:
        d['estatisticas'] = stats
        d['estatisticas_leitor'] = STATS_IMPRINT
    json.dump(d, open(path, 'w', encoding='utf-8'), ensure_ascii=False, indent=1)


def folder_summary(folder, refs, icon_lib, libs=None):
    """What the batch import needs from a folder: result, user, the portraits' files and suggestions, the loadout."""
    result, me = scoreboard(screen(folder, '01-'))
    out = {'pasta': os.path.relpath(os.path.abspath(folder), ROOT).replace('\\', '/'), 'resultado': result, 'meu': me,
           'retratos': {}, 'sugestoes': {}}
    view = screen(folder, '10-dados-0')
    if view is None:
        out['aviso'] = 'falta a visão geral de Dados (os retratos)'
        return out
    os.makedirs(os.path.join(folder, 'retratos'), exist_ok=True)
    for key, img in crops(view).items():
        img.save(os.path.join(folder, 'retratos', key + '.png'))
        out['retratos'][key] = out['pasta'] + '/retratos/' + key + '.png'
        out['sugestoes'][key] = suggest(img, refs, icon_lib)
    if libs is not None:
        out['equipamento'] = loadout(folder, libs)
        try:
            stats = counted(folder, out['equipamento'])
        except Exception as e:  # the numbers never stop the import
            stats = None
            out['aviso'] = 'os números das abas Item e Runa não foram lidos: %s' % e
        write_loadout(folder, out['equipamento'], stats)
    return out


def slug(name):
    s = ''.join(c.lower() if c.isalnum() else '-' for c in name)
    return '-'.join(p for p in s.split('-') if p) or 'campeao'


def teach(folder, champions):
    """The confirmed champions of a folder become references (replacing that folder's earlier ones: a correction
    corrects the reference too). A player left blank keeps no reference."""
    folder = os.path.abspath(folder)
    rel = os.path.relpath(folder, ROOT).replace('\\', '/')
    view = screen(folder, '10-dados-0')
    if view is None:
        return {'ensinadas': 0}
    idx = load_index()
    shots = crops(view)
    n = 0
    for key in KEYS:
        ref_key = rel + '/' + key
        old = idx.pop(ref_key, None)
        if old and os.path.exists(os.path.join(LIBRARY, old['arquivo'])):
            os.remove(os.path.join(LIBRARY, old['arquivo']))
        name = (champions.get(key) or '').strip()
        if not name:
            continue
        f = '%s/%s_%s.png' % (slug(name), os.path.basename(folder), key)
        os.makedirs(os.path.join(LIBRARY, slug(name)), exist_ok=True)
        shots[key].save(os.path.join(LIBRARY, f))
        idx[ref_key] = {'campeao': name, 'arquivo': f}
        n += 1
    save_index(idx)
    return {'ensinadas': n, 'referencias': len(idx)}


def group(pending, confirmed):
    """The unconfirmed portraits [{ref, arquivo}] in groups of the same face (single link under GROUP_CUT), each with
    the confirmed champion its portraits are closest to [{campeao, arquivo}]: {grupos: [{membros, sugestao, opcoes}]}."""
    def faces(rows):
        return np.stack([center(Image.open(r['arquivo']).convert('RGB')).ravel() for r in rows]) if rows else np.zeros((0, 768), np.float32)
    P, C = faces(pending), faces(confirmed)
    n = len(P)
    parent = list(range(n))

    def root(i):
        while parent[i] != i:
            parent[i] = parent[parent[i]]
            i = parent[i]
        return i
    for i in range(n):
        d = np.mean(np.abs(P[i + 1:] - P[i]), axis=1)
        for j in np.nonzero(d <= GROUP_CUT)[0]:
            a, b = root(i), root(i + 1 + int(j))
            if a != b:
                parent[b] = a
    groups = {}
    for i in range(n):
        groups.setdefault(root(i), []).append(i)
    out = []
    for members in groups.values():
        best = {}
        if len(C):
            d = np.min(np.stack([np.mean(np.abs(C - P[i]), axis=1) for i in members]), axis=0)
            for k, x in enumerate(d):
                name = confirmed[k]['campeao']
                best[name] = min(best.get(name, 9.0), float(x))
        ranked = sorted(best.items(), key=lambda kv: kv[1])
        sug = {'campeao': ranked[0][0], 'distancia': round(ranked[0][1], 3)} if ranked and ranked[0][1] <= REF_CUT else None
        out.append({'membros': [pending[i]['ref'] for i in members], 'sugestao': sug,
                    'opcoes': [{'campeao': c, 'distancia': round(x, 3)} for c, x in ranked[:3]]})
    out.sort(key=lambda g: -len(g['membros']))
    return {'grupos': out}


def json_arg(text):
    """A JSON argument, or `@file` holding it."""
    if text.startswith('@'):
        with open(text[1:], encoding='utf-8') as f:
            return json.load(f)
    return json.loads(text)


def main():
    ap = argparse.ArgumentParser(description='Rodada 24: resultado, jogador e retratos de cada partida.')
    sub = ap.add_subparsers(dest='cmd', required=True)
    lo = sub.add_parser('lote')
    lo.add_argument('pastas', nargs='+')
    en = sub.add_parser('ensinar')
    en.add_argument('pasta')
    en.add_argument('campeoes', help='JSON: {"a1": "Ornn", ...} or @file')
    el = sub.add_parser('ensinar-lote')
    el.add_argument('pedido', help='JSON {pasta: {"a1": "Ornn", ...}} or @file')
    gr = sub.add_parser('grupos')
    gr.add_argument('pedido', help='JSON {pendentes: [{ref, arquivo}], confirmados: [{campeao, arquivo}]} or @file')
    a = ap.parse_args()
    if a.cmd == 'ensinar':
        print(json.dumps(teach(os.path.join(ROOT, a.pasta) if not os.path.isabs(a.pasta) else a.pasta, json_arg(a.campeoes)), ensure_ascii=False))
        return
    if a.cmd == 'ensinar-lote':
        n = 0
        for pasta, champions in json_arg(a.pedido).items():
            n += teach(os.path.join(ROOT, pasta) if not os.path.isabs(pasta) else pasta, champions)['ensinadas']
        print(json.dumps({'ensinadas': n, 'referencias': len(load_index())}, ensure_ascii=False))
        return
    if a.cmd == 'grupos':
        req = json_arg(a.pedido)
        print(json.dumps(group(req.get('pendentes', []), req.get('confirmados', [])), ensure_ascii=False))
        return
    refs, icon_lib, libs = references(), icons(), icon_library()
    for p in a.pastas:
        folder = os.path.join(ROOT, p) if not os.path.isabs(p) else p
        try:
            print(json.dumps(folder_summary(folder, refs, icon_lib, libs), ensure_ascii=False), flush=True)
        except Exception as e:  # a broken folder does not stop the others
            print(json.dumps({'pasta': p, 'erro': str(e)}, ensure_ascii=False), flush=True)


if __name__ == '__main__':
    sys.exit(main())
