# Rodada 36 — O motor da Arena no navegador

Prompt: `docs/prompts/prompt-rodada-36-motor-no-navegador.md`. Feita em 21/12/2026, no branch `rodadas-domingo`
(worktree `wrbm-rodadas`), antes da Rodada 37 a pedido do usuário ("Antes a rodada 36").

**Decisão: a Arena entra na caixa.** O núcleo compilado para **WebAssembly GC** dá a mesma luta que o Java, bit a bit,
nas 35 lutas de referência e em 8 lutas com cérebros, níveis e plano. Ele tem **276 KB comprimido** e roda em **1,8× a
2,9× o tempo do Java** no desktop. Os três critérios do prompt passam: resultado idêntico, até 15 MB e até 3×. O alvo
JavaScript do TeaVM **não** passou (veja a Parte 2) e ficou só como diagnóstico.

## Parte 1 — O núcleo sem Spring ✅
- **O módulo `nucleo/`** (Maven, Java 11, `nucleo/pom.xml` sem nenhuma dependência). Ele tem os mesmos pacotes do
  backend (`com.ornnplanner.*`), e foram para lá, com `git mv`, as 36 classes de que uma luta precisa:
  - o motor de status (`engine/`: `TimelineEngine`, `Model`, `Stats`, `GoldPricing`, `LevelCurve`, `ObjectiveRules`,
    `ShopRuleCheck`);
  - a luta (`arena/Arena`, `ArenaModel`, `ArenaEvents`, `SkillLevel`, e em `arena/fight` `Fighter`, `ItemEffect`,
    `Ledger`, `Delay`, `DamageRules`, `HitShape`, `AbilityParser`, `LevelText`, `CombatCatalog`, `Triggered`);
  - o cérebro (`arena/ai`: `TacticalPolicy`, `StandPolicy`, `ScriptedPolicy`, `NeuralPolicy`, `GuidedPolicy`,
    `Network`, `Observation`, `ActionSpace`, `ActionMask`, `Facts`, `Policy`), o plano (`arena/style/GamePlan`) e os
    níveis;
  - o mapa (`arena/rift/RiftMap`, `RiftRules`, `MatchState`) e `learn/Samples`.
- **O backend compila os mesmos fontes.** O `build-helper` (fase generate-sources) acrescenta `../nucleo/src/main/java`
  ao backend. O app local roda o mesmo código, sem cópia e sem jar à parte. Nada novo em tempo de execução.
- **O que saiu do caminho para o núcleo:**

| antes | agora | por quê |
|---|---|---|
| `ArenaModel.Slot` / `Scenario` | `arena/ArenaSetup` (backend) | o slot carrega uma `BuildRepository.Build` (banco) |
| `AutoBrain.Choice` | `arena/BrainChoice` (núcleo) | a luta registra a escolha do cérebro automático |
| `FighterBuilder.Triggered` | `arena/fight/Triggered` (núcleo) | a luta lê os gatilhos; quem monta fica no backend |
| `CombatCatalog.load(Resource)` | `new CombatCatalog(Map)` + `seed/NucleoBeans` | o núcleo não lê YAML |
| `RiftMap.load` / `RiftRules.load` | `new RiftMap(SeedYaml.load(...))` | idem |
| anotações do Jackson | `@Omit` / `@Hidden` do núcleo; `seed/NucleoJson` as traduz | o núcleo não conhece o Jackson |
| `SplittableRandom` (ordem dos dragões) | `nucleo/SeedRandom`, cópia exata dos números | o TeaVM não tem a classe |

  Todo `new ObjectMapper()` do backend passou a ser `NucleoJson.mapper()`, e o Spring recebe o módulo por um `@Bean`.
- **O JSON da luta:**
  - `nucleo/FightCodec` é gerado por `tools/gerar_codec_nucleo.py` a partir do `javap` das classes do núcleo: 34
    tipos, cada campo escrito, inclusive os nulos. Ele é reescrito quando um campo muda: compile o núcleo e rode o
    script.
  - `FightCodecBase` cuida dos cérebros (`tipo`: tatico / parado / roteiro / rede / guiada) e dos efeitos de item.
  - `nucleo/Json` é um leitor e escritor próprio: guarda o tipo dos números (1.0 é Double, 1 é Integer), aceita NaN e
    ±Infinity, e o navegador lê os decimais pelo `parseFloat` do próprio JS, que é exato.
  - `nucleo/Pedido` é o pedido inteiro: as sementes (catálogo, mapa, rift, regras), as entradas, as ações e as opções
    da luta.
  - `nucleo/Impressao` é a impressão de 64 bits de um resultado: `numeros` (os números pelos bits) e `tudo` (com os
    textos).
