// Rodada 36: a guide read in a match, in the browser: each condition answered by the match (guideShape.holds, the
// mirror of Guide.holds), the way through each fork by guideTree.follow. The decisions are the ones Guide.read takes
// (backend GuideReadParityTest writes frontend/test/guia-leitura.json; frontend/test/lerGuia.test.mjs reads it).
import { holds } from '../guideShape.js';
import { choicesOf, follow } from '../guideTree.js';

/**
 * The decisions a match takes through a guide, and the conditions that held on its way. `nodes`: the guide's tree (every
 * condition with an id); `ctx`: the match as guideShape.holds reads it ({ enemies, laneOpponent, allies, purpose, ... }).
 */
export function lerGuia(nodes, ctx) {
  const answers = {};
  const visit = (list) => (list ?? []).forEach((n) => {
    if (n?.kind !== 'condicao') return;
    answers[n.id] = holds(n.cond, ctx);
    visit(n.then);
    visit(n.otherwise);
  });
  visit(nodes);
  const { steps, when } = follow(nodes, choicesOf(nodes, answers));
  return { decisoes: steps, condicoes: when };
}
