"""What one screenshot of the phone says about the match being drafted: which screen it is, the bans, each player's
champion (locked or only shown), and on the loading screen the lanes, spells, keystones and an open rune page.

Pure: an image in, a dict out (docs/ao-vivo-celular.md). Everything is recognized against the app's own pictures: the
champions' Wild Rift portraits (seed/campeoes-wr), the spells and the runes. Positions are of a 2756 x 1268 screen; another
size is scaled by its height, from the middle of the screen (the game's own rule for wider and narrower screens).

An ally's row that still shows the lane's name ("ROTA DO MEIO") is a champion not locked yet: a preview. An enemy's row
with a face and no champion's name over the player's name is one too.
"""
import glob
import json
import os
import re
import unicodedata

import numpy as np
import yaml
from PIL import Image

from texto import closest, plain

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SEED = os.path.join(ROOT, 'backend', 'src', 'main', 'resources', 'seed')
W, H = 2756, 1268

LANES = ['Barão', 'Selva', 'Meio', 'Dragão', 'Suporte']   # the loading screen's order, left to right
LANE_LABELS = {'ROTA DO BARÃO': 'Barão', 'SELVA': 'Selva', 'ROTA DO MEIO': 'Meio', 'ROTA DO DRAGÃO': 'Dragão', 'SUPORTE': 'Suporte'}
TITLES = {'PRÉ-SELECIONE UM CAMPEÃO!': 'previa', 'FASE DE BANIMENTO': 'bans', 'SELECIONE O SEU CAMPEÃO!': 'escolhas',
          'EQUIPE SELECIONANDO': 'escolhas', 'OPONENTES SELECIONANDO': 'escolhas', 'FASE DE PREPARAÇÃO': 'preparo'}
TURNS = {'SELECIONE O SEU CAMPEÃO!': 'nos', 'EQUIPE SELECIONANDO': 'nos', 'OPONENTES SELECIONANDO': 'eles'}
SURE, AHEAD = 0.84, 0.12            # a picture is recognized: this alike, and this far from the second one (measured: 0.92+ and 0.28+)

# the draft
TITLE = (1100, 14, 1660, 64)
ROW_Y = [240, 409, 578, 747, 916]
FACE_R = 60
ALLY_X, ENEMY_X = (358, 274), (2400, 2484)   # the face moves in when a ban or the spells sit beside it
LABEL_DX, LABEL_W, LABEL_Y = 78, 290, (-48, -4)
BAN_Y, BAN_R = 64, 34
ALLY_BANS = [234, 335, 436, 537, 638]
ENEMY_BANS = [2117, 2218, 2320, 2421, 2522]
READY_Y, READY_R = 54, 42           # the preparation's ten faces, where the bans were
ALLY_READY = [228, 328, 428, 528, 628]
ENEMY_READY = [2128, 2228, 2328, 2426, 2526]
FIRST = {'nos': (180, 112, 440, 152), 'eles': (2316, 112, 2576, 152)}   # "Primeira escolha", over the team that starts

# the loading screen: five cards per team, each lane in its column
CARD_X = [654, 1016, 1378, 1740, 2102]
CARD_EDGE = -160
NAME_Y = {'nos': 408, 'eles': 1046}      # the name's last line; the ones above it go up by NAME_LINE
NAME_LINE = 36
SPELL_DX, SPELL_R, SPELL_DY = (-130, -94), 15, 8
FRAME = (0, 60, W, 270)                  # the ally cards' plain blue frames; a ranked match draws the elo's over them
RED = (0, 800, W, 890)                   # the enemy cards' red frames: the same in every mode
CARD_RIGHT = 162
RUNE_DX, RUNE_R, RUNE_DY = 122, 30, 2
LINE_Y = {'nos': 536, 'eles': 1172}      # the spells' and the keystone's line
BAR_Y, BAR_X = 1245, (492, 2264)         # the loading bar

# how the match ended: the word on the shield over the map, then the final scoreboard's title (END_CELL px a cell). Windows'
# reader does not know these letters (it read none of 142 victories right), so they are compared as pictures (glifos-fim.json)
ENDS = {'escudo': (1030, 370, 1750, 530), 'placar': (1200, 44, 1576, 124)}
END_CELL = {'escudo': 8, 'placar': 4}
END_SLIDE = {'escudo': 1, 'placar': 4}   # cells it may be off, to each side
END_SURE = 0.6                           # measured: 0.79 or more on the right word, 0.25 at most anywhere else
RESULTS = ['VITÓRIA', 'DERROTA', 'RECRIAÇÃO']
# the final scoreboard's rows, in the lanes' order
FINAL_ROW = [297, 466, 635, 804, 973]    # each portrait's middle
FINAL_X = {'nos': {'rosto': 409, 'itens': 814, 'kda': (786, 960), 'ouro': (1030, 1160)}, 'eles': {'rosto': 1535, 'itens': 1941, 'kda': (1914, 2090), 'ouro': (2150, 2290)}}
FINAL_STEP, FINAL_R, FINAL_FACE, FINAL_DY, FINAL_TEXT = 54.2, 20, (52, 56), 39, (-48, -4)

