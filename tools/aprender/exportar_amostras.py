"""Exporta o conjunto de dados único (Rodada 21.b) para CSV e JSON: as tabelas amostra_luta e amostra_partida.

Lê o banco direto (só leitura), abre as colunas JSON (listas viram texto separado por "|"; as medidas viram uma coluna
cada, na ordem de dicionario.md) e grava em tools/aprender/saida/ (fora do git).

Uso: python tools/aprender/exportar_amostras.py [--banco backend/data/ornn-planner.db] [--saida tools/aprender/saida]
"""
import argparse
import csv
import json
import os
import sqlite3
import sys

RAIZ = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
MEDIDAS = ["dano_causado", "dano_recebido", "tempo_vivo", "duracao", "controle", "curas", "escudos", "ouro", "xp",
           "distancia", "no_alcance", "recuos", "trocas_por_min", "iniciou", "ultimate"]
LISTAS_LUTA = ["items", "runes", "spells", "allies", "enemies"]
LISTAS_PARTIDA = ["blue", "red", "roles", "builds", "styles"]


def abrir(banco):
    con = sqlite3.connect(f"file:{banco}?mode=ro", uri=True)
    con.row_factory = sqlite3.Row
    return con


def lutas(con):
    for r in con.execute("SELECT * FROM amostra_luta ORDER BY id"):
        d = dict(r)
        medidas = json.loads(d.pop("measures") or "{}")
        for k in LISTAS_LUTA:
            d[k] = json.loads(d[k] or "[]")
        for m in MEDIDAS:
            d[m] = medidas.get(m)
        yield d


def partidas(con):
    for r in con.execute("SELECT * FROM amostra_partida ORDER BY id"):
        d = dict(r)
        for k in LISTAS_PARTIDA:
            d[k] = json.loads(d[k] or "[]")
        yield d


def gravar(linhas, nome, saida, listas):
    linhas = list(linhas)
    with open(os.path.join(saida, nome + ".json"), "w", encoding="utf-8") as f:
        json.dump(linhas, f, ensure_ascii=False)
    if linhas:
        with open(os.path.join(saida, nome + ".csv"), "w", encoding="utf-8", newline="") as f:
            w = csv.DictWriter(f, fieldnames=list(linhas[0].keys()))
            w.writeheader()
            for d in linhas:
                w.writerow({k: "|".join(map(str, v)) if k in listas else v for k, v in d.items()})
    return len(linhas)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--banco", default=os.path.join(RAIZ, "backend", "data", "ornn-planner.db"))
    ap.add_argument("--saida", default=os.path.join(RAIZ, "tools", "aprender", "saida"))
    a = ap.parse_args()
    os.makedirs(a.saida, exist_ok=True)
    con = abrir(a.banco)
    n = gravar(lutas(con), "amostra_luta", a.saida, LISTAS_LUTA)
    m = gravar(partidas(con), "amostra_partida", a.saida, LISTAS_PARTIDA)
    print(f"{n} luta(s) e {m} partida(s) em {a.saida}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
