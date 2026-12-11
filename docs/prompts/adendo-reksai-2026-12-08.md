# Adendo: status da Rek'Sai medidos no Treino (08/12/2026, ainda no 7.3g)

> Aplique **antes** do `prompt-patch-7-3h.md`. Estes números são do 7.3g e são o "antes" da nota do 7.3h. O
> 7.3h sobe a VdM para 350 e a VdA por nível; quem aplica isso é o prompt do patch.

Prints em `capturas/reksai-status-2026-12-08/`, todos sem itens:
- nível 1 sem ponto na W;
- nível 1 com 1 ponto na W, nas duas formas;
- nível 15 com 4 pontos na W, nas duas formas;
- a página de runas.

## O que os prints mostram
| | nível 1 | nível 15 |
|---|---|---|
| DdA | 62 | 118 |
| Vida | 630 | 2422 |
| Armadura / RM | 46 / 38 | 109 / 66 |
| VdA (com os 3% da Lenda: Espontaneidade) | 0,82 | 0,91 |
| Reg. Vida | 7 | 16 |
| VdM, forma Emergida (com ou sem ponto na W) | **345** | **345** |
| VdM, forma Escavada | **370** (W nível 1) | **385** (W nível 4) |

- **A página de runas não tem Inabalável:** Conquistador, Brutal, Até a Morte, Lenda: Espontaneidade e Crescimento
  Excessivo, este com o bônus de Vida em 0. Armadura, RM, Vida e DdA não estão inflados.
- **Só a VdA tem runa no meio,** e o seed já desconta (0,80 e 0,89).
- **Escavar** dá +25 de VdM no nível 1 e +40 no nível 4. Bate com o texto do 7.3g (25/30/35/40).
- **Fora a VdM, nada muda entre as formas** no painel: Vida, resistências, DdA, VdA e Fúria são iguais.

## O que mudar
Em `campeoes_7_3g.yml`, Rek'Sai:
- `status.VdM: 345`, com o comentário: "medida no Treino (08/12/2026), forma Emergida; a Escavada soma o bônus
  de Escavar". Sai a estimativa de 340 e a nota do "548".
- `inabalavel_na_colecao: nao` (a página padrão não tem Inabalável).
- **O comentário dos status:** registre que os números do nível 1 e do nível 15 foram reconferidos nos prints de
  08/12. Não mudaram.

Na ficha da Arena (Rodada 25, Parte 4):
- a forma Escavada soma à VdM o valor de Escavar pelo nível da W (25/30/35/40), por `niveis`;
- nenhum outro status muda com a forma.

Teste: um teste de status confere 345 / 370 / 385 nos três casos acima.

> Nos prints, a ordem que o usuário escreveu ("nível 1 submersa" no primeiro) não bate com os números. O
> primeiro print tem 345, igual ao sem ponto na W, e o segundo tem 370. Pelo texto de Escavar, a forma de 370/385 é
> a Escavada, e os arquivos já estão nomeados assim. Se o usuário disser o contrário, vale o que ele disser.
