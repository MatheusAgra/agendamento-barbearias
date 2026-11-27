Sistema de agendamento para barbearias
Documento de decisões de produto
Estado: decisões registradas em 11/11/2026. As propostas e questões abertas abaixo não são decisões aprovadas.
Produto e público
- Uma plataforma para várias barbearias, cada uma com seus próprios dados, página pública e painel.
- O responsável paga uma assinatura mensal e, depois da confirmação do pagamento, pode cadastrar sua própria barbearia.
- Clientes acessam uma página pública para conhecer a barbearia e agendar atendimentos.
- Donos ou gerentes da barbearia entram por login no painel de administração do próprio estabelecimento.
- Donos ou gerentes da plataforma possuem um painel para gerenciar barbearias e ajudar no atendimento.
- Cada barbearia pode configurar sua página de divulgação; haverá poucas opções de personalização visual. As opções específicas ainda não foram definidas.
Decisões técnicas
- Interface: React, Vite e TypeScript.
- Estilos: CSS puro organizado com CSS Modules e estilos globais.
- Componentes próprios e reutilizáveis, formando um sistema de padrões visuais.
- Servidor: Java com Spring Boot; Maven para dependências e construção.
- Banco de dados: PostgreSQL.
- Um único servidor organizado em módulos; interface organizada por funcionalidades.
- Nomes de arquivos e código em inglês; comentários em português.
Cuidados derivados das decisões
- O servidor deve conferir a confirmação do pagamento antes de permitir o cadastro da barbearia. Uma tela de sucesso não comprova pagamento.
- O servidor deve impedir acesso de uma barbearia aos dados privados de outra, inclusive no painel e nas consultas ao banco.
- Reservas concorrentes não podem resultar em horários sobrepostos para o mesmo profissional; a proteção precisa alcançar o banco de dados.
- Permissões do administrador da plataforma devem ser verificadas no servidor.
Decisões ainda abertas
- Provedor de pagamento, preço, planos, meios de pagamento e regras para atraso, cancelamento e reativação da assinatura.
- Se clientes precisam de conta; quais dados são necessários para reservar; confirmação, cancelamento e notificações.
- Contas individuais e permissões dos barbeiros; acesso de múltiplos gerentes.
- Campos e limites da página pública, identidade visual, hospedagem de imagens e endereço público de cada barbearia.
- Funcionalidades exatas da primeira versão, política de privacidade, suporte e regras de suspensão.
- Nome do produto, localização do repositório remoto e visibilidade pública ou privada.

Esclarecimento de escopo em 11/11/2026
- Pedido posterior do usuário: criar somente a base, arquitetura, preparação, configurações e instalar OpenSpec.
- Funcionalidades, páginas, fluxos integrados e implementação de regras não fazem parte desta entrega.
- O nome técnico barber-platform é provisório, não é o nome comercial do produto.

Repositório informado posteriormente pelo usuário em 11/11/2026
- Destino: https://github.com/MatheusAgra/agendamento-barbearias.git
- Repositório existente, inicialmente vazio; visibilidade pública conferida e preservada.
- O nome comercial do produto continua em aberto.

Planejamento do painel da plataforma em 11/11/2026
- Novo pedido do usuário: planejar a interface do painel dos donos e gerentes da plataforma para gerir barbearias, assinaturas e cobranças, preparando requisitos para o amigo responsável pelo servidor.
- Fluxo escolhido explicitamente nesta sessão: Tradicional, com documentos comuns; não criar artefatos OpenSpec para esta entrega.
- Direção visual aprovada: segunda imagem gerada nesta conversa, escura em grafite, textos claros e azul suave. Aprovação da imagem não define planos, preços, situações comerciais ou permissões ilustradas.
- Pedido posterior: documentar um sistema de design (regras visuais e de comportamento dos componentes) para manter a mesma estética entre páginas, sem copiar a composição inteira da referência.
- Referência em `references/platform-admin/overview-approved.png`, somente em `develop` e nas linhas de desenvolvimento; pasta ausente da árvore atual da `main`.
- O servidor será desenvolvido pelo amigo do usuário. Esta entrega contém planejamento, documentação e guarda da referência; nenhuma página ou regra de negócio foi implementada.
- Plano: `docs/platform-admin-plan.md`; sistema visual: `docs/design-system.md`; requisitos: `docs/platform-admin-requirements.md`; passagem ao servidor: `docs/platform-admin-integration.md`; separação da referência: `docs/reference-policy.md`.
- Preservar tecnologias existentes. Assinatura mensal e confirmação de pagamento antes de cadastrar a barbearia continuam sendo regras confirmadas. Plano anual, preços e cadastro administrativo excepcional não foram aprovados.

