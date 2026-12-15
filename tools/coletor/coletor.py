"""The match-history collector: opens the main account's profile on a phone over adb (a secondary account logged in)
and saves every end-of-match screen of each match not collected yet.

It only opens screens, taps and takes screenshots, like a person would; it reads nothing from the game's memory or
network. It runs when the user starts it, never during a match of theirs. Reading the screenshots into data is the
Rodada 23 reader's job; this one only collects.

  python tools/coletor/coletor.py referencias lista.png partida.png estatisticas.png   # once, from three screenshots
  python tools/coletor/coletor.py coletar                 # the new matches (stops at the first one already collected)
  python tools/coletor/coletor.py coletar --limite 3 --sem-dicas
  python tools/coletor/coletor.py coletar --historico     # also older ones not collected, going down the list
  python tools/coletor/coletor.py coletar --historico --campeao Ornn   # only the matches played with Ornn
  python tools/coletor/coletor.py coletar --dia 2026-11-22 --campeao Ornn --sem-dicas   # only one day's
  python tools/coletor/coletor.py coletar --recoletar --limite 60   # also again the ones collected before FIXED_AT
  python tools/coletor/coletor.py medir --visao geral --calibrar   # on a match's Estatísticas: one view, timed

A match is known by the date and time of its list row (read by linha.py), which no two matches share; the row's image
is only the fallback when the date does not read. The row's type label (Ranqueadas, Ranqueadas Lendárias...) goes to
the manifest with the date: each queue has its own levels.

The profile link and the phone's serial live outside the project, in the user's own folder
(%APPDATA%/wrbm-coletor/config.yml on Windows, ~/.config/wrbm-coletor/config.yml elsewhere, or COLETOR_CONFIG):
  link_perfil: https://wildrift.go.link/?type=FriendFinder&params=...
  serial: ...            # optional, when more than one phone is plugged in
"""
import argparse
import datetime
import io
import json
import os
import shutil
import subprocess
import sys
import time
import zlib
from concurrent.futures import ThreadPoolExecutor

import numpy as np
import yaml
from PIL import Image

import elo
import linha

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
OUT = os.path.join(ROOT, 'capturas', 'coletadas')
REFS = os.path.join(HERE, 'referencias')
# The screenshots are a temporary backup (the data read from them is what stays): WebP at quality 90 reads the same as
# PNG and is about ten times smaller; they are deleted after RETENTION_DAYS (config: retencao_dias).
EXT = '.webp'
RETENTION_DAYS = 60
# Matches collected before this moment (02/12/2026) came from a collector that sometimes saved the last tooltip again
# under the next bar's name (the pre-mitigation damage of enemies 2 and 3 was lost) and, in one fast test, took the
# Dados screens mid-count: `coletar --recoletar` collects them again.
FIXED_AT = '2026-12-02T22:50'


def keep(img, path):
    img.save(path, 'WEBP', quality=90, method=4)


def open_shot(folder, stem):
    for ext in (EXT, '.png'):
        if os.path.exists(os.path.join(folder, stem + ext)):
            return Image.open(os.path.join(folder, stem + ext))
    raise Stop('não achei %s em %s' % (stem, folder))
GAME = 'com.riotgames.league.wildrift'


def config_path():
    """The user's config, never inside the project (it holds their profile link)."""
    if os.environ.get('COLETOR_CONFIG'):
        return os.environ['COLETOR_CONFIG']
    base = os.environ.get('APPDATA') or os.path.join(os.path.expanduser('~'), '.config')
    return os.path.join(base, 'wrbm-coletor', 'config.yml')


def load_config():
    path = config_path()
    if not os.path.exists(path):
        raise Stop('falta a configuração em %s, com link_perfil (veja o LEIA-ME)' % path)
    return yaml.safe_load(open(path, encoding='utf-8')) or {}


MAIN_ACCOUNT = 'principal'


def accounts(cfg):
    """The user's accounts in the configuration: 'principal' (link_perfil) and each one under `contas` (name: link,
    or name: {link_perfil: link})."""
    out = {}
    if (cfg.get('link_perfil') or '').strip():
        out[MAIN_ACCOUNT] = cfg['link_perfil'].strip()
    for name, v in (cfg.get('contas') or {}).items():
        link = v.get('link_perfil') if isinstance(v, dict) else v
        if link and str(link).strip():
            out[str(name)] = str(link).strip()
    return out


def profile_link(cfg, account=None):
    """The profile link of an account (the main one by default)."""
    known = accounts(cfg)
    name = account or MAIN_ACCOUNT
    if name not in known:
        raise Stop('a conta "%s" não está na configuração (%s); as que estão: %s'
                   % (name, config_path(), ', '.join(sorted(known)) or 'nenhuma'))
    return known[name]


LAST_SHOT = [None]


class Stop(Exception):
    """The collector stops here, saving the screen it did not expect."""


def find_adb():
    for c in (os.environ.get('ADB'), shutil.which('adb'),
              os.path.join(os.environ.get('LOCALAPPDATA', ''), 'Android', 'Sdk', 'platform-tools', 'adb.exe'),
              os.path.expanduser('~/Android/Sdk/platform-tools/adb')):
        if c and os.path.isfile(c):
            return c
    raise Stop('adb não encontrado (defina ADB=<caminho do adb>)')


