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


class LoadoutTest(unittest.TestCase):
    """The item, rune and spell reader (part 3) on screens drawn from the seed's own icons."""

    @classmethod
    def setUpClass(cls):
        cls.libs = P.icon_library()

    def paste(self, img, folder, name, box):
        ic = Image.open(os.path.join(P.SEED, folder, name)).convert('RGB').resize((box[2] - box[0], box[3] - box[1]))
        img.paste(ic, box[:2])

    def test_items_in_their_slots_and_empty_slots_left_out(self):
        manifest = json.load(open(os.path.join(P.SEED, 'icones', 'manifest.json'), encoding='utf-8'))
        names = list(manifest)[10:13]
        img = Image.new('RGB', (2756, 1268), (17, 20, 28))
        y = P.SIDE_ROWS[1]
        for k, n in enumerate(names):
            x = P.ITEM_X['i'] + P.ITEM_STEP * k
            self.paste(img, 'icones', manifest[n], (x, y - 20, x + P.ITEM_SIZE, y + 21))
        out = P.read_items(img, self.libs)
        self.assertEqual([r['nome'] for r in out['i2']], names)
        self.assertEqual(out['a1'], [])

    def test_runes_in_their_circles(self):
        manifest = json.load(open(os.path.join(P.SEED, 'runas', 'manifest.json'), encoding='utf-8'))
        names = [n for n, f in manifest.items() if 'cinza' not in f and not f.startswith('arvore')][:5]
        img = Image.new('RGB', (2756, 1268), (17, 20, 28))
        y = P.SIDE_ROWS[0]
        for x, r, n in zip(P.RUNE_X['a'], P.RUNE_R, names):
            self.paste(img, 'runas', manifest[n], (x - r, y - r, x + r, y + r))
        out = P.read_runes(img, self.libs)
        self.assertEqual([r and r['nome'] for r in out['a1']], names)

    def test_spells_on_the_scoreboard(self):
        names, _ = self.libs['feiticos']
        import yaml
        table = yaml.safe_load(open(os.path.join(P.SEED, 'feiticos_7_3g.yml'), encoding='utf-8'))
        table = table.get('feiticos', table)
        pick = names[:2]
        img = Image.new('RGB', (2756, 1268), (17, 20, 28))
        x, y = P.SPELL_X['i'], P.SPELL_Y[4]
        for yy, n in zip((y, y + P.SPELL_GAP), pick):
            self.paste(img, 'feiticos', table[n]['icone'], (x - 25, yy - 25, x + 25, yy + 25))
        out = P.read_spells(img, self.libs)
        self.assertEqual([s and s['nome'] for s in out['i5']], pick)


class GroupTest(unittest.TestCase):
    """The review screen's groups: the same face in several matches is one group, and a confirmed one names it."""

    def setUp(self):
        self.tmp = tempfile.mkdtemp()
        rng = np.random.default_rng(7)
        self.faces = [rng.integers(0, 255, (P.CROP, P.CROP, 3)).astype(np.uint8) for _ in range(2)]

    def tearDown(self):
        shutil.rmtree(self.tmp, ignore_errors=True)

    def file(self, name, face, noise):
        rng = np.random.default_rng(len(name))
        a = np.clip(self.faces[face].astype(np.int16) + rng.integers(-noise, noise + 1, self.faces[face].shape), 0, 255).astype(np.uint8)
        path = os.path.join(self.tmp, name + '.png')
        Image.fromarray(a).save(path)
        return path

    def test_the_same_face_is_one_group_named_by_a_confirmed_one(self):
        pending = [{'ref': '1/a1', 'arquivo': self.file('p1', 0, 6)}, {'ref': '2/i3', 'arquivo': self.file('p22', 1, 6)},
                   {'ref': '3/a2', 'arquivo': self.file('p333', 0, 6)}]
        confirmed = [{'campeao': 'Ornn', 'arquivo': self.file('c4444', 0, 6)}]
        out = P.group(pending, confirmed)['grupos']
        self.assertEqual([g['membros'] for g in out], [['1/a1', '3/a2'], ['2/i3']])
        self.assertEqual(out[0]['sugestao']['campeao'], 'Ornn')
        self.assertIsNone(out[1]['sugestao'])          # far from every confirmed portrait
        self.assertEqual(out[1]['opcoes'][0]['campeao'], 'Ornn')

    def test_a_json_argument_from_a_file(self):
        path = os.path.join(self.tmp, 'x.json')
        json.dump({'a1': "K'Sante"}, open(path, 'w', encoding='utf-8'))
        self.assertEqual(P.json_arg('@' + path), {'a1': "K'Sante"})
        self.assertEqual(P.json_arg('{"a1": "Ornn"}'), {'a1': 'Ornn'})
