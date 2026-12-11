# Rodada 26 — Site público dinâmico: leve no servidor, pesado no computador do visitante

> Prompt para o Claude Code, no branch `main`, **depois da Rodada 25** (as fichas e a calibração corrigidas), para que o site já saia com as IAs da liga, as Guias
> e as fichas novas. Este prompt se chamava "Rodada 24" na fila antiga; a Rodada 24 do repositório é a das partidas
> reais, outra coisa.
> Leia o `CLAUDE.md` e os docs das rodadas 8, 11 e 11b. Eles têm o perfil `publico`, a `PublicApi`, os limites, o
> `ComputeGuard`, o `Dockerfile` e o site estático.
>
> **Execute em sequência, sem parar.** Commit por parte (sem push), testes limpos; registre em `docs/rodada-26.md`.
> **Não publique nada:** prepare para o usuário subir.

## O que o usuário quer
Uma versão pública **dinâmica**, mais rica que o site estático, só com o que é **útil e simples de usar**:
- as super abas **Builds** e **Build** inteiras (lista, pastas, loja, sequência, gráfico, status, comparar itens e
  runas, runas e feitiços, habilidades);
- as **Guias** (Rodada 22) em destaque: o núcleo, os ramos e o relatório da guia, que são o principal conteúdo do
  site;
- a **Arena**, sem treino de IA: só o uso das melhores IAs pelo Automático;
- mais adiante, o **Draft e partida** (prompt 26.b).

O servidor não pode ser forçado. Os recursos pesados ficam disponíveis, mas **rodam no computador do visitante**:
- Simulações: Laboratório, Partida, Calculadora, Descoberta de Builds e Atlas;
- Relatórios: Efetividade, Ouro efetivo medido, Ranking da Efetividade e outros que você julgar pesados (meça).

Se o visitante não atinge o mínimo de recursos, esses aparecem **bloqueados**, com o aviso: "este recurso usa o seu
próprio computador para os cálculos".

## Parte 0 — Decisão técnica medida (antes de construir)
Para rodar o cálculo pesado no computador do visitante, há dois caminhos. Faça um teste curto de cada um (no máximo
algumas horas no total), meça e registre a decisão.

**A. Ajudante local** (garantido):
- **O que é:** o próprio app em um perfil `ajudante`, que só expõe os endpoints de cálculo, não guarda nada do
  visitante no disco além de cache e escuta só em `127.0.0.1`.
- **Como chega ao visitante:** um instalador com o Java embutido (`jpackage`, do próprio JDK, sem dependência nova),
  para Windows, primeiro, e macOS/Linux, se der.
- **Como o site conversa com ele:** fetch para `http://127.0.0.1:<porta>`. Exige:
  - CORS restrito à origem do site;
  - o cabeçalho de acesso à rede local do Chrome (`Access-Control-Allow-Private-Network`, e o pedido de permissão de
    rede local das versões novas). Confira na documentação atual;
  - um aperto de mão com versão e patch, para recusar ajudante desatualizado.
- **Limite:** não serve no celular.

**B. Núcleo no navegador** (a medir):
- **O que é:** compilar o motor (`engine/` e `arena/fight`, sem Spring, JDBC nem Jackson) para JavaScript ou
  WebAssembly com o TeaVM, rodando num Web Worker.
- **Custo:** exige separar um módulo "núcleo" que recebe os dados prontos (o JSON do catálogo e das fichas, como o site
  estático já gera) em vez de ler o banco e os YAML.
- **Teste:** uma luta da Arena de 30 s, dentro e fora do navegador. Meça:
  - o tamanho baixado;
  - o tempo no desktop e num celular médio;
  - se o resultado bate com o golden.
- **Critério para adotar** (no seed do doc, ajustável):
  - até 15 MB comprimido;
  - até 3x o tempo da JVM;
  - resultado idêntico ao golden.
- O TeaVM é dependência só de build, num módulo à parte. O app local não ganha dependência em tempo de execução.
  Registre isso como exceção pedida.

**Decisão esperada:**
- a **A** para os recursos pesados (Descoberta, Atlas, Calculadora, Partida, Efetividade completa e campanhas);
- a **B** só se passar no critério, e então para a Arena e os cálculos curtos, que tiram carga do servidor e
  funcionam no celular.
- Sem a B, a Arena roda no servidor com os limites da Rodada 11.

## Parte 1 — Mapa de recursos: onde cada um roda
Uma tabela no doc e no código (um único `capacidades.js` / `PublicApi`). Para cada sub aba, ela diz:
- **servidor** (leve, com limite);
- **visitante** (ajudante ou navegador);
- **bloqueado no público**: Admin, treino de IA e edição de catálogo.