class Phone:
    def __init__(self, screens, serial=None, slow=1.0):
        self.adb = [find_adb()] + (['-s', serial] if serial else [])
        self.t = screens
        self.slow = slow
        self.ref_w, self.ref_h = screens['resolucao']
        self.sx = self.sy = 1.0
        self.last = None
        # The raw screenshot's layout once known: (header bytes, width, height); False = the phone has no gzip, use PNG
        self.raw = None

    def run(self, *args, binary=False, timeout=60):
        r = subprocess.run(self.adb + list(args), capture_output=True, timeout=timeout)
        if r.returncode != 0:
            raise Stop('adb falhou: ' + r.stderr.decode(errors='replace').strip())
        return r.stdout if binary else r.stdout.decode(errors='replace')

    def secs(self, wait):
        """A wait: a key of telas.yml's esperas or seconds."""
        return (wait if isinstance(wait, (int, float)) else self.t['esperas'][wait]) * self.slow

    def wait(self, key):
        time.sleep(self.secs(key))

    def shot(self, rows=None, before=''):
        """The screen. The phone's PNG took 1.8 s (encoding it on the phone); the raw pixels through gzip -1 take 0.7 s,
        and only the band of rows a tooltip can be in 0.5 s (02/12/2026). `rows` (phone pixels): only those rows are
        read, the rest of the image is black. `before`: shell commands run first in the same adb call (taps, sleeps)."""
        if self.raw is False:
            if before:
                self.run('shell', before.rstrip('; '))
            return self._keep(Image.open(io.BytesIO(self.run('exec-out', 'screencap', '-p', binary=True))).convert('RGB'))
        cut = ''
        if rows and self.raw:
            hdr, w, h = self.raw
            y0, y1 = max(0, int(rows[0])), min(h, int(rows[1]))
            cut = ' | tail -c +%d | head -c %d' % (hdr + y0 * w * 4 + 1, (y1 - y0) * w * 4)
        data = self.run('exec-out', before + 'screencap' + cut + ' | gzip -1', binary=True)
        try:
            data = zlib.decompress(data, 16 + zlib.MAX_WBITS)
        except zlib.error:
            if self.raw is None:   # no gzip on this phone: PNG from now on
                self.raw = False
                return self.shot()
            raise Stop('a print crua do celular não veio inteira')
        if cut:
            hdr, w, h = self.raw
            band = Image.frombuffer('RGBA', (w, y1 - y0), data, 'raw', 'RGBA', 0, 1).convert('RGB')
            img = Image.new('RGB', (w, h))
            img.paste(band, (0, y0))
            return self._keep(img, whole=False)
        w, h, fmt = (int(v) for v in np.frombuffer(data[:12], dtype='<u4'))
        hdr = len(data) - w * h * 4
        if fmt != 1 or hdr not in (12, 16):   # not RGBA_8888
            if self.raw is None:
                self.raw = False
                return self.shot()
            raise Stop('a print crua do celular veio num formato inesperado (%d)' % fmt)
        self.raw = (hdr, w, h)
        return self._keep(Image.frombuffer('RGBA', (w, h), data[hdr:], 'raw', 'RGBA', 0, 1).convert('RGB'))

    def _keep(self, img, whole=True):
        w, h = img.size
        if h > w:
            raise Stop('a tela está em retrato: o jogo não está aberto em primeiro plano')
        self.sx, self.sy = w / self.ref_w, h / self.ref_h
        self.last = img
        if whole:
            LAST_SHOT[0] = img
        return img

    def tap_shot(self, steps, rows=None):
        """Taps and waits, then the screenshot, in one adb call: [(point, wait), ...] (each adb call costs ~0.1 s)."""
        self.in_game()
        before = ''
        for at, wait in steps:
            x, y = self.xy(at)
            before += 'input tap %d %d; ' % (x, y)
            if wait:
                before += 'sleep %.2f; ' % self.secs(wait)
        return self.shot(rows, before)

    def xy(self, p):
        return int(round(p[0] * self.sx)), int(round(p[1] * self.sy))

    def tap(self, p, wait=None):
        self.in_game()
        x, y = self.xy(p)
        self.run('shell', 'input', 'tap', str(x), str(y))
        if wait:
            self.wait(wait)

    def swipe(self, s, wait=None):
        self.in_game()
        (x1, y1), (x2, y2) = self.xy(s['de']), self.xy(s['ate'])
        self.run('shell', 'input', 'swipe', str(x1), str(y1), str(x2), str(y2), str(s['ms']))
        if wait:
            self.wait(wait)

    def focus(self):
        out = self.run('shell', 'dumpsys', 'window')
        focus = [line for line in out.splitlines() if 'mCurrentFocus' in line and 'null' not in line]
        return focus[-1].strip() if focus else None

    def in_game(self, force=False, grace=30):
        """Never touches anything but the game: stops when another app is in front (checked at most every 8 s).
        A notification banner takes the focus for a few seconds (a WhatsApp message stopped a run, 02/12/2026): it
        waits, touching nothing, up to `grace` s for the game to come back before stopping."""
        if not force and time.time() - getattr(self, 'checked', 0) < 8:
            return
        focus = self.focus()
        until = time.time() + grace
        warned = False
        while (not focus or GAME not in focus) and time.time() < until:
            if not warned:
                print('o jogo saiu do primeiro plano (%s): esperando até %d s, sem tocar em nada' % (focus or '?', grace))
                warned = True
            time.sleep(2)
            focus = self.focus()
        if not focus or GAME not in focus:
            raise Stop('o Wild Rift não está em primeiro plano: ' + (focus or '?'))
        if warned:
            print('o jogo voltou ao primeiro plano: seguindo')
            time.sleep(2)   # the banner's slide out
        self.checked = time.time()

    def open_link(self, url):
        self.run('shell', 'am', 'start', '-a', 'android.intent.action.VIEW', '-d', "'" + url + "'")
        self.wait('abrir_link')


# ---------- screen checks and the match key ----------

def crop(img, box, sx=1.0, sy=1.0):
    x1, y1, x2, y2 = box
    return img.crop((int(x1 * sx), int(y1 * sy), int(x2 * sx), int(y2 * sy)))


def gray(img, size=None):
    if size:
        img = img.resize(size)
    return np.asarray(img.convert('L'), dtype=np.float32)


def differs(a, b):
    """Mean absolute difference of two grayscale arrays, 0-255."""
    return float(np.mean(np.abs(a - b)))


def make_refs(screens, files):
    os.makedirs(REFS, exist_ok=True)
    for name, path in zip(('lista', 'partida', 'estatisticas'), files):
        img = Image.open(path).convert('RGB')
        sx, sy = img.size[0] / screens['resolucao'][0], img.size[1] / screens['resolucao'][1]
        crop(img, screens['conferir'][name], sx, sy).save(os.path.join(REFS, name + '.png'))
    # The first match's details button, where it sits when the list is at the top.
    lst = Image.open(files[0]).convert('RGB')
    sx, sy = lst.size[0] / screens['resolucao'][0], lst.size[1] / screens['resolucao'][1]
    x, r = screens['lista']['botao_x'], screens['lista']['botao_raio']
    y = screens['lista']['primeiro_botao_y']
    crop(lst, (x - r, y - r, x + r, y + r), sx, sy).save(os.path.join(REFS, 'botao.png'))
    print('referências salvas em', REFS)


def view_refs(folder):
    screens = yaml.safe_load(open(os.path.join(HERE, 'telas.yml'), encoding='utf-8'))
    box = screens['estatisticas']['dados']['rotulo']
    for i, view in enumerate(screens['estatisticas']['dados']['visoes']):
        img = open_shot(folder, '10-dados-%d-%s' % (i, view)).convert('RGB')
        sx, sy = img.size[0] / screens['resolucao'][0], img.size[1] / screens['resolucao'][1]
        crop(img, box, sx, sy).save(os.path.join(REFS, 'visao-%s.png' % view))
    print('rótulos das visões salvos em', REFS)


def on_screen(phone, name, tries=4):
    ref = Image.open(os.path.join(REFS, name + '.png'))
    for _ in range(tries):
        img = phone.shot()
        part = crop(img, phone.t['conferir'][name], phone.sx, phone.sy)
        if differs(gray(part, ref.size), gray(ref)) < 22:
            return img
        # The list of the account logged in on the phone (14/12/2026) has one more tab (Reputação), so its PARTIDAS
        # tab sits elsewhere, and two buttons per row (details, then the replay where the details button is on another
        # account's list): the details buttons say it is the list, and where they are is where the collector taps.
        if name == 'lista':
            button = Image.open(os.path.join(REFS, 'botao.png'))
            L = phone.t['lista']
            for x in (L['botao_x'], L.get('botao_x_conta_aberta')):
                if x is None:
                    continue
                if find_buttons(dict(phone.t, lista=dict(L, botao_x=x)), img, button, phone.sx, phone.sy):
                    if x != L['botao_x']:
                        print('a lista da conta aberta no celular: o botão de detalhes fica em x %d' % x)
                        L['botao_x'] = x
                    return img
        time.sleep(1.0 * phone.slow)
    raise Stop('a tela esperada (%s) não apareceu' % name)


