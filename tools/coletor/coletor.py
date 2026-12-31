"""The match-history collector: opens the main account's profile on a phone over adb (a secondary account logged in)
and saves every end-of-match screen of each match not collected yet.

It only opens screens, taps and takes screenshots, like a person would; it reads nothing from the game's memory or
network. It runs when the user starts it, never during a match of theirs. Reading the screenshots into data is the
Rodada 23 reader's job; this one only collects.

  python tools/coletor/coletor.py referencias lista.png partida.png estatisticas.png   # once, from three screenshots
  python tools/coletor/coletor.py coletar                 # the new matches (stops at the first one already collected)
  python tools/coletor/coletor.py coletar --limite 3 --sem-dicas
  python tools/coletor/coletor.py coletar --historico     # also older ones not collected, going down the list
  python tools/coletor/coletor.py coletar --todos-os-tipos   # not only the ranked matches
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
import re
import shutil
import subprocess
import sys
import time
import zlib
from collections import Counter
from concurrent.futures import ThreadPoolExecutor

import numpy as np
import yaml
from PIL import Image

import elo
import linha

# rapido.py imports this module: run as a script it is __main__, and must not be loaded a second time as `coletor`
sys.modules.setdefault('coletor', sys.modules[__name__])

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


def ref_path(name):
    """A screen's reference: the ones cut on this phone (referencias/, not versioned), else the project's own."""
    mine = os.path.join(REFS, name + '.png')
    return mine if os.path.exists(mine) else os.path.join(HERE, name + '.png')


def has_ref(name):
    return os.path.exists(ref_path(name))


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


def links_of(section):
    """{name: link} of a section of the configuration (name: link, or name: {link_perfil: link})."""
    out = {}
    for name, v in (section or {}).items():
        link = v.get('link_perfil') if isinstance(v, dict) else v
        if link and str(link).strip():
            out[str(name)] = str(link).strip()
    return out


def accounts(cfg):
    """The user's own accounts in the configuration: 'principal' (link_perfil) and each one under `contas`."""
    out = {}
    if (cfg.get('link_perfil') or '').strip():
        out[MAIN_ACCOUNT] = cfg['link_perfil'].strip()
    out.update(links_of(cfg.get('contas')))
    return out


def friends(cfg):
    """The accounts of friends who gave the user permission to collect their matches (`colegas` in the configuration).
    A name that is also one of the user's accounts would mix two people's matches: refused."""
    own, out = accounts(cfg), links_of(cfg.get('colegas'))
    for name, link in out.items():
        if name in own or name == MAIN_ACCOUNT:
            raise Stop('"%s" está em contas e em colegas na configuração: use outro nome para o colega' % name)
        same = [n for n, other in {**own, **{k: v for k, v in out.items() if k != name}}.items() if other == link]
        if same:
            raise Stop('"%s" e "%s" têm o mesmo link de perfil na configuração' % (name, same[0]))
    return out


def everyone(cfg):
    """Every account that can be collected: the user's (the main one first), then the friends'."""
    return {**accounts(cfg), **friends(cfg)}


def profile_link(cfg, account=None):
    """The profile link of an account (the main one by default)."""
    known = everyone(cfg)
    name = account or MAIN_ACCOUNT
    if name not in known:
        raise Stop('a conta "%s" não está na configuração (%s); as que estão: %s'
                   % (name, config_path(), ', '.join(sorted(known)) or 'nenhuma'))
    return known[name]


LAST_SHOT = [None]


class Stop(Exception):
    """The collector stops here, saving the screen it did not expect."""


class Fatal(Stop):
    """Nothing more to do in this run: the phone is gone, another app is in front, the main account is logged in."""