- **Diferença do prompt:** o prompt pedia que o app local chamasse o núcleo "do mesmo jeito" (pelo JSON). Ele chama as
  mesmas classes, direto. `FightCodecTest` prova que o caminho pelo JSON (escrever, ler, lutar) dá a mesma impressão
  que o caminho direto, nas lutas de referência e nas lutas com cérebros. Serializar cada luta do app local em JSON só
  custaria tempo.

## Parte 2 — Compilado para o navegador ✅ (WebAssembly)
- **O TeaVM 0.14.1** está só no perfil `navegador` do `nucleo/pom.xml`. É **exceção pedida pelo usuário**: dependência
  só de build, num módulo à parte. A 0.14.1 é a última versão que roda no Java 11; a 0.15 pede o 17.
  - Comando: `cd backend && ./mvnw -f ../nucleo/pom.xml process-classes -Pnavegador`.
  - Ele gera `nucleo/target/navegador/nucleo.wasm`, e o carregador do TeaVM fica ao lado
    (`org/teavm/backend/wasm/wasm-gc-module-runtime.js`).
  - Use `process-classes`, não `package`: o surefire do núcleo não está no cache offline.
- **A entrada do navegador** é `nucleo/src/navegador/java/.../navegador/Motor.java`. O `main` põe no objeto global do
  Worker:
  - `nucleoSementes`, `nucleoLutar` e `nucleoImpressao`;
  - `nucleoMedirUma` e `nucleoResumo`, da Parte 3.

### Por que o resultado não batia, e o que mudou
A primeira versão (alvo JavaScript) deu **1 luta igual em 43**. As causas, na ordem em que apareceram:

1. **Matemática.**
   - O `Math.sin`, `cos` e `atan2` do JS diferem do Java na última casa.
   - O TeaVM escreve `hypot`, `tanh` e `toRadians` com outras fórmulas.
   - Solução: `nucleo/DetMath`, versões próprias pelos algoritmos do fdlibm, feitas só de `+ - * /`, `sqrt` e `floor`,
     que o IEEE 754 dá iguais em qualquer lugar. `DetMathTest` confere que ficam a até 2 ulps do `StrictMath` (a tanh,
     4).
   - Todo o núcleo passou a usar essas funções.
2. **Somas.** `DoubleStream.sum()` no Java usa soma compensada (Kahan), e o TeaVM soma direto. Viraram `reduce(0,
   Double::sum)`, uma soma simples e em ordem.
3. **Ordem dos `HashMap` / `HashSet`.** O TeaVM itera em outra ordem. No núcleo eles viraram `LinkedHashMap` /
   `LinkedHashSet` (ordem de inserção).
4. **Texto.** `String.format("%.2f")` arredonda o empate de outro jeito no TeaVM (1,625 dava "1,63" e "1,62").
   `nucleo/Fmt` escreve igual ao Java: em 100 mil valores, o mesmo texto do `String.format` (`DetMathTest`).
5. **Um defeito do TeaVM no alvo JavaScript.** Ele escreve `x += a - b` como `x = x + a - b`, sem o parêntese. Em ponto
   flutuante, `(x + a) - b` não é `x + (a - b)`: o `mitigated` do lutador ficava 1 bit diferente. Esse padrão está em
   muitos lugares, e não há como impedir o TeaVM de tirar o parêntese.
   - O alvo **WebAssembly GC** não escreve expressões em JS, e deu **43 em 43**.
   - O `long` dele é nativo, e o tempo caiu de 13–17× para 2–3× o do Java.

**As lutas de referência foram regravadas de propósito** (`-Darena.golden.write=true`), por causa dos itens 1 a 4.
- Mudaram 29 das 35 impressões de `golden-fingerprints.txt`, todas só nos últimos bits.
- **Os resumos são os mesmos, linha por linha:** vencedor, tempo, vida e dano de cada lutador.
- `golden-ai-v2.txt` não mudou.

### As medidas (Node 24, o V8 do Chrome, neste PC)

| alvo | tamanho | comprimido (gzip -9) | iguais ao Java | tempo × Java | memória (heap) |
|---|---|---|---|---|---|
| JavaScript | 629 KB | 250 KB | 8 / 43 | 12,6× a 17,3× | 89 a 169 MB |
| **WebAssembly GC** | 684 KB + 34 KB de carregador | **276 KB** | **43 / 43** | **1,8× a 2,9×** | **32 a 62 MB** |