def find_buttons(screens, img, ref_button, sx, sy):
    """The y (reference pixels) of each match's details button in the list, top to bottom."""
    L = screens['lista']
    x, r = L['botao_x'], L['botao_raio']
    y0, y1 = L['y_visivel']
    strip = gray(crop(img, (x - r, y0, x + r, y1), sx, sy), (2 * r, y1 - y0))
    tpl = gray(ref_button, (2 * r, 2 * r))
    scores = []
    for y in range(0, strip.shape[0] - 2 * r, 2):
        scores.append((differs(strip[y:y + 2 * r], tpl), y))
    found = []
    for s, y in sorted(scores):
        if s > 18:
            break
        if all(abs(y - f) > 3 * r for f in found):
            found.append(y)
    return sorted(y0 + y + r for y in found)


def match_key(screens, img, y, sx, sy):
    k = screens['lista']['chave']
    box = (k['x'][0], y + k['dy'][0], k['x'][1], y + k['dy'][1])
    if box[1] < screens['lista']['y_visivel'][0] or box[3] > screens['lista']['y_visivel'][1]:
        return None, None
    part = crop(img, box, sx, sy)
    return part, gray(part, (230, 27))


class Index:
    """The matches already collected (capturas/coletadas/indice.json): of each, the date and time of its list row (the
    identity), its type and the row's image key (the fallback when a date does not read). Entries from before the
    date was read get it from the folder's saved row; their type when the list shows them again."""

    def __init__(self, out=None):
        self.out = out or OUT
        self.path = os.path.join(self.out, 'indice.json')
        self.items = json.load(open(self.path, encoding='utf-8')) if os.path.exists(self.path) else []
        self.keys = [np.array(i['chave'], dtype=np.float32) for i in self.items]
        if self.migrate():
            self.save()

    def migrate(self, screens=None):
        screens = screens or yaml.safe_load(open(os.path.join(HERE, 'telas.yml'), encoding='utf-8'))
        L = screens['lista']
        changed = False
        for item in self.items:
            folder = os.path.join(self.out, item['pasta'])
            if item.get('data_hora'):
                fill_manifest(folder, item)
                continue
            try:
                row = open_shot(folder, '00-linha-da-lista').convert('RGB')
            except Stop:
                continue
            if row.size[0] != L['chave']['x'][1] - L['chave']['x'][0]:
                continue   # a whole row (saved since the date is read) has its date in the manifest
            x0, dy0 = L['data']['x'][0] - L['chave']['x'][0], L['data']['dy'][0] - L['chave']['dy'][0]
            date = linha.read_date(row.crop((x0, dy0, x0 + L['data']['x'][1] - L['data']['x'][0],
                                             dy0 + L['data']['dy'][1] - L['data']['dy'][0])))
            if date:
                item['data_hora'] = date
                item.setdefault('tipo', None)
                fill_manifest(folder, item)
                changed = True
        return changed

    def find(self, date, key):
        """The index entry of this row: by its date when it reads, else by the image key."""
        found = self.entries(date, key)
        return found[0] if found else None

    def entries(self, date, key):
        """Every index entry of this row: a match collected again has one per folder (the old one stays)."""
        if date:
            return [i for i in self.items if i.get('data_hora') == date]
        return [i for i, k in zip(self.items, self.keys) if differs(key, k) < 9]

    def collected_at(self, item):
        """When a folder was collected ("AAAA-MM-DDTHH:MM"): its manifest, else its name (the collection's start)."""
        try:
            when = json.load(open(os.path.join(self.out, item['pasta'], 'manifesto.json'), encoding='utf-8')).get('coletado_em')
        except (OSError, ValueError):
            when = None
        if when:
            return when[:16]
        try:
            return datetime.datetime.strptime(item['pasta'][:17], '%Y-%m-%d_%H%M%S').isoformat(timespec='minutes')
        except ValueError:
            return ''

    def stale(self, date, key, before):
        """Known, but every folder of it was collected before `before` (a date or a date and time, ISO): to collect
        again (`coletar --recoletar`)."""
        found = self.entries(date, key)
        return bool(found) and max(self.collected_at(i) for i in found) < before

    def known(self, date, key, kind=None):
        item = self.find(date, key)
        if item is not None and kind and not item.get('tipo'):
            item['tipo'] = kind
            self.save()
            update_manifest(os.path.join(self.out, item['pasta']), {'tipo': kind})
        return item is not None

    def of_account(self, account=None):
        """The entries of one account (those from before accounts are the main one's)."""
        name = account or MAIN_ACCOUNT
        return [i for i in self.items if (i.get('conta') or MAIN_ACCOUNT) == name]

    def add(self, folder, key, date=None, kind=None, account=None):
        self.items.append({'pasta': folder, 'data_hora': date, 'tipo': kind, 'conta': account or MAIN_ACCOUNT,
                           'chave': np.round(key).astype(int).tolist()})
        self.keys.append(key)
        self.save()

    def save(self):
        os.makedirs(self.out, exist_ok=True)
        json.dump(self.items, open(self.path, 'w', encoding='utf-8'))


def fill_manifest(folder, item):
    """A manifest from before the date was read gets the index's date and type (what the app reads)."""
    path = os.path.join(folder, 'manifesto.json')
    if not os.path.exists(path):
        return
    m = json.load(open(path, encoding='utf-8'))
    missing = {k: item.get(k) for k in ('data_hora', 'tipo') if item.get(k) and not m.get(k)}
    if missing:
        update_manifest(folder, missing)


def update_manifest(folder, fields):
    path = os.path.join(folder, 'manifesto.json')
    if not os.path.exists(path):
        return
    m = json.load(open(path, encoding='utf-8'))
    m.update(fields)
    json.dump(m, open(path, 'w', encoding='utf-8'), ensure_ascii=False, indent=1)


def read_row(screens, img, y, sx, sy, types):
    """The date and time ('2026-11-30T23:51') and the type of the row at y; (None, None) when off the list."""
    date_crop, type_crop = linha.row_crops(screens, img, y, sx, sy)
    if date_crop is None:
        return None, None
    return linha.read_date(date_crop), types.name(type_crop)


def whole_row(screens, img, y, sx, sy):
    """The whole list row (avatar, result, type, KDA, gold, items, date), saved with the match."""
    L = screens['lista']
    y0, y1 = max(L['y_visivel'][0], y - 100), min(L['y_visivel'][1], y + 100)
    return crop(img, (170, y0, 2410, y1), sx, sy)


# ---------- one match ----------

def select_view(p, view, v):
    """Picks a Dados view in the menu and checks the menu's label changed (retries: a tap can be eaten by a tooltip)."""
    S = p.t['estatisticas']
    ref_path = os.path.join(REFS, 'visao-%s.png' % view)
    ref = Image.open(ref_path) if os.path.exists(ref_path) else None
    for _ in range(3):
        img = p.tap_shot([(S['dados']['menu'], 'menu'), (v['menu'], 'visao')])
        if ref is None:
            return img
        if differs(gray(crop(img, S['dados']['rotulo'], p.sx, p.sy), ref.size), gray(ref)) < 18:
            return settled(p, img)
        p.tap(S['fechar_dica'], 'dica')
    raise Stop('a visão %s não abriu no menu da aba Dados' % view)


