"""The live reader (docs/ao-vivo-celular.md): follows the user's phone from the draft to the end of the match and tells the
app what it sees, one JSON per line on the standard output, only when something changes.

  python tools/aovivo/seguir.py                 # what the app runs (LiveReaderService); it ends when its input closes
  python tools/aovivo/seguir.py --gravar pasta  # also keeps the screenshots it read (they have players' names: never versioned)

It only looks, except on the loading screen: there it taps the ten keystones, one at a time, to open and read each
player's runes, and only while a screenshot of that moment still shows the loading screen. The names of the players are
never read.

In scrcpy's window it also sees how the match goes, still only looking: the gold in hand, the kills, what Coração de Aço
gathered, and the scoreboard and the shop whenever the user opens them (everybody's items, gold and level). The end is
told as soon as the shield shows over the map, and the final scoreboard is read when the user gets to it.

It looks at scrcpy's window when the user mirrors the phone on this PC (janela.py): the phone does nothing more than it
already does. With no such window it asks the phone for pictures over adb, one small one every few seconds in the match. The
program on the phone (motor.py) runs only while the runes are tapped, and in a draft read over adb.
"""
import json
import os
import re
import struct
import subprocess
import sys
import threading
import time
from concurrent.futures import ThreadPoolExecutor, wait

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, '..', 'coletor'))
import coletor
import janela
import tela
from motor import Motor, MotorError, OutOfGame
from texto import Reader as Text

TEAMS = ('nos', 'eles')
PHASES = ['previa', 'bans', 'escolhas', 'preparo']
LOOK_ROWS, CLOCK_ROWS = 900, 134   # the light looks over adb: down to the loading screen's red frames; the clock and the final title
IDLE, PLAYING = 3.0, 12.0  # s between light looks over adb: out of a match, and playing
FREE = 0.4                 # s between looks at scrcpy's window out of a match: a draft has to be known before it shows anything
CLOCKED = 2.0              # s between two looks at the clock there
FINAL, LOOKS = 300.0, 6    # s after the end in which the final scoreboard is still read, and the looks it has to be read whole
WATCH = 1.0                # s between looks at the window during the match: the scoreboard stays open for a moment only
QUICK = 0.2                # and with the shop open, or right after gold was spent: a purchase is told as it happens
SETTLES, FRESH = 0.6, 5    # s an item stays before it is taken as bought (not undone at once), and since the gold was spent
POINT, BOUGHT = 15, 250    # s between two notes of the gold in hand, and the drop in it that is a purchase
ORDER = {True: ((0,), (1, 2), (3, 4)), False: ((0, 1), (2, 3), (4,))}   # the rows that pick together: the team that starts, the other
PACE = {'janela': 0.2, 'cabo': 0.35}   # s between looks in the draft
GONE = 45.0               # s with no draft (or no clock) before saying the user is out of the match
OPENS, CLOSES = 1.2, 0.8  # s a rune window has to open and to close
NEUTRAL = (2600, 300)     # a tap here closes the window: nothing of the loading screen is there


def empty_team():
    return {'bans': [None] * 5, 'picks': [None] * 5, 'rotas': [None] * 5}


def picking(first, picks):
    """The user's team's rows whose turn it is (the turn being theirs): the first group still open. [] = it is not known who
    starts (a blind pick shows neither team to the other), or somebody picked out of this order."""
    if first is None:
        return []
    groups = ORDER[first == 'nos']
    for k, g in enumerate(groups):
        left = [i for i in g if not picks[i]]
        if left:
            return [] if any(picks[i] for later in groups[k + 1:] for i in later) else left
    return []


