package com.barberplatform;

import com.barberplatform.identity.AccountPrincipal;
import com.barberplatform.identity.AccountRole;
import com.barberplatform.platform.DailyRevenueSnapshotJob;
import com.barberplatform.platform.MonthlyRevenueSnapshotJob;
import com.barberplatform.platform.PlatformReadRepository;
import com.barberplatform.platform.PlatformReadService;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.mock.web.MockHttpSession;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(PlatformApiIntegrationTest.FixedClockConfiguration.class)
class PlatformApiIntegrationTest {
    private static final String ADMIN_EMAIL = "owner@example.test";
    private static final String ADMIN_PASSWORD = "test-" + UUID.randomUUID();
    private static final Pattern JSON_STRING_FIELD = Pattern.compile("\\\"%s\\\":\\\"([^\\\"]*)\\\"");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private PlatformReadRepository repository;

    @Autowired
    private DailyRevenueSnapshotJob dailyRevenueSnapshotJob;

    @Autowired
    private MonthlyRevenueSnapshotJob monthlyRevenueSnapshotJob;

    @Autowired
    private ControlledAsaasClient asaasClient;

    @BeforeEach
    void prepareIsolatedTestSchema() {
        String schema = jdbcTemplate.queryForObject("SELECT current_schema()", String.class);
        assertThat(schema).isEqualTo("backend_test");
        jdbcTemplate.execute("TRUNCATE TABLE notification_deliveries, barber_time_blocks, appointments, barbershop_memberships, barber_business_hours, barber_services, barbershop_barbers, barbershop_business_hours, barbershop_services, media_assets, account_action_tokens, platform_audit_logs, platform_settings, invoices, subscriptions, barbershops, monthly_platform_snapshots, daily_platform_snapshots, users");
        asaasClient.reset();
        insertUser(ADMIN_EMAIL, "Dona da plataforma", AccountRole.PLATFORM_OWNER, ADMIN_PASSWORD);
    }

    @Test
    void anonymousSessionIncludesCsrfButPlatformReadsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/session"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(false))
                .andExpect(jsonPath("$.csrfHeaderName").value("X-CSRF-TOKEN"))
                .andExpect(jsonPath("$.csrfToken").isNotEmpty())
                .andExpect(jsonPath("$.user").doesNotExist());