def settled(p, img, most=5):
    """The Dados numbers and bars count up for about a second after a view switch (02/12/2026: still moving at 0.8 s,
    still at 1.1 s). A screen taken mid-count gives wrong cells, and every tooltip of the view is cut against it: the
    table's rows are read again until nothing changed (two still screens differ in 0 pixels)."""
    y0, y1 = int(200 * p.sy), int(1100 * p.sy)
    for _ in range(most):
        again = p.shot((y0, y1))
        box = (0, y0, img.size[0], y1)
        if int(np.sum(np.abs(gray(again.crop(box)) - gray(img.crop(box))) > 28)) < 50:
            return img
        img = p.shot()
    raise Stop('a aba Dados não parou de mudar')


def empty_bar(p, base, at, limit):
    """A bar with value 0: the start of its track is dark (measured on the screenshot already taken)."""
    x, y = p.xy(at)
    a = np.asarray(base.crop((x - int(62 * p.sx), y - 2, x - int(52 * p.sx), y + 3)), dtype=np.int16)
    return float(np.median(a.max(axis=2).max(axis=1))) < limit


class Match:
    def __init__(self, phone, folder):
        self.p = phone
        self.dir = folder
        self.files = []
        self.closing = []   # the taps that close the last tooltip, sent with the next bar's tap (one adb call)
        # Saving a screen as WebP takes 1.1 s on the PC (a tooltip's crop 0.15 s): it runs beside the phone's work
        self.pool = ThreadPoolExecutor(2)
        self.jobs = []
        os.makedirs(folder, exist_ok=True)

    def store(self, img, name):
        self.jobs.append(self.pool.submit(keep, img, os.path.join(self.dir, name + EXT)))

    def finish(self):
        """Waits for the files still being saved (and raises what failed)."""
        self.flush()
        for j in self.jobs:
            j.result()
        self.jobs = []
        self.pool.shutdown()

    def save(self, name, what, img=None, **extra):
        img = img or self.p.shot()
        self.store(img, name)
        self.files.append(dict({'arquivo': name + EXT, 'mostra': what}, **extra))
        return img

    def close_tip(self, side, other=False):
        """Closes a tooltip by tapping the header away from it: the tall tooltip of the first enemy's bar in the
        "Dano sofrido" view covered the middle of the header, where the tap to close went, and stayed open; the next
        bar's tap fell on it (02/12/2026). `other`: the middle too, then the other side, for one that stayed open."""
        S = self.p.t['estatisticas']
        sides = S.get('fechar_dica_lados', {})
        self.closing = [(sides.get(side, S['fechar_dica']), 'dica')]
        if other:
            self.closing += [(S['fechar_dica'], 'dica'), (sides.get('i' if side == 'a' else 'a', S['fechar_dica']), 'dica')]

    def flush(self):
        """The closing taps still waiting for a next bar (at the end of a view)."""
        for at, wait in self.closing:
            self.p.tap(at, wait)
        self.closing = []

    def tip_rows(self, at):
        """The rows tip_box looks at (and its margin): the only part of the screen a tooltip's screenshot reads."""
        p = self.p
        y = at[1] * p.sy
        return int(max(200 * p.sy, y - 320 * p.sy)) - 16, int(min(p.ref_h * p.sy, y + 320 * p.sy)) + 16

    def tap_tip(self, at):
        """The closing taps of the last tooltip, this bar's tap and the screenshot of its rows, in one adb call."""
        img = self.p.tap_shot(self.closing + [(at, 'dica_abrir')], self.tip_rows(at))
        self.closing = []
        return img

    def tip_box(self, base, img, at):
        """What changed near the tap and below the header (the background behind the title is animated): the box."""
        p = self.p
        x, y = p.xy(at)
        x0, y0 = max(0, x - int(700 * p.sx)), max(int(200 * p.sy), y - int(320 * p.sy))
        x1, y1 = min(img.size[0], x + int(700 * p.sx)), min(img.size[1], y + int(320 * p.sy))
        d = np.abs(gray(img.crop((x0, y0, x1, y1))) - gray(base.crop((x0, y0, x1, y1)))) > 28
        ys, xs = np.nonzero(d)
        xs, ys = xs + x0, ys + y0
        if len(xs) < 200:
            return None
        m = 12
        return (max(0, xs.min() - m), max(0, ys.min() - m), min(img.size[0], xs.max() + m), min(img.size[1], ys.max() + m))

    def tooltip(self, base, name, what, at, side=None):
        """Taps a bar and keeps only what changed on screen (the tooltip), cropped from the full screenshot."""
        img = self.tap_tip(at)
        box = self.tip_box(base, img, at)
        last = getattr(self, 'last_tip', None)
        stale = box and last and max(abs(u - v) for u, v in zip(box, last[0])) <= 4
        if stale and differs(gray(img.crop(box), (64, 64)), last[1]) < 4:
            # the very tooltip of the last bar: it did not close and this tap fell on it. Close it, tap again.
            print('a dica anterior não fechou: fechando de novo (%s)' % name)
            self.close_tip(side, other=True)
            img = self.tap_tip(at)
            box = self.tip_box(base, img, at)
        if box is None:
            self.last_tip = None
            self.files.append({'arquivo': None, 'mostra': what, 'toque': list(at), 'dica': False})
            return
        self.last_tip = (box, gray(img.crop(box), (64, 64)))
        self.store(img.crop(box), name)
        self.files.append({'arquivo': name + EXT, 'mostra': what, 'toque': list(at), 'recorte': [int(v) for v in box]})

    def collect(self, tips='uteis', progress=False):
        p, T = self.p, self.p.t
        S = T['estatisticas']
        self.save('01-placar', 'placar da partida: KDA, ouro, feitiços, itens e runa de cada jogador, duração')
        p.tap(T['partida']['estatisticas'], 'estatisticas')
        on_screen(p, 'estatisticas')

        # Dados: the seven views, and the tooltip of the bars whose tooltip adds something (telas.yml).
        D = S['dados']
        p.tap(S['abas']['dados'], 'aba')
        for i, (view, v) in enumerate(D['visoes'].items()):
            self.view(i, view, v, tips)

        # Runa and Item: one screen per player.
        self.players_and_charts(progress)

    def view(self, i, view, v, tips='uteis'):
        """One Dados view: its screen, and the tooltips of the bars whose tooltip adds something (telas.yml)."""
        p = self.p
        D = p.t['estatisticas']['dados']
        base = self.save('10-dados-%d-%s' % (i, view), 'Dados, visão ' + view, select_view(p, view, v))
        if tips != 'nenhuma':
            layout = D['layouts'][v['layout']]
            wanted = range(1, len(layout['aliadas']) + 1) if tips == 'todas' else v['dicas']
            for side, cols in (('a', layout['aliadas']), ('i', layout['inimigas'])):
                for r, y in enumerate(D['linhas']):
                    for c in wanted:
                        x = cols[c - 1]
                        what = 'dica da barrinha: visão %s, %s %d, coluna %d (%s)' % (
                            view, 'aliado' if side == 'a' else 'inimigo', r + 1, c, v['titulos'][c - 1])
                        if empty_bar(p, base, (x, y), D['barra_vazia_abaixo_de']):
                            self.files.append({'arquivo': None, 'mostra': what, 'toque': [x, y], 'barra_vazia': True})
                            continue
                        self.tooltip(base, '11-dica-%s-%s%d-col%d' % (view, side, r + 1, c), what, (x, y), side)
                        self.close_tip(side)
            self.flush()
        return base

    def players_and_charts(self, progress):
        p, T = self.p, self.p.t
        S = T['estatisticas']
        J = S['jogadores']
        for tab, n in (('runa', 20), ('item', 30)):
            p.tap(S['abas'][tab], 'aba')
            for side, x in (('a', J['x_aliados']), ('i', J['x_inimigos'])):
                for r, y in enumerate(J['y']):
                    self.save('%d-%s-%s%d' % (n, tab, side, r + 1), '%s do %s %d' % (
                        'runas' if tab == 'runa' else 'itens', 'aliado' if side == 'a' else 'inimigo', r + 1),
                        p.tap_shot([((x, y), 'jogador')]))

        # Gráfico: gold and XP over the whole match, with the objectives' track.
        G = S['grafico']
        p.tap(S['abas']['grafico'], 'aba')
        self.save('40-grafico-ouro', 'gráfico da diferença de ouro, com a trilha de abates e objetivos', p.tap_shot([(G['ouro'], 'grafico')]))
        self.save('41-grafico-exp', 'gráfico da diferença de experiência, com a trilha de abates e objetivos', p.tap_shot([(G['exp'], 'grafico')]))
        p.tap(G['ouro'], 'grafico')

        # Progresso repeats the Dados columns (per player, and the team's sums): off unless asked.
        P = S['progresso']
        if progress:
            p.tap(S['abas']['progresso'], 'aba')
        subjects = [] if not progress else [('equipe', P['equipe'])] + [('par%d' % (i + 1), (P['jogadores_x'], y)) for i, y in enumerate(P['jogadores_y'])]
        for who, at in subjects:
            p.tap(at, 'jogador')
            for cat, cat_at in P['categorias'].items():
                p.tap(cat_at, 'categoria')
                p.swipe(P['lista_cima'], 'rolar')
                self.save('50-progresso-%s-%s-a' % (who, cat), 'Progresso, %s, %s (início da lista)' % (who, cat))
                p.swipe(P['lista_baixo'], 'rolar')
                self.save('50-progresso-%s-%s-b' % (who, cat), 'Progresso, %s, %s (fim da lista)' % (who, cat))

        p.tap(S['voltar'], 'voltar')
        on_screen(p, 'partida')
        p.tap(T['partida']['voltar'], 'voltar')
        on_screen(p, 'lista')
        self.finish()


