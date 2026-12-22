"""Rodada 37: a exportação da caixa (tools/exportar_caixa.py).

    python -m unittest tools/test_exportar_caixa.py

As partes puras rodam sempre. A busca de privacidade e a estabilidade sobre a exportação de verdade rodam quando ela
existe (frontend/public-caixa/dados) e CAIXA_BANCO aponta a cópia do banco de onde ela saiu:

    set CAIXA_BANCO=backend/data/caixa/ornn-planner.db && python -m unittest tools/test_exportar_caixa.py
"""
import json
import os
import sqlite3
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(__file__))
import exportar_caixa as ec  # noqa: E402

RAIZ = os.path.join(os.path.dirname(__file__), '..', 'frontend', 'public-caixa')


class Estavel(unittest.TestCase):
    def test_mesmo_valor_mesmos_bytes(self):
        a = ec.texto_json({'b': 1.234567, 'a': [2.0, {'z': 1, 'y': 0.1 + 0.2}]})
        b = ec.texto_json({'a': [2, {'y': 0.3, 'z': 1}], 'b': 1.23})
        self.assertEqual(a, b)
        self.assertEqual(a, '{"a":[2,{"y":0.3,"z":1}],"b":1.23}'.encode('utf-8'))

    def test_so_reescreve_o_que_mudou_e_apaga_o_que_saiu(self):
        with tempfile.TemporaryDirectory() as d:
            s = ec.Saida(d)
            s.json('dados/x.json', {'a': 1})
            s.json('dados/y.json', {'b': 2})
            self.assertEqual(s.escritos, 2)
            antes = os.path.getmtime(os.path.join(d, 'dados', 'x.json'))
            s2 = ec.Saida(d)
            s2.json('dados/x.json', {'a': 1})
            self.assertEqual((s2.escritos, s2.iguais), (0, 1))
            self.assertEqual(os.path.getmtime(os.path.join(d, 'dados', 'x.json')), antes)
            self.assertEqual(s2.limpar(), 1)   # y.json was not generated this time
            self.assertFalse(os.path.exists(os.path.join(d, 'dados', 'y.json')))


class Guia(unittest.TestCase):
    def saida(self, sid, nome, itens):
        return {'id': sid, 'nome': nome, 'itens': itens}

    def test_uma_saida_e_um_tronco(self):
        g = ec.guia_do_trilho([self.saida('a', 'Tanque', [1, 2])])
        self.assertEqual([n.get('itemId') for n in g], [1, 2, None])
        self.assertEqual(g[-1]['decision'], 'saida')

    def test_varias_saidas_sao_uma_escolha(self):
        g = ec.guia_do_trilho([self.saida('a', 'Tanque', [1]), self.saida('b', 'Lutador', [2]), self.saida('c', 'Mago', [3])])
        self.assertEqual(len(g), 1)
        self.assertEqual(g[0]['cond']['type'], 'escolha')
        self.assertEqual(g[0]['cond']['label'], 'Tanque')
        self.assertEqual(g[0]['otherwise'][0]['cond']['label'], 'Lutador')
        self.assertEqual(g[0]['otherwise'][0]['otherwise'][-1]['exit'], 'c')
        ids = []

        def walk(nodes):
            for n in nodes:
                ids.append(n['id'])
                walk(n.get('then', []))
                walk(n.get('otherwise', []))
        walk(g)
        self.assertEqual(len(ids), len(set(ids)))

    def test_pagina_de_runas(self):
        cat = {'keystones': [{'name': 'Suserano do Gelo'}],
               'runes': [{'name': 'A', 'tree': 'Determinação'}, {'name': 'B', 'tree': 'Determinação'},
                         {'name': 'C', 'tree': 'Determinação'}, {'name': 'D', 'tree': 'Feitiçaria'}]}
        p = ec.pagina_de(('Suserano do Gelo', 'A', 'B', 'C', 'D'), cat)
        self.assertEqual((p['primary'], p['secondary'], p['keystone']), ('Determinação', 'Feitiçaria', 'Suserano do Gelo'))
        self.assertIsNone(ec.pagina_de(('Suserano do Gelo', 'X', 'B', 'C', 'D'), cat))


