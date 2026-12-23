"""Rodada 24, part 2: what weighs on the win, from the real matches (python tools/analise/vitoria.py treinar --db <db>).

One row per imported match with a result: the difference between the user's team and the enemy one (sums, per minute
where a total grows with the match's length) and, when the user marked the lane opponent, between the user and them.
The metrics come in two groups:
  - processo: what a player does along the match (gold and EXP at 10 min by the curves, farm, vision, crowd control,
    mitigation, team fight participation, deaths of high value, the user's own reading of the match);
  - resultado: the consequences of winning (total gold, kills, towers, damage to structures, dragons): shown as context,
    never modeled (they would "explain" the win by the win).

Two models over the process metrics: a regularized logistic regression (numpy) and shallow boosted trees (depth 2,
logistic loss): XGBoost when it is installed (the user allowed it on 2026-12-05), else the same recipe in numpy (Newton
leaves). Accuracy by leaving one match out, against always guessing the most common result. Importance by SHAP:
XGBoost's own TreeSHAP (`pred_contribs`) or, in numpy, exact Shapley values per tree (path-dependent), and for the
logistic model w * (x - mean). The sign's
stability over bootstrap resamples is the uncertainty shown. With a few dozen matches this says "seems to weigh", never
"decides".
"""
import argparse
import datetime
import itertools
import json
import math
import sqlite3
import sys

import numpy as np

try:
    import xgboost
except ImportError:   # another computer without it: the numpy trees
    xgboost = None

# (key, label, view, column, how): how = soma (team sum), media (team mean), pct (the cell's percent), por_min (sum per minute)
PROCESS = [
    ('ouro_10', 'Diferença de ouro aos 10 min', None, None, 'curva_ouro'),
    ('exp_10', 'Diferença de EXP aos 10 min', None, None, 'curva_exp'),
    ('tropas_min', 'Tropas abatidas por minuto', 'ouro', 'Abates de tropas', 'por_min'),
    ('monstros_min', 'Monstros abatidos por minuto', 'ouro', 'Abates de monstros', 'por_min'),
    ('dano_min', 'Dano a campeões por minuto', 'geral', 'Dano causado', 'por_min'),
    ('sofrido_min', 'Dano sofrido por minuto', 'geral', 'Total de dano sofrido', 'por_min'),
    ('cura_min', 'Cura e escudo por minuto', 'geral', 'Total de cura e Escudo', 'por_min'),
    ('controle', 'Duração do controle de grupo', 'equipe', 'Duração do Controle de Grupo', 'soma'),
    ('sofrido_morte', 'Dano sofrido por morte', 'dano_sofrido', 'Dano sofrido por morte', 'media'),
    ('mitigacao', 'Taxa de mitigação de dano', 'dano_sofrido', 'Taxa de mitigação de dano', 'media'),
    ('alto_valor', 'Mortes de alto valor', 'dano_sofrido', 'Mortes de alto valor', 'soma'),
    ('visao', 'Placar de visão', 'visao', 'Placar de Visão', 'soma'),
    ('sentinelas', 'Sentinelas posicionadas', 'visao', 'Sentinelas posicionadas', 'soma'),
    ('sentinelas_destr', 'Sentinelas destruídas', 'visao', 'Sentinelas destruídas', 'soma'),
    ('participacao', 'Sua participação em lutas', 'geral', 'Participação em confrontos de equipe', 'meu_pct'),
]
RESULT = [
    ('ouro_total', 'Ouro total', 'geral', 'Total de ouro', 'soma'),
    ('abates', 'Abates de campeões', 'dano_causado', 'Abates de Campeões', 'soma'),
    ('torres', 'Ouro de torres destruídas', 'ouro', 'Torres destruídas', 'soma'),
    ('estruturas', 'Dano a estruturas', 'dano_causado', 'Dano a estruturas', 'soma'),
    ('dragoes', 'Participação no controle de dragões', 'equipe', 'Participação no controle de Dragões', 'soma'),
]
# the user's own reading (Rodada 24, part 1): used when enough matches carry it
FORM = [
    ('rota_dificuldade', 'Dificuldade da fase de rotas (sua nota)'),
    ('oponente_nivel', 'Nível do oponente de rota (sua nota)'),
    ('impacto', 'Impacto nas lutas, seu time menos o outro (sua nota)'),
    ('vs_oponente_ouro', 'Seu ouro menos o do oponente de rota'),
    ('vs_oponente_dano', 'Seu dano menos o do oponente de rota'),
]
# the user's own numbers, for "where this match was out of the user's normal"
MINE = [
    ('dano_min', 'Seu dano a campeões por minuto', 'geral', 'Dano causado', True),
    ('sofrido_min', 'Seu dano sofrido por minuto', 'geral', 'Total de dano sofrido', True),
    ('ouro_min', 'Seu ouro por minuto', 'geral', 'Total de ouro', True),
    ('tropas_min', 'Suas tropas por minuto', 'ouro', 'Abates de tropas', True),
    ('participacao', 'Sua participação em lutas', 'geral', 'Participação em confrontos de equipe', False),
    ('visao', 'Seu placar de visão', 'visao', 'Placar de Visão', False),
    ('controle', 'Seu controle de grupo', 'equipe', 'Duração do Controle de Grupo', False),
    ('sofrido_morte', 'Seu dano sofrido por morte', 'dano_sofrido', 'Dano sofrido por morte', False),
]
MIN_COVERAGE = 0.7      # a metric enters the model only when this share of the matches has it
# Rodada 27, part 4: selection bias. A factor read separately in the matches ahead and behind at 10 min (the gold
# curve); a weight (standardized win - loss difference) at least STRONG in one group and below WEAK (or of the other
# sign, and smaller) in the other is most likely a consequence of how the match was already going, not a cause. Groups need MIN_GROUP wins and losses.
STRONG = 0.5
WEAK = 0.2
MIN_GROUP = 3
MIN_ITEM = 3            # matches with an item (or champion) for its W at 10 min
OUT_OF_NORMAL = 1.5     # |z| from the user's mean