# ---------- the columns' titles (once) ----------

def titles(args):
    """On a match's Estatísticas › Dados screen: taps each column's icon in the seven views and saves the tooltips
    (capturas/coletadas/titulos/), to name the columns in telas.yml once."""
    screens = yaml.safe_load(open(os.path.join(HERE, 'telas.yml'), encoding='utf-8'))
    cfg = load_config()
    p = Phone(screens, cfg.get('serial'), args.devagar)
    on_screen(p, 'estatisticas')
    S = screens['estatisticas']
    m = Match(p, os.path.join(OUT, 'titulos'))
    p.tap(S['abas']['dados'], 'aba')
    for i, (view, v) in enumerate(S['dados']['visoes'].items()):
        if args.visoes and view not in args.visoes.split(','):
            continue
        base = m.save('%d-%s' % (i, view), 'Dados, visão ' + view, select_view(p, view, v))
        for c, x in enumerate(S['dados']['layouts'][v['layout']]['icones']):
            m.tooltip(base, '%d-%s-col%d' % (i, view, c + 1), 'título da coluna %d, visão %s' % (c + 1, view),
                      (x, S['dados']['icones_y']))
            p.tap(S['fechar_dica'], 'dica')
    m.finish()
    json.dump(m.files, open(os.path.join(m.dir, 'manifesto.json'), 'w', encoding='utf-8'), ensure_ascii=False, indent=1)
    print('títulos salvos em', m.dir)


# ---------- the speed of a view (02/12/2026) ----------

def calibrate(p, m, base, v):
    """How long a tooltip takes to open and to close: for each wait, the screen against a tooltip given 1 s (open), the
    screen without it (close), and the next bar's tooltip after closing the last one with that wait (in a row).
    0 = the same screen; the collector's own check of a stale tooltip used < 4."""
    D, S = p.t['estatisticas']['dados'], p.t['estatisticas']
    col = D['layouts'][v['layout']]['aliadas'][v['dicas'][0] - 1]
    bar1, bar2 = (col, D['linhas'][0]), (col, D['linhas'][1])
    close = S.get('fechar_dica_lados', {}).get('a', S['fechar_dica'])

    def ref(bar):
        img = p.tap_shot([(bar, 1.0)], m.tip_rows(bar))
        box = m.tip_box(base, img, bar)
        p.tap(close, 1.0)
        if box is None:
            raise Stop('a dica da barra %s não abriu' % (bar,))
        return box, gray(img.crop(box), (64, 64))

    box1, ref1 = ref(bar1)
    box2, ref2 = ref(bar2)
    empty1 = gray(base.crop(box1), (64, 64))
    delays = (0, 0.05, 0.1, 0.15, 0.2, 0.3, 0.45)
    print('espera   abrir  fechar  em sequência   (0 = igual à referência; o mesmo toque 3 vezes, o pior)')
    rows = []
    for d in delays:
        opened, closed, chain = [], [], []
        for _ in range(3):
            img = p.tap_shot([(bar1, d)], m.tip_rows(bar1))
            opened.append(differs(gray(img.crop(box1), (64, 64)), ref1))
            img = p.tap_shot([(close, d)], m.tip_rows(bar1))
            closed.append(differs(gray(img.crop(box1), (64, 64)), empty1))
            p.wait(1.0)
            p.tap(bar1, 1.0)
            img = p.tap_shot([(close, d), (bar2, 1.0)], m.tip_rows(bar2))
            chain.append(differs(gray(img.crop(box2), (64, 64)), ref2))
            p.tap(close, 1.0)
        rows.append((d, max(opened), max(closed), max(chain)))
        print('%5.2f s  %6.1f  %6.1f  %6.1f' % rows[-1])
    first = lambda k: next((r[0] for r in rows if all(x[k] < 4 for x in rows if x[0] >= r[0])), None)
    print('sugestão: dica_abrir %s s, dica %s s (a menor espera a partir da qual tudo fica abaixo de 4)'
          % (first(1), max(first(2) or 0, first(3) or 0)))