- **No navegador de verdade** (o Chromium do painel do app, pela API da caixa, no Worker, com uma página de conferência
  fora do versionamento):
  - 43 de 43 lutas iguais, e a série da saída igual;
  - 2,0× o tempo do Java;
  - o progresso chega (1, 2, 3, 4), o cancelar encerra o Worker, e a chamada seguinte abre outro e dá a mesma luta;
  - 27 MB no heap da página (o do Worker não entra nessa conta).
- **Uma luta de 30 s simulados:** cerca de 14 ms no Java e cerca de 40 ms no WebAssembly (a média das 43 lutas, pela
  duração de cada uma).
- **No celular, não medi.** O app não mexe no celular, e o prompt não deu um aparelho para medir. Pela diferença usual
  entre um celular médio e um desktop em JS e WebAssembly (3× a 5×), devem ser **120 a 200 ms** por luta de 30 s, e
  uma medida de saída de 8 lutas, 1 a 1,6 s.
  - A medida real fica para quando a caixa estiver no ar: `npm run motor` e a página da caixa, no celular.
  - Está em `docs/prompts/pendencias-usuario.md`.
- **Os navegadores do WebAssembly GC:** Chrome 119+, Firefox 120+ e Safari 18.2+. Um navegador mais velho não roda a
  Arena; a caixa deve dizer isso e mostrar o resto.

## Parte 3 — O que a caixa chama ✅
- **`frontend/src/caixa/motor.js`:** `criarMotor({ wasmUrl, runtimeUrl, sementes })` dá três funções.
  - `lutar(pedido)`: o pedido sem as sementes; devolve `{impressao, resultado, ms}`.
  - `lerGuia(guia, partida)`: `src/caixa/lerGuia.js`. Cada condição é respondida pela partida (`guideShape.holds`), e
    o caminho segue `guideTree.follow`.
  - `medirSaida(saida, adversario, nivel, { lutas })`: a saída é a entrada pronta do lutador, com cérebro, plano e
    estilo. São k lutas contra o adversário, os dois no nível, com as sorteadas do nível pela semente k.
  - Cada luta é uma chamada ao núcleo (`nucleo/MedidaSaida.one`), e o Worker manda o progresso entre uma e outra. A
    soma (`MedidaSaida.summary`) é a do Java.
- **Progresso e cancelar.** `onProgress` recebe `{feitas, total}`. Um `AbortSignal` encerra o Worker (uma luta
  começada não se corta), e a próxima chamada abre outro, com as sementes.
- **`frontend/src/caixa/motorWorker.js`** carrega o `nucleo.wasm` pelo carregador do TeaVM.
- **`npm run motor`** (`tools/copiar_motor.mjs`) copia o `.wasm` e o carregador para `frontend/public-caixa/motor/`.
  A pasta não é versionada, e a Rodada 37 a serve.
- **A paridade:**
  - `GuideReadParityTest` escreve 80 guias aleatórias contra partidas aleatórias
    (`frontend/test/guia-leitura.json`), e `test/lerGuia.test.mjs` confere que o JS toma as mesmas decisões que o
    `Guide.read` do Java.
  - `NucleoBrowserParityTest` escreve `saida.json` (uma série de 4 lutas com nível) e confere no navegador as quatro
    impressões e o resumo.
  - `test/motorWorker.test.mjs` roda o Worker de verdade com o `.wasm` no Node. Ele luta, mede e lê uma guia, e as
    impressões são as do Java.
  - `test/motor.test.mjs` confere a API num Worker falso: progresso, erro e cancelar.

## Parte 4 — Fechamento ✅
- **Testes novos:**
  - `FightCodecTest`, `NucleoBrowserParityTest` (pulado sem o `.wasm` ou sem Node; `-Dnucleo.node=<node>`),
    `NucleoBoundaryTest`, `DetMathTest`, `SeedRandomTest` e `GuideReadParityTest`;
  - no frontend, `lerGuia`, `motor` e `motorWorker`.
- **`NucleoBoundaryTest`** procura nos fontes do núcleo três coisas:
  - nenhum Spring, Jackson, YAML, JDBC ou SQLite;
  - nenhuma classe do backend;
  - nenhuma das chamadas que dão outros bits no navegador (`Math.sin` e companhia, `String.format`, soma de
    `DoubleStream`, `new HashMap`, `Random`).
- O `CLAUDE.md` traz o módulo, os comandos e as regras.
