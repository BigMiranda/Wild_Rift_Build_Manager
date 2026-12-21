# Rodada 34 — A guia no centro (em andamento)

Prompt: `docs/prompts/prompt-rodada-34-guias-no-centro.md`. Começou em 20/12/2026, às 21:03.

## O que foi feito (parcial: o uso do dia acabou no meio da rodada)

**Parte 1, as saídas e as notas:**
- Schema v51: `build_guide.saidas` e `build_guide.notas`.
- `Guide.Exit` e `Guide.Rule`. Uma folha `saida` aponta para uma saída. `Guide.exitsOn` dá as saídas do caminho, e
  `Guide.derivedExits` lê os caminhos de uma guia antiga como saídas sem nota.
- `GuideStars`: de 0,0 a 5,0, em passos de 0,1, pela régua do seed `guias_7_3h.yml` (EST: 0 pontos = 0 estrelas,
  80 pontos = 5). A confiança fica ao lado da nota.
- O aviso "pelo simulador (ainda não confere com o real)" aparece enquanto o veredito da calibração for "não acompanha".
- A leitura devolve `saidas`, ordenadas pela nota no contexto (`qualidades.por_perfil`, quando tiver sido medida).
- Na tela: os cartões das saídas (`components/guide/ExitCards.jsx`), a nota do usuário por saída e pela guia, a saída
  da vez acesa, e "Nova saída deste caminho".

**Parte 2, as condições por campeão e os grupos:**
- Tipos novos de condição: `adversario_campeao`, `inimigos_campeao`, `aliado_campeao` (uma lista: qualquer um deles),
  `grupo`, `inimigos_grupo` e `aliados_grupo`.
- A biblioteca de grupos (tabela `guia_grupo`, `GuideGroupService`, `/api/guides/grupos`,
  `components/guide/GroupLibrary.jsx`). "Gerar os grupos da IA" monta um grupo por rótulo do perfil de rota e tipo de
  dano, com o motivo medido.
- A leitura explica a condição (`Guide.explain`/`why`, `Reading.porque`).
- O espelho JS e a fixture `frontend/test/guia-campeoes.json` são verificados pelos dois lados.

**Parte 3, as regras táticas (parcial):**
- O plano `punir_recurso` (recurso `punir`): espera o avanço ou o salto do adversário, ou o Flash, ficar em recarga, e
  entra.
- Ele está marcado `so_em_regras`: nunca vira estilo candidato, então os estilos e os perfis da Rodada 28 não mudam.
- A Arena lê uma saída (`Slot.guideExit`, senão a melhor da partida): a build dela e o plano das regras no minuto da
  luta.
- O "Como jogar" mostra as regras da saída.

**Falta:**
- o teste do "punir o recurso" na Arena, e a partida simulada seguir as regras;
- as Partes 4 a 8: as qualidades medidas, a campanha de guias, a prova do Ornn, a guia nas partidas reais, e o
  fechamento com a suíte inteira.

Testes: as classes das guias, dos planos e dos estilos passaram. `npm test` deu 69 testes, 0 falhas, e o build passou.
A fixture `guia-forma.json` foi gerada de novo, porque o nó ganhou o campo `exit`.