def measure(args):
    """On a match's Estatísticas screen: one Dados view's tooltips, timed, into capturas/coletadas/teste-velocidade/
    (the index is not touched). --calibrar first measures how long a tooltip takes to open and close."""
    screens = yaml.safe_load(open(os.path.join(HERE, 'telas.yml'), encoding='utf-8'))
    for kv in (args.esperas or '').split(','):
        if kv:
            k, val = kv.split('=')
            screens['esperas'][k] = float(val)
    p = Phone(screens, load_config().get('serial'), args.devagar)
    on_screen(p, 'estatisticas')
    S = screens['estatisticas']
    views = list(S['dados']['visoes'].items())
    i = [k for k, _ in views].index(args.visao)
    folder = os.path.join(OUT, 'teste-velocidade', datetime.datetime.now().strftime('%Y-%m-%d_%H%M%S'))
    m = Match(p, folder)
    p.tap(S['abas']['dados'], 'aba')
    if args.calibrar:
        calibrate(p, m, select_view(p, args.visao, views[i][1]), views[i][1])
    started = time.time()
    m.view(i, args.visao, views[i][1])
    looked = time.time() - started
    m.finish()
    tips = [f for f in m.files if 'toque' in f and not f.get('barra_vazia')]
    json.dump({'segundos': round(looked, 1), 'esperas': screens['esperas'], 'arquivos': m.files},
              open(os.path.join(folder, 'manifesto.json'), 'w', encoding='utf-8'), ensure_ascii=False, indent=1)
    print('visão %s: %d dicas em %.1f s (%.2f s por dica; salvar terminou %.1f s depois) -> %s'
          % (args.visao, len(tips), looked, looked / max(1, len(tips)), time.time() - started - looked, folder))


# ---------- the app's check (Rodada 23, part 4) ----------

def check():
    """What the app's button checks before collecting: adb, an authorized phone, the game in front, the config with the
    link, the screens' references. Prints one JSON line."""
    out = {'adb': None, 'aparelho': None, 'jogo': False, 'config': False, 'referencias': False, 'ok': False, 'falta': []}
    try:
        adb = find_adb()
        out['adb'] = adb
        r = subprocess.run([adb, 'devices'], capture_output=True, timeout=20)
        devices = [line.split()[0] for line in r.stdout.decode(errors='replace').splitlines()[1:] if line.strip().endswith('device')]
        out['aparelho'] = devices[0] if devices else None
        if devices:
            w = subprocess.run([adb, '-s', devices[0], 'shell', 'dumpsys', 'window'], capture_output=True, timeout=20)
            focus = [line for line in w.stdout.decode(errors='replace').splitlines() if 'mCurrentFocus' in line and 'null' not in line]
            out['jogo'] = bool(focus) and GAME in focus[-1]
    except Exception as e:
        out['erro_adb'] = str(e)
    try:
        cfg = load_config()
        out['config'] = bool((cfg.get('link_perfil') or '').strip())
        out['contas'] = sorted(accounts(cfg), key=lambda n: (n != MAIN_ACCOUNT, n))
    except Exception:
        out['config'] = False
        out['contas'] = []
    out['config_caminho'] = config_path()
    out['referencias'] = os.path.exists(os.path.join(REFS, 'botao.png'))
    for key, msg in (('adb', 'o adb do Android SDK'), ('aparelho', 'um celular ligado e autorizado (depuração USB)'),
                     ('jogo', 'o Wild Rift aberto no celular, em primeiro plano'), ('config', 'o link do perfil, salvo na configuração'),
                     ('referencias', 'as referências das telas (coletor.py referencias)')):
        if not out[key]:
            out['falta'].append(msg)
    out['ok'] = not out['falta']
    print(json.dumps(out, ensure_ascii=False))


# ---------- retention ----------

def prune(days):
    """Deletes the screenshots of matches collected more than `days` ago; the manifest, the index and the data read
    from them (dados*.json, Rodada 23's reader) stay. Says which ones had not been read yet."""
    if not os.path.isdir(OUT) or days <= 0:
        return
    limit = time.time() - days * 86400
    for name in sorted(os.listdir(OUT)):
        folder = os.path.join(OUT, name)
        manifest = os.path.join(folder, 'manifesto.json')
        if not os.path.isfile(manifest):
            continue
        meta = json.load(open(manifest, encoding='utf-8'))
        if not isinstance(meta, dict) or 'coletado_em' not in meta or meta.get('prints_apagadas_em'):
            continue
        when = datetime.datetime.fromisoformat(meta['coletado_em']).timestamp()
        if when > limit:
            continue
        images = [f for f in os.listdir(folder) if f.lower().endswith(('.webp', '.png'))]
        for f in images:
            os.remove(os.path.join(folder, f))
        meta['prints_apagadas_em'] = datetime.datetime.now().isoformat(timespec='seconds')
        json.dump(meta, open(manifest, 'w', encoding='utf-8'), ensure_ascii=False, indent=1)
        read = any(f.startswith('dados') and f.endswith('.json') for f in os.listdir(folder))
        print('prints de %s apagadas (%d arquivos)%s' % (name, len(images), '' if read else
                                                         ' - atenção: esta partida ainda não tinha sido lida'))


def compact():
    """Converts the PNGs of matches collected before the WebP change, and fixes their manifests."""
    if not os.path.isdir(OUT):
        return
    for name in sorted(os.listdir(OUT)):
        folder = os.path.join(OUT, name)
        if not os.path.isdir(folder):
            continue
        pngs = [f for f in os.listdir(folder) if f.endswith('.png')]
        before = sum(os.path.getsize(os.path.join(folder, f)) for f in pngs)
        for f in pngs:
            keep(Image.open(os.path.join(folder, f)).convert('RGB'), os.path.join(folder, f[:-4] + EXT))
            os.remove(os.path.join(folder, f))
        manifest = os.path.join(folder, 'manifesto.json')
        if pngs and os.path.isfile(manifest):
            text = open(manifest, encoding='utf-8').read().replace('.png"', EXT + '"')
            open(manifest, 'w', encoding='utf-8').write(text)
        if pngs:
            after = sum(os.path.getsize(os.path.join(folder, f[:-4] + EXT)) for f in pngs)
            print('%s: %d prints, %.0f MB -> %.0f MB' % (name, len(pngs), before / 1e6, after / 1e6))


# ---------- the run ----------

def to_top(p, screens, most=30, edge='topo'):
    """Flings the list up until it stops moving: the game keeps the list where it was left, even at the bottom.
    edge='fundo': down to the oldest match."""
    before = gray(p.shot(), (200, 92))
    for _ in range(most):
        p.swipe(screens['lista'][edge], 'rolar')
        now = gray(p.shot(), (200, 92))
        if differs(now, before) < 3:
            return
        before = now


def open_list(p, screens, tries=3):
    """Taps PARTIDAS until the list shows: a tap while the profile still loads is lost."""
    for k in range(tries):
        p.tap(screens['perfil']['aba_partidas'], 'aba')
        try:
            return on_screen(p, 'lista')
        except Stop:
            if k == tries - 1:
                raise


def decide(index, date, key, kind, history, before=None, mine=()):
    """What the list does with a row: 'novo' (not collected), 'de novo' (collected, but only before `before`:
    --recoletar), 'pula' (collected, going down the list, or collected by this same run: `mine`, its folders) or
    'fim' (collected before this run: the new ones are over)."""
    if mine and any(i['pasta'] in mine for i in index.entries(date, key)):
        return 'pula'
    again = bool(before) and index.stale(date, key, before)
    if index.known(date, key, kind) and not again:
        return 'pula' if history else 'fim'
    return 'de novo' if again else 'novo'


