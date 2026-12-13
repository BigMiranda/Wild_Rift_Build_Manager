#!/usr/bin/env python3
"""Traz para o banco real as IAs treinadas em outro computador (Rodada 24, depois da revisão).

A campanha "Treinar IAs de todos os campeões" (Admin › Campanhas, Rodada 21) pode rodar em outro computador, sobre uma
cópia do banco. Este script copia de volta o que ela produziu, só o que o banco real ainda não tem:
  - as IAs (`arena_policy`), com novos ids; a versão é renumerada se o campeão já tiver aquela versão aqui;
  - as matrizes de validação delas (`ai_validation`), que o Automático e a tabela dos 143 leem para decidir qual IA vale
    (sem elas, uma IA de campeão nunca passa a da classe);
  - as linhas terminadas da fila da campanha (`ai_training_queue`: aceita, recusada, sem_melhora, erro), para a tela
    mostrar o resultado e o motivo de cada uma (e a próxima campanha não repetir um "sem melhora" com a mesma receita);
  - o histórico de lutas das IAs copiadas (`ai_result`).
Uma IA é a mesma nos dois bancos pelo campeão, o objetivo e a data de criação; rodar de novo não duplica nada.

Antes de gravar, guarda uma cópia do banco real ao lado dele (`antes-de-importar-ias-<data>.db`). Uma transação só: o
backend pode estar rodando (ele lê as IAs do banco a cada escolha do Automático, então passa a usá-las na hora).

Uso: python tools/importar_ias_treinadas.py --gerar-copia <arquivo>   (a cópia para levar ao outro computador; pode
       com o backend rodando)
     python tools/importar_ias_treinadas.py --copia <banco do outro computador> [--banco backend/data/ornn-planner.db]
       [--simular] [--sem-backup]
O passo a passo está em docs/treino-em-outro-computador.md.
"""
import argparse
import datetime
import json
import os
import sqlite3
import sys

TERMINAL = ('aceita', 'recusada', 'sem_melhora', 'erro')


def columns(db, table):
    return [r[1] for r in db.execute(f'PRAGMA table_info({table})')]


def rows(db, sql, args=()):
    cur = db.execute(sql, args)
    names = [d[0] for d in cur.description]
    return [dict(zip(names, r)) for r in cur.fetchall()]


def insert(db, table, row, cols):
    keep = [c for c in cols if c in row]
    db.execute(f"INSERT INTO {table} ({', '.join(keep)}) VALUES ({', '.join('?' for _ in keep)})", [row[c] for c in keep])
    return db.execute('SELECT last_insert_rowid()').fetchone()[0]


def plan(src, dst):
    """What would be copied: {'politicas': [...], 'validacoes': n, 'fila': n, 'resultados': n, 'avisos': [...], 'erro': str|None}."""
    out = {'politicas': [], 'validacoes': 0, 'fila': 0, 'resultados': 0, 'avisos': [], 'erro': None}
    vs, vd = src.execute('PRAGMA user_version').fetchone()[0], dst.execute('PRAGMA user_version').fetchone()[0]
    if vs != vd:
        out['erro'] = (f'os bancos estão em versões diferentes (cópia {vs}, real {vd}): atualize o programa nos dois '
                       f'computadores para o mesmo commit e abra o backend uma vez com cada banco antes de importar')
    return out


