"""The collector's fast hand (22/12/2026): the same screens and the same files as coletor.py's Phone and Match, through
the program on the phone (motor.py, agente/Agent.java) instead of one adb command per tap and per screenshot.

What changes is only how it waits: each screen is taken when it stopped moving on the phone itself, so nothing is
guessed and nothing waits longer than the game takes. What each file holds, and its name, stay the same.
"""
import time

import numpy as np
from PIL import Image

import coletor
from coletor import Stop, crop, differs, gray
from motor import Motor, MotorError, OutOfGame


class Interrupted(Exception):
    """The game left the front in the middle of a batch of touches, and is back: the batch starts again."""


class FastPhone(coletor.Phone):
    def __init__(self, screens, serial=None, slow=1.0):
        super().__init__(screens, serial, slow)
        self.motor = Motor(self.adb, coletor.GAME)
        self.R = screens['ritmo']
        self.sx, self.sy = self.motor.size[0] / self.ref_w, self.motor.size[1] / self.ref_h
        if self.motor.size[1] > self.motor.size[0]:
            self.close()
            raise Stop('a tela está em retrato: o jogo não está aberto em primeiro plano')
        self.ask('ignorar', *self.box(self.R['brilho_da_aba']))

    def close(self):
        self.motor.close()

    # ---------- requests ----------

    def back_in_game(self):
        """A touch was refused (another window in front): waits for the game, up to 30 s, without touching anything."""
        self.in_game(force=True)
        self.motor.ask('seguir')

    def ask(self, *words):
        """One request; a refused touch is asked again once the game is back in front."""
        for _ in range(3):
            try:
                return self.motor.ask(*words)
            except OutOfGame:
                self.back_in_game()
        raise Stop('o jogo não fica em primeiro plano')

    def batch(self, requests):
        """Several requests sent at once (the phone goes through them with nothing to wait for), their answers in
        order. Interrupted when the game left the front meanwhile: the phone refused every touch from there on."""
        for r in requests:
            self.motor.send(*r)
        out, refused = [], False
        for _ in requests:
            try:
                out.append(self.motor.receive())
            except OutOfGame:
                refused = True
        if refused:
            self.back_in_game()
            raise Interrupted()
        return out

    def box(self, b):
        """A box of telas.yml in the phone's pixels."""
        w, h = self.motor.size
        return (max(0, int(b[0] * self.sx)), max(0, int(b[1] * self.sy)), min(w, int(b[2] * self.sx)), min(h, int(b[3] * self.sy)))

    def ms(self, v):
        return int(round(v * self.slow))

    # ---------- the old Phone's touches and screenshots ----------

    def in_game(self, force=False, grace=30):
        # the phone checks the focus before every touch; from here only when it refused one, or at the start
        if force:
            super().in_game(True, grace)

    def shot(self, rows=None, before=''):
        return self._keep(self.motor.shot())

    def part(self, box):
        """A box of the screen (telas.yml's coordinates), and only it."""
        return self.motor.shot(self.box(box))

    def tap(self, p, wait=None):
        self.ask('toque', *self.xy(p), 24)
        if wait:
            self.wait(wait)

    def tap_shot(self, steps, rows=None):
        for at, wait in steps:
            self.tap(at)
            if wait:
                time.sleep(self.secs(wait))
        return self.shot(rows)

    def swipe(self, s, wait=None):
        self.ask('arrasto', *self.xy(s['de']), *self.xy(s['ate']), s['ms'], s.get('parado', 0))
        if wait:
            self.wait(wait)

    # ---------- waiting by looking ----------

    def change(self, region, tap=None, need=False):
        """Taps and waits for a region of telas.yml (`ritmo`) to change and stop. need: the tap is repeated when
        nothing changed (the game ate it), and the collector stops if it still does not."""
        for _ in range(3 if need else 1):
            r, _b = self.ask(*self.change_words(region, tap))
            if r['mudou'] == '1' or not need:
                return r['mudou'] == '1'
        raise Stop('o toque em %s não teve efeito' % (tap,))

    def change_words(self, region, tap=None):
        R = self.R[region]
        x, y = self.xy(tap) if tap else (-1, -1)
        return ('mudar', x, y) + self.box(R['caixa']) + (self.ms(R['comeca']), self.ms(R['para']), self.ms(R['no_maximo']), R['pixels'])

    def base(self):
        """The screen, kept on the phone as what the next tooltips are measured against."""
        _, b = self.ask('base')
        return self._keep(self.motor.image(b, self.motor.size[0]))

    def off_base(self):
        """How many pixels of the Dados table are not as in the base."""
        return int(self.ask('confere', *self.box(self.R['visao']['caixa']))[0]['n'])


