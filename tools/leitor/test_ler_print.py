"""Rodada 23, part 3: the reader against hand-written answers (python -m unittest tools/leitor/test_ler_print.py).

The screenshots are not versioned (capturas/): without capturas/casos-leitor/ the tests are skipped.
"""
import json
import os
import sys
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import ler_print as L  # noqa: E402

FOLDER = os.path.join(L.ROOT, 'capturas', 'casos-leitor', '2026-12-01_020352')


@unittest.skipUnless(os.path.isdir(FOLDER), 'sem capturas/casos-leitor (as prints não são versionadas)')
class ReaderTest(unittest.TestCase):

    @classmethod
    def setUpClass(cls):
        cls.reader = L.Reader(json.load(open(L.GLYPHS, encoding='utf-8')))
        cls.sc = L.screens()

    def rate(self, truth_file):
        truth = json.load(open(os.path.join(HERE, 'casos', truth_file), encoding='utf-8'))
        ok = tot = 0
        wrong = []
        for i, view in enumerate(self.sc['estatisticas']['dados']['visoes']):
            if view not in truth:
                continue
            name = [f for f in os.listdir(FOLDER) if f.startswith('10-dados-%d-%s' % (i, view))][0]
            got = L.read_view(self.reader, L.load(os.path.join(FOLDER, name)), self.sc, view)
            for key, cells in truth[view].items():
                for c, text in enumerate(cells):
                    tot += 1
                    if got[key][c]['texto'] == text:
                        ok += 1
                    else:
                        wrong.append((view, key, c, text, got[key][c]['texto']))
        return ok / tot, wrong

    def test_views_it_never_saw(self):
        rate, wrong = self.rate('gabarito-teste.json')
        self.assertGreaterEqual(rate, 0.98, wrong)

    def test_the_training_views(self):
        rate, wrong = self.rate('gabarito-treino.json')
        self.assertGreaterEqual(rate, 0.97, wrong)

    def test_numbers_in_the_game_format(self):
        self.assertEqual(L.number('27.377'), 27377)
        self.assertEqual(L.number('1,1'), 1.1)
        self.assertEqual(L.number('7,5k'), 7500)
        self.assertEqual(L.separators('9.5100'), '9.5100'.replace('.', ','))
        self.assertEqual(L.separators('16.033'), '16.033')

    def test_the_gold_chart(self):
        name = [f for f in os.listdir(FOLDER) if f.startswith('40-grafico-ouro')][0]
        g = L.read_chart(self.reader, L.load(os.path.join(FOLDER, name)))
        self.assertEqual(g['escala'], 7500)
        pts = g['pontos']
        self.assertEqual(len(pts), 20)                  # the 18:24 match, a dot per minute and the end
        self.assertLess(abs(pts[0]), 200)              # even at the start
        self.assertLess(abs(pts[-1] - 7800), 300)      # +7,8k at the end (the chart's last dot)
        self.assertGreater(pts[14], 5000)              # the jump after 13:30


AXES = os.path.join(L.ROOT, 'capturas', 'casos-leitor', 'eixos')


@unittest.skipUnless(os.path.isdir(AXES), 'sem capturas/casos-leitor/eixos (as prints não são versionadas)')
class ChartAxisTest(unittest.TestCase):
    """The axis labels of 8 charts (gold and XP of 4 matches): their own font, and the scale the three labels agree on.
    The Dados tab's digits read 10,5k as 70,5k and 9,0k as 0,0k (01/12/2026)."""

    def test_every_axis_label(self):
        truth = json.load(open(os.path.join(HERE, 'casos', 'gabarito-eixos.json'), encoding='utf-8'))
        reader = L.chart_reader()
        for name, text in truth['eixos'].items():
            self.assertEqual(text, reader.text(L.load(os.path.join(AXES, name)))[0], name)

    def test_the_scale_from_three_labels(self):
        reader = L.chart_reader()

        class Fake:
            """A chart whose labels read 70,5k | 7,0k | 3,5k: the misread top is outvoted."""
            def __init__(self):
                self.k = 0

            def text(self, img):
                self.k += 1
                return ['70,5k', '7,0k', '3,5k'][self.k - 1], 0.5
        from PIL import Image
        top, _, conf = L.chart_scale(Fake(), Image.new('RGB', (2756, 1268)))
        self.assertEqual(10500, top)
        self.assertEqual(1.0, conf)
        self.assertIsNotNone(reader)


if __name__ == '__main__':
    unittest.main()
