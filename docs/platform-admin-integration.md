# Passagem da interface para o servidor

Data: 11/11/2026. Estado atualizado: primeira API (acordo de comunicação entre interface e servidor) implementada para entrada e consultas administrativas. As necessidades futuras continuam identificadas separadamente.

O novo fluxo combina interface e servidor por funcionalidade. Preservar Java, Spring Boot (estrutura da aplicação), Maven (preparação do servidor) e PostgreSQL (banco de dados) já escolhidos. As regras de produto estão em [platform-admin-requirements.md](platform-admin-requirements.md); a execução local está em [platform-overview.md](platform-overview.md).

## Acordo implementado no primeiro incremento

`GET` consulta dados; `POST` envia uma ação. Os endereços da plataforma exigem conta individual autenticada com papel `PLATFORM_OWNER` ou `PLATFORM_MANAGER`. Nenhum método de escrita comercial é permitido nessa área.

| Endereço | Entrada | Resposta |
| --- | --- | --- |
| `GET /api/session` | Sessão do navegador, quando existir | `authenticated`, `csrfToken`, `csrfHeaderName`, `user` ou `null` |
| `POST /api/session/login` | Formulário com `email` e `password`, mais cabeçalho de proteção recebido na consulta da sessão | Código 204 ao entrar; 401 genérico para credenciais recusadas |
| `POST /api/session/logout` | Sessão e cabeçalho de proteção | Código 204; sessão invalidada |
| `GET /api/platform/overview` | `months=6` ou `12` | Indicadores atuais, comparação disponível, histórico mensal e até três cobranças prioritárias |
| `GET /api/platform/barbershops` | `q`, `filter=all/active/overdue/cancelled`, `page=0`, `size=4` | `items`, `total`, `page`, `size` |
| `GET /api/platform/barbershops/{id}` | Identificador | `barbershop`, `subscriptions`, `invoices`; listas de detalhe limitadas a vinte itens cada |
| `GET /api/platform/subscriptions` | `q`, `page=0`, `size=10` | Lista paginada de assinaturas |
| `GET /api/platform/invoices` | `q`, `overdueOnly`, `page=0`, `size=10` | Lista paginada de cobranças |
| `GET /api/platform/invoices/{id}` | Identificador | Detalhe da cobrança |

