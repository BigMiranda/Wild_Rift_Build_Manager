"""The Item and Rune tabs' numbers against hand-written answers (python -m unittest tools/leitor/test_estatisticas.py).

The screenshots are not versioned: the gabaritos' screens are copied to capturas/casos-leitor/estatisticas/ (kept
after the collector deletes a match's prints); without them the tests are skipped.
"""
import os
import sys
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import estatisticas as E  # noqa: E402

CASES = os.path.join(E.ROOT, 'capturas', 'casos-leitor', 'estatisticas')


class ValueTest(unittest.TestCase):

    def test_the_games_number_formats(self):
        self.assertEqual(E.value('2.719'), [2719])
        self.assertEqual(E.value('10%'), [10])
        self.assertEqual(E.value('0,8'), [0.8])
        self.assertEqual(E.value('8/8'), [8, 8])
        self.assertEqual(E.value('06:24'), [384])


@unittest.skipUnless(os.path.isdir(CASES), 'sem capturas/casos-leitor/estatisticas (as prints não são versionadas)')
class ReaderTest(unittest.TestCase):

    def test_the_test_screens_are_read_right(self):
        ok, total, wrong = E.evaluate(os.path.join(HERE, 'casos', 'gabarito-estatisticas-teste.json'))
        self.assertEqual(ok, total, wrong)

    def test_the_training_screens_are_almost_all_right(self):
        ok, total, wrong = E.evaluate(os.path.join(HERE, 'casos', 'gabarito-estatisticas.json'))
        self.assertGreaterEqual(ok / total, 0.97, wrong)


class AgreedTest(unittest.TestCase):
    """Two readings of a number that another line of text runs over."""

    def test_the_whole_number_wins_over_a_piece_of_it(self):
        self.assertEqual(E.agreed(1272, 272), 1272)
        self.assertEqual(E.agreed(272, 1272), 1272)
        self.assertEqual(E.agreed(327, 327), 327)

    def test_one_reading_alone_is_the_number(self):
        self.assertEqual(E.agreed(None, 5571), 5571)
        self.assertEqual(E.agreed(5571, None), 5571)
        self.assertIsNone(E.agreed(None, None))

    def test_two_different_numbers_are_none(self):
        self.assertIsNone(E.agreed(1751, 1757))


if __name__ == '__main__':
    unittest.main()
