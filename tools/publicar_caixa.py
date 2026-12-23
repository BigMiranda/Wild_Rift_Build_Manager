"""Rodada 37: monta a caixa (o site público) e troca o conteúdo do repositório do GitHub Pages por ela.

    python tools/exportar_caixa.py --banco <cópia do banco>     (os dados, com o app rodando sobre a cópia)
    cd frontend && npm run motor && npm run build:caixa           (o motor e a página)
    python tools/publicar_caixa.py --repo <clone do repositório público>

O que vai: frontend/dist-caixa inteiro (a página, dados/, img/, motor/ sem os casos de teste do motor) e
tools/caixa-repo (README.md e o formulário de issue). O que fica no repositório: .git/, .nojekyll e
.github/workflows/. Todo o resto é apagado antes. Não faz commit nem push: isso é à mão (docs/caixa-publicar.md).
"""
import argparse
import os
import shutil
import sys

AQUI = os.path.dirname(os.path.abspath(__file__))
DIST = os.path.join(AQUI, '..', 'frontend', 'dist-caixa')
MODELO = os.path.join(AQUI, 'caixa-repo')
FICA = {'.git', '.nojekyll'}
FICA_GITHUB = {'workflows'}
FORA = {os.path.join('motor', 'casos'), os.path.join('motor', 'teste.html')}
PRECISA = ['index.html', os.path.join('dados', 'planejador.json'), os.path.join('dados', 'api', 'campeoes.json'),
           os.path.join('dados', 'sementes.json'), os.path.join('motor', 'nucleo.wasm'),
           os.path.join('motor', 'nucleo-runtime.js'),
           # what the Arena and the Draft read; app.html only sends an old link on
           'app.html', os.path.join('dados', 'cerebros.json'), os.path.join('dados', 'draft.json')]


def conferir_dist():
    faltam = [p for p in PRECISA if not os.path.exists(os.path.join(DIST, p))]
    if faltam:
        raise SystemExit('faltam no dist-caixa: ' + ', '.join(faltam) + ' (rode a exportação, npm run motor e npm run build:caixa)')


def limpar(repo):
    apagados = 0
    for nome in os.listdir(repo):
        caminho = os.path.join(repo, nome)
        if nome in FICA:
            continue
        if nome == '.github':
            for sub in os.listdir(caminho):
                if sub not in FICA_GITHUB:
                    alvo = os.path.join(caminho, sub)
                    shutil.rmtree(alvo) if os.path.isdir(alvo) else os.remove(alvo)
                    apagados += 1
            continue
        shutil.rmtree(caminho) if os.path.isdir(caminho) else os.remove(caminho)
        apagados += 1
    return apagados


def copiar(origem, repo, fora=()):
    n = 0
    total = 0
    for raiz, dirs, arquivos in os.walk(origem):
        rel_raiz = os.path.relpath(raiz, origem)
        dirs[:] = [d for d in dirs if os.path.normpath(os.path.join(rel_raiz, d)) not in fora]
        for a in arquivos:
            rel = os.path.normpath(os.path.join(rel_raiz, a))
            if rel in fora:
                continue
            destino = os.path.join(repo, rel)
            os.makedirs(os.path.dirname(destino), exist_ok=True)
            shutil.copyfile(os.path.join(raiz, a), destino)
            n += 1
            total += os.path.getsize(destino)
    return n, total


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__.split('\n')[0])
    ap.add_argument('--repo', required=True, help='o clone do repositório do GitHub Pages')
    a = ap.parse_args(argv)
    repo = os.path.abspath(a.repo)
    if not os.path.isdir(os.path.join(repo, '.git')):
        raise SystemExit(f'{repo} não é um clone git')
    conferir_dist()
    apagados = limpar(repo)
    n, total = copiar(DIST, repo, FORA)
    m, _ = copiar(MODELO, repo)
    open(os.path.join(repo, '.nojekyll'), 'a').close()
    print(f'{apagados} entradas antigas apagadas; {n} arquivos do site ({total / 1e6:.1f} MB) e {m} do modelo copiados')
    print('agora: git -C <repo> add -A, commit e push (docs/caixa-publicar.md)')


if __name__ == '__main__':
    sys.exit(main())
