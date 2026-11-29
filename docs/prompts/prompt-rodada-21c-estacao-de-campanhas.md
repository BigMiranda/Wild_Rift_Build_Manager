# Rodada 21.c — Estação de campanhas: rodar em outro computador, sincronizar e publicar o site

> Prompt para o Claude Code, no branch `main`. Leia o `CLAUDE.md` e os docs das rodadas 9 (campanhas), 11, 11b
> (`publicar_site.py`, `tools/site-repo`) e 21 (treino em massa).
>
> **Execute em sequência, sem parar.** Commit por parte (sem push), testes limpos; registre em `docs/rodada-21c.md`.

## O que o usuário quer
Deixar as campanhas (builds e treino de IAs) rodando num **notebook mais silencioso**, que não faz nada importante,
enquanto usa o PC pessoal. O notebook deve:
1. pegar a versão mais nova do código;
2. rodar as campanhas da fila;
3. **devolver os resultados** ao PC pessoal, por um repositório de dados privado (escolha do usuário);
4. **publicar o site estático** sozinho quando terminar.

Hoje os resultados ficam no SQLite local (`data/`), que **não vai para o git** (tamanho e builds privadas). O site é
gerado por `publicar_site.py` e o push no repositório do site é à mão.

## Parte 1 — Modo estação (sem tela)
- **Perfil `estacao`:** o app sobe sem abrir o navegador, lê uma **fila de campanhas** (`data/estacao/fila.yml`:
  quais campanhas, orçamento e ordem) e roda em segundo plano.
  - Retoma depois de reiniciar ou de faltar energia, como as campanhas já fazem.
- **Silencioso de verdade:**
  - limite de núcleos (ex.: metade) e prioridade baixa do processo (`nice` / prioridade "abaixo do normal" no
    Windows), configuráveis;
  - um **horário de silêncio** em que roda com 1 ou 2 núcleos ou pausa;
  - registre o impacto no tempo da campanha.
- **Antes de cada campanha:**
  - `git pull` do `main`, se o usuário ligar (padrão ligado);
  - recompila se o código mudou;
  - se o patch dos seeds mudou no meio, termina o campeão atual e recomeça a fila no patch novo.
- **Progresso legível de fora:** um `data/estacao/estado.json` (campanha, campeão, %, estimativa, último erro) e a
  mesma informação numa página simples em `http://<notebook>:porta/estacao`, só leitura e só na rede local, para o
  usuário espiar do PC ou do celular.
- **Scripts de um clique:** `tools/estacao.bat` (Windows) e `tools/estacao.sh` (Linux/macOS) que sobem o modo, e o
  passo a passo para deixar ligado ao iniciar o sistema (Agendador de Tarefas / systemd).

## Parte 2 — Repositório de dados privado (escolha do usuário)
O usuário escolheu guardar os resultados num **repositório git privado só de dados** (ex.: `wr-dados`), separado do
código e do site. Os dois computadores sincronizam por ele.

**O que vai nele:** o que as campanhas produzem:
- resultados da Descoberta;
- builds e guias descobertas;
- IAs treinadas e aceitas;
- tabelas do draft e de matchup;
- medidas da 21.b (`amostra_luta`/`amostra_partida`);
- **no sentido contrário**, as builds, pastas e guias do usuário (as sementes das campanhas), para a estação conhecer
  as builds novas.

**Formato pensado para o git:**
- **Nada de banco SQLite nem zip grande no repositório.** O GitHub bloqueia arquivos acima de 100 MiB e recomenda
  serviço de arquivos para bancos grandes. Os dados vão como **texto**: JSON Lines, uma linha por registro, ordenado
  por chave estável, um arquivo por tabela e por patch. Assim o git guarda só as diferenças e o histórico cresce
  devagar.
- **Estrutura:**
  - `maquinas/<nome-da-maquina>/<patch>/<tabela>.jsonl`;
  - **cada computador escreve só na própria pasta**, então nunca há conflito de merge;
  - `maquinas/<nome>/estado.json` com o progresso da estação, o que deixa o repositório servir também de painel;
  - `LEIA-ME.md` com o formato e a versão.
