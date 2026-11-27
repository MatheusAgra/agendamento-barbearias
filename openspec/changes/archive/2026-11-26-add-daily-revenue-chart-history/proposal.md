## Why

O gráfico atual usa somente uma amostra por mês, então não permite acompanhar a variação diária da receita recorrente. A pessoa também precisa de um período mais curto e de uma leitura visual mais clara para consultar esses dados sem sobrecarregar o painel.

## What Changes

- Guardar uma amostra diária do valor de receita recorrente mensal, com retenção desde o primeiro dia do mês de três meses atrás até a data atual. As novas amostras começam quando a mudança for implantada; não há histórico diário exato para recuperar antes disso.
- Fazer “3 meses” mostrar o período do primeiro dia do mês de três meses atrás até hoje. Por exemplo, em 15 de outubro, o gráfico cobre 1º de julho a 15 de outubro. Manter dados mensais para as opções de seis e doze meses, sem inventar valores nos dias que não foram registrados.
- Incluir “3 meses” entre as opções do gráfico e torná-la a opção inicial.
- Mostrar o valor e a data do dia correspondente ao apontar para a linha, mantendo marcadores destacados somente nos fechamentos mensais.
- Preencher a área sob a linha com azul de baixa opacidade, respeitando lacunas de dados.

## Capabilities

### New Capabilities
- `platform-revenue-history`: registro limitado e consulta diária da receita recorrente no painel da plataforma, combinado com o histórico mensal já disponível.

### Modified Capabilities
- Nenhuma.

## Impact

- Interface: `frontend/src/features/platform/overview/RevenueChart.tsx`, estilos do gráfico e tipos da resposta da Visão geral.
- Servidor: resposta e consulta da Visão geral, gravação diária idempotente e remoção de amostras fora do período definido.
- Banco: nova estrutura para uma amostra agregada por data, sem armazenar eventos individuais de assinatura.
- Documentação: registrar o intervalo, a definição do valor e as conferências efetivamente realizadas.
- Sem novas dependências ou mudanças nas regras comerciais de assinaturas.