# ------------------------------------------------------------------ the data

def cell(measures, view, column, pct=False):
    c = measures.get(view, {}).get(column)
    if not c:
        return None
    v = c.get('pct') if pct else c.get('valor')
    return float(v) if v is not None else None


def minutes(charts):
    """The match's length in minutes, by the gold curve (a point per minute, the last at the end)."""
    pts = (charts or {}).get('ouro', {}).get('pontos') or (charts or {}).get('exp', {}).get('pontos')
    return float(len(pts) - 1) if pts and len(pts) > 2 else None


def at_minute(charts, key, minute=10):
    pts = (charts or {}).get(key, {}).get('pontos')
    if not pts or len(pts) <= minute:
        return None
    return float(pts[minute])


def team_value(players, side, view, column, how, length):
    vals = []
    for p in players:
        if p['lado'] != side:
            continue
        pct = how in ('media_pct', 'meu_pct')
        v = cell(p['medidas'], view, column, pct=pct)
        if v is not None:
            vals.append(v)
    if len(vals) < 3:
        return None
    if how in ('media', 'media_pct'):
        return sum(vals) / len(vals)
    total = sum(vals) * 5.0 / len(vals)   # a missing cell counts as the team's mean
    if how == 'por_min':
        return total / length if length else None
    return total


def match_rows(db):
    con = sqlite3.connect('file:%s?mode=ro' % db, uri=True)
    con.row_factory = sqlite3.Row
    out = []
    for m in con.execute('SELECT * FROM partida_importada WHERE resultado IS NOT NULL ORDER BY coalesce(data_hora, coletado_em)'):
        if 'colega' in m.keys() and m['colega']:
            continue   # a colleague's match: what weighs in the user's victories is read in the user's own
        players = []
        for p in con.execute('SELECT lado, n, campeao, medidas FROM partida_importada_jogador WHERE partida_id = ? ORDER BY lado, n', (m['id'],)):
            players.append({'lado': p['lado'], 'n': p['n'], 'campeao': p['campeao'], 'medidas': json.loads(p['medidas'] or '{}')})
        form = con.execute('SELECT dados FROM partida_anotacao WHERE partida_id = ?', (m['id'],)).fetchone()
        out.append({'id': m['id'], 'data_hora': m['data_hora'], 'tipo': m['tipo'], 'patch': m['patch'], 'resultado': m['resultado'],
                    'meu': (m['meu_lado'] or 'a') + str(m['meu_indice']) if m['meu_indice'] else None, 'graficos': json.loads(m['graficos'] or '{}'),
                    'jogadores': players, 'anotacao': json.loads(form['dados']) if form else {}})
    return out


