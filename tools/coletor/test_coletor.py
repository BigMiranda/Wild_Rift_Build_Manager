"""The collector's match identity (python -m unittest tools/coletor/test_coletor.py): the index by date and time, with
the row's image only as the fallback, and the reading of the list rows' dates and types.

The screenshots are not versioned (capturas/): without capturas/casos-leitor/linhas/ the reading tests are skipped
(the index tests always run).
"""
import json
import os
import shutil
import sys
import tempfile
import unittest

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import coletor  # noqa: E402
import linha  # noqa: E402
from PIL import Image  # noqa: E402

ROWS = os.path.join(coletor.ROOT, 'capturas', 'casos-leitor', 'linhas')


class IndexTest(unittest.TestCase):

    def setUp(self):
        self.dir = tempfile.mkdtemp()

    def tearDown(self):
        shutil.rmtree(self.dir)

    def test_the_date_is_the_identity(self):
        ix = coletor.Index(self.dir)
        key = np.full((27, 230), 100, dtype=np.float32)
        ix.add('a', key, '2026-11-30T23:51', 'Ranqueadas')
        # the same match with its row lit differently (a streak of light): still known by the date
        self.assertTrue(ix.known('2026-11-30T23:51', key + 40))
        # another match whose row looks the same: new, because the date differs
        self.assertFalse(ix.known('2026-11-30T23:23', key))
        # no date read: the image decides
        self.assertTrue(ix.known(None, key + 2))
        self.assertFalse(ix.known(None, key + 40))
        self.assertEqual(['2026-11-30T23:51'], [i['data_hora'] for i in coletor.Index(self.dir).items])

    def test_a_known_match_without_type_gets_it_from_the_list(self):
        ix = coletor.Index(self.dir)
        os.makedirs(os.path.join(self.dir, 'a'))
        json.dump({'arquivos': []}, open(os.path.join(self.dir, 'a', 'manifesto.json'), 'w'))
        ix.add('a', np.zeros((27, 230), dtype=np.float32), '2026-11-30T23:51', None)
        self.assertTrue(ix.known('2026-11-30T23:51', np.zeros((27, 230)), 'Ranqueadas Lendárias'))
        self.assertEqual('Ranqueadas Lendárias', coletor.Index(self.dir).items[0]['tipo'])
        self.assertEqual('Ranqueadas Lendárias', json.load(open(os.path.join(self.dir, 'a', 'manifesto.json'), encoding='utf-8'))['tipo'])


class AccountsTest(unittest.TestCase):
    """The user's other accounts (a smurf): their links in the configuration, and the index bounds each account's list
    by its own matches."""

    def setUp(self):
        self.dir = tempfile.mkdtemp()

    def tearDown(self):
        shutil.rmtree(self.dir, ignore_errors=True)

    def test_the_accounts_come_from_the_configuration(self):
        cfg = {'link_perfil': 'https://a', 'contas': {'smurf': 'https://b', 'outra': {'link_perfil': 'https://c'}, 'vazia': ''}}
        self.assertEqual({'principal': 'https://a', 'smurf': 'https://b', 'outra': 'https://c'}, coletor.accounts(cfg))
        self.assertEqual('https://a', coletor.profile_link(cfg))
        self.assertEqual('https://b', coletor.profile_link(cfg, 'smurf'))
        with self.assertRaises(coletor.Stop):
            coletor.profile_link(cfg, 'vazia')

    def test_another_accounts_matches_do_not_bound_the_list(self):
        ix = coletor.Index(self.dir)
        ix.add('2026-12-01_100000', np.zeros(4, dtype=np.float32), '2026-11-10T20:00', 'Ranqueadas')
        ix.add('2026-12-02_100000', np.ones(4, dtype=np.float32), '2026-12-01T21:00', 'Ranqueadas', 'smurf')
        again = coletor.Index(self.dir)
        self.assertEqual(['principal', 'smurf'], [i['conta'] for i in again.items])
        # the smurf's oldest is 01/12: a screen of 20/11 is past it, but not past the main account's (10/11)
        self.assertTrue(coletor.past_oldest(again, ['2026-11-20T10:00'], 'smurf'))
        self.assertFalse(coletor.past_oldest(again, ['2026-11-20T10:00']))
        # entries from before accounts are the main one's
        again.items.append({'pasta': 'velha', 'data_hora': '2026-11-01T10:00', 'tipo': None})
        self.assertEqual(2, len(again.of_account('principal')))


