"""Rodada 38, parte 2: as respostas da API que as telas do app leem na caixa (frontend/caixa/app.html).

Cada GET que as telas fazem vira um arquivo em <saida>/dados/, com o nome que o site estático já usa
(`site_estatico.arquivo_estatico` = frontend/src/staticPath.js): /api/meta -> dados/api/meta.json. O adaptador
frontend/src/caixaApi.js lê esses arquivos; o que é cálculo roda no motor (o núcleo em WebAssembly).

O que sai:
  - os catálogos inteiros, como o app manda (meta, itens, runas, campeões, perfis, arquétipos...), sem arredondar:
    as telas fazem contas com eles;
  - as pastas e builds marcadas como públicas e uma pasta "Builds do site" com os troncos de cada campeão;
  - as guias marcadas como públicas e, por campeão, uma "Guia do trilho" por arquétipo publicado;
  - os grupos de campeões das guias (a exportação pública também leva todos) e cada campeão como uma guia o lê numa
    partida (/api/caixa/inimigos: classe, subclasses, dano, mecânicas e o perfil de ameaça), para o "Ler numa partida";
  - os ícones nos endereços da API (os mesmos nomes do site estático).

Nada de datas: o mesmo banco dá os mesmos bytes. Ids das coisas do site: estáveis pelo nome (crc32), nunca repetidos.
"""
import json
import os
import sys
import urllib.parse
import zlib

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from site_estatico import arquivo_estatico  # noqa: E402

PASTA_SITE = 900000
NOME_PASTA_SITE = 'Builds do site'
BASE_BUILD = 1000000
BASE_GUIA = 2000000
DATAS = ('createdAt', 'updatedAt')

# what the screens ask once, whatever the build (frontend: App.jsx, buildContext.jsx, the Build tab's panels)
GLOBAIS = ['/api/meta', '/api/items', '/api/runes', '/api/champions', '/api/champions/profiles', '/api/archetypes',
           '/api/arena/brain-defaults', '/api/arena/rift-rules', '/api/etiquetas-perfil', '/api/perfis-ameaca/seed',
           '/api/stat-prices', '/api/caixa/inimigos']


def texto(valor):
    """Chaves em ordem, sem espaços, números como vieram (nada arredondado)."""
    return json.dumps(valor, ensure_ascii=False, sort_keys=True, separators=(',', ':')).encode('utf-8')


def sem_datas(o):
    return {k: v for k, v in o.items() if k not in DATAS}


class Ids:
    """Ids estáveis pelo nome; um nome repetido ou uma colisão param a exportação."""

    def __init__(self):
        self.usados = {}

    def de(self, base, chave):
        i = base + zlib.crc32(chave.encode('utf-8')) % 900000
        if i in self.usados and self.usados[i] != chave:
            raise SystemExit(f'id repetido entre {self.usados[i]!r} e {chave!r}: mude a base')
        self.usados[i] = chave
        return i


class Api:
    def __init__(self, app, out):
        self.app = app
        self.out = out

    def gravar(self, url, valor):
        self.out.gravar('dados/' + arquivo_estatico(url), texto(valor))

    def copiar(self, url, opcional=False):
        try:
            valor = self.app.get(url)
        except Exception as e:  # noqa: BLE001 - an optional screen's data
            if opcional:
                print(f'    {url}: {e}')
                return None
            raise
        self.gravar(url, valor)
        return valor

    def icone(self, url):
        raw = self.app.binario(url)
        if raw:
            self.out.gravar('dados/' + arquivo_estatico(url, True), raw)