def player(match, key):
    return next((p for p in match['jogadores'] if '%s%d' % (p['lado'], p['n']) == key), None) if key else None


def features(match):
    """{key: value} of a match: the process and result metrics (ally - enemy) and the form's."""
    length = minutes(match['graficos'])
    ps = match['jogadores']
    f = {}
    for key, _, view, column, how in PROCESS + RESULT:
        if how == 'curva_ouro':
            f[key] = at_minute(match['graficos'], 'ouro')
        elif how == 'curva_exp':
            f[key] = at_minute(match['graficos'], 'exp')
        elif how == 'meu_pct':
            me = player(match, match['meu'])
            f[key] = cell(me['medidas'], view, column, pct=True) if me else None
        else:
            a, i = team_value(ps, 'a', view, column, how, length), team_value(ps, 'i', view, column, how, length)
            f[key] = a - i if a is not None and i is not None else None
    form = match['anotacao'] or {}
    f['rota_dificuldade'] = (form.get('fase_rotas') or {}).get('dificuldade')
    f['oponente_nivel'] = (form.get('oponente_rota') or {}).get('habilidade')
    impact = form.get('impacto') or {}
    if impact:
        f['impacto'] = sum(v for k, v in impact.items() if k.startswith('a') and v is not None) - sum(v for k, v in impact.items() if k.startswith('i') and v is not None)
    opp = player(match, (form.get('oponente_rota') or {}).get('jogador'))
    me = player(match, match['meu'])
    if opp and me:
        for key, column in (('vs_oponente_ouro', 'Total de ouro'), ('vs_oponente_dano', 'Dano causado')):
            a, b = cell(me['medidas'], 'geral', column), cell(opp['medidas'], 'geral', column)
            f[key] = a - b if a is not None and b is not None else None
    return f


def mine(match):
    length = minutes(match['graficos'])
    me = player(match, match['meu'])
    out = {}
    if not me:
        return out
    for key, _, view, column, per_min in MINE:
        v = cell(me['medidas'], view, column, pct=(key == 'participacao'))
        out[key] = (v / length if length else None) if per_min and v is not None else v
    return out


# ------------------------------------------------------------------ the models (numpy only)

def sigmoid(z):
    return 1.0 / (1.0 + np.exp(-np.clip(z, -30, 30)))


def logistic_fit(X, y, lam=5.0):
    """L2-regularized logistic regression by Newton's method (the intercept is not penalized)."""
    n, p = X.shape
    X1 = np.hstack([np.ones((n, 1)), X])
    w = np.zeros(p + 1)
    reg = lam * np.eye(p + 1)
    reg[0, 0] = 0.0
    for _ in range(100):
        q = sigmoid(X1 @ w)
        g = X1.T @ (q - y) + reg @ w
        H = X1.T @ (X1 * (q * (1 - q))[:, None]) + reg + 1e-9 * np.eye(p + 1)
        step = np.linalg.solve(H, g)
        w -= step
        if np.max(np.abs(step)) < 1e-8:
            break
    return w


def logistic_predict(w, X):
    return sigmoid(w[0] + X @ w[1:])


