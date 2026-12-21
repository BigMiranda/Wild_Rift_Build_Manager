// Rodada 37: a guide as the app's tree (guideTree.layoutTree, the same drawing), here to read: the purchases one under
// the other, each decision with its ways side by side, the followed path lit (ember) and numbered. A tap on a way follows
// it; a tap on a step calls `onPasso` (the exit opens its build; in a copy, the step's menu).
import { useMemo } from 'react';
import { choicesTo, edgePath, layoutTree, SIZE, subjectOf } from '../guideTree.js';
import { caminho as textoCaminho, pergunta } from './palavras.js';
import { Icone, ItemIcone, useCaixa } from './comp.jsx';

const PAD = 16;

export default function Arvore({ nodes, escolha, setEscolha, onPasso, nomeSaida, escala = 1 }) {
  const { cat } = useCaixa();
  const nomeItem = (id) => cat.itens.get(id)?.nome ?? `item ${id}`;
  const arvore = useMemo(() => layoutTree(nodes, { choice: escolha, editable: false, wayText: (c, fork) => textoCaminho(c, fork, nomeItem) }),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [nodes, escolha]);
  const w = arvore.w + 2 * PAD;
  const h = arvore.h + 2 * PAD;
  const at = (b) => ({ left: b.x - (b.w ?? 0) / 2, top: b.y, width: b.w, height: b.h });
  return (
    <div className="cx-arvore-rolagem">
      <div className="cx-arvore-tamanho" style={{ width: w * escala, height: h * escala }}>
        <div className="cx-arvore" style={{ width: w, height: h, transform: `scale(${escala})` }}>
          <div className="cx-arvore-origem" style={{ left: PAD, top: PAD }}>
            <svg className="cx-linhas" width={arvore.w} height={arvore.h} aria-hidden="true">
              {[...arvore.edges].sort((a, b) => Number(a.on) - Number(b.on)).map((e, i) => <path key={i} d={edgePath(e)} className={e.on ? 'on' : ''} />)}
            </svg>
            {arvore.boxes.map((b) => {
              const key = `${b.kind}:${b.key}`;
              if (b.kind === 'merge' || b.kind === 'add') return null;
              if (b.kind === 'head') {
                return <div key={key} className={`cx-pergunta s-${subjectOf(b.node.cond)}${b.on ? ' on' : ''}`} style={at(b)}>{pergunta(b.node.cond)}</div>;
              }
              if (b.kind === 'way') {
                const texto = textoCaminho(b.node?.cond ?? null, b.fork, nomeItem);
                return (
                  <button key={key} type="button" className={`cx-caminho${b.followed ? ' seguido' : ''}${b.on ? ' on' : ''}`} style={at(b)}
                    aria-pressed={b.followed} onClick={() => setEscolha((c) => ({ ...c, ...choicesTo(nodes, b.fork.id, b.way) }))}>
                    {texto}
                  </button>
                );
              }
              const n = b.node;
              const saida = n.decision === 'saida';
              return (
                <button key={key} type="button" className={`cx-passo${b.on ? ' on' : ''}${saida ? ' saida' : ''}`} style={at(b)} onClick={() => onPasso?.(n, b)}>
                  {saida
                    ? <><span className="cx-passo-glifo"><Icone nome="bandeira" /></span><span className="cx-passo-nome">{nomeSaida?.(n.exit) ?? n.exit}<small>a build pronta: abrir</small></span></>
                    : n.itemId != null
                      ? <><ItemIcone id={n.itemId} tam={30} legenda={false} /><span className="cx-passo-nome">{nomeItem(n.itemId)}</span></>
                      : n.decision === 'runas'
                        ? <span className="cx-passo-nome">{n.runePage?.keystone ?? 'Runas'}<small>runas</small></span>
                        : n.decision === 'feiticos'
                          ? <span className="cx-passo-nome">{(n.spells ?? []).join(' + ')}<small>feitiços</small></span>
                          : <span className="cx-passo-nome">{n.note ?? n.decision}</span>}
                  {b.order && <span className="cx-ordem">{b.order}</span>}
                </button>
              );
            })}
          </div>
        </div>
      </div>
    </div>
  );
}

export const LARGURA_PASSO = SIZE.w;
