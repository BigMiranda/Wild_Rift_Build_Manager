"""Retratos dos campeões com a arte do Wild Rift, tirados das partidas reais (28/12/2026).

Cada jogador confirmado deixa um recorte em capturas/retratos/<campeão>/ (tools/leitor/partida.py). Aqui, por campeão:
os recortes são juntados por aparência (a mesma skin fica junta), o grupo maior é a arte padrão, a mediana dos recortes
do grupo tira o ruído da compressão, e o círculo de dentro da moldura do time vira um PNG redondo de fundo transparente
em backend/src/main/resources/seed/campeoes-wr/. O app usa esses; quem não tiver continua com o de seed/campeoes, que
também não muda porque é com ele que o leitor compara as partidas.

    python tools/retratos_wild_rift.py                       # todos, e uma folha para conferir em --folha
    python tools/retratos_wild_rift.py --capturas <pasta>    # os recortes de outra cópia do projeto

ESCOLHA diz qual grupo usar (0 = o maior) onde o maior é uma skin.
"""
import argparse
import pathlib

import numpy as np
from PIL import Image, ImageDraw

ROOT = pathlib.Path(__file__).resolve().parent.parent
OUT = ROOT / 'backend/src/main/resources/seed/campeoes-wr'
SIDE = 124
INNER = 57.0        # the art's radius inside the team's ring (the crop's is 62)
SIZE = 128
SAME = 26.0         # mean difference (0-255) of two crops of the same skin; other skins are past 40
MOST = 15           # crops in a median: more add nothing
ESCOLHA = {}


def inside(radius):
    y, x = np.mgrid[0:SIDE, 0:SIDE]
    c = (SIDE - 1) / 2
    return (x - c) ** 2 + (y - c) ** 2 <= radius ** 2


def groups(images):
    """The crops by look, the largest group first (ties: the first seen)."""
    mask = inside(INNER - 4)
    small = [np.asarray(i.resize((SIDE, SIDE)), dtype=np.float32)[mask] for i in images]
    out = []
    for k, s in enumerate(small):
        near = [(float(np.abs(s - small[g[0]]).mean()), g) for g in out]
        best = min(near, key=lambda n: n[0]) if near else None
        if best and best[0] < SAME:
            best[1].append(k)
        else:
            out.append([k])
    return sorted(out, key=lambda g: -len(g))


def portrait(images):
    """The median of a group, its circle only, SIZE x SIZE with a soft edge."""
    art = np.median(np.stack([np.asarray(i, dtype=np.float32) for i in images]), axis=0).astype(np.uint8)
    c = SIDE / 2
    img = Image.fromarray(art).resize((SIZE, SIZE), Image.LANCZOS, box=(c - INNER, c - INNER, c + INNER, c + INNER))
    mask = Image.new('L', (SIZE * 4, SIZE * 4), 0)
    ImageDraw.Draw(mask).ellipse((2, 2, SIZE * 4 - 3, SIZE * 4 - 3), fill=255)
    img.putalpha(mask.resize((SIZE, SIZE), Image.LANCZOS))
    return img


def main():
    ap = argparse.ArgumentParser(description='Retratos dos campeões com a arte do Wild Rift.')
    ap.add_argument('--capturas', default=str(ROOT / 'capturas/retratos'))
    ap.add_argument('--folha', help='PNG para conferir: a foto antiga e os grupos de cada campeão')
    a = ap.parse_args()
    OUT.mkdir(parents=True, exist_ok=True)
    rows = []
    for d in sorted(p for p in pathlib.Path(a.capturas).iterdir() if p.is_dir()):
        images = [Image.open(f).convert('RGB') for f in sorted(d.glob('*.png'))]
        if not images:
            continue
        gs = groups(images)
        g = gs[min(ESCOLHA.get(d.name, 0), len(gs) - 1)]
        img = portrait([images[k] for k in g[-MOST:]])
        img.save(OUT / f'{d.name}.png', optimize=True)
        rows.append((d.name, [(len(x), images[x[0]]) for x in gs[:3]], img))
        if len(gs) > 1 and len(gs[1]) * 2 > len(gs[0]) or len(g) < 3:
            print(f'conferir {d.name}: grupos {[len(x) for x in gs]}')
    print(f'{len(rows)} retratos em {OUT}')
    if a.folha:
        cell, per = 66, 6
        sheet = Image.new('RGB', (per * (cell * 5 + 10), (len(rows) + per - 1) // per * (cell + 12)), (40, 40, 40))
        draw = ImageDraw.Draw(sheet)
        for i, (name, gs, img) in enumerate(rows):
            x, y = i % per * (cell * 5 + 10), i // per * (cell + 12)
            old = ROOT / f'backend/src/main/resources/seed/campeoes/{name}.png'
            if old.exists():
                sheet.paste(Image.open(old).convert('RGB').resize((64, 64)), (x, y))
            small = img.resize((64, 64), Image.LANCZOS)
            sheet.paste(small, (x + cell, y), small)
            for k, (n, im) in enumerate(gs):
                sheet.paste(im.resize((64, 64)), (x + cell * (k + 2), y))
                draw.text((x + cell * (k + 2) + 2, y + 50), str(n), fill=(255, 255, 0))
            draw.text((x + 2, y + 64), name, fill=(220, 220, 220))
        sheet.save(a.folha)


if __name__ == '__main__':
    main()