def guia_de_saida(codigo, nome, s, gid):
    """A guia de um arquétipo do trilho: as compras em ordem, a página de runas e os feitiços, e a saída no fim."""
    nodes = []
    if s.get('runas'):
        nodes.append({'id': f"{s['id']}-r", 'kind': 'decisao', 'decision': 'runas', 'runePage': s['runas']})
    if s.get('feiticos'):
        nodes.append({'id': f"{s['id']}-f", 'kind': 'decisao', 'decision': 'feiticos', 'spells': s['feiticos']})
    nodes += [{'id': f"{s['id']}-{i}", 'kind': 'decisao', 'decision': 'item', 'itemId': it} for i, it in enumerate(s['itens'])]
    nodes.append({'id': f"{s['id']}-fim", 'kind': 'decisao', 'decision': 'saida', 'exit': s['id']})
    saida = {'id': s['id'], 'nome': s['nome'], 'itens': s['itens'], 'runePage': s.get('runas'), 'feiticos': s.get('feiticos') or [],
             'regras': [], 'qualidades': {}, 'origem': 'trilho'}
    return {'id': gid, 'unitCode': codigo, 'name': f"Guia do trilho · {s['nome']}", 'nodes': nodes, 'pre_partida': [],
            'publico': True, 'saidas': [saida], 'origem': 'trilho', 'nota_ia': None, 'nota_usuario': None}


def exportar_api(app, out, campeoes, por_campeao):
    """`por_campeao`: código -> (nome, [(saída, build)]) dos troncos publicados (exportar_caixa.exportar)."""
    api = Api(app, out)
    ids = Ids()
    print('respostas da API das telas do app...')
    for url in GLOBAIS:
        api.copiar(url, opcional=True)
    api.gravar('/api/partidas-reais/acumulos/taxas', {})   # real matches never go to the site
    api.gravar('/api/public/effect', [])

    # folders and builds: the public ones and the site's
    pastas = [sem_datas(f) for f in app.get('/api/folders') if f.get('publico')]
    publicas = {f['id'] for f in pastas}
    pastas.append({'id': PASTA_SITE, 'name': NOME_PASTA_SITE, 'publico': True})
    builds = []
    for b in app.get('/api/builds'):
        if b.get('folderId') in publicas:
            full = sem_datas(app.get(f"/api/builds/{b['id']}"))
            api.gravar(f"/api/builds/{b['id']}", full)
            builds.append(sem_datas(b))
    site = 0
    for codigo in sorted(por_campeao):
        nome, saidas = por_campeao[codigo]
        for s, build in saidas:
            bid = ids.de(BASE_BUILD, s['id'])
            full = {**build, 'id': bid, 'folderId': PASTA_SITE, 'name': f"{nome} · {s['nome']}"}
            api.gravar(f'/api/builds/{bid}', full)
            builds.append(full)
            site += 1
    api.gravar('/api/folders', pastas)
    api.gravar('/api/builds', builds)

    # guides: the public ones and the track's, per champion; the groups; each champion's sheet
    api.gravar('/api/guides/grupos', app.get('/api/guides/grupos'))
    guias = 0
    for c in campeoes:
        codigo = c['code']
        q = urllib.parse.quote(codigo)
        lista = [sem_datas(g) for g in app.get(f'/api/guides?unit={q}') if g.get('publico')]
        nome, saidas = por_campeao.get(codigo, (c['nome'], []))
        lista += [guia_de_saida(codigo, nome, s, ids.de(BASE_GUIA, s['id'])) for s, _ in saidas]
        api.gravar(f'/api/guides?unit={codigo}', lista)
        guias += len(lista)
        api.copiar(f'/api/champions/{q}', opcional=True)

    print('ícones nos endereços da API...')
    for it in app.get('/api/items'):
        api.icone(f"/api/items/{it['id']}/image")
    runas = app.get('/api/runes')
    vistos = set()
    for r in runas.get('runes', []) + runas.get('keystones', []) + runas.get('trees', []):
        for chave in ('icon', 'iconGrey'):
            ic = r.get(chave)
            if ic and ic not in vistos:
                vistos.add(ic)
                api.icone(f'/api/runes/icons/{urllib.parse.quote(ic)}')
    for s in runas.get('spells', []):
        if s.get('icon'):
            api.icone(f"/api/spells/icons/{urllib.parse.quote(s['icon'])}")
    for c in campeoes:
        if c.get('icon'):
            api.icone(f"/api/champions/icons/{urllib.parse.quote(c['icon'])}")
    print(f'  {len(pastas)} pastas, {len(builds)} builds ({site} do site), {guias} guias')