class State:
    """What is known of the match, merged reading by reading; pure (test_seguir.py)."""

    def __init__(self):
        self.n = 0
        self.reset(None)      # nothing looked at yet
        self.n = 0
        self.late = False     # a match goes on whose draft was not seen: nobody knows yet which one it is

    def reset(self, stage):
        """Another draft begins: nothing of the last one stays."""
        self.n += 1
        self.stage, self.first, self.me, self.lane = stage, None, None, None
        self.phase = None
        self.teams = {t: empty_team() for t in TEAMS}
        self.previews, self.ours = [None] * 5, [None] * 5
        self.cards = None
        self.clock = None
        self.seen = {}
        self.late = False

    def twice(self, key, value):
        """The value when it was read the same two times in a row (a face in the middle of an animation is not)."""
        same = self.seen.get(key) == value
        self.seen[key] = value
        return value if same else None

    def draft(self, d):
        if self.phase and self.stage == 'draft' and PHASES.index(d['fase']) < PHASES.index(self.phase):
            if not self.twice('fase', d['fase']):
                return             # a draft never goes back: this one fell and another began, once it is read twice
            self.reset('draft')
        elif self.stage != 'draft' and not self.same(d):
            self.reset('draft')
        self.stage, self.phase = 'draft', d['fase']
        self.seen.pop('fase', None)
        self.first = self.first or d['primeira']
        if d['eu'] is not None:
            me = self.twice('eu', d['eu'])
            self.me = self.me if me is None else me
        for t in TEAMS:
            for what in ('bans', 'picks', 'rotas'):
                for i, v in enumerate(d[t][what] or []):
                    v = v and self.twice((t, what, i), v)
                    if v:
                        self.teams[t][what][i] = v
        # the enemies', of who has not picked; an ally's only while it is their turn, which is when the enemies see it too: what
        # they show before that never leaves this program
        shown = d['eles']['previas'] if d['fase'] == 'escolhas' else [None] * 5
        for i, v in enumerate(shown):
            v2 = self.twice(('previa', i), v)
            self.previews[i] = None if self.teams['eles']['picks'][i] else v2 if v else None
        now = [a or b for a, b in zip(self.teams['nos']['picks'], d['nos']['picks'])]
        turn = picking(self.first, now) if d['fase'] == 'escolhas' and d.get('vez') == 'nos' else []
        for i, v in enumerate(d['nos']['previas']):
            v2 = self.twice(('nossa', i), v if i in turn else None)
            self.ours[i] = v2 if i in turn else None

    def same(self, d):
        """The draft on the screen is the one already known (the title was hidden for a while)."""
        pairs = [(a, b) for t in TEAMS for a, b in zip(self.teams[t]['picks'], d[t]['picks']) if a and b]
        return self.stage == 'fora' and bool(pairs) and all(a == b for a, b in pairs)

    def loading(self, d, named):
        if self.stage != 'carregamento':
            if self.stage != 'draft':     # a mode without this draft, or the reader began here
                self.reset('carregamento')
            self.stage, self.previews, self.ours = 'carregamento', [None] * 5, [None] * 5
            self.cards = {t: [{'campeao': None, 'rota': lane, 'feiticos': [None, None], 'fundamental': None, 'runas': []} for lane in tela.LANES] for t in TEAMS}
        for t in TEAMS:
            for card, seen, name in zip(self.cards[t], d[t], named[t]):
                card['campeao'] = card['campeao'] or name
                card['fundamental'] = card['fundamental'] or seen['fundamental']
                card['feiticos'] = [a or b for a, b in zip(card['feiticos'], seen['feiticos'])]
        if d['eu'] is not None:
            self.lane = tela.LANES[d['eu']]

    def adopt(self, board):
        """The match was already going when it was first seen: the scoreboard says which one it is, the last one or another."""
        self.late = False
        cards = self.cards or {t: [{'campeao': c} for c in self.teams[t]['picks']] for t in TEAMS}
        if all({c['campeao'] for c in cards[t]} == {r['campeao'] for r in board[t]} for t in TEAMS):
            return
        self.reset('partida')
        self.cards = {t: [{'campeao': r['campeao'], 'rota': lane, 'feiticos': [None, None], 'fundamental': None, 'runas': []}
                          for lane, r in zip(tela.LANES, board[t])] for t in TEAMS}
        self.lane = tela.LANES[board['eu']] if board['eu'] is not None else None

    def told(self):
        """What goes to the app."""
        return {'tipo': 'leitura', 'n': 0 if self.late else self.n, 'etapa': self.stage, 'fase': self.phase, 'primeira': self.first, 'eu': self.me, 'rota': self.lane,
                'times': self.teams, 'previas': self.previews, 'nossas': self.ours, 'cartas': self.cards, 'relogio': self.clock}


