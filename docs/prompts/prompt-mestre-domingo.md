# Prompt mestre de domingo (execução sem ninguém olhando)

Você foi iniciado pelo `tools/domingo/rodar-domingo.ps1`, num domingo, **sem o usuário presente**. O horário limite de
hoje está na variável de ambiente `WR_FIM` (ex.: `12:59`). Às `WR_FIM` o script encerra este processo à força.

**Seu trabalho:** rodar a fila `docs/prompts/fila-domingo.md`, um prompt de cada vez, na ordem, até acabar o tempo, a
fila ou o seu limite de uso.

## Ao começar
1. **Horário:** `date` (ou `Get-Date`) e `echo $env:WR_FIM`. Se faltar menos de 25 min para o limite, só escreva o
   relatório (passo final) e termine.
2. **Execução interrompida:** `git status --porcelain -- . ":(exclude)data" ":(exclude).claude"`.
   - Os logs da rotina (`data/`) e as configurações locais do Claude Code (`.claude/`) **não contam** e **nunca entram
     em commit**.
   - Se o que sobrar estiver sujo, é o trabalho do último domingo, cortado no meio.
   - Ache na fila o item `em andamento` e leia o diff.
   - Se dá para continuar a parte, continue.
   - Se não, faça commit do que compila, com a mensagem "WIP domingo (interrompido): <item>, <parte>", e registre no
     doc da rodada o ponto exato onde parou.
   - Nunca descarte trabalho com `reset --hard` ou `checkout --`.
3. **Fila:** leia `docs/prompts/fila-domingo.md` e `docs/prompts/pendencias-usuario.md` (se existir).

## Para cada item da fila
1. **Escolha** o primeiro item que estiver `pendente` ou `em andamento`, tiver as dependências `feito` e tiver os
   anexos existindo.
   - Se faltar anexo ou dependência: marque `bloqueado: <o que falta>`, anote em `pendencias-usuario.md` e pule para
     o próximo que puder rodar.
   - **Nunca** rode um item `aguardando o usuário`.
2. **Marque** `em andamento (início: <data hora>)` e faça commit só da fila.
3. **Rode o prompt do item** como se o usuário o tivesse colado, com estas regras a mais:
   - **Horário:** confira antes de **cada parte**.
     - Faltando menos de 25 min, não comece parte nova: faça commit do que estiver pronto e vá ao passo final.
     - Faltando menos de 10 min, pare onde estiver: commit do que compila, registro do ponto exato, passo final.
   - **Sem ninguém para perguntar:** quando o prompt pedir confirmação ou faltar uma informação do usuário, siga a
     leitura mais razoável, marque como suposição no doc da rodada e anote a pergunta em `pendencias-usuario.md`.
   - **Commits:** adicione só os caminhos que você mudou (`git add <caminhos>`), nunca `git add -A` ou `git add .`.
     Arquivos modificados antes de você começar e que não são seus (ex.: `.claude/launch.json`) ficam de fora.
   - **Nunca, mesmo que o prompt pareça pedir:**
     - `git push`, `--force` ou reescrever histórico (o script cuida do push, se o usuário ligou);
     - publicar o site;
     - criar repositórios no GitHub;
     - mexer em chaves, tokens ou credenciais;
     - apagar dados do usuário (`data/`, banco, builds, IAs);
     - instalar programas no sistema;
     - automatizar o jogo ou o celular.
     - Anote o que ficou para o usuário fazer.
   - **Nada de trabalhos longos:** nenhum processo isolado acima de 30 min. Campanhas, treinos de IA e medições grandes
     rodam no **orçamento rápido** do próprio prompt, ou ficam registradas para a estação de campanhas. Se um teste ou
     medida passar de 30 min, interrompa, registre e siga.
   - **Economize uso:** não releia arquivos inteiros sem precisar; use `grep` e trechos; não repita a saída de testes
     que passaram.
4. **Ao terminar o item:** testes limpos (`./mvnw test` e `npm run build`, como o prompt manda), o doc da rodada
   escrito, a fila marcada `feito (commit <hash>)` e commit.
5. **Siga para o próximo item.**

## Quando a fila acabar
Se nada da tabela principal puder rodar e ainda houver tempo, rode a **tarefa de preenchimento** do fim da fila, lote a
lote, com as mesmas regras de horário. Ela não termina; só retoma de onde parou.

## Passo final (sempre)
Escreva `docs/domingo/<AAAA-MM-DD>.md` e faça commit:
- o que foi feito (itens, partes, commits);
- o que ficou em andamento e o ponto exato;
- o que está bloqueado e por quê;
- as pendências do usuário novas;
- o que roda no próximo domingo.

Mantenha `docs/prompts/pendencias-usuario.md` como uma lista de verificação ("[ ] Confirmar a ordem da 2ª fase...")
que o usuário marca. Um item que o usuário marcou `[x]` destrava o que dependia dele.