O índice da primeira página é zero. O tamanho pode variar de 1 a 100; a busca tem limite de 120 caracteres. Símbolos como `%`, `_` e `\` são tratados literalmente. O total usa os mesmos filtros das linhas. As listas têm ordenação determinística.

### Entrada e proteção

O navegador mantém somente o identificador de sessão protegido contra leitura por scripts. Não guardar senhas ou identificadores de sessão no armazenamento da página. A proteção CSRF (impede envio de ações por outra página sem autorização) é obrigatória na entrada e na saída.

Após entrar, consultar `GET /api/session` novamente: o identificador e a proteção de formulário são renovados. Sessões duram até trinta minutos de inatividade e são encerradas ao sair ou reiniciar o servidor. Conexão protegida é a configuração normal; a exceção para HTTP fica no perfil local explícito.

Os códigos 401 e 403 significam, respectivamente, ausência de sessão válida e falta de autorização. A interface limpa os dados privados ao receber essas respostas. Ela apresenta mensagens próprias e não exibe detalhes internos do servidor. Os arquivos locais de credenciais ficam bloqueados também no servidor de desenvolvimento da interface.

### Dados e medidas

O formato exato é definido pelos registros Java em `backend/src/main/java/com/barberplatform/platform/api/` e pelos tipos da interface em `frontend/src/features/platform/overview/overview.types.ts`.

- `OverviewResponse` contém `asOf`, `currency`, `monthlyRecurringRevenueMinor`, `activeBarbershops`, `activeSubscriptions`, `overdueAmountMinor`, `overdueCount`, `revenueChangePercent`, `barbershopChange`, `history` e `overdueInvoices`.
- Valores com sufixo `Minor` são centavos inteiros; a moeda é BRL (real) nesta versão.
- `revenueChangePercent` é uma porcentagem; `barbershopChange` é uma diferença absoluta de quantidade, não uma porcentagem. Sem base comparável, são nulos.
- Cada ponto do histórico tem `month` no formato `YYYY-MM` e `amountMinor`, que pode ser nulo quando faltar registro. Zero é um valor real.
- A posição atual do resumo usa um único instante em America/Sao_Paulo e uma leitura consistente do banco durante a consulta.
- `hasOverdueInvoice` não altera automaticamente a situação cadastral ou a assinatura. O filtro `cancelled` representa “Assinatura cancelada”.
- Histórico anterior depende dos registros mensais existentes; a rotina para produzi-los ainda não foi implementada. Não extrapolar o presente para preencher meses anteriores.

## Responsabilidades

| Interface | Servidor | Decisão conjunta |
| --- | --- | --- |
| Organização visual, navegação, apresentação e interação | Identificação, autorização e alcance de cada consulta | Endereços, parâmetros e mensagens |
| Apresentar números e datas no idioma escolhido | Calcular indicadores, saldos, atraso e posições históricas | Moeda, fuso, referência temporal e arredondamento |
| Capturar campos e mostrar validações | Validar novamente os campos e regras comerciais | Obrigatoriedade dos campos e nomes dos estados |
| Estados de carregamento, ausência e erro | Persistir alterações e confirmar pagamentos com o provedor | Atualização após alterações e comportamento em conflito |

Não será necessário entregar o servidor completo para começar a montar os blocos visuais. Para conectar a tela real, o acordo de dados, a identificação e as permissões precisam estar disponíveis. Uma demonstração local não comprova a proteção da aplicação.

## Necessidades do planejamento original e próximas entregas

| Operação necessária | Entrada a combinar | Saída necessária |
| --- | --- | --- |
| Consultar pessoa atual | Sessão válida | Nome, perfil, alcance e ações permitidas |
| Consultar indicadores | Período/posição e alcance autorizado | Valores, unidades, comparação, data de apuração |
| Consultar evolução financeira | Medida aprovada, mês final e 6/12 meses | Meses em ordem, valores, ausência de dados identificada |
| Consultar cobranças vencidas | Ordenação aprovada, limite e filtros | Identificadores, barbearia, saldo, vencimento, situação e total |
| Consultar barbearias | Busca, situação aprovada, ordenação e página | Linhas, identificadores estáveis e total filtrado |
| Consultar detalhe | Identificador do recurso | Campos permitidos ao perfil atual |
| Conferir elegibilidade de cadastro | Responsável/assinatura vinculados | Confirmação conferida pelo servidor e motivo de recusa |
| Cadastrar barbearia | Campos aprovados e vínculo elegível | Recurso criado ou erros específicos; sem contornar pagamento |

A lista acima preserva necessidades de produto. As consultas deste incremento estão cobertas pelos endereços implementados; elegibilidade e cadastro ficaram fora da primeira entrega somente de leitura. Não criar esses endereços nem exceções de pagamento por inferência.

## Diretrizes para evoluir o acordo

- Identificadores opacos e estáveis: a interface não calcula nem interpreta seu conteúdo.
- Valores financeiros inteiros em centavos e moeda explícita; porcentagens com unidade e base de comparação definidas.
- Instantes em formato internacional com fuso explícito; datas civis separadas quando não representarem um instante.
- Cada consulta informa sua data de apuração e alcance; uma atualização não mistura blocos de posições incompatíveis.
- Resposta diferencia valor zero, ausência de informação e falha. Uma lista vazia não significa erro.
- Resposta de lista informa total após os mesmos filtros usados nas linhas; totais financeiros vêm de consulta completa, não da página visível.
- Erros possuem código estável para tratamento, mensagem adequada ao usuário e campos inválidos quando couber. Não devolver detalhes internos ou credenciais.
- Campos de ações permitidas ajudam a apresentação, mas não substituem a autorização da operação no servidor.
- Uma ação recusada por dados alterados deve permitir recarregar o recurso antes de repetir. Não repetir automaticamente operações de cobrança ou cadastro sem garantia de efeito único definida no servidor.

Campos novos de erro, ações permitidas e operações comerciais precisam de acordo antes de implementação. Eles não fazem parte das respostas atuais apenas por constarem como diretrizes acima. A receita recorrente representa mensalidades ativas; ela não equivale a dinheiro recebido.

## Falhas que a integração deve distinguir

| Situação | Efeito na interface |
| --- | --- |
| Pessoa não identificada ou sessão encerrada | Encaminhar para a entrada definida, limpando dados privados da sessão anterior |
| Pessoa identificada sem permissão | Mostrar acesso indisponível, sem tentar contornar por outra consulta |
| Recurso inexistente ou indisponível ao perfil | Mensagem definida com o servidor, sem revelar existência de dados alheios |
| Campo inválido | Explicar perto do campo e preservar entradas válidas |
| Dados alterados desde a leitura | Solicitar atualização antes de confirmar de novo |
| Limite temporário de consultas | Informar espera e respeitar prazo de nova tentativa |
| Falha temporária ou falta de conexão | Estado localizado e nova tentativa; preservar o último dado com indicação de desatualização |

## Lista para a primeira conexão real

- [ ] Método de entrada definido; nenhuma credencial fixa no código ou na documentação.
- [ ] Perfil administrativo e alcance dos gerentes conferidos no servidor.
- [ ] Endereços e formatos registrados aqui ou em documentação gerada pelo servidor, com ligação neste arquivo.
- [ ] Medida do gráfico e fórmulas dos indicadores aprovadas, incluindo base zero e ausência de histórico.
- [ ] Cobrança, assinatura e situação da barbearia mantidas separadas.
- [ ] Consulta paginada e totais com os mesmos filtros.
- [ ] Fluxo Nova barbearia exige elegibilidade por pagamento confirmado.
- [ ] Dados de demonstração ficam fora da versão real; configuração de desenvolvimento não cria rota alternativa de acesso.
- [ ] CEN-01 a CEN-10 dos requisitos conferidos conforme o escopo implementado.
- [ ] Resultados e limitações registrados em `verification.md`.
