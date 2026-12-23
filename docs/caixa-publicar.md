# Publicar a caixa (o site público)

A caixa (Rodada 37, `docs/rodada-37.md`) é um site só de arquivos: o próprio app (`frontend/src/main.jsx`, com menos
lugares; `docs/reconstrucao.md`), os dados exportados do banco (`frontend/public-caixa/dados/`) e o motor da Arena (`frontend/public-caixa/motor/`, da
Rodada 36). Ela mora no repositório **`BigMiranda/Wild_Rift_Build_Manager_Public`**, no lugar do site estático da
Rodada 11.b. O GitHub Pages desse repositório publica a raiz do `main`:
https://bigmiranda.github.io/Wild_Rift_Build_Manager_Public/

> O prompt da rodada pedia o Pages deste repositório, por um fluxo do Actions. Em 21/12/2026 o usuário escolheu outro
> caminho: trocar o conteúdo do repositório público, que já tinha o Pages ligado. Por isso não há fluxo do Actions
> aqui: o site sai pronto do PC, como o estático saía.

## Atualizar o site

1. **Uma cópia do banco** (nunca o banco em uso). Com o app parado ou não, a cópia sai pela API de backup do SQLite:

   ```powershell
   python -c "import sqlite3; a=sqlite3.connect('backend/data/ornn-planner.db'); b=sqlite3.connect('backend/data/caixa/ornn-planner.db'); a.backup(b)"
   ```

2. **O app completo sobre a cópia**, numa porta à parte (a `:8080` é sua). No `.claude/launch.json`, uma entrada como:

   ```json
   { "name": "caixa-backend", "runtimeExecutable": "cmd", "port": 8097,
     "runtimeArgs": ["/c", "set SERVER_PORT=8097&& set PLANNER_DB_PATH=./data/caixa/ornn-planner.db&& cd backend && .\\mvnw.cmd spring-boot:run"] }
   ```

   Antes, os troncos do trilho em dia: `POST /api/trilho/troncos {"sugestao": false, "forcar": true}` (uns 6 s).

3. **Os dados:** `python tools/exportar_caixa.py --banco backend/data/caixa/ornn-planner.db` (menos de 1 min
   com os perfis de ameaça em dia; sem eles, espera 5 min e segue sem os perfis, com um aviso: rode antes a rotina diária). Ele só reescreve o arquivo que
   mudou: rodar duas vezes seguidas não muda nada.

4. **O teste de privacidade** sobre o que saiu (procura no export todo nome privado do banco: contas, pastas e datas das
   partidas, anotações, builds, pastas e guias privadas, e os links da configuração do coletor):

   ```powershell
   $env:CAIXA_BANCO="backend/data/caixa/ornn-planner.db"; python -m unittest tools/test_exportar_caixa.py
   ```

5. **O motor e a página:**

   ```powershell
   cd backend; .\mvnw.cmd -q -o -f ..\nucleo\pom.xml process-classes -Pnavegador; cd ..\frontend; npm run motor; npm run build:caixa; npm test
   ```

   O `npm test` confere o orçamento sobre o `dist-caixa` (o site abaixo de 200 MB, nenhum arquivo acima de 50 MB, a
   primeira página abaixo de 3 MB) e o contraste do tema.

6. **Conferir antes de subir:** `python -m http.server 8188 -d frontend/dist-caixa` e abrir `http://localhost:8188`
   (Campeões, a página de um campeão, a bancada, as guias, uma luta na Arena, o duelo de uma ficha e um draft com as
   sugestões).

7. **Trocar o conteúdo do repositório público** (um clone dele, em qualquer pasta):

   ```powershell
   python tools/publicar_caixa.py --repo C:\caminho\do\Wild_Rift_Build_Manager_Public
   ```

   Ele apaga tudo menos `.git/`, `.nojekyll` e `.github/workflows/`, copia o `dist-caixa` (sem os casos de teste do
   motor) e o modelo `tools/caixa-repo/` (README e o formulário "Enviar uma guia"). Não faz commit nem push.

8. **Subir:** no clone, `git add -A`, `git commit -m "Caixa: patch 7.3h"` e `git push`. O Pages leva um ou dois
   minutos. Confira a página publicada nas mesmas telas do passo 6.

## O que apagar depois (quando a troca estiver confirmada)

O site estático da Rodada 11.b continua no app até você confirmar a troca:

- `frontend/src/site/` e o modo `estatico` (`main.jsx` com `VITE_STATIC`, `vite.config.js`, `npm run build:estatico`);
- `tools/site_estatico.py`, `tools/publicar_site.py`, `tools/caminhos_estaticos.json`, `tools/test_site_estatico.py`,
  `tools/site-repo/`, e os testes do site em `frontend/test/` (`staticPath`, o site gerado);
- no repositório público, `.github/workflows/pages.yml` (publicava pelo Actions; com a origem "branch main" ele não é
  usado) pode sair, ou a origem do Pages pode passar a "GitHub Actions" para que ele publique a raiz do `main`.
