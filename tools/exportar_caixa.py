"""Rodada 37: os dados da caixa (o site: o próprio app sem servidor, frontend/caixa/), tirados do app local.

Uso (o app completo rodando sobre uma CÓPIA do banco: esta exportação refaz os troncos do trilho, que o app grava):

    python tools/exportar_caixa.py --url http://localhost:8097 --banco backend/data/caixa/ornn-planner.db

O que sai em <saida> (padrão frontend/public-caixa/):
  dados/sementes.json          o que o núcleo da luta lê uma vez (catálogo de combate, mapa, níveis de jogador)
  dados/planejador.json        o que o planejador do núcleo lê (sementes, itens, forja, XP, preços, unidades), Rodada 38
  dados/cerebros.json          os cérebros da Arena do app na caixa: o automático por campeão, as IAs e os combos
  dados/draft.json             o que o draft do núcleo lê: a semente, os campeões, o meta por elo, as tabelas medidas
  dados/api/...                as respostas da API que as telas do app leem na caixa , tools/caixa_api.py

Privacidade: das partidas reais só saem contagens (quantas builds, a parte de cada item e a página de runas mais
usada); nenhuma partida, data, conta, anotação, nome de jogador, build privada ou guia privada. As guias e os grupos
saem só os marcados como públicos. tools/test_exportar_caixa.py procura no que saiu cada nome que o banco tem.

Estável: chaves em ordem, números com 2 casas, nenhuma data. Só reescreve um arquivo cujo conteúdo mudou, e apaga
o que esta exportação não gerou mais (só dentro de dados/ e de img/, que saiu com a porta de entrada antiga).
"""
import argparse
import collections
import json
import os
import sqlite3
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

from caixa_api import exportar_api

# ---------------------------------------------------------------------------------------------- writing, stable

def arredondado(o, nd=2):
    if isinstance(o, float):
        r = round(o, nd)
        return int(r) if r == int(r) and abs(r) < 1e15 else r
    if isinstance(o, dict):
        return {k: arredondado(v, nd) for k, v in o.items()}
    if isinstance(o, list):
        return [arredondado(v, nd) for v in o]
    return o


def texto_json(valor):
    """O texto de um arquivo: chaves em ordem, minificado, números com 2 casas (o mesmo valor dá os mesmos bytes)."""
    return json.dumps(arredondado(valor), ensure_ascii=False, sort_keys=True, separators=(',', ':')).encode('utf-8')


class Saida:
    """Grava só o que mudou e lembra o que foi gerado, para apagar o resto no fim."""

    def __init__(self, raiz):
        self.raiz = raiz
        self.gerados = set()
        self.escritos = 0
        self.iguais = 0

    def gravar(self, rel, dados):
        self.gerados.add(rel)
        arq = os.path.join(self.raiz, *rel.split('/'))
        if os.path.exists(arq):
            with open(arq, 'rb') as f:
                if f.read() == dados:
                    self.iguais += 1
                    return
        os.makedirs(os.path.dirname(arq), exist_ok=True)
        with open(arq, 'wb') as f:
            f.write(dados)
        self.escritos += 1

    def json(self, rel, valor):
        self.gravar(rel, texto_json(valor))

    def limpar(self, pastas=('dados', 'img')):
        """Apaga, dentro das pastas geradas, o que esta exportação não gerou (um campeão que saiu, um ícone velho)."""
        apagados = 0
        for pasta in pastas:
            base = os.path.join(self.raiz, pasta)
            for dirpath, _, files in os.walk(base):
                for f in files:
                    rel = os.path.relpath(os.path.join(dirpath, f), self.raiz).replace(os.sep, '/')
                    if rel not in self.gerados:
                        os.remove(os.path.join(dirpath, f))
                        apagados += 1
        return apagados


# ---------------------------------------------------------------------------------------------- the app

