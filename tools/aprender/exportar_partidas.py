"""Rodada 23, part 3: the imported matches (tables partida_importada and partida_importada_jogador) as CSV for the
analyses and the machine learning, next to the simulated samples of Rodada 21.b (exportar_amostras.py).

  python tools/aprender/exportar_partidas.py [--banco backend/data/ornn-planner.db] [--saida tools/aprender/saida]

Writes partidas.csv (one row per match: when, the match's date and type, result, my side and seat, the gold and XP curves) and
partidas_jogadores.csv (one row per player: the match, side, seat, champion and every number of the Dados views as
<view>.<column>[.pct]). Parquet too when pandas and pyarrow are installed. The database is opened read-only.
"""
import argparse
import csv
import json
import os
import sqlite3

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--banco', default=os.path.join(ROOT, 'backend', 'data', 'ornn-planner.db'))
    ap.add_argument('--saida', default=os.path.join(ROOT, 'tools', 'aprender', 'saida'))
    a = ap.parse_args()
    os.makedirs(a.saida, exist_ok=True)
    con = sqlite3.connect('file:%s?mode=ro' % a.banco.replace('\\', '/'), uri=True)
    con.row_factory = sqlite3.Row
    matches = [dict(r) for r in con.execute('SELECT * FROM partida_importada ORDER BY id')]
    with open(os.path.join(a.saida, 'partidas.csv'), 'w', newline='', encoding='utf-8') as f:
        w = csv.writer(f)
        w.writerow(['id', 'pasta', 'origem', 'coletado_em', 'data_hora', 'tipo', 'resultado', 'meu_lado', 'meu_indice', 'ouro_por_minuto', 'exp_por_minuto'])
        for m in matches:
            g = json.loads(m['graficos'] or '{}')
            w.writerow([m['id'], m['pasta'], m['origem'], m['coletado_em'], m.get('data_hora'), m.get('tipo'), m['resultado'], m['meu_lado'], m['meu_indice'],
                        ';'.join(str(int(v)) for v in g.get('ouro', {}).get('pontos', [])),
                        ';'.join(str(int(v)) for v in g.get('exp', {}).get('pontos', []))])
    rows = []
    cols = []
    for r in con.execute('SELECT * FROM partida_importada_jogador ORDER BY partida_id, lado, n'):
        row = {'partida_id': r['partida_id'], 'lado': r['lado'], 'n': r['n'], 'campeao': r['campeao']}
        for view, columns in json.loads(r['medidas'] or '{}').items():
            for col, v in columns.items():
                row['%s.%s' % (view, col)] = v.get('valor')
                if v.get('pct') is not None:
                    row['%s.%s.pct' % (view, col)] = v.get('pct')
        for k in row:
            if k not in cols:
                cols.append(k)
        rows.append(row)
    with open(os.path.join(a.saida, 'partidas_jogadores.csv'), 'w', newline='', encoding='utf-8') as f:
        w = csv.DictWriter(f, fieldnames=cols)
        w.writeheader()
        w.writerows(rows)
    try:
        import pandas as pd  # optional
        pd.DataFrame(rows).to_parquet(os.path.join(a.saida, 'partidas_jogadores.parquet'))
    except Exception:
        pass
    print('%d partidas, %d jogadores em %s' % (len(matches), len(rows), a.saida))


if __name__ == '__main__':
    main()
