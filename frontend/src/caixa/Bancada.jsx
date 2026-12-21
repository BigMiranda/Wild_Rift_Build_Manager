// Rodada 37: the Build screen (the proposal's "bancada": summary, stats, abilities, items, order, always in this order,
// with the five enemy cards) and Comparar (two exits side by side, only the differences lit).
import { useMemo, useState } from 'react';
import { computeText, fmt } from '../abilityMath.js';
import { planFromOrder, rankOf } from '../skills.js';
import { campeao as carregarCampeao, useCarga } from './dados.js';
import { rota } from './rotas.js';
import { aguenta, diferencas, itensAte, mistura, num, pontoEm, resumoContra, resumoSozinho, soEmUm } from './bancada.js';
import { origemDaSaida } from './palavras.js';
import { Carregando, Falhou, Folha, Icone, ItemIcone, Retrato, SeletorCampeao, statusNome, useCaixa } from './comp.jsx';

const MOSTRAR = ['Max Health', 'Armor', 'Magic Resistance', 'Attack Damage', 'Ability Power', 'Ability Haste', '% Attack Speed',
  '% Critical Rate', 'Armor Penetration', '% Armor Penetration', 'Magic Penetration', '% Magic Penetration', 'Move Speed', 'Health Regen',
  '% Lifesteal', '% Omnivamp', 'Shield', 'Heal', 'Tenacity'];
const MEU_INIMIGO = 'caixa.meuInimigo.v1';

const ultimoMinuto = (s) => Math.max(10, Math.ceil((s.linha_tempo?.compras ?? []).reduce((m, c) => Math.max(m, c.min ?? 0), 0)));

/** The enemy in force: a card of the index, or "mine" (a champion's exit picked by the visitor), loaded. */
function useInimigo(contra) {
  const { indice } = useCaixa();
  const meu = useMemo(() => { try { return JSON.parse(localStorage.getItem(MEU_INIMIGO) ?? 'null'); } catch { return null; } }, [contra]);
  const carga = useCarga(() => (contra === 'meu' && meu ? carregarCampeao(meu.codigo) : null), contra === 'meu' ? `${meu?.codigo}/${meu?.saida}` : 'x');
  if (!contra) return null;
  if (contra === 'meu') {
    const c = carga.valor;
    const s = c?.saidas.find((x) => x.id === meu?.saida) ?? c?.saidas[0];
    if (!c || !s) return { chave: 'meu', titulo: 'Meu', vazio: true };
    return { chave: 'meu', titulo: `${c.nome} (${s.nome})`, campeao: c.nome, codigo: c.codigo, linha_tempo: s.linha_tempo, dano: c.dano, arena: s.arena };
  }
  return indice.cartoes.find((k) => k.chave === contra) ?? null;
}

function Cartoes({ contra, setContra }) {
  const { indice } = useCaixa();
  const [escolher, setEscolher] = useState(false);
  const [quem, setQuem] = useState(null);
  const carga = useCarga(() => (quem ? carregarCampeao(quem.codigo) : null), quem?.codigo ?? 'nada');
  const por = new Map(indice.campeoes.map((c) => [c.codigo, c]));
  const opcoes = [{ chave: '', titulo: 'Ninguém', linha: 'Os números da build sozinha.' }, ...indice.cartoes, { chave: 'meu', titulo: 'Meu', linha: 'Um inimigo que você escolhe.' }];
  return (
    <div className="cx-cartoes" role="radiogroup" aria-label="Contra">
      {opcoes.map((k) => (
        <button key={k.chave || 'nada'} type="button" role="radio" aria-checked={(contra ?? '') === k.chave} className={(contra ?? '') === k.chave ? 'on' : ''}
          title={k.linha} onClick={() => (k.chave === 'meu' ? setEscolher(true) : setContra(k.chave))}>
          {k.codigo ? <Retrato c={por.get(k.codigo)} tam={30} titulo={false} /> : <span className="cx-cartao-glifo"><Icone nome={k.chave === 'meu' ? 'editar' : 'fechar'} /></span>}
          <span><b>{k.titulo}</b>{k.campeao && <small>{k.campeao}</small>}</span>
        </button>
      ))}
      {escolher && (
        <Folha titulo={quem ? `Qual build de ${quem.nome}?` : 'Contra quem?'} onFechar={() => { setEscolher(false); setQuem(null); }}>
          {!quem && <SeletorCampeao compacto onPick={setQuem} />}
          {quem && carga.valor && (
            <div className="cx-menu">
              {carga.valor.saidas.length === 0 && <p className="cx-sub">Este campeão não tem build publicada.</p>}
              {carga.valor.saidas.map((s) => (
                <button key={s.id} type="button" onClick={() => {
                  localStorage.setItem(MEU_INIMIGO, JSON.stringify({ codigo: quem.codigo, saida: s.id }));
                  setEscolher(false); setQuem(null); setContra('meu');
                }}>{s.nome}<small>{origemDaSaida(s)}</small></button>
              ))}
            </div>
          )}
        </Folha>
      )}
    </div>
  );
}

