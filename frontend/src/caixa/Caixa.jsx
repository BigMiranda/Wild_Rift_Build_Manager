// Rodada 37: the box, the public site (GitHub Pages, no server): Campeões, Guia, Build, Comparar, Arena, Minhas guias
// and Sobre. Its own small app (frontend/caixa/index.html, `npm run build:caixa`), not the local app with parts hidden:
// frontend/test/caixaImports.test.mjs lists what it may import from the rest of src/.
import { useEffect, useMemo, useState } from 'react';
import { catalogo, indexar, indice as carregarIndice, useCarga } from './dados.js';
import { lerRota, rota } from './rotas.js';
import { Carregando, Ctx, Falhou, Icone } from './comp.jsx';
import { Campeoes, Guia, Minhas, Sobre } from './Telas.jsx';
import { Build, Comparar } from './Bancada.jsx';
import { Arena } from './ArenaTela.jsx';

const MENU = [['campeoes', 'Campeões'], ['guia', 'Guia'], ['build', 'Build'], ['comparar', 'Comparar'], ['arena', 'Arena'], ['minhas', 'Minhas'], ['sobre', 'Sobre']];

function useHash() {
  const [hash, setHash] = useState(() => window.location.hash);
  useEffect(() => {
    const on = () => setHash(window.location.hash);
    window.addEventListener('hashchange', on);
    return () => window.removeEventListener('hashchange', on);
  }, []);
  return hash;
}

export default function Caixa() {
  const hash = useHash();
  const r = lerRota(hash);
  const ind = useCarga(carregarIndice, 'indice');
  const cat = useCarga(catalogo, 'catalogo');
  const idx = useMemo(() => (cat.valor ? indexar(cat.valor) : null), [cat.valor]);
  const [ultimo, setUltimo] = useState(null);   // the last champion / exit opened: the menu's Build and Arena go there
  useEffect(() => {
    if (['guia', 'build', 'arena'].includes(r.tela) && r.partes[0]) setUltimo({ codigo: r.partes[0], saida: r.tela === 'guia' ? null : r.partes[1] });
  }, [hash]); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => { window.scrollTo(0, 0); }, [r.tela, r.partes.join('/')]); // eslint-disable-line react-hooks/exhaustive-deps
  const irPara = (h) => { window.location.hash = h; };
  const setQ = (mais) => irPara(rota(r.tela, r.partes, { ...r.q, ...mais }));
  const destino = (tela) => {
    if (tela === 'guia' && ultimo) return rota('guia', [ultimo.codigo]);
    if ((tela === 'build' || tela === 'arena') && ultimo) return rota(tela, [ultimo.codigo, ultimo.saida].filter(Boolean));
    return rota(tela);
  };

  let corpo;
  if (ind.erro || cat.erro) corpo = <Falhou erro={ind.erro ?? cat.erro} />;
  else if (!ind.valor || !idx) corpo = <Carregando />;
  else if (r.tela === 'guia') corpo = <Guia codigo={r.partes[0]} />;
  else if ((r.tela === 'build' || r.tela === 'arena') && !r.partes[0]) corpo = <Guia codigo={null} />;
  else if (r.tela === 'build') corpo = <Build codigo={r.partes[0]} saidaId={r.partes[1]} q={r.q} setQ={setQ} />;
  else if (r.tela === 'arena') corpo = <Arena codigo={r.partes[0]} saidaId={r.partes[1]} q={r.q} setQ={setQ} />;
  else if (r.tela === 'comparar') corpo = <Comparar q={r.q} setQ={setQ} />;
  else if (r.tela === 'minhas') corpo = <Minhas id={r.partes[0]} />;
  else if (r.tela === 'sobre') corpo = <Sobre />;
  else corpo = <Campeoes />;

  return (
    <Ctx.Provider value={{ indice: ind.valor, cat: idx, irPara }}>
      <header className="cx-topo">
        <a className="cx-marca" href="#/"><Icone nome="bigorna" tam={24} /><span>Forja de Builds</span><small>Wild Rift · {ind.valor?.patch ?? '…'}</small></a>
        <nav className="cx-menu-topo" aria-label="Telas">
          {MENU.map(([k, t]) => <a key={k} href={destino(k)} className={r.tela === k ? 'on' : ''} aria-current={r.tela === k ? 'page' : undefined}>{t}</a>)}
          {/* Rodada 38: the app's own screens (builds, the whole Build tab, the guides' editor), running in the browser */}
          <a href="./app.html#/builds/lista">Planejador</a>
        </nav>
      </header>
      <main className="cx-corpo">{corpo}</main>
      <footer className="cx-pe">Não é afiliado à Riot Games. <a href="#/sobre">Sobre os dados</a></footer>
    </Ctx.Provider>
  );
}
