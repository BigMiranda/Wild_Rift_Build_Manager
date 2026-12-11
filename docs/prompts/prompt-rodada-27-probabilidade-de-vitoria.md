# Rodada 27 — Probabilidade de vitória e o valor de cada decisão (WPA), com experimentos controlados

> Prompt para o Claude Code, no branch `main`, **depois da Rodada 25** (a calibração com as partidas reais). Leia o
> `CLAUDE.md` e os docs das rodadas 10 (partida simulada), 21, 21.b, 24 e 25. Este prompt se chamava "21.e" na fila
> antiga; a 21.e do repositório é o coletor do celular, outra coisa.
>
> **Execute em sequência, sem parar.** Commit por parte (sem push), testes limpos; registre em `docs/rodada-27.md`.

## De onde vem a ideia
A tese de mestrado de Perttu Jalovaara (xPetu), *Win probability estimation for strategic decision-making in esports*
(Aalto, 2024), em resumo:
- **o modelo:** uma rede estima a **probabilidade de vitória w(x)** de um estado da partida, a partir de ouro, nível,
  KDA, dano, posição, objetivos e torres;
- **a medida da decisão:** o valor de uma decisão (ex.: o 1º item) é o **WPA**, ΔW = w(depois) − w(quando a decisão
  entra), médio sobre os casos;
- **o viés:** a taxa de vitória crua engana por viés de seleção. Item comprado quando já se está ganhando "parece"
  forte. Ele mede isso pelo W médio no momento da compra;
- **o resultado:** o melhor 1º item do Shen muda com o tipo de dano do adversário de rota.
- **Os limites que ele mesmo aponta:**
  - dados reais têm viés de seleção, que ele só reduz, não elimina;
  - amostras pequenas por célula;
  - só o 1º item, porque a combinatória das builds é enorme.

**A vantagem deste projeto:** ele tem um **simulador**. Aqui dá para fazer o que a tese não pode: **bifurcar o mesmo
estado** e jogar com o item A e com o item B. É um **experimento controlado**, sem viés de seleção. O que falta é o
w(x).

## Parte 1 — O modelo de probabilidade de vitória w(x)
- **Dados:** a `amostra_partida` da 21.b (partidas simuladas inteiras). Amostre **um estado por intervalo de 5 min**
  por partida, como a tese, para reduzir a correlação.
  - **Características**, as mesmas que o leitor de prints (Rodada 23) vai conseguir ler de uma partida real:
    - por jogador: ouro, nível, KDA, itens resumidos em status totais (não por nome), vivo ou morto e tempo para
      renascer;
    - por time: torres, placas, dragões e alma, Arauto, Barão e Ancião ativos;
    - o relógio.
- **Modelo:** comece por regressão logística regularizada e por um gradient boosting pequeno (sem dependência nova,
  como na 21.b). Use a `Network` existente só se ganhar.
- **Avaliação:**
  - acurácia por intervalo de tempo;
  - **ECE** (erro de calibração esperado, 20 faixas);
  - **diagrama de confiabilidade** (previsto × observado);
  - metade das partidas separada para teste.
  - Registre os números ao lado dos da tese (acurácia 75,9%, ECE 0,90% em dados reais do LoL de PC) só como
    referência. Os dados são outros.
- **Calibração com a realidade:** as partidas reais já existem (Rodada 24): cada uma tem a curva de ouro minuto a
  minuto (`graficos.ouro`), a de EXP, o resultado e o tipo. Com elas:
  - um **w real mínimo**, só com o que a curva dá (diferença de ouro e minuto), ajustado nas partidas reais com
    validação por partida (deixe uma partida inteira de fora, nunca um minuto dela). É o análogo direto da tese,
    pequeno: registre o intervalo de confiança, não só a média;
  - o **w do simulador** (o desta parte) aplicado aos mesmos estados reais, reduzido às mesmas características: o ECE
    e o diagrama de confiabilidade dele no real, ao lado do w real mínimo;
  - o ajuste final de calibração (ex.: Platt ou isotônica) só se o ECE real ficar ruim, e avaliado em partidas que
    não entraram no ajuste;
  - com poucas partidas por faixa, junte faixas e diga quantas partidas há em cada uma.

## Parte 2 — WPA por experimento controlado (bifurcação)
- **Bifurcar:** a partir de um estado salvo da partida simulada (minuto, ouro, itens de todos), crie N cópias que
  diferem **só** na decisão: o item comprado, a bota, a runa, o estilo de rota ou o objetivo disputado. Jogue cada
  cópia com várias sementes.