class Lock:
    """One collector at a time on the phone (two would tap over each other). The system lets go of it by itself when
    the process ends, however it ends."""

    def __init__(self, path=None):
        self.path = path or os.path.join(OUT, 'coletor.trava')

    def __enter__(self):
        os.makedirs(os.path.dirname(self.path), exist_ok=True)
        self.file = open(self.path, 'a+')
        try:
            if os.name == 'nt':
                import msvcrt
                self.file.seek(0)
                msvcrt.locking(self.file.fileno(), msvcrt.LK_NBLCK, 1)
            else:
                import fcntl
                fcntl.flock(self.file, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except OSError:
            self.file.close()
            raise Fatal('outro coletor já está usando o celular: espere ele terminar')
        return self

    def __exit__(self, *_):
        self.file.close()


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

    def part(self, box):
        """A box of the screen (telas.yml's coordinates)."""
        return crop(self.shot(), box, self.sx, self.sy)

    def close(self):
        """Nothing stays open on the phone with the plain adb commands."""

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
            raise Fatal('o Wild Rift não está em primeiro plano: ' + (focus or '?'))
        if warned:
            print('o jogo voltou ao primeiro plano: seguindo')
            time.sleep(2)   # the banner's slide out
        self.checked = time.time()

    def open_link(self, url):
        self.run('shell', 'am', 'start', '-a', 'android.intent.action.VIEW', '-d', "'" + url + "'")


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


def looks_like(phone, img, name):
    """Whether a whole screenshot is the screen `name` (its reference's place looks the same)."""
    ref = Image.open(ref_path(name))
    return differs(gray(crop(img, phone.t['conferir'][name], phone.sx, phone.sy), ref.size), gray(ref)) < 22


def list_buttons(phone, img):
    """The list by its details buttons. The list of the account logged in on the phone (14/12/2026) has one more tab
    (Reputação), so its PARTIDAS tab sits elsewhere, and two buttons per row (details, then the replay where the
    details button is on another account's list): the details buttons say it is the list, and where they are is where
    the collector taps."""
    button = Image.open(ref_path('botao'))
    L = phone.t['lista']
    for x in (L['botao_x'], L.get('botao_x_conta_aberta')):
        if x is not None and find_buttons(dict(phone.t, lista=dict(L, botao_x=x)), img, button, phone.sx, phone.sy):
            if x != L['botao_x']:
                print('a lista da conta aberta no celular: o botão de detalhes fica em x %d' % x)
                L['botao_x'] = x
            return True
    return False


def on_screen(phone, name, tries=4):
    """Waits for a screen and returns it. With the program on the phone it looks every 0.05 s, only at the place that
    tells the screen; without it, once a second."""
    if hasattr(phone, 'motor'):
        ref = Image.open(ref_path(name))
        until = time.time() + phone.t['ritmo']['tela_ate'] * phone.slow
        looks = 0
        while time.time() < until:
            looks += 1
            if differs(gray(phone.part(phone.t['conferir'][name]), ref.size), gray(ref)) < 22:
                return phone.shot()
            if looks % 10 == 0:
                img = phone.shot()
                if name == 'lista' and list_buttons(phone, img):
                    return img
                wake(phone, img)
            time.sleep(0.05)
    else:
        for _ in range(tries):
            img = phone.shot()
            if looks_like(phone, img, name) or name == 'lista' and list_buttons(phone, img):
                return img
            wake(phone, img)
            time.sleep(1.0 * phone.slow)
    raise Stop('a tela esperada (%s) não apareceu' % name)


def ink(img, size=None):
    """The light text of a crop, whatever is behind it: 0-1, as an array."""
    mask = Image.fromarray(((gray(img) > 110) * 255).astype(np.uint8))
    return np.asarray(mask.resize(size, Image.BILINEAR) if size else mask, dtype=np.float32) / 255


def ink_distance(a, b):
    """0: the same text at the same place; 1: nothing in common."""
    return float(np.abs(a - b).sum() / max(1.0, a.sum() + b.sum()))


def text_like(img, name, most=0.35):
    """Whether a crop shows the same light text as a versioned reference (economia.png, barra-*.png)."""
    ref = np.asarray(Image.open(ref_path(name)).convert('L'), dtype=np.float32) / 255
    return ink_distance(ink(img, (ref.shape[1], ref.shape[0])), ref) < most


def wake(phone, img):
    """The game dims itself when nobody touches it ("Modo de economia de energia"): a tap anywhere brings it back."""
    if text_like(crop(img, phone.t['conferir']['economia'], phone.sx, phone.sy), 'economia'):
        print('o jogo estava em economia de energia: um toque para voltar')
        phone.tap(phone.t['economia_toque'])
        time.sleep(1.5 * phone.slow)
        return True
    return False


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

    def find(self, date, key, account=None):
        """The index entry of this row: by its date when it reads, else by the image key."""
        found = self.entries(date, key, account)
        return found[0] if found else None

    def entries(self, date, key, account=None):
        """Every index entry of this row in this account's list: a match collected again has one per folder (the old
        one stays). The date and time tell one account's matches apart, never two people's: two matches start in the
        same minute (with friends' accounts, 22/12/2026)."""
        name = account or MAIN_ACCOUNT
        mine = [(i, k) for i, k in zip(self.items, self.keys) if (i.get('conta') or MAIN_ACCOUNT) == name]
        if date:
            return [i for i, _ in mine if i.get('data_hora') == date]
        return [i for i, k in mine if differs(key, k) < 9]

    def seen_by_another(self, date, gold, account=None):
        """The entry of this very match collected from someone else's list (friends who played together): the same
        minute, and the gold of this row is one of the ten golds read from that match. None when in doubt."""
        if not date or not gold:
            return None
        name = account or MAIN_ACCOUNT
        for i in self.items:
            if i.get('data_hora') != date or (i.get('conta') or MAIN_ACCOUNT) == name:
                continue
            golds = i.get('ouros')
            if golds is None:
                golds = golds_of(os.path.join(self.out, i['pasta']))
            if gold in golds:
                return i
        return None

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

    def stale(self, date, key, before, account=None):
        """Known, but every folder of it was collected before `before` (a date or a date and time, ISO): to collect
        again (`coletar --recoletar`)."""
        found = self.entries(date, key, account)
        return bool(found) and max(self.collected_at(i) for i in found) < before

    def known(self, date, key, kind=None, account=None):
        item = self.find(date, key, account)
        # (a "tipo-N" was often a named type on a faded row: the name corrects it)
        if item is not None and kind and (not item.get('tipo') or item['tipo'].startswith('tipo-') and not kind.startswith('tipo-')):
            item['tipo'] = kind
            self.save()
            update_manifest(os.path.join(self.out, item['pasta']), {'tipo': kind})
        return item is not None

    def of_account(self, account=None):
        """The entries of one account (those from before accounts are the main one's)."""
        name = account or MAIN_ACCOUNT
        return [i for i in self.items if (i.get('conta') or MAIN_ACCOUNT) == name]

    def add(self, folder, key, date=None, kind=None, account=None, **more):
        self.items.append(dict({'pasta': folder, 'data_hora': date, 'tipo': kind, 'conta': account or MAIN_ACCOUNT,
                                'chave': np.round(key).astype(int).tolist()}, **more))
        self.keys.append(key)
        self.save()

    def save(self):
        """Written aside and swapped: a run stopped in the middle of it must not lose the index."""
        os.makedirs(self.out, exist_ok=True)
        with open(self.path + '.novo', 'w', encoding='utf-8') as f:
            json.dump(self.items, f)
        os.replace(self.path + '.novo', self.path)


def golds_of(folder):
    """The ten players' gold of a read match (dados.json), as whole numbers; empty when it was not read yet."""
    try:
        views = json.load(open(os.path.join(folder, 'dados.json'), encoding='utf-8'))['dados']
        return [int(c['valor']) for cells in views['geral'].values() for c in cells
                if c.get('coluna') == 'Total de ouro' and c.get('valor')]
    except (OSError, ValueError, KeyError):
        return []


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


UNFINISHED = '.incompleta'   # in a match's folder while it is being collected


def clean_unfinished():
    """The folders of matches a killed run left halfway (only those: the mark is this collector's own)."""
    for name in os.listdir(OUT) if os.path.isdir(OUT) else []:
        if os.path.exists(os.path.join(OUT, name, UNFINISHED)):
            shutil.rmtree(os.path.join(OUT, name), ignore_errors=True)
            print('apaguei a pasta de uma partida interrompida: %s' % name)


class Match:
    def __init__(self, phone, folder):
        self.p = phone
        self.dir = folder
        self.files = []
        self.steps = {}
        self.closing = []   # the taps that close the last tooltip, sent with the next bar's tap (one adb call)
        # Saving a screen as WebP takes 1.1 s on the PC (a tooltip's crop 0.15 s): it runs beside the phone's work
        self.pool = ThreadPoolExecutor(4)
        self.jobs = []
        os.makedirs(folder, exist_ok=True)
        open(os.path.join(folder, UNFINISHED), 'w').close()

    def store(self, img, name):
        self.jobs.append(self.pool.submit(keep, img, os.path.join(self.dir, name + EXT)))

    def finish(self):
        """Waits for the files still being saved (and raises what failed)."""
        self.flush()
        for j in self.jobs:
            j.result()
        self.jobs = []
        self.pool.shutdown()
        if os.path.exists(os.path.join(self.dir, UNFINISHED)):
            os.remove(os.path.join(self.dir, UNFINISHED))

    def discard(self):
        """A match that stopped midway: its folder goes, the match is collected again from the start."""
        self.pool.shutdown(wait=True, cancel_futures=True)
        shutil.rmtree(self.dir, ignore_errors=True)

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
        """Every screen of the match, from its scoreboard back to the list."""
        self.step('placar', self.scoreboard)
        self.step('estatisticas', self.open_statistics)
        # Dados: the seven views, and the tooltip of the bars whose tooltip adds something (telas.yml).
        for i, (view, v) in enumerate(self.p.t['estatisticas']['dados']['visoes'].items()):
            self.step(view, self.view, i, view, v, tips)
        # Runa and Item: one screen per player.
        self.step('runa', self.players, 'runa', 20)
        self.step('item', self.players, 'item', 30)
        # Gráfico: gold and XP over the whole match, with the objectives' track.
        self.step('grafico', self.charts)
        if progress:
            self.step('progresso', self.progress)
        self.step('voltar', self.leave)
        self.step('salvar', self.finish)

    def step(self, name, what, *args):
        """Runs one step and keeps how long it took (the manifest's `etapas`)."""
        started = time.time()
        what(*args)
        self.steps[name] = round(time.time() - started, 1)

    def scoreboard(self):
        self.save('01-placar', 'placar da partida: KDA, ouro, feitiços, itens e runa de cada jogador, duração')

    def open_statistics(self):
        S = self.p.t['estatisticas']
        self.p.tap(self.p.t['partida']['estatisticas'], 'estatisticas')
        on_screen(self.p, 'estatisticas')
        self.p.tap(S['abas']['dados'], 'aba')

    def view(self, i, view, v, tips='uteis'):
        """One Dados view: its screen, and the tooltips of the bars whose tooltip adds something (telas.yml)."""
        p = self.p
        D = p.t['estatisticas']['dados']
        base = self.save('10-dados-%d-%s' % (i, view), 'Dados, visão ' + view, select_view(p, view, v))
        if tips != 'nenhuma':
            layout = D['layouts'][v['layout']]
            wanted = range(1, len(layout['aliadas']) + 1) if tips == 'todas' else v.get('essenciais', []) if tips == 'essenciais' else v['dicas']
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

    def players(self, tab, n):
        p, S = self.p, self.p.t['estatisticas']
        J = S['jogadores']
        p.tap(S['abas'][tab], 'aba')
        for side, x in (('a', J['x_aliados']), ('i', J['x_inimigos'])):
            for r, y in enumerate(J['y']):
                self.save('%d-%s-%s%d' % (n, tab, side, r + 1), '%s do %s %d' % (
                    'runas' if tab == 'runa' else 'itens', 'aliado' if side == 'a' else 'inimigo', r + 1),
                    p.tap_shot([((x, y), 'jogador')]))

    def charts(self):
        p, S = self.p, self.p.t['estatisticas']
        G = S['grafico']
        p.tap(S['abas']['grafico'], 'aba')
        self.save('40-grafico-ouro', 'gráfico da diferença de ouro, com a trilha de abates e objetivos', p.tap_shot([(G['ouro'], 'grafico')]))
        self.save('41-grafico-exp', 'gráfico da diferença de experiência, com a trilha de abates e objetivos', p.tap_shot([(G['exp'], 'grafico')]))
        p.tap(G['ouro'], 'grafico')

    def progress(self):
        """Progresso repeats the Dados columns (per player, and the team's sums): off unless asked."""
        p, S = self.p, self.p.t['estatisticas']
        P = S['progresso']
        p.tap(S['abas']['progresso'], 'aba')
        for who, at in [('equipe', P['equipe'])] + [('par%d' % (i + 1), (P['jogadores_x'], y)) for i, y in enumerate(P['jogadores_y'])]:
            p.tap(at, 'jogador')
            for cat, cat_at in P['categorias'].items():
                p.tap(cat_at, 'categoria')
                p.swipe(P['lista_cima'], 'rolar')
                self.save('50-progresso-%s-%s-a' % (who, cat), 'Progresso, %s, %s (início da lista)' % (who, cat))
                p.swipe(P['lista_baixo'], 'rolar')
                self.save('50-progresso-%s-%s-b' % (who, cat), 'Progresso, %s, %s (fim da lista)' % (who, cat))

    def leave(self):
        p, T = self.p, self.p.t
        p.tap(T['estatisticas']['voltar'], 'voltar')
        on_screen(p, 'partida')
        p.tap(T['partida']['voltar'], 'voltar')
        on_screen(p, 'lista')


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
        out['colegas'] = sorted(friends(cfg))
    except Exception as e:
        out['config'] = False
        out['contas'], out['colegas'] = [], []
        out['erro_config'] = str(e)
    try:
        with Lock():
            out['livre'] = True
    except Stop:
        out['livre'] = False
    out['config_caminho'] = config_path()
    out['referencias'] = os.path.exists(os.path.join(REFS, 'botao.png'))
    for key, msg in (('livre', 'o outro coletor que está usando o celular terminar'), ('adb', 'o adb do Android SDK'), ('aparelho', 'um celular ligado e autorizado (depuração USB)'),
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


def forget(friend, out=None):
    """Everything collected from a friend's account, gone for good (they took the permission back): the folders, their
    entries in the index, the elo's screenshots and the picture of the name. A match that the user also played stays,
    without the friend's name. Only a friend's: a folder of the user's own accounts is never touched."""
    out = out or OUT
    if friend in accounts(load_config() if os.path.exists(config_path()) else {}) or friend == MAIN_ACCOUNT:
        raise Stop('"%s" é uma conta sua, não de um colega: nada foi apagado' % friend)
    gone = set()
    for name in sorted(os.listdir(out)) if os.path.isdir(out) else []:
        folder = os.path.join(out, name)
        try:
            with open(os.path.join(folder, 'manifesto.json'), encoding='utf-8') as f:
                m = json.load(f)
        except (OSError, ValueError):
            continue
        if m.get('colega') is True and m.get('conta') == friend:
            shutil.rmtree(folder)
            gone.add(name)
        elif friend in (m.get('tambem_de') or []):
            update_manifest(folder, {'tambem_de': [n for n in m['tambem_de'] if n != friend]})
    index = Index(out)
    keep_ = [k for k, i in enumerate(index.items) if i.get('conta') != friend and i['pasta'] not in gone]
    if len(keep_) != len(index.items):
        index.items, index.keys = [index.items[k] for k in keep_], [index.keys[k] for k in keep_]
        index.save()
    path = os.path.join(out, 'elo', 'elo.json')
    if os.path.exists(path):
        with open(path, encoding='utf-8') as f:
            items = json.load(f)
        for i in items:
            if i.get('conta') == friend and i.get('arquivo') and os.path.exists(os.path.join(out, 'elo', i['arquivo'])):
                os.remove(os.path.join(out, 'elo', i['arquivo']))
        with open(path, 'w', encoding='utf-8') as f:
            json.dump([i for i in items if i.get('conta') != friend], f, ensure_ascii=False, indent=1)
    if os.path.exists(name_file(friend)):
        os.remove(name_file(friend))
    print('%d partida(s) de %s apagada(s) de %s' % (len(gone), friend, out))
    return gone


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

def still_list(p):
    """The list stopped (after a swipe, or coming back to it)."""
    if hasattr(p, 'motor'):
        return p.change('lista')
    return None


def scroll(p, screens, way):
    """One slow swipe of the list ('rolar' down, 'subir' up); whether it moved."""
    if hasattr(p, 'motor'):
        # held still before letting go, the list stops where the finger does: no need of a slow swipe
        p.swipe(dict(screens['lista'][way], ms=350, parado=150))
        moved = p.change('lista')
        return moved
    before = gray(p.shot(), (200, 92))
    p.swipe(screens['lista'][way], 'rolar')
    return differs(gray(p.shot(), (200, 92)), before) >= 3


def to_top(p, screens, most=30, edge='topo'):
    """Flings the list up until it stops moving: the game keeps the list where it was left, even at the bottom.
    edge='fundo': down to the oldest match."""
    before = gray(p.shot(), (200, 92))
    for _ in range(most):
        p.swipe(screens['lista'][edge], None if hasattr(p, 'motor') else 'rolar')
        still_list(p)
        now = gray(p.shot(), (200, 92))
        if differs(now, before) < 3:
            return
        before = now


def open_list(p, screens, tries=3):
    """Taps PARTIDAS until the list shows: a tap while the profile still loads is lost."""
    for k in range(tries):
        p.tap(screens['perfil']['aba_partidas'], 'aba')
        try:
            img = on_screen(p, 'lista')
            still_list(p)
            return img
        except Fatal:
            raise
        except Stop:
            if k == tries - 1:
                raise


# ---------- whose profile it is ----------

def profile_names():
    """Where each account's name is kept as seen on its profile: beside the configuration, never in the project."""
    return os.path.join(os.path.dirname(config_path()), 'perfis')


def file_safe(account):
    return ''.join(c if c.isalnum() or c in '-_' else '_' for c in account)


def name_file(account):
    return os.path.join(profile_names(), '%s-%08x.png' % (file_safe(account), zlib.crc32(account.encode('utf-8'))))


def known_names(accounts_):
    return {n: np.asarray(Image.open(name_file(n)).convert('L'), dtype=np.float32) / 255
            for n in accounts_ if os.path.exists(name_file(n))}


def whose(name, names, most=0.3):
    """The account whose name was seen like this before, or None."""
    best = min(((ink_distance(name, ref), n) for n, ref in names.items() if ref.shape == name.shape), default=None)
    return best[1] if best and best[0] < most else None


def bar_of(p, img):
    """Which profile is on screen: 'aberta' (the account logged in on the phone, eight tabs), 'outra' or None."""
    bar = crop(img, p.t['conferir']['barra'], p.sx, p.sy)
    for kind, name in (('aberta', 'barra-conta-aberta'), ('outra', 'barra-outra-conta')):
        if text_like(bar, name):
            return kind
    return None


def open_profile(p, cfg, account):
    """Opens an account's profile by its link and makes sure it is that account's: a link that does not load leaves
    the last profile on screen, and its matches would go in under this account's name. The name on the profile is
    compared with the one seen the first time. Returns 'aberta' (the account logged in on the phone) or 'outra'."""
    link, everybody = profile_link(cfg, account), everyone(cfg)
    names = known_names(everybody)
    size = tuple(int(v) for v in np.subtract(p.t['perfil']['nome'][2:], p.t['perfil']['nome'][:2]))
    seen = None
    for attempt in range(2):
        p.open_link(link)
        opened = time.time()
        time.sleep(1.0 * p.slow)
        geral, last = False, None
        while time.time() - opened < 14 * p.slow:
            img = p.shot()
            kind = bar_of(p, img)
            if kind is None:
                wake(p, img)
                time.sleep(0.2)
                continue
            if not geral:   # the profile opens on the tab it was left on; the name is on Geral
                p.tap(p.t['perfil']['aba_geral'])
                geral = True
                time.sleep(0.4 * p.slow)
                continue
            name = ink(crop(img, p.t['perfil']['nome'], p.sx, p.sy), size)
            still = last is not None and ink_distance(name, last) < 0.05 and name.mean() > 0.01
            last = name
            who = whose(name, names)
            if who == account:
                return kind
            # a name not seen before: the profile had time to change, the name is still, and it is nobody else's
            if still and who is None and time.time() - opened > 5 * p.slow and (account not in names or attempt):
                os.makedirs(profile_names(), exist_ok=True)
                Image.fromarray((name * 255).astype(np.uint8)).save(name_file(account))
                print('perfil de %s: %s' % (account, 'o nome mudou, guardei o novo' if account in names else 'nome guardado para as próximas vezes'))
                return kind
            seen = who or seen
            time.sleep(0.2)
    if seen:
        raise Stop('o link de "%s" não abriu o perfil dele: na tela está o de "%s"' % (account, seen))
    raise Stop('o link do perfil de "%s" não abriu (o jogo está no saguão? o link ainda vale?)' % account)


def guard_main(cfg, account, kind, allowed):
    """The risk of the automation is on the account logged in: never the main one, unless the user says so."""
    if kind == 'aberta' and account == MAIN_ACCOUNT and not allowed:
        raise Fatal('a conta principal está logada no celular, e o risco da automação recai sobre a conta logada: entre '
                    'na secundária (ou use --mesmo-na-principal)')


def wanted(kind, every=False):
    """Only the ranked matches (both queues) are collected, unless every type was asked for: a custom or a casual game
    says nothing of how the champions are played to win."""
    return every or kind in linha.RANKED


def decide(index, date, key, kind, history, before=None, mine=(), account=None):
    """What the list does with a row: 'novo' (not collected), 'de novo' (collected, but only before `before`:
    --recoletar), 'pula' (collected, going down the list, or collected by this same run: `mine`, its folders) or
    'fim' (collected before this run: the new ones are over)."""
    if mine and any(i['pasta'] in mine for i in index.entries(date, key, account)):
        return 'pula'
    again = bool(before) and index.stale(date, key, before, account)
    if index.known(date, key, kind, account) and not again:
        return 'pula' if history else 'fim'
    return 'de novo' if again else 'novo'


def same_rows(a, b):
    """Whether two looks at the list show the same rows at the same place: [(y, date)]. At its end the list bounces, and a
    screen that moved and came back is not a list that went on (27/12/2026: it scrolled the last screen forever)."""
    return len(a) == len(b) and all(da == db and abs(ya - yb) <= 15 for (ya, da), (yb, db) in zip(a, b))


def past_oldest(index, dates, account=None):
    """Whether every date read on the screen is older than the oldest match collected of this account (an empty index
    never is: another account's matches do not bound this one's list)."""
    known = [i.get('data_hora') for i in index.of_account(account) if i.get('data_hora')]
    return bool(known) and bool(dates) and max(dates) < min(known)


# ---------- the account's elo (the season's screen of the profile) ----------

ELO = os.path.join(OUT, 'elo')


def season_rank(p, screens, account):
    """From the profile just opened: the queue emblem, the "Estatísticas da temporada" tab (the account not logged in
    on the phone opens the seasons' hall first), the screenshot, its reading; appended to capturas/coletadas/elo/
    elo.json. Never fatal: a screen it does not recognize is saved as elo-erro.png and the collection goes on. Leaves
    the season's screen open."""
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
        name = '%s-%s%s' % (now.strftime('%Y-%m-%d_%H%M%S'), file_safe(account), EXT)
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


def connect(screens, cfg, args):
    """The phone: with the program of motor.py, or by plain adb commands when it does not start (or --sem-motor)."""
    serial, slow = cfg.get('serial'), args.devagar
    if not getattr(args, 'sem_motor', False):
        import motor
        import rapido
        try:
            p = rapido.FastPhone(screens, serial, slow)
            p.in_game(force=True)
            return p
        except motor.MotorError as e:
            print('o motor rápido não começou (%s): seguindo pelos comandos do adb, mais devagar' % e)
    p = Phone(screens, serial, slow)
    p.in_game(force=True)
    return p


def chosen(cfg, args):
    """The accounts of this run, in order, without repeating."""
    names = list(args.conta or [])
    if args.todas:
        names += list(everyone(cfg))
    if getattr(args, 'colegas', False):
        names += list(friends(cfg))
        if not names:
            raise Stop('nenhum colega na configuração (%s)' % config_path())
    names = list(dict.fromkeys(names or [MAIN_ACCOUNT]))
    for n in names:
        profile_link(cfg, n)   # stops now on a name that is not there, not after an hour of collecting
    return names


def check_logged(p, cfg, names, allowed):
    """Before anything else, when this run does not open the main account's profile first: whose account is logged in."""
    if MAIN_ACCOUNT in accounts(cfg) and names[0] != MAIN_ACCOUNT and not allowed:
        guard_main(cfg, MAIN_ACCOUNT, open_profile(p, cfg, MAIN_ACCOUNT), allowed)


def rank_only(args):
    screens = yaml.safe_load(open(os.path.join(HERE, 'telas.yml'), encoding='utf-8'))
    cfg = load_config()
    names = chosen(cfg, args)
    with Lock():
        p = connect(screens, cfg, args)
        try:
            check_logged(p, cfg, names, args.mesmo_na_principal)
            for account in names:
                guard_main(cfg, account, open_profile(p, cfg, account), args.mesmo_na_principal)
                season_rank(p, screens, account)
        finally:
            p.close()


def tips_for(args, friend):
    """Which bars are tapped. A friend's matches are many and feed the reports: only the tooltips the analyses use
    (`essenciais`), three times faster; the user's own keep every tooltip that says something (`uteis`)."""
    if args.sem_dicas:
        return 'nenhuma'
    if args.todas_as_dicas:
        return 'todas'
    return args.dicas or ('essenciais' if friend else 'uteis')


class Quiet:
    """The phone's sound off while it is collected (the taps open the game's screens with their sounds). Muted whole, which
    keeps the volume of the speaker, the earphones and the app's capture; a phone without that command has its volume put
    at 0. A file says it was done: a run that is killed gives the sound back at the next one, or by `coletor.py som`. A
    phone that does not tell its volume is left alone."""

    def __init__(self, phone, path=None, wait=0.5):
        self.wait = wait     # seconds the phone takes to tell the new volume
        self.p, self.path = phone, path or os.path.join(OUT, 'volume.json')

    def _volume(self, *args):
        return self.p.run('shell', 'cmd', 'media_session', 'volume', '--stream', '3', *args)

    def _now(self):
        m = re.search(r'volume is (\d+)', self._volume('--get'))
        return int(m.group(1)) if m else None

    def on(self):
        self.off()
        try:
            had = self._now()
            if not had:
                return
            os.makedirs(os.path.dirname(self.path), exist_ok=True)
            with open(self.path, 'w', encoding='utf-8') as f:
                json.dump({'volume': had}, f)
            self.p.run('shell', 'cmd', 'audio', 'adj-mute', '3')
            time.sleep(self.wait)
            if self._now():
                self._volume('--set', '0')
                time.sleep(self.wait)
                if self._now():
                    print('o celular não obedeceu ao comando de som: a coleta segue com ele ligado')
        except (Stop, OSError, subprocess.SubprocessError) as e:
            print('não consegui desligar o som do celular (%s)' % e)

    def off(self):
        """The volume from before, when a collection turned it off."""
        if not os.path.exists(self.path):
            return
        try:
            with open(self.path, encoding='utf-8') as f:
                had = int(json.load(f)['volume'])
            self.p.run('shell', 'cmd', 'audio', 'adj-unmute', '3')
            time.sleep(self.wait)
            if self._now() == 0:
                self._volume('--set', str(had))
            os.remove(self.path)
        except (Stop, OSError, ValueError, KeyError, subprocess.SubprocessError) as e:
            print('não consegui devolver o som do celular (%s): rode "coletor.py som"' % e)


def save_error(where=''):
    if LAST_SHOT[0] is not None:
        os.makedirs(OUT, exist_ok=True)
        LAST_SHOT[0].save(os.path.join(OUT, 'ultimo-erro.png'))
        print('a última tela vista%s está em %s' % (where, os.path.join(OUT, 'ultimo-erro.png')))


def collect(args):
    screens = yaml.safe_load(open(os.path.join(HERE, 'telas.yml'), encoding='utf-8'))
    cfg = load_config()
    names = chosen(cfg, args)
    if args.da_mais_antiga and args.dia:
        raise Stop('--da-mais-antiga e --dia não andam juntos')
    if not has_ref('botao'):
        raise Stop('faltam as referências das telas: rode "coletor.py referencias" (veja o LEIA-ME)')
    champion = None
    if args.campeao:
        champion = linha.champion_refs(args.campeao)
        if not champion:
            raise Stop('sem retrato de %s: rode "linha.py retrato %s <print-da-lista> <linha>" (veja o LEIA-ME)' % (args.campeao, args.campeao))
    with Lock():
        prune(int(cfg.get('retencao_dias', RETENTION_DAYS)))
        clean_unfinished()
        run = Run(screens, cfg, args, champion)
        quiet = Quiet(run.p)
        try:
            if not args.com_som:
                quiet.on()
            check_logged(run.p, cfg, names, args.mesmo_na_principal)
            for account in names:
                run.account(account)
        finally:
            quiet.off()
            run.close()
        run.summary()
    if run.failed:
        sys.exit(1)


class Run:
    """One run of the collector: the phone, the index, and each account's list."""

    MOST_FAILURES = 3   # in a row, in one account

    def __init__(self, screens, cfg, args, champion=None):
        self.screens, self.cfg, self.args, self.champion = screens, cfg, args, champion
        self.index, self.types = Index(), linha.Types()
        self.p = connect(screens, cfg, args)
        self.did, self.failed, self.reading, self.times = {}, {}, None, []
        self.skipped = {}   # {account: {date: type}}: the matches left out for not being ranked

    def close(self):
        self.p.close()
        if self.reading is not None:
            print('lendo as últimas prints...')
            self.reading.shutdown(wait=True)

    def summary(self):
        print('%d partida(s) coletada(s)%s' % (sum(self.did.values()), '' if len(self.did) < 2 else ': ' + ', '.join(
            '%s %d' % kv for kv in self.did.items())))
        left = Counter(kind for dates in self.skipped.values() for kind in dates.values())
        if left:
            print('%d partida(s) não ranqueada(s) deixada(s) de fora: %s (--todos-os-tipos coleta todas)' % (
                sum(left.values()), ', '.join('%s %d' % kv for kv in left.most_common())))
        for account, why in self.failed.items():
            print('%s: parou antes do fim (%s)' % (account, why))

    def read_later(self, folder):
        """--ler: the match is read (tools/leitor) beside the collection of the next ones."""
        if not self.args.ler:
            return
        if self.reading is None:
            self.reading = ThreadPoolExecutor(1)
        reader = os.path.join(ROOT, 'tools', 'leitor', 'ler_print.py')
        self.reading.submit(subprocess.run, [sys.executable, reader, 'ler', folder], capture_output=True)

    def account(self, account):
        """One account's matches. A screen that does not come in one account does not stop the next ones; the phone
        gone, another app in front or the main account logged in stop everything."""
        self.did[account] = 0
        print('conta: %s%s' % (account, ' (colega)' if account in friends(self.cfg) else ''))
        try:
            self.enter(account, rank=not self.args.sem_elo)
            self.go_down(account)
        except Fatal:
            raise
        except Stop as e:
            self.failed[account] = str(e)
            print('parou nesta conta:', e)
            save_error()

    def enter(self, account, rank=False):
        """From wherever the game is to the account's list, at the end the run starts from."""
        guard_main(self.cfg, account, open_profile(self.p, self.cfg, account), self.args.mesmo_na_principal)
        if rank:
            season_rank(self.p, self.screens, account)
            open_profile(self.p, self.cfg, account)
        self.screens['lista']['botao_x'] = self.button_x()
        open_list(self.p, self.screens)
        to_top(self.p, self.screens, edge='fundo' if self.args.da_mais_antiga else 'topo')

    def button_x(self):
        """Another account's list has the details button at its usual place (on_screen moves it for the one logged in)."""
        if not hasattr(self, 'usual_x'):
            self.usual_x = self.screens['lista']['botao_x']
        return self.usual_x

    def recover(self, account, why):
        """After a screen that did not come: the profile opened again by its link (the link touches nothing on screen),
        with the phone's program started again if it was the one that stopped."""
        import motor
        print('não deu certo (%s): abrindo o perfil de novo' % why)
        save_error()
        if isinstance(why, motor.MotorError):
            self.p.close()
            self.p = connect(self.screens, self.cfg, self.args)
        self.enter(account)

    def go_down(self, account):
        args, screens, index = self.args, self.screens, self.index
        friend = account in friends(self.cfg)
        oldest_first = args.da_mais_antiga
        history = args.historico or bool(args.dia) or bool(args.recoletar) or oldest_first
        # --historico fills the gaps between collected matches: below the oldest one collected it stops
        bounded = args.historico and not args.dia and not args.recoletar and not args.ate_o_fim and not oldest_first
        button = Image.open(ref_path('botao'))
        seen_bottom, climbs, failures = 0, 0, 0
        shown = None  # the rows before the last scroll
        last = None   # the date of the match just collected: the list comes back where it was left
        mine = set()  # the folders of this run: back on the list, the match just collected is not the end of the new ones
        tried = {}    # how many times a match failed: after two it is left for another run
        while self.did[account] < args.limite:
            p = self.p
            img = p.shot()
            new_here = None
            stop_here = False
            rows = find_buttons(screens, img, button, p.sx, p.sy)
            here = [(y, read_row(screens, img, y, p.sx, p.sy, self.types)[0]) for y in rows]
            dates = [d for _y, d in here if d]
            if last and dates and max(dates) < last and climbs < 6 and not oldest_first:
                # back lower than where the match was (every row older than it): up a little, never the whole list
                scroll(p, screens, 'subir')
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
                date, kind = read_row(screens, img, y, p.sx, p.sy, self.types)
                if args.dia:
                    # the list goes from the newest down: past the day, nothing more of it below
                    if date is None or date[:10] > args.dia:
                        continue
                    if date[:10] < args.dia:
                        stop_here = 'passou do dia %s: fim' % args.dia
                        break
                if not wanted(kind, args.todos_os_tipos):
                    self.skipped.setdefault(account, {})[date] = kind   # by its date: the list shows it on several screens
                    continue
                what = decide(index, date, key, kind, history, args.recoletar, mine, account)
                if what == 'fim':
                    stop_here = 'chegou a uma partida já coletada: fim'
                    break
                if what == 'pula' or tried.get(date, 0) >= 2:
                    continue
                again = what == 'de novo'
                if self.champion is not None:
                    portrait = linha.portrait_crop(screens, img, y, p.sx, p.sy)
                    if portrait is None or not linha.is_champion(portrait, self.champion):
                        continue
                gold = linha.read_gold(gold_crop(screens, img, y, p.sx, p.sy))
                # a friend's match that another account already brought: the ten players are in it. (The user's own is
                # collected even after a friend's: the match is then seen from the user's side.)
                twin = index.seen_by_another(date, gold, account) if friend and not again else None
                if twin:
                    index.add(twin['pasta'], key, date, kind, account, colega=True, mesma_de=twin.get('conta') or MAIN_ACCOUNT)
                    also(os.path.join(OUT, twin['pasta']), account)
                    mine.add(twin['pasta'])
                    print('partida de %s: a mesma que %s já trouxe' % (date, twin.get('conta') or MAIN_ACCOUNT))
                    continue
                new_here = (y, key, date, kind, again, gold)
                break
            if stop_here:
                print(stop_here)
                break
            if new_here is None:
                stayed = shown is not None and same_rows(here, shown)
                shown = here
                moved = scroll(p, screens, 'subir' if oldest_first else 'rolar')
                seen_bottom = seen_bottom + 1 if stayed or not moved else 0
                if seen_bottom >= (2 if here else 5):   # no row at all may be a list still loading
                    print('topo da lista: fim' if oldest_first else 'fim da lista')
                    break
                continue
            shown = None
            date = new_here[2]
            try:
                folder = self.match(account, friend, img, *new_here)
            except Fatal:
                raise
            except STOPS() as e:
                failures += 1
                tried[date] = tried.get(date, 0) + 1
                if failures >= self.MOST_FAILURES:
                    raise e if isinstance(e, Stop) else Stop(str(e))
                self.recover(account, e)
                last = None
                continue
            failures = 0
            mine.add(folder)
            # Back on the list, the game shows it where it was left (01/12/2026): go on from there, the dates say where.
            last = None if oldest_first else date

    def match(self, account, friend, img, y, key, date, kind, again, gold):
        """Opens the row's match, collects it and comes back to the list; the folder's name."""
        args, p, screens = self.args, self.p, self.screens
        folder = os.path.join(OUT, datetime.datetime.now().strftime('%Y-%m-%d_%H%M%S'))
        started = time.time()
        if hasattr(p, 'motor'):
            import rapido
            m = rapido.FastMatch(p, folder)
        else:
            m = Match(p, folder)
        tips = tips_for(args, friend)
        try:
            keep(whole_row(screens, img, y, p.sx, p.sy), os.path.join(folder, '00-linha-da-lista' + EXT))
            m.files.append({'arquivo': '00-linha-da-lista' + EXT, 'mostra': 'a linha da partida no histórico (resultado, tipo, KDA, ouro, itens, data e hora)'})
            print('partida de %s (%s)%s' % (date or 'data não lida', kind, ', de novo: a pasta anterior fica' if again else ''))
            p.tap((screens['lista']['botao_x'], y), None if hasattr(p, 'motor') else 'partida')
            on_screen(p, 'partida')
            m.collect(tips=tips, progress=args.com_progresso)
        except BaseException:
            m.discard()
            raise
        took = time.time() - started
        manifest = {'coletado_em': datetime.datetime.now().isoformat(timespec='seconds'),
                    'data_hora': date, 'tipo': kind, 'conta': account, 'colega': friend, 'campeao': args.campeao,
                    'ouro_da_linha': gold, 'dicas': tips, 'motor': 'agente' if hasattr(p, 'motor') else 'adb',
                    'segundos': round(took), 'etapas': m.steps, 'resolucao': list(p.last.size), 'arquivos': m.files}
        with open(os.path.join(folder, 'manifesto.json'), 'w', encoding='utf-8') as f:
            json.dump(manifest, f, ensure_ascii=False, indent=1)
        name = os.path.basename(folder)
        self.index.add(name, key, date, kind, account, **({'colega': True} if friend else {}))
        self.did[account] += 1
        self.times.append(took)
        self.read_later(folder)
        left = args.limite - self.did[account]
        print('partida %d coletada em %s (%d s)%s' % (self.did[account], folder, took, '' if left <= 0 else
              '; até mais %d, no máximo %d min' % (left, round(left * float(np.mean(self.times)) / 60 + 0.5))))
        return name


def STOPS():
    """What a match can recover from: a screen that did not come, or the phone's program that stopped."""
    import motor
    return Stop, motor.MotorError


def gold_crop(screens, img, y, sx, sy):
    L = screens['lista']['ouro']
    return crop(img, (L['x'][0], y + L['dy'][0], L['x'][1], y + L['dy'][1]), sx, sy)


def also(folder, account):
    """Notes in a match's manifest that this account played it too."""
    path = os.path.join(folder, 'manifesto.json')
    if os.path.exists(path):
        m = json.load(open(path, encoding='utf-8'))
        update_manifest(folder, {'tambem_de': sorted(set(m.get('tambem_de') or []) | {account})})


def accounts_args(c):
    c.add_argument('--conta', action='append', help='outra conta sua ou a de um colega (o nome na configuração; pode repetir); sem ela, a principal')
    c.add_argument('--todas', action='store_true', help='todas as contas da configuração, as suas e as dos colegas, uma depois da outra')
    c.add_argument('--colegas', action='store_true', help='as contas de todos os colegas da configuração')
    c.add_argument('--sem-motor', action='store_true', help='só os comandos do adb, sem o programa no celular (mais lento)')
    c.add_argument('--mesmo-na-principal', action='store_true',
                   help='segue mesmo com a conta principal logada no celular (o risco da automação recai sobre ela)')


def main():
    ap = argparse.ArgumentParser(description='Coletor do histórico de partidas (Wild Rift, por adb).')
    sub = ap.add_subparsers(dest='cmd', required=True)
    sub.add_parser('som', help='devolve o volume do celular, se uma coleta interrompida o deixou mudo')
    r = sub.add_parser('referencias', help='recorta as referências das telas de três prints')
    r.add_argument('lista')
    r.add_argument('partida')
    r.add_argument('estatisticas')
    c = sub.add_parser('coletar', help='coleta as partidas ainda não coletadas')
    c.add_argument('--limite', type=int, default=10, help='quantas partidas, no máximo, de cada conta')
    c.add_argument('--historico', action='store_true',
                   help='não para na primeira já coletada; desce a lista até a mais antiga já coletada')
    c.add_argument('--ate-o-fim', action='store_true', help='com --historico: desce a lista inteira, também abaixo da mais antiga coletada')
    c.add_argument('--dia', help='só as partidas deste dia (AAAA-MM-DD, pela data lida da linha); desce a lista como --historico')
    c.add_argument('--da-mais-antiga', action='store_true',
                   help='desce ao fim da lista e coleta subindo, da partida mais antiga para a mais nova (as mais antigas '
                        'são as primeiras que o histórico perde)')
    c.add_argument('--com-som', action='store_true', help='não desliga o som do celular enquanto coleta')
    c.add_argument('--sem-elo', action='store_true', help='não abre a tela da temporada (o elo da conta) antes das partidas')
    accounts_args(c)
    c.add_argument('--ler', action='store_true', help='lê as prints de cada partida (tools/leitor) enquanto coleta a próxima')
    c.add_argument('--dicas', choices=('uteis', 'essenciais', 'todas', 'nenhuma'),
                   help='quais barrinhas tocar; sem isto, "uteis" nas suas contas e "essenciais" nas dos colegas')
    c.add_argument('--todos-os-tipos', action='store_true',
                   help='também as partidas que não são Ranqueadas nem Ranqueadas Lendárias (personalizadas, normais...)')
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
    accounts_args(e)
    e.add_argument('--devagar', type=float, default=1.0)
    sub.add_parser('compactar', help='converte para WebP as prints PNG de coletas antigas')
    sub.add_parser('verificar', help='o que o botão do app confere antes de coletar (uma linha JSON)')
    fg = sub.add_parser('esquecer', help='apaga tudo o que foi coletado da conta de um colega (o app apaga também do banco: use o botão dele)')
    fg.add_argument('colega')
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
        elif a.cmd == 'esquecer':
            with Lock():
                forget(a.colega)
        elif a.cmd == 'referencias-visoes':
            view_refs(a.pasta)
        elif a.cmd == 'titulos':
            titles(a)
        elif a.cmd == 'medir':
            measure(a)
        elif a.cmd == 'elo':
            rank_only(a)
        elif a.cmd == 'som':
            Quiet(Phone(yaml.safe_load(open(os.path.join(HERE, 'telas.yml'), encoding='utf-8')), load_config().get('serial') if os.path.exists(config_path()) else None)).off()
        else:
            collect(a)
    except Stop as e:
        print('parou:', e)
        if a.cmd in ('coletar', 'elo'):
            save_error()
        sys.exit(1)


if __name__ == '__main__':
    main()
