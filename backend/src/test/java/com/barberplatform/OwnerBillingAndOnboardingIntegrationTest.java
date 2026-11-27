package com.barberplatform;

import com.barberplatform.billing.AsaasClient;
import com.barberplatform.billing.BillingMethod;
import com.barberplatform.identity.AccountPrincipal;
import com.barberplatform.identity.AccountRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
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
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(OwnerBillingAndOnboardingIntegrationTest.TestBeansConfiguration.class)
class OwnerBillingAndOnboardingIntegrationTest {

    private static final String WEBHOOK_TOKEN = "test-asaas-webhook-token";
    private static final Pattern JSON_STRING_FIELD = Pattern.compile("\\\"%s\\\":\\\"([^\\\"]*)\\\"");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ControlledAsaasClient asaasClient;

    @Autowired
    private MutableClock testClock;

    @BeforeEach
    void resetDatabaseAndClock() {
        String schema = jdbcTemplate.queryForObject("SELECT current_schema()", String.class);
        assertThat(schema).isEqualTo("backend_test");
        jdbcTemplate.execute(
                "TRUNCATE TABLE notification_deliveries, barber_time_blocks, appointments, barbershop_memberships, barber_business_hours, barber_services, barbershop_barbers, barbershop_business_hours, barbershop_services, media_assets, account_action_tokens, platform_audit_logs, platform_settings, billing_webhook_events, invoices, subscriptions, barbershops, monthly_platform_snapshots, users"
        );
        asaasClient.reset();
        testClock.setInstant(Instant.parse("2026-11-10T15:00:00Z"));
    }

    @Test
    void registerOwnerValidatesFieldsEnforcesCsrfAllowsLoginAndBlocksPlatformRoutes() throws Exception {
        MvcResult sessionResult = mockMvc.perform(get("/api/session"))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) sessionResult.getRequest().getSession(false);
        String csrfHeader = jsonString(sessionResult, "csrfHeaderName");
        String csrfToken = jsonString(sessionResult, "csrfToken");