Implementação por funcionalidade em 11/11/2026
- Pedido posterior substitui a divisão anterior de responsabilidades: usuário e amigo trabalharão por funcionalidades completas, com interface e servidor na mesma entrega.
- Implementação da primeira funcionalidade do painel agora autorizada. Manter o Fluxo Tradicional escolhido nesta conversa.
- Usuário solicitou subagentes Luna com esforço extra alto para o código inicial, com revisão e acabamento pelo agente principal, buscando proximidade visual com a referência.
- Primeira entrega: entrada por e-mail e senha, contas individuais, sem cadastro público de administradores; consultas da Visão geral, barbearias, assinaturas e cobranças.
- Gerentes da plataforma podem consultar todas as barbearias e os valores financeiros, sem alterar cobranças ou permissões.
- Esta primeira entrega permite somente consultas: não implementar cadastro de barbearia, alteração de plano, confirmação manual de pagamento, cancelamento ou permissões por inferência.
- Receita recorrente mensal corresponde à soma das mensalidades das assinaturas ativas. Valores somente em reais nesta versão.
- Fuso de referência: America/Sao_Paulo. Cobrança com saldo aberto fica em atraso no dia seguinte ao vencimento civil, sem tolerância adicional.
- Quantidade de barbearias ativas usa a situação cadastral da barbearia; não é derivada da cobrança ou da situação da assinatura.
- O filtro de cancelamento refere-se à assinatura e deve ser apresentado como “Assinatura cancelada”.
- A imagem continua orientando a aparência; valores históricos, percentuais e preços nela representados não viram dados reais nem preços comerciais aprovados.

Histórico diário da receita recorrente em 11/11/2026
- Registrar uma amostra diária da receita recorrente mensal no fechamento de cada data civil, usando `America/Sao_Paulo` como fuso. A captura feita à meia-noite local representa o dia que acabou de terminar.
- O valor corresponde à soma das mensalidades das assinaturas ativas, não ao dinheiro recebido naquele dia.
- Reter amostras diárias desde o primeiro dia do mês de três meses antes até a data atual. A coleta começa na implantação; não reconstruir valores diários anteriores.
- “3 meses” mostra esse intervalo civil até hoje; as opções de 6 e 12 meses combinam os pontos mensais antigos com as amostras diárias disponíveis.

Cobrança e cadastro de barbearias em 19/11/2026
- Fluxo escolhido para esta frente: OpenSpec, com coordenação de agente principal e subagentes sob demanda.
- Provedor de pagamento: Asaas, com tela de pagamento hospedada pelo próprio Asaas.
- Meios de pagamento na primeira versão: Pix e cartão de crédito.
- Fluxo de contratação: o responsável cria sua conta primeiro (e-mail, senha, nome e CPF ou CNPJ), inicia a assinatura mensal no Asaas e, somente após o servidor receber e validar a confirmação do pagamento, o cadastro da barbearia é liberado.
- Estrutura de planos na primeira versão: plano único mensal, com nome e valor configuráveis no servidor (sem preço comercial fixado em código).
- Regra de atraso: após o vencimento civil sem pagamento (fuso `America/Sao_Paulo`), há carência de 5 dias corridos com aviso no painel; encerrada a carência sem quitação, ocorre bloqueio automático do painel da barbearia e de novos agendamentos.
- Cancelamento e reativação: ao cancelar, a barbearia mantém acesso até o fim do período já pago; para reativar depois, gera nova cobrança no Asaas.
- Vínculo na primeira versão: cada conta de dono (`BARBERSHOP_OWNER`) gerencia 1 barbearia, com uma assinatura por barbearia.
- Dados iniciais do cadastro da barbearia (pós-pagamento): nome, cidade, estado (UF), telefone/WhatsApp e endereço público curto (`slug`, por exemplo `/b/barbearia-centro`).

Ajuste de recuperação diária e alinhamento do gráfico em 20/11/2026
- Fluxo escolhido: OpenSpec (`openspec/changes/fix-revenue-chart-and-daily-catchup/`).
- Dias fechados perdidos (quando o servidor esteve desligado ou fora do ar à meia-noite, tanto em desenvolvimento quanto em produção) passam a ser preenchidos automaticamente na inicialização e na rotina agendada gravando a receita salva do dia anterior (ou do último fechamento mensal anterior quando `daily_platform_snapshots` ainda estiver vazia), sem inventar histórico anterior à primeira referência existente no banco.
- Pontos mensais históricos, rótulos de mês no eixo horizontal e bolinhas de foco do gráfico passam a alinhar no início de cada mês (`YYYY-MM-01` ou primeiro registro do mês), encerrando o eixo horizontal no último registro com valor para evitar espaço vazio à direita.