# the match itself: the user's gold, always there, and what they open by themselves (the scoreboard and the shop)
PURSE = (100, 528, 214, 572)
KILLS_X, KILLS_Y = {'nos': 2047, 'eles': 2147.5}, 29.5   # each team's kills, blue and red: one digit there, two at KILLS_HALF of it
KILLS_HALF, DIGIT = 9, (18, 24)
KDA = (2290, 10, 2404, 52)
BOARD_ROW = [351, 524, 697, 869, 1042]   # each row's champion name, under the player's (which is never read)
BOARD_BAR = 1327                         # the red edge of the enemies' rows
BOARD_X = {'nos': {'nome': 498, 'kda': 792, 'ouro': 1036, 'itens': 829, 'nivel': 394}, 'eles': {'nome': 1563, 'kda': 1857, 'ouro': 2101, 'itens': 1893, 'nivel': 1458}}
LEVEL_DY, LEVEL_R, TOP_LEVEL = 31, 14.5, 15    # the level's middle under the name's, and what is inside its ring
BOARD_STEP, BOARD_R, BOARD_DY = 61.1, 25, 31
# the user's own effects over the abilities, right to left: an item that gathers something has its number over its foot
GATHERS = 'Coração de Aço'
STACK_X, STACK_Y, STACK_STEP, STACK_R, STACK_SLOTS = 1495, 1219, 71.2, 31, 7
STACK_DX, STACK_DY, STACK_PITCH, STACK_CELL = 24, 16.5, 15.1, (16, 24)   # the units digit from the icon's middle, one digit to the next
SHOP_GOLD = (596, 1150, 708, 1200)
SHOP_X, SHOP_Y, SHOP_STEP, SHOP_R = 791, 1141, 118.2, 47


