package com.barberplatform;

import com.barberplatform.identity.AccountPrincipal;
import com.barberplatform.identity.AccountRole;
import com.barberplatform.identity.PlatformTeamService;
import com.barberplatform.shared.api.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(PlatformTeamAndRecoveryIntegrationTest.TestBeansConfiguration.class)
class PlatformTeamAndRecoveryIntegrationTest {

    private static final Pattern JSON_STRING_FIELD = Pattern.compile("\\\"%s\\\":\\\"([^\\\"]*)\\\"");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private MutableClock testClock;

    @Autowired
    private PlatformTeamService platformTeamService;

    @BeforeEach
    void resetDatabaseAndClock() {
        String schema = jdbcTemplate.queryForObject("SELECT current_schema()", String.class);
        assertThat(schema).isEqualTo("backend_test");
        jdbcTemplate.execute(
                "TRUNCATE TABLE notification_deliveries, barber_time_blocks, appointments, barbershop_memberships, barber_business_hours, barber_services, barbershop_barbers, barbershop_business_hours, barbershop_services, media_assets, account_action_tokens, platform_audit_logs, platform_settings, billing_webhook_events, invoices, subscriptions, barbershops, monthly_platform_snapshots, daily_platform_snapshots, users"
        );
        testClock.setInstant(Instant.parse("2026-11-11T15:00:00Z"));
    }

    @Test
    void enforcesStrictPlatformOwnerPermissionsAndCsrfOnTeamRoutes() throws Exception {
        AccountPrincipal owner = insertAccount("dona@plataforma.test", "Dona Principal", AccountRole.PLATFORM_OWNER, "senha-segura-123", true);
        AccountPrincipal manager = insertAccount("gerente@plataforma.test", "Gerente", AccountRole.PLATFORM_MANAGER, "senha-segura-123", true);
        AccountPrincipal shopOwner = insertAccount("dono@barbearia.test", "Dono Barbearia", AccountRole.BARBERSHOP_OWNER, "senha-segura-123", true);

        // Anônimo -> 401
        mockMvc.perform(get("/api/platform/team")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/platform/team").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Novo\",\"email\":\"novo@plataforma.test\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/platform/team/{id}/disable", manager.id()).with(csrf()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/platform/team/{id}/enable", manager.id()).with(csrf()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/platform/team/{id}/reset-link", manager.id()).with(csrf()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/session/password").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"a\",\"newPassword\":\"12345678\"}"))
                .andExpect(status().isUnauthorized());

        // Gerente e dono de barbearia -> 403
        for (AccountPrincipal forbiddenActor : new AccountPrincipal[]{manager, shopOwner}) {
            mockMvc.perform(get("/api/platform/team").with(user(forbiddenActor)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/platform/team").with(csrf()).with(user(forbiddenActor))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"Novo\",\"email\":\"novo@plataforma.test\"}"))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/platform/team/{id}/disable", manager.id()).with(csrf()).with(user(forbiddenActor)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/platform/team/{id}/enable", manager.id()).with(csrf()).with(user(forbiddenActor)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/platform/team/{id}/reset-link", manager.id()).with(csrf()).with(user(forbiddenActor)))
                    .andExpect(status().isForbidden());
        }