Base inicial:
- **No servidor:** catálogo, linha do tempo, ficha, relevância, ouro efetivo estimado, comparador rápido, comparar
  runas, habilidades, Efetividade Básica por chave (como na Rodada 11) e a Arena (se a B não passar).
- **No visitante:**
  - Simulações: Laboratório, Partida, Calculadora, Descoberta e Atlas;
  - Relatórios: Efetividade (testes e completo), Ouro efetivo medido e Ranking.
- **Meça cada endpoint** (tempo médio e máximo) contra o limite do `ComputeGuard`. O que passar de 1 s em média vai
  para o visitante.

## Parte 2 — Detectar o computador do visitante e bloquear com aviso
- **Com o ajudante:**
  - o site procura o ajudante na porta;
  - lê a versão, o patch, os núcleos e a memória que ele informa;
  - roda um teste de 1 a 2 s (uma luta curta).
- **Com o núcleo no navegador:**
  - `navigator.hardwareConcurrency` e `navigator.deviceMemory` (quando existirem);
  - o mesmo teste curto num Worker.
- **Mínimos no seed** (ex.: 4 núcleos, 4 GB, teste abaixo de X s). Cada recurso pesado declara o seu mínimo e o tempo
  estimado nesse computador. Ex.: "Descoberta deste campeão: ~25 min aqui".
- **Bloqueado:** o recurso aparece no menu com um cadeado e o aviso "Este recurso usa o seu próprio computador para os
  cálculos". Embaixo:
  - **sem ajudante:** o botão "Baixar o ajudante (Windows)" e o passo a passo;
  - **abaixo do mínimo:** "o seu computador está abaixo do mínimo (X núcleos / Y GB / teste em Z s)";
  - **celular:** "disponível no computador".
- Os resultados calculados no visitante ficam **no navegador** dele (IndexedDB, com `try/catch`), como as builds dos
  visitantes da Rodada 11. Ele pode exportar e importar e compartilhar por link/arquivo. Nada pesado volta ao servidor.

## Parte 3 — O servidor leve
- **Perfil `publico` estendido:** Builds e Build inteiros para o visitante.
  - As builds do visitante ficam no navegador.
  - As **builds do site** (as meta, as públicas e as descobertas pelas campanhas do usuário) vêm da base exportada,
    sem as privadas: o teste de vazamento da Rodada 11b continua valendo.
  - **As partidas reais do usuário nunca saem** (Rodadas 21.e e 24): `partida_importada*`, `partida_anotacao`,
    `calibracao_real`, `vitoria_modelo`, as pastas de `capturas/` e qualquer link de perfil ou nome de jogador. O que
    o site pode mostrar delas é só o agregado que o usuário liberar (ex.: "a simulação acompanha o real: Spearman X
    em N partidas"), sem partida nenhuma.
- **Arena no servidor** (se a B não passar):
  - só o Automático com as IAs exportadas, sem treino nem gravação de histórico;
  - até 30 s simulados e 2v2;
  - **cache por impressão do cenário:** a mesma luta não roda duas vezes; o replay sai do cache.
- **Limites da Rodada 11** revistos com as medidas da Parte 1. Some um **orçamento diário de CPU** do servidor
  (configurável): passou, a Arena do servidor dá a mensagem e oferece rodar no visitante.
- **Hospedagem:** o `Dockerfile` atualizado e um doc com o que o servidor precisa (CPU, memória, disco medidos com
  10 visitantes simultâneos simulados). Também:
  - como subir numa VPS pequena: HTTPS, domínio e atualização a cada patch, pelo `publicar_site.py` adaptado;
  - os custos em aberto para o usuário decidir; não escolha provedor por ele.
- **O site estático da Rodada 11b continua** como alternativa sem servidor. A mesma exportação alimenta os dois.

## Parte 4 — Experiência
- O mesmo frontend com `VITE_PUBLIC=1`, sem Admin.
- Celular em retrato e paisagem conferidos (390 × 844, 844 × 390, 1920 × 1080).
- Um selo discreto em cada recurso, para o visitante entender por que um é instantâneo e outro demora:
  - "calculado no servidor";
  - "calculado no seu computador";
  - "pré-calculado".

## Testes
- Nenhuma rota pesada responde no servidor público (404).
- O ajudante recusa origem diferente da do site e escuta só em `127.0.0.1`.
- O bloqueio aparece sem ajudante e some com ele (ajudante falso no teste).
- Se a B for adotada, a paridade da luta no navegador com o golden.
- O teste de vazamento de builds privadas, estendido às tabelas e pastas das partidas reais.

## Restrições
- Java 11 / Spring Boot 2.7.
- Sem dependência nova em tempo de execução. O TeaVM, se adotado, só no build de um módulo à parte; o `jpackage` é do
  JDK.
- O app local continua igual.
- Textos em pt e en.
