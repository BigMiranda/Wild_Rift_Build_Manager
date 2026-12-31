"""What the live reader does with what it sees, with no phone and no picture of a player: python -m unittest tools/aovivo/test_seguir.py"""
import contextlib
import http.server
import io
import json
import os
import sys
import threading
import unittest
from concurrent.futures import Future

import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import janela
import seguir
import tela
from texto import closest


def draft(phase, picks=None, shown=None, ally=None, me=2, first=None, ours=None, turn=None):
    team = lambda p, v: {'bans': [None] * 5, 'picks': p or [None] * 5, 'previas': v or [None] * 5, 'rotas': [None] * 5}
    return {'tela': 'draft', 'fase': phase, 'primeira': first, 'vez': turn, 'eu': me, 'nos': team(ours, ally), 'eles': team(picks, shown)}


class DraftTest(unittest.TestCase):
    def test_only_the_opponents_previews_are_told_and_a_pick_ends_them(self):
        s = seguir.State()
        for _ in range(2):
            s.draft(draft('escolhas', shown=['Zed'] + [None] * 4, ally=['Lux'] + [None] * 4))
        self.assertEqual(s.told()['previas'][0], 'Zed')
        self.assertNotIn('Lux', str(s.told()))
        for _ in range(2):
            s.draft(draft('escolhas', picks=['Zed'] + [None] * 4))
        self.assertEqual((s.told()['previas'][0], s.told()['times']['eles']['picks'][0]), (None, 'Zed'))

    def told(self, s, *looks):
        for d in looks:
            for _ in range(2):
                s.draft(d)
        return s.told()['nossas']

    def test_an_allys_champion_is_told_only_while_the_opponents_see_it_too(self):
        ally = ['Lux', 'Vi', 'Zed', 'Jinx', 'Thresh']
        s = seguir.State()
        self.assertEqual(self.told(s, draft('previa', ally=ally, first='nos'), draft('bans', ally=ally, first='nos')), [None] * 5, 'antes da vez de alguém')
        self.assertNotIn('Vi', str(s.told()))
        self.assertEqual(self.told(s, draft('escolhas', ally=ally, turn='nos')), ['Lux', None, None, None, None], 'quem começa escolhe sozinho')
        rest = [None, 'Vi', 'Zed', 'Jinx', 'Thresh']
        self.assertEqual(self.told(s, draft('escolhas', ours=['Lux'] + [None] * 4, ally=rest, turn='eles')), [None] * 5, 'a vez é deles')
        self.assertEqual(self.told(s, draft('escolhas', ours=['Lux'] + [None] * 4, ally=rest, turn='nos')), [None, 'Vi', 'Zed', None, None])
        self.assertEqual(self.told(s, draft('escolhas', ours=['Lux', 'Vi'] + [None] * 3, ally=[None, None] + ally[2:], turn='nos')), [None, None, 'Zed', None, None])

    def test_with_the_order_unknown_no_ally_is_told(self):
        ally = ['Lux', 'Vi', 'Zed', 'Jinx', 'Thresh']
        self.assertEqual(self.told(seguir.State(), draft('escolhas', ally=ally, turn='nos')), [None] * 5, 'às cegas ninguém vê o outro time')
        self.assertEqual(seguir.picking('eles', [None] * 5), [0, 1])
        self.assertEqual(seguir.picking('eles', ['a', 'b', 'c', None, None]), [3])
        self.assertEqual(seguir.picking('eles', [None, None, 'c', None, None]), [], 'alguém escolheu fora da ordem conhecida')
        self.assertEqual(seguir.picking('nos', ['a'] * 5), [])

    def test_a_face_seen_once_is_not_told_and_a_known_one_never_goes_away(self):
        s = seguir.State()
        s.draft(draft('escolhas', picks=['Zed'] + [None] * 4))
        self.assertIsNone(s.teams['eles']['picks'][0])
        s.draft(draft('escolhas', picks=['Zed'] + [None] * 4))
        s.draft(draft('escolhas'))
        self.assertEqual(s.teams['eles']['picks'][0], 'Zed')

    def test_another_draft_starts_clean_and_a_hidden_title_does_not(self):
        s = seguir.State()
        for _ in range(2):
            s.draft(draft('escolhas', picks=['Zed'] + [None] * 4, first='eles'))
        self.assertEqual(s.n, 1)
        s.stage = 'fora'
        s.draft(draft('preparo', picks=['Zed'] + [None] * 4))
        self.assertEqual((s.n, s.first), (1, 'eles'))
        s.draft(draft('previa', first='nos'))
        self.assertEqual(s.n, 1, 'uma leitura só pode ser engano')
        s.draft(draft('previa', first='nos'))
        self.assertEqual((s.n, s.first, s.teams['eles']['picks'][0]), (2, 'nos', None))

    def test_a_draft_that_fell_in_the_bans(self):
        s = seguir.State()
        for phase in ('previa', 'bans', 'bans'):
            d = draft(phase)
            d['nos']['bans'][0] = 'Zed' if phase == 'bans' else None
            s.draft(d)
        self.assertEqual((s.n, s.teams['nos']['bans'][0]), (1, 'Zed'))
        for _ in range(2):
            s.draft(draft('previa'))
        self.assertEqual((s.n, s.teams['nos']['bans'][0]), (2, None))

    def test_loading_keeps_what_it_read(self):
        s = seguir.State()
        cards = lambda rune: {'eu': 3, **{t: [{'feiticos': ['Flash', None], 'fundamental': rune} for _ in range(5)] for t in seguir.TEAMS}}
        s.loading(cards('Aery'), {t: ['Lux'] + [None] * 4 for t in seguir.TEAMS})
        s.loading(cards(None), {t: [None] * 5 for t in seguir.TEAMS})
        self.assertEqual((s.n, s.lane, s.cards['nos'][0]['campeao'], s.cards['nos'][0]['fundamental']), (1, 'Dragão', 'Lux', 'Aery'))