function Habilidades({ c, p }) {
  const plano = useMemo(() => planFromOrder([1, 2, 3]), []);
  const nv = p?.nv ?? 1;
  const stats = p ? { total: p.s, base: p.b ?? {} } : null;
  const habs = c.ficha?.habilidades ?? [];
  const lista = [['P', c.ficha?.passiva], ...habs.map((h, i) => [i === 3 ? 'R' : String(i + 1), h])].filter(([, h]) => h);
  return (
    <div className="cx-habs">
      {lista.map(([tag, h]) => {
        const posto = tag === 'P' ? 1 : Math.max(1, rankOf(plano, tag, nv));
        const partes = computeText(h.texto, h.niveis, posto, stats, h.por_nivel, nv, h.por_posto, { R: Math.max(1, rankOf(plano, 'R', nv)) });
        return (
          <details key={tag} className="cx-hab">
            <summary><span className="cx-tag">{tag === '1' ? 'Q' : tag === '2' ? 'W' : tag === '3' ? 'E' : tag}</span><b>{h.nome}</b>
              {tag !== 'P' && <small>posto {posto} no nível {nv}</small>}</summary>
            <p>{partes.map((x, i) => (typeof x === 'string' ? <span key={i}>{x}</span>
              : <span key={i} className={`cx-valor${x.unknown || x.unknownRank ? ' incerto' : ''}`} title={x.formula ?? (x.unknown ? 'não conferido no jogo: o valor do nível 1' : undefined)}>{fmt(x.value)}{x.rest ?? ''}</span>))}</p>
          </details>
        );
      })}
      <p className="cx-sub">Os números já estão no nível e com a build; um número sublinhado em pontilhado não foi conferido no jogo.</p>
    </div>
  );
}