class Tree:
    """A depth-limited regression tree on gradients and hessians (XGBoost's split gain and leaf weight)."""

    def __init__(self, depth=2, min_leaf=5, lam=1.0):
        self.depth, self.min_leaf, self.lam = depth, min_leaf, lam

    def fit(self, X, g, h):
        self.root = self._grow(X, g, h, np.arange(len(g)), 0)
        return self

    def _leaf(self, g, h, idx):
        return {'leaf': True, 'value': float(-g[idx].sum() / (h[idx].sum() + self.lam)), 'cover': float(h[idx].sum())}

    def _grow(self, X, g, h, idx, d):
        if d >= self.depth or len(idx) < 2 * self.min_leaf:
            return self._leaf(g, h, idx)
        G, H = g[idx].sum(), h[idx].sum()
        parent = G * G / (H + self.lam)
        best = None
        for j in range(X.shape[1]):
            order = idx[np.argsort(X[idx, j], kind='stable')]
            xs = X[order, j]
            gl, hl = np.cumsum(g[order])[:-1], np.cumsum(h[order])[:-1]
            gain = gl * gl / (hl + self.lam) + (G - gl) ** 2 / (H - hl + self.lam) - parent
            k = np.arange(1, len(order))
            ok = (k >= self.min_leaf) & (len(order) - k >= self.min_leaf) & (xs[1:] > xs[:-1])
            if not ok.any():
                continue
            gain = np.where(ok, gain, -np.inf)
            b = int(np.argmax(gain))
            if best is None or gain[b] > best[0]:
                best = (float(gain[b]), j, float((xs[b] + xs[b + 1]) / 2))
        if best is None or best[0] <= 1e-12:
            return self._leaf(g, h, idx)
        _, j, thr = best
        left, right = idx[X[idx, j] <= thr], idx[X[idx, j] > thr]
        return {'leaf': False, 'feature': j, 'threshold': thr, 'cover': float(h[idx].sum()),
                'left': self._grow(X, g, h, left, d + 1), 'right': self._grow(X, g, h, right, d + 1)}

    def predict(self, X):
        out = np.empty(len(X))
        for r in range(len(X)):
            n = self.root
            while not n['leaf']:
                n = n['left'] if X[r, n['feature']] <= n['threshold'] else n['right']
            out[r] = n['value']
        return out

    def features(self):
        out, stack = set(), [self.root]
        while stack:
            n = stack.pop()
            if not n['leaf']:
                out.add(n['feature'])
                stack += [n['left'], n['right']]
        return sorted(out)

    def expect(self, x, known, n=None):
        """E[f(x) | the features in `known`]: unknown splits average the children by cover (path-dependent)."""
        n = n or self.root
        if n['leaf']:
            return n['value']
        if n['feature'] in known:
            return self.expect(x, known, n['left'] if x[n['feature']] <= n['threshold'] else n['right'])
        lc, rc = n['left']['cover'], n['right']['cover']
        return (lc * self.expect(x, known, n['left']) + rc * self.expect(x, known, n['right'])) / max(lc + rc, 1e-12)

    def shap(self, x, p):
        """Exact Shapley values of one row (the tree uses at most 3 features: every subset is enumerated)."""
        phi = np.zeros(p)
        fs = self.features()
        m = len(fs)
        for j in fs:
            rest = [f for f in fs if f != j]
            for size in range(len(rest) + 1):
                weight = math.factorial(size) * math.factorial(m - size - 1) / math.factorial(m)
                for s in itertools.combinations(rest, size):
                    phi[j] += weight * (self.expect(x, set(s) | {j}) - self.expect(x, set(s)))
        return phi


def boost_fit(X, y, rounds=60, rate=0.1, depth=2, min_leaf=5):
    base = float(np.clip(y.mean(), 1e-3, 1 - 1e-3))
    F = np.full(len(y), math.log(base / (1 - base)))
    trees = []
    for _ in range(rounds):
        q = sigmoid(F)
        t = Tree(depth, min_leaf).fit(X, q - y, q * (1 - q))
        F += rate * t.predict(X)
        trees.append(t)
    return {'base': math.log(base / (1 - base)), 'rate': rate, 'trees': trees}


def boost_predict(model, X):
    F = np.full(len(X), model['base'])
    for t in model['trees']:
        F += model['rate'] * t.predict(X)
    return sigmoid(F)


def boost_shap(model, X):
    out = np.zeros(X.shape)
    for r in range(len(X)):
        for t in model['trees']:
            out[r] += model['rate'] * t.shap(X[r], X.shape[1])
    return out


# shallow and slow on purpose (a few dozen matches); one thread and the exact method keep it deterministic. The native
# API: XGBoost's scikit-learn wrapper would need scikit-learn too.
XGB_PARAMS = {'objective': 'binary:logistic', 'max_depth': 2, 'eta': 0.1, 'min_child_weight': 1.0, 'lambda': 1.0,
              'tree_method': 'exact', 'nthread': 1, 'seed': 0}
XGB_ROUNDS = 60


def xgb_fit(X, y):
    return xgboost.train(XGB_PARAMS, xgboost.DMatrix(X, label=y), num_boost_round=XGB_ROUNDS)


