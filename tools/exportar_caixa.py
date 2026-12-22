"""Rodada 37: os dados da caixa (o site novo, frontend/src/caixa/), tirados do app local.

Uso (o app completo rodando sobre uma CÓPIA do banco: esta exportação refaz os troncos do trilho, que o app grava):

    python tools/exportar_caixa.py --url http://localhost:8097 --banco backend/data/caixa/ornn-planner.db

O que sai em <saida> (padrão frontend/public-caixa/):
  dados/indice.json            o patch, os arquétipos, a lista de campeões (retrato, classe, rotas, quantas builds) e
                               os cartões de inimigo (o típico de cada classe, com os status e a entrada da Arena)
  dados/catalogo.json          itens, runas e feitiços (nomes, custos, componentes, ícones)
  dados/campeoes/<cod>.json    um por campeão, lido quando o visitante abre o campeão: a ficha (status e
                               habilidades), o trilho (só contagens), a guia e as saídas (a build, a linha do tempo de
                               compras, os status minuto a minuto e a entrada da Arena aos 15 min, com a IA escolhida)
  dados/sementes.json          o que o núcleo da luta lê uma vez (catálogo de combate, mapa, níveis de jogador)
  dados/planejador.json        o que o planejador do núcleo lê (sementes, itens, forja, XP, preços, unidades), Rodada 38
  dados/cerebros.json          os cérebros da Arena do app na caixa: o automático por campeão, as IAs e os combos
  dados/draft.json             o que o draft do núcleo lê: a semente, os campeões, o meta por elo, as tabelas medidas
  dados/api/...                as respostas da API que as telas do app leem na caixa (app.html), tools/caixa_api.py
  img/                         retratos, ícones de itens, runas e feitiços

Privacidade: das partidas reais só saem contagens (quantas builds, a parte de cada item e a página de runas mais
usada); nenhuma partida, data, conta, anotação, nome de jogador, build privada ou guia privada. As guias e os grupos
saem só os marcados como públicos. tools/test_exportar_caixa.py procura no que saiu cada nome que o banco tem.

Estável: chaves em ordem, números com 2 casas, nenhuma data. Só reescreve um arquivo cujo conteúdo mudou, e apaga
o que esta exportação não gerou mais (só dentro de dados/ e img/).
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

from caixa_api import exportar_api, id_da_build_do_site

try:  # Pillow: the portraits go as small WebP (the first page shows all of them); without it, the PNG as it is
    from PIL import Image
except ImportError:
    Image = None

FORMATO = 1
MINUTO_ARENA = 15
# the stats the box reads from a series point (its screens and the enemy cards)
STATUS = ['Max Health', 'Armor', 'Magic Resistance', 'Attack Damage', 'Ability Power', 'Ability Haste', 'Health Regen',
          'Max Mana', 'Move Speed', '% Attack Speed', '% Critical Rate', 'Armor Penetration', '% Armor Penetration',
          'Magic Penetration', '% Magic Penetration', '% Lifesteal', '% Omnivamp', '% Physical Vamp', 'Shield',
          'Physical Shield', 'Magic Shield', 'Heal', 'Tenacity', '% Damage Reduction', '% Physical Damage Reduction',
          '% Magic Damage Reduction', 'Attack Range']
# the enemy cards (the proposal's five, besides "mine"): a class and the line that describes it
CARTOES = [
    ('tanque', 'Tanque', 'Muita vida e resistência; segura a luta, causa pouco dano.'),
    ('lutador', 'Lutador', 'Dano físico perto, aguenta bem; troca de golpes longa.'),
    ('atirador', 'Atirador', 'Ataca rápido de longe e fura armadura; frágil.'),
    ('mago', 'Mago', 'Dano mágico de habilidades, de longe; frágil.'),
]
CLASSE_DO_CARTAO = {'tanque': 'Tanque', 'lutador': 'Lutador', 'atirador': 'Atirador', 'mago': 'Mago'}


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


# ---------------------------------------------------------------------------------------------- one exit

BASE = ['Max Health', 'Armor', 'Magic Resistance', 'Attack Damage', 'Ability Power', 'Max Mana']


def ponto(p):
    """Um ponto da série: o minuto, o nível, os status totais e os de base (as habilidades leem o adicional)."""
    t = p.get('total') or {}
    b = p.get('base') or {}
    return {'m': p.get('minute'), 'nv': p.get('level'), 's': {k: t[k] for k in STATUS if t.get(k)},
            'b': {k: b[k] for k in BASE if b.get(k)}}


def tipo_de_dano(perfil):
    f, m = perfil.get('physical', 0) or 0, perfil.get('magic', 0) or 0
    return 'fisico' if f >= 0.65 else 'magico' if m >= 0.65 else 'misto'



def linha_do_tempo(calc):
    """As compras (o que e em que minuto) e os status minuto a minuto, sem o resto do cálculo."""
    compras = [{'id': s['itemId'], 'min': s.get('minute'), 'nv': s.get('level'), 'ouro': s.get('cumulativeGold'),
                'comp': bool(s.get('implied'))} for s in calc.get('steps', []) if not s.get('ignored')]
    return {'compras': compras, 'serie': [ponto(p) for p in calc.get('series', [])], 'avisos': calc.get('warnings') or []}


def slot(build, time_, x):
    return {'team': time_, 'build': build, 'minute': MINUTO_ARENA, 'x': x, 'brain': 'auto'}


def entrada_arena(app, build, contra, time_):
    """O lutador desta build aos 15 min, pronto para o núcleo (o cérebro que o app escolheria, os pesos da IA dentro)."""
    meu = slot(build, time_, 400.0 if time_ == 0 else 1100.0)
    outro = slot(contra, 1 - time_, 1100.0 if time_ == 0 else 400.0)
    fighters = [meu, outro] if time_ == 0 else [outro, meu]
    try:
        entradas = app.post('/api/caixa/entradas', {'fighters': fighters, 'duration': 30})
    except urllib.error.HTTPError as e:
        print(f'    arena: {e.code}')
        return None
    return entradas[0] if time_ == 0 else entradas[1]


# ---------------------------------------------------------------------------------------------- the guide

def guia_do_trilho(saidas):
    """A guia de um campeão sem guia publicada: o tronco de cada arquétipo, como os caminhos de uma escolha "Que
    build?" (a guia de reserva da Rodada 34: sem ramos medidos). Cada caminho: as compras e a saída."""
    def caminho(s):
        passos = [{'id': f"{s['id']}-{i}", 'kind': 'decisao', 'decision': 'item', 'itemId': it}
                  for i, it in enumerate(s['itens'])]
        passos.append({'id': f"{s['id']}-fim", 'kind': 'decisao', 'decision': 'saida', 'exit': s['id']})
        return passos
    if not saidas:
        return []
    if len(saidas) == 1:
        return caminho(saidas[0])
    # a chain of conditions of one subject: the last exit is the "otherwise" way
    fim = caminho(saidas[-1])
    for s in reversed(saidas[:-1]):
        fim = [{'id': f"{s['id']}-se", 'kind': 'condicao',
                'cond': {'type': 'escolha', 'value': s['id'], 'label': s['nome'], 'senao': saidas[-1]['nome']},
                'then': caminho(s), 'otherwise': fim}]
    return fim


