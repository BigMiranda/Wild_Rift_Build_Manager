"""The numbers over the Item tab's icons against hand-checked answers (python -m unittest tools/leitor/test_acumulos.py).

The screenshots are not versioned: the gabarito's screens are copied to capturas/casos-leitor/acumulos/ (kept after the
collector deletes a match's prints); without them the reading tests are skipped.
"""
import os
import sys
import unittest

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import acumulos as A  # noqa: E402
import partida as P  # noqa: E402

CASES = os.path.join(A.ROOT, 'capturas', 'casos-leitor', 'acumulos')


class GeometryTest(unittest.TestCase):

    def test_cells_go_right_to_left_one_pitch_apart(self):
        x, y = A.slot_origin('a1', 0)
        self.assertEqual((x, y), (365, 280))
        b0, b1 = A.cell_box(x, y, 0), A.cell_box(x, y, 1)
        self.assertEqual(b0[2] - b1[2], A.PITCH)
        self.assertEqual(A.slot_origin('i5', 5), (2280 + 5 * 51, 980))

    def test_an_icon_without_white_has_no_number(self):
        a = np.zeros((1268, 2756, 3), dtype=np.float32)
        self.assertIs(A.read_slot(a, 365, 280, (np.array(['1']), np.zeros((1, 384), dtype=np.float32))), False)


class IconsOnCountedItemsTest(unittest.TestCase):

    def test_the_count_goes_to_the_counted_item_of_the_same_name(self):
        gear = {'a1': {'itens': [{'nome': 'Coração de Aço', 'acumulos': 973}, {'nome': 'Desespero Eterno'}]}}
        stats = {'a1': {'itens': [{'nome': 'Desespero Eterno', 'numeros': [3028]},
                                  {'nome': 'Coração de Aço', 'numeros': [2719]}]}}
        out = P.with_icons(stats, gear)
        self.assertEqual(out['a1']['itens'][1]['icone'], 973)
        self.assertNotIn('icone', out['a1']['itens'][0])

    def test_the_counts_do_not_force_a_new_reading_of_the_tabs(self):
        self.assertEqual(P.bare({'a1': {'itens': [{'nome': 'X', 'acumulos': 5}]}}), {'a1': {'itens': [{'nome': 'X'}]}})


@unittest.skipUnless(os.path.isdir(CASES), 'sem capturas/casos-leitor/acumulos (as prints não são versionadas)')
class ReaderTest(unittest.TestCase):

    def test_the_gabarito_is_read_right_by_models_of_the_other_matches(self):
        ok, total, wrong = A.evaluate()
        self.assertGreaterEqual(ok / total, 0.95, wrong)


if __name__ == '__main__':
    unittest.main()