def belongs(box, at, side):
    """Whether a tooltip's box is the one of the bar tapped: an ally's opens to the right of the bar and its arrow
    touches it, an enemy's to the left (13,000 tooltips collected until 22/12/2026). In telas.yml's coordinates."""
    if side == 'a':
        d = box[0] - at[0]
        return -20 <= d <= 0 or 48 <= d <= 68
    d = box[2] - at[0]
    return 42 <= d <= 64 or 108 <= d <= 130


class FastMatch(coletor.Match):
    """The same collection as coletor.Match, each step as fast as the game shows it."""

    def view(self, i, view, v, tips='uteis'):
        for _ in range(3):
            files = len(self.files)
            try:
                if self.try_view(i, view, v, tips):
                    return
                print('a visão %s ainda mudava quando a print foi tirada: de novo' % view)
            except Interrupted:
                print('a visão %s foi interrompida: de novo' % view)
            del self.files[files:]
        raise Stop('a visão %s não parou de mudar' % view)

    def open_view(self, view, v):
        p, S = self.p, self.p.t['estatisticas']
        ref = Image.open(coletor.ref_path('visao-%s' % view)) if coletor.has_ref('visao-%s' % view) else None
        for _ in range(3):
            if p.change('menu', S['dados']['menu']):
                p.change('visao', v['menu'])
                img = p.base()
                if ref is None or differs(gray(crop(img, S['dados']['rotulo'], p.sx, p.sy), ref.size), gray(ref)) < 18:
                    return img
            p.tap(S['fechar_dica'], 'dica')
        raise Stop('a visão %s não abriu no menu da aba Dados' % view)

    def try_view(self, i, view, v, tips):
        """One Dados view; False when its screen was still counting (known after the tooltips: the table with nothing
        open against the screen taken)."""
        p = self.p
        D = p.t['estatisticas']['dados']
        base = self.open_view(view, v)
        self.save('10-dados-%d-%s' % (i, view), 'Dados, visão ' + view, base)
        bars, layout = [], D['layouts'][v['layout']]
        columns = [] if tips == 'nenhuma' else range(1, len(layout['aliadas']) + 1) if tips == 'todas' \
            else v.get('essenciais', []) if tips == 'essenciais' else v['dicas']
        for side, cols in (('a', layout['aliadas']), ('i', layout['inimigas'])):
            for r, y in enumerate(D['linhas']):
                for c in columns:
                    x = cols[c - 1]
                    what = 'dica da barrinha: visão %s, %s %d, coluna %d (%s)' % (
                        view, 'aliado' if side == 'a' else 'inimigo', r + 1, c, v['titulos'][c - 1])
                    if coletor.empty_bar(p, base, (x, y), D['barra_vazia_abaixo_de']):
                        self.files.append({'arquivo': None, 'mostra': what, 'toque': [x, y], 'barra_vazia': True})
                    else:
                        bars.append(('11-dica-%s-%s%d-col%d' % (view, side, r + 1, c), what, (x, y), side))
        if bars:
            self.tooltips(bars)
        return p.off_base() < 50

    def tooltips(self, bars):
        """All of a view's tooltips in one batch; the ones that did not open, or that are not of their bar, are tapped
        again one at a time, slower."""
        got = self.tap_bars(bars, self.p.R['dica'])
        for k, (name, what, at, side) in enumerate(bars):
            box, img = got[k]
            for _ in range(2):
                if box is not None and belongs(self.unscaled(box), at, side):
                    break
                self.again = getattr(self, 'again', 0) + 1
                box, img = self.tap_bars([bars[k]], self.p.R['dica_devagar'])[0]
            entry = {'arquivo': name + coletor.EXT, 'mostra': what, 'toque': list(at)}
            if box is None:
                entry.update(arquivo=None, dica=False)
            else:
                if not belongs(self.unscaled(box), at, side):
                    entry['suspeita'] = True   # kept, but it is not where this bar's tooltip opens
                    print('a dica de %s abriu fora do lugar' % name)
                self.store(img, name)
                entry['recorte'] = [int(n) for n in box]
            self.files.append(entry)

    def unscaled(self, box):
        p = self.p
        return box[0] / p.sx, box[1] / p.sy, box[2] / p.sx, box[3] / p.sy

    def tap_bars(self, bars, pace):
        p, S = self.p, self.p.t['estatisticas']
        sides = S['fechar_dica_lados']
        words, last = [], None
        for _, _, at, side in bars:
            close = p.xy(sides[last]) if last else (-1, -1)
            words.append(('dica',) + close + p.xy(at) + (p.ms(pace['folga']), p.ms(pace['para']), p.ms(pace['no_maximo']), pace['pixels']))
            last = side
        out = []
        answers = p.batch(words)
        p.change('fechar', sides[last])
        for r, b in answers:
            if r['velha'] == '1' or r['n'] == '0':
                out.append((None, None))
                continue
            box = tuple(int(r[k]) for k in ('x0', 'y0', 'x1', 'y1'))
            out.append((box, p.motor.image(b, box[2] - box[0])))
        return out

    def scoreboard(self):
        # the items' icons come after the board
        self.p.change('placar')
        self.save('01-placar', 'placar da partida: KDA, ouro, feitiços, itens e runa de cada jogador, duração')

    def open_statistics(self):
        self.p.change('tela', self.p.t['partida']['estatisticas'], need=True)
        coletor.on_screen(self.p, 'estatisticas')
        self.p.change('visao', self.p.t['estatisticas']['abas']['dados'])

    def players(self, tab, n):
        """The ten players of the Runa or Item tab in one batch. The tap on a player that changed nothing is of the
        one already open (the first); any other is repeated."""
        p, S = self.p, self.p.t['estatisticas']
        J = S['jogadores']
        who = [(side, r, (x, y)) for side, x in (('a', J['x_aliados']), ('i', J['x_inimigos'])) for r, y in enumerate(J['y'])]
        whole = ('print', 0, 0) + p.motor.size
        for _ in range(3):
            p.change('jogador', S['abas'][tab])
            words = []
            for _s, _r, at in who:
                words += [p.change_words('jogador', at), whole]
            try:
                got = p.batch(words)
            except Interrupted:
                continue
            still = [k for k in range(1, len(who)) if got[2 * k][0]['mudou'] == '0']
            if still:
                print('aba %s: %d toque(s) sem efeito, de novo' % (tab, len(still)))
                continue
            for k, (side, r, _at) in enumerate(who):
                self.save('%d-%s-%s%d' % (n, tab, side, r + 1), '%s do %s %d' % (
                    'runas' if tab == 'runa' else 'itens', 'aliado' if side == 'a' else 'inimigo', r + 1),
                    p.motor.image(got[2 * k + 1][1], p.motor.size[0]))
            return
        raise Stop('a aba %s não respondeu aos toques' % tab)

    def charts(self):
        p, S = self.p, self.p.t['estatisticas']
        G = S['grafico']
        p.change('grafico', S['abas']['grafico'])
        p.change('grafico', G['ouro'])
        self.save('40-grafico-ouro', 'gráfico da diferença de ouro, com a trilha de abates e objetivos')
        p.change('grafico', G['exp'], need=True)
        self.save('41-grafico-exp', 'gráfico da diferença de experiência, com a trilha de abates e objetivos')
        p.tap(G['ouro'])

    def leave(self):
        p = self.p
        p.tap(p.t['estatisticas']['voltar'])
        coletor.on_screen(p, 'partida')
        p.tap(p.t['partida']['voltar'])
        coletor.on_screen(p, 'lista')