- **Pesos das IAs:** JSON com os números arredondados para o necessário, um arquivo por IA.
- **Limites:** nenhum arquivo acima de ~40 MB (divida em partes). O tamanho do repositório aparece no relatório. Ao
  passar de ~1 GB, a tela avisa e oferece **consolidar**: um commit novo sem o histórico antigo (os patches velhos
  viram um arquivo só), com confirmação explícita do usuário, porque reescreve o histórico.

**Carimbo de versão:** cada arquivo traz no cabeçalho, ou num `meta.json` da pasta, o commit do código, o patch e o hash
das fichas e seeds com que foi medido.

**Fluxo:**
- **Estação:**
  - ao fim de cada campeão (ou a cada N minutos), exporta o que mudou para a própria pasta;
  - faz commit ("estacao: Ornn, Descoberta 7.3g") e push, com nova tentativa se a rede cair;
  - antes, `pull --rebase`, que nunca dá conflito porque as pastas são separadas.
- **PC pessoal:**
  - ao abrir o app, e pelo botão Admin › Estação › "Sincronizar", faz pull e importa o que é novo de **todas** as
    máquinas (controle por hash de linha, numa tabela local de importados);
  - exporta as builds, pastas e guias do usuário para a própria pasta;
  - faz commit e push.
- **Importar:**
  - junta por patch;
  - nunca sobrescreve builds e pastas do usuário;
  - marca "medido em <máquina>";
  - **recusa ou marca como desatualizado** o que foi medido com fichas ou seeds diferentes dos atuais, mostrando a
    diferença.

**Credenciais:**
- uma **chave de implantação (deploy key) por computador**, com escrita só no `wr-dados`;
- guardada fora do projeto;
- passo a passo de criar no GitHub (Settings › Deploy keys) e de configurar o `~/.ssh/config` com um apelido de host
  por repositório.
- **A chave do site (Parte 3) é outra**: uma chave nunca serve aos dois repositórios.

**Privacidade:** o `wr-dados` **tem que ser privado**, porque leva as builds e pastas privadas do usuário. A tela
confere pela API do GitHub, quando houver token, ou pede confirmação ao configurar. Se o repositório for público, a
tela avisa e não sincroniza.

**Também por arquivo:** o mesmo conteúdo pode ser exportado num `.wrpack` (zip dos mesmos JSONL), para quem não quiser
git ou para uma cópia de segurança.

🎯 **Testes:**
- exportar, importar num banco vazio e comparar;
- importar duas vezes não duplica;
- dois "computadores" de teste escrevendo ao mesmo tempo não conflitam;
- um arquivo com hash de ficha diferente fica marcado;
- a divisão em partes acima do limite.

## Parte 3 — Publicar o site sozinho
- **Ao terminar a fila** (ou a cada N campeões, configurável), a estação roda `publicar_site.py`: exporta a base
  pública, gera os JSONs, faz o build estático e monta `site-publico/`.
- **Push no repositório do site:**
  - o clone do repositório do site fica numa pasta configurada; a estação copia `site-publico/`, faz commit ("site:
    patch X, N campeões, data") e push;
  - o workflow `pages.yml` que já existe publica.
- **Credenciais:**
  - use uma **chave de implantação (deploy key) com escrita só no repositório do site**, ou um token de acesso de
    escopo fino só para ele. Nunca um token da conta inteira;
  - a credencial fica fora do repositório, no gerenciador de credenciais do sistema ou num arquivo fora da pasta do
    projeto, no `.gitignore`;
  - escreva o passo a passo de criar a chave no GitHub.
- **Trava de segurança:** antes do push, o teste de vazamento de builds privadas da 11b roda sobre a base exportada. Se
  falhar, **não publica** e avisa no `estado.json`.
- **Modo seco:** a opção "gerar sem publicar", para o usuário conferir a primeira vez.

## Parte 4 — Documentação para o usuário
Em `docs/rodada-21c.md`, um roteiro de primeira vez no notebook:
1. instalar o Java e o git e clonar o repositório;
2. configurar a fila;
3. criar o repositório privado `wr-dados` e a chave de cada computador;
4. criar a chave do site;
5. ligar o início automático;
6. conferir a página de progresso.

E o dia a dia no PC pessoal: importar o pacote e ver o site atualizado.

## Restrições
- Java 11 / Spring Boot 2.7, sem dependências novas. Os scripts usam o git e o Python já instalados.
- O app no PC pessoal continua igual sem a estação.
- Nada de builds privadas no repositório do código nem no do site.
- Textos em pt e en.
