"""Aplica no seed de campeões a coluna "Inabalável?" de docs/conferir-status.md (Rodada 21.a).

Os status do seed vieram do modo Treino com a página de runas padrão (10/10/2026). O Inabalável dá 3% da Armadura e da
RM totais, arredondado para cima, e passou sem desconto: quem tinha a runa ficou ~3% acima. Para cada linha marcada:

- "Sim": Armadura e RM de nível 1 e 15 viram o maior inteiro x com ceil(x * 1,03) = valor do seed, e o campeão fica
  com `inabalavel_na_colecao: sim` e `fonte_armadura_rm: "USU <data> (página padrão com Inabalável)"`;
- "Não": `inabalavel_na_colecao: nao`, sem mexer nos números.

Linha em branco fica como está (`desconhecido`). Um campeão já `sim` não é descontado de novo. Depois roda os testes do
catálogo e das bases (`--sem-testes` pula).

Uso: python tools/inabalavel_status.py [--data 30/11/2026] [--sem-testes] [--seco]
"""
import argparse
import datetime
import math
import os
import re
import subprocess
import sys

RAIZ = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TABELA = os.path.join(RAIZ, "docs", "conferir-status.md")
SEED = os.path.join(RAIZ, "backend", "src", "main", "resources", "seed", "campeoes_7_3f.yml")
SIM = {"sim", "s", "x", "yes"}
NAO = {"não", "nao", "n", "no"}


def sem_runa(valor):
    """O maior inteiro x com ceil(x * 1,03) = valor (o que o painel mostraria sem a runa)."""
    x = valor
    while math.ceil(round(x * 1.03, 6)) > valor:
        x -= 1
    return x


def marcas(texto):
    """campeão -> "sim" | "nao", das linhas da tabela com a última coluna preenchida."""
    out = {}
    for linha in texto.splitlines():
        if not linha.startswith("|") or linha.startswith("|---") or "campeão" in linha:
            continue
        cols = [c.strip() for c in linha.strip().strip("|").split("|")]
        if len(cols) < 5:
            continue
        nome, resposta = cols[0], cols[-1].lower()
        if resposta in SIM:
            out[nome] = "sim"
        elif resposta in NAO:
            out[nome] = "nao"
    return out


def aplicar(seed, escolhas, data):
    """O seed com as escolhas aplicadas, e a lista do que mudou."""
    linhas = seed.split("\n")
    feito = []
    atual = None
    marca_em = None
    i = 0
    while i < len(linhas):
        m = re.match(r"^  ([^ #][^:]*):\s*$", linhas[i])
        if m:
            atual = m.group(1).strip("\"'")
            marca_em = None
        escolha = escolhas.get(atual)
        if escolha and re.match(r"^    inabalavel_na_colecao: ", linhas[i]):
            antes = linhas[i].split(":", 1)[1].strip()
            marca_em = antes
            if antes == "sim":
                i += 1
                continue
            linhas[i] = "    inabalavel_na_colecao: " + escolha
            if escolha == "sim":
                linhas.insert(i + 1, f'    fonte_armadura_rm: "USU {data} (página padrão com Inabalável)"')
                i += 1
            feito.append((atual, escolha))
        nv = re.match(r"^(      nv(?:1|15): \{)(.*)(\})$", linhas[i])
        if nv and escolha == "sim" and marca_em not in (None, "sim"):
            corpo = nv.group(2)
            for chave in ("Armadura", "RM"):
                corpo = re.sub(chave + r": (\d+)", lambda g: f"{chave}: {sem_runa(int(g.group(1)))}", corpo)
            linhas[i] = nv.group(1) + corpo + nv.group(3)
        i += 1
    return "\n".join(linhas), feito


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--data", default=datetime.date.today().strftime("%d/%m/%Y"))
    ap.add_argument("--sem-testes", action="store_true")
    ap.add_argument("--seco", action="store_true", help="só mostra o que mudaria")
    a = ap.parse_args()
    with open(TABELA, encoding="utf-8") as f:
        escolhas = marcas(f.read())
    if not escolhas:
        print("Nenhuma linha marcada Sim/Não em docs/conferir-status.md.")
        return 0
    with open(SEED, encoding="utf-8") as f:
        seed = f.read()
    novo, feito = aplicar(seed, escolhas, a.data)
    for nome, escolha in feito:
        print(f"{nome}: {escolha}")
    faltam = sorted(set(escolhas) - {n for n, _ in feito})
    if faltam:
        print("Sem mudança (já aplicados, ou sem `inabalavel_na_colecao` no seed): " + ", ".join(faltam))
    if a.seco or not feito:
        return 0
    with open(SEED, "w", encoding="utf-8", newline="\n") as f:
        f.write(novo)
    if a.sem_testes:
        return 0
    mvnw = "mvnw.cmd" if os.name == "nt" else "./mvnw"
    return subprocess.call([mvnw, "test", "-Dtest=LojaCatalogTest,ChampionBaseStatsTest"],
                           cwd=os.path.join(RAIZ, "backend"), shell=os.name == "nt")


if __name__ == "__main__":
    sys.exit(main())
