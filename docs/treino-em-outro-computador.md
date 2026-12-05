# Treinar as IAs em outro computador

A campanha "Treinar IAs de todos os campeões" (Admin › Campanhas, `docs/rodada-21.md`, parte 4) leva tempo. Neste
computador (20 núcleos), a estimativa da tela em 05/12/2026 era de 3 min 24 s por IA de classe e 1 min 37 s por campeão
no orçamento rápido: cerca de 4,2 h para as 7 classes e os 143 campeões. É uma amostra de cada, medida com outra
sessão rodando testes ao mesmo tempo; a Rodada 21 tinha medido 1,3 h com o computador livre. O orçamento completo leva
várias vezes isso (a Rodada 21 projetou 7 h). A campanha pode rodar em outro computador, sobre uma cópia do banco,
enquanto este continua em uso. Depois, o
`tools/importar_ias_treinadas.py` traz de volta só o que a campanha produziu:

- as IAs;
- as matrizes de validação, que decidem se a IA de um campeão vale mais que a da classe;
- as linhas terminadas da fila, para a tela mostrar o resultado e o motivo;
- o histórico de lutas.

O treino quase não ganha com mais de 10 núcleos (Rodada 21): um computador com 8 a 12 deve rodar perto do tempo deste.
No teste do processo (uma IA de classe e uma de campeão no rápido, numa cópia), as duas saíram recusadas pela liga,
o que é comum no orçamento rápido: a versão recusada fica salva e a anterior continua valendo.

## No computador principal

1. Deixe o programa no mesmo commit nos dois computadores. O outro computador precisa do código: pelo GitHub (depois de
   um push) ou copiando a pasta do projeto, sem `backend/data/`, `capturas/` e `node_modules/`.
2. Gere a cópia do banco (pode ser com o backend rodando):

   ```
   python tools/importar_ias_treinadas.py --gerar-copia C:\caminho\ornn-planner-para-treino.db
   ```

3. Leve o arquivo para o outro computador. O banco tem as suas builds e as partidas reais: é um dado seu, não o
   publique.

## No outro computador

1. Instale o Java 11+ e o Node 18+.
2. Ponha a cópia em `backend/data/ornn-planner.db`.
3. Monte a tela uma vez: `cd frontend`, `npm install`, `npm run build`.
4. Suba o backend: `cd backend`, `.\mvnw.cmd spring-boot:run`, e abra `http://localhost:8080`.
5. Em Admin › Campanhas › "Treinar IAs de todos os campeões":
   - escolha o orçamento (rápido ou completo);
   - veja a ordem e a estimativa;
   - enfileire e comece.

   A fila sobrevive a um backend parado: a linha "rodando" volta para a fila. "Parar após o atual" termina a IA em
   treino e para.
6. Ao terminar, pare o backend e traga de volta o arquivo `backend/data/ornn-planner.db` desse computador. Se o
   backend ainda estiver rodando, gere uma cópia com `python tools/importar_ias_treinadas.py --gerar-copia <arquivo>`;
   para isso o Python tem que estar instalado.

## De volta ao computador principal

1. Veja o que entraria, sem gravar nada:

   ```
   python tools/importar_ias_treinadas.py --copia C:\caminho\ornn-planner-do-outro.db --simular
   ```

2. Importe:

   ```
   python tools/importar_ias_treinadas.py --copia C:\caminho\ornn-planner-do-outro.db
   ```

   Antes de gravar, o script guarda o banco real ao lado dele (`backend/data/antes-de-importar-ias-<data>.db`).
   Tudo entra numa transação só. O backend pode estar rodando: o Automático lê as IAs a cada escolha e passa a usar as
   novas na hora.

## O que o script garante

- **Nada duplica:** uma IA é a mesma nos dois bancos pelo campeão, o objetivo e a data de criação. Importar de novo não
  copia nada.
- **Versões:** se o campeão ganhou uma versão aqui enquanto o outro treinava, a que chega é renumerada (aviso na saída).
- **Bancos de versões diferentes são recusados:** atualize os dois computadores para o mesmo commit e abra o backend
  uma vez com cada banco.
- **Patch diferente:** uma IA treinada em outro patch entra com aviso, e a tela a mostra como desatualizada, como
  qualquer outra.
- **Ficha mudada:** se a ficha de um campeão mudou aqui depois da cópia, a tabela dos 143 mostra a IA dele como
  "desatualizada (ficha mudou)", e a próxima campanha a treina de novo.

## Cuidados

- Não treine o mesmo campeão nos dois computadores ao mesmo tempo: as duas versões entram, e vale a mais nova
  aceita.
- O script só traz as IAs. Builds, Atlas, partidas reais e a campanha de builds feitos no outro computador ficam lá.