        // Sem CSRF deve recusar
        mockMvc.perform(post("/api/auth/register")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "João Barbeiro",
                                  "email": "joao@barbearia.test",
                                  "password": "senha-segura-123",
                                  "documentNumber": "52998224725"
                                }
                                """))
                .andExpect(status().isForbidden());

        // CPF inválido e senha curta devem retornar 400
        mockMvc.perform(post("/api/auth/register")
                        .session(session)
                        .header(csrfHeader, csrfToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "João Barbeiro",
                                  "email": "joao@barbearia.test",
                                  "password": "curta",
                                  "documentNumber": "11111111111"
                                }
                                """))
                .andExpect(status().isBadRequest());

        // Senha > 72 bytes UTF-8 deve retornar 400
        String longUtf8Password = "á".repeat(37); // 74 bytes UTF-8
        mockMvc.perform(post("/api/auth/register")
                        .session(session)
                        .header(csrfHeader, csrfToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "João Barbeiro",
                                  "email": "joao@barbearia.test",
                                  "password": "%s",
                                  "documentNumber": "52998224725"
                                }
                                """.formatted(longUtf8Password)))
                .andExpect(status().isBadRequest());

        // Cadastro válido normaliza e-mail e documento e atribui BARBERSHOP_OWNER
        mockMvc.perform(post("/api/auth/register")
                        .session(session)
                        .header(csrfHeader, csrfToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "  João Barbeiro  ",
                                  "email": "  Joao@Barbearia.Test ",
                                  "password": "senha-segura-123",
                                  "documentNumber": "529.982.247-25"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("João Barbeiro"))
                .andExpect(jsonPath("$.email").value("joao@barbearia.test"))
                .andExpect(jsonPath("$.role").value("BARBERSHOP_OWNER"));

        // E-mail duplicado independente de caixa/espaços retorna 409
        mockMvc.perform(post("/api/auth/register")
                        .session(session)
                        .header(csrfHeader, csrfToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Outro João",
                                  "email": "JOAO@barbearia.test",
                                  "password": "senha-segura-123",
                                  "documentNumber": "11.222.333/0001-81"
                                }
                                """))
                .andExpect(status().isConflict());

        // Login como BARBERSHOP_OWNER rotaciona sessão e bloqueia /api/platform/**
        String preLoginSessionId = session.getId();
        MvcResult loginResult = mockMvc.perform(post("/api/session/login")
                        .session(session)
                        .header(csrfHeader, csrfToken)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", "joao@barbearia.test")
                        .param("password", "senha-segura-123"))
                .andExpect(status().isNoContent())
                .andReturn();

        assertThat(session.getId()).isNotEqualTo(preLoginSessionId);
        MockHttpSession ownerSession = (MockHttpSession) loginResult.getRequest().getSession(false);

        mockMvc.perform(get("/api/session").session(ownerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.user.role").value("BARBERSHOP_OWNER"));

        mockMvc.perform(get("/api/platform/overview").session(ownerSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void enforcesAuthorizationForAnonymousOwnerAndPlatformRoles() throws Exception {
        mockMvc.perform(get("/api/billing/status")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/billing/checkout").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billingMethod\":\"PIX\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/barbershop")).andExpect(status().isUnauthorized());

        AccountPrincipal platformOwner = createPlatformOwner("po@example.test");
        AccountPrincipal platformManager = createPlatformManager("pm@example.test");

        for (AccountPrincipal admin : new AccountPrincipal[]{platformOwner, platformManager}) {
            mockMvc.perform(get("/api/billing/status").with(user(admin))).andExpect(status().isForbidden());
            mockMvc.perform(post("/api/billing/checkout").with(csrf()).with(user(admin))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"billingMethod\":\"PIX\"}"))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/billing/subscription/cancel").with(csrf()).with(user(admin)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/barbershop").with(user(admin))).andExpect(status().isForbidden());
            mockMvc.perform(post("/api/barbershop").with(csrf()).with(user(admin))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"name":"X","city":"SP","state":"SP","phone":"11999990000","slug":"barbearia-x"}
                                    """))
                    .andExpect(status().isForbidden());
            mockMvc.perform(put("/api/barbershop").with(csrf()).with(user(admin))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"name":"X","city":"SP","state":"SP","phone":"11999990000","slug":"barbearia-x"}
                                    """))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void fullCheckoutWebhookOnboardingAndPlatformCompatibilityFlow() throws Exception {
        AccountPrincipal owner = createOwner("dono1@barbearia.test", "Dono Um", "52998224725");
        AccountPrincipal platformOwner = createPlatformOwner("admin@platform.test");

        // Inicialmente sem assinatura e bloqueado para criar barbearia
        mockMvc.perform(get("/api/billing/status").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessState").value("no_subscription"))
                .andExpect(jsonPath("$.canCreateBarbershop").value(false))
                .andExpect(jsonPath("$.hasBarbershop").value(false))
                .andExpect(jsonPath("$.planName").value("Plano Mensal Teste"))
                .andExpect(jsonPath("$.planAmountMinor").value(10000));

        mockMvc.perform(post("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Barbearia Centro","city":"São Paulo","state":"SP","phone":"(11) 99999-1111","slug":"barbearia-centro"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_PAYMENT_REQUIRED"));

        // Inicia checkout Pix e valida chamada controlada ao AsaasClient
        MvcResult checkoutResult = mockMvc.perform(post("/api/billing/checkout").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billingMethod\":\"PIX\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("pending"))
                .andExpect(jsonPath("$.checkoutUrl").value("https://asaas.invalid/pay/pay_test_2"))
                .andReturn();

        String subscriptionId = jsonString(checkoutResult, "subscriptionId");
        assertThat(asaasClient.customerCalls()).hasSize(1);
        assertThat(asaasClient.subscriptionCalls()).hasSize(1);
        assertThat(asaasClient.subscriptionCalls().getFirst().billingMethod()).isEqualTo(BillingMethod.PIX);
        assertThat(asaasClient.subscriptionCalls().getFirst().amountMinor()).isEqualTo(10_000L);

        // Clique duplicado reutiliza tentativa pendente sem duplicar no Asaas
        mockMvc.perform(post("/api/billing/checkout").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billingMethod\":\"CREDIT_CARD\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subscriptionId").value(subscriptionId))
                .andExpect(jsonPath("$.checkoutUrl").value("https://asaas.invalid/pay/pay_test_2"));
        assertThat(asaasClient.subscriptionCalls()).hasSize(1);

        // Antes do pagamento confirmado, cadastro continua bloqueado e plataforma não quebra
        mockMvc.perform(get("/api/billing/status").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessState").value("pending_payment"))
                .andExpect(jsonPath("$.canCreateBarbershop").value(false));

        mockMvc.perform(post("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Barbearia Centro","city":"São Paulo","state":"SP","phone":"(11) 99999-1111","slug":"barbearia-centro"}
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/platform/overview").with(user(platformOwner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyRecurringRevenueMinor").value(0));
        mockMvc.perform(get("/api/platform/subscriptions").with(user(platformOwner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));

        // Webhook sem token ou com token inválido (mesmo com JSON inválido/vazio) -> 401 sem alterar o banco
        mockMvc.perform(post("/api/webhooks/asaas")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/webhooks/asaas")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/webhooks/asaas")
                        .header("asaas-access-token", "wrong-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isUnauthorized());

        // Webhook autenticado com JSON inválido -> 400 sem alterar o banco
        mockMvc.perform(post("/api/webhooks/asaas")
                        .header("asaas-access-token", WEBHOOK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_WEBHOOK_PAYLOAD"));

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM billing_webhook_events", Integer.class)).isZero();

        // Webhook autenticado confirma pagamento e preserva campos extras do payload original
        mockMvc.perform(post("/api/webhooks/asaas")
                        .header("asaas-access-token", WEBHOOK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id":"evt_confirm_1","event":"PAYMENT_CONFIRMED","dateCreated":"2026-11-10 12:00:00","payment":{"id":"pay_test_2","subscription":"sub_test_2","value":100.00,"dueDate":"2026-11-10","invoiceUrl":"https://asaas.invalid/pay/pay_test_2"}}
                                """))
                .andExpect(status().isOk());

        String storedPayload = jdbcTemplate.queryForObject(
                "SELECT payload::text FROM billing_webhook_events WHERE provider_event_id = 'evt_confirm_1'",
                String.class
        );
        assertThat(storedPayload).contains("dateCreated");

        // Entrega duplicada do mesmo evento é idempotente
        mockMvc.perform(post("/api/webhooks/asaas")
                        .header("asaas-access-token", WEBHOOK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id":"evt_confirm_1","event":"PAYMENT_CONFIRMED","payment":{"id":"pay_test_2","subscription":"sub_test_2","value":100.00,"dueDate":"2026-11-10"}}
                                """))
                .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM invoices WHERE owner_user_id = ?", Integer.class, owner.id()))
                .isEqualTo(1);

        // Checkout duplicado enquanto ativa retorna 409
        mockMvc.perform(post("/api/billing/checkout").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billingMethod\":\"PIX\"}"))
                .andExpect(status().isConflict());

        // Agora billing/status libera criação da barbearia
        mockMvc.perform(get("/api/billing/status").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessState").value("active"))
                .andExpect(jsonPath("$.canCreateBarbershop").value(true))
                .andExpect(jsonPath("$.subscription.currentPeriodEnd").value("2026-12-10"));

        // Slug reservado ou malformado retorna 400
        for (String badSlug : new String[]{"platform", "login", "register", "onboarding", "barbershop", "api", "webhooks", "b", "Barbearia Centro", "barbearia_centro"}) {
            mockMvc.perform(post("/api/barbershop").with(csrf()).with(user(owner))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"name":"Barbearia Centro","city":"São Paulo","state":"SP","phone":"(11) 99999-1111","slug":"%s"}
                                    """.formatted(badSlug)))
                    .andExpect(status().isBadRequest());
        }

        // Cadastro válido cria a barbearia e vincula assinatura e fatura na mesma transação
        MvcResult createBarbershopResult = mockMvc.perform(post("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Barbearia Centro","city":"São Paulo","state":"sp","phone":"(11) 99999-1111","slug":"barbearia-centro"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Barbearia Centro"))
                .andExpect(jsonPath("$.state").value("SP"))
                .andExpect(jsonPath("$.slug").value("barbearia-centro"))
                .andReturn();

        UUID barbershopId = UUID.fromString(jsonString(createBarbershopResult, "id"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT barbershop_id FROM subscriptions WHERE id = ?", UUID.class, UUID.fromString(subscriptionId)))
                .isEqualTo(barbershopId);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT barbershop_id FROM invoices WHERE subscription_id = ?", UUID.class, UUID.fromString(subscriptionId)))
                .isEqualTo(barbershopId);

        // Segunda barbearia para o mesmo dono retorna 409
        mockMvc.perform(post("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Outra","city":"Campinas","state":"SP","phone":"(19) 99999-1111","slug":"outra-barbearia"}
                                """))
                .andExpect(status().isConflict());

        // Plataforma agora enxerga barbearia e receita recorrente
        mockMvc.perform(get("/api/platform/overview").with(user(platformOwner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyRecurringRevenueMinor").value(10000))
                .andExpect(jsonPath("$.activeBarbershops").value(1))
                .andExpect(jsonPath("$.activeSubscriptions").value(1));
    }

    @Test
    void handlesOutOfOrderWebhooksGracePeriodFiveDaysBlockOnSixthDayAndSettlement() throws Exception {
        AccountPrincipal owner = createOwner("atraso@barbearia.test", "Dono Atraso", "52998224725");
        performPaidCheckoutAndCreateBarbershop(owner, "barbearia-atraso");

        // Evento fora de ordem: PAYMENT_CONFIRMED da renovação chega antes de PAYMENT_CREATED
        mockMvc.perform(post("/api/webhooks/asaas")
                        .header("asaas-access-token", WEBHOOK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id":"evt_out_order_confirm","event":"PAYMENT_CONFIRMED","payment":{"id":"pay_ren_1","subscription":"sub_test_2","value":100.00,"dueDate":"2026-12-10"}}
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/webhooks/asaas")
                        .header("asaas-access-token", WEBHOOK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id":"evt_out_order_created","event":"PAYMENT_CREATED","payment":{"id":"pay_ren_1","subscription":"sub_test_2","value":100.00,"dueDate":"2026-12-10","invoiceUrl":"https://asaas.invalid/pay/pay_ren_1"}}
                                """))
                .andExpect(status().isOk());

        String outOfOrderStatus = jdbcTemplate.queryForObject(
                "SELECT status FROM invoices WHERE asaas_payment_id = 'pay_ren_1'", String.class);
        assertThat(outOfOrderStatus).isEqualTo("paid");

        // Nova fatura em aberto vence em 2027-01-10
        mockMvc.perform(post("/api/webhooks/asaas")
                        .header("asaas-access-token", WEBHOOK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id":"evt_jan_created","event":"PAYMENT_CREATED","payment":{"id":"pay_jan_2027","subscription":"sub_test_2","value":100.00,"dueDate":"2027-01-10","invoiceUrl":"https://asaas.invalid/pay/pay_jan_2027"}}
                                """))
                .andExpect(status().isOk());

        // No dia do vencimento (2027-01-10): ativa sem atraso
        testClock.setInstant(Instant.parse("2027-01-10T15:00:00Z"));
        mockMvc.perform(get("/api/billing/status").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessState").value("active"))
                .andExpect(jsonPath("$.overdueDays").value(0));

        // 1º dia de atraso (2027-01-11): grace_period, 4 dias restantes após hoje, edição liberada
        testClock.setInstant(Instant.parse("2027-01-11T15:00:00Z"));
        mockMvc.perform(get("/api/billing/status").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessState").value("grace_period"))
                .andExpect(jsonPath("$.overdueDays").value(1))
                .andExpect(jsonPath("$.graceDaysRemaining").value(4))
                .andExpect(jsonPath("$.gracePeriodEndsOn").value("2027-01-15"));

        mockMvc.perform(put("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Barbearia Atraso 1","city":"São Paulo","state":"SP","phone":"11988887777","slug":"barbearia-atraso"}
                                """))
                .andExpect(status().isOk());

        // 5º dia de atraso (2027-01-15 às 23:59:59 em São Paulo = 2027-01-16T02:59:59Z): ainda grace_period!
        testClock.setInstant(Instant.parse("2027-01-16T02:59:59Z"));
        mockMvc.perform(get("/api/billing/status").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessState").value("grace_period"))
                .andExpect(jsonPath("$.overdueDays").value(5))
                .andExpect(jsonPath("$.graceDaysRemaining").value(0));

        // 6º dia de atraso (2027-01-16 às 00:00:01 em São Paulo = 2027-01-16T03:00:01Z): blocked e bloqueia PUT!
        testClock.setInstant(Instant.parse("2027-01-16T03:00:01Z"));
        mockMvc.perform(get("/api/billing/status").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessState").value("blocked"))
                .andExpect(jsonPath("$.overdueDays").value(6))
                .andExpect(jsonPath("$.checkoutUrl").value("https://asaas.invalid/pay/pay_jan_2027"));

        mockMvc.perform(put("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Bloqueada","city":"São Paulo","state":"SP","phone":"11988887777","slug":"barbearia-atraso"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_BLOCKED"));

        // Quitação via webhook remove o bloqueio
        mockMvc.perform(post("/api/webhooks/asaas")
                        .header("asaas-access-token", WEBHOOK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id":"evt_jan_paid","event":"PAYMENT_RECEIVED","payment":{"id":"pay_jan_2027","subscription":"sub_test_2","value":100.00,"dueDate":"2027-01-10"}}
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/billing/status").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessState").value("active"))
                .andExpect(jsonPath("$.overdueDays").value(0));

        mockMvc.perform(put("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Barbearia Quitada","city":"São Paulo","state":"SP","phone":"11988887777","slug":"barbearia-atraso"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Barbearia Quitada"));
    }

    @Test
    void cancellationPreservesAccessUntilPeriodEndAndSupportsReactivation() throws Exception {
        AccountPrincipal owner = createOwner("cancel@barbearia.test", "Dono Cancelamento", "52998224725");
        performPaidCheckoutAndCreateBarbershop(owner, "barbearia-cancel");

        // Cancela em 2026-11-15: currentPeriodEnd é 2026-12-10
        testClock.setInstant(Instant.parse("2026-11-15T15:00:00Z"));
        mockMvc.perform(post("/api/billing/subscription/cancel").with(csrf()).with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessState").value("cancelled_active"))
                .andExpect(jsonPath("$.subscription.status").value("cancelled"))
                .andExpect(jsonPath("$.subscription.cancelAtPeriodEnd").value(true))
                .andExpect(jsonPath("$.subscription.currentPeriodEnd").value("2026-12-10"));

        assertThat(asaasClient.cancelledSubscriptions()).containsExactly("sub_test_2");

        // Ainda dentro do período pago (2026-12-10): edição liberada
        testClock.setInstant(Instant.parse("2026-12-10T15:00:00Z"));
        mockMvc.perform(put("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Ainda Ativa","city":"São Paulo","state":"SP","phone":"11977776666","slug":"barbearia-cancel"}
                                """))
                .andExpect(status().isOk());

        // Após o fim do período pago (2026-12-11): cancelled_expired e edição bloqueada
        testClock.setInstant(Instant.parse("2026-12-11T15:00:00Z"));
        mockMvc.perform(get("/api/billing/status").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessState").value("cancelled_expired"));

        mockMvc.perform(put("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Expirada","city":"São Paulo","state":"SP","phone":"11977776666","slug":"barbearia-cancel"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_BLOCKED"));

        // Reativação com cartão gera nova cobrança, mas mantém bloqueio até webhook
        mockMvc.perform(post("/api/billing/checkout").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billingMethod\":\"CREDIT_CARD\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("pending"))
                .andExpect(jsonPath("$.checkoutUrl").value("https://asaas.invalid/pay/pay_test_3"));

        mockMvc.perform(get("/api/billing/status").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessState").value("cancelled_expired"))
                .andExpect(jsonPath("$.checkoutUrl").value("https://asaas.invalid/pay/pay_test_3"));

        // Confirmação da reativação libera acesso novamente
        mockMvc.perform(post("/api/webhooks/asaas")
                        .header("asaas-access-token", WEBHOOK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id":"evt_reactivate_paid","event":"PAYMENT_CONFIRMED","payment":{"id":"pay_test_3","subscription":"sub_test_3","value":100.00,"dueDate":"2026-12-11"}}
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/billing/status").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessState").value("active"))
                .andExpect(jsonPath("$.subscription.currentPeriodEnd").value("2027-01-11"));

        mockMvc.perform(put("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Reativada","city":"São Paulo","state":"SP","phone":"11977776666","slug":"barbearia-cancel"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Reativada"));
    }

    @Test
    void strictlyIsolatesTwoBarbershopOwnersAndRejectsDuplicateSlug() throws Exception {
        AccountPrincipal ownerA = createOwner("owner-a@barbearia.test", "Dono A", "52998224725");
        AccountPrincipal ownerB = createOwner("owner-b@barbearia.test", "Dono B", "11222333000181");
        AccountPrincipal ownerC = createOwner("owner-c@barbearia.test", "Dono C", "52998224725");

        UUID barbershopAId = performPaidCheckoutAndCreateBarbershop(ownerA, "barbearia-alfa");

        // Owner B tenta usar mesmo slug de Owner A após pagar -> 409
        performPaidCheckoutOnly(ownerB, "evt_owner_b_pay", "sub_test_4", "pay_test_4");
        mockMvc.perform(post("/api/barbershop").with(csrf()).with(user(ownerB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Barbearia Beta","city":"Rio de Janeiro","state":"RJ","phone":"21999990000","slug":"barbearia-alfa"}
                                """))
                .andExpect(status().isConflict());

        // Owner B cria sua própria barbearia com slug próprio
        MvcResult createB = mockMvc.perform(post("/api/barbershop").with(csrf()).with(user(ownerB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Barbearia Beta","city":"Rio de Janeiro","state":"RJ","phone":"21999990000","slug":"barbearia-beta"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        UUID barbershopBId = UUID.fromString(jsonString(createB, "id"));

        // Owner B enxerga apenas a própria barbearia
        mockMvc.perform(get("/api/barbershop").with(user(ownerB)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(barbershopBId.toString()))
                .andExpect(jsonPath("$.slug").value("barbearia-beta"));

        // Owner B não consegue acessar ou editar barbearia A informando o ID na URL
        mockMvc.perform(get("/api/barbershop/{id}", barbershopAId).with(user(ownerB)))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/barbershop/{id}", barbershopAId).with(csrf()).with(user(ownerB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Invadida","city":"Rio de Janeiro","state":"RJ","phone":"21999990000","slug":"barbearia-beta"}
                                """))
                .andExpect(status().isNotFound());

        // Mesmo se Owner B enviar id da barbearia A no JSON de PUT /api/barbershop, altera apenas a barbearia B
        mockMvc.perform(put("/api/barbershop").with(csrf()).with(user(ownerB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id":"%s","name":"Beta Atualizada","city":"Rio de Janeiro","state":"RJ","phone":"21999990000","slug":"barbearia-beta"}
                                """.formatted(barbershopAId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(barbershopBId.toString()))
                .andExpect(jsonPath("$.name").value("Beta Atualizada"));

        // Barbearia A permanece intacta
        mockMvc.perform(get("/api/barbershop").with(user(ownerA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Barbearia " + "barbearia-alfa"));

        // Owner C sem barbearia recebe 404 mesmo existindo A e B
        mockMvc.perform(get("/api/barbershop").with(user(ownerC)))
                .andExpect(status().isNotFound());
    }

    @Test
    void planUpdateAppliesOnlyToNewSubscriptionsAndPreservesExistingSubscriptions() throws Exception {
        AccountPrincipal platformOwner = createPlatformOwner("admin-plan@platform.test");
        AccountPrincipal owner1 = createOwner("owner1-plan@barbearia.test", "Dono Um", "52998224725");
        AccountPrincipal owner2 = createOwner("owner2-plan@barbearia.test", "Dono Dois", "11222333000181");

        performPaidCheckoutAndCreateBarbershop(owner1, "barbearia-um");

        // Admin altera o nome e o valor do plano mensal
        mockMvc.perform(put("/api/platform/settings")
                        .with(csrf())
                        .with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"planName":"Plano Ouro","planAmountMinor":19900,"gracePeriodDays":5}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planName").value("Plano Ouro"))
                .andExpect(jsonPath("$.planAmountMinor").value(19_900));

        // Novo dono enxerga o plano atualizado antes do checkout
        mockMvc.perform(get("/api/billing/status").with(user(owner2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planName").value("Plano Ouro"))
                .andExpect(jsonPath("$.planAmountMinor").value(19_900))
                .andExpect(jsonPath("$.gracePeriodDays").value(5));

        // Novo checkout usa o novo plano e valor
        mockMvc.perform(post("/api/billing/checkout").with(csrf()).with(user(owner2))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billingMethod\":\"PIX\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("pending"));

        AsaasClient.CreateSubscriptionCommand latestCall = asaasClient.subscriptionCalls().getLast();
        assertThat(latestCall.planName()).isEqualTo("Plano Ouro");
        assertThat(latestCall.amountMinor()).isEqualTo(19_900L);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT plan_name FROM subscriptions WHERE owner_user_id = ?", String.class, owner2.id()))
                .isEqualTo("Plano Ouro");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT amount_minor FROM subscriptions WHERE owner_user_id = ?", Long.class, owner2.id()))
                .isEqualTo(19_900L);

        // Assinatura antiga preserva nome e valor originais
        mockMvc.perform(get("/api/billing/status").with(user(owner1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subscription.planName").value("Plano Mensal Teste"))
                .andExpect(jsonPath("$.subscription.amountMinor").value(10_000));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT plan_name FROM subscriptions WHERE owner_user_id = ?", String.class, owner1.id()))
                .isEqualTo("Plano Mensal Teste");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT amount_minor FROM subscriptions WHERE owner_user_id = ?", Long.class, owner1.id()))
                .isEqualTo(10_000L);
    }

    @Test
    void gracePeriodChangeReflectsDynamicallyIncludingSevenDaysAndZeroDays() throws Exception {
        AccountPrincipal platformOwner = createPlatformOwner("admin-grace@platform.test");
        AccountPrincipal owner = createOwner("owner-grace@barbearia.test", "Dono Carência", "52998224725");
        performPaidCheckoutAndCreateBarbershop(owner, "barbearia-carencia");

        String asaasSubId = jdbcTemplate.queryForObject(
                "SELECT asaas_subscription_id FROM subscriptions WHERE owner_user_id = ?",
                String.class,
                owner.id()
        );

        // Fatura em aberto vence em 2027-01-10
        mockMvc.perform(post("/api/webhooks/asaas")
                        .header("asaas-access-token", WEBHOOK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id":"evt_grace_open","event":"PAYMENT_CREATED","payment":{"id":"pay_grace_1","subscription":"%s","value":100.00,"dueDate":"2027-01-10","invoiceUrl":"https://asaas.invalid/pay/pay_grace_1"}}
                                """.formatted(asaasSubId)))
                .andExpect(status().isOk());

        // No 6º dia após o vencimento (2027-01-16), padrão 5 dias está bloqueado
        testClock.setInstant(Instant.parse("2027-01-16T15:00:00Z"));
        mockMvc.perform(get("/api/billing/status").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessState").value("blocked"))
                .andExpect(jsonPath("$.gracePeriodDays").value(5))
                .andExpect(jsonPath("$.graceDaysRemaining").value(0))
                .andExpect(jsonPath("$.overdueDays").value(6));

        // Aumentar carência para 7 dias libera imediatamente para grace_period (1 dia restante até 2027-01-17)
        mockMvc.perform(put("/api/platform/settings")
                        .with(csrf())
                        .with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"planName":"Plano Mensal Teste","planAmountMinor":10000,"gracePeriodDays":7}
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/billing/status").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessState").value("grace_period"))
                .andExpect(jsonPath("$.gracePeriodDays").value(7))
                .andExpect(jsonPath("$.graceDaysRemaining").value(1))
                .andExpect(jsonPath("$.gracePeriodEndsOn").value("2027-01-17"));

        mockMvc.perform(put("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Barbearia Carência 7","city":"São Paulo","state":"SP","phone":"11988887777","slug":"barbearia-carencia"}
                                """))
                .andExpect(status().isOk());

        // Alterar carência para 0 dias bloqueia já no 1º dia após o vencimento (2027-01-11)
        testClock.setInstant(Instant.parse("2027-01-11T15:00:00Z"));
        mockMvc.perform(put("/api/platform/settings")
                        .with(csrf())
                        .with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"planName":"Plano Mensal Teste","planAmountMinor":10000,"gracePeriodDays":0}
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/billing/status").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessState").value("blocked"))
                .andExpect(jsonPath("$.gracePeriodDays").value(0))
                .andExpect(jsonPath("$.graceDaysRemaining").value(0))
                .andExpect(jsonPath("$.overdueDays").value(1))
                .andExpect(jsonPath("$.gracePeriodEndsOn").value("2027-01-10"));

        mockMvc.perform(put("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Bloqueada Zero","city":"São Paulo","state":"SP","phone":"11988887777","slug":"barbearia-carencia"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_BLOCKED"));
    }

    @Test
    void suspendedBarbershopBlocksOwnerEditsEvenWithActiveSubscription() throws Exception {
        AccountPrincipal owner = createOwner("suspensa@barbearia.test", "Dono Suspenso", "52998224725");
        AccountPrincipal platformOwner = createPlatformOwner("admin-suspensao@platform.test");
        UUID barbershopId = performPaidCheckoutAndCreateBarbershop(owner, "barbearia-suspensa");

        mockMvc.perform(post("/api/platform/barbershops/{id}/suspend", barbershopId)
                        .with(csrf())
                        .with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reason": "Inadimplência recorrente após contato"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.barbershop.status").value("suspended"));

        mockMvc.perform(get("/api/billing/status").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessState").value("active"));

        mockMvc.perform(get("/api/barbershop").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("suspended"));

        mockMvc.perform(put("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Nome Alterado","city":"Campinas","state":"SP","phone":"19988887777","slug":"barbearia-suspensa"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("BARBERSHOP_SUSPENDED"));

        mockMvc.perform(get("/api/barbershop").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Barbearia barbearia-suspensa"))
                .andExpect(jsonPath("$.city").value("São Paulo"));

        mockMvc.perform(post("/api/platform/barbershops/{id}/reactivate", barbershopId)
                        .with(csrf())
                        .with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reason": "Regularização concluída com o suporte"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.barbershop.status").value("active"));

        mockMvc.perform(put("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Nome Liberado","city":"Campinas","state":"SP","phone":"19988887777","slug":"barbearia-suspensa"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nome Liberado"));
    }

    private UUID performPaidCheckoutAndCreateBarbershop(AccountPrincipal owner, String slug) throws Exception {
        MvcResult checkoutResult = mockMvc.perform(post("/api/billing/checkout").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billingMethod\":\"PIX\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String checkoutUrl = jsonString(checkoutResult, "checkoutUrl");
        String paymentId = checkoutUrl.substring(checkoutUrl.lastIndexOf('/') + 1);
        AsaasClient.CreateSubscriptionCommand lastCall = asaasClient.subscriptionCalls().getLast();
        int idx = asaasClient.subscriptionCalls().size();
        String asaasSubId = jdbcTemplate.queryForObject(
                "SELECT asaas_subscription_id FROM subscriptions WHERE id = ?",
                String.class,
                lastCall.localSubscriptionId()
        );

        mockMvc.perform(post("/api/webhooks/asaas")
                        .header("asaas-access-token", WEBHOOK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id":"evt_setup_%d_%s","event":"PAYMENT_CONFIRMED","payment":{"id":"%s","subscription":"%s","value":100.00,"dueDate":"2026-11-10"}}
                                """.formatted(idx, slug, paymentId, asaasSubId)))
                .andExpect(status().isOk());

        MvcResult created = mockMvc.perform(post("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Barbearia %s","city":"São Paulo","state":"SP","phone":"(11) 99999-1111","slug":"%s"}
                                """.formatted(slug, slug)))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(jsonString(created, "id"));
    }

    private void performPaidCheckoutOnly(
            AccountPrincipal owner,
            String eventId,
            String expectedSubId,
            String expectedPayId
    ) throws Exception {
        mockMvc.perform(post("/api/billing/checkout").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billingMethod\":\"PIX\"}"))
                .andExpect(status().isOk());

        String asaasSubId = jdbcTemplate.queryForObject(
                "SELECT asaas_subscription_id FROM subscriptions WHERE owner_user_id = ?",
                String.class,
                owner.id()
        );
        String asaasPayId = jdbcTemplate.queryForObject(
                "SELECT asaas_payment_id FROM invoices WHERE owner_user_id = ?",
                String.class,
                owner.id()
        );

        mockMvc.perform(post("/api/webhooks/asaas")
                        .header("asaas-access-token", WEBHOOK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id":"%s","event":"PAYMENT_CONFIRMED","payment":{"id":"%s","subscription":"%s","value":100.00,"dueDate":"2026-11-10"}}
                                """.formatted(eventId, asaasPayId, asaasSubId)))
                .andExpect(status().isOk());
    }

    private AccountPrincipal createOwner(String email, String name, String documentNumber) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO users (id, email, display_name, password_hash, role, enabled, document_number)
                VALUES (?, ?, ?, ?, 'BARBERSHOP_OWNER', TRUE, ?)
                """, id, email, name, passwordEncoder.encode("senha-segura-123"), documentNumber);
        return new AccountPrincipal(id, email, name, AccountRole.BARBERSHOP_OWNER, true, null);
    }

    private AccountPrincipal createPlatformOwner(String email) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO users (id, email, display_name, password_hash, role, enabled)
                VALUES (?, ?, 'Platform Owner', ?, 'PLATFORM_OWNER', TRUE)
                """, id, email, passwordEncoder.encode("senha-segura-123"));
        return new AccountPrincipal(id, email, "Platform Owner", AccountRole.PLATFORM_OWNER, true, null);
    }

    private AccountPrincipal createPlatformManager(String email) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO users (id, email, display_name, password_hash, role, enabled)
                VALUES (?, ?, 'Platform Manager', ?, 'PLATFORM_MANAGER', TRUE)
                """, id, email, passwordEncoder.encode("senha-segura-123"));
        return new AccountPrincipal(id, email, "Platform Manager", AccountRole.PLATFORM_MANAGER, true, null);
    }

    private static AccountPrincipal principal(UUID id, String email, AccountRole role) {
        return new AccountPrincipal(id, email, role.name(), role, true, null);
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
            return new MutableClock(Instant.parse("2026-11-10T15:00:00Z"), ZoneId.of("America/Sao_Paulo"));
        }

        @Bean
        @Primary
        ControlledAsaasClient controlledAsaasClient() {
            return new ControlledAsaasClient();
        }
    }
}