def xgb_predict(model, X):
    return model.predict(xgboost.DMatrix(X))


def xgb_shap(model, X):
    """TreeSHAP in log-odds, one column per metric (XGBoost's last column, the bias, is left out)."""
    return model.predict(xgboost.DMatrix(X), pred_contribs=True)[:, :-1]


def trees_engine(use_xgboost=None):
    """(name, fit, predict, shap) of the boosted trees: XGBoost when installed, else the numpy recipe."""
    if (xgboost is not None) if use_xgboost is None else use_xgboost:
        return 'xgboost ' + xgboost.__version__, xgb_fit, xgb_predict, xgb_shap
    return 'numpy', boost_fit, boost_predict, boost_shap


def loo(fit, predict, X, y):
    """Leaving one match out: the predicted chance of each match by a model that never saw it."""
    out = np.empty(len(y))
    for i in range(len(y)):
        keep = np.arange(len(y)) != i
        out[i] = predict(fit(X[keep], y[keep]), X[i:i + 1])[0]
    return out


def scores(p, y):
    p = np.clip(p, 1e-6, 1 - 1e-6)
    return {'acerto': round(float(np.mean((p >= 0.5) == (y == 1))), 3),
            'logloss': round(float(-np.mean(y * np.log(p) + (1 - y) * np.log(1 - p))), 3)}


# ------------------------------------------------------------------ the report

def train(matches, bootstraps=200, seed=7, use_xgboost=None):
    labels = {k: lab for k, lab, *_ in PROCESS + RESULT}
    labels.update(dict(FORM))
    rows = [features(m) for m in matches]
    y = np.array([1.0 if m['resultado'] == 'vitoria' else 0.0 for m in matches])
    n = len(matches)
    out = {'treinado_em': datetime.datetime.now().isoformat(timespec='seconds'), 'partidas': n, 'vitorias': int(y.sum()),
           'cobertura_minima': MIN_COVERAGE, 'metricas': [], 'contexto': [], 'importancia': [], 'modelos': {}, 'fora_do_normal': {}}
    if n < 8 or y.sum() < 3 or (n - y.sum()) < 3:
        out['aviso'] = 'poucas partidas com resultado para treinar (são precisas ao menos 8, com 3 vitórias e 3 derrotas)'
        return out
    # the result group: context only (the means in wins and in losses)
    for key, label, *_ in RESULT:
        vals = [(r.get(key), yy) for r, yy in zip(rows, y) if r.get(key) is not None]
        if vals:
            w = [v for v, yy in vals if yy == 1]
            l = [v for v, yy in vals if yy == 0]
            out['contexto'].append({'chave': key, 'nome': label, 'media_vitorias': round(float(np.mean(w)), 2) if w else None,
                                    'media_derrotas': round(float(np.mean(l)), 2) if l else None, 'partidas': len(vals)})
    # the process group (and the form's), by coverage
    keys = []
    for key in [k for k, *_ in PROCESS] + [k for k, _ in FORM]:
        have = sum(1 for r in rows if r.get(key) is not None)
        cov = have / n
        out['metricas'].append({'chave': key, 'nome': labels[key], 'grupo': 'processo', 'cobertura': round(cov, 2), 'no_modelo': cov >= MIN_COVERAGE})
        if cov >= MIN_COVERAGE:
            keys.append(key)
    X = np.array([[r.get(k) if r.get(k) is not None else np.nan for k in keys] for r in rows], dtype=float)
    med = np.nanmedian(X, axis=0)
    X = np.where(np.isnan(X), med, X)
    mu, sd = X.mean(axis=0), X.std(axis=0)
    sd[sd == 0] = 1.0
    Z = (X - mu) / sd
    base = max(y.mean(), 1 - y.mean())
    out['modelos']['base'] = {'acerto': round(float(base), 3), 'descricao': 'sempre o resultado mais comum'}
    p_log = loo(lambda a, b: logistic_fit(a, b), logistic_predict, Z, y)
    engine, tree_fit, tree_predict, tree_shap = trees_engine(use_xgboost)
    p_tree = loo(tree_fit, tree_predict, Z, y)
    out['modelos']['logistica'] = scores(p_log, y)
    out['modelos']['arvores'] = {**scores(p_tree, y), 'motor': engine}
    # the full models, their SHAP and the sign's stability over resamples
    w = logistic_fit(Z, y)
    tree = tree_fit(Z, y)
    shap_tree = tree_shap(tree, Z)
    shap_log = Z * w[1:]
    rng = np.random.default_rng(seed)
    signs = np.zeros(len(keys))
    for _ in range(bootstraps):
        idx = rng.integers(0, n, n)
        if y[idx].min() == y[idx].max():
            continue
        signs += np.sign(logistic_fit(Z[idx], y[idx])[1:]) == np.sign(w[1:])
    for j, key in enumerate(keys):
        corr = float(np.corrcoef(Z[:, j], shap_tree[:, j])[0, 1]) if np.std(shap_tree[:, j]) > 0 else 0.0
        win = X[y == 1, j]
        loss = X[y == 0, j]
        out['importancia'].append({
            'chave': key, 'nome': labels[key],
            'shap_arvores': round(float(np.mean(np.abs(shap_tree[:, j]))), 4),
            'shap_logistica': round(float(np.mean(np.abs(shap_log[:, j]))), 4),
            'direcao': 'mais ajuda' if (w[1 + j] > 0) else 'mais atrapalha',
            'direcao_arvores': 'mais ajuda' if corr > 0.1 else 'mais atrapalha' if corr < -0.1 else 'misto',
            'coef': round(float(w[1 + j]), 3),
            'sinal_estavel': round(float(signs[j] / bootstraps), 2),
            'media_vitorias': round(float(win.mean()), 2) if len(win) else None,
            'media_derrotas': round(float(loss.mean()), 2) if len(loss) else None,
        })
    out['importancia'].sort(key=lambda r: -(r['shap_arvores'] + r['shap_logistica']))
    split_by_gold(out, rows, y, keys, X)
    out['vies_escolhas'] = choice_bias(matches, rows, y)
    # where each match was out of the user's normal (the user's own numbers)
    own = [mine(m) for m in matches]
    for key, label, *_ in MINE:
        vals = np.array([o.get(key) for o in own if o.get(key) is not None], dtype=float)
        if len(vals) < 8 or vals.std() == 0:
            continue
        for m, o in zip(matches, own):
            v = o.get(key)
            if v is None:
                continue
            z = (v - vals.mean()) / vals.std()
            if abs(z) >= OUT_OF_NORMAL:
                out['fora_do_normal'].setdefault(str(m['id']), []).append(
                    {'chave': key, 'nome': label, 'valor': round(float(v), 2), 'media': round(float(vals.mean()), 2), 'z': round(float(z), 2)})
    return out