def fit(img):
    """The screen at 2756 x 1268: the game keeps the height and opens or closes at the sides."""
    if img.size == (W, H):
        return img
    w, h = img.size
    img = img.resize((round(w * H / h), H), Image.BILINEAR)
    if img.size[0] == W:
        return img
    out = Image.new('RGB', (W, H))
    out.paste(img, ((W - img.size[0]) // 2, 0))
    return out


# ---------- pictures ----------

N = 24
_yy, _xx = np.mgrid[0:N, 0:N]
_r = np.hypot(_xx - (N - 1) / 2, _yy - (N - 1) / 2) / (N / 2)
ROUND = _r <= 0.92
FACE = ROUND & ~((_yy > N * 0.72) & (abs(_xx - N / 2) < N * 0.3))   # without the lane's badge, over the face's foot


KEYSTONE = ROUND & ~((_yy > N * 0.55) & (_xx > N * 0.5))              # without the tree's mark, at the foot


# an item without its frame, the number drawn over its foot and the mark of an upgraded one, on its top
ITEM = (np.minimum(np.minimum(_xx, N - 1 - _xx), np.minimum(_yy, N - 1 - _yy)) >= 2) & ~((_yy > N * 0.6) & (_xx > N * 0.3)) & ~((_yy < N * 0.2) & (abs(_xx - N / 2) < N * 0.25))


def look(px, mask):
    """A picture as what is compared: its light (contrast and brightness off) and, weaker, its colors."""
    a = np.asarray(px, dtype=np.float32)[mask]
    g = a.mean(axis=1)
    c = a - g[:, None]
    c = (c - c.mean(axis=0)) / (a.std() + 12)
    g = (g - g.mean()) / (g.std() + 4)
    v = np.concatenate([g, 0.7 * c.ravel()])
    return v / (np.linalg.norm(v) + 1e-6)


def square(img, x, y, r):
    return img.crop((int(round(x - r)), int(round(y - r)), int(round(x + r)), int(round(y + r)))).resize((N, N), Image.BOX)


# the same without the middle, where a gathering item has its number written over the icon
NUMBERED = (np.minimum(np.minimum(_xx, N - 1 - _xx), np.minimum(_yy, N - 1 - _yy)) >= 1) & ~((_yy > N * 0.28) & (_yy < N * 0.8))


class Library:
    """Named pictures; `find` gives the closest one to a place of the screen: (name, likeness 0-1, gap to the second)."""

    def __init__(self, pictures, mask, zooms=(1.0,)):
        self.mask = mask
        self.names, rows = [], []
        for name, img in pictures:
            w = img.size[0]
            for z in zooms:
                rows.append(look(square(img, w / 2, w / 2, w / 2 * z), mask))
                self.names.append(name)
        self.rows = np.stack(rows)
        self.ids = np.array([sorted(set(self.names)).index(n) for n in self.names])
        self.unique = sorted(set(self.names))

    def find(self, img, x, y, r, shifts=(-3, 0, 3)):
        q = np.stack([look(square(img, x + dx, y + dy, r), self.mask) for dx in shifts for dy in shifts])
        s = (q @ self.rows.T).max(axis=0)
        best = np.full(len(self.unique), -1.0)
        np.maximum.at(best, self.ids, s)
        k = np.argsort(best)[::-1]
        return self.unique[k[0]], float(best[k[0]]), float(best[k[0]] - best[k[1]])


    def like(self, img, x, y, r):
        """How alike the closest picture is to exactly this place."""
        return float((self.rows @ look(square(img, x, y, r), self.mask)).max())

    def among(self, img, x, y, rs, names):
        """How alike each of `names` is to this place (-1 = no picture of it)."""
        q = np.stack([look(square(img, x + dx, y + dy, r), self.mask) for r in rs for dx in (-3, 0, 3) for dy in (-3, 0, 3)])
        s = (q @ self.rows.T).max(axis=0)
        return [max((float(s[k]) for k, m in enumerate(self.names) if m == n), default=-1.0) for n in names]


def pictures(folder, manifest, keep=lambda f: True, back=(20, 20, 24)):
    out = []
    for name, f in manifest.items():
        path = os.path.join(SEED, folder, f)
        if keep(f) and os.path.exists(path):
            im = Image.open(path).convert('RGBA')
            flat = Image.new('RGBA', im.size, back + (255,))
            flat.alpha_composite(im)
            out.append((name, flat.convert('RGB')))
    return out


def keystones():
    """The keystones' names, by the newest runes seed."""
    path = max(glob.glob(os.path.join(SEED, 'runas_*.yml')), key=lambda p: (len(os.path.basename(p)), p))
    with open(path, encoding='utf-8') as f:
        return set(yaml.safe_load(f)['fundamentais'])


def load(name):
    with open(os.path.join(SEED, name, 'manifest.json'), encoding='utf-8') as f:
        return json.load(f)


# ---------- the screens ----------

class Reader:
    """Keeps what does not change from one screenshot to the next: a place that looks the same is not read again."""

    def __init__(self, text):
        self.text = text                      # texto.Reader
        names = load('campeoes')
        self.champions = list(names)
        faces = pictures('campeoes-wr', names)
        self.faces, self.rounds = Library(faces, FACE), Library(faces, ROUND)
        self.runes = [n for n, f in load('runas').items() if 'cinza' not in f and not f.startswith('arvore')]
        stones = keystones()
        self.rune_icons = Library(pictures('runas', {n: f for n, f in load('runas').items() if n in stones}), KEYSTONE)
        spells = {n: slug(n) + '.png' for n in SPELLS}
        self.spells = Library(pictures('feiticos', spells), np.ones((N, N), bool))
        shop = pictures('icones', load('icones'))
        self.items = Library(shop, ITEM, (1.0, 0.93))
        self.dead = Library([(n, p.convert('L').convert('RGB')) for n, p in shop], ITEM, (1.0, 0.93))   # a dead player's row has no colors
        self.digits, self.stack_digits = digits(), digits('glifos-acumulos.json')
        self.gatherer = Library([p for p in shop if p[0] == GATHERS], ITEM, (1.0, 0.93))
        self.numbered = Library(shop, NUMBERED, (1.0, 0.93))
        self.ends = end_words()
        self.stack_slot = 0
        self.kept = {}

    def cached(self, key, img, box, work):
        """`work()` only when the box changed since the last time (a small gray copy tells)."""
        s = np.asarray(img.crop(box).convert('L').resize((24, 12), Image.BOX), dtype=np.int16)
        old = self.kept.get(key)
        if old is not None and np.abs(old[0] - s).max() <= 6:
            return old[1]
        out = work()
        self.kept[key] = (s, out)
        return out

    def face(self, img, key, xs, y):
        """The champion of a row, wherever its face is now; None = nobody, or not sure."""
        def work():
            found = [self.faces.find(img, x, y, FACE_R) for x in xs]
            name, like, ahead = max(found, key=lambda f: f[1])
            return name if like >= SURE and ahead >= AHEAD else None
        return self.cached(key, img, (min(xs) - 66, y - 66, max(xs) + 66, y + 66), work)

    def round(self, img, key, x, y, r):
        def work():
            name, like, ahead = self.rounds.find(img, x, y, r)
            return name if like >= SURE and ahead >= AHEAD else None
        return self.cached(key, img, (x - r, y - r, x + r, y + r), work)

    def words(self, img, key, boxes):
        """The text of several boxes, asking the reader only about the ones that changed."""
        out, ask = [None] * len(boxes), []
        for i, b in enumerate(boxes):
            s = np.asarray(img.crop(b).convert('L').resize((40, 8), Image.BOX), dtype=np.int16)
            old = self.kept.get((key, i))
            if old is not None and np.abs(old[0] - s).max() <= 6:
                out[i] = old[1]
            else:
                ask.append((i, s))
        for (i, s), t in zip(ask, self.text.rows(img, [boxes[i] for i, _ in ask])):
            self.kept[(key, i)] = (s, t)
            out[i] = t
        return out

    def read(self, img):
        """{'tela': 'draft' | 'carregamento' | None, ...}: what the screen says (see draft and loading)."""
        img = fit(img)
        if is_loading(img):
            return self.loading(img)
        title = self.title(img)
        return self.draft(img, title) if title else {'tela': None}

    def title(self, img):
        """The draft's phase by its title; None = not the draft."""
        return TITLES.get(closest(self.words(img, 'titulo', [TITLE])[0], TITLES, 0.75))

    def turn(self, img):
        """Whose turn it is to pick: 'nos' | 'eles' | None."""
        return TURNS.get(closest(self.words(img, 'titulo', [TITLE])[0], TITLES, 0.75))

    def clock(self, img):
        """The match's clock in seconds, or None."""
        return clock_of(self.text.rows(img, [CLOCK])[0])

    def ended(self, img):
        """How the match ended, as soon as the game says it: ('escudo', over the map | 'placar', the final scoreboard, 'VITÓRIA' |
        'DERROTA' | 'RECRIAÇÃO'); None = it goes on."""
        for place, box in ENDS.items():
            word = self.cached(('fim', place), img, box, lambda: end_word(img, place, self.ends[place]))
            if word:
                return place, word
        return None

    def final(self, img, known):
        """The final scoreboard as `board` gives the one of the match (no level there), each row's champion by its portrait among
        the team's five (`known`); None = somebody's portrait is not sure."""
        out = {'eu': None}
        for team, x in FINAL_X.items():
            five = [c for c in known.get(team) or [] if c]
            if len(five) != 5:
                return None
            alike = np.array([self.faces.among(img, x['rosto'], y, FINAL_FACE, five) for y in FINAL_ROW])
            names = [None] * 5
            for _ in range(5):          # the surest pair first; the last one is who is left
                i, j = np.unravel_index(int(np.argmax(alike)), alike.shape)
                names[i] = five[j]
                alike[i, :], alike[:, j] = -9, -9
            up, down = FINAL_TEXT
            texts = self.text.rows(img, [(a, y + up, b, y + down) for y in FINAL_ROW for a, b in (x['kda'], x['ouro'])])
            out[team] = [{'campeao': names[i], 'nivel': None, 'kda': three(texts[2 * i]), 'ouro': number(texts[2 * i + 1]),
                          'itens': [self.final_item(img, x['itens'] + FINAL_STEP * k, y + FINAL_DY) for k in range(6)]} for i, y in enumerate(FINAL_ROW)]
        return out

    def final_item(self, img, x, y):
        item = self.item(img, x, y, FINAL_R)
        return item if item is not False else sure(self.numbered.find(img, x, y, FINAL_R, (-2, 0, 2)), 0.66, 0.05) or False

    def hud(self, img):
        """What is always there in a match: {ouro (in hand), nos / eles (each team's kills), kda (the digits as read: the
        slashes get lost, see kda_of)}; None where unread."""
        t = self.words(img, 'topo', [PURSE, KDA])
        return {'ouro': number(t[0]), 'nos': kills(img, 'nos', self.digits), 'eles': kills(img, 'eles', self.digits), 'kda': t[1]}

    def item(self, img, x, y, r):
        """The item of a place: its name, None = empty, False = something not recognized."""
        c = np.asarray(img.crop((int(x - r + 3), int(y - r + 3), int(x + r - 3), int(y + r - 3))), dtype=np.int16)
        if c.std() < 13:
            return None
        gray = float((c.max(axis=2) - c.min(axis=2)).mean()) < 25
        return sure((self.dead if gray else self.items).find(img, x, y, r, (-2, 0, 2)), 0.68, 0.06) or False

    def board(self, img):
        """The scoreboard the user opened during the match: {nos / eles: [{campeao, nivel, kda: [3], ouro, itens: [names, None
        = empty, False = not recognized]}], eu: the user's row or None}, the rows by lane; None = not open, or still opening.
        The players' names are not in any box."""
        if not boarded(img):
            return None
        out, texts = {}, []
        for x in BOARD_X.values():
            for y in BOARD_ROW:
                texts += [(x['nome'], y - 22, x['nome'] + 230, y + 20), (x['kda'], y - 60, x['kda'] + 196, y - 14), (x['ouro'], y - 60, x['ouro'] + 130, y - 14)]
        texts, levels = iter(self.words(img, 'quadro', texts)), iter(self.levels(img))
        for team, x in BOARD_X.items():
            rows = []
            for i, y in enumerate(BOARD_ROW):
                name, kda, gold = (next(texts) for _ in range(3))
                items = [self.cached(('item', team, i, k), img, box, lambda cx=cx: self.item(img, cx, y + BOARD_DY, BOARD_R))
                         for k in range(6) for cx in [x['itens'] + BOARD_STEP * k] for box in [(int(cx) - 24, y + BOARD_DY - 24, int(cx) + 24, y + BOARD_DY + 24)]]
                rows.append({'campeao': closest(name, self.champions, 0.75), 'nivel': next(levels),
                             'kda': three(kda), 'ouro': number(gold), 'itens': items})
            out[team] = rows
        known = [r['campeao'] for t in out.values() for r in t if r['campeao']]
        if len(known) < 8 or len(set(known)) != len(known):
            return None
        blue = [float(np.asarray(img.crop((700, y - 10, 780, y + 40)), dtype=np.int16)[:, :, 2].mean()) for y in BOARD_ROW]
        k = int(np.argmax(blue))
        out['eu'] = k if blue[k] - sorted(blue)[-2] > 25 else None
        return out

    def levels(self, img):
        """The ten levels of the open scoreboard, the user's team first (None = unread). The text reader takes the ring for
        letters and does not see one digit alone: it gets the number twice, without the ring, and one digit is told by its shape."""
        places = [(x['nivel'] + 1, y + LEVEL_DY) for x in BOARD_X.values() for y in BOARD_ROW]
        sheet = Image.new('L', (80, 40 * len(places)), 20)
        for i, p in enumerate(places):
            cell = Image.fromarray(level_cell(img, *p))
            for k in (0, 1):
                sheet.paste(cell, (10 + 30 * k, 40 * i + 7))
        out = []
        for p, t in zip(places, self.words(sheet.convert('RGB'), 'niveis', [(0, 40 * i, 80, 40 * i + 40) for i in range(len(places))])):
            d = re.sub(r'\D', '', (t or '').lower().replace('o', '0').replace('l', '1').replace('i', '1'))
            half = len(d) // 2
            level = int(d[:half]) if half == 2 and d[:half] == d[half:] else level_digit(img, *p, self.digits)
            out.append(level if level and level <= TOP_LEVEL else None)
        return out

    def stacks(self, img):
        """The number over Coração de Aço in the row of the user's effects, as written ('539'; '010' = the thousand does not
        show); None = it is not there, or a digit was not sure."""
        at = self.gathering(img)
        return stack_number(img, *at, self.stack_digits) if at else None

    def gathering(self, img):
        """Where that item's icon is in the row (its middle), the place of the last time first; None = not there."""
        for k in sorted(range(STACK_SLOTS), key=lambda k: (k != self.stack_slot, k)):
            x0 = STACK_X - STACK_STEP * k
            like, x, y = max((self.gatherer.like(img, x0 + dx, STACK_Y + dy, STACK_R), x0 + dx, STACK_Y + dy) for dx in (-3, 0, 3) for dy in (-6, -3, 0, 3, 6))
            if like < 0.7:
                continue
            like, x, y = max((self.gatherer.like(img, x + dx, y + dy, STACK_R), x + dx, y + dy) for dx in (-2, -1, 0, 1, 2) for dy in (-2, -1, 0, 1, 2))
            name, like, ahead = self.items.find(img, x, y, STACK_R, (0,))
            if name == GATHERS and like >= 0.75 and ahead >= 0.15:
                self.stack_slot = k
                return x, y
        return None

    def shop(self, img, purse):
        """The user's own items at the foot of the open shop (as board's `itens`), or None: it is open when the gold in hand
        is written there too."""
        if purse is None or number(self.words(img, 'loja', [SHOP_GOLD])[0]) != purse:
            return None
        return [self.item(img, SHOP_X + SHOP_STEP * k, SHOP_Y, SHOP_R) for k in range(6)]

    def draft(self, img, stage):
        """{tela, fase: previa | bans | escolhas | preparo, primeira: nos | eles | None (not on the screen), vez: whose turn it
        is to pick (as `primeira`), eu: the user's row, nos / eles: {bans: [5], picks: [5] (locked), previas: [5] (shown, not locked), rotas: [5]}}."""
        out = {'tela': 'draft', 'fase': stage, 'primeira': None, 'vez': self.turn(img), 'eu': None}
        if stage == 'preparo':   # the rows are gone: the ten final faces on top
            for team, xs in (('nos', ALLY_READY), ('eles', ENEMY_READY)):
                out[team] = {'bans': None, 'picks': [self.round(img, ('pronto', team, i), x, READY_Y, READY_R) for i, x in enumerate(xs)],
                             'previas': [None] * 5, 'rotas': None}
            return out
        if stage != 'escolhas':
            for team, t in zip(FIRST, self.words(img, 'primeira', list(FIRST.values()))):
                if closest(t, ['Primeira escolha']):
                    out['primeira'] = team
        ally = [(x + LABEL_DX, y + LABEL_Y[0], x + LABEL_DX + LABEL_W, y + LABEL_Y[1]) for y in ROW_Y for x in [ALLY_X[0]]]
        enemy = [(2400 - 300, y + LABEL_Y[0], 2404, y + LABEL_Y[1]) for y in ROW_Y]
        texts = self.words(img, 'linhas', ally + (enemy if stage == 'escolhas' else []))
        for team, xs, bans in (('nos', ALLY_X, ALLY_BANS), ('eles', ENEMY_X, ENEMY_BANS)):
            t = {'bans': [None] * 5, 'picks': [None] * 5, 'previas': [None] * 5, 'rotas': [None] * 5}
            for i, y in enumerate(ROW_Y):
                face = self.face(img, ('linha', team, i), xs, y)
                name = None
                if stage == 'escolhas':
                    said = texts[i + (0 if team == 'nos' else 5)]
                    lane = closest(said, LANE_LABELS, 0.8) if team == 'nos' else None
                    t['rotas'][i] = LANE_LABELS.get(lane)
                    name = None if lane else champion_of(said, self.champions, face)
                elif team == 'nos':
                    t['rotas'][i] = LANE_LABELS.get(closest(texts[i], LANE_LABELS, 0.7))
                t['picks' if name else 'previas'][i] = name or face
                if stage != 'previa':
                    t['bans'][i] = self.round(img, ('ban', team, i), bans[i], BAN_Y, BAN_R)
            out[team] = t
        gold = [warm(img, b) for b in ally]
        out['eu'] = int(np.argmax(gold)) if max(gold) > 0.25 else None
        return out

    def loading(self, img):
        """{tela, progresso (0-1), eu: the user's column, nos / eles: [{rota, feiticos: [2], fundamental}] by lane}."""
        out = {'tela': 'carregamento', 'progresso': progress(img), 'eu': None}
        for team in ('nos', 'eles'):
            y, cards = LINE_Y[team], []
            for i, x in enumerate(CARD_X):
                spells = [self.cached(('feitico', team, i, j), img, (x + d - 14, y - 8, x + d + 14, y + 20),
                                      lambda d=d: sure(self.spells.find(img, x + d, y + SPELL_DY, SPELL_R), 0.62, 0.1)) for j, d in enumerate(SPELL_DX)]
                rune = self.cached(('fundamental', team, i), img, (x + RUNE_DX - 26, y - 26, x + RUNE_DX + 26, y + 26),
                                   lambda: sure(self.rune_icons.find(img, x + RUNE_DX, y + RUNE_DY, RUNE_R), 0.6, 0.1))
                cards.append({'rota': LANES[i], 'feiticos': spells, 'fundamental': rune})
            out[team] = cards
        gold = [warm(img, (x - 130, 432, x + 130, 470)) for x in CARD_X]
        out['eu'] = int(np.argmax(gold)) if max(gold) > 0.25 else None
        return out

    def page(self, img):
        """The runes of an open window (its place, page_box), top to bottom: the keystone, three of its tree and the other
        tree's. Fewer = something was not read."""
        return runes_of(self.text.lines(img, (0, 0) + img.size), self.runes)

    def named(self, img, known):
        """Whose card is whose: {team: [champion or None] by lane}. A card says the skin's name ("Samira PsyOps"), so it is
        matched against the team's five champions the draft told (`known`, may have holes)."""
        def line(up):
            return self.words(img, ('cartas', up), [(x - 150, NAME_Y[t] - 24 - up, x + 150, NAME_Y[t] + 20 - up) for t in ('nos', 'eles') for x in CARD_X])
        # a long skin takes two or three lines, and the champion may be in any of them ("Lee Sin / Florescer Espiritual / ...")
        texts = [' '.join(t) for t in zip(*(line(up) for up in (2 * NAME_LINE, NAME_LINE, 0)))]
        return {t: assign(texts[5 * k:5 * k + 5], [c for c in known.get(t) or [] if c], self.champions) for k, t in enumerate(('nos', 'eles'))}


def runes_of(lines, names):
    """The runes written in these lines, in their order. The longest names take two lines ("Aperto dos / Mortos-Vivos")."""
    out, k = [], 0
    while k < len(lines):
        rune, took = closest(lines[k], names, 0.8), 1
        if not rune and k + 1 < len(lines) and not closest(lines[k + 1], names, 0.8):
            rune, took = closest(lines[k] + ' ' + lines[k + 1], names, 0.8), 2
        if rune and rune not in out:
            out.append(rune)
        k += took if rune else 1
    return out


def page_box(k):
    """Where the rune window of card k opens: to the right of its keystone, to the left from the third column on."""
    x, y = CARD_X[k % 5] + RUNE_DX, 286 if k < 5 else 746
    return (x + 130, y + 40, x + 700, y + 490) if k % 5 < 2 else (x - 620, y + 40, x - 40, y + 490)


def assign(texts, five, names):
    """The champion of each written card: first by its name inside the text, then the closest, and with one of the five
    and one card left over they are each other's."""
    out = [None] * len(texts)
    left = list(five)
    for i, t in enumerate(texts):
        inside = [c for c in left if plain(c) in plain(t)]
        if inside:
            out[i] = max(inside, key=lambda c: len(plain(c)))
            left.remove(out[i])
    for i, t in enumerate(texts):
        if out[i] is None:
            c = closest(t, left, 0.7) if left else None
            if c:
                left.remove(c)
            elif len(five) < 5:   # the draft was not seen whole: any champion written there
                c = max((n for n in names if plain(n) in plain(t)), key=lambda n: len(plain(n)), default=None) or closest(t, names, 0.8)
            out[i] = c
    if len(left) == 1 and out.count(None) == 1:
        out[out.index(None)] = left[0]
    return out


def clock_of(text):
    """The match's clock written on the screen, in seconds; None = not a clock."""
    t = (text or '').lower().replace('o', '0').replace('l', '1').replace('i', '1').replace('.', ':').replace(' ', '')
    m = re.fullmatch(r'(\d{1,2}):(\d{2})', t)
    return int(m.group(1)) * 60 + int(m.group(2)) if m and int(m.group(2)) < 60 else None


SPELLS = ['Barreira', 'Curar', 'Exaustão', 'Fantasma', 'Flash', 'Golpear', 'Incendiar', 'Purificar', 'Teleporte']
CLOCK = (2040, 46, 2150, 88)             # the match's clock, on the top of the screen


def number(text):
    """A whole number as the game writes it (16.765), or None."""
    t = re.sub(r'[\s.,]', '', (text or '').lower().replace('o', '0').replace('l', '1').replace('i', '1'))
    return int(t) if re.fullmatch(r'\d{1,6}', t) else None


def digits(name='glifos-placar.json'):
    with open(os.path.join(HERE, name), encoding='utf-8') as f:
        return np.array(json.load(f)['digitos'], dtype=np.float32) / 1000


def kills(img, team, models):
    """A team's kills on the top of the match, by the game's own digits (Windows' reader does not see one alone); None =
    covered or not sure."""
    x0, w, h = int(KILLS_X[team]) - 40, *DIGIT
    a = np.asarray(img.crop((x0, 0, x0 + 80, 60)), dtype=np.float32)
    a = np.clip(a[:, :, 2] - a[:, :, 0] if team == 'nos' else a[:, :, 0] - a[:, :, 1:].max(axis=2), 0, None)

    def cell(x, y):
        c = a[y:y + h, x:x + w]
        g = (c[::2, ::2] + c[1::2, ::2] + c[::2, 1::2] + c[1::2, 1::2]) / 4
        g = g - g.mean()
        return (g / (np.linalg.norm(g) + 60)).ravel()

    def one(cx):
        s = (models @ np.stack([cell(int(round(cx - x0 - w / 2)) + dx, int(round(KILLS_Y - h / 2)) + dy) for dx in range(-4, 5) for dy in range(-2, 3)]).T).max(axis=1)
        k = np.argsort(s)[::-1]
        return int(k[0]), float(s[k[0]]), float(s[k[0]] - s[k[1]])
    alone = [one(KILLS_X[team])]
    pair = [one(KILLS_X[team] + d) for d in (-KILLS_HALF, KILLS_HALF)]
    best = max(alone, pair, key=lambda ds: min(d[1] for d in ds))
    return int(''.join(str(d[0]) for d in best)) if all(d[1] >= 0.68 and d[2] >= 0.03 for d in best) else None


def level_cell(img, x, y):
    """A level's number alone, light on dark: what is colored (the ring, the portrait) is dark in one of its colors."""
    a = np.asarray(img.crop((x - 17, y - 17, x + 17, y + 17)), dtype=np.float32).min(axis=2)
    yy, xx = np.mgrid[0:34, 0:34]
    a = np.where((np.hypot(xx - 16.5, yy - 16.5) < LEVEL_R) & (a >= 70), a, 20)
    return a[4:30, 2:32].astype(np.uint8)


def level_digit(img, x, y, models):
    """A level of one digit by the game's own digits, a fifth smaller there; None = not sure."""
    (w, h), z, best = DIGIT, 1.25, []
    for dx in range(-2, 3):
        for dy in range(-2, 3):
            box = (x + dx - w / z / 2, y + dy - h / z / 2, x + dx + w / z / 2, y + dy + h / z / 2)
            c = np.asarray(img.resize((w, h), Image.BILINEAR, box=box), dtype=np.float32).min(axis=2)
            g = (c[::2, ::2] + c[1::2, ::2] + c[::2, 1::2] + c[1::2, 1::2]) / 4
            g = g - g.mean()
            best.append(models @ (g / (np.linalg.norm(g) + 60)).ravel())
    s = np.max(best, axis=0)
    k = np.argsort(s)[::-1]
    return int(k[0]) if s[k[0]] >= 0.7 and s[k[0]] - s[k[1]] >= 0.08 else None


def stack_cells(img, x, y):
    """The four places of the number, units first: every small shift of each, as compared with the digits. White over any
    icon is what is bright in its darkest color."""
    w, h = STACK_CELL
    x0, y0 = int(x) - 60, int(y) - 10
    a = np.asarray(img.crop((x0, y0, x0 + 120, y0 + 60)), dtype=np.float32).min(axis=2)
    out = []
    for k in range(4):
        cx, cy, shifts = x + STACK_DX - STACK_PITCH * k - w / 2 - x0, y + STACK_DY - h / 2 - y0, []
        for dx in range(-3, 4):
            for dy in range(-3, 4):
                u, v = int(round(cx)) + dx, int(round(cy)) + dy
                c = a[v:v + h, u:u + w]
                g = (c[::2, ::2] + c[1::2, ::2] + c[::2, 1::2] + c[1::2, 1::2]) / 4
                g = g - g.mean()
                shifts.append((g / (np.linalg.norm(g) + 60)).ravel())
        out.append(np.stack(shifts))
    return out


def stack_number(img, x, y, models):
    """The digits from the right until the first empty place; None = none, or one that may be another."""
    out = ''
    for shifts in stack_cells(img, x, y):
        s = (models @ shifts.T).max(axis=1)
        k = np.argsort(s)[::-1]
        if s[k[0]] < 0.55:
            break
        if s[k[0]] < 0.7 or s[k[0]] - s[k[1]] < 0.02:
            return None
        out = str(k[0]) + out
    return out or None


def end_words(name='glifos-fim.json'):
    with open(os.path.join(HERE, name), encoding='utf-8') as f:
        return {place: {w: np.array(v, dtype=np.float32) / 1000 for w, v in words.items()} for place, words in json.load(f).items()}


def standing_out(a):
    """What is brighter than its surroundings (9 cells), at the same strength everywhere: letters, not the light behind them."""
    def blur(x):
        for axis in (0, 1):
            x = np.cumsum(np.pad(x, [(5, 4) if k == axis else (0, 0) for k in (0, 1)], 'edge'), axis=axis)
            x = (np.take(x, range(9, x.shape[axis]), axis) - np.take(x, range(x.shape[axis] - 9), axis)) / 9
        return x
    g = a.astype(np.float64) - blur(a.astype(np.float64))
    return g / (np.sqrt(np.clip(blur(g * g), 0, None)) + 6)


def end_shape(img, place, slide=0):
    """The place of the word as cells, with `slide` more of them on each side."""
    x0, y0, x1, y1 = ENDS[place]
    c, m = END_CELL[place], END_CELL[place] * slide
    box = img.crop((x0 - m, y0 - m, x1 + m, y1 + m)).resize(((x1 - x0) // c + 2 * slide, (y1 - y0) // c + 2 * slide), Image.BOX)
    return standing_out(np.asarray(box).max(axis=2))


def end_word(img, place, words):
    n = END_SLIDE[place]
    a, best = end_shape(img, place, n), (0, None)
    h, w = a.shape[0] - 2 * n, a.shape[1] - 2 * n
    for dy in range(2 * n + 1):
        for dx in range(2 * n + 1):
            g = a[dy:dy + h, dx:dx + w]
            g = (g - g.mean()).ravel()
            g = g / (np.linalg.norm(g) + 1e-6)
            best = max([best] + [(float(g @ v), word) for word, v in words.items()], key=lambda b: b[0])
    return best[1] if best[0] >= END_SURE else None


def three(text):
    """'5/7/8' as [5, 7, 8], or None."""
    m = re.fullmatch(r'(\d{1,2})\D+(\d{1,2})\D+(\d{1,2})', (text or '').strip())
    return [int(v) for v in m.groups()] if m else None


def kda_of(text, before):
    """Kills, deaths and assists from digits whose slashes may be lost ('5718'): the split that grows the least from the last
    one known; None = no split a few seconds could bring. `before` None (turned on in the middle): only what is plain."""
    if before is None:
        d = re.sub(r'\D', '', text or '')
        return three(text) or ([int(c) for c in d] if len(d) == 3 else None)
    whole = three(text)
    d = re.sub(r'\D', '', text or '')
    ways = [whole] if whole else [[int(d[:i]), int(d[i:j]), int(d[j:])] for i in range(1, len(d) - 1) for j in range(i + 1, len(d))
                                  if max(i, j - i, len(d) - j) <= 2 and not any(p.startswith('0') and len(p) > 1 for p in (d[:i], d[i:j], d[j:]))]
    ways = [w for w in ways if all(a >= b for a, b in zip(w, before)) and sum(w) - sum(before) <= 6]
    return min(ways, key=sum) if ways else None


def boarded(img):
    """The scoreboard is open: the red edges of the five enemy rows, one under the other."""
    a = np.asarray(img.crop((BOARD_BAR - 12, 0, BOARD_BAR + 13, H)), dtype=np.int16)
    good = 0
    for y in BOARD_ROW:
        s = a[y - 60:y + 60].mean(axis=0)
        d = s[:, 0] - s[:, 1:].max(axis=1)
        good += d[8:17].max() > 28 and d[8:17].max() - max(d[:4].max(), d[-4:].max()) > 25
    return good >= 4


def slug(name):
    s = ''.join(c for c in unicodedata.normalize('NFD', name.lower()) if not unicodedata.combining(c))
    return '-'.join(''.join(c if c.isalnum() else ' ' for c in s).split())


def sure(found, like, ahead):
    return found[0] if found[1] >= like and found[2] >= ahead else None


def champion_of(text, names, face):
    """A row's written name as a champion: easier to believe when it is the face's too."""
    if face and closest(text, [face], 0.6):
        return face
    return closest(text, names, 0.8)


def warm(img, box):
    """How much of a box's light letters are the user's gold."""
    a = np.asarray(img.crop(box), dtype=np.int16).reshape(-1, 3)
    a = a[a.max(axis=1) > 150]
    return float(((a[:, 0] - a[:, 2]) > 90).mean()) if len(a) > 60 else 0.0


def on_phone(x, y, size):
    """A point of the 2756 x 1268 screen on a phone of another size (the inverse of fit)."""
    k = size[1] / H
    return round((x - W / 2) * k + size[0] / 2), round(y * k)


def framed(strip):
    """The ally cards' blue frames in the five columns, in some rows of the whole width (FRAME: where no rune window opens)."""
    a = np.asarray(strip, dtype=np.int16)
    good = 0
    for x in CARD_X:
        e = x + CARD_EDGE
        line, out = a[:, e - 1:e + 2].mean(axis=1), a[:, e - 10:e - 6, 2].mean()
        good += line[:, 2].mean() - max(line[:, 0].mean(), out) > 45 and line[:, 2].std() < 8   # one even blue line, alone
    return good >= 4


def red_framed(strip):
    """The enemy cards' red frames, in some rows of the whole width: ten thin even lines, of which an open rune window hides
    three. Measured in three ranked matches: all ten there, none anywhere in the match."""
    a = np.asarray(strip)[::4].astype(np.int16)

    def red(q):
        line = a[:, q - 1:q + 2].mean(axis=1)
        return line[:, 0] - line[:, 1:].max(axis=1)
    good = 0
    for x in CARD_X:
        for e in (x + CARD_EDGE, x + CARD_RIGHT):
            for q in range(e - 7, e + 8):
                d = red(q)
                if d.mean() > 40 and d.std() < 8 and d.mean() - min(red(q - 16).mean(), red(q + 16).mean()) > 20:   # alone, not a red place
                    good += 1
                    break
    return good >= 5


def is_loading(img):
    return red_framed(img.crop(RED)) or framed(img.crop(FRAME))


def changed(base, img, cut=0.35):
    """How a place of the loading screen (page_box) tells its rune window is open: it is not as it was without it."""
    a, b = (np.asarray(i.convert('L').resize((64, 48), Image.BOX), dtype=np.int16) for i in (base, img))
    return float((np.abs(a - b) > 12).mean()) > cut


def progress(img):
    a = np.asarray(img.crop((BAR_X[0], BAR_Y - 1, BAR_X[1], BAR_Y + 2)), dtype=np.int16).mean(axis=0)
    lit = np.nonzero(a.sum(axis=1) > 200)[0]
    return round(float(lit[-1] + 1) / len(a), 3) if len(lit) else 0.0