Equipe da plataforma e recuperação de acesso em 21/11/2026
- Fluxo escolhido: OpenSpec (`openspec/changes/add-platform-team-and-account-recovery/`).
- A área "Equipe e acessos" (`/platform/team` e `/api/platform/team/**`) é restrita exclusivamente ao papel `PLATFORM_OWNER` no servidor e na interface; `PLATFORM_MANAGER` e `BARBERSHOP_OWNER` recebem HTTP 403 no servidor.
- Novos gerentes (`PLATFORM_MANAGER`) são criados com conta desativada (`enabled = false`, estado "Convite pendente") até concluírem a definição de senha por link temporário de uso único válido por 24 horas (`/set-password?token=...`), sem integração de e-mail externo nesta etapa.
- O banco armazena apenas o resumo criptográfico SHA-256 (`token_hash`) na tabela `account_action_tokens`; o link completo é exibido uma única vez na emissão, invalidando links pendentes anteriores da mesma conta. Tokens inexistentes, expirados ou reutilizados recebem resposta uniforme ("Link inválido ou expirado.").
- Contas desativadas ou com senha redefinida têm suas sessões ativas revogadas imediatamente na próxima requisição (`401`) por meio de `users.enabled` e `users.session_version`. Autodesativação e desativação do último `PLATFORM_OWNER` ativo são recusadas com HTTP 409.
- Qualquer usuário autenticado da plataforma pode alterar a própria senha em "Meu perfil" (`POST /api/session/password`), informando a senha atual e respeitando o mínimo de 8 caracteres e o limite de 72 bytes UTF-8 do `BCrypt`, com rotação de sessão e CSRF.
- Eventos de criação de gerente, desativação, reativação e emissão de link temporário são registrados em `platform_audit_logs` quando a tabela está presente.

Ações administrativas da plataforma e auditoria em 21/11/2026
- Fluxo escolhido: OpenSpec (`openspec/changes/add-platform-management-actions-and-audit/`).
- Contas com papel `PLATFORM_OWNER` e `PLATFORM_MANAGER` podem suspender barbearia ativa (`active` → `suspended`), reativar barbearia suspensa (`suspended` → `active`) e executar cancelamento assistido de assinatura ativa integrado ao Asaas, sempre com confirmação explícita e motivo obrigatório entre 5 e 500 caracteres.
- A suspensão altera exclusivamente `barbershops.status` sem cancelar automaticamente a assinatura no Asaas. Enquanto `barbershops.status = 'suspended'`, o servidor recusa alterações cadastrais do dono com HTTP 403 (`BARBERSHOP_SUSPENDED`) e o painel da barbearia exibe aviso explícito de suspensão administrativa com o formulário bloqueado.
- O cancelamento assistido reutiliza o fluxo de `BillingService` com chamada ao Asaas antes de confirmar a atualização local (`status = 'cancelled'`, `cancel_at_period_end = true`, mantendo acesso até o fim do período já pago). Em falha do Asaas, nenhuma alteração local nem registro de auditoria são gravados.
- Todas as ações concluídas são gravadas de forma imutável na tabela `platform_audit_logs` (migração `V4__create_platform_audit_logs.sql`) na mesma transação da mudança de estado, com consulta paginada em `/platform/audit-logs` (filtros por barbearia e tipo de ação) e exibição dos eventos recentes no detalhe da barbearia.
- Estorno, reemissão e confirmação manual de cobranças permanecem fora do painel da plataforma, mantidos sob a recusa padrão (`denyAll()`) em `/api/platform/**`.