def past_oldest(index, dates, account=None):
    """Whether every date read on the screen is older than the oldest match collected of this account (an empty index
    never is: another account's matches do not bound this one's list)."""
    known = [i.get('data_hora') for i in index.of_account(account) if i.get('data_hora')]
    return bool(known) and bool(dates) and max(dates) < min(known)


# ---------- the account's elo (the season's screen of the profile) ----------

ELO = os.path.join(OUT, 'elo')


def season_rank(p, screens, account, link):
    """From the profile just opened: the queue emblem, the "Estatísticas da temporada" tab (the account not logged in
    on the phone opens the seasons' hall first), the screenshot, its reading; appended to capturas/coletadas/elo/
    elo.json. Never fatal: a screen it does not recognize is saved as elo-erro.png and the collection goes on. Leaves
    the profile open again."""
    T = screens['temporada']
    try:
        # the profile opens on the tab it was left on (Campeão e Rota, 14/12/2026): the emblems are on Geral
        p.tap(T['aba_geral'], 'aba')
        p.tap(T['emblema'], 'temporada')
        img = None
        for _ in range(3):
            p.tap(T['aba_estatisticas'], 'aba')
            shot = p.shot()
            if elo.is_season_screen(shot, screens):
                img = shot
                break
            time.sleep(1.0 * p.slow)
        os.makedirs(ELO, exist_ok=True)
        if img is None:
            keep(p.last, os.path.join(ELO, 'elo-erro' + EXT))
            print('elo: a tela da temporada não apareceu (a última tela vista: %s)' % os.path.join(ELO, 'elo-erro' + EXT))
            return None
        now = datetime.datetime.now()
        name = '%s-%s%s' % (now.strftime('%Y-%m-%d_%H%M%S'), account, EXT)
        keep(img, os.path.join(ELO, name))
        reading = elo.read(img, screens)
        path = os.path.join(ELO, 'elo.json')
        items = json.load(open(path, encoding='utf-8')) if os.path.exists(path) else []
        items.append({'coletado_em': now.isoformat(timespec='seconds'), 'conta': account, 'arquivo': name, 'leitura': reading})
        json.dump(items, open(path, 'w', encoding='utf-8'), ensure_ascii=False, indent=1)
        r, l = reading.get('ranqueada') or {}, reading.get('lendaria') or {}
        print('elo (%s, %s): Ranqueada %s, %s marca(s), %s partida(s) %s%%; Lendária %s, %s ponto(s), %s partida(s) %s%%'
              % (account, reading.get('temporada'), elo.label_text(r), r.get('pontos'), r.get('partidas'), r.get('vitorias_pct'),
                 elo.label_text(l), l.get('pontos'), l.get('partidas'), l.get('vitorias_pct')))
        return reading
    except Stop:
        raise
    except Exception as e:   # the elo never stops the matches' collection
        print('elo: não li (%s)' % e)
        return None
    finally:
        p.open_link(link)


def rank_only(args):
    screens = yaml.safe_load(open(os.path.join(HERE, 'telas.yml'), encoding='utf-8'))
    cfg = load_config()
    p = Phone(screens, cfg.get('serial'), args.devagar)
    p.in_game(force=True)
    names = sorted(accounts(cfg), key=lambda n: (n != MAIN_ACCOUNT, n)) if args.todas else [args.conta or MAIN_ACCOUNT]
    for account in names:
        link = profile_link(cfg, account)
        p.open_link(link)
        season_rank(p, screens, account, link)


def collect(args):
    screens = yaml.safe_load(open(os.path.join(HERE, 'telas.yml'), encoding='utf-8'))
    cfg = load_config()
    prune(int(cfg.get('retencao_dias', RETENTION_DAYS)))
    if not os.path.exists(os.path.join(REFS, 'botao.png')):
        raise Stop('faltam as referências das telas: rode "coletor.py referencias" (veja o LEIA-ME)')
    p = Phone(screens, cfg.get('serial'), args.devagar)
    p.in_game(force=True)
    index = Index()
    types = linha.Types()
    champion = None
    if args.campeao:
        champion = linha.champion_refs(args.campeao)
        if not champion:
            raise Stop('sem retrato de %s: rode "linha.py retrato %s <print-da-lista> <linha>" (veja o LEIA-ME)' % (args.campeao, args.campeao))
    account = args.conta or MAIN_ACCOUNT
    link = profile_link(cfg, account)
    if account != MAIN_ACCOUNT:
        print('conta: %s' % account)
    oldest_first = args.da_mais_antiga
    if oldest_first and args.dia:
        raise Stop('--da-mais-antiga e --dia não andam juntos')
    p.open_link(link)
    if not args.sem_elo:
        season_rank(p, screens, account, link)
    open_list(p, screens)
    # --da-mais-antiga: from the bottom of the list up (the oldest matches are the first the history loses)
    to_top(p, screens, edge='fundo' if oldest_first else 'topo')
    button = Image.open(os.path.join(REFS, 'botao.png'))
    history = args.historico or bool(args.dia) or bool(args.recoletar) or oldest_first
    # --historico fills the gaps between collected matches: below the oldest one collected it stops
    bounded = args.historico and not args.dia and not args.recoletar and not args.ate_o_fim and not oldest_first

    done, seen_bottom, climbs = 0, 0, 0
    last = None   # the date of the match just collected: the list comes back where it was left
    mine = set()  # the folders of this run: back on the list, the match just collected is not the end of the new ones
    while done < args.limite:
        img = p.shot()
        new_here = None
        stop_here = False
        rows = find_buttons(screens, img, button, p.sx, p.sy)
        dates = [d for d in (read_row(screens, img, y, p.sx, p.sy, types)[0] for y in rows) if d]
        if last and dates and max(dates) < last and climbs < 6 and not oldest_first:
            # back lower than where the match was (every row older than it): up a little, never the whole list
            p.swipe(screens['lista']['subir'], 'rolar')
            climbs += 1
            continue
        # found again (or gave up climbing): from here the list only goes down. Keeping `last` made every screen below
        # it climb again, up and down forever (04/12/2026)
        climbs, last = 0, None
        if bounded and past_oldest(index, dates, account):
            print('passou da partida mais antiga já coletada: fim (--ate-o-fim desce a lista inteira)')
            break
        for y in (reversed(rows) if oldest_first else rows):
            part, key = match_key(screens, img, y, p.sx, p.sy)
            if key is None:
                continue
            date, kind = read_row(screens, img, y, p.sx, p.sy, types)
            if args.dia:
                # the list goes from the newest down: past the day, nothing more of it below
                if date is None or date[:10] > args.dia:
                    continue
                if date[:10] < args.dia:
                    stop_here = 'passou do dia %s: fim' % args.dia
                    break
            what = decide(index, date, key, kind, history, args.recoletar, mine)
            if what == 'fim':
                stop_here = 'chegou a uma partida já coletada: fim'
                break
            if what == 'pula':
                continue
            again = what == 'de novo'
            if champion is not None:
                portrait = linha.portrait_crop(screens, img, y, p.sx, p.sy)
                if portrait is None or not linha.is_champion(portrait, champion):
                    continue
            new_here = (y, key, date, kind, again)
            break
        if stop_here:
            print(stop_here)
            break
        if new_here is None:
            before = gray(img, (200, 92))
            p.swipe(screens['lista']['subir' if oldest_first else 'rolar'], 'rolar')
            if differs(gray(p.shot(), (200, 92)), before) < 3:
                seen_bottom += 1
                if seen_bottom >= 2:
                    print('topo da lista: fim' if oldest_first else 'fim da lista')
                    break
            continue
        y, key, date, kind, again = new_here
        folder = os.path.join(OUT, datetime.datetime.now().strftime('%Y-%m-%d_%H%M%S'))
        m = Match(p, folder)
        keep(whole_row(screens, img, y, p.sx, p.sy), os.path.join(folder, '00-linha-da-lista' + EXT))
        m.files.append({'arquivo': '00-linha-da-lista' + EXT, 'mostra': 'a linha da partida no histórico (resultado, tipo, KDA, ouro, itens, data e hora)'})
        print('partida de %s (%s)%s' % (date or 'data não lida', kind, ', de novo: a pasta anterior fica' if again else ''))
        p.tap((screens['lista']['botao_x'], y), 'partida')
        on_screen(p, 'partida')
        started = time.time()
        m.collect(tips='nenhuma' if args.sem_dicas else 'todas' if args.todas_as_dicas else 'uteis',
                  progress=args.com_progresso)
        json.dump({'coletado_em': datetime.datetime.now().isoformat(timespec='seconds'),
                   'data_hora': date, 'tipo': kind, 'conta': account, 'campeao': args.campeao,
                   'segundos': round(time.time() - started), 'resolucao': list(p.last.size),
                   'arquivos': m.files}, open(os.path.join(folder, 'manifesto.json'), 'w', encoding='utf-8'),
                  ensure_ascii=False, indent=1)
        index.add(os.path.basename(folder), key, date, kind, account)
        mine.add(os.path.basename(folder))
        done += 1
        print('partida %d coletada em %s (%d s)' % (done, folder, time.time() - started))
        # Back on the list, the game shows it where it was left (01/12/2026): go on from there, the dates say where.
        last = None if oldest_first else date
    print('%d partida(s) coletada(s)' % done)


