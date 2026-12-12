# Reavaliação do treino das IAs: as execuções curtas (12/12/2026)

Relatórios do `LeagueTuneReportTest` (numa cópia do banco de 11/12, 20 núcleos), na ordem em que foram rodados. Cada
variante treina a IA da classe a partir da rede zerada (o Tático), sem salvar; o banco inteiro (504 lutas) mede os pesos
a cada poucas gerações só como diagnóstico. Chaves das variantes: g gerações, p população, e lutas por geração, lr passo
do Adam, rank=1 ordens por luta, sel=banco seleção no formato do banco, marg margem em erros-padrão, fit=exito objetivo
pelo êxito, opp=tatico só o Tático como adversário, cur=plano sem currículo, w pesos treinados (estilo / saida), pac
paciência. Na rodada 5 as variantes já usam os padrões novos do seed.

## Rodada 1: o passo do Adam e as ordens por luta (Lutador)
Cada variante treina a IA da classe a partir da rede zerada (o Tático), sem salvar. O banco inteiro (504 lutas) mede os pesos a cada 4 gerações só como diagnóstico. "banco" = com o estilo da perseguição corrigido; "antes" = como o banco media (a perseguição pedindo "fugir").

### Lutador · atual

`atual:g=20,p=32,e=12` — 20 gerações feitas, escolhida a 0; seleção: 48 lutas, êxitos início 19 → escolhida 19. Treino 124 s (sem o diagnóstico), validação 21 s.

Escolhida no banco: **71.0%** (antes da correção 71.0%), Tático 71.0% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 60% (antes 60%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) |
|---|---|---|---|---|---|
| 0 | 19 | 71.0 | 71.0 | 71.0 | 60 / 60 |
| 4 | - | 42.5 | 42.5 | 71.0 | 33 / 33 |
| 8 | - | 55.2 | 54.8 | 71.0 | 57 / 52 |
| 12 | - | 57.7 | 58.1 | 71.0 | 52 / 57 |
| 16 | - | 54.0 | 55.8 | 71.0 | 50 / 71 |
| 20 | - | 56.9 | 56.9 | 71.0 | 57 / 57 |

### Lutador · rank

`rank:g=20,p=32,e=12,rank=1,lr=0.03,sel=banco,marg=1` — 20 gerações feitas, escolhida a 0; seleção: 144 lutas, êxitos início 121 → escolhida 121. Treino 133 s (sem o diagnóstico), validação 20 s.

Escolhida no banco: **71.0%** (antes da correção 71.0%), Tático 71.0% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 60% (antes 60%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) |
|---|---|---|---|---|---|
| 0 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |
| 4 | - | 71.8 | 71.4 | 71.0 | 64 / 60 |
| 8 | - | 71.0 | 70.2 | 71.0 | 64 / 55 |
| 12 | - | 60.5 | 56.7 | 71.0 | 57 / 12 |
| 16 | - | 58.1 | 54.0 | 71.0 | 60 / 10 |
| 20 | - | 60.3 | 57.1 | 71.0 | 50 / 12 |

### Lutador · largo

`largo:g=20,p=16,e=24,rank=1,lr=0.03,sel=banco,marg=1` — 20 gerações feitas, escolhida a 0; seleção: 144 lutas, êxitos início 121 → escolhida 121. Treino 117 s (sem o diagnóstico), validação 19 s.

Escolhida no banco: **71.0%** (antes da correção 71.0%), Tático 71.0% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 60% (antes 60%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) |
|---|---|---|---|---|---|
| 0 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |
| 4 | - | 70.8 | 70.8 | 71.0 | 60 / 60 |
| 8 | - | 72.0 | 71.6 | 71.0 | 62 / 57 |
| 12 | - | 72.4 | 72.0 | 71.0 | 67 / 62 |
| 16 | - | 70.0 | 69.4 | 71.0 | 67 / 60 |
| 20 | - | 66.7 | 67.1 | 71.0 | 52 / 57 |

### Resumo

