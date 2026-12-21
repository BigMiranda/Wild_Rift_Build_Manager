// Rodada 37: the Arena, in the visitor's browser (Rodada 36's core, nucleo.wasm, in a Web Worker): an exit against a
// typical enemy of a class, both at minute 15 with the brain the app picks (the last accepted AI), a series of fights
// at a players' level. Ends in one sentence: how many it wins and with how much health.
import { useEffect, useRef, useState } from 'react';
import { campeao as carregarCampeao, carregar, useCarga } from './dados.js';
import { criarMotor, MotorParado } from './motor.js';
import { num, pct } from './bancada.js';
import { rota } from './rotas.js';
import { Carregando, Falhou, Icone, Retrato, useCaixa } from './comp.jsx';

const NIVEIS = [['facil', 'Fácil'], ['medio', 'Médio'], ['dificil', 'Difícil']];
const LUTAS = 8;
let motor = null;

async function oMotor() {
  if (!motor) {
    const sementes = await carregar('dados/sementes.json');
    motor = { sementes, m: criarMotor({ wasmUrl: './motor/nucleo.wasm', runtimeUrl: './motor/nucleo-runtime.js', sementes }) };
  }
  return motor;
}

export function frase(resumo, nomeInimigo, minuto) {
  if (!resumo) return '';
  const { lutas, vitorias, vidaSaida, vidaAdversario, tempo } = resumo;
  const quem = vitorias === lutas ? 'Ganha todas as' : vitorias === 0 ? 'Perde todas as' : `Ganha ${vitorias} de`;
  return `${quem} ${lutas} lutas contra ${nomeInimigo} aos ${minuto} min: termina com ${pct(vidaSaida)} da vida, e ele com ${pct(vidaAdversario)}; cada luta dura ${num(tempo, 0)} s em média.`;
}

export function Arena({ codigo, saidaId, q, setQ }) {
  const { indice, irPara } = useCaixa();
  const carga = useCarga(() => carregarCampeao(codigo), codigo);
  const [nivel, setNivel] = useState('medio');
  const [estado, setEstado] = useState({ rodando: false, feitas: 0, resultado: null, erro: null });
  const parar = useRef(null);
  const contra = q.contra || 'lutador';
  const cartao = indice.cartoes.find((k) => k.chave === contra) ?? indice.cartoes[0];
  useEffect(() => () => parar.current?.abort(), []);
  useEffect(() => { setEstado({ rodando: false, feitas: 0, resultado: null, erro: null }); }, [codigo, saidaId, contra, nivel]);
  if (carga.carregando) return <Carregando />;
  if (carga.erro) return <Falhou erro={carga.erro} />;
  const c = carga.valor;
  const s = c.saidas.find((x) => x.id === saidaId) ?? c.saidas[0];
  if (!s?.arena) return <p className="cx-vazio">Esta build não tem luta na Arena.</p>;
  const por = new Map(indice.campeoes.map((x) => [x.codigo, x]));
  const lutar = async () => {
    parar.current?.abort();
    const ctl = new AbortController();
    parar.current = ctl;
    setEstado({ rodando: true, feitas: 0, resultado: null, erro: null });
    try {
      const { sementes, m } = await oMotor();
      const r = await m.medirSaida({ entrada: s.arena, duracao: 30 }, cartao.arena, sementes.niveis?.[nivel] ?? null,
        { lutas: LUTAS, signal: ctl.signal, onProgress: (p) => setEstado((e) => ({ ...e, feitas: p.feitas })) });
      setEstado({ rodando: false, feitas: LUTAS, resultado: r, erro: null });
    } catch (e) {
      setEstado({ rodando: false, feitas: 0, resultado: null, erro: e instanceof MotorParado || e?.name === 'AbortError' ? null : e });
    }
  };
  const nomeInimigo = `o ${cartao.titulo.toLowerCase()} típico (${cartao.campeao})`;
  return (
    <section className="cx-tela cx-arena">
      <header className="cx-tela-topo">
        <h1>Arena</h1>
        <p className="cx-sub">Lutas de 30 s numa rota, as duas builds aos {indice.minuto_arena} min, cada lado com a IA que o app escolhe para ele. Roda no seu aparelho.</p>
      </header>
      <div className="cx-arena-lados">
        <div className="cx-arena-lado"><Retrato c={por.get(codigo)} tam={64} /><b>{c.nome}</b><small>{s.nome}</small></div>
        <span className="cx-x">×</span>
        <div className="cx-arena-lado"><Retrato c={por.get(cartao.codigo)} tam={64} /><b>{cartao.campeao}</b><small>{cartao.titulo} típico</small></div>
      </div>
      <div className="cx-chips" role="radiogroup" aria-label="Contra">
        {indice.cartoes.map((k) => <button key={k.chave} type="button" role="radio" aria-checked={k.chave === contra} className={k.chave === contra ? 'on' : ''} onClick={() => setQ({ contra: k.chave })}>{k.titulo}</button>)}
      </div>
      <div className="cx-chips" role="radiogroup" aria-label="Nível dos jogadores">
        {NIVEIS.map(([k, t]) => <button key={k} type="button" role="radio" aria-checked={k === nivel} className={k === nivel ? 'on' : ''} onClick={() => setNivel(k)}>{t}</button>)}
      </div>
      <div className="cx-acoes">
        {!estado.rodando && <button type="button" className="cx-primario" onClick={lutar}><Icone nome="luta" /> Lutar {LUTAS} vezes</button>}
        {estado.rodando && <button type="button" onClick={() => parar.current?.abort()}>Parar ({estado.feitas} de {LUTAS})</button>}
        <button type="button" onClick={() => irPara(rota('build', [codigo, s.id], { contra }))}>Ver na Build</button>
      </div>
      {estado.rodando && <progress max={LUTAS} value={estado.feitas} aria-label="Lutas feitas" />}
      {estado.erro && <p className="cx-erro" role="alert">A luta falhou: {String(estado.erro.message ?? estado.erro)}</p>}
      {estado.resultado && (
        <>
          <p className="cx-conclusao">{frase(estado.resultado.resumo, nomeInimigo, indice.minuto_arena)}</p>
          <ol className="cx-lutas">
            {estado.resultado.lutas.map((l) => (
              <li key={l.k} className={l.venceu ? 'ganhou' : 'perdeu'}>
                <span>{l.venceu ? 'Ganhou' : l.vencedor === 1 ? 'Perdeu' : 'Empate'}</span>
                <span className="cx-barra" title={`Sua vida no fim: ${pct(l.vidaSaida)}`}><i style={{ width: `${l.vidaSaida * 100}%` }} /></span>
                <span className="cx-barra ele" title={`A vida dele no fim: ${pct(l.vidaAdversario)}`}><i style={{ width: `${l.vidaAdversario * 100}%` }} /></span>
                <small>{num(l.tempo, 0)} s</small>
              </li>
            ))}
          </ol>
          <p className="cx-sub">Barras: a sua vida (brasa) e a dele (cinza) no fim de cada luta. Cada luta sorteia os erros dos jogadores do nível escolhido.</p>
        </>
      )}
    </section>
  );
}
