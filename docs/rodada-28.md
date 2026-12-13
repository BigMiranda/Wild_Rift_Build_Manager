# Rodada 28 — Estilos e planos de jogo, perfis de ameaça e respostas medidas

Prompt: `docs/prompts/prompt-rodada-28-perfis-estilos-e-respostas.md`. Um commit por parte, testes limpos, sem push.
Início: 13/12/2026.

## Parte 0 — O vocabulário, num lugar só ✅

- **O arquivo:** `docs/vocabulario-de-jogo.md`, em pt e en. Cada termo com o que é, de onde vem e quem o usa.
- **Os grupos:** o campeão (classe, subclasse, perfil estático, ficha, mecânicas da 20.b), a build (arquétipo,
  propósito, coerência, progressão, guia) e o cérebro (cérebro, postura, estilo de rota).
- **Os termos novos desta rodada:** plano de jogo, recurso de troca, janela, estilo de jogo, perfil de ameaça, fase,
  viável e provável, armadilha e aposta, resposta, pré-partida, EST e medido.
- **A regra do prompt, escrita no topo:** não há uma terceira classificação. O estilo combina o que já existe, e o
  perfil de ameaça é o que um estilo faz, medido.
- **Na tela:** Admin › Sobre (a tela de ajuda do app; Builds › Sobre também) ganha "Vocabulário de jogo", que lê o
  arquivo no idioma da interface (`components/Vocabulary.jsx`, import `?raw`; o Vite passa a servir `..`).

## Parte 1 — Estilos e planos de jogo ✅

**Os planos (`seed/planos_7_3h.yml`, tudo EST):**

| plano | recurso da janela | abre | fecha | postura |
|---|---|---|---|---|
| Trocar e recuar | troca | recurso pronto, depois de recuar ≥ 1,5 s | gasto + 1,0 s, ou 4 s | cauteloso |
| Cutucar na janela | cutucada | a habilidade de alcance pronta, acima da reserva | cutucou + 0,5 s, ou 3 s | cauteloso |
| Entrar na janela | combo | as habilidades de dano prontas, ou o alvo abaixo de 25% | gasto + 1,5 s, ou 5 s | agressivo |
| Troca longa | nenhum | sempre aberta | — | padrão |
| Segurar | alcance | o adversário entra no alcance (+50) | ele sai | farmar |

- **De onde vem o recurso de troca:**
  - o campo novo `recurso_de_troca` da ficha: `habilidade:N`, ou `escudo_passiva` com o bloco `escudo_passivo`;
  - senão, a fundamental com `janela: troca` (o campo novo `janela` do seed de runas: Aperto → troca, Cometa →
    cutucada);
  - senão, a habilidade sem ser a ultimate com o maior dano base.
  - O resultado guarda de onde veio (`GamePlan.tradeSource`).
- **Fichas que ganharam o campo:**
  - Malphite: `escudo_passiva`, e `escudo_passivo` (10% da vida máxima, volta depois de 8 s sem dano). A Arena
    passa a modelar o Escudo de Granito: ele começa a luta de pé e volta sozinho, com o evento
    `escudo_passiva_recarregou`.
  - Garen: `habilidade:1`.
  - Sion: `habilidade:2`.
  - As outras fichas usam a runa ou o maior dano.
- **A camada na Arena:** fica acima do cérebro (`Arena.Input.plan`, `Arena.planDecide`) e não muda a rede.
  - Fora da janela: as ações de ataque saem da máscara, e parado perto do alcance do adversário vira recuar.
  - Dentro dela: o cérebro decide sozinho. Na cutucada, só a habilidade de alcance ataca, e só acima da reserva.
  - As habilidades da reserva (as de mobilidade, senão as de dano) ficam guardadas para a fuga abaixo de 35% de
    vida.
  - Apanhando há `revida_apos` s sem sair, abre por "encurralado". Fecha `saiu_apos` s sem apanhar.
  - A postura da IA continua valendo dentro da janela.
  - O plano ainda não é uma entrada da rede (fica para depois).
  - Sem plano, a luta é idêntica à de antes, e os arquivos dourados não mudam.
