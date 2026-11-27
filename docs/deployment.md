# Implantação em produção

O [`compose.prod.yaml`](../compose.prod.yaml) sobe três serviços no Docker Compose (ferramenta que executa os serviços juntos). O PostgreSQL guarda os dados em um volume (armazenamento que permanece após recriar o serviço). O servidor Java e o banco usam a rede interna. A interface recebe pedidos apenas em `127.0.0.1:8081`, no próprio servidor.

## 1. Preparar o servidor e iniciar os serviços

1. Use um servidor Linux com Docker Engine e Docker Compose. Aponte o domínio para o servidor no DNS (serviço que liga o nome ao endereço de rede) e abra as portas públicas 80 e 443 para o Caddy. Use uma revisão do projeto já testada.
2. Na pasta do projeto, copie [`.env.example`](../.env.example) para fora do repositório. Use uma conta com permissão de escrita no diretório de configuração. Os exemplos abaixo usam Bash (interpretador de comandos do Linux).

   ```bash
   install -d -m 700 /srv/barber-platform-config
   install -m 600 .env.example /srv/barber-platform-config/production.env
   ```

   Faça a cópia uma vez. Edite o arquivo protegido nas próximas mudanças.

3. Preencha `POSTGRES_DB` e `POSTGRES_USER` com os nomes escolhidos para produção e gere uma senha exclusiva para `POSTGRES_PASSWORD`. A imagem do banco lê esses valores na primeira inicialização. Alterar a senha no arquivo depois disso exige alterá-la também no banco. Use aspas simples em valores que contenham `$` para o Compose manter o caractere literal.
4. Defina `APP_PUBLIC_BASE_URL` como o endereço HTTPS (conexão criptografada) que o usuário abrirá, sem barra no fim. Exemplo de formato: `https://barbearia.example.com`. Mantenha `SESSION_COOKIE_SECURE=true` para que o navegador só envie o cookie de sessão (identificador do acesso) por HTTPS. `APP_HTTP_PORT` pode ficar em `8081`. `POSTGRES_PORT` serve à configuração local. Mantenha `BILLING_ENABLED=false`, `NOTIFICATIONS_EMAIL_ENABLED=false` e `WHATSAPP_WEBHOOK_URL` vazio até preparar as integrações.
5. Confira a configuração e aguarde os serviços ficarem saudáveis.

   ```bash
   docker compose --env-file /srv/barber-platform-config/production.env -f compose.prod.yaml config --quiet
   docker compose --env-file /srv/barber-platform-config/production.env -f compose.prod.yaml up --build -d --wait
   docker compose --env-file /srv/barber-platform-config/production.env -f compose.prod.yaml ps
   curl --fail --silent --show-error http://127.0.0.1:8081/api/health
   ```

   Espere `status` e `database` com valor `UP`. Se um serviço falhar, consulte `docker compose --env-file /srv/barber-platform-config/production.env -f compose.prod.yaml logs --tail=100 backend database frontend`. Em atualizações, guarde uma cópia do banco antes de repetir `up --build -d --wait`. Preserve o volume do PostgreSQL ao parar ou recriar os serviços.

## 2. Habilitar HTTPS

No Caddy instalado no mesmo servidor, use este exemplo de `Caddyfile`. Troque o domínio e, se necessário, use a porta definida em `APP_HTTP_PORT`.

```caddyfile
barbearia.example.com {
    reverse_proxy 127.0.0.1:8081
}
```

