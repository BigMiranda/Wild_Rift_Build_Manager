"""Rodada 24, part 1: the scoreboard's result and user, and the portraits' library (python -m unittest tools/leitor/test_partida.py).

The scoreboard test draws its own screen; the library test needs a collected folder (capturas/ is not versioned) and is
skipped without one.
"""
import glob
import json
import os
import shutil
import sys
import tempfile
import unittest

import numpy as np
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import partida as P  # noqa: E402

FOLDERS = sorted(glob.glob(os.path.join(P.ROOT, 'capturas', 'coletadas', '*', '10-dados-0-geral.webp')))


def board(title, me_row):
    img = Image.new('RGB', (2756, 1268), (17, 20, 28))
    d = ImageDraw.Draw(img)
    d.rectangle((1200, 70, 1560, 110), fill=title)
    if me_row is not None:
        y = P.ROW_Y[me_row]
        d.rectangle((216, y - 60, 228, y + 60), fill=(240, 190, 60))
    return img


class ScoreboardTest(unittest.TestCase):

    def test_red_title_is_a_loss_and_the_yellow_bar_is_the_user(self):
        self.assertEqual(P.scoreboard(board((208, 100, 105), 2)), ('derrota', 'a3'))

    def test_blue_title_is_a_win(self):
        self.assertEqual(P.scoreboard(board((100, 166, 216), 0)), ('vitoria', 'a1'))

    def test_no_bar_no_user(self):
        self.assertEqual(P.scoreboard(board((100, 166, 216), None))[1], None)

    def test_the_phone_resolution_scales(self):
        img = board((208, 100, 105), 4).resize((1378, 634))
        self.assertEqual(P.scoreboard(img), ('derrota', 'a5'))


@unittest.skipUnless(FOLDERS, 'sem pastas coletadas (as prints não são versionadas)')
class LibraryTest(unittest.TestCase):

    def setUp(self):
        self.tmp = tempfile.mkdtemp()
        self.lib, self.idx = P.LIBRARY, P.INDEX
        P.LIBRARY, P.INDEX = self.tmp, os.path.join(self.tmp, 'indice.json')

    def tearDown(self):
        P.LIBRARY, P.INDEX = self.lib, self.idx
        shutil.rmtree(self.tmp, ignore_errors=True)

    def test_a_confirmed_portrait_is_suggested_back_and_a_correction_replaces_it(self):
        folder = os.path.dirname(FOLDERS[-1])
        P.teach(folder, {'a1': 'Campeão Teste'})
        view = P.screen(folder, '10-dados-0')
        got = P.suggest(P.crops(view)['a1'], P.references(), [])
        self.assertEqual(got['campeao'], 'Campeão Teste')
        self.assertEqual(got['fonte'], 'referencia')
        self.assertLess(got['distancia'], 0.05)
        P.teach(folder, {'a1': 'Outro'})
        idx = json.load(open(P.INDEX, encoding='utf-8'))
        self.assertEqual([v['campeao'] for v in idx.values()], ['Outro'])
        self.assertEqual(len(glob.glob(os.path.join(self.tmp, '*', '*.png'))), 1)


if __name__ == '__main__':
    unittest.main()
