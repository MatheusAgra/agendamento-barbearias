## 1. Gravar o histórico diário no servidor

- [x] 1.1 Criar migração para uma tabela com uma amostra por data civil, valor não negativo e proteção contra duplicar a mesma data.
- [x] 1.2 Agendar a captura do valor da receita recorrente no fechamento de cada dia em `America/Sao_Paulo`.
- [x] 1.3 Remover amostras anteriores ao primeiro dia do mês de três meses atrás, preservando os registros mensais existentes.

## 2. Disponibilizar os dados da Visão geral

- [x] 2.1 Retornar a série diária disponível e o valor atual calculado para hoje, mantendo os pontos mensais usados nos períodos mais longos.
- [x] 2.2 Aceitar os períodos de 3, 6 e 12 meses sem alterar os demais indicadores da Visão geral.

## 3. Atualizar o gráfico

- [x] 3.1 Adicionar as opções “3 meses”, “6 meses” e “12 meses”, iniciar em “3 meses” e mostrar a faixa do primeiro dia do mês de três meses atrás até hoje.
- [x] 3.2 Combinar a série diária retida com os pontos mensais mais antigos, sem duplicar meses nem preencher dias sem dados.
- [x] 3.3 Aplicar o preenchimento azul de baixa opacidade sob a linha e manter marcadores visíveis somente nos pontos mensais.
- [x] 3.4 Mostrar data e valor no ponteiro, por toque e pelo teclado; atualizar a tabela acessível para expor os valores do período.

## 4. Registrar decisões e verificações

- [x] 4.1 Registrar em `docs/product-decisions.md` a captura diária no fechamento, o fuso e a janela de retenção confirmados pelo usuário.
- [x] 4.2 Atualizar `docs/verification.md` somente com as conferências realizadas e as limitações observadas.
