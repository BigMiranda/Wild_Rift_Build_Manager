"""The marks under the difference chart (eventos.py): drawn here with the reader's own shapes, and the piles checked by eye
over the collected screens when they are on this computer. `python -m unittest tools/leitor/test_eventos.py`."""
import json
import os
import sys
import unittest

import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import eventos as E  # noqa: E402

COLORS = {'nos': (88, 190, 206), 'eles': (170, 66, 66)}
STEP = 110.0                                # the curve's pixels a minute


def screen(marks, minutes=17, short=False):
    """A chart as the game draws it: the dots, the axis, and the marks [(strip, second, team, kind)], the later in front."""
    a = np.zeros((E.SIZE[1], E.SIZE[0], 3), float) + (34, 38, 56)
    per = STEP * 1.0175                      # the strips are a little wider than the plot
    at = [30 * k for k in range(2 * minutes + 1)] if short else [0] + [60 * k + 30 for k in range(minutes)]
    for s in at:
        x = int(405 + s * STEP / 60)
        a[600:606, x - 3:x + 4] = 250
    for k in range(1, 30):                   # a mark of the axis every 1:20
        x = int(round(E.AXIS + k * per * 4 / 3))
        if x < 2350:
            a[1055:1064, x - 1:x + 2] += 40
    shapes = E.load_shapes()
    for strip, s, team, kind in marks:
        y0, y1 = E.STRIPS[strip]
        x, y, h = int(round(E.AXIS + s * per / 60)), (y0 + y1) // 2, E.CELL // 2
        alpha = shapes[kind][0][..., None]
        area = (slice(y - h, y + h), slice(x - h, x + h))
        a[area] = a[area] * (1 - alpha) + alpha * np.array(COLORS[team])
    return Image.fromarray(a.clip(0, 255).astype(np.uint8))


class EventsTest(unittest.TestCase):
    def same(self, marks, got):
        for strip in ('objetivos', 'lutas'):
            seen = [(e['t'], e['lado'], e['oque'] if strip == 'objetivos' else ('grande' if e['grande'] else 'luta')) for e in got[strip]]
            want = sorted(m[1:] for m in marks if m[0] == strip)
            self.assertEqual([m[1:] for m in want], [m[1:] for m in seen])
            for w, s in zip(want, seen):
                self.assertLessEqual(abs(w[0] - s[0]), 2)

    def test_each_mark_with_its_second(self):
        marks = [('objetivos', 330, 'nos', 'torre'), ('objetivos', 420, 'eles', 'arauto'), ('objetivos', 700, 'nos', 'dragao'),
                 ('objetivos', 800, 'eles', 'barao'), ('objetivos', 980, 'nos', 'anciao'),
                 ('lutas', 60, 'eles', 'luta'), ('lutas', 200, 'nos', 'grande'), ('lutas', 600, 'nos', 'luta')]
        self.same(marks, E.read(screen(marks)))

    def test_what_is_behind_shows_through(self):
        marks = [('objetivos', 384, 'nos', 'arauto'), ('objetivos', 388, 'eles', 'dragao'),       # nearly one over the other
                 ('objetivos', 700, 'nos', 'barao'), ('objetivos', 712, 'nos', 'torre'),          # the same color
                 ('lutas', 300, 'nos', 'luta'), ('lutas', 312, 'nos', 'luta')]
        self.same(marks, E.read(screen(marks)))

    def test_a_short_match_has_a_dot_every_half_minute(self):
        marks = [('objetivos', 400, 'nos', 'dragao'), ('lutas', 100, 'eles', 'luta')]
        self.same(marks, E.read(screen(marks, minutes=14, short=True)))
        self.assertEqual([0, 30, 60, 90], E.times([0, 55, 110, 165, 220, 275, 330])[:4])
        self.assertEqual([0, 30, 90, 150], E.times([0, 55, 165, 275, 385, 495, 605])[:4])

    def test_the_last_dot_is_the_end(self):
        self.assertEqual(255, E.times([0, 55, 165, 275, 385, 467.5])[-1])

    def test_no_axis_no_time(self):
        self.assertIsNone(E.read(Image.new('RGB', E.SIZE, (30, 30, 40))))


@unittest.skipUnless(os.path.isdir(os.path.join(E.ROOT, 'capturas', 'coletadas')), 'sem capturas/coletadas (as prints não são versionadas)')
class RealPilesTest(unittest.TestCase):
    def test_the_piles_checked_by_eye(self):
        truth = json.load(open(E.TRUTH, encoding='utf-8'))['pilhas']
        done = [r for r in map(E.check, truth.items()) if r]
        self.assertEqual([], [w for r in done for w in r[0]])


if __name__ == '__main__':
    unittest.main()