def main():
    ap = argparse.ArgumentParser(description='Coletor do histórico de partidas (Wild Rift, por adb).')
    sub = ap.add_subparsers(dest='cmd', required=True)
    r = sub.add_parser('referencias', help='recorta as referências das telas de três prints')
    r.add_argument('lista')
    r.add_argument('partida')
    r.add_argument('estatisticas')
    c = sub.add_parser('coletar', help='coleta as partidas ainda não coletadas')
    c.add_argument('--limite', type=int, default=10)
    c.add_argument('--historico', action='store_true',
                   help='não para na primeira já coletada; desce a lista até a mais antiga já coletada')
    c.add_argument('--ate-o-fim', action='store_true', help='com --historico: desce a lista inteira, também abaixo da mais antiga coletada')
    c.add_argument('--dia', help='só as partidas deste dia (AAAA-MM-DD, pela data lida da linha); desce a lista como --historico')
    c.add_argument('--da-mais-antiga', action='store_true',
                   help='desce ao fim da lista e coleta subindo, da partida mais antiga para a mais nova (as mais antigas '
                        'são as primeiras que o histórico perde)')
    c.add_argument('--sem-elo', action='store_true', help='não abre a tela da temporada (o elo da conta) antes das partidas')
    c.add_argument('--conta', help='outra conta sua (o nome em "contas" da configuração); sem ela, a principal (link_perfil)')
    c.add_argument('--campeao', help='só as partidas jogadas com este campeão (pelo retrato da linha: referencias/campeoes/)')
    c.add_argument('--sem-dicas', action='store_true', help='não toca nas barrinhas da aba Dados (bem mais rápido)')
    c.add_argument('--todas-as-dicas', action='store_true', help='toca em todas as barrinhas, não só nas úteis')
    c.add_argument('--com-progresso', action='store_true', help='também a aba Progresso (repete os números da aba Dados)')
    c.add_argument('--recoletar', nargs='?', const=FIXED_AT, metavar='AAAA-MM-DD[THH:MM]',
                   help='coleta de novo as partidas já coletadas antes deste momento (sem valor: %s, as coletadas antes '
                        'das correções do coletor); a pasta antiga fica; desce a lista como --historico' % FIXED_AT)
    c.add_argument('--devagar', type=float, default=1.0, help='multiplica todas as esperas')
    t = sub.add_parser('titulos', help='uma vez, na tela de Estatísticas: os títulos das colunas da aba Dados')
    t.add_argument('--devagar', type=float, default=1.0)
    t.add_argument('--visoes', help='só estas visões, separadas por vírgula')
    md = sub.add_parser('medir', help='na tela de Estatísticas de uma partida: cronometra as dicas de uma visão (sem tocar no índice)')
    md.add_argument('--visao', default='geral')
    md.add_argument('--calibrar', action='store_true', help='antes, mede quanto a dica leva para abrir e fechar')
    md.add_argument('--esperas', help='troca esperas de telas.yml só nesta medida, ex.: dica_abrir=0.2,dica=0.2')
    md.add_argument('--devagar', type=float, default=1.0)
    v = sub.add_parser('referencias-visoes', help='recorta o rótulo do menu de cada visão dos prints de uma partida coletada')
    v.add_argument('pasta')
    e = sub.add_parser('elo', help='só o elo da conta: a tela "Estatísticas da temporada" do perfil')
    e.add_argument('--conta', help='outra conta sua; sem ela, a principal')
    e.add_argument('--todas', action='store_true', help='todas as contas da configuração')
    e.add_argument('--devagar', type=float, default=1.0)
    sub.add_parser('compactar', help='converte para WebP as prints PNG de coletas antigas')
    sub.add_parser('verificar', help='o que o botão do app confere antes de coletar (uma linha JSON)')
    lp = sub.add_parser('limpar', help='apaga as prints das partidas coletadas há mais de N dias (padrão: retencao_dias ou 60)')
    lp.add_argument('--dias', type=int)
    a = ap.parse_args()
    try:
        if a.cmd == 'referencias':
            make_refs(yaml.safe_load(open(os.path.join(HERE, 'telas.yml'), encoding='utf-8')), [a.lista, a.partida, a.estatisticas])
        elif a.cmd == 'compactar':
            compact()
        elif a.cmd == 'verificar':
            check()
        elif a.cmd == 'limpar':
            days = a.dias
            if days is None:
                cfg = load_config() if os.path.exists(config_path()) else {}
                days = int(cfg.get('retencao_dias', RETENTION_DAYS))
            prune(days)
        elif a.cmd == 'referencias-visoes':
            view_refs(a.pasta)
        elif a.cmd == 'titulos':
            titles(a)
        elif a.cmd == 'medir':
            measure(a)
        elif a.cmd == 'elo':
            rank_only(a)
        else:
            collect(a)
    except Stop as e:
        print('parou:', e)
        if a.cmd in ('coletar', 'elo') and LAST_SHOT[0] is not None:
            os.makedirs(OUT, exist_ok=True)
            LAST_SHOT[0].save(os.path.join(OUT, 'ultimo-erro.png'))
            print('a última tela vista está em', os.path.join(OUT, 'ultimo-erro.png'))
        sys.exit(1)


if __name__ == '__main__':
    main()
