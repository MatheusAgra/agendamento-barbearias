# Tasks

## 1. Recuperação de dias perdidos no servidor

- [x] 1.1 Adicionar consultas no `PlatformReadRepository` para ler o snapshot diário mais recente (`daily_platform_snapshots`) e o último snapshot mensal anterior ao mês corrente (`monthly_platform_snapshots`), verificando a compilação do módulo servidor.
- [x] 1.2 Implementar em `DailyRevenueSnapshotJob` o método transacional de recuperação na inicialização (`ApplicationReadyEvent`) e no fechamento diário (`@Scheduled`), preenchendo dias fechados perdidos dentro da retenção com a receita do dia anterior salvo (ou do último snapshot mensal anterior quando a tabela diária estiver vazia), sem inventar valores quando não houver nenhuma referência prévia.
- [x] 1.3 Adicionar testes de integração em `PlatformApiIntegrationTest` cobrindo recuperação de múltiplos dias perdidos com valor do dia anterior, início a partir do último snapshot mensal quando a tabela diária está vazia, ausência de invenção quando não há snapshots prévios e captura normal à meia-noite; executar a suíte de testes do servidor com PostgreSQL real e registrar eventuais falhas preexistentes.

## 2. Alinhamento e limites do gráfico na interface

- [x] 2.1 Atualizar `RevenueChart.tsx` para posicionar pontos mensais históricos, rótulos do eixo X e bolinhas de foco no início de cada mês (`YYYY-MM-01` ou primeiro ponto válido do mês) e encerrar o eixo horizontal no último ponto com valor registrado, sem espaço vazio à direita.
- [x] 2.2 Executar `npm.cmd run check:frontend`, `npm.cmd run build:frontend` e `npm.cmd run check:references`, confirmando zero erros de tipos, lint ou build.

## 3. Verificação integrada no ambiente local e documentação

- [x] 3.1 Reconstruir o JAR do servidor (`backend/target/backend-0.0.0-SNAPSHOT.jar`), reiniciar o contêiner `backend` no Docker e conferir em `daily_platform_snapshots` e via navegador integrado (`http://127.0.0.1:5173/`) que novembro está contínuo até hoje, as bolinhas de foco estão alinhadas no início de cada mês junto aos rótulos e não há espaço vazio à direita.
- [x] 3.2 Atualizar `docs/product-decisions.md` e `docs/verification.md` registrando a regra de preenchimento de dias perdidos com o valor do dia anterior, o alinhamento mensal no gráfico e as verificações executadas com suas limitações.
