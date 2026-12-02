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


if __name__ == '__main__':
    unittest.main()