export function Build({ codigo, saidaId, q, setQ }) {
  const { cat, irPara } = useCaixa();
  const carga = useCarga(() => carregarCampeao(codigo), codigo);
  const inimigo = useInimigo(q.contra || null);
  if (carga.carregando) return <Carregando />;
  if (carga.erro) return <Falhou erro={carga.erro} />;
  const c = carga.valor;
  const s = c.saidas.find((x) => x.id === saidaId) ?? c.saidas[0];
  if (!s) return <p className="cx-vazio">{c.nome} ainda não tem build publicada.</p>;
  const fim = ultimoMinuto(s);
  const minuto = Math.min(Math.max(1, Number(q.min) || Math.min(15, fim)), Math.max(fim, 20));
  const p = pontoEm(s.linha_tempo.serie, minuto);
  const ele = inimigo && !inimigo.vazio ? pontoEm(inimigo.linha_tempo?.serie, minuto) : null;
  const finais = itensAte(s.linha_tempo.compras, minuto, cat.finais);
  const vs = ele ? aguenta(p, ele, inimigo.dano) : null;
  const resumo = ele ? resumoContra(p, ele, c.dano, inimigo.dano, inimigo.chave === 'meu' ? inimigo.titulo : `o ${inimigo.titulo.toLowerCase()} típico (${inimigo.campeao})`)
    : resumoSozinho(p, finais.length);
  const compras = s.linha_tempo.compras;
  return (
    <section className="cx-tela cx-bancada">
      <div className="cx-fixo">
        <div className="cx-fixo-linha">
          <button type="button" className="cx-voltar" onClick={() => irPara(rota('guia', [codigo]))} aria-label={`Voltar à guia de ${c.nome}`}><Icone nome="voltar" /></button>
          <b>{c.nome}</b><span className="cx-sub">{s.nome}</span>
          <div className="cx-fixo-itens">{s.itens.filter((id) => cat.finais.has(id)).map((id, i) => <span key={i} className={finais.includes(id) ? '' : 'depois'}><ItemIcone id={id} tam={30} /></span>)}</div>
        </div>
        <label className="cx-minuto">
          <span>min <b>{num(minuto, 0)}</b></span>
          <input type="range" min="1" max={Math.max(fim, 20)} step="1" value={minuto} onChange={(e) => setQ({ min: e.target.value })} aria-label="Minuto" />
        </label>
        <Cartoes contra={q.contra} setContra={(v) => setQ({ contra: v })} />
      </div>

      <section className="cx-secao"><h2><span>1</span> Em resumo</h2><p className="cx-conclusao">{resumo}</p>
        <p className="cx-sub">{origemDaSaida(s)}. Ritmo padrão de ouro e experiência (700 por minuto).</p></section>

      <section className="cx-secao"><h2><span>2</span> Status</h2>
        <dl className="cx-status">
          {MOSTRAR.filter((k) => p?.s?.[k]).map((k) => {
            const corte = vs && (k === 'Armor' ? vs.armadura : k === 'Magic Resistance' ? vs.rm : null);
            return (
              <div key={k} className={corte && corte.depois < corte.antes - 0.5 ? 'cortado' : ''}>
                <dt>{statusNome(k)}</dt>
                <dd>{corte && corte.depois < corte.antes - 0.5 ? <><s>{num(corte.antes)}</s> <b>{num(corte.depois)}</b></> : num(p.s[k])}</dd>
              </div>
            );
          })}
        </dl>
        {vs && <p className="cx-sub">Riscado: a sua resistência antes da penetração de {inimigo.campeao ?? 'quem você escolheu'}. Ele causa {num(mistura(inimigo.dano).fisico * 100, 0)}% de dano físico e {num(mistura(inimigo.dano).magico * 100, 0)}% de mágico.</p>}
      </section>

      <section className="cx-secao"><h2><span>3</span> Habilidades</h2><Habilidades c={c} p={p} /></section>

      <section className="cx-secao"><h2><span>4</span> Itens</h2>
        {finais.length === 0 && <p className="cx-sub">Nenhum item completo ainda aos {num(minuto, 0)} min.</p>}
        <div className="cx-itens-lista">
          {finais.map((id, i) => {
            const it = cat.itens.get(id);
            return (
              <details key={`${id}-${i}`} className="cx-item-det">
                <summary><ItemIcone id={id} tam={36} /><span><b>{it?.nome}</b><small>{num(it?.custo)} de ouro</small></span></summary>
                {it?.resumo && <p>{it.resumo}</p>}
                {(it?.passivas ?? []).filter((x) => x.texto).map((x, k) => <p key={k}>{x.nome && <b>{x.nome}: </b>}{x.texto}</p>)}
              </details>
            );
          })}
        </div>
      </section>

      <section className="cx-secao"><h2><span>5</span> Ordem</h2>
        <ol className="cx-ordem-lista">
          {compras.filter((k) => !k.comp).map((k, i) => (
            <li key={i} className={k.min > minuto ? 'depois' : ''}><span className="cx-min">{num(k.min, 1)} min</span><ItemIcone id={k.id} tam={28} /><span>{cat.itens.get(k.id)?.nome}</span><small>nível {k.nv} · {num(k.ouro)} de ouro gasto</small></li>
          ))}
        </ol>
        <details><summary className="cx-sub">Os componentes, na ordem em que entram</summary>
          <ol className="cx-ordem-lista compacta">{compras.filter((k) => k.comp).map((k, i) => <li key={i}><span className="cx-min">{num(k.min, 1)}</span><ItemIcone id={k.id} tam={22} /><span>{cat.itens.get(k.id)?.nome}</span></li>)}</ol>
        </details>
      </section>

      <div className="cx-acoes cx-rodape">
        <button type="button" onClick={() => irPara(rota('comparar', [], { a: `${codigo}/${s.id}`, min: String(minuto) }))}>Comparar com outra</button>
        {s.arena && <button type="button" className="cx-primario" onClick={() => irPara(rota('arena', [codigo, s.id], { contra: q.contra && q.contra !== 'meu' ? q.contra : '' }))}><Icone nome="luta" /> Lutar na Arena</button>}
      </div>
    </section>
  );
}

// ---------------------------------------------------------------------------------------------- Comparar

function Lado({ valor, onTrocar, rotulo }) {
  const { indice } = useCaixa();
  const [aberto, setAberto] = useState(false);
  const [quem, setQuem] = useState(null);
  const carga = useCarga(() => (quem ? carregarCampeao(quem.codigo) : null), quem?.codigo ?? 'nada');
  const por = new Map(indice.campeoes.map((c) => [c.codigo, c]));
  return (
    <>
      <button type="button" className="cx-lado-escolher" onClick={() => setAberto(true)}>
        {valor ? <><Retrato c={por.get(valor.codigo)} tam={36} titulo={false} /><span><b>{valor.nome}</b><small>{valor.saida}</small></span></> : <span>{rotulo}: escolher</span>}
      </button>
      {aberto && (
        <Folha titulo={quem ? `Qual build de ${quem.nome}?` : rotulo} onFechar={() => { setAberto(false); setQuem(null); }}>
          {!quem && <SeletorCampeao compacto onPick={setQuem} />}
          {quem && carga.valor && (
            <div className="cx-menu">
              {carga.valor.saidas.length === 0 && <p className="cx-sub">Este campeão não tem build publicada.</p>}
              {carga.valor.saidas.map((s) => <button key={s.id} type="button" onClick={() => { onTrocar(`${quem.codigo}/${s.id}`); setAberto(false); setQuem(null); }}>{s.nome}</button>)}
            </div>
          )}
        </Folha>
      )}
    </>
  );
}