class PagesTest(unittest.TestCase):
    def test_a_long_name_takes_two_lines(self):
        names = ['Aperto dos Mortos-Vivos', 'Demolir', 'Osso Revestido']
        lines = ['Jogador 4 (IA)', 'APERTO DOS', 'MORTOS-VIVOS', 'DEMOLIR', 'Zed', 'OSSO REVESTIDO', '52%']
        self.assertEqual(tela.runes_of(lines, names), names)

    def test_two_windows_alike_win_over_the_icon(self):
        f = seguir.Follower.__new__(seguir.Follower)
        f.state, f.doubt, f.tell = seguir.State(), {}, lambda: None
        f.state.cards = {t: [{'fundamental': None, 'runas': []} for _ in range(5)] for t in seguir.TEAMS}
        page = ['Conquistador', 'Brutal', 'Triunfo', 'Até a Morte', 'Osso Revestido']

        def read(p):
            done = Future()
            done.set_result(p)
            f.pages({6: done})
            return f.card(6)['runas']

        f.card(6)['fundamental'] = 'Aperto dos Mortos-Vivos'
        self.assertEqual(read(page), [], 'pode ser a janela de outro jogador')
        self.assertEqual(read(page[:3]), [], 'incompleta')
        self.assertEqual(read(page), [])
        self.assertEqual(read(page), page)
        self.assertEqual(f.card(6)['fundamental'], 'Conquistador')


class ClockTest(unittest.TestCase):
    def test_the_countdown_before_the_match_is_not_the_clock(self):
        c = seguir.Clock()
        self.assertEqual([c.read(10, 100), c.read(7, 103), c.read(None, 105)], [None] * 3)
        self.assertIsNone(c.read(1, 112))
        self.assertEqual(c.read(4, 115), {'segundos': 4, 'em': 115000})

    def test_text(self):
        self.assertEqual([tela.clock_of(t) for t in ('00:32', 'oo:27', '1:05', '12.40', '00:2ñ', '16ms', '', None)], [32, 27, 65, 760, None, None, None, None])

    def test_far(self):
        a = {'segundos': 60, 'em': 0}
        self.assertFalse(seguir.far(a, {'segundos': 71, 'em': 10000}))
        self.assertTrue(seguir.far(a, {'segundos': 75, 'em': 10000}))