# ---------------------------------------------------------------------------------------------- main

def chave_saida(campeao, arquetipo):
    return f'{campeao.lower()}-{arquetipo}'


def exportar(app, banco, saida, so=None, arena=True):
    t0 = time.time()
    meta = app.get('/api/meta')
    patch = (meta.get('base') or {}).get('patch')
    itens = app.get('/api/items')
    por_nome = {i['name']: i for i in itens}
    runas = app.get('/api/runes')
    campeoes = app.get('/api/champions')
    perfis = {p['code']: p for p in app.get('/api/champions/profiles')}
    unidades = {u['code']: u for u in meta.get('units', [])}
    trilho = app.get('/api/trilho')
    trilhos = {t['champion']: t for t in trilho['trilhos']}
    nomes_arq = trilho['arquetipos']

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
        return p, f, (sum(pag.values()) if pag else 0)

    def build_de(nome, codigo, tronco):
        p, f, _ = pagina_e_feiticos(nome)
        steps = [{'itemId': por_nome[i]['id'], 'includeConditional': True} for i in tronco['items'] if i in por_nome]
        return {'unitCode': codigo, 'name': f"{nome} · {tronco['archetypeName']}", 'goldPerMin': 700, 'xpPerMin': 700,
                'steps': steps, 'runePage': p, 'spells': f, 'folderId': 0, 'assumeHalfItems': True,
                'assumeSmallItems': True}

    out = Saida(saida)
    codigos = {c['nome']: c['code'] for c in campeoes}
    print('sementes do núcleo e cartões de inimigo...')
    sementes = json.loads(app.pedir('GET', '/api/caixa/sementes', bruto=True)) if arena else None
    if sementes:
        out.json('dados/sementes.json', sementes)
    # Rodada 38: the planner's data, as the server wrote it (never rounded: the browser computes the app's timelines)
    out.gravar('dados/planejador.json', app.pedir('GET', '/api/caixa/planejador', bruto=True))
    # Rodada 38, step 3: the brains the box's Arena plays (the automatic one per champion, the AIs' weights, the combos)
    if arena:
        out.gravar('dados/cerebros.json', app.pedir('GET', '/api/caixa/cerebros', bruto=True))
    # Rodada 38, step 5: the draft's data (simulated tables, the public meta, the profiles: nothing of a real match)
    out.gravar('dados/draft.json', app.pedir('GET', '/api/caixa/draft', bruto=True))

    # the enemy cards: the most played champion of the class whose trunk passes the lock
    reais = collections.Counter({n: t.get('builds', 0) for n, t in trilhos.items() if t.get('origin') == 'reais'})
    cartoes = []
    neutro = None
    for chave, titulo, linha in CARTOES:
        cls = CLASSE_DO_CARTAO[chave]
        nomes = [n for n, _ in reais.most_common() if trilhos[n].get('cls') == cls]
        for n in nomes:
            tr = troncos.get(n)
            ok = [k for k in (tr or {}).get('trunks', []) if (k.get('lock') or {}).get('ok')]
            if ok:
                b = build_de(n, codigos[n], ok[0])
                cartoes.append({'chave': chave, 'titulo': titulo, 'linha': linha, 'campeao': n, 'codigo': codigos[n],
                                'arquetipo': ok[0]['archetype'], 'build': b})
                break
    for c in cartoes:
        calc = app.post('/api/calculate', c['build'])
        c['linha_tempo'] = linha_do_tempo(calc)
        c['itens'] = [s['itemId'] for s in c['build']['steps']]
        perfil = perfis.get(c['codigo']) or {}
        c['dano'] = {'fisico': perfil.get('physical', 0), 'magico': perfil.get('magic', 0),
                     'verdadeiro': perfil.get('trueDamage', 0)}
    neutro = next((c['build'] for c in cartoes if c['chave'] == 'lutador'), None)
    if arena and neutro:
        for c in cartoes:
            c['arena'] = entrada_arena(app, c['build'], neutro, 1)
    for c in cartoes:
        del c['build']

    # every champion
    lista = []
    por_campeao = {}   # Rodada 38: the published trunks as builds and guides of the app's screens (caixa_api.py)
    nomes_todos = sorted(codigos) if not so else [n for n in sorted(codigos) if n in so]
    for i, nome in enumerate(nomes_todos):
        codigo = codigos[nome]
        t1 = time.time()
        ficha = app.get(f'/api/champions/{urllib.parse.quote(codigo)}')
        tr = trilhos.get(nome) or {}
        trs = troncos.get(nome) or {}
        saidas = []
        com_build = []
        for k in trs.get('trunks', []):
            if not (k.get('lock') or {}).get('ok'):
                continue   # the archetype's lock: off the track, not published
            build = build_de(nome, codigo, k)
            calc = app.post('/api/calculate', build)
            s = {'id': chave_saida(codigo, k['archetype']), 'nome': k['archetypeName'], 'arquetipo': k['archetype'],
                 'origem': k['origin'], 'vista': tr.get('builds', 0) if k['origin'] == 'reais' else 0,
                 'do_autor': k.get('ownBuilds', 0) if k['origin'] == 'reais' else 0,
                 'itens': [st['itemId'] for st in build['steps']], 'nucleo': [por_nome[n]['id'] for n in k['core'] if n in por_nome],
                 'runas': build['runePage'], 'feiticos': build['spells'], 'linha_tempo': linha_do_tempo(calc),
                 'notas': {'ia': None, 'autor': None}}
            if arena and neutro:
                s['arena'] = entrada_arena(app, build, neutro, 0)
            saidas.append(s)
            com_build.append((s, build))
        por_campeao[codigo] = (nome, com_build)
        autor = sum((tr.get('mine') or {}).values())
        arquetipos = [{'chave': l['archetype'], 'nome': nomes_arq.get(l['archetype'], l['archetype']), 'parte': l.get('share'),
                       'itens': [{'id': por_nome[x['name']]['id'], 'parte': x['share']} for x in l.get('items', [])[:12] if x['name'] in por_nome]}
                      for l in tr.get('lanes', [])]
        perfil = perfis.get(codigo) or {}
        pagina = {
            'formato': FORMATO, 'codigo': codigo, 'nome': nome, 'titulo': ficha.get('titulo'),
            'classes': ficha.get('classes'), 'rotas': ficha.get('rotas') or perfil.get('lanes'),
            'ficha': {'status': ficha.get('status'), 'velocidade_ataque': ficha.get('velocidade_ataque'),
                      'alcance_ataque': ficha.get('alcance_ataque'), 'passiva': ficha.get('passiva'),
                      'habilidades': ficha.get('habilidades'), 'unidade': unidades.get(codigo)},
            'dano': {'fisico': perfil.get('physical', 0), 'magico': perfil.get('magic', 0), 'verdadeiro': perfil.get('trueDamage', 0)},
            'trilho': {'origem': tr.get('origin'), 'builds': tr.get('builds', 0), 'do_autor': autor, 'arquetipos': arquetipos},
            'guia': {'nodes': guia_do_trilho(saidas), 'origem': 'trilho'},
            'saidas': saidas,
        }
        out.json(f'dados/campeoes/{codigo}.json', pagina)
        lista.append({'codigo': codigo, 'nome': nome, 'classe': tr.get('cls') or (perfil.get('mainClasses') or [None])[0],
                      'subclasse': tr.get('subclass'), 'rotas': ficha.get('rotas') or perfil.get('lanes') or [],
                      'retrato': c_icon(campeoes, codigo) and f"img/campeoes/{c_icon(campeoes, codigo)}", 'saidas': [s['nome'] for s in saidas],
                      # Rodada 38: each exit's build in the app's screens (the grid opens the first one's guides)
                      'builds': [id_da_build_do_site(s['id']) for s in saidas],
                      'dano': tipo_de_dano(perfil),
                      'vista': tr.get('builds', 0) if tr.get('origin') == 'reais' else 0, 'do_autor': autor,
                      'origem': tr.get('origin')})
        print(f'  {i + 1}/{len(nomes_todos)} {nome}: {len(saidas)} saídas, {time.time() - t1:.1f} s')

    out.json('dados/indice.json', {
        'formato': FORMATO, 'patch': patch, 'arquetipos': nomes_arq, 'campeoes': lista, 'cartoes': cartoes,
        'minuto_arena': MINUTO_ARENA, 'status': meta.get('displayStats'),
    })

    print('catálogo e ícones...')
    cat_itens = []
    for it in itens:
        cat_itens.append({'id': it['id'], 'nome': it['name'], 'custo': it.get('cost'), 'abas': it.get('tabs') or [],
                          'secao': it.get('section'), 'resumo': it.get('summary'),
                          'componentes': [{'itemId': c.get('itemId'), 'quantity': c.get('quantity', 1)} for c in it.get('components') or []],
                          'status': [{'tipo': s.get('type'), 'valor': s.get('value')} for s in it.get('stats') or []],
                          'passivas': [{'nome': p.get('name'), 'texto': p.get('text')} for p in it.get('passives') or []],
                          'img': f"img/itens/{it['id']}.png"})
        raw = app.binario(f"/api/items/{it['id']}/image")
        if raw:
            out.gravar(f"img/itens/{it['id']}.png", raw)
    out.json('dados/catalogo.json', {'itens': cat_itens, 'runas': runas})
    vistos = set()
    for r in runas.get('runes', []) + runas.get('keystones', []) + runas.get('trees', []):
        for chave in ('icon', 'iconGrey'):
            ic = r.get(chave)
            if ic and ic not in vistos:
                vistos.add(ic)
                raw = app.binario(f'/api/runes/icons/{urllib.parse.quote(ic)}')
                if raw:
                    out.gravar(f'img/runas/{ic}', raw)
    for s in runas.get('spells', []):
        if s.get('icon'):
            raw = app.binario(f"/api/spells/icons/{urllib.parse.quote(s['icon'])}")
            if raw:
                out.gravar(f"img/feiticos/{s['icon']}", raw)
    for c in campeoes:
        if c.get('icon') and (not so or c['nome'] in so):
            raw = app.binario(f"/api/champions/icons/{urllib.parse.quote(c['icon'])}")
            if raw:
                out.gravar(f"img/campeoes/{nome_retrato(c['icon'])}", retrato(raw))

    exportar_api(app, out, [c for c in campeoes if not so or c['nome'] in so], por_campeao)

    apagados = 0 if so else out.limpar()
    print(f'pronto: {len(out.gerados)} arquivos, {out.escritos} escritos, {out.iguais} iguais, {apagados} apagados, '
          f'{app.pedidos} pedidos, {time.time() - t0:.0f} s')
    return out


