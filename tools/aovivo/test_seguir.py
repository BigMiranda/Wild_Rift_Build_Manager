"""What the live reader does with what it sees, with no phone and no picture of a player: python -m unittest tools/aovivo/test_seguir.py"""
import os
import sys
import unittest
from concurrent.futures import Future

import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import janela
import seguir
import tela
from texto import closest


def draft(phase, picks=None, shown=None, ally=None, me=2, first=None):
    team = lambda p, v: {'bans': [None] * 5, 'picks': p or [None] * 5, 'previas': v or [None] * 5, 'rotas': [None] * 5}
    return {'tela': 'draft', 'fase': phase, 'primeira': first, 'eu': me, 'nos': team(None, ally), 'eles': team(picks, shown)}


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


class TextTest(unittest.TestCase):
    def test_closest(self):
        self.assertEqual(closest('FASE DE BANlMENTO', tela.TITLES, 0.75), 'FASE DE BANIMENTO')
        self.assertIsNone(closest('LOJA', tela.TITLES, 0.75))


if __name__ == '__main__':
    unittest.main()