class CardTest(unittest.TestCase):
    NAMES = ['Annie', 'Samira', 'Vi', 'Viego', 'Milio', 'Master Yi', 'Darius', 'Miss Fortune']

    def test_a_skins_name_is_still_the_champions(self):
        five = ['Annie', 'Samira', 'Viego', 'Milio', 'Darius']
        self.assertEqual(tela.assign(['Darius', 'Viego', 'Annie', 'Samira PsyOps', 'Mi1io'], five, self.NAMES), ['Darius', 'Viego', 'Annie', 'Samira', 'Milio'])

    def test_the_last_one_is_who_is_left(self):
        five = ['Annie', 'Samira', 'Viego', 'Milio', 'Darius']
        self.assertEqual(tela.assign(['Darius', 'Viego', 'Annie', '???', 'Milio'], five, self.NAMES)[3], 'Samira')

    def test_with_no_draft_any_champion_written_there(self):
        self.assertEqual(tela.assign(['Master Yi', 'Viego Rei', 'xx'], [], self.NAMES), ['Master Yi', 'Viego', None])


class ScreenTest(unittest.TestCase):
    def loading(self):
        a = np.zeros((tela.H, tela.W, 3), np.uint8)
        a[:] = (20, 20, 40)
        for x in tela.CARD_X:
            a[60:480, x + tela.CARD_EDGE - 1:x + tela.CARD_EDGE + 2] = (64, 99, 162)
        return a

    def test_the_loading_screen_is_five_blue_lines_even_with_a_window_open(self):
        a = self.loading()
        self.assertTrue(tela.is_loading(Image.fromarray(a)))
        x0, y0, x1, y1 = tela.page_box(2)
        a[y0:y1, x0 - 200:x1] = (12, 16, 22)
        self.assertTrue(tela.is_loading(Image.fromarray(a)))
        self.assertFalse(tela.is_loading(Image.new('RGB', (tela.W, tela.H), (40, 60, 140))), 'uma tela azul não é o carregamento')

    def ranked(self):
        a = np.zeros((tela.H, tela.W, 3), np.uint8)
        a[:] = (30, 24, 30)
        for x in tela.CARD_X:
            for e in (x + tela.CARD_EDGE, x + tela.CARD_RIGHT):
                a[700:1200, e - 1:e + 2] = (170, 45, 50)
        return a

    def test_a_ranked_loading_screen_is_known_by_the_enemies_red_frames(self):
        a = self.ranked()
        self.assertFalse(tela.framed(Image.fromarray(a).crop(tela.FRAME)), 'a moldura do elo cobre o azul dos aliados')
        self.assertTrue(tela.is_loading(Image.fromarray(a)))
        for k in range(5, 10):
            b = a.copy()
            x0, y0, x1, y1 = tela.page_box(k)
            b[y0:y1, x0:x1] = (12, 16, 22)
            self.assertTrue(tela.is_loading(Image.fromarray(b)), k)
        self.assertFalse(tela.is_loading(Image.new('RGB', (tela.W, tela.H), (170, 45, 50))), 'uma tela vermelha não é o carregamento')

    def test_only_keystones_are_looked_for_beside_the_spells(self):
        stones = tela.keystones()
        self.assertIn('Conquistador', stones)
        self.assertNotIn('Demolir', stones)
        self.assertLessEqual(stones, set(tela.load('runas')))

    def test_a_window_open_is_a_change_of_its_place(self):
        a = self.loading()
        base = Image.fromarray(a.copy())
        for k in range(10):
            x0, y0, x1, y1 = box = tela.page_box(k)
            b = a.copy()
            b[y0:y1, x0:x1] = (90, 90, 90)
            self.assertTrue(tela.changed(base.crop(box), Image.fromarray(b).crop(box)))
            self.assertFalse(tela.changed(base.crop(box), base.crop(box)))
            self.assertTrue(0 <= x0 < x1 <= tela.W and y1 <= tela.H, k)

    def test_the_seeds_pictures_find_themselves(self):
        faces = tela.pictures('campeoes-wr', tela.load('campeoes'))
        lib = tela.Library(faces, tela.FACE)
        screen = Image.new('RGB', (tela.W, tela.H), (20, 24, 40))
        for i, (name, img) in enumerate(faces[::14]):
            r = tela.FACE_R
            screen.paste(img.convert('RGB').resize((2 * r, 2 * r)), (200 * i + 100 - r, 500 - r))
        for i, (name, _) in enumerate(faces[::14]):
            found = lib.find(screen, 200 * i + 100, 500, tela.FACE_R)
            self.assertEqual(found[0], name)
            self.assertGreater(found[1], tela.SURE)

    def test_a_smaller_phone(self):
        self.assertEqual(tela.on_phone(100, 200, (tela.W, tela.H)), (100, 200))
        self.assertEqual(tela.on_phone(tela.W / 2, tela.H, (1600, 720)), (800, 720))