def run(src, dst, simulate=False):
    """Copies what the real database lacks. Returns the report (see plan)."""
    out = plan(src, dst)
    if out['erro']:
        return out
    pcols = [c for c in columns(dst, 'arena_policy') if c != 'id' and c in columns(src, 'arena_policy')]
    have = {}
    for r in rows(dst, 'SELECT id, champion, objective, created_at FROM arena_policy'):
        have[(r['champion'].lower(), r['objective'], r['created_at'])] = r['id']
    top = {}
    for r in rows(dst, 'SELECT champion, MAX(version) AS v FROM arena_policy GROUP BY lower(champion)'):
        top[r['champion'].lower()] = r['v'] or 0
    taken = {(r['champion'].lower(), r['version']) for r in rows(dst, 'SELECT champion, version FROM arena_policy')}
    # the real database's patch: its shop's (the catalog re-imports itself when the seed's patch changes)
    patch = None
    try:
        patch = dst.execute('SELECT source_patch FROM item WHERE source_patch IS NOT NULL GROUP BY source_patch '
                            'ORDER BY COUNT(*) DESC LIMIT 1').fetchone()
        patch = patch[0] if patch else None
    except sqlite3.Error:
        pass

    idmap = {}        # copy's policy id -> real id (imported or already there)
    new_ids = set()   # copy's ids of the AIs imported now
    new = []
    for r in rows(src, f"SELECT id, {', '.join(pcols)} FROM arena_policy ORDER BY created_at, id"):
        key = (r['champion'].lower(), r['objective'], r['created_at'])
        if key in have:
            idmap[r['id']] = have[key]
        else:
            new.append(r)
    with dst if not simulate else _nothing():
        for r in new:
            c = r['champion'].lower()
            if (c, r['version']) in taken:
                top[c] = max(top.get(c, 0), r['version']) + 1
                out['avisos'].append(f"{r['champion']} v{r['version']} já existe aqui: entra como v{top[c]}")
                r['version'] = top[c]
            taken.add((c, r['version']))
            top[c] = max(top.get(c, 0), r['version'])
            old = r.pop('id')
            new_ids.add(old)
            if r.get('parent_id') is not None:
                r['parent_id'] = idmap.get(r['parent_id'])
            if patch and r.get('game_patch') and r['game_patch'] != patch:
                # informative only: whether it is still valid is the imprint's rule (docs/rodada-21.md, "Depois: só o que mudou")
                out['avisos'].append(f"{r['champion']} v{r['version']} foi treinada no patch {r['game_patch']} (aqui: {patch}); "
                                     "vale se nada do que ela usa mudou (a impressão decide)")
            idmap[old] = -len(idmap) - 1 if simulate else insert(dst, 'arena_policy', r, pcols)
            out['politicas'].append({'campeao': r['champion'], 'objetivo': r['objective'], 'versao': r['version'],
                                     'aceita': bool(r.get('accepted')), 'criada_em': r['created_at']})
        # the validation matrices of the imported AIs, and the tactical rules' (policy NULL) measured there
        vcols = [c for c in columns(dst, 'ai_validation') if c != 'id']
        seen_v = {(r['policy_id'], r['champion'].lower(), r['bank'], r['created_at'])
                  for r in rows(dst, 'SELECT policy_id, champion, bank, created_at FROM ai_validation')}
        for r in rows(src, 'SELECT * FROM ai_validation ORDER BY id'):
            pid = r['policy_id']
            if pid is not None and pid not in new_ids:
                continue
            r['policy_id'] = None if pid is None else idmap[pid]
            k = (r['policy_id'], r['champion'].lower(), r['bank'], r['created_at'])
            if k in seen_v:
                continue
            seen_v.add(k)
            if not simulate:
                insert(dst, 'ai_validation', r, vcols)
            out['validacoes'] += 1

        # the campaign queue's finished rows (the screen's result and reason)
        qcols = [c for c in columns(dst, 'ai_training_queue') if c != 'id']
        seen_q = {(r['owner'].lower(), r['created_at']) for r in rows(dst, 'SELECT owner, created_at FROM ai_training_queue')}
        pos = (dst.execute('SELECT MAX(position) FROM ai_training_queue').fetchone()[0] or 0)
        for r in rows(src, f"SELECT * FROM ai_training_queue WHERE status IN ({', '.join('?' for _ in TERMINAL)}) ORDER BY position, id", TERMINAL):
            if (r['owner'].lower(), r['created_at']) in seen_q:
                continue
            if r['policy_id'] is not None:
                r['policy_id'] = idmap.get(r['policy_id'])
            if r.get('result'):
                try:
                    res = json.loads(r['result'])
                    if res.get('policyId') is not None:
                        res['policyId'] = idmap.get(res['policyId'])
                    r['result'] = json.dumps(res, ensure_ascii=False)
                except ValueError:
                    pass
            pos += 1
            r['position'] = pos
            r['campaign'] = (r.get('campaign') or '') + ' (outro computador)' if r.get('campaign') else 'outro computador'
            if not simulate:
                insert(dst, 'ai_training_queue', r, qcols)
            out['fila'] += 1

        # the fights' history of the imported AIs
        rcols = [c for c in columns(dst, 'ai_result') if c != 'id']
        for r in rows(src, 'SELECT * FROM ai_result WHERE policy_id IS NOT NULL ORDER BY id'):
            if r['policy_id'] not in new_ids:
                continue
            r['policy_id'] = idmap[r['policy_id']]
            if not simulate:
                insert(dst, 'ai_result', r, rcols)
            out['resultados'] += 1
    return out


class _nothing:
    def __enter__(self):
        return self

    def __exit__(self, *a):
        return False


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('--copia', help='o banco trazido do outro computador')
    ap.add_argument('--gerar-copia', metavar='ARQUIVO', help='grava uma cópia consistente do banco (para levar ao outro computador)')
    ap.add_argument('--banco', default='backend/data/ornn-planner.db')
    ap.add_argument('--simular', action='store_true', help='só mostra o que copiaria')
    ap.add_argument('--sem-backup', action='store_true')
    a = ap.parse_args()
    if a.gerar_copia:
        if os.path.exists(a.gerar_copia):
            print(f'{a.gerar_copia} já existe: escolha outro nome', file=sys.stderr)
            return 2
        sqlite3.connect(a.banco, timeout=30).execute('VACUUM INTO ?', (a.gerar_copia,))
        print(f'cópia gravada em {a.gerar_copia} ({os.path.getsize(a.gerar_copia) // 1024 // 1024} MB)')
        return 0
    if not a.copia:
        ap.error('diga --copia <banco do outro computador> (ou --gerar-copia <arquivo>)')
    if os.path.abspath(a.copia) == os.path.abspath(a.banco):
        print('a cópia e o banco real são o mesmo arquivo', file=sys.stderr)
        return 2
    src = sqlite3.connect(f'file:{a.copia}?mode=ro', uri=True)
    dst = sqlite3.connect(a.banco, timeout=30)
    if not a.simular and not a.sem_backup:
        first = plan(src, dst)
        if first['erro']:
            print(first['erro'], file=sys.stderr)
            return 1
        stamp = datetime.datetime.now().strftime('%Y%m%d-%H%M%S')
        backup = os.path.join(os.path.dirname(os.path.abspath(a.banco)), f'antes-de-importar-ias-{stamp}.db')
        dst.execute('VACUUM INTO ?', (backup,))
        print(f'cópia de segurança: {backup}')
    out = run(src, dst, simulate=a.simular)
    if out['erro']:
        print(out['erro'], file=sys.stderr)
        return 1
    for p in out['politicas']:
        print(f"{p['campeao']:22} {p['objetivo']:10} v{p['versao']:<3} {'aceita' if p['aceita'] else 'recusada':9} {p['criada_em']}")
    for w in out['avisos']:
        print('aviso:', w)
    verb = 'seriam copiadas' if a.simular else 'copiadas'
    print(f"{len(out['politicas'])} IAs, {out['validacoes']} validações, {out['fila']} linhas da fila e "
          f"{out['resultados']} lutas do histórico {verb}.")
    return 0


if __name__ == '__main__':
    sys.exit(main())
