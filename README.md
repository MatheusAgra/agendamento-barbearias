# Plataforma de barbearias

Primeiro incremento implementado: painel de consulta dos donos e gerentes da plataforma, com interface e servidor. `barber-platform` é um identificador técnico provisório; o nome do produto continua aberto.

A interface apresenta entrada por senha, Visão geral e consultas de barbearias, assinaturas e cobranças. O servidor confere a sessão e as permissões, consulta o PostgreSQL (banco de dados) e recusa operações comerciais de escrita neste incremento. [Como iniciar, criar uma conta e testar](docs/platform-overview.md).

## Planejamento do painel da plataforma

Fluxo Tradicional escolhido em 11/11/2026. A direção escura com azul suave está aprovada; as regras e os preços ilustrados na imagem não estão automaticamente aprovados.

- [Sistema de design — estética comum entre páginas](docs/design-system.md).
- [Plano da interface e sequência de construção](docs/platform-admin-plan.md).
- [Requisitos, regras de negócio e decisões pendentes](docs/platform-admin-requirements.md).
- [Passagem ao responsável pelo servidor](docs/platform-admin-integration.md).
- [Política para manter referências fora da main](docs/reference-policy.md).

Os arquivos em `references/` existem somente nas linhas de desenvolvimento. Os documentos acima são independentes da presença da imagem e podem acompanhar futuras entregas à `main`. O pedido posterior definiu trabalho por funcionalidades completas, com interface e servidor na mesma entrega.

## Requisitos

| Ferramenta | Versão preparada | Uso |
| --- | --- | --- |
| Node.js (execução das ferramentas da interface) | 24.13.1; mínimo 22.12 | Interface e OpenSpec |
| npm (instalação de dependências) | 11.8.0; mínimo 10 | Comandos na raiz |
| Java JDK (ferramentas para construir o servidor) | 21 | Construção do servidor |
| Maven (construção do servidor) | 3.9.12, pelo comando incluído | Instalação global dispensável |
| Docker Compose (execução local do banco isolado) | v2, com suporte a `--wait` | Banco opcional nesta etapa |
| PostgreSQL (banco de dados) | 18.6 | Imagem fixada no arquivo local |
| OpenSpec (planejamento de mudanças antes do código) | 1.17.0, instalado no projeto | Propostas e especificações |

React 19.3.1, Vite 8.3.8, TypeScript 6.0.3 e Spring Boot 4.1.2 estão configurados nos arquivos de dependências. As versões exatas da interface e suas dependências estão em `package-lock.json`.

## Instalar e verificar no Windows

Na pasta que contém este arquivo, usando PowerShell:

```powershell
npm.cmd ci
npm.cmd run check:frontend
npm.cmd run build:frontend
npm.cmd run spec -- --version
npm.cmd run spec:list
```

`check:frontend` confere tipos (uso consistente dos valores) e regras de código da interface. `build:frontend` gera os arquivos da aplicação. Esses comandos não substituem os testes de acesso e das consultas.

Para conferir o servidor, com `JAVA_HOME` apontando para Java 21 e as variáveis do banco configuradas conforme [o guia local](docs/platform-overview.md):

```powershell
Set-Location backend
.\mvnw.cmd verify
Set-Location ..
```

O comando verifica a aplicação e executa os testes com PostgreSQL real. O perfil de teste usa a área separada `backend_test`. O arquivo gerado agora é um servidor executável. Para usar Java 21 no Docker sem instalação global, consultar o guia local.

Para iniciar a interface pelo navegador, com o servidor disponível na porta 8080:

```powershell
npm.cmd run dev:frontend
```

Abra `http://127.0.0.1:5173`. A página inicial solicita e-mail e senha; criar a conta individual pelo comando descrito no guia local. O encaminhamento de `/api` (comunicação com o servidor) usa `http://127.0.0.1:8080`. `BACKEND_URL` em `frontend/.env` altera esse destino local. Para visualizar a versão construída na porta 4173, use `npm.cmd run preview --workspace frontend`; a configuração mantém o encaminhamento local ao servidor.

## Banco local, quando necessário

A construção isolada da interface dispensa o banco; consultas e testes do servidor exigem PostgreSQL. Para prepará-lo com Docker Desktop iniciado:

```powershell
Copy-Item .env.example .env
```

Edite `.env` e preencha `POSTGRES_PASSWORD` com uma senha local própria. Não salve esse arquivo no histórico de alterações. Não existe senha padrão.

```powershell
npm.cmd run db:up
npm.cmd run db:status
npm.cmd run db:down
```

O banco escuta somente na própria máquina. Os dados permanecem no volume (armazenamento do serviço) após `db:down`. A conta criada pela imagem tem permissões administrativas e serve somente ao desenvolvimento local; uma implantação real precisará separar a conta da aplicação da conta de alterações do banco.

Alternativa: instalar PostgreSQL 18 diretamente na máquina e criar banco, usuário e senha próprios. O exemplo `backend/.env.example` mostra as variáveis correspondentes. Spring Boot não lê esse arquivo automaticamente: configure as variáveis no terminal ou na ferramenta de desenvolvimento.

## Outros sistemas

Em Linux e macOS, use `npm` no lugar de `npm.cmd`, `cp .env.example .env` para copiar o exemplo e `./mvnw verify` dentro de `backend/`. Caso o arquivo tenha perdido a permissão de execução ao copiar: `chmod +x mvnw`.

## Usar OpenSpec

Já inicializado para o Codex. A instalação pertence ao projeto; não é necessário substituir a versão global da máquina.

```powershell
npm.cmd run spec -- --help
npm.cmd run spec:list
npm.cmd run spec -- list --specs
```

Abra esta pasta como projeto no Codex e inicie uma nova conversa para carregar as instruções instaladas em `.agents/skills/`. Os nomes exatos das instruções disponíveis estão em `docs/openspec.md`.

Decisões de produto estão em `docs/product-decisions.md`; `openspec/config.yaml` preserva o contexto da preparação inicial e precisa ser atualizado antes de uma futura proposta por esse fluxo. Este incremento seguiu o Fluxo Tradicional e não criou artefatos OpenSpec (documentos específicos desse processo).

## Organização e limites

- `frontend/`: ferramentas da interface e pastas por funcionalidade.
- `backend/`: dependências do servidor, configuração local e pastas por funcionalidade.
- `compose.yaml`: somente o banco local.
- `docs/architecture.md`: responsabilidades e proteções exigidas no futuro.
- `docs/product-decisions.md`: decisões aprovadas e perguntas em aberto.
- `docs/verification.md`: verificações executadas e limitações.
- `openspec/` e `.agents/skills/`: preparação para planejar próximas mudanças.

O incremento atual inclui acesso administrativo e consultas, sem cadastro de barbearias, reservas, integração de pagamento ou personalização pública. Dados demonstrativos desta sessão existem apenas no ambiente local, separados do início normal. Não houve publicação da aplicação.

Repositório fornecido pelo usuário: [MatheusAgra/agendamento-barbearias](https://github.com/MatheusAgra/agendamento-barbearias). A cópia local está vinculada a esse destino. Ele já existia, vazio e público; sua visibilidade foi preservada. As instruções em `docs/verification.md` registram a entrega da base.

Referências das configurações: [Vite](https://vite.dev/guide/), [Spring Boot](https://docs.spring.io/spring-boot/system-requirements.html), [modularização do Spring Boot 4](https://spring.io/blog/2025/10/28/modularizing-spring-boot/), [OpenSpec](https://openspec.dev/docs/setup) e [PostgreSQL](https://www.postgresql.org/docs/18/).