class SourceTest(unittest.TestCase):
    def follower(self, window, phone):
        f = seguir.Follower.__new__(seguir.Follower)
        f.state, f.source, f.told = seguir.State(), None, []
        f.window = type('W', (), {'shot': lambda _: window[0]})()
        f.look = f.shot = lambda rows=None: phone
        f.tell = lambda: f.told.append(f.source)
        return f

    def test_the_phone_is_only_asked_when_scrcpys_window_shows_nothing(self):
        window = ['janela']
        f = self.follower(window, 'cabo')
        self.assertEqual([f.see(), f.see(900)], ['janela'] * 2)
        window[0] = None         # closed, minimized or standing up
        self.assertEqual([f.see(), f.see(900)], ['cabo'] * 2)
        self.assertEqual(f.told, ['janela', 'cabo'], 'o app só é avisado quando muda')

    def test_the_phones_screen_inside_a_window_with_bars(self):
        self.assertEqual(janela.content(2756, 1268), (0, 0, 2756, 1268))
        self.assertEqual(janela.content(1378, 834), (0, 100, 1378, 734))
        self.assertEqual(janela.content(1600, 634), (111, 0, 1489, 634))

    def test_without_the_cable_the_cards_are_still_read(self):
        f = self.follower(['janela'], None)
        f.source, f.motor, f.doubt, f.said = 'janela', None, {}, []
        screens = iter([Image.fromarray(ScreenTest().ranked())] * 2 + [Image.new('RGB', (tela.W, tela.H))])
        f.see = lambda rows=None: next(screens)

        def gone():
            raise seguir.MotorError('device not found')
        f.shot, f.say, f.keep, f.rest = gone, f.said.append, lambda *a: None, lambda: None
        cards = {'eu': 0, **{t: [{'feiticos': ['Flash', 'Curar'], 'fundamental': 'Conquistador'}] * 5 for t in seguir.TEAMS}}
        f.read = type('R', (), {'loading': lambda _, img: cards, 'named': lambda _, img, known: {t: ['Lux'] * 5 for t in seguir.TEAMS}})()
        f.loading(next(screens))
        self.assertEqual((f.state.cards['eles'][4]['campeao'], f.state.cards['eles'][4]['runas']), ('Lux', []))
        self.assertIn('Celular desconectado', f.said[0])


