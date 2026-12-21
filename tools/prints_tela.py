"""Prints de telas por um navegador sem janela (Edge ou Chrome já instalados), para os documentos das rodadas.

    python tools/prints_tela.py <pasta> <largura>x<altura> nome=url [nome=url ...]

Cada print sai em <pasta>/<nome>.png. Espera o JavaScript da página pelo tempo virtual (--virtual-time-budget).
A janela sem tela não desce abaixo de ~500 px: para a largura de um celular, tools/prints_celular.mjs.
"""
import os
import subprocess
import sys
import tempfile

NAVEGADORES = [r'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe',
               r'C:\Program Files\Google\Chrome\Application\chrome.exe']


def navegador():
    for n in NAVEGADORES:
        if os.path.exists(n):
            return n
    raise SystemExit('nenhum Edge ou Chrome encontrado')


def main(argv):
    pasta, tamanho, pares = argv[0], argv[1], argv[2:]
    os.makedirs(pasta, exist_ok=True)
    w, h = tamanho.split('x')
    nav = navegador()
    perfil = tempfile.mkdtemp(prefix='prints-')
    for par in pares:
        nome, url = par.split('=', 1)
        alvo = os.path.abspath(os.path.join(pasta, nome + '.png'))
        janela = (w, h)
        args = [nav, '--headless=new', '--disable-gpu', '--hide-scrollbars', f'--user-data-dir={perfil}',
                '--force-device-scale-factor=1', f'--window-size={janela[0]},{janela[1]}', '--virtual-time-budget=12000',
                f'--screenshot={alvo}', url]
        subprocess.run(args, capture_output=True, timeout=120)
        print(nome, 'ok' if os.path.exists(alvo) else 'FALHOU')


if __name__ == '__main__':
    main(sys.argv[1:])