        // Sem CSRF -> 403 até para PLATFORM_OWNER
        mockMvc.perform(post("/api/platform/team").with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Novo\",\"email\":\"novo@plataforma.test\"}"))
                .andExpect(status().isForbidden());

        // Dono da plataforma pode listar
        mockMvc.perform(get("/api/platform/team").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2));
    }

    @Test
    void createManagerStoresOnlyHashRejectsDuplicateEmailAndAllowsInviteActivation() throws Exception {
        AccountPrincipal owner = insertAccount("dona@plataforma.test", "Dona Principal", AccountRole.PLATFORM_OWNER, "senha-segura-123", true);

        MvcResult createResult = mockMvc.perform(post("/api/platform/team")
                        .with(csrf())
                        .with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "  Maria Gerente  ",
                                  "email": "  Maria.Gerente@Plataforma.TEST  "
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.member.name").value("Maria Gerente"))
                .andExpect(jsonPath("$.member.email").value("maria.gerente@plataforma.test"))
                .andExpect(jsonPath("$.member.role").value("PLATFORM_MANAGER"))
                .andExpect(jsonPath("$.member.enabled").value(false))
                .andExpect(jsonPath("$.member.status").value("PENDING_INVITE"))
                .andExpect(jsonPath("$.actionLink.purpose").value("INVITE"))
                .andExpect(jsonPath("$.actionLink.path").value(org.hamcrest.Matchers.startsWith("/set-password?token=")))
                .andReturn();

        String managerId = jsonString(createResult, "id");
        String actionPath = jsonString(createResult, "path");
        String rawToken = actionPath.substring("/set-password?token=".length());
        assertThat(rawToken).isNotBlank();

        // Banco guarda apenas o hash SHA-256 (64 hex) e não o token em texto puro
        String storedHash = jdbcTemplate.queryForObject(
                "SELECT token_hash FROM account_action_tokens WHERE user_id = ?",
                String.class,
                UUID.fromString(managerId)
        );
        assertThat(storedHash).hasSize(64);
        assertThat(storedHash).isNotEqualTo(rawToken);

        // Listagem subsequente nunca expõe token nem hash
        MvcResult listResult = mockMvc.perform(get("/api/platform/team").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].email").value("dona@plataforma.test"))
                .andExpect(jsonPath("$.items[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$.items[1].email").value("maria.gerente@plataforma.test"))
                .andExpect(jsonPath("$.items[1].status").value("PENDING_INVITE"))
                .andReturn();
        String listBody = listResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(listBody).doesNotContain(rawToken);
        assertThat(listBody).doesNotContain(storedHash);

        // E-mail duplicado (independente de maiúsculas/minúsculas) -> 409
        mockMvc.perform(post("/api/platform/team")
                        .with(csrf())
                        .with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Outra Maria",
                                  "email": "MARIA.GERENTE@plataforma.test"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));

        // Conta pendente não consegue autenticar antes de definir senha
        MockHttpSession loginSession = startAnonymousSession();
        String loginCsrf = getCsrfToken(loginSession);
        mockMvc.perform(post("/api/session/login")
                        .session(loginSession)
                        .header("X-CSRF-TOKEN", loginCsrf)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", "maria.gerente@plataforma.test")
                        .param("password", "qualquer-senha"))
                .andExpect(status().isUnauthorized());

        // Validação pública do convite retorna dados públicos da conta
        mockMvc.perform(get("/api/auth/password-links/validate").param("token", rawToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.purpose").value("INVITE"))
                .andExpect(jsonPath("$.displayName").value("Maria Gerente"))
                .andExpect(jsonPath("$.email").value("maria.gerente@plataforma.test"));

        // Consumo exige CSRF e valida limites de senha (< 8 chars ou > 72 bytes UTF-8 -> 400 sem queimar o token)
        MockHttpSession publicSession = startAnonymousSession();
        String publicCsrf = getCsrfToken(publicSession);

        mockMvc.perform(post("/api/auth/password-links/consume")
                        .session(publicSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token":"%s","password":"senha123"}
                                """.formatted(rawToken)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/auth/password-links/consume")
                        .session(publicSession)
                        .header("X-CSRF-TOKEN", publicCsrf)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token":"%s","password":"1234567"}
                                """.formatted(rawToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));

        mockMvc.perform(post("/api/auth/password-links/consume")
                        .session(publicSession)
                        .header("X-CSRF-TOKEN", publicCsrf)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token":"%s","password":"%s"}
                                """.formatted(rawToken, "á".repeat(37))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));

        // Consumo com senha válida de 8 caracteres ativa a conta e marca used_at
        mockMvc.perform(post("/api/auth/password-links/consume")
                        .session(publicSession)
                        .header("X-CSRF-TOKEN", publicCsrf)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token":"%s","password":"Nova1234"}
                                """.formatted(rawToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.purpose").value("INVITE"))
                .andExpect(jsonPath("$.email").value("maria.gerente@plataforma.test"));

        OffsetDateTime usedAt = jdbcTemplate.queryForObject(
                "SELECT used_at FROM account_action_tokens WHERE token_hash = ?",
                OffsetDateTime.class,
                storedHash
        );
        assertThat(usedAt).isNotNull();

        mockMvc.perform(get("/api/platform/team").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[1].enabled").value(true))
                .andExpect(jsonPath("$.items[1].status").value("ACTIVE"));

        // Login imediato com a senha definida funciona
        MockHttpSession managerSession = loginAs("maria.gerente@plataforma.test", "Nova1234");
        mockMvc.perform(get("/api/session").session(managerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.user.role").value("PLATFORM_MANAGER"));

        // Reutilização, token inexistente ou ausente retornam 400 com mensagem uniforme
        for (String badToken : new String[]{rawToken, "token-inexistente-qualquer", ""}) {
            mockMvc.perform(get("/api/auth/password-links/validate").param("token", badToken))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_OR_EXPIRED_LINK"))
                    .andExpect(jsonPath("$.detail").value("Link inválido ou expirado."));

            mockMvc.perform(post("/api/auth/password-links/consume")
                            .session(publicSession)
                            .header("X-CSRF-TOKEN", publicCsrf)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"token":"%s","password":"OutraSenha123"}
                                    """.formatted(badToken)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_OR_EXPIRED_LINK"))
                    .andExpect(jsonPath("$.detail").value("Link inválido ou expirado."));
        }
    }

    @Test
    void expiredTokenReturnsUniformErrorAndResetLinkInvalidatesPreviousTokensAndOpenSessions() throws Exception {
        AccountPrincipal owner = insertAccount("dona@plataforma.test", "Dona Principal", AccountRole.PLATFORM_OWNER, "senha-segura-123", true);
        AccountPrincipal manager = insertAccount("gerente@plataforma.test", "Gerente", AccountRole.PLATFORM_MANAGER, "SenhaInicial123", true);

        // Gerente possui duas sessões abertas
        MockHttpSession sessionA = loginAs("gerente@plataforma.test", "SenhaInicial123");
        MockHttpSession sessionB = loginAs("gerente@plataforma.test", "SenhaInicial123");

        // Primeiro reset link
        MvcResult firstReset = mockMvc.perform(post("/api/platform/team/{id}/reset-link", manager.id())
                        .with(csrf()).with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.purpose").value("PASSWORD_RESET"))
                .andReturn();
        String firstToken = jsonString(firstReset, "path").substring("/set-password?token=".length());

        // Segundo reset link invalida o primeiro
        MvcResult secondReset = mockMvc.perform(post("/api/platform/team/{id}/reset-link", manager.id())
                        .with(csrf()).with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.purpose").value("PASSWORD_RESET"))
                .andReturn();
        String secondToken = jsonString(secondReset, "path").substring("/set-password?token=".length());

        mockMvc.perform(get("/api/auth/password-links/validate").param("token", firstToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_OR_EXPIRED_LINK"))
                .andExpect(jsonPath("$.detail").value("Link inválido ou expirado."));

        // Avança o relógio além de 24h -> segundo token expira com mesma mensagem uniforme
        testClock.setInstant(Instant.parse("2026-11-12T15:00:01Z"));
        mockMvc.perform(get("/api/auth/password-links/validate").param("token", secondToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_OR_EXPIRED_LINK"))
                .andExpect(jsonPath("$.detail").value("Link inválido ou expirado."));

        // Emite terceiro reset link no novo horário e consome
        MvcResult thirdReset = mockMvc.perform(post("/api/platform/team/{id}/reset-link", manager.id())
                        .with(csrf()).with(user(owner)))
                .andExpect(status().isOk())
                .andReturn();
        String thirdToken = jsonString(thirdReset, "path").substring("/set-password?token=".length());

        MockHttpSession publicSession = startAnonymousSession();
        String publicCsrf = getCsrfToken(publicSession);
        mockMvc.perform(post("/api/auth/password-links/consume")
                        .session(publicSession)
                        .header("X-CSRF-TOKEN", publicCsrf)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token":"%s","password":"SenhaRedefinida1"}
                                """.formatted(thirdToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.purpose").value("PASSWORD_RESET"))
                .andExpect(jsonPath("$.email").value("gerente@plataforma.test"));

        // Sessões abertas antigas perdem acesso imediatamente com 401
        mockMvc.perform(get("/api/platform/overview").session(sessionA))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/platform/overview").session(sessionB))
                .andExpect(status().isUnauthorized());

        // GET /api/session retorna authenticated=false com novo CSRF
        mockMvc.perform(get("/api/session").session(sessionA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(false))
                .andExpect(jsonPath("$.csrfToken").isNotEmpty());

        // Senha antiga falha, senha nova autentica
        MockHttpSession retrySession = startAnonymousSession();
        mockMvc.perform(post("/api/session/login")
                        .session(retrySession)
                        .header("X-CSRF-TOKEN", getCsrfToken(retrySession))
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", "gerente@plataforma.test")
                        .param("password", "SenhaInicial123"))
                .andExpect(status().isUnauthorized());

        loginAs("gerente@plataforma.test", "SenhaRedefinida1");
    }

    @Test
    void disableRevokesActiveSessionImmediatelyEnableRestoresAccessAndProtectsSelfAndLastOwner() throws Exception {
        AccountPrincipal owner = insertAccount("dona@plataforma.test", "Dona Principal", AccountRole.PLATFORM_OWNER, "senha-segura-123", true);
        AccountPrincipal manager = insertAccount("gerente@plataforma.test", "Gerente", AccountRole.PLATFORM_MANAGER, "SenhaGerente123", true);
        AccountPrincipal barbershopOwner = insertAccount("loja@barbearia.test", "Dono Loja", AccountRole.BARBERSHOP_OWNER, "SenhaLoja1234", true);

        // Gerente autenticado acessa normalmente
        MockHttpSession managerSession = loginAs("gerente@plataforma.test", "SenhaGerente123");
        mockMvc.perform(get("/api/platform/overview").session(managerSession))
                .andExpect(status().isOk());

        // Desativar gerente revoga sessão aberta imediatamente
        mockMvc.perform(post("/api/platform/team/{id}/disable", manager.id())
                        .with(csrf()).with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.status").value("DISABLED"));

        mockMvc.perform(get("/api/platform/overview").session(managerSession))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/session").session(managerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(false));

        // Gerente desativado não pode logar novamente
        MockHttpSession blockedLoginSession = startAnonymousSession();
        mockMvc.perform(post("/api/session/login")
                        .session(blockedLoginSession)
                        .header("X-CSRF-TOKEN", getCsrfToken(blockedLoginSession))
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", "gerente@plataforma.test")
                        .param("password", "SenhaGerente123"))
                .andExpect(status().isUnauthorized());

        // Reativar permite login novamente
        mockMvc.perform(post("/api/platform/team/{id}/enable", manager.id())
                        .with(csrf()).with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        loginAs("gerente@plataforma.test", "SenhaGerente123");

        // Impede desativar a própria conta -> 409
        mockMvc.perform(post("/api/platform/team/{id}/disable", owner.id())
                        .with(csrf()).with(user(owner)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CANNOT_DISABLE_SELF"));

        // Impede desativar o último PLATFORM_OWNER ativo -> 409
        AccountPrincipal phantomActor = new AccountPrincipal(
                UUID.randomUUID(), "outro@plataforma.test", "Outro Dono", AccountRole.PLATFORM_OWNER, true, null, 1L
        );
        ApiException lastOwnerException = assertThrows(
                ApiException.class,
                () -> platformTeamService.disableMember(phantomActor, owner.id())
        );
        assertThat(lastOwnerException.status()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(lastOwnerException.code()).isEqualTo("LAST_PLATFORM_OWNER");

        // Alvo inexistente ou de barbearia -> 404
        for (UUID unknownId : new UUID[]{UUID.randomUUID(), barbershopOwner.id()}) {
            mockMvc.perform(post("/api/platform/team/{id}/disable", unknownId)
                            .with(csrf()).with(user(owner)))
                    .andExpect(status().isNotFound());
            mockMvc.perform(post("/api/platform/team/{id}/enable", unknownId)
                            .with(csrf()).with(user(owner)))
                    .andExpect(status().isNotFound());
            mockMvc.perform(post("/api/platform/team/{id}/reset-link", unknownId)
                            .with(csrf()).with(user(owner)))
                    .andExpect(status().isNotFound());
        }
    }

    @Test
    void authenticatedUserCanChangeOwnPasswordRotatingSessionAndCsrfWhileRevokingOtherSessions() throws Exception {
        insertAccount("gerente@plataforma.test", "Gerente", AccountRole.PLATFORM_MANAGER, "SenhaAtual123", true);

        MockHttpSession currentSession = loginAs("gerente@plataforma.test", "SenhaAtual123");
        MockHttpSession otherSession = loginAs("gerente@plataforma.test", "SenhaAtual123");

        String sessionIdBefore = currentSession.getId();
        String csrfBefore = getCsrfToken(currentSession);

        // Senha atual incorreta -> 400
        mockMvc.perform(post("/api/session/password")
                        .session(currentSession)
                        .header("X-CSRF-TOKEN", csrfBefore)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currentPassword":"Errada123","newPassword":"NovaSenha123"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CURRENT_PASSWORD"));

        // Nova senha inválida -> 400
        mockMvc.perform(post("/api/session/password")
                        .session(currentSession)
                        .header("X-CSRF-TOKEN", csrfBefore)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currentPassword":"SenhaAtual123","newPassword":"curta"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));

        // Troca válida -> 204, rotaciona sessão e CSRF, mantém sessão atual válida
        mockMvc.perform(post("/api/session/password")
                        .session(currentSession)
                        .header("X-CSRF-TOKEN", csrfBefore)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currentPassword":"SenhaAtual123","newPassword":"NovaSenha123"}
                                """))
                .andExpect(status().isNoContent());

        assertThat(currentSession.getId()).isNotEqualTo(sessionIdBefore);

        MvcResult sessionCheck = mockMvc.perform(get("/api/session").session(currentSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.user.email").value("gerente@plataforma.test"))
                .andReturn();
        String csrfAfter = jsonString(sessionCheck, "csrfToken");
        assertThat(csrfAfter).isNotEqualTo(csrfBefore);

        // Sessão atual continua autorizada nas rotas da plataforma
        mockMvc.perform(get("/api/platform/overview").session(currentSession))
                .andExpect(status().isOk());

        // Outra sessão aberta da mesma conta foi revogada imediatamente
        mockMvc.perform(get("/api/platform/overview").session(otherSession))
                .andExpect(status().isUnauthorized());

        // Login subsequente só aceita a nova senha
        MockHttpSession oldLoginSession = startAnonymousSession();
        mockMvc.perform(post("/api/session/login")
                        .session(oldLoginSession)
                        .header("X-CSRF-TOKEN", getCsrfToken(oldLoginSession))
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", "gerente@plataforma.test")
                        .param("password", "SenhaAtual123"))
                .andExpect(status().isUnauthorized());

        loginAs("gerente@plataforma.test", "NovaSenha123");
    }

    private AccountPrincipal insertAccount(
            String email,
            String name,
            AccountRole role,
            String password,
            boolean enabled
    ) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO users (id, email, display_name, password_hash, role, enabled, session_version, created_at)
                VALUES (?, ?, ?, ?, ?, ?, 1, ?)
                """,
                id,
                email,
                name,
                passwordEncoder.encode(password),
                role.name(),
                enabled,
                OffsetDateTime.now(testClock).minus(1, ChronoUnit.HOURS)
        );
        return new AccountPrincipal(id, email, name, role, enabled, null, 1L);
    }

    private MockHttpSession startAnonymousSession() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/session"))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private String getCsrfToken(MockHttpSession session) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/session").session(session))
                .andExpect(status().isOk())
                .andReturn();
        return jsonString(result, "csrfToken");
    }

    private MockHttpSession loginAs(String email, String password) throws Exception {
        MockHttpSession session = startAnonymousSession();
        String csrfToken = getCsrfToken(session);
        MvcResult loginResult = mockMvc.perform(post("/api/session/login")
                        .session(session)
                        .header("X-CSRF-TOKEN", csrfToken)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", email)
                        .param("password", password))
                .andExpect(status().isNoContent())
                .andReturn();
        return (MockHttpSession) loginResult.getRequest().getSession(false);
    }

    private static String jsonString(MvcResult result, String field) throws Exception {
        String pattern = String.format(JSON_STRING_FIELD.pattern(), Pattern.quote(field));
        Matcher matcher = Pattern.compile(pattern)
                .matcher(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(matcher.find()).as("JSON field %s", field).isTrue();
        return matcher.group(1);
    }

    static final class MutableClock extends Clock {
        private final ZoneId zone;
        private final AtomicReference<Instant> currentInstant;

        MutableClock(Instant initialInstant, ZoneId zone) {
            this.currentInstant = new AtomicReference<>(initialInstant);
            this.zone = zone;
        }

        void setInstant(Instant instant) {
            currentInstant.set(instant);
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(currentInstant.get(), zone);
        }

        @Override
        public Instant instant() {
            return currentInstant.get();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class TestBeansConfiguration {
        @Bean
        @Primary
        MutableClock mutableBusinessClock() {
            return new MutableClock(Instant.parse("2026-11-11T15:00:00Z"), ZoneId.of("America/Sao_Paulo"));
        }
    }
}
