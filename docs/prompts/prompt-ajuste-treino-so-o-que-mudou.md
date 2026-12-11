# Ajuste rápido: um patch novo só invalida a IA do que mudou

> Prompt curto para o Claude Code, no branch `main`. **Rode antes de treinar as IAs de todos os campeões** (no
> notebook ou aqui). Commit único, sem push; registre em `docs/rodada-21.md`, numa seção "Depois: só o que mudou".

## O problema
Em `AiCampaignService.needs`, qualquer troca de patch marca **todas** as IAs como "patch mudou". Isso inclui as de
classe e as dos campeões que o patch nem tocou. O 7.3h mexeu em 11 campeões, 2 itens e o Teleporte, e mesmo assim faria
a campanha treinar de novo os 143 e as 7 classes. Com um patch a cada duas semanas, quase todo treino vira desperdício.

O contrário também falha: o `sheetHash` só cobre a ficha de Arena (`kits`). Uma mudança de status base (ex.: o DdA
do Viego no 7.3h, de 60 para 64) não marca nada.

## O que fazer
- **Patch sozinho não invalida.** Uma IA treinada em outro patch continua valendo se nada do que ela usa mudou.
  - Na tabela dos 143 aparece "treinada no 7.3g · ainda vale (nada dela mudou)".
  - A diferença de patch continua visível, só não é motivo de treino.
- **O que invalida a IA de um campeão** (a "impressão" dela, guardada na versão salva da liga):
  - a ficha de Arena (o hash de hoje);
  - os status base e por nível dele no catálogo do patch (`campeoes_*.yml`, só os números de combate);
  - os itens e as runas que as builds da liga dele usam, só os números que entram na luta;
  - o esquema de observação (`compatible()`, como hoje).

  O motivo aparece na tela. Ex.: "status mudou (DdA 60 → 64)", "item da build mudou (Espada do Rei Destruído)".
- **IA de classe:** invalida quando a impressão de mais de X% dos membros da classe mudou (seed, padrão 20%), ou
  quando a de um membro muito presente na liga mudou. Com o motivo.
- **IAs salvas antes deste ajuste** não têm a impressão nova. Para elas:
  - calcule a impressão com o catálogo do patch em que foram treinadas;
  - se esse catálogo não existir mais, use o `gamePatch` gravado e considere válida só se o patch for o atual.
- **"Forçar" continua existindo** para treinar tudo de propósito.
- **O `tools/importar_ias_treinadas.py`:** a IA de outro patch entra com a impressão dela e é julgada pela mesma regra.
  O aviso fica só informativo.
- **No doc:** a regra e uma estimativa do que o 7.3h teria invalidado com ela e sem ela (campeões e classes). Rode
  `needs` contra o catálogo 7.3g × 7.3h, se o patch já entrou.

🎯 **Testes:**
- com o patch trocado e nada mais, `needs` devolve nulo;
- mudar um status base de um campeão invalida só ele;
- mudar um número de item invalida quem tem esse item na build da liga;
- uma classe invalida quando passa do limiar;
- uma IA antiga, sem impressão, no patch atual, continua valendo.

Java 11 / Spring Boot 2.7, sem dependências novas. Nenhuma regra cita campeão ou item por nome no código.
