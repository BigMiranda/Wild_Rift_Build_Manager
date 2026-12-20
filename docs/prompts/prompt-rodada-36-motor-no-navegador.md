# Rodada 36 — O motor da Arena no navegador

> Prompt para o Claude Code, no branch `main`. Pode rodar em paralelo às rodadas 33 a 35: não mexe nas regras, só
> separa e compila. Leia o `CLAUDE.md`, a Parte 0 do `docs/prompts/prompt-rodada-26-site-dinamico.md` (a opção B,
> "núcleo no navegador") e a `docs/proposta-site-enxuto.md`.
>
> **Execute em sequência, sem parar.** Commit por parte (sem push), testes limpos; registre em `docs/rodada-36.md`.

## Por que
A caixa vai para o **GitHub Pages**, que não tem servidor. A Arena, a leitura das guias com luta e a dificuldade (Rodada
35) só existem no site se o motor rodar **no navegador do visitante**. O usuário aceitou isso (20/12): o motor é
determinístico, e uma luta é leve.

## Parte 1 — O núcleo sem Spring
- **Um módulo `nucleo`** (Maven, Java 11), separado, com só o que uma luta precisa:
  - o motor de status (`engine/`);
  - a luta (`arena/` e `arena/fight`);
  - o cérebro (Tático, planos, a rede `NeuralPolicy`, níveis);
  - a leitura de guia.

  **Sem** Spring, JDBC, Jackson nem leitura de YAML.
- **Ele recebe tudo pronto num JSON:** o catálogo, as fichas, os seeds de luta, as IAs (a última versão aceita de cada
  campeão, e as de classe) e o pedido da luta. O app local passa a chamar o núcleo do mesmo jeito, para os dois usarem
  o mesmo código.
- **Os testes de hoje passam iguais,** inclusive as lutas de referência gravadas.

## Parte 2 — Compilar para o navegador e conferir
- **Compile o núcleo com o TeaVM,** para JavaScript ou WebAssembly, num Web Worker. O TeaVM é dependência **só de
  build**, no módulo à parte. Registre como exceção pedida pelo usuário.
- **A conferência, no seed do doc:**
  - a mesma luta no Java e no navegador dá o **mesmo resultado**, nas lutas de referência;
  - o tamanho baixado, comprimido;
  - o tempo de uma luta de 30 s no desktop e num celular médio, contra o Java;
  - a memória.
- **Critérios:**
  - resultado idêntico às lutas de referência;
  - até 15 MB comprimido;
  - até 3x o tempo do Java.
- **Se o resultado não bater,** procure a causa antes de afrouxar. Funções como `exp`, `tanh` e `pow` podem diferir na
  última casa entre o Java e o navegador. Se for isso, troque por versões próprias e determinísticas no núcleo (as duas
  pontas passam a usar a mesma) e **regrave as lutas de referência de propósito**, com o doc dizendo por quê.
- **Se não passar no tamanho ou no tempo:** registre, e a Arena fica fora da primeira versão da caixa. A caixa não
  depende desta rodada para sair.

## Parte 3 — O que a caixa chama
Uma API pequena em JS (`frontend/src/caixa/motor.js`):
- `lutar(pedido)`;
- `lerGuia(guia, partida)` (já existe em JS; confira a paridade);
- `medirSaida(saida, adversario, nivel)`.

Cada uma roda no Worker, com progresso e cancelar. Mais o teste de paridade com o Java nas fixtures.

## Parte 4 — Fechamento
- **O doc traz:** as medidas e a decisão.
- 🎯 **Testes:**
  - a paridade Java × navegador nas lutas de referência;
  - o núcleo sem nenhuma classe do Spring (um teste que procura).
- O `CLAUDE.md` atualizado; a linha desta rodada na `fila-domingo.md`.

## Restrições
- **Java 11 no app.** O TeaVM só no build do módulo à parte.
- Nada novo em tempo de execução no app local.
- Sem push.