Configurações da plataforma, fechamento mensal e acabamento do painel em 21/11/2026
- Fluxo escolhido: OpenSpec (`openspec/changes/add-platform-settings-monthly-closing-and-polish/`).
- A tela "Configurações" (`/platform/settings`) e `GET /api/platform/settings` são acessíveis para `PLATFORM_OWNER` e `PLATFORM_MANAGER` (em modo somente leitura para gerente), enquanto `PUT /api/platform/settings` é exclusivo de `PLATFORM_OWNER` (`PLATFORM_MANAGER` recebe HTTP 403).
- Nome do plano mensal (1 a 120 caracteres), valor mensal em centavos (`plan_amount_minor > 0`) e dias de carência (`grace_period_days` entre 0 e 30) são persistidos na tabela singleton `platform_settings` (migração `V5__create_platform_settings.sql`, sem preço comercial fixado na migração), usando `BillingProperties` e carência padrão de 5 dias como fallback antes da primeira gravação.
- Alterações no nome ou valor do plano valem exclusivamente para novas assinaturas criadas a partir da gravação, preservando o nome e valor originais das assinaturas já contratadas.
- Os dias de carência configurados passam a ser lidos dinamicamente por `BillingService` e expostos em `BillingStatusResponse` (`gracePeriodDays`), governando com efeito imediato o cálculo de acesso e a régua/mensagens de carência em `BarbershopDashboardPage.tsx` (incluindo o caso de 0 dias, que bloqueia no dia seguinte ao vencimento civil).
- O fechamento mensal em `monthly_platform_snapshots` passa a ser automatizado no fuso `America/Sao_Paulo` (`MonthlyRevenueSnapshotJob`, agendado no início de cada mês civil com recuperação segura na inicialização e rotina horária), aproveitando a amostra diária do último dia do mês ou a última referência conhecida sem sobrescrever meses gravados nem fabricar histórico em base vazia.
- O item "Central de ajuda" e a lógica residual de itens indisponíveis foram removidos de `PlatformShell.tsx`, deixando a navegação administrativa apenas com telas funcionais.

Catálogo de serviços, equipe operacional, expediente e página pública em 26/11/2026
- Fluxo escolhido: Fluxo Tradicional (sem artefatos OpenSpec), desenvolvido na branch `feature/barbershop-catalog-and-public-page` a partir da `develop` atualizada após arquivamento das 7 mudanças OpenSpec concluídas.
- Barbeiros entram na primeira versão como cadastro operacional mantido pelo dono da barbearia (nome, função curta, apresentação, telefone interno opcional, status ativo/inativo, serviços atendidos e expediente), sem conta de login individual ainda.
- Expediente semanal: cada barbearia define seu horário semanal de segunda a domingo (aberto/fechado, abertura, fechamento e intervalo opcional de almoço); cada barbeiro herda o expediente da barbearia por padrão (`uses_barbershop_hours = true`), podendo definir horário semanal próprio.
- Vínculo entre barbeiros e serviços: todo barbeiro realiza todos os serviços por padrão (`all_services = true`), com opção de restringir para um subconjunto de serviços da própria barbearia; chaves estrangeiras compostas no PostgreSQL (`V7__create_catalog_barbers_hours_and_public_profile.sql`) impedem vínculos cruzados entre estabelecimentos.
- Página pública da barbearia (`/b/:slug` e `GET /api/public/barbershops/{slug}`): acessível sem login (inclusive para usuários autenticados, sem redirecionar para painéis internos). Exibe nome, descrição curta, endereço completo, bairro, cidade/UF, telefone/WhatsApp (botão real para conversa no WhatsApp), Instagram opcional, cor de destaque escolhida em paleta curada de 6 cores no tema escuro (`cobalt`, `emerald`, `amber`, `copper`, `crimson`, `violet`), sem envio de imagens nesta etapa.
- Privacidade e disponibilidade da vitrine pública: apenas serviços e barbeiros ativos aparecem; o telefone interno do barbeiro nunca é exposto; horários só são exibidos depois de salvos pelo dono (`hoursConfigured = true`). Quando a barbearia está suspensa ou com assinatura bloqueada/expirada, o servidor responde HTTP 503 (`BARBERSHOP_UNAVAILABLE`) e a página exibe aviso neutro ("Página temporariamente indisponível") sem expor motivo financeiro ou administrativo.
- Escritas de catálogo, equipe, expediente e perfil exigem barbearia ativa e assinatura operacionalmente permitida (liberadas durante a carência, recusadas com HTTP 403 `BARBERSHOP_SUSPENDED` ou `SUBSCRIPTION_BLOCKED` nos demais bloqueios).