        mockMvc.perform(get("/api/platform/overview"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginRotatesSessionAndCsrfThenLogoutInvalidatesIt() throws Exception {
        MvcResult anonymousResult = mockMvc.perform(get("/api/session"))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) anonymousResult.getRequest().getSession(false);
        String originalSessionId = session.getId();
        String initialCsrfToken = jsonString(anonymousResult, "csrfToken");
        String csrfHeaderName = jsonString(anonymousResult, "csrfHeaderName");

        MvcResult loginResult = mockMvc.perform(post("/api/session/login")
                        .session(session)
                        .header(csrfHeaderName, initialCsrfToken)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", ADMIN_EMAIL)
                        .param("password", ADMIN_PASSWORD))
                .andExpect(status().isNoContent())
                .andReturn();

        assertThat(session.getId()).isNotEqualTo(originalSessionId);
        MockHttpSession authenticatedSession = (MockHttpSession) loginResult.getRequest().getSession(false);
        MvcResult authenticatedResult = mockMvc.perform(get("/api/session").session(authenticatedSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.user.email").value(ADMIN_EMAIL))
                .andExpect(jsonPath("$.user.name").value("Dona da plataforma"))
                .andExpect(jsonPath("$.user.role").value("PLATFORM_OWNER"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("password_hash"))))
                .andReturn();

        String refreshedCsrfToken = jsonString(authenticatedResult, "csrfToken");
        assertThat(refreshedCsrfToken).isNotEqualTo(initialCsrfToken);

        mockMvc.perform(post("/api/session/logout")
                        .session(authenticatedSession)
                        .header(csrfHeaderName, refreshedCsrfToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/session").session(authenticatedSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(false));
    }

    @Test
    void invalidCredentialsAndMissingCsrfAreRejectedWithoutAccountDetails() throws Exception {
        MvcResult anonymousResult = mockMvc.perform(get("/api/session"))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) anonymousResult.getRequest().getSession(false);

        mockMvc.perform(post("/api/session/login")
                        .session(session)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", ADMIN_EMAIL)
                        .param("password", ADMIN_PASSWORD))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/session/login")
                        .session(session)
                        .header(jsonString(anonymousResult, "csrfHeaderName"), jsonString(anonymousResult, "csrfToken"))
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", ADMIN_EMAIL)
                        .param("password", "wrong-password"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(""));

        mockMvc.perform(post("/api/session/login")
                        .session(session)
                        .header(jsonString(anonymousResult, "csrfHeaderName"), jsonString(anonymousResult, "csrfToken"))
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", "unknown@example.test")
                        .param("password", "wrong-password"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(""));
    }

    @Test
    void ownerAndManagerCanReadPlatformDataButBarbershopOwnerCannot() throws Exception {
        mockMvc.perform(get("/api/platform/overview")
                        .with(user(platformPrincipal(AccountRole.PLATFORM_OWNER))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/platform/overview")
                        .with(user(platformPrincipal(AccountRole.PLATFORM_MANAGER))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/platform/overview")
                        .with(user(platformPrincipal(AccountRole.BARBERSHOP_OWNER))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/platform/invoices")
                        .with(csrf())
                        .with(user(platformPrincipal(AccountRole.PLATFORM_OWNER))))
                .andExpect(status().isForbidden());
    }

    @Test
    void emptyPlatformReturnsRealZerosAndNoInventedHistory() throws Exception {
        mockMvc.perform(get("/api/platform/overview")
                        .param("months", "6")
                        .with(user(platformPrincipal(AccountRole.PLATFORM_OWNER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyRecurringRevenueMinor").value(0))
                .andExpect(jsonPath("$.activeBarbershops").value(0))
                .andExpect(jsonPath("$.activeSubscriptions").value(0))
                .andExpect(jsonPath("$.overdueAmountMinor").value(0))
                .andExpect(jsonPath("$.overdueCount").value(0))
                .andExpect(jsonPath("$.revenueChangePercent").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.barbershopChange").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.history.length()").value(6))
                .andExpect(jsonPath("$.history[0].amountMinor").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.history[5].amountMinor").value(0))
                .andExpect(jsonPath("$.overdueInvoices.length()").value(0));
    }

    @Test
    void overviewUsesRealPostgresTotalsAndLeavesMissingHistoryEmpty() throws Exception {
        UUID activeShop = insertBarbershop("Barbearia Centro", "active");
        UUID secondActiveShop = insertBarbershop("Barbearia Norte", "active");
        insertBarbershop("Barbearia Encerrada", "closed");

        UUID activeSubscription = insertSubscription(activeShop, "Mensal", "active", 10_000, "2026-11-30");
        insertSubscription(secondActiveShop, "Básico", "active", 2_500, "2026-11-30");
        insertSubscription(activeShop, "Pendente", "pending", 50_000, "2026-11-30");
        insertInvoice(activeShop, activeSubscription, 2_000, 1_500, "2026-11-10", "open");
        insertInvoice(activeShop, activeSubscription, 800, 800, "2026-11-11", "open");
        insertInvoice(activeShop, activeSubscription, 700, 0, "2026-11-01", "paid");
        insertSnapshot(LocalDate.of(2026, 10, 1), 10_000, 1);

        mockMvc.perform(get("/api/platform/overview")
                        .param("months", "6")
                        .with(user(platformPrincipal(AccountRole.PLATFORM_MANAGER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.asOf").value("2026-11-11T12:00:00-03:00"))
                .andExpect(jsonPath("$.currency").value("BRL"))
                .andExpect(jsonPath("$.monthlyRecurringRevenueMinor").value(12_500))
                .andExpect(jsonPath("$.activeSubscriptions").value(2))
                .andExpect(jsonPath("$.activeBarbershops").value(2))
                .andExpect(jsonPath("$.overdueAmountMinor").value(1_500))
                .andExpect(jsonPath("$.overdueCount").value(1))
                .andExpect(jsonPath("$.revenueChangePercent").value(25.00))
                .andExpect(jsonPath("$.barbershopChange").value(1))
                .andExpect(jsonPath("$.history.length()").value(6))
                .andExpect(jsonPath("$.history[0].amountMinor").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.history[4].amountMinor").value(10_000))
                .andExpect(jsonPath("$.history[5].amountMinor").value(12_500))
                .andExpect(jsonPath("$.overdueInvoices.length()").value(1))
                .andExpect(jsonPath("$.overdueInvoices[0].amountMinor").value(1_500))
                .andExpect(jsonPath("$.overdueInvoices[0].dueDate").value("2026-11-10"))
                .andExpect(jsonPath("$.overdueInvoices[0].daysOverdue").value(1));
    }

    @Test
    void paginationFiltersAndSearchTreatLikeCharactersLiterally() throws Exception {
        UUID cancelledShop = insertBarbershop("Foo%_\\Shop", "active");
        UUID otherShop = insertBarbershop("FooAA/Shop", "active");
        UUID closedShop = insertBarbershop("Closed Shop", "closed");
        UUID cancelledSubscription = insertSubscription(cancelledShop, "Mensal", "cancelled", 19_900, "2026-11-30");
        UUID otherSubscription = insertSubscription(otherShop, "Mensal", "active", 19_900, "2026-11-30");
        insertSubscription(closedShop, "Mensal", "pending", 19_900, "2026-11-30");
        insertInvoice(cancelledShop, cancelledSubscription, 1_000, 1_000, "2026-11-10", "open");
        insertInvoice(otherShop, otherSubscription, 2_000, 2_000, "2026-11-12", "open");

        mockMvc.perform(get("/api/platform/barbershops")
                        .param("q", "%_\\")
                        .param("page", "0")
                        .param("size", "4")
                        .with(user(platformPrincipal(AccountRole.PLATFORM_OWNER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(cancelledShop.toString()));

        mockMvc.perform(get("/api/platform/barbershops")
                        .param("filter", "cancelled")
                        .with(user(platformPrincipal(AccountRole.PLATFORM_OWNER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].subscriptionStatus").value("cancelled"));

        mockMvc.perform(get("/api/platform/barbershops")
                        .param("filter", "overdue")
                        .with(user(platformPrincipal(AccountRole.PLATFORM_OWNER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].hasOverdueInvoice").value(true));

        mockMvc.perform(get("/api/platform/invoices")
                        .param("overdueOnly", "true")
                        .param("page", "0")
                        .param("size", "1")
                        .with(user(platformPrincipal(AccountRole.PLATFORM_MANAGER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].overdue").value(true));

        mockMvc.perform(get("/api/platform/barbershops/{id}", cancelledShop)
                        .with(user(platformPrincipal(AccountRole.PLATFORM_OWNER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.barbershop.name").value("Foo%_\\Shop"))
                .andExpect(jsonPath("$.subscriptions.length()").value(1))
                .andExpect(jsonPath("$.invoices.length()").value(1));

        mockMvc.perform(get("/api/platform/invoices/{id}", jdbcTemplate.queryForObject(
                        "SELECT id FROM invoices WHERE barbershop_id = ?", UUID.class, cancelledShop))
                        .with(user(platformPrincipal(AccountRole.PLATFORM_MANAGER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balanceMinor").value(1_000))
                .andExpect(jsonPath("$.overdue").value(true));

        mockMvc.perform(get("/api/platform/subscriptions")
                        .param("page", "0")
                        .param("size", "1")
                        .with(user(platformPrincipal(AccountRole.PLATFORM_MANAGER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void paginationRejectsInvalidRangesAndDetailReturnsNotFound() throws Exception {
        mockMvc.perform(get("/api/platform/barbershops")
                        .param("page", "-1")
                        .with(user(platformPrincipal(AccountRole.PLATFORM_OWNER))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/platform/invoices")
                        .param("size", "101")
                        .with(user(platformPrincipal(AccountRole.PLATFORM_OWNER))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/platform/overview")
                        .param("months", "3")
                        .with(user(platformPrincipal(AccountRole.PLATFORM_OWNER))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/platform/overview")
                        .param("months", "2")
                        .with(user(platformPrincipal(AccountRole.PLATFORM_OWNER))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/platform/barbershops/{id}", UUID.randomUUID())
                        .with(user(platformPrincipal(AccountRole.PLATFORM_OWNER))))
                .andExpect(status().isNotFound());
    }

    @Test
    void databaseRejectsInvoiceLinkedToAnotherBarbershopsSubscription() {
        UUID firstShop = insertBarbershop("Primeira", "active");
        UUID secondShop = insertBarbershop("Segunda", "active");
        UUID firstSubscription = insertSubscription(firstShop, "Mensal", "active", 19_900, "2026-11-30");

        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> insertInvoice(secondShop, firstSubscription, 19_900, 19_900, "2026-11-10", "open"));
    }

    @Test
    void overviewKeepsOneReferenceInstantWhenRequestCrossesMidnight() {
        Clock crossingClock = mock(Clock.class);
        when(crossingClock.getZone()).thenReturn(ZoneId.of("America/Sao_Paulo"));
        when(crossingClock.instant()).thenReturn(
                Instant.parse("2026-12-01T02:59:59Z"),
                Instant.parse("2026-12-01T03:00:01Z")
        );

        var result = new PlatformReadService(repository, crossingClock).overview(6);

        assertThat(result.asOf().toLocalDate()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(result.history().getLast().month()).isEqualTo("2026-11");
    }

    @Test
    void recoverMissedDaysFillsGapWithPreviousDaysSavedRevenue() {
        UUID shop = insertBarbershop("Barbearia Centro", "active");
        insertSubscription(shop, "Mensal", "active", 25_000, "2026-11-30");
        repository.insertDailySnapshot(LocalDate.of(2026, 11, 8), 18_000);

        dailyRevenueSnapshotJob.recoverMissedDays();

        var snapshots = repository.dailySnapshots(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 11));
        assertThat(snapshots).containsExactly(
                new com.barberplatform.platform.api.OverviewResponse.DailyHistoryPoint(LocalDate.of(2026, 11, 8), 18_000),
                new com.barberplatform.platform.api.OverviewResponse.DailyHistoryPoint(LocalDate.of(2026, 11, 9), 18_000),
                new com.barberplatform.platform.api.OverviewResponse.DailyHistoryPoint(LocalDate.of(2026, 11, 10), 18_000)
        );
    }

    @Test
    void recoverMissedDaysStartsFromLatestMonthlySnapshotWhenDailyTableIsEmpty() {
        UUID shop = insertBarbershop("Barbearia Centro", "active");
        insertSubscription(shop, "Mensal", "active", 25_472_00L, "2026-11-30");
        insertSnapshot(LocalDate.of(2026, 10, 1), 23_541_59L, 1);

        dailyRevenueSnapshotJob.recoverMissedDays();

        var snapshots = repository.dailySnapshots(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 11));
        assertThat(snapshots).hasSize(10);
        assertThat(snapshots.getFirst().date()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(snapshots.getLast().date()).isEqualTo(LocalDate.of(2026, 11, 10));
        assertThat(snapshots).allMatch(point -> point.amountMinor() == 23_541_59L);
    }

    @Test
    void recoverMissedDaysDoesNotInventHistoryWhenNoSnapshotExists() {
        UUID shop = insertBarbershop("Barbearia Centro", "active");
        insertSubscription(shop, "Mensal", "active", 12_000, "2026-11-30");

        dailyRevenueSnapshotJob.recoverMissedDays();

        var snapshots = repository.dailySnapshots(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 11, 11));
        assertThat(snapshots).isEmpty();
    }

    @Test
    void captureClosedBusinessDayFillsMissedDaysAndCapturesYesterdayLiveRevenue() {
        UUID shop = insertBarbershop("Barbearia Centro", "active");
        insertSubscription(shop, "Mensal", "active", 20_000, "2026-11-30");
        repository.insertDailySnapshot(LocalDate.of(2026, 11, 7), 15_000);

        dailyRevenueSnapshotJob.captureClosedBusinessDay();

        var snapshots = repository.dailySnapshots(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 11));
        assertThat(snapshots).containsExactly(
                new com.barberplatform.platform.api.OverviewResponse.DailyHistoryPoint(LocalDate.of(2026, 11, 7), 15_000),
                new com.barberplatform.platform.api.OverviewResponse.DailyHistoryPoint(LocalDate.of(2026, 11, 8), 15_000),
                new com.barberplatform.platform.api.OverviewResponse.DailyHistoryPoint(LocalDate.of(2026, 11, 9), 15_000),
                new com.barberplatform.platform.api.OverviewResponse.DailyHistoryPoint(LocalDate.of(2026, 11, 10), 20_000)
        );
    }

    @Test
    void platformManagementPermissionsCsrfAndDenyAllAreEnforced() throws Exception {
        UUID shopId = insertBarbershop("Barbearia Permissão", "active");
        UUID subId = insertSubscription(shopId, "Mensal", "active", 10_000, "2026-11-30");
        AccountPrincipal barbershopOwner = insertAccountPrincipal("owner-perm@example.test", "Dono", AccountRole.BARBERSHOP_OWNER);
        AccountPrincipal platformOwner = insertAccountPrincipal("po-perm@example.test", "Owner", AccountRole.PLATFORM_OWNER);
        AccountPrincipal platformManager = insertAccountPrincipal("pm-perm@example.test", "Manager", AccountRole.PLATFORM_MANAGER);

        // Anônimo -> 401
        mockMvc.perform(get("/api/platform/audit-logs"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/platform/barbershops/{id}/suspend", shopId).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Motivo válido\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/platform/barbershops/{id}/reactivate", shopId).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Motivo válido\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/platform/subscriptions/{id}/cancel", subId).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Motivo válido\"}"))
                .andExpect(status().isUnauthorized());

        // BARBERSHOP_OWNER -> 403
        mockMvc.perform(get("/api/platform/audit-logs").with(user(barbershopOwner)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/platform/barbershops/{id}/suspend", shopId)
                        .with(csrf()).with(user(barbershopOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Motivo válido\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/platform/barbershops/{id}/reactivate", shopId)
                        .with(csrf()).with(user(barbershopOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Motivo válido\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/platform/subscriptions/{id}/cancel", subId)
                        .with(csrf()).with(user(barbershopOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Motivo válido\"}"))
                .andExpect(status().isForbidden());

        // CSRF ausente -> 403 mesmo para PLATFORM_OWNER
        mockMvc.perform(post("/api/platform/barbershops/{id}/suspend", shopId)
                        .with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Motivo válido\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/platform/barbershops/{id}/reactivate", shopId)
                        .with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Motivo válido\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/platform/subscriptions/{id}/cancel", subId)
                        .with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Motivo válido\"}"))
                .andExpect(status().isForbidden());

        // Rotas não autorizadas continuam bloqueadas pelo denyAll()
        mockMvc.perform(post("/api/platform/invoices/{id}/refund", UUID.randomUUID())
                        .with(csrf()).with(user(platformOwner)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/platform/audit-logs/{id}", UUID.randomUUID())
                        .with(csrf()).with(user(platformOwner)))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/platform/audit-logs/{id}", UUID.randomUUID())
                        .with(csrf()).with(user(platformOwner)))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/platform/audit-logs/{id}", UUID.randomUUID())
                        .with(csrf()).with(user(platformOwner)))
                .andExpect(status().isForbidden());

        // PLATFORM_MANAGER pode suspender e consultar auditoria; PLATFORM_OWNER pode reativar e cancelar
        mockMvc.perform(post("/api/platform/barbershops/{id}/suspend", shopId)
                        .with(csrf()).with(user(platformManager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Suspensão pelo gerente\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.barbershop.status").value("suspended"));

        mockMvc.perform(get("/api/platform/audit-logs").with(user(platformManager)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1));

        mockMvc.perform(post("/api/platform/barbershops/{id}/reactivate", shopId)
                        .with(csrf()).with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Reativação pelo dono da plataforma\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.barbershop.status").value("active"));

        mockMvc.perform(post("/api/platform/subscriptions/{id}/cancel", subId)
                        .with(csrf()).with(user(platformManager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Cancelamento solicitado pelo suporte\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("cancelled"));
    }

    @Test
    void suspendAndReactivateValidateReasonTransitionsAndRecordAudit() throws Exception {
        UUID shopId = insertBarbershop("Barbearia Ciclo", "active");
        AccountPrincipal platformOwner = insertAccountPrincipal("po-cycle@example.test", "Dona Ciclo", AccountRole.PLATFORM_OWNER);

        // Motivo ausente, curto ou >500 -> 400 sem auditoria
        for (String payload : new String[]{
                "{}",
                "{\"reason\":\"   \"}",
                "{\"reason\":\"abcd\"}",
                "{\"reason\":\"   ab   \"}",
                "{\"reason\":\"" + "x".repeat(501) + "\"}"
        }) {
            mockMvc.perform(post("/api/platform/barbershops/{id}/suspend", shopId)
                            .with(csrf()).with(user(platformOwner))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REASON"));
        }
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM platform_audit_logs", Integer.class)).isZero();

        // Reativar barbearia já ativa -> 409 sem auditoria
        mockMvc.perform(post("/api/platform/barbershops/{id}/reactivate", shopId)
                        .with(csrf()).with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Tentativa indevida\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_BARBERSHOP_TRANSITION"));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM platform_audit_logs", Integer.class)).isZero();

        // Barbearia inexistente -> 404
        mockMvc.perform(post("/api/platform/barbershops/{id}/suspend", UUID.randomUUID())
                        .with(csrf()).with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Barbearia inexistente\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BARBERSHOP_NOT_FOUND"));

        // Suspender com motivo válido (com espaços extras aparados)
        mockMvc.perform(post("/api/platform/barbershops/{id}/suspend", shopId)
                        .with(csrf()).with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"  Violação dos termos de uso  \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.barbershop.status").value("suspended"))
                .andExpect(jsonPath("$.auditLogs.length()").value(1))
                .andExpect(jsonPath("$.auditLogs[0].actionType").value("BARBERSHOP_SUSPENDED"))
                .andExpect(jsonPath("$.auditLogs[0].targetType").value("barbershop"))
                .andExpect(jsonPath("$.auditLogs[0].targetId").value(shopId.toString()))
                .andExpect(jsonPath("$.auditLogs[0].barbershopId").value(shopId.toString()))
                .andExpect(jsonPath("$.auditLogs[0].barbershopName").value("Barbearia Ciclo"))
                .andExpect(jsonPath("$.auditLogs[0].actorUserId").value(platformOwner.id().toString()))
                .andExpect(jsonPath("$.auditLogs[0].actorName").value("Dona Ciclo"))
                .andExpect(jsonPath("$.auditLogs[0].actorEmail").value("po-cycle@example.test"))
                .andExpect(jsonPath("$.auditLogs[0].actorRole").value("PLATFORM_OWNER"))
                .andExpect(jsonPath("$.auditLogs[0].previousState").value("active"))
                .andExpect(jsonPath("$.auditLogs[0].newState").value("suspended"))
                .andExpect(jsonPath("$.auditLogs[0].reason").value("Violação dos termos de uso"));

        // Suspender novamente -> 409 sem nova auditoria
        mockMvc.perform(post("/api/platform/barbershops/{id}/suspend", shopId)
                        .with(csrf()).with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Suspensão duplicada\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_BARBERSHOP_TRANSITION"));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM platform_audit_logs", Integer.class)).isEqualTo(1);
    }

    @Test
    void assistedSubscriptionCancellationSyncsAsaasAndRollsBackOnGatewayFailure() throws Exception {
        UUID shopId = insertBarbershop("Barbearia Assinatura", "active");
        UUID subId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO subscriptions (
                    id, barbershop_id, plan_name, status, amount_minor,
                    next_due_date, current_period_end, cancel_at_period_end, asaas_subscription_id
                ) VALUES (?, ?, 'Mensal', 'active', 19900, '2026-12-05', '2026-12-05', FALSE, 'sub_asaas_999')
                """, subId, shopId);
        // Fatura futura aberta (deve ser cancelada) e fatura paga (deve permanecer paga)
        UUID futureOpenInvoice = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO invoices (id, barbershop_id, subscription_id, amount_minor, balance_minor, due_date, status)
                VALUES (?, ?, ?, 19900, 19900, '2026-12-05', 'open')
                """, futureOpenInvoice, shopId, subId);
        UUID paidInvoice = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO invoices (id, barbershop_id, subscription_id, amount_minor, balance_minor, due_date, status, paid_at)
                VALUES (?, ?, ?, 19900, 0, '2026-11-05', 'paid', '2026-11-05T12:00:00Z')
                """, paidInvoice, shopId, subId);

        AccountPrincipal platformOwner = insertAccountPrincipal("po-sub@example.test", "Dona Sub", AccountRole.PLATFORM_OWNER);

        // Falha do Asaas -> 502, assinatura permanece ativa e nenhuma auditoria gravada
        asaasClient.failNextCancelWith(new ApiException(
                HttpStatus.BAD_GATEWAY,
                "ASAAS_GATEWAY_ERROR",
                "Não foi possível comunicar com o provedor de pagamento."
        ));

        mockMvc.perform(post("/api/platform/subscriptions/{id}/cancel", subId)
                        .with(csrf()).with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Solicitação via atendimento\"}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("ASAAS_GATEWAY_ERROR"));

        assertThat(jdbcTemplate.queryForObject("SELECT status FROM subscriptions WHERE id = ?", String.class, subId))
                .isEqualTo("active");
        assertThat(jdbcTemplate.queryForObject("SELECT cancel_at_period_end FROM subscriptions WHERE id = ?", Boolean.class, subId))
                .isFalse();
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM invoices WHERE id = ?", String.class, futureOpenInvoice))
                .isEqualTo("open");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM platform_audit_logs", Integer.class)).isZero();

        // Assinatura inexistente -> 404
        mockMvc.perform(post("/api/platform/subscriptions/{id}/cancel", UUID.randomUUID())
                        .with(csrf()).with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Solicitação via atendimento\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_NOT_FOUND"));

        // Sucesso com ControlledAsaasClient
        mockMvc.perform(post("/api/platform/subscriptions/{id}/cancel", subId)
                        .with(csrf()).with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Solicitação formalizada pelo cliente\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(subId.toString()))
                .andExpect(jsonPath("$.status").value("cancelled"))
                .andExpect(jsonPath("$.barbershopId").value(shopId.toString()));

        assertThat(asaasClient.cancelledSubscriptions()).containsExactly("sub_asaas_999");
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM subscriptions WHERE id = ?", String.class, subId))
                .isEqualTo("cancelled");
        assertThat(jdbcTemplate.queryForObject("SELECT cancel_at_period_end FROM subscriptions WHERE id = ?", Boolean.class, subId))
                .isTrue();
        assertThat(jdbcTemplate.queryForObject("SELECT current_period_end FROM subscriptions WHERE id = ?", LocalDate.class, subId))
                .isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM invoices WHERE id = ?", String.class, futureOpenInvoice))
                .isEqualTo("cancelled");
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM invoices WHERE id = ?", String.class, paidInvoice))
                .isEqualTo("paid");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM platform_audit_logs WHERE action_type = 'SUBSCRIPTION_CANCELLED'", Integer.class))
                .isEqualTo(1);

        // Segunda tentativa na assinatura já cancelada -> 409 sem nova chamada ao Asaas ou auditoria
        mockMvc.perform(post("/api/platform/subscriptions/{id}/cancel", subId)
                        .with(csrf()).with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Tentativa duplicada\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_NOT_ACTIVE"));
        assertThat(asaasClient.cancelledSubscriptions()).hasSize(1);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM platform_audit_logs", Integer.class)).isEqualTo(1);
    }

    @Test
    void auditLogsQuerySupportsOrderingPaginationFiltersAndBarbershopDetailHistory() throws Exception {
        UUID shopA = insertBarbershop("Barbearia Alfa", "active");
        UUID shopB = insertBarbershop("Barbearia Beta", "active");
        UUID subB = insertSubscription(shopB, "Mensal", "active", 10_000, "2026-12-01");
        AccountPrincipal platformOwner = insertAccountPrincipal("po-audit@example.test", "Dona Auditoria", AccountRole.PLATFORM_OWNER);

        // 1) Suspende shopA e ajusta created_at para mais antigo
        mockMvc.perform(post("/api/platform/barbershops/{id}/suspend", shopA)
                        .with(csrf()).with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Suspensão inicial Alfa\"}"))
                .andExpect(status().isOk());
        jdbcTemplate.update(
                "UPDATE platform_audit_logs SET created_at = '2026-11-10T10:00:00Z' WHERE barbershop_id = ? AND action_type = 'BARBERSHOP_SUSPENDED'",
                shopA
        );

        // 2) Reativa shopA no dia intermediário
        mockMvc.perform(post("/api/platform/barbershops/{id}/reactivate", shopA)
                        .with(csrf()).with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Reativação Alfa\"}"))
                .andExpect(status().isOk());
        jdbcTemplate.update(
                "UPDATE platform_audit_logs SET created_at = '2026-11-10T14:00:00Z' WHERE barbershop_id = ? AND action_type = 'BARBERSHOP_REACTIVATED'",
                shopA
        );

        // 3) Cancela assinatura da shopB no relógio atual (2026-11-11)
        mockMvc.perform(post("/api/platform/subscriptions/{id}/cancel", subB)
                        .with(csrf()).with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Cancelamento Beta\"}"))
                .andExpect(status().isOk());

        // Ordenação created_at DESC e paginação
        mockMvc.perform(get("/api/platform/audit-logs")
                        .param("page", "0")
                        .param("size", "2")
                        .with(user(platformOwner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].actionType").value("SUBSCRIPTION_CANCELLED"))
                .andExpect(jsonPath("$.items[0].barbershopName").value("Barbearia Beta"))
                .andExpect(jsonPath("$.items[1].actionType").value("BARBERSHOP_REACTIVATED"))
                .andExpect(jsonPath("$.items[1].barbershopName").value("Barbearia Alfa"));

        mockMvc.perform(get("/api/platform/audit-logs")
                        .param("page", "1")
                        .param("size", "2")
                        .with(user(platformOwner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].actionType").value("BARBERSHOP_SUSPENDED"));

        // Filtro por barbershopId e actionType
        mockMvc.perform(get("/api/platform/audit-logs")
                        .param("barbershopId", shopA.toString())
                        .with(user(platformOwner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].actionType").value("BARBERSHOP_REACTIVATED"))
                .andExpect(jsonPath("$.items[1].actionType").value("BARBERSHOP_SUSPENDED"));

        mockMvc.perform(get("/api/platform/audit-logs")
                        .param("actionType", "SUBSCRIPTION_CANCELLED")
                        .with(user(platformOwner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].barbershopId").value(shopB.toString()));

        // actionType inválido -> 400 INVALID_ACTION_TYPE
        mockMvc.perform(get("/api/platform/audit-logs")
                        .param("actionType", "OTHER_ACTION")
                        .with(user(platformOwner)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ACTION_TYPE"));

        // Detalhes da barbearia incluem auditLogs ordenados do mais recente para o mais antigo
        mockMvc.perform(get("/api/platform/barbershops/{id}", shopA)
                        .with(user(platformOwner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.auditLogs.length()").value(2))
                .andExpect(jsonPath("$.auditLogs[0].actionType").value("BARBERSHOP_REACTIVATED"))
                .andExpect(jsonPath("$.auditLogs[1].actionType").value("BARBERSHOP_SUSPENDED"));
    }

    @Test
    void settingsReturnsFallbackAllowsOwnerUpdateBlocksManagerAndValidatesInputs() throws Exception {
        AccountPrincipal owner = insertAccountPrincipal("owner-settings@example.test", "Dona Configurações", AccountRole.PLATFORM_OWNER);
        AccountPrincipal manager = insertAccountPrincipal("manager-settings@example.test", "Gerente Configurações", AccountRole.PLATFORM_MANAGER);

        AccountPrincipal barbershopOwner = insertAccountPrincipal("shop-owner-settings@example.test", "Dono Barbearia", AccountRole.BARBERSHOP_OWNER);

        // Antes de salvar: dono e gerente recebem fallback inicial, barbershop_owner recebe 403 e anônimo 401
        mockMvc.perform(get("/api/platform/settings"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/platform/settings")
                        .with(user(barbershopOwner)))
                .andExpect(status().isForbidden());

        for (AccountPrincipal principal : new AccountPrincipal[]{owner, manager}) {
            mockMvc.perform(get("/api/platform/settings").with(user(principal)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.planName").value("Plano Mensal Teste"))
                    .andExpect(jsonPath("$.planAmountMinor").value(10_000))
                    .andExpect(jsonPath("$.gracePeriodDays").value(5))
                    .andExpect(jsonPath("$.configured").value(false))
                    .andExpect(jsonPath("$.updatedAt").value(org.hamcrest.Matchers.nullValue()))
                    .andExpect(jsonPath("$.updatedByName").value(org.hamcrest.Matchers.nullValue()));
        }

        // Gerente não pode editar (403)
        mockMvc.perform(put("/api/platform/settings")
                        .with(csrf())
                        .with(user(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"planName":"Plano Gerente","planAmountMinor":15000,"gracePeriodDays":7}
                                """))
                .andExpect(status().isForbidden());

        // Validações (nome vazio, >120 chars, valor <= 0, carência < 0 ou > 30) retornam 400
        String tooLongName = "A".repeat(121);
        for (String invalidBody : new String[]{
                """
                {"planName":"   ","planAmountMinor":15000,"gracePeriodDays":5}
                """,
                """
                {"planName":"%s","planAmountMinor":15000,"gracePeriodDays":5}
                """.formatted(tooLongName),
                """
                {"planName":"Plano Válido","planAmountMinor":0,"gracePeriodDays":5}
                """,
                """
                {"planName":"Plano Válido","planAmountMinor":-500,"gracePeriodDays":5}
                """,
                """
                {"planName":"Plano Válido","planAmountMinor":15000,"gracePeriodDays":-1}
                """,
                """
                {"planName":"Plano Válido","planAmountMinor":15000,"gracePeriodDays":31}
                """
        }) {
            mockMvc.perform(put("/api/platform/settings")
                            .with(csrf())
                            .with(user(owner))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(invalidBody))
                    .andExpect(status().isBadRequest());
        }

        // Dono salva com sucesso e persiste autor/data
        mockMvc.perform(put("/api/platform/settings")
                        .with(csrf())
                        .with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"planName":"  Plano Pro  ","planAmountMinor":14990,"gracePeriodDays":7}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planName").value("Plano Pro"))
                .andExpect(jsonPath("$.planAmountMinor").value(14_990))
                .andExpect(jsonPath("$.gracePeriodDays").value(7))
                .andExpect(jsonPath("$.configured").value(true))
                .andExpect(jsonPath("$.updatedAt").value("2026-11-11T12:00:00-03:00"))
                .andExpect(jsonPath("$.updatedByName").value("Dona Configurações"));

        // Gerente passa a visualizar os novos valores persistidos
        mockMvc.perform(get("/api/platform/settings").with(user(manager)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planName").value("Plano Pro"))
                .andExpect(jsonPath("$.planAmountMinor").value(14_990))
                .andExpect(jsonPath("$.gracePeriodDays").value(7))
                .andExpect(jsonPath("$.configured").value(true))
                .andExpect(jsonPath("$.updatedByName").value("Dona Configurações"));

        // Atualização subsequente mantém registro único (singleton)
        mockMvc.perform(put("/api/platform/settings")
                        .with(csrf())
                        .with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"planName":"Plano Sem Carência","planAmountMinor":19900,"gracePeriodDays":0}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gracePeriodDays").value(0));

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM platform_settings", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void monthlyClosingCapturesCompletedMonthOnRolloverIdempotently() {
        UUID shop = insertBarbershop("Barbearia Centro", "active");
        insertSubscription(shop, "Mensal", "active", 25_000, "2026-12-10");
        Clock rolloverClock = Clock.fixed(Instant.parse("2026-12-01T03:01:00Z"), ZoneId.of("America/Sao_Paulo"));
        MonthlyRevenueSnapshotJob rolloverJob = new MonthlyRevenueSnapshotJob(repository, rolloverClock, false);

        rolloverJob.captureClosedBusinessMonth();
        rolloverJob.captureClosedBusinessMonth();

        var snapshots = repository.snapshots(YearMonth.of(2026, 11), YearMonth.of(2026, 11));
        assertThat(snapshots).containsExactly(
                new PlatformReadRepository.Snapshot(YearMonth.of(2026, 11), 25_000L, 1L)
        );
    }

    @Test
    void monthlyClosingRecoveryUsesLastDayDailySampleAndPropagatesWithoutOverwritingExisting() {
        insertBarbershop("Barbearia Centro", "active");
        insertSnapshot(LocalDate.of(2026, 7, 1), 10_000, 1);
        repository.insertDailySnapshot(LocalDate.of(2026, 8, 31), 15_000);
        insertSnapshot(LocalDate.of(2026, 9, 1), 22_000, 3);

        monthlyRevenueSnapshotJob.recoverMissedMonths();

        var snapshots = repository.snapshots(YearMonth.of(2026, 7), YearMonth.of(2026, 10));
        assertThat(snapshots).containsExactly(
                new PlatformReadRepository.Snapshot(YearMonth.of(2026, 7), 10_000L, 1L),
                new PlatformReadRepository.Snapshot(YearMonth.of(2026, 8), 15_000L, 1L),
                new PlatformReadRepository.Snapshot(YearMonth.of(2026, 9), 22_000L, 3L),
                new PlatformReadRepository.Snapshot(YearMonth.of(2026, 10), 22_000L, 3L)
        );
    }

    @Test
    void monthlyClosingRecoveryDoesNotInventHistoryOnEmptyPlatform() {
        UUID shop = insertBarbershop("Barbearia Centro", "active");
        insertSubscription(shop, "Mensal", "active", 12_000, "2026-11-30");

        monthlyRevenueSnapshotJob.recoverMissedMonths();

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM monthly_platform_snapshots", Integer.class))
                .isZero();
    }

    private UUID insertUser(String email, String name, AccountRole role, String password) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO users (id, email, display_name, password_hash, role, enabled)
                VALUES (?, ?, ?, ?, ?, TRUE)
                """, id, email, name, passwordEncoder.encode(password), role.name());
        return id;
    }

    private AccountPrincipal insertAccountPrincipal(String email, String name, AccountRole role) {
        UUID id = insertUser(email, name, role, "senha-segura-123");
        return new AccountPrincipal(id, email, name, role, true, null);
    }

    private UUID insertBarbershop(String name, String status) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO barbershops (id, name, status) VALUES (?, ?, ?)", id, name, status);
        return id;
    }

    private UUID insertSubscription(UUID barbershopId, String planName, String status, long amountMinor, String dueDate) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO subscriptions (id, barbershop_id, plan_name, status, amount_minor, next_due_date)
                VALUES (?, ?, ?, ?, ?, ?)
                """, id, barbershopId, planName, status, amountMinor, LocalDate.parse(dueDate));
        return id;
    }

    private void insertInvoice(
            UUID barbershopId,
            UUID subscriptionId,
            long amountMinor,
            long balanceMinor,
            String dueDate,
            String status
    ) {
        jdbcTemplate.update("""
                INSERT INTO invoices (id, barbershop_id, subscription_id, amount_minor, balance_minor, due_date, status)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), barbershopId, subscriptionId, amountMinor, balanceMinor,
                LocalDate.parse(dueDate), status);
    }

    private void insertSnapshot(LocalDate monthStart, long revenueMinor, long activeBarbershops) {
        jdbcTemplate.update("""
                INSERT INTO monthly_platform_snapshots
                    (period_month, monthly_recurring_revenue_minor, active_barbershops)
                VALUES (?, ?, ?)
                """, monthStart, revenueMinor, activeBarbershops);
    }

    private AccountPrincipal platformPrincipal(AccountRole role) {
        String email = role.name().toLowerCase() + "@example.test";
        var existingIds = jdbcTemplate.queryForList(
                "SELECT id FROM users WHERE email = ?",
                UUID.class,
                email
        );
        UUID id = existingIds.isEmpty() ? insertUser(email, role.name(), role, "senha-segura-123") : existingIds.getFirst();
        return new AccountPrincipal(id, email, role.name(), role, true, null, 1L);
    }

    private static String jsonString(MvcResult result, String field) throws Exception {
        String pattern = String.format(JSON_STRING_FIELD.pattern(), Pattern.quote(field));
        Matcher matcher = Pattern.compile(pattern).matcher(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(matcher.find()).as("JSON field %s", field).isTrue();
        return matcher.group(1);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClockConfiguration {
        @Bean
        @Primary
        Clock fixedBusinessClock() {
            return Clock.fixed(Instant.parse("2026-11-11T15:00:00Z"), ZoneId.of("America/Sao_Paulo"));
        }

        @Bean
        @Primary
        ControlledAsaasClient controlledAsaasClient() {
            return new ControlledAsaasClient();
        }
    }
}