def c_icon(campeoes, codigo):
    """O arquivo do retrato, ou None quando o catálogo não tem um (a caixa mostra um círculo vazio)."""
    icone = next((c.get('icon') for c in campeoes if c['code'] == codigo), None)
    return icone and nome_retrato(icone)


RETRATO = 96   # px: the grid draws them at 56 to 64


def nome_retrato(icone):
    return os.path.splitext(icone)[0] + '.webp' if Image else icone


def retrato(raw):
    """O retrato em WebP de 96 px (bytes iguais para a mesma entrada: a saída fica estável)."""
    if not Image:
        return raw
    import io
    im = Image.open(io.BytesIO(raw)).convert('RGBA')
    im = im.resize((RETRATO, RETRATO), Image.LANCZOS)
    out = io.BytesIO()
    im.save(out, 'WEBP', quality=82, method=6)
    return out.getvalue()


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__.split('\n')[0])
    ap.add_argument('--url', default='http://localhost:8097', help='o app completo, rodando sobre uma cópia do banco')
    ap.add_argument('--banco', required=True, help='a mesma cópia do banco (as contagens das partidas)')
    ap.add_argument('--saida', default=os.path.join(os.path.dirname(__file__), '..', 'frontend', 'public-caixa'))
    ap.add_argument('--campeoes', help='só estes (nomes separados por vírgula; não apaga os outros)')
    ap.add_argument('--sem-arena', action='store_true', help='sem as entradas da Arena')
    a = ap.parse_args(argv)
    so = set(x.strip() for x in a.campeoes.split(',')) if a.campeoes else None
    exportar(App(a.url), a.banco, os.path.abspath(a.saida), so, not a.sem_arena)


if __name__ == '__main__':
    sys.exit(main())