class RecollectTest(unittest.TestCase):
    """coletar --recoletar: a match whose every folder was collected before the cutoff is collected again (a new
    folder; the old one stays), once; the others are skipped as always."""

    def setUp(self):
        self.dir = tempfile.mkdtemp()

    def tearDown(self):
        shutil.rmtree(self.dir)

    def folder(self, name, when=None):
        os.makedirs(os.path.join(self.dir, name))
        man = {'arquivos': []}
        if when:
            man['coletado_em'] = when
        json.dump(man, open(os.path.join(self.dir, name, 'manifesto.json'), 'w'))

    def test_only_the_old_ones_again(self):
        ix = coletor.Index(self.dir)
        key = np.zeros((27, 230), dtype=np.float32)
        old, new = '2026-11-24T21:39', '2026-11-24T21:18'
        self.folder('2026-12-02_215230', '2026-12-02T22:03:19')   # the old collector
        self.folder('2026-12-02_225410', '2026-12-02T22:58:03')   # after the fixes
        ix.add('2026-12-02_215230', key, old, 'Ranqueadas Lendárias')
        ix.add('2026-12-02_225410', key + 50, new, 'Ranqueadas Lendárias')
        cut = coletor.FIXED_AT
        self.assertEqual('de novo', coletor.decide(ix, old, key, None, True, cut))
        self.assertEqual('pula', coletor.decide(ix, new, key + 50, None, True, cut))
        self.assertEqual('novo', coletor.decide(ix, '2026-11-23T20:00', key + 90, None, True, cut))
        # without --recoletar nothing changes: known is skipped going down, and ends the new ones otherwise
        self.assertEqual('pula', coletor.decide(ix, old, key, None, True))
        self.assertEqual('fim', coletor.decide(ix, old, key, None, False))
        # collected again: the new folder joins the index and the match is not collected a third time
        self.folder('2026-12-03_100000', '2026-12-03T10:04:00')
        ix.add('2026-12-03_100000', key, old, 'Ranqueadas Lendárias')
        self.assertEqual('pula', coletor.decide(ix, old, key, None, True, cut))
        self.assertEqual(2, len(ix.entries(old, key)))

    def test_the_match_just_collected_does_not_end_the_new_ones(self):
        ix = coletor.Index(self.dir)
        key = np.zeros((27, 230), dtype=np.float32)
        before, now = '2026-11-30T23:51', '2026-12-04T02:22'
        self.folder('2026-12-01_020352', '2026-12-01T02:10:00')
        ix.add('2026-12-01_020352', key, before, 'Ranqueadas')
        self.folder('2026-12-04_182253', '2026-12-04T18:30:00')
        ix.add('2026-12-04_182253', key + 50, now, 'Ranqueadas')
        mine = {'2026-12-04_182253'}
        # back on the list: the one this run collected is skipped, the next new one is collected, the old one ends it
        self.assertEqual('pula', coletor.decide(ix, now, key + 50, None, False, None, mine))
        self.assertEqual('novo', coletor.decide(ix, '2026-12-03T21:00', key + 90, None, False, None, mine))
        self.assertEqual('fim', coletor.decide(ix, before, key, None, False, None, mine))

    def test_the_history_stops_below_the_oldest_collected(self):
        ix = coletor.Index(self.dir)
        self.assertFalse(coletor.past_oldest(ix, ['2026-11-01T10:00']))   # nothing collected yet: the whole list
        self.folder('2026-12-01_020352', '2026-12-01T02:10:00')
        ix.add('2026-12-01_020352', np.zeros((27, 230), dtype=np.float32), '2026-11-22T21:56', 'Ranqueadas')
        self.assertFalse(coletor.past_oldest(ix, ['2026-11-22T22:12', '2026-11-22T21:56', '2026-11-21T20:00']))
        self.assertTrue(coletor.past_oldest(ix, ['2026-11-22T21:30', '2026-11-21T20:00']))
        self.assertFalse(coletor.past_oldest(ix, []))   # no date read on the screen: go on

    def test_when_a_folder_was_collected(self):
        ix = coletor.Index(self.dir)
        self.folder('2026-12-01_020352')   # an old manifest without coletado_em: the folder's name
        self.assertEqual('2026-12-01T02:03', ix.collected_at({'pasta': '2026-12-01_020352'}))
        # a cutoff that is only a day: every folder of the days before it
        ix.add('2026-12-01_020352', np.zeros((27, 230), dtype=np.float32), '2026-11-30T23:51', None)
        self.assertTrue(ix.stale('2026-11-30T23:51', None, '2026-12-02'))
        self.assertFalse(ix.stale('2026-11-30T23:51', None, '2026-12-01'))