| classe | variante | banco | Tático | diferença | diferença no banco antes | escolhida / feitas | treino s | total s (com diagnóstico) |
|---|---|---|---|---|---|---|---|---|
| Lutador | atual | 71.0 | 71.0 | +0.0 | +0.0 | 0/20 | 124 | 293 |
| Lutador | rank | 71.0 | 71.0 | +0.0 | +0.0 | 0/20 | 133 | 294 |
| Lutador | largo | 71.0 | 71.0 | +0.0 | +0.0 | 0/20 | 117 | 269 |

## Rodada 2: passo 0,01 e o objetivo alinhado ao banco (Lutador)
Cada variante treina a IA da classe a partir da rede zerada (o Tático), sem salvar. O banco inteiro (504 lutas) mede os pesos a cada 4 gerações só como diagnóstico. "banco" = com o estilo da perseguição corrigido; "antes" = como o banco media (a perseguição pedindo "fugir").

### Lutador · lr01

`lr01:g=20,p=16,e=24,rank=1,lr=0.01,sel=banco,marg=1` — 20 gerações feitas, escolhida a 0; seleção: 144 lutas, êxitos início 121 → escolhida 121. Treino 136 s (sem o diagnóstico), validação 22 s.

Escolhida no banco: **71.0%** (antes da correção 71.0%), Tático 71.0% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 60% (antes 60%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) |
|---|---|---|---|---|---|
| 0 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |
| 4 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |
| 8 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |
| 12 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |
| 16 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |
| 20 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |

### Lutador · exito

`exito:g=20,p=16,e=24,rank=1,lr=0.01,sel=banco,marg=1,fit=exito` — 20 gerações feitas, escolhida a 0; seleção: 144 lutas, êxitos início 121 → escolhida 121. Treino 94 s (sem o diagnóstico), validação 19 s.

Escolhida no banco: **71.0%** (antes da correção 71.0%), Tático 71.0% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 60% (antes 60%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) |
|---|---|---|---|---|---|
| 0 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |
| 4 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |
| 8 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |
| 12 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |
| 16 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |
| 20 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |

### Lutador · alinhado

`alinhado:g=20,p=16,e=24,rank=1,lr=0.01,sel=banco,marg=1,fit=exito,opp=tatico,cur=plano` — 20 gerações feitas, escolhida a 0; seleção: 144 lutas, êxitos início 121 → escolhida 121. Treino 95 s (sem o diagnóstico), validação 17 s.

Escolhida no banco: **71.0%** (antes da correção 71.0%), Tático 71.0% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 60% (antes 60%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) |
|---|---|---|---|---|---|
| 0 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |
| 4 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |
| 8 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |
| 12 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |
| 16 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |
| 20 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |

### Lutador · alinhado03

`alinhado03:g=20,p=16,e=24,rank=1,lr=0.03,sel=banco,marg=1,fit=exito,opp=tatico,cur=plano` — 20 gerações feitas, escolhida a 0; seleção: 144 lutas, êxitos início 121 → escolhida 121. Treino 88 s (sem o diagnóstico), validação 16 s.

Escolhida no banco: **71.0%** (antes da correção 71.0%), Tático 71.0% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 60% (antes 60%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) |
|---|---|---|---|---|---|
| 0 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 |
| 4 | 120 | 70.4 | 70.4 | 71.0 | 60 / 60 |
| 8 | 121 | 71.2 | 71.2 | 71.0 | 62 / 62 |
| 12 | 116 | 69.0 | 68.7 | 71.0 | 67 / 62 |
| 16 | 123 | 65.7 | 66.3 | 71.0 | 60 / 67 |
| 20 | 119 | 69.6 | 68.7 | 71.0 | 69 / 57 |

### Resumo

| classe | variante | banco | Tático | diferença | diferença no banco antes | escolhida / feitas | treino s | total s (com diagnóstico) |
|---|---|---|---|---|---|---|---|---|
| Lutador | lr01 | 71.0 | 71.0 | +0.0 | +0.0 | 0/20 | 136 | 311 |
| Lutador | exito | 71.0 | 71.0 | +0.0 | +0.0 | 0/20 | 94 | 248 |
| Lutador | alinhado | 71.0 | 71.0 | +0.0 | +0.0 | 0/20 | 95 | 255 |
| Lutador | alinhado03 | 71.0 | 71.0 | +0.0 | +0.0 | 0/20 | 88 | 223 |

