// Rodada 37: the box, the public site (GitHub Pages, no server). Rodada 38, step 6: its own screens that the app's
// replaced are gone; what stays is the front door (Campeões: pick a champion, its guides open in the app's screens) and
// Sobre. Everything else is app.html, the app's own screens in box mode. An old link (#/guia/ORNN, #/build/..., #/arena/...,
// #/comparar, #/minhas) goes to the app's screen that took its place.
import { useEffect, useMemo, useState } from 'react';
import { catalogo, indexar, indice as carregarIndice, useCarga } from './dados.js';
import { destinoAntigo, lerRota, noApp, rota } from './rotas.js';
import { Carregando, Ctx, Falhou, Icone } from './comp.jsx';
import { Campeoes, Sobre } from './Telas.jsx';

/** The menu: the front door, the app's screens, and Sobre. */
const MENU = [
  ['#/', 'Campeões'],
  [noApp('/build/guias'), 'Guias'],
  [noApp('/builds/lista'), 'Builds'],
  [noApp('/simulacoes/arena'), 'Arena'],
  [noApp('/simulacoes/draft'), 'Draft'],
  [noApp('/admin/fichas'), 'Fichas'],
  ['#/sobre', 'Sobre'],
];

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
  const antigo = ind.valor ? destinoAntigo(r, ind.valor) : null;
  useEffect(() => {
    if (antigo) window.location.replace(antigo);
  }, [antigo]);
  useEffect(() => { window.scrollTo(0, 0); }, [r.tela]);
  const irPara = (h) => { window.location.href = h; };

  let corpo;
  if (ind.erro || cat.erro) corpo = <Falhou erro={ind.erro ?? cat.erro} />;
  else if (!ind.valor || !idx || antigo) corpo = <Carregando />;
  else if (r.tela === 'sobre') corpo = <Sobre />;
  else corpo = <Campeoes />;

  return (
    <Ctx.Provider value={{ indice: ind.valor, cat: idx, irPara }}>
      <header className="cx-topo">
        <a className="cx-marca" href={rota('campeoes')}><Icone nome="bigorna" tam={24} /><span>Forja de Builds</span><small>Wild Rift · {ind.valor?.patch ?? '…'}</small></a>
        <nav className="cx-menu-topo" aria-label="Telas">
          {MENU.map(([href, t]) => {
            const on = (href === '#/' && r.tela === 'campeoes') || (href === '#/sobre' && r.tela === 'sobre');
            return <a key={href} href={href} className={on ? 'on' : ''} aria-current={on ? 'page' : undefined}>{t}</a>;
          })}
        </nav>
      </header>
      <main className="cx-corpo">{corpo}</main>
      <footer className="cx-pe">Não é afiliado à Riot Games. <a href="#/sobre">Sobre os dados</a></footer>
    </Ctx.Provider>
  );
}