class AppTest(unittest.TestCase):
    """The phone's screen as the app gives it, before scrcpy's window is looked for."""

    def serve(self, answer):
        class Page(http.server.BaseHTTPRequestHandler):
            def do_GET(self):
                self.server.asked.append(self.path)
                self.send_response(200 if answer else 204)
                self.end_headers()
                self.wfile.write(answer)

            def log_message(self, *_):
                pass
        server = http.server.HTTPServer(('127.0.0.1', 0), Page)
        server.asked = []
        threading.Thread(target=server.serve_forever, daemon=True).start()
        self.addCleanup(server.server_close)
        self.addCleanup(server.shutdown)
        return server, janela.App(address='http://127.0.0.1:%d' % server.server_port)

    def test_a_smaller_picture_comes_in_the_screens_size(self):
        out = io.BytesIO()
        Image.new('RGB', (1920, 882), (200, 30, 30)).save(out, 'JPEG')
        server, app = self.serve(out.getvalue())
        img = app.shot()
        self.assertEqual(img.size, (tela.W, tela.H))
        self.assertGreater(img.getpixel((tela.W // 2, tela.H // 2))[0], 180)
        self.assertEqual(server.asked, ['/api/aovivo/tela/quadro'])

    def test_with_the_screen_off_it_is_not_asked_all_the_time(self):
        server, app = self.serve(b'')
        self.assertIsNone(app.shot())
        self.assertIsNone(app.shot())
        self.assertEqual(len(server.asked), 1)

    def test_without_an_app_nothing_is_asked(self):
        self.assertIsNone(janela.App(address='').shot())


class EndTest(unittest.TestCase):
    """The words the game ends a match with, drawn from the kept shapes."""

    def screen(self, place, word, light=0):
        x0, y0, x1, y1 = tela.ENDS[place]
        c = tela.END_CELL[place]
        g = tela.end_words()[place][word].reshape((y1 - y0) // c, (x1 - x0) // c)
        a = np.full((tela.H, tela.W, 3), 40, np.uint8)
        a[y0:y1, x0:x1] = np.kron(np.clip(60 + light + 1800 * g, 0, 255), np.ones((c, c)))[:, :, None]
        return Image.fromarray(a)

    def test_each_word_in_its_place(self):
        words = tela.end_words()
        for place in tela.ENDS:
            for word in words[place]:
                self.assertEqual([tela.end_word(self.screen(place, word), p, words[p]) for p in tela.ENDS], [word if p == place else None for p in tela.ENDS])
        self.assertIsNone(tela.end_word(Image.new('RGB', (tela.W, tela.H), (90, 90, 90)), 'placar', words['placar']))

    def follower(self, ends, boards):
        f = seguir.Follower.__new__(seguir.Follower)
        f.state, f.after = seguir.State(), {'t': 1200, 'until': 2000, 'looks': 0}
        f.read = type('R', (), {'ended': lambda _, img: ends.pop(0), 'final': lambda _, img, known: boards.pop(0)})()
        return f

    def test_the_final_scoreboard_waits_until_it_is_read_whole(self):
        half, good = board(ouro=None), board()
        f = self.follower([('escudo', 'VITÓRIA'), None, ('placar', 'VITÓRIA'), ('placar', 'VITÓRIA')], [half, good])
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            for t in range(4):
                f.last_board(None, 1500 + t)
        told = [json.loads(x) for x in out.getvalue().splitlines()]
        self.assertEqual((len(told), told[0]['t'], told[0]['quadro']['fim'], f.after), (1, 1200, True, None))

    def test_a_remake_has_no_winner(self):
        f = self.follower([], [])
        f.state.clock = {'segundos': 60, 'em': 1000000}
        for word, won in (('RECRIAÇÃO', None), ('DERROTA', False), ('VITÓRIA', True)):
            out = io.StringIO()
            with contextlib.redirect_stdout(out):
                f.end(('escudo', word), 1060)
            self.assertEqual((json.loads(out.getvalue()).get('venceu'), json.loads(out.getvalue())['t']), (won, 120))


class TextTest(unittest.TestCase):
    def test_closest(self):
        self.assertEqual(closest('FASE DE BANlMENTO', tela.TITLES, 0.75), 'FASE DE BANIMENTO')
        self.assertIsNone(closest('LOJA', tela.TITLES, 0.75))



def board(**mine):
    row = lambda c: {'campeao': c, 'nivel': 9, 'kda': [1, 0, 2], 'ouro': 6000, 'itens': ['Desespero Eterno', None, None, None, None, None]}
    b = {'nos': [row(c) for c in ('Ornn', 'Vi', 'Ekko', 'Jinx', 'Seraphine')], 'eles': [row(c) for c in ('Vladimir', 'Amumu', 'Mel', "Kai'Sa", 'Thresh')], 'eu': 0}
    b['nos'][0].update(mine)
    return b


class CourseTest(unittest.TestCase):
    """How the match goes, from what the user opens by themselves."""

    def look(self, c, t, gold=None, kda='', kills=(None, None), shop=None, open_=None):
        return c.look(t, {'ouro': gold, 'nos': kills[0], 'eles': kills[1], 'kda': kda}, shop, open_)

    def test_gold_is_noted_now_and_then_and_a_purchase_at_once(self):
        c = seguir.Course()
        self.assertEqual(self.look(c, 100, 900), [{'tipo': 'andamento', 't': 100, 'ouro': 900}])
        self.assertEqual(self.look(c, 101, 903), [])
        self.assertEqual(self.look(c, 102, 53), [], 'um número lido uma vez pode ser engano')
        self.assertEqual(self.look(c, 103, 55), [{'tipo': 'andamento', 't': 103, 'ouro': 55, 'gastou': 848}])

    def test_kills_need_two_looks_and_never_go_back(self):
        c = seguir.Course()
        self.look(c, 100, 900, '000', (0, 0))
        self.assertEqual(self.look(c, 101, 901, '000', (0, 0))[0]['abates'], [0, 0])
        self.look(c, 102, 902, '010', (0, 1))
        self.assertEqual(self.look(c, 103, 903, '010', (0, 1)), [{'tipo': 'andamento', 't': 103, 'kda': [0, 1, 0], 'abates': [0, 1], 'ouro': 903}])
        for t in (104, 105):
            self.assertEqual(self.look(c, t, 904, '000', (0, 0)), [])

    def test_what_an_item_gathered_is_told_when_two_looks_agree(self):
        c, told = seguir.Course(), []
        for t, n in enumerate(['99', '99', '131', None, '131', '131', '131', '010', '010']):
            told += [x['acumulos']['lido'] for x in c.look(t, {'ouro': None, 'nos': None, 'eles': None, 'kda': '', 'acumulos': n}, None, None) if 'acumulos' in x]
        self.assertEqual(told, ['99', '131', '010'])

    def test_lost_slashes_are_the_split_that_grows_the_least(self):
        self.assertEqual(tela.kda_of('5718', [5, 7, 17]), [5, 7, 18])
        self.assertEqual(tela.kda_of('10/2/3', [9, 2, 3]), [10, 2, 3])
        self.assertEqual(tela.kda_of('111', [0, 1, 1]), [1, 1, 1])
        self.assertIsNone(tela.kda_of('1112', None))
        self.assertIsNone(tela.kda_of('mao', [1, 1, 1]))

    def test_a_board_is_told_once_while_only_its_gold_runs(self):
        c = seguir.Course()
        self.assertIn('quadro', self.look(c, 100, open_=board())[0])
        self.assertEqual(self.look(c, 101, open_=board(ouro=6010)), [])
        new = self.look(c, 200, open_=board(itens=['Desespero Eterno', 'Colete Espinhoso', None, None, None, None]))
        self.assertEqual(new[0]['quadro']['nos'][0]['itens'][1], 'Colete Espinhoso')
        self.assertEqual(self.look(c, 201, open_=board(kda=None)), [], 'incompleto: espera a leitura seguinte')

    def test_a_match_found_already_going_is_the_last_one_or_another(self):
        s = seguir.State()
        s.reset('partida')
        s.late = True
        self.assertEqual(s.told()['n'], 0, 'ninguém sabe ainda qual partida é')
        s.adopt(board())
        self.assertEqual((s.told()['n'], s.lane, s.cards['eles'][4]['campeao']), (2, 'Barão', 'Thresh'))
        s.late = True
        s.adopt(board())
        self.assertEqual(s.told()['n'], 2, 'os mesmos dez: a mesma partida')

    def visit(self, bag, looks, at=1000.0, t=600):
        """Looks a fifth of a second apart: [(gold, items or None = closed, how many)], what was told."""
        out = []
        for gold, items, n in looks:
            for _ in range(n):
                at += 0.2
                told = bag.look(at, t, gold, items and (items + [None] * 6)[:6])
                out += [told] if told else []
        return out

    def test_a_purchase_is_told_once_it_settles_and_one_undone_at_once_never(self):
        bag = seguir.Bag()
        a, b = ['Colete Espinhoso'], ['Colete Espinhoso', 'Capa Negatron']
        self.assertEqual(self.visit(bag, [(1500, a, 5), (600, b, 2), (1500, a, 6)]), [])
        self.assertEqual(self.visit(bag, [(1500, a, 3), (600, b, 6)], 1100), [{'oque': 'comprou', 'itens': ['Capa Negatron']}])
        self.assertEqual(self.visit(bag, [(1500, a, 6)], 1101.4), [{'oque': 'desfez', 'itens': ['Capa Negatron']}])

    def test_a_sale_gives_less_back_and_a_finished_item_takes_its_parts(self):
        bag = seguir.Bag()
        self.assertEqual(self.visit(bag, [(900, ['Colete Espinhoso', 'Capa Negatron'], 5), (1530, ['Colete Espinhoso'], 5)]), [{'oque': 'vendeu', 'itens': ['Capa Negatron']}])
        self.assertEqual(self.visit(bag, [(1530, ['Colete Espinhoso'], 3), (30, ['Armadura de Espinhos'], 2), (30, None, 1)], 1100),
                         [{'oque': 'comprou', 'itens': ['Armadura de Espinhos']}], 'a loja fechou logo depois da compra')

    def test_what_was_bought_out_of_sight_is_told_when_the_shop_or_the_scoreboard_shows_it(self):
        bag = seguir.Bag()
        self.visit(bag, [(900, ['Colete Espinhoso'], 5), (900, None, 3), (50, None, 2)])
        self.assertEqual(self.visit(bag, [(80, ['Colete Espinhoso', 'Capa Negatron'], 8)], 1060), [{'oque': 'comprou', 'itens': ['Capa Negatron']}])
        self.assertEqual(self.visit(bag, [(980, ['Colete Espinhoso'], 6)], 1070), [{'oque': 'vendeu', 'itens': ['Capa Negatron']}], 'não foi vista sendo comprada: não é um desfazer')
        first = seguir.Bag()
        self.assertEqual(self.visit(first, [(500, None, 1), (0, ['Botas'], 6)], t=5), [{'oque': 'comprou', 'itens': ['Botas']}], 'a primeira compra da partida')
        self.assertIsNone(first.look(2000, 700, 10, [False] * 6), 'item não reconhecido: espera')

    def test_the_number_over_the_item_is_read_wherever_it_is_and_never_made_up(self):
        read = tela.Reader.__new__(tela.Reader)
        shop = tela.pictures('icones', tela.load('icones'))
        read.items, read.stack_slot, read.stack_digits = tela.Library(shop, tela.ITEM, (1.0, 0.93)), 0, tela.digits('glifos-acumulos.json')
        read.gatherer = tela.Library([p for p in shop if p[0] == tela.GATHERS], tela.ITEM, (1.0, 0.93))
        icon = dict(shop)[tela.GATHERS].resize((62, 62))
        img = Image.new('RGB', (tela.W, tela.H), (40, 90, 60))
        self.assertIsNone(read.stacks(img))
        img.paste(icon, (round(tela.STACK_X - 2 * tela.STACK_STEP) - 31, round(tela.STACK_Y) - 31))
        x, y = read.gathering(img)
        self.assertLess(abs(x - tela.STACK_X + 2 * tela.STACK_STEP) + abs(y - tela.STACK_Y), 4)
        self.assertIsNone(read.stacks(img), 'recém-comprado: ainda sem número')

    def test_the_digits_on_the_top_are_told_only_when_they_are_there(self):
        img = Image.new('RGB', (tela.W, tela.H), (20, 40, 40))
        self.assertEqual([tela.kills(img, t, tela.digits()) for t in ('nos', 'eles')], [None, None])
        self.assertFalse(tela.boarded(img))


if __name__ == '__main__':
    unittest.main()