## Rodada 3: menos pesos (Lutador)
Cada variante treina a IA da classe a partir da rede zerada (o Tático), sem salvar. O banco inteiro (504 lutas) mede os pesos a cada 5 gerações só como diagnóstico. "banco" = com o estilo da perseguição corrigido; "antes" = como o banco media (a perseguição pedindo "fugir").

### Lutador · saida03

`saida03:g=20,p=16,e=24,rank=1,lr=0.03,sel=banco,marg=1,fit=exito,opp=tatico,cur=plano,w=saida,feat=1.5` — 20 gerações feitas, escolhida a 0; seleção: 144 lutas, êxitos início 121 → escolhida 121. Treino 105 s (sem o diagnóstico), validação 24 s.

Escolhida no banco: **71.0%** (antes da correção 71.0%), Tático 71.0% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 60% (antes 60%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 | rota +0, aberto +0, dupla +0, fuga +0 |
| 6 | 121 | 70.8 | 71.2 | 71.0 | 60 / 64 | rota +1, aberto +1, dupla -2, fuga -1 |
| 12 | 121 | 72.0 | 71.4 | 71.0 | 64 / 57 | rota -2, aberto +0, dupla +6, fuga -1 |
| 18 | 122 | 73.0 | 73.0 | 71.0 | 62 / 62 | rota +1, aberto +0, dupla +10, fuga -2 |

### Lutador · saida05

`saida05:g=20,p=16,e=24,rank=1,lr=0.05,sel=banco,marg=1,fit=exito,opp=tatico,cur=plano,w=saida,feat=1.5` — 20 gerações feitas, escolhida a 14; seleção: 144 lutas, êxitos início 121 → escolhida 129. Treino 81 s (sem o diagnóstico), validação 18 s.

Escolhida no banco: **71.4%** (antes da correção 70.6%), Tático 71.0% → **+0.4** (antes -0.4); pior célula -33 (Assassino · fuga); perseguições 40% (antes 31%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 | rota +0, aberto +0, dupla +0, fuga +0 |
| 6 | 116 | 69.2 | 69.4 | 71.0 | 57 / 60 | rota -1, aberto +5, dupla -5, fuga -6 |
| 12 | 125 | 72.0 | 71.4 | 71.0 | 48 / 40 | rota +9, aberto +2, dupla +1, fuga -7 |
| 18 | 126 | 71.2 | 68.5 | 71.0 | 60 / 26 | rota +8, aberto +1, dupla +1, fuga -9 |

### Lutador · estilo05

`estilo05:g=20,p=16,e=24,rank=1,lr=0.05,sel=banco,marg=1,fit=exito,opp=tatico,cur=plano,w=estilo` — 20 gerações feitas, escolhida a 12; seleção: 144 lutas, êxitos início 121 → escolhida 125. Treino 82 s (sem o diagnóstico), validação 15 s.

Escolhida no banco: **72.8%** (antes da correção 72.2%), Tático 71.0% → **+1.8** (antes +1.2); pior célula -17 (Tanque · fuga); perseguições 71% (antes 64%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 | rota +0, aberto +0, dupla +0, fuga +0 |
| 6 | 115 | 70.4 | 69.2 | 71.0 | 69 / 55 | rota -2, aberto -4, dupla +1, fuga +2 |
| 12 | 125 | 72.8 | 72.2 | 71.0 | 71 / 64 | rota +7, aberto -2, dupla -2, fuga +3 |
| 18 | 124 | 72.6 | 72.4 | 71.0 | 71 / 69 | rota +4, aberto +1, dupla +4, fuga -2 |

### Resumo

| classe | variante | banco | Tático | diferença | diferença no banco antes | escolhida / feitas | treino s | total s (com diagnóstico) |
|---|---|---|---|---|---|---|---|---|
| Lutador | saida03 | 71.0 | 71.0 | +0.0 | +0.0 | 0/20 | 105 | 223 |
| Lutador | saida05 | 71.4 | 71.0 | +0.4 | -0.4 | 14/20 | 81 | 177 |
| Lutador | estilo05 | 72.8 | 71.0 | +1.8 | +1.2 | 12/20 | 82 | 192 |

## Rodada 4: confirmação com outra semente (Tanque e Lutador)
Cada variante treina a IA da classe a partir da rede zerada (o Tático), sem salvar. O banco inteiro (504 lutas) mede os pesos a cada 10 gerações só como diagnóstico. "banco" = com o estilo da perseguição corrigido; "antes" = como o banco media (a perseguição pedindo "fugir").

### Tanque · atual

`atual:g=20,p=32,e=12` — 20 gerações feitas, escolhida a 0; seleção: 48 lutas, êxitos início 16 → escolhida 16. Treino 100 s (sem o diagnóstico), validação 18 s.

Escolhida no banco: **49.0%** (antes da correção 49.0%), Tático 49.0% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 50% (antes 50%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 16 | 49.0 | 49.0 | 49.0 | 50 / 50 | rota +0, aberto +0, dupla +0, fuga +0 |
| 10 | 14 | 42.7 | 43.5 | 49.0 | 29 / 38 | rota -2, aberto +0, dupla -7, fuga -16 |
| 20 | 14 | 45.2 | 45.6 | 49.0 | 38 / 43 | rota -5, aberto +2, dupla -4, fuga -9 |

### Tanque · estilo05s2

`estilo05s2:g=20,p=16,e=24,rank=1,lr=0.05,sel=banco,marg=1,fit=exito,opp=tatico,cur=plano,w=estilo,seed=2` — 20 gerações feitas, escolhida a 20; seleção: 144 lutas, êxitos início 74 → escolhida 86. Treino 91 s (sem o diagnóstico), validação 14 s.

Escolhida no banco: **52.0%** (antes da correção 48.4%), Tático 49.0% → **+3.0** (antes -0.6); pior célula -28 (Assassino · rota); perseguições 45% (antes 2%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 74 | 49.0 | 49.0 | 49.0 | 50 / 50 | rota +0, aberto +0, dupla +0, fuga +0 |
| 10 | 73 | 47.0 | 46.8 | 49.0 | 48 / 45 | rota -6, aberto -2, dupla +0, fuga +0 |
| 20 | 86 | 52.0 | 48.4 | 49.0 | 45 / 2 | rota -7, aberto -2, dupla -1, fuga +21 |

### Tanque · saida03s2

`saida03s2:g=20,p=16,e=24,rank=1,lr=0.03,sel=banco,marg=1,fit=exito,opp=tatico,cur=plano,w=saida,feat=1.5,seed=2` — 20 gerações feitas, escolhida a 20; seleção: 144 lutas, êxitos início 74 → escolhida 84. Treino 102 s (sem o diagnóstico), validação 19 s.

Escolhida no banco: **50.2%** (antes da correção 49.0%), Tático 49.0% → **+1.2** (antes +0.0); pior célula -17 (Tanque · fuga); perseguições 43% (antes 29%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 74 | 49.0 | 49.0 | 49.0 | 50 / 50 | rota +0, aberto +0, dupla +0, fuga +0 |
| 10 | 77 | 44.4 | 44.0 | 49.0 | 38 / 33 | rota +0, aberto -7, dupla -4, fuga -7 |
| 20 | 84 | 50.2 | 49.0 | 49.0 | 43 / 29 | rota +2, aberto +0, dupla -2, fuga +4 |

### Lutador · atual

`atual:g=20,p=32,e=12` — 20 gerações feitas, escolhida a 0; seleção: 48 lutas, êxitos início 19 → escolhida 19. Treino 113 s (sem o diagnóstico), validação 15 s.

Escolhida no banco: **71.0%** (antes da correção 71.0%), Tático 71.0% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 60% (antes 60%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 19 | 71.0 | 71.0 | 71.0 | 60 / 60 | rota +0, aberto +0, dupla +0, fuga +0 |
| 10 | 12 | 58.9 | 59.1 | 71.0 | 62 / 64 | rota -31, aberto -2, dupla -7, fuga -8 |
| 20 | 13 | 56.9 | 56.9 | 71.0 | 57 / 57 | rota -29, aberto -6, dupla -16, fuga -6 |

### Lutador · estilo05s2

`estilo05s2:g=20,p=16,e=24,rank=1,lr=0.05,sel=banco,marg=1,fit=exito,opp=tatico,cur=plano,w=estilo,seed=2` — 20 gerações feitas, escolhida a 16; seleção: 144 lutas, êxitos início 120 → escolhida 125. Treino 87 s (sem o diagnóstico), validação 15 s.

Escolhida no banco: **71.8%** (antes da correção 71.8%), Tático 71.0% → **+0.8** (antes +0.8); pior célula -22 (Lutador · fuga); perseguições 67% (antes 67%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 120 | 71.0 | 71.0 | 71.0 | 60 / 60 | rota +0, aberto +0, dupla +0, fuga +0 |
| 10 | 122 | 71.6 | 71.2 | 71.0 | 67 / 62 | rota +1, aberto +0, dupla +1, fuga +1 |
| 20 | 122 | 74.4 | 69.6 | 71.0 | 67 / 10 | rota +3, aberto +1, dupla -2, fuga +11 |

### Lutador · saida03s2

`saida03s2:g=20,p=16,e=24,rank=1,lr=0.03,sel=banco,marg=1,fit=exito,opp=tatico,cur=plano,w=saida,feat=1.5,seed=2` — 20 gerações feitas, escolhida a 20; seleção: 144 lutas, êxitos início 120 → escolhida 129. Treino 83 s (sem o diagnóstico), validação 15 s.

Escolhida no banco: **73.8%** (antes da correção 72.4%), Tático 71.0% → **+2.8** (antes +1.4); pior célula -11 (Tanque · dupla); perseguições 79% (antes 62%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 120 | 71.0 | 71.0 | 71.0 | 60 / 60 | rota +0, aberto +0, dupla +0, fuga +0 |
| 10 | 128 | 69.8 | 70.0 | 71.0 | 67 / 69 | rota +7, aberto +2, dupla -7, fuga -6 |
| 20 | 129 | 73.8 | 72.4 | 71.0 | 79 / 62 | rota +3, aberto +1, dupla -1, fuga +8 |

### Resumo

| classe | variante | banco | Tático | diferença | diferença no banco antes | escolhida / feitas | treino s | total s (com diagnóstico) |
|---|---|---|---|---|---|---|---|---|
| Tanque | atual | 49.0 | 49.0 | +0.0 | +0.0 | 0/20 | 100 | 184 |
| Tanque | estilo05s2 | 52.0 | 49.0 | +3.0 | -0.6 | 20/20 | 91 | 158 |
| Tanque | saida03s2 | 50.2 | 49.0 | +1.2 | +0.0 | 20/20 | 102 | 180 |
| Lutador | atual | 71.0 | 71.0 | +0.0 | +0.0 | 0/20 | 113 | 196 |
| Lutador | estilo05s2 | 71.8 | 71.0 | +0.8 | +0.8 | 16/20 | 87 | 168 |
| Lutador | saida03s2 | 73.8 | 71.0 | +2.8 | +1.4 | 20/20 | 83 | 158 |

## Rodada 5: fora da amostra, os padrões novos sem paciência (Assassino, Mago, Tanque)
Cada variante treina a IA da classe a partir da rede zerada (o Tático), sem salvar. O banco inteiro (504 lutas) mede os pesos a cada 10 gerações só como diagnóstico. "banco" = com o estilo da perseguição corrigido; "antes" = como o banco media (a perseguição pedindo "fugir").

### Assassino · novo-sem-paciencia

`novo-sem-paciencia:g=20,p=16,e=24,pac=0,seed=2` — 20 gerações feitas, escolhida a 0; seleção: 144 lutas, êxitos início 40 → escolhida 40. Treino 87 s (sem o diagnóstico), validação 0 s.

Seleção por geração: g0:40 g2:40 g4:32 g6:29 g8:31 g10:31 g12:27 g14:28 g16:28 g18:27 g20:28 — **sem melhora**: sem melhora: nenhuma geração passou a de partida (o Tático) na seleção por mais de 1.0 erros-padrão (144 lutas, 40 êxitos na partida, 20 gerações)

Escolhida no banco: **27.8%** (antes da correção 27.8%), Tático 27.8% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 48% (antes 48%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 40 | 27.8 | 27.8 | 27.8 | 48 / 48 | rota +0, aberto +0, dupla +0, fuga +0 |
| 10 | 31 | 24.2 | 24.0 | 27.8 | 52 / 50 | rota -10, aberto -2, dupla -2, fuga -1 |
| 20 | 28 | 23.2 | 23.4 | 27.8 | 50 / 52 | rota -9, aberto +4, dupla -6, fuga -8 |

### Mago · novo-sem-paciencia

`novo-sem-paciencia:g=20,p=16,e=24,pac=0,seed=2` — 20 gerações feitas, escolhida a 0; seleção: 144 lutas, êxitos início 80 → escolhida 80. Treino 80 s (sem o diagnóstico), validação 0 s.

Seleção por geração: g0:80 g2:80 g4:77 g6:82 g8:81 g10:81 g12:79 g14:78 g16:78 g18:78 g20:78 — **sem melhora**: sem melhora: nenhuma geração passou a de partida (o Tático) na seleção por mais de 1.0 erros-padrão (144 lutas, 80 êxitos na partida, 20 gerações)

Escolhida no banco: **46.6%** (antes da correção 46.6%), Tático 46.6% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 38% (antes 38%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 80 | 46.6 | 46.6 | 46.6 | 38 / 38 | rota +0, aberto +0, dupla +0, fuga +0 |
| 10 | 81 | 47.0 | 46.6 | 46.6 | 43 / 38 | rota +5, aberto -2, dupla -4, fuga +3 |
| 20 | 78 | 47.0 | 46.8 | 46.6 | 43 / 40 | rota +3, aberto -2, dupla -2, fuga +3 |

### Tanque · novo-sem-paciencia

`novo-sem-paciencia:g=20,p=16,e=24,pac=0,seed=2` — 20 gerações feitas, escolhida a 20; seleção: 144 lutas, êxitos início 74 → escolhida 86. Treino 91 s (sem o diagnóstico), validação 18 s.

Seleção por geração: g0:74 g2:74 g4:74 g6:74 g8:73 g10:73 g12:76 g14:77 g16:77 g18:79 g20:86

Escolhida no banco: **52.0%** (antes da correção 48.4%), Tático 49.0% → **+3.0** (antes -0.6); pior célula -28 (Assassino · rota); perseguições 45% (antes 2%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 74 | 49.0 | 49.0 | 49.0 | 50 / 50 | rota +0, aberto +0, dupla +0, fuga +0 |
| 10 | 73 | 47.0 | 46.8 | 49.0 | 48 / 45 | rota -6, aberto -2, dupla +0, fuga +0 |
| 20 | 86 | 52.0 | 48.4 | 49.0 | 45 / 2 | rota -7, aberto -2, dupla -1, fuga +21 |

### Resumo

| classe | variante | banco | Tático | diferença | diferença no banco antes | escolhida / feitas | treino s | total s (com diagnóstico) |
|---|---|---|---|---|---|---|---|---|
| Assassino | novo-sem-paciencia | 27.8 | 27.8 | +0.0 | +0.0 | 0/20 | 87 | 143 |
| Mago | novo-sem-paciencia | 46.6 | 46.6 | +0.0 | +0.0 | 0/20 | 80 | 131 |
| Tanque | novo-sem-paciencia | 52.0 | 49.0 | +3.0 | -0.6 | 20/20 | 91 | 158 |