def effect(v, yy):
    """Standardized difference (mean in wins - mean in losses) / pooled sd; None with too few of either."""
    w, l = v[yy == 1], v[yy == 0]
    if len(w) < MIN_GROUP or len(l) < MIN_GROUP:
        return None
    sd = np.sqrt(((len(w) - 1) * w.var(ddof=1) + (len(l) - 1) * l.var(ddof=1)) / max(1, len(w) + len(l) - 2))
    return None if sd == 0 else float((w.mean() - l.mean()) / sd)


def w10_model(rows, y):
    """The team's win probability at 10 min by its gold difference then (a one-feature logistic): (w, predict)."""
    g = np.array([r.get('ouro_10') if r.get('ouro_10') is not None else np.nan for r in rows], dtype=float)
    have = ~np.isnan(g)
    if have.sum() < 8 or y[have].min() == y[have].max():
        return None, g
    w = logistic_fit(g[have, None] / 1000.0, y[have])
    return w, g


def split_by_gold(out, rows, y, keys, X):
    """Rodada 27, part 4: each factor in the matches ahead and behind at 10 min, with the mean W at 10 there."""
    w, g = w10_model(rows, y)
    ahead = g > 0
    behind = g <= 0
    groups = {'frente': ahead & ~np.isnan(g), 'atras': behind & ~np.isnan(g)}
    w10 = logistic_predict(w, np.nan_to_num(g)[:, None] / 1000.0) if w is not None else None
    out['ouro_10'] = {'partidas_com_curva': int((~np.isnan(g)).sum()), 'coef_mil': round(float(w[1]), 3) if w is not None else None,
                      'grupos': {k: {'partidas': int(m.sum()), 'vitorias': int(y[m].sum()),
                                     'w10_medio': round(float(w10[m].mean()), 3) if w10 is not None and m.sum() else None}
                                 for k, m in groups.items()}}
    for imp in out['importancia']:
        j = keys.index(imp['chave'])
        parts = {}
        for k, m in groups.items():
            e = effect(X[m, j], y[m])
            parts[k] = {'efeito': round(e, 2) if e is not None else None, 'partidas': int(m.sum())}
        imp['por_ouro_10'] = parts
        ef = [parts['frente']['efeito'], parts['atras']['efeito']]
        if imp['chave'] == 'ouro_10' or None in ef:
            imp['leitura'] = 'pouco dado' if None in ef else 'separa os grupos'
        elif abs(ef[0]) >= STRONG and (abs(ef[1]) < WEAK or np.sign(ef[1]) != np.sign(ef[0])) and abs(ef[0]) > abs(ef[1]):
            imp['leitura'] = 'só nas que já iam bem: provável consequência'
        elif abs(ef[1]) >= STRONG and (abs(ef[0]) < WEAK or np.sign(ef[0]) != np.sign(ef[1])) and abs(ef[1]) > abs(ef[0]):
            imp['leitura'] = 'só nas que já iam mal: provável consequência'
        elif abs(ef[0]) >= WEAK and abs(ef[1]) >= WEAK and np.sign(ef[0]) == np.sign(ef[1]):
            imp['leitura'] = 'pesa nos dois grupos'
        else:
            imp['leitura'] = 'fraco ou misto'