function useSaida(ref) {
  const [codigo, sid] = String(ref ?? '').split('/');
  const carga = useCarga(() => (codigo ? carregarCampeao(codigo) : null), codigo || 'nada');
  const c = carga.valor;
  const s = c?.saidas.find((x) => x.id === sid) ?? c?.saidas[0];
  return c && s ? { c, s, codigo, nome: c.nome, saida: s.nome } : null;
}

export function Comparar({ q, setQ }) {
  const { cat } = useCaixa();
  const a = useSaida(q.a);
  const b = useSaida(q.b);
  const minuto = Number(q.min) || 15;
  const pa = a && pontoEm(a.s.linha_tempo.serie, minuto);
  const pb = b && pontoEm(b.s.linha_tempo.serie, minuto);
  const ia = a ? itensAte(a.s.linha_tempo.compras, minuto, cat.finais) : [];
  const ib = b ? itensAte(b.s.linha_tempo.compras, minuto, cat.finais) : [];
  const difs = pa && pb ? diferencas(pa, pb, MOSTRAR) : [];
  const soA = soEmUm(a?.s.itens.filter((x) => cat.finais.has(x)), b?.s.itens.filter((x) => cat.finais.has(x)));
  const soB = soEmUm(b?.s.itens.filter((x) => cat.finais.has(x)), a?.s.itens.filter((x) => cat.finais.has(x)));
  let conclusao = 'Escolha as duas builds.';
  if (pa && pb) {
    const ra = aguenta(pa, pb, b.c.dano).total;
    const rb = aguenta(pb, pa, a.c.dano).total;
    const r = ra / Math.max(1, rb);
    conclusao = `Aos ${num(minuto, 0)} min, uma contra a outra: ${a.nome} (${a.saida}) aguenta ${num(ra)} do dano de ${b.nome} e ${b.nome} (${b.saida}) aguenta ${num(rb)} do de ${a.nome}`
      + (r >= 1.15 ? `; a primeira aguenta ${num(r, 1)}×.` : r <= 0.87 ? `; a segunda aguenta ${num(1 / r, 1)}×.` : '; quase o mesmo.');
  }
  return (
    <section className="cx-tela">
      <header className="cx-tela-topo"><h1>Comparar</h1><p className="cx-conclusao">{conclusao}</p></header>
      <div className="cx-comparar-topo">
        <Lado valor={a} rotulo="Primeira" onTrocar={(v) => setQ({ a: v })} />
        <span className="cx-x">×</span>
        <Lado valor={b} rotulo="Segunda" onTrocar={(v) => setQ({ b: v })} />
      </div>
      <label className="cx-minuto"><span>min <b>{num(minuto, 0)}</b></span>
        <input type="range" min="1" max="25" step="1" value={minuto} onChange={(e) => setQ({ min: e.target.value })} aria-label="Minuto" /></label>
      {a && b && (
        <>
          <section className="cx-secao"><h2>Itens que só uma tem</h2>
            <div className="cx-duas">
              <div>{soA.length ? soA.map((id, i) => <ItemIcone key={i} id={id} tam={34} />) : <small className="cx-sub">nenhum</small>}</div>
              <div>{soB.length ? soB.map((id, i) => <ItemIcone key={i} id={id} tam={34} />) : <small className="cx-sub">nenhum</small>}</div>
            </div>
            <p className="cx-sub">Aos {num(minuto, 0)} min: {ia.length} × {ib.length} itens completos.</p>
          </section>
          <section className="cx-secao"><h2>Status que mudam</h2>
            {difs.length === 0 && <p className="cx-sub">Os mesmos status neste minuto.</p>}
            <table className="cx-tabela">
              <tbody>
                {difs.map((d) => (
                  <tr key={d.stat}><th>{statusNome(d.stat)}</th><td className={d.delta < 0 ? 'melhor' : ''}>{num(d.a)}</td><td className={d.delta > 0 ? 'melhor' : ''}>{num(d.b)}</td></tr>
                ))}
              </tbody>
            </table>
          </section>
        </>
      )}
    </section>
  );
}