@unittest.skipUnless(os.path.isdir(ROWS), 'sem capturas/casos-leitor/linhas (as prints não são versionadas)')
class RowTest(unittest.TestCase):

    def test_dates_and_types(self):
        truth = json.load(open(os.path.join(HERE, 'casos', 'gabarito-linhas.json'), encoding='utf-8'))
        models = linha.load_models()
        types = linha.Types()
        for stem, want in truth['datas'].items():
            self.assertEqual(want, linha.read_date(Image.open(os.path.join(ROWS, stem + '.png')), models), stem)
        for stem, want in truth['tipos'].items():
            self.assertEqual(want, types.name(Image.open(os.path.join(ROWS, stem + '.png')), learn=False), stem)

    def test_a_list_screenshot(self):
        import yaml
        screens = yaml.safe_load(open(os.path.join(HERE, 'telas.yml'), encoding='utf-8'))
        img = Image.open(os.path.join(ROWS, 'l00.png')).convert('RGB')
        button = Image.open(os.path.join(coletor.REFS, 'botao.png')) if os.path.exists(os.path.join(coletor.REFS, 'botao.png')) else None
        if button is None:
            self.skipTest('sem as referências do coletor')
        got = [coletor.read_row(screens, img, y, 1, 1, linha.Types())
               for y in coletor.find_buttons(screens, img, button, 1, 1)]
        self.assertEqual([('2026-11-30T23:51', 'Ranqueadas'), ('2026-11-30T23:23', 'Ranqueadas'),
                          ('2026-11-30T22:57', 'Ranqueadas'), ('2026-11-30T22:38', 'Ranqueadas')], [g for g in got if g[0]])


    def test_only_the_champions_rows(self):
        import glob
        import yaml
        refs = linha.champion_refs('Ornn')
        shots = sorted(glob.glob(os.path.join(ROWS, 'l*.png')))
        if not refs or len(shots) < 20 or not os.path.exists(os.path.join(coletor.REFS, 'botao.png')):
            self.skipTest('sem o retrato de Ornn ou as prints da lista inteira')
        screens = yaml.safe_load(open(os.path.join(HERE, 'telas.yml'), encoding='utf-8'))
        button = Image.open(os.path.join(coletor.REFS, 'botao.png'))
        types = linha.Types()
        seen = {}
        for path in shots:
            img = Image.open(path).convert('RGB')
            for y in coletor.find_buttons(screens, img, button, 1, 1):
                date, _ = coletor.read_row(screens, img, y, 1, 1, types)
                portrait = linha.portrait_crop(screens, img, y)
                if date and portrait is not None:
                    seen.setdefault(date, linha.is_champion(portrait, refs))
        # the T23 season up to 30/11/2026: 50 matches, 21 of them with Ornn (none on 30/11: K'Sante)
        self.assertEqual(50, len(seen))
        self.assertEqual(21, sum(seen.values()))
        self.assertFalse(seen['2026-11-30T23:51'])
        self.assertTrue(seen['2026-11-22T22:39'])


class ForegroundTest(unittest.TestCase):
    """A notification takes the focus for a few seconds: wait for the game, stop only if it does not come back."""

    def phone(self, focuses):
        p = coletor.Phone.__new__(coletor.Phone)
        seq = iter(focuses)
        p.focus = lambda: next(seq)
        return p

    def setUp(self):
        self.sleep = coletor.time.sleep
        coletor.time.sleep = lambda s: None

    def tearDown(self):
        coletor.time.sleep = self.sleep

    def test_a_banner_that_goes_away(self):
        game = 'mCurrentFocus=Window{1 u0 %s/UnityPlayerActivity}' % coletor.GAME
        self.phone([None, None, game]).in_game(force=True)

    def test_another_app_that_stays(self):
        other = 'mCurrentFocus=Window{2 u0 com.whatsapp/Conversation}'
        with self.assertRaises(coletor.Stop):
            self.phone([other] * 100).in_game(force=True, grace=0)