- **O relatório da luta:**
  - `FighterStats.plan` e `planWindows`: cada janela com quando abriu e fechou, por quê e o que foi gasto;
  - eventos `plano:janela_abriu` e `plano:janela_fechou`;
  - na tela, "Plano de jogo: as janelas" em Mais;
  - um seletor "Plano" em cada lutador da Arena, que aparece quando o cérebro não é o roteiro.
- **Os testes (`GamePlanTest`):**
  - com um escudo de passiva, "trocar e recuar" não entra com o escudo vazio: cada janela abre por "escudo de pé"
    ou "encurralado", recua no intervalo e espera a recarga;
  - um lutador de Cometa com mana, na cutucada, cutuca duas vezes e não gasta a mana da fuga;
  - a mesma luta duas vezes dá as mesmas janelas.
- **Uma luta de verdade:** Malphite (Aperto) x Darius, minuto 6, campo aberto, cérebro tático.

  | plano | resultado |
  |---|---|
  | trocar e recuar | o Malphite perde (troca curta aos 0–4 s, encurralado aos 5,5 s, morre) |
  | troca longa | empate com o Darius a 27 de vida; igual ao cérebro sem plano |

  - Em campo aberto, contra quem persegue, recuar não tem para onde ir. O plano precisa de rota (tropas e torre), e
    é lá que a parte 2 mede.
  - Na primeira versão, o "encurralado" esquecia o aperto 0,6 s depois do golpe e nunca abria. Um básico lento vem a
    cada ~1,4 s, então os dois tempos foram para o seed (`encurralado: golpe_recente 1,6 s, saiu_apos 2,5 s`).
- **Os estilos candidatos (`arena/style/StyleService`, `GET /api/estilos?campeao=`, só local):**
  - Combinam:
    - rota (as duas primeiras do campeão);
    - propósito (os três primeiros da Rodada 22);
    - plano (os que o propósito lista no seed, e os outros com peso `fora_do_proposito` 0,15);
    - página: a fundamental conhecida com a janela do plano; senão a mais usada; senão a primeira do seed com a
      janela.
  - Um plano só entra quando é compatível: a página ou a ficha abrem a janela. "Entrar na janela" também aceita a
    classe Assassino e as subclasses Explosivo e Assassino, porque a explosão estática da ficha (Zed 0,22) não separa
    quem troca pela ultimate.
  - De onde vêm as páginas:
    - as builds salvas;
    - os kits da Descoberta;
    - as runas lidas das partidas reais (só a contagem);
    - o meta chinês importado não tem páginas de runa (`meta.json` só tem presença, banimento e vitória), e a tabela
      `meta_build` está vazia.
  - O provável é o peso a priori. São até 6 estilos, um lugar para cada jeito de jogar (plano × página) primeiro.
- **Os estilos à mão:** a tabela `estilo_jogo` (esquema v46, privada, fora da exportação), com `POST` e `DELETE`
  em `/api/estilos`. Vêm depois dos candidatos.
- **Os do Malphite hoje (base local):**
  - Suporte e Barão: "Linha de frente que inicia" com trocar e recuar com Aperto (3 partidas reais), segurar com
    Ímpeto Gradual (9 kits da Descoberta) e troca longa;
  - a cutucada com Cometa entra em 6º, com peso 0,007 (nenhuma página conhecida a usa; a janela do seed a põe na
    lista, e `StyleServiceTest` cobra que ela esteja lá).
- **O que o commit leva da parte 2:**
  - o medidor de entrega na Arena, desligado (`Arena.Input.delivery`, `ArenaModel.Slot.delivery`), com os arquivos
    dourados iguais;
  - o esquema v46 já com as tabelas `perfil_luta` e `resposta_luta` (partes 2 e 4).
- **Testes:** suíte inteira 668 testes, 0 falhas (30 pulados); `npm run build` limpo.