class App:
    def __init__(self, url):
        self.url = url.rstrip('/')
        self.pedidos = 0

    def pedir(self, metodo, caminho, corpo=None, bruto=False):
        dados = None if corpo is None else json.dumps(corpo).encode('utf-8')
        req = urllib.request.Request(self.url + caminho, data=dados, method=metodo,
                                     headers={'Content-Type': 'application/json'} if dados else {})
        self.pedidos += 1
        with urllib.request.urlopen(req, timeout=600) as res:
            raw = res.read()
        return raw if bruto else (json.loads(raw) if raw else None)

    def get(self, caminho):
        return self.pedir('GET', caminho)

    def post(self, caminho, corpo):
        return self.pedir('POST', caminho, corpo)

    def binario(self, caminho):
        try:
            return self.pedir('GET', caminho, bruto=True)
        except urllib.error.HTTPError:
            return None


# ---------------------------------------------------------------------------------------------- the real matches, counted

def runas_reais(banco, campeoes):
    """A página de runas e os feitiços mais usados por campeão nas partidas confirmadas (só contagens)."""
    paginas = collections.defaultdict(collections.Counter)
    feiticos = collections.defaultdict(collections.Counter)
    con = sqlite3.connect(f'file:{banco}?mode=ro', uri=True)
    try:
        for campeao, medidas in con.execute('select campeao, medidas from partida_importada_jogador where confirmado = 1'):
            eq = (json.loads(medidas or '{}') or {}).get('equipamento') or {}
            runas = tuple(r.get('nome') for r in eq.get('runas') or [] if r and r.get('nome'))
            if len(runas) == 5:
                paginas[campeao][runas] += 1
            fs = tuple(sorted(f.get('nome') for f in eq.get('feiticos') or [] if f and f.get('nome')))
            if len(fs) == 2:
                feiticos[campeao][fs] += 1
    finally:
        con.close()
    return paginas, feiticos


def pagina_de(nomes, catalogo_runas):
    """Cinco nomes lidos (a principal, três da árvore principal, uma da secundária) como a página do app."""
    arvore = {r['name']: r.get('tree') for r in catalogo_runas.get('runes', [])}
    for k in catalogo_runas.get('keystones', []):
        arvore[k['name']] = k.get('tree')
    chave, a, b, c, sec = nomes
    # a keystone has no tree of its own: the primary tree is the three runes' one
    if not arvore.get(a) or not arvore.get(sec):
        return None
    return {'primary': arvore[a], 'keystone': chave, 'primaryRunes': [a, b, c], 'secondary': arvore[sec],
            'secondaryRune': sec, 'options': {}, 'optionSteps': {}, 'conditional': {}, 'rates': {}, 'gold': {}}


# ---------------------------------------------------------------------------------------------- main

def chave_saida(campeao, arquetipo):
    return f'{campeao.lower()}-{arquetipo}'