- **Duas medidas:**
  - o **WPA** curto: w(estado k minutos depois) − w(no momento da decisão), sem esperar o fim;
  - a vitória real da cópia, quando der para rodar até o fim.
  - Use as duas e mostre a concordância entre elas.
- **Viés zero por construção:** como as cópias partem do mesmo estado, o W inicial é igual para todas. Registre isso
  como a diferença para a tese.
- **Onde usar:**
  - **o 1º item** (como a tese) e depois **a próxima decisão de compra** em cada ponto da guia (Rodada 22). O WPA vira
    uma medida a mais na nota da guia e nos ramos: "este ramo vale +X% de vitória neste contexto";
  - **o conselho da situação** (Rodada 23): o valor de cada opção (lutar, fugir, enrolar, morrer rápido) passa a ser o
    WPA previsto, no lugar do "ouro equivalente";
  - **o draft** (Rodada 20): a nota de composição pode ser o w(x) no minuto 0 com as composições, calibrado pela
    partida inteira simulada.
- **Custo:** registre o tempo por bifurcação e o número de sementes para o erro padrão do ΔW ficar abaixo de um
  limiar do seed (ex.: 1 ponto percentual). Use eliminação sucessiva para cortar cedo os candidatos ruins.

## Parte 3 — O caso da tese, no Wild Rift
Reproduza o experimento da tese com o que o projeto tem:
- **O Shen** (ficha atual) no topo, o **1º item lendário** entre os candidatos que o Shen compra no Wild Rift (pela
  progressão da 19 e pela meta), **separado pelo tipo de dano do adversário de rota** (físico ou mágico).
- **Tabela no formato da tese:** ΔW, W inicial (que aqui é igual entre itens), e a vitória e o número de casos por
  item e por tipo de dano.
- **Comparação com a tese:** a conclusão dela é **Hidra Titânica contra dano físico, Coração de Aço contra mágico**.
  Ela também viu que o item mais popular contra dano mágico era o pior. Diga se o simulador do Wild Rift concorda e
  por quê. Os itens e os números do jogo são outros: o que se compara é a **forma** da conclusão.
- Faça o mesmo para o **Ornn**, ligando ao caso da Rodada 22 (Coração de Aço × dano em % da Vida máxima).

## Parte 4 — Viés de seleção nos dados reais
A 21.b usa a vitória real da meta chinesa como verdade, e a Rodada 24 mede "o que pesa na vitória" nas partidas do
usuário. A tese mostra que taxas de vitória cruas têm viés de seleção. Nos dois casos:
- **O que pesa na vitória (Rodada 24):** os fatores do topo (dano sofrido por minuto, dano sofrido por morte...) são
  em boa parte **efeito** de estar ganhando ou perdendo, não causa. Na tela, ao lado de cada fator, mostre o W médio
  do time (pela curva de ouro) no minuto em que o fator se forma, ou ao menos a diferença de ouro aos 10 min, e
  separe as partidas por esse W: um fator que só pesa nas partidas já perdidas é consequência. Escreva no doc e na
  tela que são associações, não causas.
- No nível de campeão, o viés é menor que no de item, mas existe: quem joga o campeão, em que elo, contra o quê.
- **Registre esse limite na 21.b.** Quando houver partidas reais importadas, compare o W médio no momento das escolhas
  (como a tese) para medir o viés.
- **Quando o site público receber prints de partidas** dos visitantes (Rodada 26 em diante), o projeto passa a ter
  mais dados reais para um WPA à moda da tese no Wild Rift.
  - Deixe o formato pronto: estado por intervalo de 5 min, compras com o minuto.
  - Escreva no doc o que isso exigiria: o consentimento de quem envia, a ausência de nomes de jogadores e o volume
    mínimo por célula, que a tese teve abaixo de 400 em alguns casos.

## Restrições
- Java 11 / Spring Boot 2.7, sem dependências novas. Python opcional só em `tools/`, com o que já está instalado
  (numpy e o XGBoost da Rodada 24).
- As partidas reais e tudo o que sai delas ficam fora da exportação pública, como na Rodada 24.
- Nenhuma regra cita campeão ou item por nome no código.
- Cite a tese no doc como referência: autor, título, ano e link (`sal.aalto.fi`).