class StaleTooltipTest(unittest.TestCase):
    """A tooltip that did not close: the next bar's tap falls on it and the screen is the same tooltip again (the first
    enemy's in "Dano sofrido", 02/12/2026). It closes it away from it and taps again."""

    def setUp(self):
        self.dir = tempfile.mkdtemp()

    def tearDown(self):
        shutil.rmtree(self.dir, ignore_errors=True)

    def screen(self, box, shade):
        img = Image.new('RGB', (2756, 1268), (17, 20, 28))
        img.paste(Image.new('RGB', (box[2] - box[0], box[3] - box[1]), shade), box[:2])
        # something that is not flat, so that two tooltips differ by content too
        img.paste(Image.new('RGB', (40, 20), (230, 190, 80)), (box[0] + 30 + shade[0] % 50, box[1] + 40))
        return img

    def test_the_stale_tooltip_is_closed_and_tapped_again(self):
        base = Image.new('RGB', (2756, 1268), (17, 20, 28))
        first = self.screen((1340, 200, 1889, 639), (60, 60, 60))
        second = self.screen((1340, 216, 1889, 798), (90, 90, 90))
        shots = iter([first, first, second])
        taps = []

        bands = []

        class FakePhone:
            sx = sy = 1.0
            ref_h = 1268
            t = {'estatisticas': {'fechar_dica': [1376, 120], 'fechar_dica_lados': {'a': [2000, 120], 'i': [900, 120]}}}

            def xy(self, p):
                return int(p[0]), int(p[1])

            def tap(self, p, wait=None):
                taps.append(tuple(p))

            def tap_shot(self, steps, rows=None):
                # the closing taps of the last tooltip go in the same adb call as the next bar's tap
                taps.extend(tuple(at) for at, _ in steps)
                bands.append(rows)
                return next(shots)

        m = coletor.Match(FakePhone(), self.dir)
        m.tooltip(base, 'i1', 'dica i1', (1838, 346), 'i')
        m.close_tip('i')
        m.tooltip(base, 'i2', 'dica i2', (1838, 504), 'i')
        m.finish()
        self.assertEqual(['i1.webp', 'i2.webp'], [f['arquivo'] for f in m.files])
        self.assertTrue(os.path.exists(os.path.join(self.dir, 'i2.webp')))   # saved beside the phone's work
        self.assertEqual((184, 840), bands[-1])   # only the rows a tooltip of the bar at y 504 can be in
        self.assertEqual(216 - 12, m.files[1]['recorte'][1])   # the second tooltip's own crop, not the first's again
        # i1, closed on the left; i2 fell on i1's tooltip; closed left, middle and right; i2 again
        self.assertEqual([(1838, 346), (900, 120), (1838, 504), (900, 120), (1376, 120), (2000, 120), (1838, 504)], taps)


if __name__ == '__main__':
    unittest.main()


ELO_CASES = os.path.join(coletor.ROOT, 'capturas', 'casos-leitor', 'elo')


@unittest.skipUnless(os.path.exists(os.path.join(ELO_CASES, 'gabarito.json')), 'sem as prints da tela da temporada')
class EloTest(unittest.TestCase):
    """The profile's season screen (tools/coletor/elo.py): both queues of both accounts, the legendary label on two
    lines in one of them; the screen check against the seasons' hall and the profile."""

    def test_both_accounts_read_as_the_screen_says(self):
        import elo
        truth = json.load(open(os.path.join(ELO_CASES, 'gabarito.json'), encoding='utf-8'))
        for name, want in truth.items():
            got = elo.read(Image.open(os.path.join(ELO_CASES, name)), learn=False)
            self.assertEqual(want['temporada'], got['temporada'], name)
            for q in elo.QUEUES:
                for k in ('elo', 'divisao', 'pontos', 'partidas', 'vitorias_pct'):
                    self.assertEqual(want[q][k], got[q][k], '%s %s %s' % (name, q, k))

    def test_only_the_season_screen_passes_the_check(self):
        import elo
        self.assertTrue(elo.is_season_screen(Image.open(os.path.join(ELO_CASES, 'principal.png'))))
        self.assertTrue(elo.is_season_screen(Image.open(os.path.join(ELO_CASES, 'smurf.png'))))
        self.assertFalse(elo.is_season_screen(Image.open(os.path.join(ELO_CASES, 'principal-hall.png'))))

    def test_the_division_is_read_from_the_glyphs(self):
        import elo
        h = 20
        mask = np.zeros((h, 60), dtype=bool)
        mask[:, 2:5] = True                 # I
        for y in range(h):                  # V: wide at the top, one column at the bottom
            half = int((h - 1 - y) * 0.45)
            mask[y, 20 - half] = mask[y, 20 + half] = True
        self.assertEqual(4, elo.roman(mask, [(2, 5, 0, h), (11, 30, 0, h)], h))
        self.assertEqual(2, elo.roman(mask, [(2, 5, 0, h), (2, 5, 0, h)], h))
