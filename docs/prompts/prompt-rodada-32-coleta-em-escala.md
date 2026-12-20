# Rodada 32 — Coleta em escala: as contas de outras pessoas, enxuta, em fila e sem repetir

> Prompt para o Claude Code, no branch `main`, **com o usuário por perto e o celular ligado** (as medidas usam o
> celular). **Não é para a rotina de domingo:** ela nunca roda o coletor. Leia o `CLAUDE.md`, o
> `tools/coletor/LEIA-ME.md` e o `tools/coletor/telas.yml`.
>
> **Execute em sequência.** Commit por parte (sem push), testes limpos; registre em `docs/rodada-32.md`.

## O que o usuário quer (20/12/2026)
- **Coletar as partidas de outras pessoas:** amigos e quem quiser contribuir mandam o link de perfil, e o usuário
  deixa o coletor rodando todo dia, na conta secundária dele.
- **Para caber no dia,** cada etapa precisa gastar o mínimo de tempo. Hoje uma partida leva uns 4 min (223 s nas telas,
  mais ~15 s na lista).
- **As partidas dessas pessoas alimentam a base pública** (anonimizada, Parte 5) e os trilhos dos arquétipos.

**Limites desta rodada:**
- **Os toques ficam num ritmo plausível de pessoa.** Não encurte esperas abaixo do que o jogo precisa para desenhar a
  tela, nem tire as pausas entre partidas. O usuário aceitou o risco da automação na conta dele. Escalar o volume com
  cara de robô aumenta o risco, então o ganho tem de vir de **fazer menos**, não de fazer mais rápido.
- **O coletor só abre perfis que o dono autorizou** (Parte 1).
- **Nenhuma mudança em credenciais ou contas.** O coletor não faz login: usa o que já está aberto no celular.

## Parte 1 — As contas autorizadas
- **Um cadastro local** (`tools/coletor/contas-autorizadas.yml`, **fora do git**, no `.gitignore`), com uma linha por
  conta:
  - um apelido, que o usuário escolhe (nunca o nick do jogo);
  - o link de perfil;
  - a data e a forma da autorização ("mensagem de 20/12");
  - a prioridade;
  - o modo (Parte 2).
- **O modelo** (`contas-autorizadas.exemplo.yml`) entra no git, sem dados reais.
- **A partida coletada guarda o apelido** em `partida_importada.conta`, como hoje com a smurf.
- **Tirar uma conta:** o usuário apaga a linha e roda `coletor.py esquecer <apelido>`. O comando lista o que vai apagar,
  pede confirmação e então apaga as partidas e as prints dela.

## Parte 2 — Medir antes de cortar
- **Instrumente o coletor:** o tempo de cada etapa (abrir link, lista, cada aba, cada visão, cada dica, gráficos,
  temporada, voltar), num JSON por execução em `backend/data/logs/coleta-tempos/`.
- **Colete 5 partidas no modo completo com o usuário** e faça a tabela: etapa, tempo médio e o que ela alimenta.
  Exemplos de quem consome: Dados (calibração, relatórios), dicas (dano por tipo, dano potencial), Item/Runa (os
  números do jogo), gráficos (w real, duração), temporada (elo).
- **Para cada etapa, quem usa de fato:** procure no código os consumidores de cada campo e liste as etapas cujo dado
  nenhum relatório, calibração ou trilho usa.

## Parte 3 — Coleta enxuta
- **Dois modos no seed** (`telas.yml › modos`):
  - **completo:** o de hoje, para a conta do usuário;
  - **enxuto:** para as outras. Pula as etapas sem consumidor e as dicas que só repetem o que outra tela já dá.
  - O modo de cada conta vem do cadastro.
- **Mantenha no enxuto o que a base pública e os trilhos precisam:**
  - os 10 campeões;
  - os itens (com a ordem dos espaços);
  - as runas e os feitiços;
  - a tela de Dados;
  - o resultado, a duração e o tipo de fila;
  - o elo da conta (uma vez por coleta, não por partida).
- **Meça o enxuto nas mesmas 5 partidas:** o tempo por partida e se os números que ele traz são idênticos aos do
  completo.
- **Meta:** menos da metade do tempo do completo. Se não der, o doc diz onde foi o tempo.

## Parte 4 — Não repetir e escolher o que vale
- **Pular o que já foi coletado** antes de abrir a partida: pela data e hora da linha na lista, contra o que já está no
  banco para aquela conta. A partida já coletada não é aberta.
- **Filtros do cadastro:**
  - só ranqueadas;
  - só do patch atual ou dos últimos N dias;
  - no máximo N partidas por conta por dia;
  - parar a conta quando encontrar K partidas seguidas já coletadas.
- **A fila de contas:**
  - ordem por prioridade e pela conta coletada há mais tempo;
  - a fila guarda onde parou e retoma no dia seguinte;
  - um horário de parar (seed) e um teto de partidas por dia no total.
- **Dois celulares, se o usuário tiver:**
  - o coletor aceita mais de um aparelho (`adb -s`), um trabalho por aparelho, cada um com a sua fila de contas;
  - a leitura das prints corre no PC ao lado, sem esperar o celular;
  - meça com um só aparelho se não houver o segundo, e deixe o teste com dois aparelhos falsos.

## Parte 5 — A base pública anonimizada
- **Exportar** (`tools/exportar_partidas_publicas.py`): uma partida por arquivo JSON, **só com**:
  - o patch e o dia (sem hora);
  - a fila e a faixa de elo (a do dono da conta, em faixa larga);
  - a duração e o resultado de cada time;
  - por jogador: o campeão, a rota (se lida), os itens, as runas, os feitiços e os números de Dados.
- **Nunca sai:**
  - nick, apelido ou id de conta;
  - link de perfil;
  - prints;
  - a hora;
  - as anotações do usuário;
  - qualquer coisa que una duas partidas da mesma pessoa.

  O nome do arquivo é um hash do conteúdo, sem relação com a conta.
- **Onde fica:** um repositório **à parte**, que o usuário cria (sugestão: `wr-partidas-publicas`). O script escreve
  numa pasta local e só acrescenta arquivos novos, nunca reescreve um que já existe, para o histórico do git não
  inchar. **Ele não faz push nem cria repositório**: o usuário faz.
- **Os agregados** (frequência de itens, runas e núcleos por campeão e por arquétipo, por patch) saem num arquivo
  pequeno por patch, que a caixa lê (Rodada 37).
- 🎯 **Teste:** o exportador falha se algum campo fora da lista sair, e se um nome do banco aparecer em qualquer arquivo
  exportado.

## Parte 6 — Fechamento
- **O doc traz:**
  - a tabela de tempos antes × depois;
  - quantas partidas por hora no enxuto;
  - a estimativa de contas por dia com 1 e com 2 celulares.
- **O `tools/coletor/LEIA-ME.md` ganha:**
  - como cadastrar uma conta;
  - os dois modos;
  - a fila;
  - como esquecer uma conta;
  - como exportar.
- O `CLAUDE.md` atualizado; a linha desta rodada na `fila-domingo.md`.

## Restrições
- Python já instalado; Java 11 / Spring Boot 2.7, sem dependências novas.
- O cadastro, as prints e o banco nunca entram no git.
- Sem push.