def exportar(app, banco, saida, so=None, arena=True):
    t0 = time.time()
    por_nome = {i['name']: i for i in app.get('/api/items')}
    runas = app.get('/api/runes')
    campeoes = app.get('/api/champions')
    trilhos = {t['champion']: t for t in app.get('/api/trilho')['trilhos']}

    print('troncos do trilho...')
    app.post('/api/trilho/troncos', {'sugestao': False, 'forcar': True})
    for _ in range(600):
        h = app.get('/api/trilho/troncos/hash')
        if not h['tarefa']['running']:
            break
        time.sleep(1)
    troncos = {c['champion']: c for c in app.get('/api/trilho/troncos')['troncos']}
    paginas, feiticos = runas_reais(banco, campeoes)

    # the runes of a champion: its own most used page, else its subclass peers' (counted, never a saved build's)
    por_sub = collections.defaultdict(collections.Counter)
    sub_de = {}
    for c in campeoes:
        t = trilhos.get(c['nome'])
        sub_de[c['nome']] = t.get('subclass') if t else None
    for nome, cont in paginas.items():
        por_sub[sub_de.get(nome)].update(cont)
    por_sub_f = collections.defaultdict(collections.Counter)
    for nome, cont in feiticos.items():
        por_sub_f[sub_de.get(nome)].update(cont)

    def pagina_e_feiticos(nome):
        pag = paginas.get(nome) or por_sub.get(sub_de.get(nome))
        fs = feiticos.get(nome) or por_sub_f.get(sub_de.get(nome))
        p = pagina_de(pag.most_common(1)[0][0], runas) if pag else None
        f = list(fs.most_common(1)[0][0]) if fs else ['Flash', 'Incendiar']
        return p, f

    def build_de(nome, codigo, tronco):
        p, f = pagina_e_feiticos(nome)
        steps = [{'itemId': por_nome[i]['id'], 'includeConditional': True} for i in tronco['items'] if i in por_nome]
        return {'unitCode': codigo, 'name': f"{nome} · {tronco['archetypeName']}", 'goldPerMin': 700, 'xpPerMin': 700,
                'steps': steps, 'runePage': p, 'spells': f, 'folderId': 0, 'assumeHalfItems': True,
                'assumeSmallItems': True}

    out = Saida(saida)
    codigos = {c['nome']: c['code'] for c in campeoes}
    print('sementes do núcleo...')
    if arena:
        out.json('dados/sementes.json', json.loads(app.pedir('GET', '/api/caixa/sementes', bruto=True)))
    # Rodada 38: the planner's data, as the server wrote it (never rounded: the browser computes the app's timelines)
    out.gravar('dados/planejador.json', app.pedir('GET', '/api/caixa/planejador', bruto=True))
    # Rodada 38, step 3: the brains the box's Arena plays (the automatic one per champion, the AIs' weights, the combos)
    if arena:
        out.gravar('dados/cerebros.json', app.pedir('GET', '/api/caixa/cerebros', bruto=True))
    # Rodada 38, step 5: the draft's data (simulated tables, the public meta, the profiles: nothing of a real match)
    out.gravar('dados/draft.json', app.pedir('GET', '/api/caixa/draft', bruto=True))

    # the published trunks, as builds and guides of the app's screens (caixa_api.py)
    por_campeao = {}
    for nome in (n for n in sorted(codigos) if not so or n in so):
        codigo = codigos[nome]
        com_build = []
        for k in (troncos.get(nome) or {}).get('trunks', []):
            if not (k.get('lock') or {}).get('ok'):
                continue   # the archetype's lock: off the track, not published
            build = build_de(nome, codigo, k)
            com_build.append(({'id': chave_saida(codigo, k['archetype']), 'nome': k['archetypeName'],
                               'itens': [st['itemId'] for st in build['steps']], 'runas': build['runePage'],
                               'feiticos': build['spells']}, build))
        por_campeao[codigo] = (nome, com_build)

    exportar_api(app, out, [c for c in campeoes if not so or c['nome'] in so], por_campeao)

    apagados = 0 if so else out.limpar()
    print(f'pronto: {len(out.gerados)} arquivos, {out.escritos} escritos, {out.iguais} iguais, {apagados} apagados, '
          f'{app.pedidos} pedidos, {time.time() - t0:.0f} s')
    return out


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__.split('\n')[0])
    ap.add_argument('--url', default='http://localhost:8097', help='o app completo, rodando sobre uma cópia do banco')
    ap.add_argument('--banco', required=True, help='a mesma cópia do banco (as contagens das partidas)')
    ap.add_argument('--saida', default=os.path.join(os.path.dirname(__file__), '..', 'frontend', 'public-caixa'))
    ap.add_argument('--campeoes', help='só estes (nomes separados por vírgula; não apaga os outros)')
    ap.add_argument('--sem-arena', action='store_true', help='sem as sementes e os cérebros da Arena')
    a = ap.parse_args(argv)
    so = set(x.strip() for x in a.campeoes.split(',')) if a.campeoes else None
    exportar(App(a.url), a.banco, os.path.abspath(a.saida), so, not a.sem_arena)


if __name__ == '__main__':
    sys.exit(main())