def nomes_privados(banco):
    """Tudo o que o banco sabe de pessoas e do que é privado: contas, pastas de captura, datas das partidas, anotações,
    builds e pastas privadas, guias não públicas; e os links da configuração do coletor (fora do projeto)."""
    con = sqlite3.connect(f'file:{banco}?mode=ro', uri=True)
    out = set()
    q = lambda s: [r[0] for r in con.execute(s) if r[0]]   # noqa: E731
    try:
        out.update(q('select conta from elo_conta'))
        out.update(q('select conta from partida_importada'))
        out.update(q('select pasta from partida_importada'))
        out.update(q('select data_hora from partida_importada'))
        out.update(q('select name from folder where coalesce(publico, 0) = 0'))
        out.update(q('select b.name from build b left join folder f on f.id = b.folder_id where coalesce(f.publico, 0) = 0'))
        out.update(q('select name from build_guide where coalesce(publico, 0) = 0'))

        def textos(o):
            if isinstance(o, dict):
                for k, v in o.items():
                    yield from textos(v)
            elif isinstance(o, list):
                for v in o:
                    yield from textos(v)
            elif isinstance(o, str):
                yield o
        for (dados,) in con.execute('select dados from partida_anotacao'):
            try:
                out.update(t for t in textos(json.loads(dados or '{}')) if len(t) >= 6 and ' ' in t)
            except ValueError:
                pass
    finally:
        con.close()
    cfg = os.path.join(os.environ.get('APPDATA') or os.path.expanduser('~/.config'), 'wrbm-coletor', 'config.yml')
    if os.path.exists(cfg):
        for linha in open(cfg, encoding='utf-8'):
            if 'http' in linha:
                out.add(linha.split('http', 1)[1].strip().strip('"\''))
    # a name too short or too common (an item, a champion, a word) identifies nothing and would match anywhere
    return {n for n in out if isinstance(n, str) and len(n) >= 5 and n.lower() not in ('principal', 'smurf')}


@unittest.skipUnless(os.environ.get('CAIXA_BANCO') and os.path.isdir(os.path.join(RAIZ, 'dados')),
                     'sem CAIXA_BANCO ou sem a exportação')
class Privacidade(unittest.TestCase):
    def test_nada_privado_no_que_saiu(self):
        nomes = nomes_privados(os.environ['CAIXA_BANCO'])
        cat = json.load(open(os.path.join(RAIZ, 'dados', 'catalogo.json'), encoding='utf-8'))
        ind = json.load(open(os.path.join(RAIZ, 'dados', 'indice.json'), encoding='utf-8'))
        termos = {i['nome'] for i in cat['itens']} | {c['nome'] for c in ind['campeoes']}
        for chave in ('keystones', 'runes', 'spells', 'trees'):
            termos.update(r['name'] for r in cat['runas'].get(chave, []))
        # a note that names an item, a rune or a champion, or a build named like one, says nothing of anybody (the
        # scrubber's rule: catalog names are published anyway)
        nomes = {n for n in nomes if n not in termos}
        self.assertGreater(len(nomes), 0, 'o banco deveria ter nomes privados para procurar')
        achados = []
        for dirpath, _, files in os.walk(os.path.join(RAIZ, 'dados')):
            for f in files:
                if not f.endswith('.json'):
                    continue   # the icons at the API's addresses (Rodada 38)
                texto = open(os.path.join(dirpath, f), encoding='utf-8').read()
                for n in nomes:
                    if n in texto:
                        achados.append((f, len(n)))   # never the name itself in the output
        self.assertEqual(achados, [], 'nomes privados na exportação (arquivo, tamanho do nome)')

    def test_so_contagens_das_partidas(self):
        for dirpath, _, files in os.walk(os.path.join(RAIZ, 'dados')):
            for f in files:
                if not f.endswith('.json'):
                    continue
                texto = open(os.path.join(dirpath, f), encoding='utf-8').read()
                for proibido in ('"conta"', '"partida_id"', '"data_hora"', '"jogador"', '"mine"', '"anotacao"', '"folderId": 2'):
                    self.assertNotIn(proibido, texto, f'{f}: {proibido}')


if __name__ == '__main__':
    unittest.main()
