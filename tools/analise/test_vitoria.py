"""Rodada 24, part 2: the numpy models of what weighs on the win (python -m unittest tools/analise/test_vitoria.py)."""
import os
import sys
import unittest

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import vitoria as V  # noqa: E402


def synthetic(n=60, seed=3):
    """Matches whose win depends on the gold curve at 10 min; the other metrics are noise."""
    rng = np.random.default_rng(seed)
    out = []
    for k in range(n):
        gold10 = float(rng.normal(0, 1500))
        win = rng.random() < 1 / (1 + np.exp(-gold10 / 400))
        players = []
        for side in 'ai':
            for i in range(1, 6):
                m = {'geral': {'Dano causado': {'valor': float(rng.normal(15000, 3000))},
                               'Total de dano sofrido': {'valor': float(rng.normal(20000, 3000))},
                               'Total de cura e Escudo': {'valor': float(rng.normal(5000, 1000))},
                               'Participação em confrontos de equipe': {'pct': float(rng.uniform(20, 70))},
                               'Total de ouro': {'valor': float(rng.normal(10000, 1500))}}}
                players.append({'lado': side, 'n': i, 'campeao': None, 'medidas': m})
        out.append({'id': k, 'data_hora': None, 'tipo': 'Ranqueadas', 'patch': '7.3g', 'resultado': 'vitoria' if win else 'derrota', 'meu': 'a1',
                    'graficos': {'ouro': {'pontos': [0.0] * 10 + [gold10] + [gold10] * 8}, 'exp': {'pontos': [0.0] * 19}},
                    'jogadores': players, 'anotacao': {}})
    return out


class ModelsTest(unittest.TestCase):

    def test_the_planted_metric_comes_first_and_beats_the_base(self):
        out = V.train(synthetic(), bootstraps=30)
        self.assertEqual(out['importancia'][0]['chave'], 'ouro_10')
        self.assertEqual(out['importancia'][0]['direcao'], 'mais ajuda')
        self.assertGreater(out['modelos']['logistica']['acerto'], out['modelos']['base']['acerto'])
        self.assertGreater(out['modelos']['arvores']['acerto'], out['modelos']['base']['acerto'])
        # the form's metrics carry no answer yet: out of the model
        self.assertFalse(next(m for m in out['metricas'] if m['chave'] == 'impacto')['no_modelo'])

    def test_tree_shap_adds_up_to_the_prediction(self):
        rng = np.random.default_rng(1)
        X = rng.normal(size=(40, 4))
        y = (X[:, 0] + 0.5 * X[:, 1] > 0).astype(float)
        model = V.boost_fit(X, y, rounds=20)
        phi = V.boost_shap(model, X[:5])
        expected = model['base'] + sum(model['rate'] * t.expect(X[0], set()) for t in model['trees'])
        logit = np.log(V.boost_predict(model, X[:5]) / (1 - V.boost_predict(model, X[:5])))
        np.testing.assert_allclose(expected + phi.sum(axis=1), logit, atol=1e-6)

    @unittest.skipIf(V.xgboost is None, 'xgboost is not installed')
    def test_xgboost_and_the_numpy_trees_find_the_same_metric(self):
        for use in (True, False):
            out = V.train(synthetic(), bootstraps=5, use_xgboost=use)
            self.assertEqual(out['modelos']['arvores']['motor'].split()[0], 'xgboost' if use else 'numpy')
            top = max(out['importancia'], key=lambda r: r['shap_arvores'])
            self.assertEqual(top['chave'], 'ouro_10')
            self.assertGreater(out['modelos']['arvores']['acerto'], out['modelos']['base']['acerto'])

    @unittest.skipIf(V.xgboost is None, 'xgboost is not installed')
    def test_xgboost_shap_adds_up_to_the_prediction_and_repeats(self):
        rng = np.random.default_rng(1)
        X = rng.normal(size=(40, 4))
        y = (X[:, 0] + 0.5 * X[:, 1] > 0).astype(float)
        model = V.xgb_fit(X, y)
        p = V.xgb_predict(model, X[:5])
        bias = model.predict(V.xgboost.DMatrix(X[:5]), pred_contribs=True)[:, -1]
        np.testing.assert_allclose(bias + V.xgb_shap(model, X[:5]).sum(axis=1), np.log(p / (1 - p)), atol=1e-4)
        np.testing.assert_array_equal(p, V.xgb_predict(V.xgb_fit(X, y), X[:5]))

    def test_a_factor_only_in_lost_looking_matches_reads_as_a_consequence(self):
        """Rodada 27, part 4: the allies' damage differs between wins and losses only in matches behind at 10 min."""
        ms = synthetic(n=120, seed=5)
        rng = np.random.default_rng(9)
        for m in ms:
            behind = m['graficos']['ouro']['pontos'][10] <= 0
            for p in m['jogadores']:
                if p['lado'] == 'a':
                    shift = (2500 if m['resultado'] == 'vitoria' else -2500) if behind else 0
                    p['medidas']['geral']['Dano causado']['valor'] = float(rng.normal(15000, 600)) + shift
            # an item seen only in matches ahead at 10 min
            if not behind:
                me = next(p for p in m['jogadores'] if p['lado'] == 'a' and p['n'] == 1)
                me['medidas']['equipamento'] = {'itens': [{'nome': 'Item da frente'}]}
        out = V.train(ms, bootstraps=10)
        dmg = next(x for x in out['importancia'] if x['chave'] == 'dano_min')
        self.assertIn('consequência', dmg['leitura'])
        self.assertGreater(abs(dmg['por_ouro_10']['atras']['efeito']), V.STRONG)
        g = out['ouro_10']['grupos']
        self.assertGreater(g['frente']['w10_medio'], g['atras']['w10_medio'])
        item = next(x for x in out['vies_escolhas']['itens'] if x['nome'] == 'Item da frente')
        self.assertGreater(item['vies'], 0.1)

    def test_few_matches_do_not_train(self):
        out = V.train(synthetic(n=5))
        self.assertIn('aviso', out)
        self.assertEqual(out['importancia'], [])


if __name__ == '__main__':
    unittest.main()