Confira a configuração com `caddy validate --config /etc/caddy/Caddyfile --adapter caddyfile` e recarregue o serviço com `sudo systemctl reload caddy`. O Caddy obtém e renova o certificado (comprovante da identidade do domínio), redireciona HTTP para HTTPS e informa ao Nginx o protocolo usado pelo visitante. [Documentação do Caddy](https://caddyserver.com/docs/automatic-https).

```bash
curl --fail --silent --show-error https://barbearia.example.com/api/health
```

Confirme `UP` para a aplicação e o banco. Use o mesmo domínio para entrar na aplicação, abrir links de recuperação e receber webhooks do Asaas (avisos enviados pelo provedor).

## 3. Criar o primeiro dono da plataforma

Com o banco saudável, execute o comando de criação uma vez para a pessoa responsável. Use uma senha exclusiva gerada por um gerenciador de senhas, com pelo menos 12 caracteres e até 72 bytes em UTF-8 (formato em que acentos podem ocupar mais de um byte). A leitura silenciosa mantém a senha fora do histórico de comandos e o processo temporário recebe a credencial somente durante a criação.

```bash
(
    set -e
    read -r -p 'E-mail do primeiro dono: ' PLATFORM_USER_EMAIL
    read -r -p 'Nome do primeiro dono: ' PLATFORM_USER_NAME
    read -r -s -p 'Senha do primeiro dono: ' PLATFORM_USER_PASSWORD
    printf '\n'
    export PLATFORM_USER_EMAIL PLATFORM_USER_NAME PLATFORM_USER_PASSWORD

    docker compose --env-file /srv/barber-platform-config/production.env -f compose.prod.yaml \
        run --rm --no-deps \
        -e PLATFORM_USER_EMAIL -e PLATFORM_USER_NAME -e PLATFORM_USER_PASSWORD \
        -e PLATFORM_USER_ROLE=PLATFORM_OWNER \
        backend --app.provision-platform-user=true
)
```

O comando registra a conta e encerra. Entre pelo endereço HTTPS e confirme o acesso a **Equipe e acessos**. Use essa área para convidar gerentes. Mantenha as credenciais da primeira conta fora do arquivo de produção.

## 4. Automatizar cópias e testar a restauração

No servidor, salve o exemplo como `/srv/barber-platform-config/backup.sh`. Ajuste o caminho do projeto e crie o diretório privado de cópias com `install -d -m 700 /srv/barber-platform-backups`. O `pg_dump` exporta o banco no formato que o `pg_restore` consegue recuperar. O nome final só é publicado quando a cópia termina com sucesso.

```bash
#!/usr/bin/env bash
set -euo pipefail
umask 077
cd /srv/agendamento-barbearia

backup_dir=/srv/barber-platform-backups
backup_file="$backup_dir/barber-platform-$(date -u +%Y%m%dT%H%M%SZ).dump"
temporary_file=$(mktemp "$backup_dir/.backup.XXXXXX")
trap 'rm -f -- "$temporary_file"' EXIT

docker compose --env-file /srv/barber-platform-config/production.env -f compose.prod.yaml \
    exec -T database sh -ec '
        exec pg_dump --format=custom --username="$POSTGRES_USER" --dbname="$POSTGRES_DB"
    ' > "$temporary_file"
test -s "$temporary_file"
mv -- "$temporary_file" "$backup_file"
```

Execute uma vez e confira se o arquivo foi criado. Programe o exemplo com `crontab -e` (agenda de comandos do Linux), na conta que acessa o Docker.

```cron
0 3 * * * /bin/bash /srv/barber-platform-config/backup.sh >> /srv/barber-platform-config/backup.log 2>&1
```

Monitore falhas e a idade da última cópia. Defina o prazo de retenção e guarde também uma cópia criptografada fora do servidor. [Documentação do PostgreSQL sobre cópias](https://www.postgresql.org/docs/18/backup-dump.html).

Teste periodicamente em um banco descartável, com um projeto do Compose chamado `barber-platform-restore` e volume próprio. Escolha um arquivo real de cópia para `dump`. Use uma sessão Bash nova e rode a partir da raiz do projeto.

```bash
(
    set -e
    dump=/srv/barber-platform-backups/ARQUIVO_ESCOLHIDO.dump
    test -s "$dump"

    restore() {
        docker compose --env-file /srv/barber-platform-config/production.env \
            -f compose.prod.yaml -p barber-platform-restore "$@"
    }

    restore up -d --wait database
    restore exec -T database sh -ec '
        exec pg_restore --single-transaction --exit-on-error \
            --username="$POSTGRES_USER" --dbname="$POSTGRES_DB"
    ' < "$dump"
    restore exec -T database sh -ec '
        exec psql -v ON_ERROR_STOP=1 --username="$POSTGRES_USER" --dbname="$POSTGRES_DB" \
            -c "SELECT count(*) FROM flyway_schema_history WHERE success;" \
            -c "SELECT count(*) FROM users;"
    '
)
```

Compare as contagens com o que se espera para a data da cópia. Depois da conferência, remova somente o projeto descartável e seu volume com `docker compose --env-file /srv/barber-platform-config/production.env -f compose.prod.yaml -p barber-platform-restore down --volumes`. [Documentação do `pg_restore`](https://www.postgresql.org/docs/18/app-pgrestore.html).

## 5. Mudar do simulador local para o Asaas

O cliente simulado dos testes automatizados fica fora da imagem de produção. Se você usa um simulador HTTP local (serviço que imita o Asaas), mantenha seus registros e credenciais separados da próxima etapa.

### Sandbox (ambiente de testes)

- [ ] Use uma instalação com domínio, banco e credenciais separados de produção. Se compartilhar o servidor, use outro arquivo de variáveis, outra `APP_HTTP_PORT` e passe `-p barber-platform-sandbox` em todos os comandos do Compose de testes. Configure `ASAAS_BASE_URL=https://api-sandbox.asaas.com/v3` e preencha `ASAAS_API_KEY` com a chave de testes. [Endereços e credenciais do Asaas](https://docs.asaas.com/docs/api-keys).
- [ ] Cadastre `https://DOMINIO-DE-TESTE/api/webhooks/asaas` no painel do Asaas. Crie um segredo exclusivo, de 32 a 255 caracteres, sem espaços. Use o mesmo valor em `ASAAS_WEBHOOK_TOKEN` e na autenticação do webhook (aviso automático), enviada no cabeçalho `asaas-access-token`. [Instruções do Asaas para receber eventos](https://docs.asaas.com/docs/receba-eventos-do-asaas-no-seu-endpoint-de-webhook).
- [ ] Selecione os eventos tratados pela aplicação: `PAYMENT_CREATED`, `PAYMENT_OVERDUE`, `PAYMENT_CONFIRMED`, `PAYMENT_RECEIVED`, `PAYMENT_DELETED` e `SUBSCRIPTION_DELETED`.
- [ ] Configure `BILLING_PLAN_NAME` e `BILLING_PLAN_AMOUNT_MINOR` (valor inteiro em centavos) para o plano de teste. Ative `BILLING_ENABLED=true` e reaplique `up -d --wait` com o arquivo de testes.
- [ ] Com dados fictícios, confira a criação da cobrança, a entrega de um aviso autorizado e a liberação do cadastro após a confirmação. Confira também a recusa com credencial inválida e a ausência de efeitos duplicados ao reenviar o mesmo evento.

### Produção

- [ ] Confirme o plano e o preço aprovados. Confira também o valor salvo nas configurações da plataforma, se já houver um plano gravado no banco.
- [ ] No arquivo de produção, configure `ASAAS_BASE_URL=https://api.asaas.com/v3` e use uma chave de produção. Cadastre o endereço de produção `https://DOMINIO-PUBLICO/api/webhooks/asaas`, com um novo segredo em `ASAAS_WEBHOOK_TOKEN` e os mesmos tipos de evento validados. [Preparação para produção do Asaas](https://docs.asaas.com/docs/prepara%C3%A7%C3%A3o-para-produ%C3%A7%C3%A3o).
- [ ] Ative `BILLING_ENABLED=true` e reaplique a configuração. Acompanhe as primeiras entregas no painel do Asaas e confira o estado da cobrança na aplicação. Mantenha registros e identificadores de testes no ambiente de testes.

## 6. Configurar e-mail e WhatsApp

**E-mail.** Preencha `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME` e `MAIL_PASSWORD` com os dados do serviço SMTP (serviço que envia e-mails). A configuração padrão usa porta `587`, `MAIL_SMTP_AUTH=true` (envio com credencial) e `MAIL_SMTP_STARTTLS=true` (criptografia iniciada após a conexão). Use em `NOTIFICATIONS_FROM_ADDRESS` um remetente autorizado pelo provedor. Defina `NOTIFICATIONS_EMAIL_ENABLED=true`, reaplique `up -d --wait` e confira o recebimento e o endereço público do link em uma recuperação de senha com uma conta de teste.

**WhatsApp.** Preencha `WHATSAPP_WEBHOOK_URL` com o endereço HTTPS do serviço que recebe o pedido de envio. Preencha `WHATSAPP_WEBHOOK_TOKEN` com a credencial combinada com esse serviço. Confira na versão implantada quais campos e qual cabeçalho o serviço receptor deve aceitar. Após reaplicar `up -d --wait`, envie uma notificação para um número de teste e confirme o recebimento no WhatsApp. Deixe o endereço vazio se o envio ainda estiver indisponível.

## Referências do projeto

A pasta `references/` fica fora da árvore da `main` e da publicação da interface. Confira a revisão que será entregue conforme a [política de referências](reference-policy.md).
