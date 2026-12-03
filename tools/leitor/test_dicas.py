"""Rodada 23, part 4.c: the tooltips' reader against hand-checked answers (python -m unittest tools/leitor/test_dicas.py).

The crops are not versioned (capturas/): without capturas/casos-leitor/dicas/ the tests are skipped; the truth is
tools/leitor/casos/gabarito-dicas.json. On the 22 collected matches of 02/12/2026 every damage tooltip's rows added up
to the Dados cell they explain, except the 17 tooltips the collector saved twice and 2 whose cell also counts damage
from minions and towers.
"""
import json
import os
import shutil
import sys
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import dicas as D  # noqa: E402
import ler_print as L  # noqa: E402

CASES = os.path.join(L.ROOT, 'capturas', 'casos-leitor', 'dicas')


@unittest.skipUnless(os.path.isdir(CASES), 'sem capturas/casos-leitor/dicas (as prints não são versionadas)')
class TipsTest(unittest.TestCase):

    @classmethod
    def setUpClass(cls):
        cls.truth = json.load(open(os.path.join(HERE, 'casos', 'gabarito-dicas.json'), encoding='utf-8'))
        cls.reader = D.TipReader(L.Reader(D.load_models()))
        cls.faces = D.view_faces(L.load(os.path.join(CASES, cls.truth['retratos'])))

    def read(self, name, kind, **kw):
        return self.reader.read(L.load(os.path.join(CASES, name)), kind, **kw)

    def test_the_damage_bars(self):
        for name, want in self.truth['barras'].items():
            got = self.read(name, 'barras', faces=self.faces if 'jogadores' in want else None, side=want['lado'])
            values = [r['valor'] for r in got['linhas']]
            if 'valores' in want:
                self.assertEqual(want['valores'], values, name)
            if 'primeiro' in want:   # two touching digits ("64") split in two
                self.assertEqual(want['primeiro'], values[0], name)
            if 'jogadores' in want:
                self.assertEqual(want['jogadores'], [r['jogador'] for r in got['linhas']], name)
            if 'partes_primeira' in want:
                first = got['linhas'][0]
                for k, v in want['partes_primeira'].items():
                    self.assertAlmostEqual(v, first['partes'][k], delta=0.02, msg=name)
                self.assertEqual(first['valor'], sum(first['dano'].values()), name)

    def test_the_bars_track_their_numbers(self):
        """The biggest bar fills the track: every bar's filled part is its number over the biggest, within 2%."""
        got = self.read('2026-12-02_193446_11-dica-geral-a1-col1.webp', 'barras')
        for r in got['linhas']:
            self.assertAlmostEqual(r['esperado'], r['preenchido'], delta=0.02)

    def test_the_kills_header_is_not_a_row(self):
        for name, want in self.truth['abates'].items():
            got = self.read(name, 'abates', faces=self.faces, side='a')
            self.assertEqual(want, [r['valor'] for r in got['linhas']], name)

    def test_the_labeled_numbers(self):
        """A see-through panel over a portrait, and the wide crop of a bottom row's tooltip."""
        for name, want in self.truth['rotulos'].items():
            view, col = D.NAME.match(name.split('_', 2)[2]).group(1, 4)
            labels = D.KINDS[(view, int(col))][1]
            got = self.read(name, 'rotulos', labels=labels)
            self.assertEqual(want, list(got['valores'].values()), name)

    def test_a_tooltip_saved_twice(self):
        """The collector's tap fell on the last tooltip, which did not close: the second file is marked a repeat."""
        rep = self.truth['repetida']
        tmp = tempfile.mkdtemp()
        try:
            files = {}
            for name, box in zip(rep['arquivos'], rep['recortes']):
                own = name.split('_', 2)[2]
                shutil.copy(os.path.join(CASES, name), os.path.join(tmp, own))
                files[own] = {'arquivo': own, 'recorte': box}
            tips, warnings = D.read_tips(tmp, files, {}, self.reader, None)
            self.assertEqual('i1', tips['i2']['dano_sofrido']['Dano pré-mitigação sofrido']['repetida_de'])
            self.assertTrue(any('repetida' in w for w in warnings))
        finally:
            shutil.rmtree(tmp, ignore_errors=True)


if __name__ == '__main__':
    unittest.main()