class Clock:
    """The match's clock from what is read now and then. Before 0:00 it counts down: a value only counts when the next one
    is as much later as the time that passed."""

    def __init__(self):
        self.last = None

    def read(self, seconds, now):
        """The clock to tell ({segundos, em}), or None: unread, still counting down."""
        if seconds is None:
            return None
        last, self.last = self.last, (seconds, now)
        if last is None or abs((seconds - last[0]) - (now - last[1])) > 1.6:
            return None
        return {'segundos': seconds, 'em': int(now * 1000)}


class Course:
    """How the match goes, from what is seen of it: only what changed is told, each with the match's second. A number read
    once is noise until the next look says the same."""

    def __init__(self):
        self.gold = self.kda = self.kills = self.items = self.rows = self.stacks = None
        self.told_at, self.maybe = -POINT, {}

    def twice(self, key, value):
        """`value` when the last look said the same."""
        same, self.maybe[key] = value is not None and self.maybe.get(key) == value, value
        return value if same else None

    def look(self, t, hud, shop, board):
        """What to tell now: [{tipo: 'andamento', t, ...}]. hud / shop / board as tela.Reader gives them."""
        out, point = [], {}
        kda = self.twice('kda', tela.kda_of(hud['kda'], self.kda))
        if kda and kda != self.kda:
            self.kda = point['kda'] = kda
        kills = self.twice('abates', [hud['nos'], hud['eles']] if hud['nos'] is not None and hud['eles'] is not None else None)
        # a team's kills only go up, and a few at a time
        if kills and kills != self.kills and (not self.kills or all(0 <= b - a <= 12 for a, b in zip(self.kills, kills))):
            self.kills = point['abates'] = kills
        gold = hud['ouro']
        if gold is not None:
            if self.gold is not None and self.gold - gold >= BOUGHT and self.twice('gasto', gold // 100) is not None:
                point['ouro'], point['gastou'] = gold, self.gold - gold
                self.gold = gold
            elif self.gold is None or gold >= self.gold or self.gold - gold < BOUGHT:
                self.gold = gold
        if self.gold is not None and (point or t - self.told_at >= POINT):
            point.setdefault('ouro', self.gold)
        if point:
            self.told_at = t
            out.append({'tipo': 'andamento', 't': t, **point})
        stacks = self.twice('acumulos', hud.get('acumulos'))
        if stacks and stacks != self.stacks:
            self.stacks = stacks
            out.append({'tipo': 'andamento', 't': t, 'acumulos': {'item': tela.GATHERS, 'lido': stacks}})
        items = self.twice('loja', shop)
        if items and items != self.items and False not in items:
            self.items = items
            out.append({'tipo': 'andamento', 't': t, 'loja': [i for i in items if i]})
        again = self.twice('quadro', board)     # open for a moment only: one look is enough when nothing was left unread
        rows = board if board and whole(board) else again
        # open for a while, only its gold runs: told again when somebody's kills or items change, or something unread was read
        if rows and (not self.rows or said(rows) != said(self.rows) or unread(rows) < unread(self.rows)):
            self.rows = rows
            out.append({'tipo': 'andamento', 't': t, 'quadro': rows})
        return out


class Bag:
    """The user's own items as the shop or their row of the scoreboard shows them: what they really bought, undid or sold, told
    when it settles. What was bought out of sight (the button beside the gold) is told when one of the two shows it."""

    def __init__(self):
        self.held = None           # what they have, as last told (names in order), None = not known yet
        self.path = []             # this visit's steps: (items, gold in hand) before each purchase
        self.gold = self.spent = None
        self.purse = None          # the gold in hand before what is being bought
        self.maybe = self.since = None
        self.times = self.shown = 0

    def look(self, now, t, gold, shop):
        """One look: {'oque': comprou | desfez | vendeu, 'itens': [names]} or None. `shop` = the six places, None = both closed."""
        if gold is not None:
            if self.gold is not None and self.gold - gold >= 50:
                self.spent, self.purse = now, self.gold if self.purse is None else self.purse
            self.gold = gold
        if shop is not None and False in shop:
            return None
        items = sorted(i for i in shop if i) if shop is not None else None
        if self.held is None:
            # a match's first look: bought in the first seconds of it, or what was already there when the reader began
            self.held = [] if t < 60 else items
        if items is None:
            told = self.settle(now, self.maybe) if self.times >= 2 else None      # one look may be the shop closing
            self.maybe, self.times = None, 0
            if now - self.shown > FRESH:      # really closed, not covered for a moment by what was bought
                self.path, self.purse = [], None
            return told
        self.shown = now
        if items != self.maybe:
            self.maybe, self.since, self.times = items, now, 1
            return None
        self.times += 1
        return self.settle(now, items) if now - self.since >= SETTLES else None

    def near(self, now):
        """The shop is open, or gold was just spent: worth looking many times a second."""
        return self.maybe is not None or self.spent is not None and now - self.spent < 2

    def settle(self, now, items):
        purse, self.purse = self.purse, None
        if items == self.held:
            return None
        came, gone = less(items, self.held), less(self.held, items)
        before, self.held = self.held, items
        back = self.path[-1] if self.path else None
        if back and back[0] == items and (self.gold or 0) >= back[1] - 30:
            self.path.pop()
            return {'oque': 'desfez', 'itens': gone or came}
        if not came:
            self.path = []
            return {'oque': 'vendeu', 'itens': gone}
        if self.spent is not None and now - self.spent <= FRESH:
            self.path.append((before, purse or 0))      # only what was seen being bought can be seen undone
        return {'oque': 'comprou', 'itens': came}


def less(a, b):
    """What a has besides b, each as many times as it is there."""
    left = list(b)
    return [x for x in a if not (x in left and not left.remove(x))]


def said(board):
    return [(r['campeao'], r['kda'], r['itens']) for t in TEAMS for r in board[t]]


def unread(board):
    return sum((r['nivel'] is None) + (r['ouro'] is None) for t in TEAMS for r in board[t])


def whole(board):
    return all(r['campeao'] and r['kda'] and False not in r['itens'] for t in TEAMS for r in board[t])


def far(a, b):
    """The clock told is more than 2 s off the new one."""
    return a is None or abs((b['segundos'] - a['segundos']) - (b['em'] - a['em']) / 1000) > 2


class Follower:
    def __init__(self, record=None):
        self.config = coletor.load_config()
        self.adb = [coletor.find_adb()] + (['-s', self.config['serial']] if self.config.get('serial') else [])
        self.read = tela.Reader(Text())
        self.state, self.motor, self.size = State(), None, None
        self.window, self.source = janela.Window(self.phone()), None
        self.sent = self.said = None
        self.record = record
        self.after = None          # the match that ended: {until, looks}, its final scoreboard not read yet
        if record:
            os.makedirs(record, exist_ok=True)

    # ---------- the app ----------

    def tell(self):
        s = json.dumps({**self.state.told(), 'fonte': self.source}, ensure_ascii=False)
        if s != self.sent:
            self.sent = s
            print(s, flush=True)

    def say(self, text):
        """A problem for the user (null = none now)."""
        if text != self.said:
            self.said = text
            print(json.dumps({'tipo': 'aviso', 'texto': text}, ensure_ascii=False), flush=True)

    # ---------- the phone ----------

    def phone(self):
        """The phone's own size lying down, to know where it is inside a window with bars; unknown = the usual one."""
        try:
            r = subprocess.run(self.adb + ['shell', 'wm', 'size'], capture_output=True, timeout=10)
            w, h = re.findall(rb'(\d+)x(\d+)', r.stdout)[-1]
            return max(int(w), int(h)), min(int(w), int(h))
        except (subprocess.SubprocessError, OSError, IndexError):
            return tela.W, tela.H

    def see(self, rows=None):
        """The screen now: scrcpy's window, else the phone itself: its top `rows` by its own screencap, or whole by the
        program (rows = None). Tells the app when where it looks changes."""
        img = self.window.shot()
        source = 'janela' if img else 'cabo'
        if source != self.source:
            self.source = source
            self.tell()
        return img or (self.look(rows) if rows else self.shot())

    def look(self, rows):
        """The top of the screen, by the phone's own screencap: slower, but nothing keeps running there."""
        rows = rows * self.window.size[1] // tela.H + 1
        r = subprocess.run(self.adb + ['exec-out', 'screencap | head -c %d' % (16 + 4 * self.window.size[0] * rows)], capture_output=True, timeout=20)
        if len(r.stdout) < 1000:
            raise MotorError((r.stderr or r.stdout).decode(errors='replace').strip() or 'sem imagem')
        w, h = struct.unpack('<II', r.stdout[:8])
        rows = min(rows, h, (len(r.stdout) - 16) // (4 * w))
        a = np.frombuffer(r.stdout, np.uint8, rows * w * 4, 16).reshape(rows, w, 4)[:, :, :3]
        whole = np.zeros((h, w, 3), np.uint8)
        whole[:rows] = a
        return tela.fit(Image.fromarray(whole))

    def shot(self):
        if not self.motor:
            self.motor = Motor(self.adb, coletor.GAME)
        img = self.motor.shot()
        self.size = img.size
        return tela.fit(img)

    def tap(self, x, y):
        self.motor.ask('toque', *tela.on_phone(x, y, self.size), 30)

    def rest(self):
        if self.motor:
            self.motor.close()
            self.motor = None

    def keep(self, img, tag=''):
        if self.record:
            img.save(os.path.join(self.record, '%.2f%s.jpg' % (time.time(), tag)), quality=92)

    # ---------- the stages ----------

    def nap(self, seconds):
        time.sleep(FREE if self.source == 'janela' else seconds)

    def run(self):
        playing, clocked = 0, 0
        while True:
            try:
                img = self.see(LOOK_ROWS)
                self.say(None)
                now = time.time()
                if self.read.title(img) or tela.is_loading(img):
                    self.after, playing = None, 0
                    self.match()
                    continue
                if self.after:
                    self.last_board(img, now)
                if now - clocked >= CLOCKED:
                    clocked = now
                    playing = playing + 1 if self.read.clock(img) is not None else 0
                if playing == 2:           # turned on in the middle of a match
                    playing = 0
                    self.playing(late=True)
                elif not playing and self.state.stage is None:
                    self.state.stage = 'fora'
                    self.tell()
                self.nap(IDLE)
            except OutOfGame:
                self.say('O jogo não está na frente no celular.')
                self.rest()
                time.sleep(IDLE)
            except (MotorError, subprocess.SubprocessError, OSError) as e:
                self.say(problem(str(e)))
                self.rest()
                time.sleep(IDLE)

    def match(self):
        """From the draft (or the loading screen) to the end of the match, or to a draft that fell."""
        try:
            missing, clock, asked = None, Clock(), 0
            while True:
                img = self.see()
                self.say(None)
                d = self.read.read(img)
                if d['tela'] == 'carregamento':
                    self.loading(img)
                    break
                if d['tela'] == 'draft':
                    missing = None
                    self.state.draft(d)
                    before = self.sent
                    self.tell()
                    if before != self.sent:
                        self.keep(img)
                else:
                    now = time.time()
                    missing = missing or now
                    if now - missing > GONE:
                        return
                    if now - asked > 2:      # the loading screen went by unseen: the match is on
                        asked = now
                        if clock.read(self.read.clock(img), now):
                            break
                time.sleep(PACE[self.source])
            self.state.stage, self.state.previews, self.state.ours = 'partida', [None] * 5, [None] * 5
        finally:
            self.rest()
            if self.state.stage == 'draft':
                self.state.stage = 'fora'
                self.state.previews, self.state.ours = [None] * 5, [None] * 5
                self.tell()
        self.playing()

    def loading(self, img):
        known = {t: self.state.teams[t]['picks'] for t in TEAMS}

        def cards():
            self.state.loading(self.read.loading(img), self.read.named(img, known))
            self.tell()
        cards()
        self.keep(img, '_carga')
        # the enemies first; the windows are read by another thread, so that a tap never waits for a text
        order, tries = [5, 6, 7, 8, 9, 0, 1, 2, 3, 4], [0] * 10
        reading, self.doubt = {}, {}
        try:
            img = self.shot()       # the taps and what they open are looked at on the phone itself, by the program that taps
        except MotorError as e:     # no cable: the cards are still read in the window
            if self.source != 'janela':
                raise
            self.say(problem(str(e)))
            self.rest()
            tries = [9] * 10
        base = {k: img.crop(tela.page_box(k)) for k in order}
        with ThreadPoolExecutor(1) as reader:
            on = True
            while on:
                self.pages(reading)
                left = [k for k in order if not self.card(k)['runas'] and k not in reading and tries[k] < 4]
                if left:
                    k = min(left, key=lambda k: (tries[k], order.index(k)))
                    tries[k] += 1
                    page, on = self.open(k, base[k])
                    if page:
                        self.keep(page, '_runas%d' % k)
                        reading[k] = reader.submit(self.read.page, page)
                elif reading:
                    time.sleep(0.05)
                else:            # the ten are read: only waits, and completes what a card did not show at first
                    if self.source == 'janela':
                        self.rest()
                    img = self.see()
                    on = tela.is_loading(img)
                    if on and any(not c['campeao'] or not all(c['feiticos']) for t in TEAMS for c in self.state.cards[t]):
                        cards()
                    time.sleep(0.4 if self.source == 'janela' else 1)
            wait(reading.values())
            self.pages(reading)

    def pages(self, reading):
        """The windows already read go to their cards; one that was not read whole is opened again."""
        for k in [k for k, f in reading.items() if f.done()]:
            page, icon = reading.pop(k).result(), self.card(k)['fundamental']
            if len(page) == 4 and icon and icon not in page:
                page = [icon] + page      # the four below it, with its name unread
            again, self.doubt[k] = self.doubt.get(k) == page, page
            # the keystone's icon says whose window this is; two windows alike mean that it was the icon that was misread
            if len(page) == 5 and (not icon or icon == page[0] or again):
                self.card(k)['fundamental'] = page[0]
                self.card(k)['runas'] = page
                self.tell()

    def card(self, k):
        return self.state.cards[TEAMS[k // 5]][k % 5]

    def part(self, box):
        """A piece of the screen, by its place in 2756 x 1268: many times faster than the whole."""
        img = self.motor.shot(tela.on_phone(*box[:2], self.size) + tela.on_phone(*box[2:], self.size))
        size = box[2] - box[0], box[3] - box[1]
        return img if img.size == size else img.resize(size, Image.BILINEAR)

    def still(self):
        """The loading screen is there at this very moment: looked at before every tap."""
        return tela.red_framed(self.part((0, 1130, tela.W, 1160))) or tela.framed(self.part((0, 200, tela.W, 230)))

    def open(self, k, base):
        """Taps card k's keystone and closes the window again: (its picture or None, the loading screen is still there)."""
        if not self.still():
            return None, False
        self.tap(tela.CARD_X[k % 5] + tela.RUNE_DX, tela.LINE_Y[TEAMS[k // 5]])
        box, before, until = tela.page_box(k), None, time.time() + OPENS
        while time.time() < until:
            now = self.part(box)
            if tela.changed(base, now):
                if before and not tela.changed(before, now, 0.01):    # it stopped moving
                    break
                before = now
        else:
            return None, self.still()
        if not self.still():
            return now, False
        self.tap(*NEUTRAL)
        until = time.time() + CLOSES
        while time.time() < until and tela.changed(base, self.part(box)):
            pass
        return now, True

    def playing(self, late=False):
        """The match: the clock now and then, until the final scoreboard, another draft or no clock for a while."""
        self.state.stage, self.state.late, self.state.clock = 'partida', late, None
        self.tell()
        clock, course, bag, seen, pace = Clock(), Course(), Bag(), time.time(), 2.5
        while time.time() - seen < GONE:
            time.sleep((QUICK if bag.near(time.time()) else WATCH) if self.source == 'janela' else pace)
            try:
                img = self.see(CLOCK_ROWS)
                self.say(None)
            except (MotorError, subprocess.SubprocessError, OSError) as e:
                self.say(problem(str(e)))
                seen = time.time()     # the cable, not the match
                continue
            now = time.time()
            told = self.read.clock(img)
            if told is None and self.source == 'janela' and self.state.clock:
                self.follow(course, bag, img, now)      # the shop hides the clock, not the gold
            over = self.read.ended(img) if told is None else None
            if over or told is None and self.read.title(img):
                self.end(over, now)
                break
            seen = now if told is not None else seen
            new = clock.read(told, now)
            if new:
                pace = PLAYING
                if far(self.state.clock, new):
                    self.state.clock = new
                    self.tell()
            elif told is not None:
                pace = 2.5
            if told is not None and self.source == 'janela' and self.state.clock:
                self.follow(course, bag, img, now)
        self.state.stage = 'fora'
        self.tell()

    def follow(self, course, bag, img, now):
        c = self.state.clock
        hud, board = self.read.hud(img), self.read.board(img)
        if self.state.late:
            if not board or not all(r['campeao'] for t in TEAMS for r in board[t]):
                return
            self.state.adopt(board)
            self.state.clock = c      # another match starts with none
            self.tell()
        t, shop = round(c['segundos'] + now - c['em'] / 1000), self.read.shop(img, hud['ouro'])
        hud['acumulos'] = None if shop or board else self.read.stacks(img)      # they cover the user's effects
        mine = shop if shop is not None or not board or board['eu'] is None else board['nos'][board['eu']]['itens']
        done = bag.look(now, t, hud['ouro'], mine)
        for told in ([{'tipo': 'andamento', 't': t, 'compra': done}] if done else []) + course.look(t, hud, shop, board):
            print(json.dumps({**told, 'n': self.state.n}, ensure_ascii=False), flush=True)

    def end(self, over, now):
        """The match is over: who won, told at once; its final scoreboard comes a few screens later (last_board)."""
        if not over or not self.state.clock or self.state.late:
            return
        c = self.state.clock
        t = round(c['segundos'] + now - c['em'] / 1000)
        print(json.dumps({'tipo': 'andamento', 't': t, **({} if over[1] == 'RECRIAÇÃO' else {'venceu': over[1] == 'VITÓRIA'}), 'n': self.state.n}, ensure_ascii=False), flush=True)
        self.after = {'t': t, 'until': now + FINAL, 'looks': 0}

    def last_board(self, img, now):
        """The final scoreboard, once the user gets to it: everybody's items, gold and kills as the match ended."""
        if now > self.after['until']:
            self.after = None
            return
        over = self.read.ended(img)
        if not over or over[0] != 'placar':
            return
        known = {t: [c['campeao'] for c in self.state.cards[t]] for t in TEAMS} if self.state.cards else {t: self.state.teams[t]['picks'] for t in TEAMS}
        board = self.read.final(img, known)
        self.after['looks'] += 1
        if board and (all(r['kda'] and r['ouro'] is not None and False not in r['itens'] for t in TEAMS for r in board[t]) or self.after['looks'] >= LOOKS):
            print(json.dumps({'tipo': 'andamento', 't': self.after['t'], 'quadro': {**board, 'fim': True}, 'n': self.state.n}, ensure_ascii=False), flush=True)
            self.after = None
        elif self.after['looks'] >= 5 * LOOKS:
            self.after = None

    def close(self):
        self.rest()
        self.read.text.close()


def problem(text):
    """adb's words as something the user can act on."""
    low = text.lower()
    if 'unauthorized' in low:
        return 'O celular pede autorização: aceite a depuração USB na tela dele.'
    if 'no devices' in low or 'not found' in low or 'offline' in low or 'closed' in low:
        return 'Celular desconectado: confira o cabo e a depuração USB.'
    return 'Não consegui ler o celular: ' + text[:160]


def main():
    record = sys.argv[sys.argv.index('--gravar') + 1] if '--gravar' in sys.argv else None
    sys.stdout.reconfigure(encoding='utf-8')
    f = None
    try:
        with coletor.Lock():
            f = Follower(record)
            f.read.text.start()

            def end():      # the app went away: this goes too
                sys.stdin.read()
                f.close()
                os._exit(0)
            threading.Thread(target=end, daemon=True).start()
            f.tell()
            f.run()
    except (coletor.Fatal, coletor.Stop) as e:
        print(json.dumps({'tipo': 'fim', 'texto': str(e)}, ensure_ascii=False), flush=True)
    finally:
        if f:
            f.close()


if __name__ == '__main__':
    main()
