import { currentLang } from '../i18n.js';
import BaseInfo from '../components/BaseInfo.jsx';
import Vocabulary from '../components/Vocabulary.jsx';

const LINK = (
  <a href="https://github.com/changchiyou/wildrift-gold-efficiency" target="_blank" rel="noreferrer">changchiyou/wildrift-gold-efficiency</a>
);
const LICENSE = <code>backend/src/test/resources/referencia/LICENSE-wildrift-gold-efficiency.txt</code>;

export default function About({ base }) {
  const en = currentLang() === 'en';
  return (
    <div className="main" style={{ maxWidth: 820 }}>
      <Vocabulary />
      <section className="panel">
        <h2>{en ? 'About' : 'Sobre'}</h2>
        <BaseInfo base={base} />
        <p>
          {en
            ? 'Personal tool to plan and compare Ornn\'s item purchase order (tank/support) in League of Legends: Wild Rift. It does not interact with the game in any way.'
            : 'Ferramenta pessoal para planejar e comparar a ordem de compra de itens do Ornn (tank/suporte) no League of Legends: Wild Rift. Não interage com o jogo de forma nenhuma.'}
        </p>
        <h3>{en ? 'Data credits' : 'Créditos dos dados'}</h3>
        <p>
          {en
            ? <>The item catalog (in Portuguese) was transcribed from screenshots of the game's own shop on patch 7.3, and so were the icons; the changes of later patches without screenshots come from the official patch notes (docs/patches/). Item names and passive texts stay in Portuguese, as in the shop. The price-per-stat and static gold efficiency methodology comes from {LINK}, MIT License — Copyright (c) 2024 changchiyou; full notice in {LICENSE}.</>
            : <>O catálogo de itens (em português) foi transcrito de capturas da loja do próprio jogo no patch 7.3, assim como os ícones; as mudanças dos patches seguintes sem prints vêm das notas de patch oficiais (docs/patches/). A metodologia de preço por status e de eficiência de ouro estática vem do projeto {LINK}, licença MIT — Copyright (c) 2024 changchiyou; o aviso completo está em {LICENSE}.</>}
        </p>
        <p>{en ? 'Ornn base stats and Living Forge: wiki.leagueoflegends.com/en-us/WR:Ornn.' : 'Status base do Ornn e da passiva Forja Viva: wiki.leagueoflegends.com/en-us/WR:Ornn.'}</p>
        <p>{en ? 'Item icons and texts: Riot Games (League of Legends: Wild Rift), cropped from the shop screenshots. Stat icons are original drawings in the game\'s colors.' : 'Ícones e textos dos itens: Riot Games (League of Legends: Wild Rift), recortados das capturas da loja. Os ícones de status são desenhos próprios nas cores do jogo.'}</p>
        <h3>{en ? 'Approximations' : 'Aproximações'}</h3>
        <ul>
          {en ? (
            <>
              <li><strong>XP per level table</strong>: an estimate (first 15 levels of the LoL PC curve), editable in Admin.</li>
              <li>Only passives that change stats are modeled as numbers (“Counted in the calculation” on each item); damage, healing and shield effects are text only.</li>
              <li><strong>Conditional</strong> effects (stacks in combat, low health, mana charge) can be switched on or off for each purchase.</li>
              <li>Evolving items (e.g. Aproximação Invernal → Fimbulwinter) can be counted in either state for each purchase.</li>
              <li>Adaptive stats (e.g. Grevas Vorazes) are modeled as Attack Damage, which is what Ornn gets.</li>
              <li>Purchase time only considers accumulated gold (it does not model going back to base). The build options “assume half / smaller items bought” buy each item's missing components first, as gold allows.</li>
              <li>Stats depend only on the items held, never on purchase order: conversions (e.g. Mana → Health) read the final value of their source, Living Forge multiplies flat bonus and continuous % of bonus passives (e.g. Duplaguarda); % of total passives (e.g. Manto da Aurora) read the total and are not amplified by the Forge; activation order does not matter (fitted to 8 values measured in game). Click a timeline row to see the breakdown.</li>
            </>
          ) : (
            <>
              <li><strong>Tabela de XP por nível</strong>: estimativa (primeiros 15 níveis da curva do LoL de PC), editável no Admin.</li>
              <li>Só as passivas que alteram status foram modeladas em números (“Considerado no cálculo” em cada item); efeitos de dano, cura e escudo aparecem só como texto.</li>
              <li>Efeitos <strong>condicionais</strong> (acúmulos em combate, vida baixa, carga de mana) podem ser ligados ou desligados em cada compra.</li>
              <li>Itens que evoluem (ex.: Aproximação Invernal → Fimbulwinter) podem ser contados em qualquer dos dois estados em cada compra.</li>
              <li>Status adaptativos (ex.: Grevas Vorazes) foram modelados como Dano de Ataque, que é o que o Ornn recebe.</li>
              <li>O tempo de compra considera apenas o ouro acumulado (não modela a volta à base). As opções da build “supor meios itens / itens menores comprados” compram antes os componentes que faltam de cada item, conforme o ouro permite.</li>
              <li>Os status dependem só dos itens que você tem, nunca da ordem de compra: conversões (ex.: Mana → Vida) leem o valor final do status de origem, a Forja Viva multiplica o adicional plano e o ganho das passivas contínuas de % do adicional (ex.: Duplaguarda); as passivas de % do total (ex.: Manto da Aurora) leem o total e não são amplificadas pela Forja; a ordem de ativação não importa (regra ajustada a 8 valores medidos no jogo). O detalhamento aparece ao clicar numa linha da linha do tempo.</li>
            </>
          )}
        </ul>
      </section>
    </div>
  );
}
