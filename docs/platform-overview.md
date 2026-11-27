# Primeiro incremento: administração por consulta

Data: 11/11/2026. Fluxo Tradicional. Interface e servidor construídos juntos, conforme o novo pedido do usuário.

## Entrega

- Entrada por e-mail e senha individual; saída e confirmação da sessão no servidor.
- Visão geral com receita recorrente, contagens independentes de barbearias/assinaturas, saldo vencido e histórico de 6/12 meses.
- Consulta de barbearias com busca, filtros, paginação e detalhes.
- Consulta de assinaturas e cobranças; ligação da Visão geral para cobranças em atraso.
- Estética grafite/azul da referência, componentes próprios e adaptação para computador e celular.

Donos e gerentes da plataforma consultam todos os dados desta entrega. Contas de barbearia não podem consultar a administração da plataforma. Métodos de escrita comercial são recusados no servidor.

Não há cadastro de barbearias, alteração de plano, cobrança manual, cancelamento, estorno, administração da equipe, recuperação de senha, notificações ou integração com provedor de pagamento. Os controles dessas funções não aparentam concluir uma ação inexistente.

## Iniciar localmente

Na raiz do projeto, instalar a interface e preparar o banco:

```powershell
npm.cmd ci
Copy-Item .env.example .env
```

Preencher `POSTGRES_PASSWORD` no `.env` com senha própria. Esse arquivo é ignorado pelo controle de versões. O servidor não carrega automaticamente arquivos `.env` fora da configuração do Docker.

```powershell
docker compose --env-file .env up -d --wait database
```

### Servidor com Java 21 disponível na máquina

Configurar `DB_URL`, `DB_USERNAME` e `DB_PASSWORD` no ambiente, usando os mesmos dados do banco local; ativar `SPRING_PROFILES_ACTIVE=local` para trabalhar por HTTP (acesso local sem conexão criptografada). A configuração normal exige conexão protegida para o identificador de sessão.

```powershell
Set-Location backend
.\mvnw.cmd package -DskipTests
.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=local
```

O primeiro comando prepara o executável; não substitui a execução da suíte descrita adiante. Não imprimir senhas ou copiar configurações locais para o histórico do projeto.

### Alternativa com Java 21 no Docker

É possível preparar o executável sem instalar Java na máquina. Na raiz:

```powershell
$backendPath = Join-Path (Get-Location) 'backend'
docker run --rm --mount "type=bind,source=$backendPath,target=/workspace" --mount type=volume,source=barber-platform-maven-cache,target=/root/.m2 -w /workspace maven:3.9.12-eclipse-temurin-21 mvn -B package -DskipTests
docker compose --env-file .env -f compose.yaml -f compose.app.yaml up -d --wait backend
```

`compose.app.yaml` é um complemento de desenvolvimento. O serviço do servidor usa a rede do banco, escuta somente em `127.0.0.1:8080` na máquina e copia o executável para o próprio armazenamento temporário antes de iniciar. Isso evita trocar classes do processo ativo enquanto uma nova versão é gerada.

Após gerar uma nova versão do servidor, reiniciar somente esse serviço:

```powershell
docker compose --env-file .env -f compose.yaml -f compose.app.yaml restart backend
```

A sessão mantida na memória do servidor termina no reinício; entrar novamente é esperado. Dados e contas permanecem no volume do PostgreSQL (armazenamento do banco).

### Interface

Em outro terminal, na raiz:

```powershell
npm.cmd run dev:frontend
```

Abrir [127.0.0.1:5173](http://127.0.0.1:5173/). O encaminhamento de `/api` usa a porta 8080. A interface usa os dados reais do servidor local; não há entrada alternativa nem dados fictícios embutidos na versão construída.

Se o ambiente de execução limitar conexões locais, o servidor da interface precisa ser iniciado com permissão para escutar a porta local. Manter o endereço restrito à própria máquina.

## Criar uma conta individual

Não existe usuário nem senha padrão. A criação é um comando explícito, sem endereço público de cadastro. Configurar temporariamente no ambiente:

- `PLATFORM_USER_EMAIL`: e-mail da conta.
- `PLATFORM_USER_NAME`: nome para exibição.
- `PLATFORM_USER_PASSWORD`: senha escolhida, com pelo menos 12 caracteres e até 72 bytes UTF-8 (limite de tamanho do texto na proteção utilizada).
- `PLATFORM_USER_ROLE`: `PLATFORM_OWNER` ou `PLATFORM_MANAGER`.

Com Java 21 e as variáveis do banco configuradas:

```powershell
java -jar backend/target/backend-0.0.0-SNAPSHOT.jar --app.provision-platform-user=true
```

Com o servidor do complemento Docker, repassar as quatro variáveis do ambiente sem colocar seus valores no comando:

```powershell
docker compose --env-file .env -f compose.yaml -f compose.app.yaml run --rm --no-deps -e PLATFORM_USER_EMAIL -e PLATFORM_USER_NAME -e PLATFORM_USER_PASSWORD -e PLATFORM_USER_ROLE backend sh -c 'cp /build/target/backend-0.0.0-SNAPSHOT.jar /tmp/backend.jar && exec java -jar /tmp/backend.jar --app.provision-platform-user=true'
```

O processo de criação inicia sem servidor web, grava somente a senha protegida, recusa e-mail repetido e termina. Depois, remover as variáveis de criação do ambiente. O processo normal não cria contas.

A conta de conferência desta máquina foi criada explicitamente com valores aleatórios guardados em `.local/platform.env`, fora do histórico. Os registros fictícios para comparação visual foram carregados separadamente no banco local, sem serem incluídos no início normal da aplicação.

## Conferências

```powershell
npm.cmd run check:frontend
npm.cmd run build:frontend
npm.cmd run check:references
```

Para a suíte do servidor, configurar as variáveis do banco e executar `.\mvnw.cmd test` dentro de `backend/`. O perfil de teste usa exclusivamente o esquema `backend_test` (área separada de tabelas); antes de limpar os dados, a suíte confirma esse nome. Utilizar um banco de desenvolvimento, nunca credenciais de uma instalação real.

Os testes não dependem de usuários ou senhas padrão da aplicação. Criam suas próprias contas e registros no ambiente de teste. A conferência realizada nesta sessão usou PostgreSQL 18.6 real e Java 21 no Docker. Resultados finais e testes manuais de navegador estão em [verification.md](verification.md).

## Histórico e limites

A receita atual é calculada pela soma das mensalidades das assinaturas ativas; atraso considera saldo aberto com vencimento civil anterior à data de referência em America/Sao_Paulo. A resposta da Visão geral usa um único instante de referência e uma visão consistente do banco durante os cálculos.

Pontos anteriores vêm de `monthly_platform_snapshots` (registros mensais preservados). Ainda não há rotina para produzir esses registros automaticamente. Sem registro, o ponto é ausente; ele não vira zero nem é inventado a partir do estado atual. A coleta e o fechamento do histórico devem ser tratados junto das próximas funcionalidades de manutenção das assinaturas.

A conferência visual local pode exibir dados fictícios identificados como demonstração. Ela não comprova faturamento real, preços aprovados ou integração de pagamento. A aplicação normal inicia sem esses dados.