def choice_bias(matches, rows, y):
    """Rodada 27, part 4: the thesis's bias measure on the user's matches. For each item of the user's final build (and
    each champion played), the mean W of the team at 10 min in the matches that have it against all matches: an item
    seen mostly in matches already ahead at 10 makes its raw win rate look better than it is. The purchase minute is not
    read from a real match, so W at 10 min stands for "W when chosen"."""
    w, g = w10_model(rows, y)
    if w is None:
        return {'aviso': 'menos de 8 partidas com a curva de ouro aos 10 min e as duas saídas'}
    w10 = logistic_predict(w, np.nan_to_num(g)[:, None] / 1000.0)
    have = ~np.isnan(g)
    overall = float(w10[have].mean())
    by = {'itens': {}, 'campeoes': {}}
    for i, m in enumerate(matches):
        if not have[i]:
            continue
        me = player(m, m['meu'])
        if not me:
            continue
        if me.get('campeao'):
            by['campeoes'].setdefault(me['campeao'], []).append(i)
        for it in ((me['medidas'].get('equipamento') or {}).get('itens') or []):
            if it.get('nome'):
                by['itens'].setdefault(it['nome'], []).append(i)
    out = {'w10_geral': round(overall, 3), 'vitoria_geral': round(float(y[have].mean()), 3), 'minimo': MIN_ITEM}
    for kind, d in by.items():
        lst = []
        for name, idx in d.items():
            idx = sorted(set(idx))
            if len(idx) < MIN_ITEM:
                continue
            lst.append({'nome': name, 'partidas': len(idx), 'vitoria': round(float(y[idx].mean()), 3),
                        'w10_medio': round(float(w10[idx].mean()), 3),
                        'vies': round(float(w10[idx].mean() - overall), 3),
                        'vitoria_alem_do_w10': round(float(y[idx].mean() - w10[idx].mean()), 3)})
        lst.sort(key=lambda r: -abs(r['vies']))
        out[kind] = lst
    return out


def main():
    ap = argparse.ArgumentParser(description='Rodada 24: o que pesa na vitória, das partidas reais.')
    sub = ap.add_subparsers(dest='cmd', required=True)
    t = sub.add_parser('treinar')
    t.add_argument('--db', required=True)
    t.add_argument('--tipo')
    t.add_argument('--patch')
    a = ap.parse_args()
    matches = match_rows(a.db)
    if a.tipo:
        matches = [m for m in matches if m['tipo'] == a.tipo]
    if a.patch:
        matches = [m for m in matches if m['patch'] == a.patch]
    out = train(matches)
    out['filtro'] = {'tipo': a.tipo, 'patch': a.patch}
    print(json.dumps(out, ensure_ascii=False))


if __name__ == '__main__':
    sys.exit(main())
