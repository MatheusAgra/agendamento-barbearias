## Context

A API da Visão geral recebe `months=6` ou `months=12` e devolve uma lista mensal. O servidor calcula a receita recorrente mensal como a soma das mensalidades das assinaturas ativas; a tabela `monthly_platform_snapshots` guarda pontos mensais, mas não há rotina que registre valores por dia. O gráfico desenha um ponto para cada mês e não preenche a área sob a linha.

O usuário definiu que “3 meses” mostre o primeiro dia do mês de três meses atrás até a data atual. Por exemplo, em 15 de outubro, o período começa em 1º de julho e termina em 15 de outubro; isso inclui quatro nomes de mês, por decisão explícita. A retenção diária usa o mesmo intervalo. Os períodos mais antigos continuam disponíveis somente como pontos mensais.

## Goals / Non-Goals

**Goals:**
- Registrar e consultar uma amostra agregada da receita recorrente mensal por data civil.
- Tornar “3 meses” a seleção inicial e mostrar nessa opção os dias desde o primeiro dia do mês de três meses atrás até hoje.
- Preservar as opções de seis e doze meses, usando dados diários na faixa retida e dados mensais nos meses anteriores.
- Mostrar data e valor ao apontar, tocar ou navegar pelo teclado na linha, com marcadores visíveis somente nos pontos mensais.
- Preencher a região abaixo da linha com azul suave de baixa opacidade.
- Respeitar o limite diário de retenção definido pelo usuário e não inventar histórico ausente.

**Non-Goals:**
- Tratar a amostra como dinheiro recebido no dia; ela continua representando a mensalidade recorrente das assinaturas ativas.
- Guardar cada alteração de assinatura ou criar um histórico de eventos.
- Reconstituir valores diários anteriores à implantação.
- Criar atualizações em tempo real ou alterar regras comerciais de cobrança.

## Decisions

- **Uma amostra por dia, no fechamento civil.** Uma tarefa diária grava o valor calculado pela consulta atual de assinaturas ativas, com a data definida em `America/Sao_Paulo`. O registro terá uma linha por data e impedirá duplicidade. Esse desenho produz o histórico diário solicitado com baixo volume. Guardar cada alteração ao longo do dia aumentaria o volume e exigiria um histórico de eventos; calcular apenas ao abrir o painel não preservaria datas sem acesso. O valor de hoje continua vindo da consulta atual da Visão geral, para que o ponto de hoje não espere o fechamento.
- **Retenção diária com limite de calendário.** Manter registros desde o primeiro dia do mês de três meses antes do mês atual até hoje; remover registros anteriores. A opção “3 meses” mostra exatamente esse intervalo, incluindo todo o mês mais antigo e o mês atual até hoje. Como o rótulo cobre quatro nomes de mês, mostrar também as datas inicial e final do período.
- **Manter a série mensal existente.** Adicionar uma lista diária à resposta da Visão geral, sem substituir `history`. Na seleção de seis ou doze meses, desenhar pontos mensais anteriores ao início dos dados diários e a série diária dentro da faixa retida. Não duplicar pontos mensais onde a série diária já representa o mês.
- **Marcadores mensais sobre a linha diária.** Exibir um único marcador no último dia disponível de cada mês visível; no mês atual, usar o valor atual da Visão geral. Os demais dias não terão bolinhas. O ponteiro seleciona o dia mais próximo; toque e teclado oferecem a mesma consulta. A tabela acessível lista datas e valores do período selecionado.
- **Preenchimento abaixo da linha.** Usar a cor azul de destaque do sistema de design com opacidade baixa, desaparecendo em direção à base do gráfico. Se faltar um dia, deixar a lacuna na linha e interromper o preenchimento nesse trecho, sem interpolar valores.
- **Sem reconstrução diária.** Os pontos mensais já gravados não contêm mudanças de cada dia. O histórico diário começa com a implantação; datas anteriores continuam representadas somente pelos pontos mensais disponíveis.

## Risks / Trade-offs

- [O servidor pode estar indisponível no fechamento e deixar uma data sem amostra] → mostrar uma lacuna, sem estimar valores; a captura seguinte não deve fingir que representa o dia perdido.
- [Não há histórico diário para datas anteriores à implantação] → manter os pontos mensais existentes e deixar claro no gráfico quando a precisão muda de mês para dia.
- [O rótulo “3 meses” cobre quatro nomes de mês] → mostrar o intervalo exato de datas junto ao seletor para não esconder que o mês mais antigo aparece por inteiro.
- [O limite de armazenamento tem pouco efeito no volume de uma linha agregada por dia] → mantê-lo porque foi solicitado e porque reduz a faixa diária consultada; o principal ganho é a densidade visual previsível.

## Migration Plan

1. Criar uma tabela separada de amostras diárias, sem alterar os registros mensais existentes.
2. Implantar a captura diária, a leitura da série diária e a resposta da API junto com a interface que a consome.
3. Começar a preencher o histórico a partir da implantação; não copiar nem distribuir os pontos mensais entre dias.
4. Em caso de reversão da interface ou do servidor, deixar os pontos diários guardados; a tabela mensal permanece intacta.

## Open Questions

- Nenhuma. O usuário confirmou a captura no fechamento do dia em `America/Sao_Paulo` e definiu o intervalo desde o primeiro dia do mês de três meses atrás até hoje.
