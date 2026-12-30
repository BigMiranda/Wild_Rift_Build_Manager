"""The live reader (docs/ao-vivo-celular.md): follows the user's phone from the draft to the end of the match and tells the
app what it sees, one JSON per line on the standard output, only when something changes.

  python tools/aovivo/seguir.py                 # what the app runs (LiveReaderService); it ends when its input closes
  python tools/aovivo/seguir.py --gravar pasta  # also keeps the screenshots it read (they have players' names: never versioned)

It only looks, except on the loading screen: there it taps the ten keystones, one at a time, to open and read each
player's runes, and only while a screenshot of that moment still shows the loading screen. The names of the players are
never read.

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
FREE = 2.0                 # s between looks at scrcpy's window in both
PACE = {'janela': 0.2, 'cabo': 0.35}   # s between looks in the draft
GONE = 45.0               # s with no draft (or no clock) before saying the user is out of the match
OPENS, CLOSES = 1.2, 0.8  # s a rune window has to open and to close
NEUTRAL = (2600, 300)     # a tap here closes the window: nothing of the loading screen is there


def empty_team():
    return {'bans': [None] * 5, 'picks': [None] * 5, 'rotas': [None] * 5}


class State:
    """What is known of the match, merged reading by reading; pure (test_seguir.py)."""

    def __init__(self):
        self.n = 0
        self.reset(None)      # nothing looked at yet
        self.n = 0

    def reset(self, stage):
        """Another draft begins: nothing of the last one stays."""
        self.n += 1
        self.stage, self.first, self.me, self.lane = stage, None, None, None
        self.phase = None
        self.teams = {t: empty_team() for t in TEAMS}
        self.previews = [None] * 5
        self.cards = None
        self.clock = None
        self.seen = {}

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
        # only the enemies' (an ally's is never told), and only of who has not picked
        shown = d['eles']['previas'] if d['fase'] == 'escolhas' else [None] * 5
        for i, v in enumerate(shown):
            v2 = self.twice(('previa', i), v)
            self.previews[i] = None if self.teams['eles']['picks'][i] else v2 if v else None

    def same(self, d):
        """The draft on the screen is the one already known (the title was hidden for a while)."""
        pairs = [(a, b) for t in TEAMS for a, b in zip(self.teams[t]['picks'], d[t]['picks']) if a and b]
        return self.stage == 'fora' and bool(pairs) and all(a == b for a, b in pairs)

    def loading(self, d, named):
        if self.stage != 'carregamento':
            if self.stage != 'draft':     # a mode without this draft, or the reader began here
                self.reset('carregamento')
            self.stage, self.previews = 'carregamento', [None] * 5
            self.cards = {t: [{'campeao': None, 'rota': lane, 'feiticos': [None, None], 'fundamental': None, 'runas': []} for lane in tela.LANES] for t in TEAMS}
        for t in TEAMS:
            for card, seen, name in zip(self.cards[t], d[t], named[t]):
                card['campeao'] = card['campeao'] or name
                card['fundamental'] = card['fundamental'] or seen['fundamental']
                card['feiticos'] = [a or b for a, b in zip(card['feiticos'], seen['feiticos'])]
        if d['eu'] is not None:
            self.lane = tela.LANES[d['eu']]

    def told(self):
        """What goes to the app."""
        return {'tipo': 'leitura', 'n': self.n, 'etapa': self.stage, 'fase': self.phase, 'primeira': self.first, 'eu': self.me, 'rota': self.lane,
                'times': self.teams, 'previas': self.previews, 'cartas': self.cards, 'relogio': self.clock}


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
        playing = 0
        while True:
            try:
                img = self.see(LOOK_ROWS)
                self.say(None)
                playing = playing + 1 if self.read.clock(img) is not None else 0
                if self.read.title(img) or tela.is_loading(img):
                    self.match()
                elif playing == 2:           # turned on in the middle of a match
                    self.playing()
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
            self.state.stage, self.state.previews = 'partida', [None] * 5
        finally:
            self.rest()
            if self.state.stage == 'draft':
                self.state.stage = 'fora'
                self.state.previews = [None] * 5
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

    def playing(self):
        """The match: the clock now and then, until the final scoreboard, another draft or no clock for a while."""
        self.state.stage = 'partida'
        self.tell()
        clock, seen, pace = Clock(), time.time(), 2.5
        while time.time() - seen < GONE:
            self.nap(pace)
            try:
                img = self.see(CLOCK_ROWS)
                self.say(None)
            except (MotorError, subprocess.SubprocessError, OSError) as e:
                self.say(problem(str(e)))
                seen = time.time()     # the cable, not the match
                continue
            now = time.time()
            told = self.read.clock(img)
            if told is None and (self.read.title(img) or self.read.over(img)):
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
        self.state.stage = 'fora'
        self.tell()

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
