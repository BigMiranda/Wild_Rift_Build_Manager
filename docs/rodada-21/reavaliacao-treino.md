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

## Rodada 6: as 7 classes com duas sementes, padrões do seed, depois da Rodada 25 partes 4–6

Cada variante treina a IA da classe a partir da rede zerada (o Tático), sem salvar. O banco inteiro (504 lutas) mede os pesos a cada 1000 gerações só como diagnóstico. "banco" = com o estilo da perseguição corrigido; "antes" = como o banco media (a perseguição pedindo "fugir").

### Tanque · s1

`s1:g=20,p=16,e=24,seed=1` — 12 gerações feitas (parou cedo), escolhida a 0; seleção: 144 lutas, êxitos início 93 → escolhida 93. Treino 82 s (sem o diagnóstico), validação 0 s.

Seleção por geração: g0:93 g2:93 g4:93 g6:92 g8:92 g10:92 g12:92 — **sem melhora**: sem melhora: nenhuma geração passou a de partida (o Tático) na seleção por mais de 1.0 erros-padrão (144 lutas, 93 êxitos na partida, 12 gerações)

Escolhida no banco: **49.0%** (antes da correção 49.0%), Tático 49.0% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 50% (antes 50%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 93 | 49.0 | 49.0 | 49.0 | 50 / 50 | rota +0, aberto +0, dupla +0, fuga +0 |

### Tanque · s2

`s2:g=20,p=16,e=24,seed=2` — 12 gerações feitas (parou cedo), escolhida a 0; seleção: 144 lutas, êxitos início 89 → escolhida 89. Treino 64 s (sem o diagnóstico), validação 0 s.

Seleção por geração: g0:89 g2:89 g4:88 g6:84 g8:85 g10:85 g12:85 — **sem melhora**: sem melhora: nenhuma geração passou a de partida (o Tático) na seleção por mais de 1.0 erros-padrão (144 lutas, 89 êxitos na partida, 12 gerações)

Escolhida no banco: **49.0%** (antes da correção 49.0%), Tático 49.0% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 50% (antes 50%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 89 | 49.0 | 49.0 | 49.0 | 50 / 50 | rota +0, aberto +0, dupla +0, fuga +0 |

### Lutador · s1

`s1:g=20,p=16,e=24,seed=1` — 12 gerações feitas (parou cedo), escolhida a 0; seleção: 144 lutas, êxitos início 121 → escolhida 121. Treino 61 s (sem o diagnóstico), validação 0 s.

Seleção por geração: g0:121 g2:121 g4:115 g6:113 g8:113 g10:114 g12:111 — **sem melhora**: sem melhora: nenhuma geração passou a de partida (o Tático) na seleção por mais de 1.0 erros-padrão (144 lutas, 121 êxitos na partida, 12 gerações)

Escolhida no banco: **71.0%** (antes da correção 71.0%), Tático 71.0% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 60% (antes 60%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 121 | 71.0 | 71.0 | 71.0 | 60 / 60 | rota +0, aberto +0, dupla +0, fuga +0 |

### Lutador · s2

`s2:g=20,p=16,e=24,seed=2` — 20 gerações feitas, escolhida a 0; seleção: 144 lutas, êxitos início 120 → escolhida 120. Treino 100 s (sem o diagnóstico), validação 0 s.

Seleção por geração: g0:120 g2:120 g4:120 g6:121 g8:120 g10:118 g12:118 g14:122 g16:103 g18:106 g20:102 — **sem melhora**: sem melhora: nenhuma geração passou a de partida (o Tático) na seleção por mais de 1.0 erros-padrão (144 lutas, 120 êxitos na partida, 20 gerações)

Escolhida no banco: **71.0%** (antes da correção 71.0%), Tático 71.0% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 60% (antes 60%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 120 | 71.0 | 71.0 | 71.0 | 60 / 60 | rota +0, aberto +0, dupla +0, fuga +0 |

### Assassino · s1

`s1:g=20,p=16,e=24,seed=1` — 20 gerações feitas, escolhida a 12; seleção: 144 lutas, êxitos início 32 → escolhida 42. Treino 84 s (sem o diagnóstico), validação 13 s.

Seleção por geração: g0:32 g2:32 g4:32 g6:32 g8:34 g10:41 g12:42 g14:28 g16:28 g18:27 g20:33

Escolhida no banco: **25.2%** (antes da correção 24.4%), Tático 27.8% → **-2.6** (antes -3.4); pior célula -39 (Especialista · fuga); perseguições 52% (antes 43%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 32 | 27.8 | 27.8 | 27.8 | 48 / 48 | rota +0, aberto +0, dupla +0, fuga +0 |

### Assassino · s2

`s2:g=20,p=16,e=24,seed=2` — 12 gerações feitas (parou cedo), escolhida a 0; seleção: 144 lutas, êxitos início 33 → escolhida 33. Treino 50 s (sem o diagnóstico), validação 0 s.

Seleção por geração: g0:33 g2:33 g4:30 g6:30 g8:27 g10:21 g12:19 — **sem melhora**: sem melhora: nenhuma geração passou a de partida (o Tático) na seleção por mais de 1.0 erros-padrão (144 lutas, 33 êxitos na partida, 12 gerações)

Escolhida no banco: **27.8%** (antes da correção 27.8%), Tático 27.8% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 48% (antes 48%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 33 | 27.8 | 27.8 | 27.8 | 48 / 48 | rota +0, aberto +0, dupla +0, fuga +0 |

### Mago · s1

`s1:g=20,p=16,e=24,seed=1` — 20 gerações feitas, escolhida a 20; seleção: 144 lutas, êxitos início 76 → escolhida 84. Treino 90 s (sem o diagnóstico), validação 15 s.

Seleção por geração: g0:76 g2:76 g4:77 g6:82 g8:83 g10:78 g12:77 g14:77 g16:76 g18:80 g20:84

Escolhida no banco: **49.6%** (antes da correção 45.8%), Tático 46.6% → **+3.0** (antes -0.8); pior célula -17 (Mago · rota); perseguições 48% (antes 2%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 76 | 46.6 | 46.6 | 46.6 | 38 / 38 | rota +0, aberto +0, dupla +0, fuga +0 |

### Mago · s2

`s2:g=20,p=16,e=24,seed=2` — 12 gerações feitas (parou cedo), escolhida a 0; seleção: 144 lutas, êxitos início 83 → escolhida 83. Treino 60 s (sem o diagnóstico), validação 0 s.

Seleção por geração: g0:83 g2:83 g4:83 g6:83 g8:78 g10:78 g12:78 — **sem melhora**: sem melhora: nenhuma geração passou a de partida (o Tático) na seleção por mais de 1.0 erros-padrão (144 lutas, 83 êxitos na partida, 12 gerações)

Escolhida no banco: **46.6%** (antes da correção 46.6%), Tático 46.6% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 38% (antes 38%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 83 | 46.6 | 46.6 | 46.6 | 38 / 38 | rota +0, aberto +0, dupla +0, fuga +0 |

### Atirador · s1

`s1:g=20,p=16,e=24,seed=1` — 12 gerações feitas (parou cedo), escolhida a 0; seleção: 144 lutas, êxitos início 65 → escolhida 65. Treino 57 s (sem o diagnóstico), validação 0 s.

Seleção por geração: g0:65 g2:65 g4:64 g6:63 g8:62 g10:62 g12:62 — **sem melhora**: sem melhora: nenhuma geração passou a de partida (o Tático) na seleção por mais de 1.0 erros-padrão (144 lutas, 65 êxitos na partida, 12 gerações)

Escolhida no banco: **38.1%** (antes da correção 38.1%), Tático 38.1% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 40% (antes 40%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 65 | 38.1 | 38.1 | 38.1 | 40 / 40 | rota +0, aberto +0, dupla +0, fuga +0 |

### Atirador · s2

`s2:g=20,p=16,e=24,seed=2` — 20 gerações feitas, escolhida a 12; seleção: 144 lutas, êxitos início 46 → escolhida 50. Treino 83 s (sem o diagnóstico), validação 13 s.

Seleção por geração: g0:46 g2:46 g4:46 g6:46 g8:49 g10:49 g12:50 g14:49 g16:49 g18:49 g20:49

Escolhida no banco: **38.7%** (antes da correção 38.5%), Tático 38.1% → **+0.6** (antes +0.4); pior célula -6 (Atirador · rota); perseguições 40% (antes 38%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 46 | 38.1 | 38.1 | 38.1 | 40 / 40 | rota +0, aberto +0, dupla +0, fuga +0 |

### Controlador · s1

`s1:g=20,p=16,e=24,seed=1` — 20 gerações feitas, escolhida a 20; seleção: 144 lutas, êxitos início 49 → escolhida 56. Treino 111 s (sem o diagnóstico), validação 22 s.

Seleção por geração: g0:49 g2:49 g4:49 g6:50 g8:48 g10:48 g12:48 g14:54 g16:55 g18:55 g20:56

Escolhida no banco: **29.4%** (antes da correção 29.4%), Tático 29.6% → **-0.2** (antes -0.2); pior célula -28 (Atirador · rota); perseguições 14% (antes 14%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 49 | 29.6 | 29.6 | 29.6 | 14 / 14 | rota +0, aberto +0, dupla +0, fuga +0 |

### Controlador · s2

`s2:g=20,p=16,e=24,seed=2` — 20 gerações feitas, escolhida a 8; seleção: 144 lutas, êxitos início 31 → escolhida 49. Treino 109 s (sem o diagnóstico), validação 14 s.

Seleção por geração: g0:31 g2:31 g4:33 g6:34 g8:49 g10:46 g12:46 g14:32 g16:32 g18:32 g20:34

Escolhida no banco: **32.5%** (antes da correção 31.3%), Tático 29.6% → **+3.0** (antes +1.8); pior célula -39 (Lutador · fuga); perseguições 14% (antes 0%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 31 | 29.6 | 29.6 | 29.6 | 14 / 14 | rota +0, aberto +0, dupla +0, fuga +0 |

### Especialista · s1

`s1:g=20,p=16,e=24,seed=1` — 20 gerações feitas, escolhida a 0; seleção: 144 lutas, êxitos início 75 → escolhida 75. Treino 94 s (sem o diagnóstico), validação 0 s.

Seleção por geração: g0:75 g2:75 g4:75 g6:72 g8:77 g10:68 g12:67 g14:69 g16:70 g18:74 g20:70 — **sem melhora**: sem melhora: nenhuma geração passou a de partida (o Tático) na seleção por mais de 1.0 erros-padrão (144 lutas, 75 êxitos na partida, 20 gerações)

Escolhida no banco: **42.1%** (antes da correção 42.1%), Tático 42.1% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 21% (antes 21%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 75 | 42.1 | 42.1 | 42.1 | 21 / 21 | rota +0, aberto +0, dupla +0, fuga +0 |

### Especialista · s2

`s2:g=20,p=16,e=24,seed=2` — 12 gerações feitas (parou cedo), escolhida a 0; seleção: 144 lutas, êxitos início 78 → escolhida 78. Treino 56 s (sem o diagnóstico), validação 0 s.

Seleção por geração: g0:78 g2:78 g4:76 g6:76 g8:76 g10:76 g12:76 — **sem melhora**: sem melhora: nenhuma geração passou a de partida (o Tático) na seleção por mais de 1.0 erros-padrão (144 lutas, 78 êxitos na partida, 12 gerações)

Escolhida no banco: **42.1%** (antes da correção 42.1%), Tático 42.1% → **+0.0** (antes +0.0); pior célula +0 (Tanque · rota); perseguições 21% (antes 21%).

| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |
|---|---|---|---|---|---|---|
| 0 | 78 | 42.1 | 42.1 | 42.1 | 21 / 21 | rota +0, aberto +0, dupla +0, fuga +0 |

### Resumo

| classe | variante | banco | Tático | diferença | diferença no banco antes | escolhida / feitas | treino s | total s (com diagnóstico) |
|---|---|---|---|---|---|---|---|---|
| Tanque | s1 | 49.0 | 49.0 | +0.0 | +0.0 | 0/12 | 82 | 108 |
| Tanque | s2 | 49.0 | 49.0 | +0.0 | +0.0 | 0/12 | 64 | 82 |
| Lutador | s1 | 71.0 | 71.0 | +0.0 | +0.0 | 0/12 | 61 | 84 |
| Lutador | s2 | 71.0 | 71.0 | +0.0 | +0.0 | 0/20 | 100 | 125 |
| Assassino | s1 | 25.2 | 27.8 | -2.6 | -3.4 | 12/20 | 84 | 115 |
| Assassino | s2 | 27.8 | 27.8 | +0.0 | +0.0 | 0/12 | 50 | 64 |
| Mago | s1 | 49.6 | 46.6 | +3.0 | -0.8 | 20/20 | 90 | 121 |
| Mago | s2 | 46.6 | 46.6 | +0.0 | +0.0 | 0/12 | 60 | 76 |
| Atirador | s1 | 38.1 | 38.1 | +0.0 | +0.0 | 0/12 | 57 | 74 |
| Atirador | s2 | 38.7 | 38.1 | +0.6 | +0.4 | 12/20 | 83 | 112 |
| Controlador | s1 | 29.4 | 29.6 | -0.2 | -0.2 | 20/20 | 111 | 150 |
| Controlador | s2 | 32.5 | 29.6 | +3.0 | +1.8 | 8/20 | 109 | 143 |
| Especialista | s1 | 42.1 | 42.1 | +0.0 | +0.0 | 0/20 | 94 | 112 |
| Especialista | s2 | 42.1 | 42.1 | +0.0 | +0.0 | 0/12 | 56 | 72 |

## Rodada 7 — o aceite contra o ruído (13/12/2026, depois das Rodadas 28 e 29)

Revisão dos commits recentes. A Rodada 28 mudou lutas (escudo passivo do Malphite; a janela de planos só quando
pedida). O Tático tem os mesmos números da rodada 6 no banco e na seleção (mesmos êxitos de partida nos 8 treinos), mas
os treinos que andaram divergem (Mago s1, Atirador s2, Assassino s1): as lutas de treino, com campeões que o banco não
tem, mudaram. Não é falta de determinismo: o Assassino s1 repetido deu o mesmo resultado (+2 de 46, geração 10 de 20). Mesmo relatório, 4 classes x 2 sementes, banco só no fim
(`-Dtune.bankEvery=1000`), agora com o ganho pareado no banco inteiro:

| classe | semente | banco | Tático | diferença | ganhas − perdidas / diferentes = erros-padrão | aceite antes | com `z_media: 1` |
|---|---|---|---|---|---|---|---|
| Mago | s1 | 48,4 | 46,6 | +1,8 | +9 / 87 = 0,96 | aceita | recusada |
| Mago | s2 | 46,6 | 46,6 | 0 | - | sem melhora | sem melhora |
| Controlador | s1 | 28,4 | 29,6 | −1,2 | −6 / 44 = −0,9 | recusada | recusada |
| Controlador | s2 | 32,5 | 29,6 | +3,0 | +15 / 39 = 2,4 | aceita | **aceita** |
| Atirador | s1 | 38,1 | 38,1 | 0 | - | sem melhora | sem melhora |
| Atirador | s2 | 37,3 | 38,1 | −0,8 | −4 / 22 = −0,9 | recusada | recusada |
| Assassino | s1 | 28,2 | 27,8 | +0,4 | +2 / 46 = 0,3 | aceita | recusada |
| Assassino | s2 | 27,8 | 27,8 | 0 | - | sem melhora | sem melhora |

O Assassino s1 deu −2,6 na rodada 6 e +0,4 agora: a mesma receita, lutas um pouco diferentes. Com "qualquer ganho na
média" ele entraria em uso; é ruído. O Mago s1 (+1,8) caiu de +3,0 e fica logo abaixo de 1 erro-padrão. Só o
Controlador s2 mostra um ganho que o banco sustenta.

Relatório completo (resumo copiado de `target/tune/r7-z.md`):

| classe | variante | banco | Tático | diferença | diferença no banco antes | lutas ganhas − perdidas / diferentes = erros-padrão | aceite | escolhida / feitas | treino s | total s (com diagnóstico) |
|---|---|---|---|---|---|---|---|---|---|---|
| Mago | s1 | 48.4 | 46.6 | +1.8 | -0.6 | +9 / 87 = 1.0 | aceita | 8/20 | 125 | 170 |
| Mago | s2 | 46.6 | 46.6 | +0.0 | +0.0 | - | sem melhora | 0/12 | 66 | 83 |
| Controlador | s1 | 28.4 | 29.6 | -1.2 | -1.0 | -6 / 44 = -0.9 | recusada | 20/20 | 132 | 167 |
| Controlador | s2 | 32.5 | 29.6 | +3.0 | +1.8 | +15 / 39 = 2.4 | aceita | 8/20 | 118 | 149 |
| Atirador | s1 | 38.1 | 38.1 | +0.0 | +0.0 | - | sem melhora | 0/12 | 54 | 68 |
| Atirador | s2 | 37.3 | 38.1 | -0.8 | -0.8 | -4 / 22 = -0.9 | recusada | 14/20 | 75 | 104 |
| Assassino | s1 | 28.2 | 27.8 | +0.4 | +0.4 | +2 / 46 = 0.3 | aceita | 10/20 | 86 | 111 |
| Assassino | s2 | 27.8 | 27.8 | +0.0 | +0.0 | - | sem melhora | 0/12 | 48 | 61 |

## Rodada 8 — 200 gerações em vez de 20 (13/12/2026)

Pergunta: o treino para cedo demais? Mesmo relatório, 3 treinos com 200 gerações e sem paciência (`pac=0`), o banco
inteiro medido a cada 20 gerações só como diagnóstico (a geração continua escolhida pela seleção). Os dois que tinham
ganho na rodada 7 (Controlador s2, Mago s1) e um que parou sem melhora (Atirador s1).

| classe | semente | escolhida / feitas | banco − Tático (20 gerações, rodada 7) | banco − Tático (200 gerações) | ganhas − perdidas / diferentes = erros-padrão | aceite | tempo |
|---|---|---|---|---|---|---|---|
| Controlador | s2 | 120/200 | +3,0 | **+8,1** | +41 / 91 = 4,3 | aceita | 22,9 min |
| Mago | s1 | 34/200 | +1,8 | **+6,3** | +32 / 116 = 3,0 | aceita | 19,7 min |
| Atirador | s1 | 194/200 | 0 (sem melhora) | +1,6 | +8 / 84 = 0,9 | recusada | 16,0 min |

O banco (diferença para o Tático) a cada 20 gerações:

| geração | 0 | 20 | 40 | 60 | 80 | 100 | 120 | 140 | 160 | 180 | 200 |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Controlador s2 | 0 | +6,9 | +5,7 | +5,9 | +5,5 | +5,1 | +8,1 | +5,5 | +5,5 | +4,5 | +3,5 |
| Mago s1 | 0 | +1,6 | +6,8 | +6,2 | +4,6 | +6,4 | +4,6 | +1,4 | +2,6 | −1,6 | −2,4 |
| Atirador s1 | 0 | +4,4 | +4,4 | +2,4 | +0,4 | +2,8 | +2,4 | +1,6 | −1,8 | −1,4 | −1,8 |

O que mostra:

- **Mais gerações ajudam, e muito.** O ganho que as 20 gerações deixavam na mesa aparece entre a geração 20 e a 40 nos
  três: no banco, +4,4 a +6,9 já na 20 (o treino curto tinha escolhido a 8 no Controlador e no Mago). A paciência de 6
  medidas (12 gerações) parou o Atirador s1 antes do ganho dele (a seleção só subiu na geração 18).
- **Depois de umas 40 a 120 gerações a rede piora.** No fim o Mago e o Atirador ficam abaixo do Tático. 200 gerações
  não é o orçamento certo; o que importa é escolher a geração.
- **A escolha pela seleção (144 lutas) erra com muitas medidas.** No Atirador, a seleção teve o pico na geração 194
  (75 êxitos, um salto isolado) e escolheu uma rede de +1,6 no banco quando a da 20 a 40 dava +4,4: com 100 medidas,
  o maior valor de uma seleção ruidosa tende a ser sorte (a "maldição do vencedor" que a margem só ataca em parte).
- Os números do banco a cada 20 gerações não podem escolher a geração (seria escolher no próprio banco que aceita);
  servem para ver a curva. Cada linha é um treino com uma semente.

Tempo: 5,6 s por geração no Controlador, 4,6 no Mago, 3,6 no Atirador (20 threads), mais 3 a 4 min do diagnóstico.

Próximo passo sugerido (a medir antes, como sempre): um teto de 60 gerações, paciência maior (15 medidas = 30
gerações) e uma seleção menos ruidosa (2 sementes = 288 lutas), nas 7 classes.

## Rodada 9 — um treino mais guiado (13/12/2026)

A rodada 8 mostrou duas falhas: a rede se perde depois do pico (o Mago e o Atirador terminam as 200 gerações abaixo do
Tático) e a seleção de 144 lutas escolhe mal (preferiu a geração 8 do Controlador, +3,0 no banco, à 20, +6,9; no
Atirador, um pico de sorte na 194). Duas mudanças:

- **Volta à escolhida** (`selecao.volta`, `voltas`, `passo_na_volta`; `Trainer.Listener.rewind`): depois de haver uma
  geração escolhida, 5 medidas seguidas sem outra melhor e a atual abaixo dela, o treino volta aos pesos da escolhida,
  o Adam recomeça e o passo cai à metade. Na segunda vez que isso aconteceria, para. Sem volta configurada nada muda
  (o Adam conta os passos como antes; golden e os outros treinos iguais).
- **Seleção maior**: 3 sementes = 432 lutas no formato do banco (o mesmo tamanho dele), medidas a cada 4 gerações em vez
  de 2 (o custo por geração sobe ~8%).

Mesmos 3 treinos, teto de 100 gerações, sem paciência (`pac=0,every=4,sels=3,volta=5,voltas=2,vpasso=0.5`):

| classe | semente | 20 gerações (r7) | 200 gerações (r8) | guiado, até 100 (r9) | ganhas − perdidas / diferentes = erros-padrão | aceite | voltas | treino |
|---|---|---|---|---|---|---|---|---|
| Controlador | s2 | +3,0 | +8,1 (19 min) | **+6,9** | +35 / 77 = 4,0 | aceita | 52 → 32, 92 → 72 | 10,3 min |
| Mago | s1 | +1,8 | +6,3 (15 min) | **+6,5** | +33 / 119 = 3,0 | aceita | 48 → 28, 92 → 72 | 7,5 min |
| Atirador | s1 | 0 (sem melhora) | +1,6, recusada (12 min) | **+4,4** | +22 / 40 = 3,5 | aceita | 48 → 28, 68 → 28 | 7,2 min |

(banco − Tático no banco inteiro; "treino" sem o diagnóstico do banco a cada 20 gerações.)

- Os três passam o aceite com folga (3 a 4 erros-padrão); com 20 gerações só o Controlador passava.
- A seleção maior escolhe onde o banco está alto: o Controlador escolhe a 72 (banco a cada 20: +6,9 / +5,7 / +6,3 /
  +7,5 / +8,3), o Atirador fica no patamar de +4,4 que o banco mostra da 20 à 100.
- Depois das voltas o banco não cai mais: o Controlador termina na 100 com +8,3, o Mago com +6,2.
- Um erro achado no caminho: a 1ª versão voltava também quando ainda não havia geração escolhida (para o início). O
  Mago voltou ao início na geração 20 e ficou com +3,4 (+17 / 61); o ganho do treino longo aparecia justamente na 24 a
  40. Corrigido (só volta com uma escolhida) e o Mago medido de novo (a linha acima). O Controlador e o Atirador só
  voltaram com uma escolhida: a correção não muda os deles.
- Cuidado: uma semente por classe, e duas delas (Controlador s2, Mago s1) eram as que já tinham ganho. As outras
  classes e sementes não foram medidas com esta receita, nem o ajuste fino dos campeões.

O seed passa a ter esta receita (`selecao: a_cada 4, sementes 3, volta 5, voltas 2, passo_na_volta 0.5`) com teto de
100 gerações na classe (completo; 60 no rápido) e paciência 8 (32 gerações sem mais êxitos que antes): nos três treinos
acima ela só pararia o Atirador, na geração 60, já no patamar escolhido. Os campeões: 40 (completo) e 24 (rápido), sem
medida. Como a receita mudou, a campanha manda de novo quem tinha falhado (`AiCampaignService.failedAgain`).

**Aviso (13/12/2026, à noite).** As rodadas 7 a 9 e a campanha de 13/12 rodaram numa worktree sem
`backend/data/meta/meta.json` (fora do git): sem a presença no meta, `LeagueService.ofClass` ordena os campeões só pela
qualidade da ficha e pelo nome, e o banco de validação usa outros campeões (chave `f2b7…` para o Mago, contra `032b…` no
app). As comparações entre receitas continuam valendo (todas no mesmo banco), mas os números absolutos não são os do
banco do app: no banco do app, a IA v2 do Mago fica +4,6 acima do Tático, e não −0,2. As classes e os campeões foram
postos de novo na fila do próprio app, que usa o banco certo e valida também a IA em uso nele.