Agendamento online, contas operacionais, mídia, relatórios, notificações e preparo de produção em 27/11/2026
- Fluxo escolhido: Fluxo Tradicional (sem artefatos OpenSpec), desenvolvido na branch `feature/scheduling-and-v1-completion` a partir da `develop` (já contendo catálogo e página pública), com subagentes Gemini 4 Hydrogen (XHigh) e GPT 6.2 Sol (Medium).
- Agendamento público sem login (`/b/:slug`): cliente reserva diretamente na vitrine pública informando nome completo, telefone/WhatsApp e e-mail (observação opcional), escolhendo serviço, barbeiro específico ou "Qualquer profissional disponível" (distribuição determinística por menor carga no dia e ordem de exibição).
- Políticas estratégicas padrão da agenda (configuráveis por barbearia no painel): passo de grade de `15 minutos` (opções 15/20/30/60), antecedência mínima online de `30 minutos` (0 a 1440), janela futura máxima de `30 dias` (1 a 90), prazo limite de cancelamento pelo cliente de `2 horas` antes do início (0 a 72) e lembretes automáticos ativados para `2 horas` antes (1 a 24).
- Confirmação e cancelamento no mesmo lugar: após confirmar em `/b/:slug`, o comprovante aparece na mesma seção com código curto (`AG-XXXXXX`), link direto `/b/:slug?agendamento=<token>`, atalho salvo localmente no navegador, download de evento `.ics`, contato via WhatsApp e botão de cancelamento inline respeitando o prazo limite (além de consulta por código + e-mail sem login na mesma aba). Após o prazo limite, o cancelamento online é recusado com HTTP 409 (`CANCELLATION_WINDOW_CLOSED`) e a página orienta contato direto no WhatsApp.
- Proteção contra conflito simultâneo no PostgreSQL: tabela `appointments` (`V8__add_scheduling_staff_media_and_notifications.sql`) aplica extensão `btree_gist` com restrição de exclusão (`EXCLUDE USING gist` em `barber_id` e `tstzrange(starts_at, ends_at, '[)')` para `status = 'confirmed'`) combinada a bloqueio transacional por barbeiro (`pg_advisory_xact_lock`), garantindo HTTP 409 (`TIME_SLOT_UNAVAILABLE`) sem deadlock em reservas simultâneas idênticas ou parcialmente sobrepostas.
- Agenda interna (`/barbershop/appointments`): suporta encaixe manual, alteração de situação (`completed`, `no_show`, `cancelled`) e bloqueios pontuais de horário/folgas (`barber_time_blocks`, para toda a barbearia ou por barbeiro).
- Contas individuais para barbeiros e múltiplos gerentes (`barbershop_memberships`): `BARBERSHOP_OWNER` cria contas `BARBERSHOP_MANAGER` e habilita acesso `BARBERSHOP_BARBER` vinculado a um barbeiro existente por convite de uso único (`/set-password?token=...`), com ativação, desativação e revogação imediata de sessão. `BARBERSHOP_MANAGER` opera agenda, vitrine, catálogo, expediente e relatórios sem controlar assinatura ou permissões; `BARBERSHOP_BARBER` acessa exclusivamente a própria agenda e os próprios bloqueios.
- Recuperação e troca de senha: todos os papéis da barbearia passam a alterar a própria senha em "Meu perfil" (`POST /api/session/password`), e a tela de entrada inclui `/forgot-password` (`POST /api/auth/forgot-password`), sempre com resposta uniforme para não expor contas existentes e token `PASSWORD_RESET` SHA-256 válido por 2 horas.
- Mídia própria (`media_assets`): envio e remoção de logotipo da barbearia e foto dos barbeiros (JPEG/PNG/WEBP até 2 MB, validados pelos bytes reais do arquivo, recusando SVG/HTML e servidos publicamente com `X-Content-Type-Options: nosniff` e cache).
- Relatórios operacionais e notificações: tela `/barbershop/reports` (dono e gerente) com faturamento realizado/previsto, ticket médio, taxa de comparecimento, gráfico diário em SVG, ranking de serviços, desempenho por barbeiro, exportação CSV e histórico de notificações (`notification_deliveries`, com suporte opcional a SMTP e webhook de WhatsApp, fallback `LOGGED` local e rotina agendada idempotente de lembretes `AppointmentReminderJob`).
- Página inicial pública (`/`) e preparo de produção: landing page editorial consumindo `GET /api/public/platform-info` (sem preço comercial fixado em código), páginas legais (`/privacy`, `/terms`), verificação de saúde (`GET /api/health`), `backend/Dockerfile`, `frontend/Dockerfile`, `frontend/nginx.conf`, `compose.prod.yaml`, `.env.example` ampliado e guia [deployment.md](deployment.md). A validação real no sandbox/produção do Asaas segue adiada conforme decisão explícita do usuário.
