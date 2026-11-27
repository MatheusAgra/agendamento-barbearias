package com.barberplatform;

import com.barberplatform.identity.AccountPrincipal;
import com.barberplatform.identity.AccountRole;
import com.barberplatform.scheduling.AppointmentReminderJob;
import com.barberplatform.scheduling.SchedulingService;
import com.barberplatform.scheduling.api.CreatePublicAppointmentRequest;
import com.barberplatform.scheduling.api.PublicAppointmentResponse;
import com.barberplatform.shared.api.ApiException;
import com.barberplatform.shared.notifications.NotificationDispatchPort;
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

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(SchedulingAndNotificationsIntegrationTest.TestBeansConfiguration.class)
class SchedulingAndNotificationsIntegrationTest {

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

    @Autowired
    private SchedulingService schedulingService;

    @Autowired
    private AppointmentReminderJob appointmentReminderJob;

    @Autowired
    private NotificationDispatchPort notificationDispatchPort;

    @BeforeEach
    void resetDatabaseAndClock() {
        String schema = jdbcTemplate.queryForObject("SELECT current_schema()", String.class);
        assertThat(schema).isEqualTo("backend_test");
        jdbcTemplate.execute(
                "TRUNCATE TABLE notification_deliveries, barber_time_blocks, appointments, barbershop_memberships, barber_business_hours, barber_services, barbershop_barbers, barbershop_business_hours, barbershop_services, media_assets, account_action_tokens, platform_audit_logs, platform_settings, billing_webhook_events, invoices, subscriptions, barbershops, monthly_platform_snapshots, daily_platform_snapshots, users"
        );
        asaasClient.reset();
        // 2026-11-10T15:00:00Z == 2026-11-10 12:00:00-03:00 (terça-feira em America/Sao_Paulo)
        testClock.setInstant(Instant.parse("2026-11-10T15:00:00Z"));
    }

    @Test
    void calculatesPublicAvailabilityRespectingHoursBreaksCustomScheduleServicesBlocksAndWindows() throws Exception {
        AccountPrincipal owner = createOwner("agenda-avail@barbearia.test", "Dono Disponibilidade", "52998224725");
        performPaidCheckoutAndCreateBarbershop(owner, "barbearia-avail");

        // Configura política: intervalo 30 min, antecedência 30 min, janela máxima 10 dias, cancelamento 2h
        mockMvc.perform(put("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name":"Barbearia Avail",
                                  "city":"São Paulo",
                                  "state":"SP",
                                  "phone":"(11) 99999-1111",
                                  "slug":"barbearia-avail",
                                  "bookingSlotIntervalMinutes":30,
                                  "minBookingNoticeMinutes":30,
                                  "maxBookingAdvanceDays":10,
                                  "cancellationDeadlineHours":2,
                                  "reminderEnabled":true,
                                  "reminderHoursBefore":2
                                }
                                """))
                .andExpect(status().isOk());

        // Expediente da loja: seg-sáb 09:00..18:00 com almoço 12:00..13:00, domingo fechado
        mockMvc.perform(put("/api/barbershop/hours").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"days\":" + validWeekJson("09:00", "18:00", "12:00", "13:00") + "}"))
                .andExpect(status().isOk());

        UUID corteId = createService(owner, "Corte", 30, 5000, true);
        UUID barbaId = createService(owner, "Barba", 30, 3500, true);

        // Barbeiro 1: faz todos os serviços e segue horário da barbearia
        UUID barber1Id = createBarber(owner, "Lucas", true, List.of(), true, null);
        // Barbeiro 2: faz apenas Corte e tem expediente próprio (10:00..14:00 sem intervalo)
        UUID barber2Id = createBarber(
                owner,
                "Mateus",
                false,
                List.of(corteId),
                false,
                validWeekJson("10:00", "14:00", null, null)
        );

        // Hoje (2026-11-10) às 12:00-03:00 com notice 30m:
        // Almoço de Lucas é 12:00..13:00; 12:30 tem Mateus (sem intervalo), 13:00 tem Lucas e Mateus
        mockMvc.perform(get("/api/public/barbershops/barbearia-avail/availability")
                        .param("serviceId", corteId.toString())
                        .param("date", "2026-11-10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serviceDurationMinutes").value(30))
                .andExpect(jsonPath("$.slotIntervalMinutes").value(30))
                .andExpect(jsonPath("$.slots[?(@.time=='09:00')]").isEmpty())
                .andExpect(jsonPath("$.slots[?(@.time=='12:00')]").isEmpty())
                .andExpect(jsonPath("$.slots[?(@.time=='12:30')].availableBarberIds", hasItem(contains(barber2Id.toString()))))
                .andExpect(jsonPath("$.slots[?(@.time=='13:00')].availableBarberIds", hasItem(contains(barber1Id.toString(), barber2Id.toString()))))
                .andExpect(jsonPath("$.slots[?(@.time=='14:00')].availableBarberIds", hasItem(contains(barber1Id.toString()))));

        // Barba: Mateus não realiza -> 400 se selecionado explicitamente
        mockMvc.perform(get("/api/public/barbershops/barbearia-avail/availability")
                        .param("serviceId", barbaId.toString())
                        .param("date", "2026-11-11")
                        .param("barberId", barber2Id.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BARBER_SERVICE_MISMATCH"));

        // Amanhã (2026-11-11, quarta-feira): bloqueio pontual de Lucas 09:00..10:00 e bloqueio da loja 15:00..16:00
        mockMvc.perform(post("/api/barbershop/time-blocks").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "barberId":"%s",
                                  "startsAt":"2026-11-11T09:00:00-03:00",
                                  "endsAt":"2026-11-11T10:00:00-03:00",
                                  "reason":"Consulta médica"
                                }
                                """.formatted(barber1Id)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/barbershop/time-blocks").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "barberId":null,
                                  "startsAt":"2026-11-11T15:00:00-03:00",
                                  "endsAt":"2026-11-11T16:00:00-03:00",
                                  "reason":"Manutenção elétrica"
                                }
                                """))
                .andExpect(status().isCreated());

        // Reserva já existente para Lucas às 10:00..10:30
        mockMvc.perform(post("/api/public/barbershops/barbearia-avail/appointments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "serviceId":"%s",
                                  "barberId":"%s",
                                  "date":"2026-11-11",
                                  "time":"10:00",
                                  "customerName":"João Cliente",
                                  "customerPhone":"(11) 98888-0001",
                                  "customerEmail":"joao@cliente.test"
                                }
                                """.formatted(corteId, barber1Id)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/public/barbershops/barbearia-avail/availability")
                        .param("serviceId", corteId.toString())
                        .param("date", "2026-11-11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots[?(@.time=='09:00')]").isEmpty())
                .andExpect(jsonPath("$.slots[?(@.time=='09:30')]").isEmpty())
                .andExpect(jsonPath("$.slots[?(@.time=='10:00')].availableBarberIds", hasItem(contains(barber2Id.toString()))))
                .andExpect(jsonPath("$.slots[?(@.time=='12:00')].availableBarberIds", hasItem(contains(barber2Id.toString()))))
                .andExpect(jsonPath("$.slots[?(@.time=='15:00')]").isEmpty())
                .andExpect(jsonPath("$.slots[?(@.time=='15:30')]").isEmpty())
                .andExpect(jsonPath("$.slots[?(@.time=='16:00')]").isNotEmpty());

        // Domingo (2026-11-15): fechado -> lista vazia
        mockMvc.perform(get("/api/public/barbershops/barbearia-avail/availability")
                        .param("serviceId", corteId.toString())
                        .param("date", "2026-11-15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots").isEmpty());

        // Data no passado ou além de maxBookingAdvanceDays (10 dias -> até 2026-11-20) -> lista vazia
        mockMvc.perform(get("/api/public/barbershops/barbearia-avail/availability")
                        .param("serviceId", corteId.toString())
                        .param("date", "2026-11-09"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots").isEmpty());

        mockMvc.perform(get("/api/public/barbershops/barbearia-avail/availability")
                        .param("serviceId", corteId.toString())
                        .param("date", "2026-11-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots").isEmpty());
    }

    @Test
    void publicBookingAnyBarberLookupAndCancellationWindowBehavior() throws Exception {
        AccountPrincipal owner = createOwner("agenda-pub@barbearia.test", "Dono Pub", "52998224725");
        performPaidCheckoutAndCreateBarbershop(owner, "barbearia-pub");

        mockMvc.perform(put("/api/barbershop/hours").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"days\":" + validWeekJson("09:00", "18:00", "12:00", "13:00") + "}"))
                .andExpect(status().isOk());

        UUID serviceId = createService(owner, "Corte Social", 30, 5500, true);
        UUID barber1Id = createBarber(owner, "Barbeiro Um", true, List.of(), true, null);
        UUID barber2Id = createBarber(owner, "Barbeiro Dois", true, List.of(), true, null);

        // Primeiro agendamento para Barbeiro Um no mesmo dia
        MvcResult firstBooking = mockMvc.perform(post("/api/public/barbershops/barbearia-pub/appointments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "serviceId":"%s",
                                  "barberId":"%s",
                                  "date":"2026-11-12",
                                  "time":"09:00",
                                  "customerName":"Carlos Silva",
                                  "customerPhone":"(11) 98888-1111",
                                  "customerEmail":"CARLOS@TESTE.COM"
                                }
                                """.formatted(serviceId, barber1Id)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bookingCode").value(org.hamcrest.Matchers.startsWith("AG-")))
                .andExpect(jsonPath("$.managementToken").isNotEmpty())
                .andExpect(jsonPath("$.canCancel").value(true))
                .andExpect(jsonPath("$.cancellationDeadlineHours").value(2))
                .andReturn();

        String firstToken = jsonString(firstBooking, "managementToken");
        String firstCode = jsonString(firstBooking, "bookingCode");

        // "Qualquer profissional" às 10:00 deve escolher Barbeiro Dois (0 reservas no dia vs 1 do Barbeiro Um)
        MvcResult anyBarberBooking = mockMvc.perform(post("/api/public/barbershops/barbearia-pub/appointments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "serviceId":"%s",
                                  "barberId":null,
                                  "date":"2026-11-12",
                                  "time":"10:00",
                                  "customerName":"Rafael Souza",
                                  "customerPhone":"(11) 97777-2222",
                                  "customerEmail":"rafael@teste.com",
                                  "notes":"Degradê navalhado"
                                }
                                """.formatted(serviceId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.barberId").value(barber2Id.toString()))
                .andExpect(jsonPath("$.barberName").value("Barbeiro Dois"))
                .andReturn();

        String secondToken = jsonString(anyBarberBooking, "managementToken");
        String secondCode = jsonString(anyBarberBooking, "bookingCode");

        // Lookup por token devolve managementToken e managementPath com token
        mockMvc.perform(get("/api/public/barbershops/barbearia-pub/appointments/lookup")
                        .param("token", firstToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingCode").value(firstCode))
                .andExpect(jsonPath("$.managementToken").value(firstToken))
                .andExpect(jsonPath("$.managementPath").value("/b/barbearia-pub?agendamento=" + firstToken))
                .andExpect(jsonPath("$.customerEmail").value("carlos@teste.com"));

        // Lookup por código + e-mail (sem expor token)
        mockMvc.perform(get("/api/public/barbershops/barbearia-pub/appointments/lookup")
                        .param("code", secondCode.toLowerCase())
                        .param("email", "RAFAEL@TESTE.COM"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingCode").value(secondCode))
                .andExpect(jsonPath("$.managementToken").isEmpty())
                .andExpect(jsonPath("$.managementPath").value("/b/barbearia-pub"));

        // E-mail ou código errado -> 404; consulta sem parâmetros -> 400
        mockMvc.perform(get("/api/public/barbershops/barbearia-pub/appointments/lookup")
                        .param("code", secondCode)
                        .param("email", "outro@teste.com"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("APPOINTMENT_NOT_FOUND"));

        mockMvc.perform(get("/api/public/barbershops/barbearia-pub/appointments/lookup"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_LOOKUP"));

        // Cancelamento antes do prazo de 2h funciona e libera o horário novamente
        mockMvc.perform(post("/api/public/barbershops/barbearia-pub/appointments/cancel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token":"%s","reason":"Imprevisto no trabalho"}
                                """.formatted(firstToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("cancelled"))
                .andExpect(jsonPath("$.cancelledBy").value("customer"))
                .andExpect(jsonPath("$.cancellationReason").value("Imprevisto no trabalho"))
                .andExpect(jsonPath("$.canCancel").value(false));

        // Horário de 09:00 com Barbeiro Um voltou a ficar livre
        mockMvc.perform(get("/api/public/barbershops/barbearia-pub/availability")
                        .param("serviceId", serviceId.toString())
                        .param("date", "2026-11-12")
                        .param("barberId", barber1Id.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots[?(@.time=='09:00')]").isNotEmpty());

        // Cancelar de novo o mesmo agendamento -> 409 APPOINTMENT_NOT_CANCELLABLE
        mockMvc.perform(post("/api/public/barbershops/barbearia-pub/appointments/cancel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token":"%s"}
                                """.formatted(firstToken)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPOINTMENT_NOT_CANCELLABLE"));

        // Avança o relógio para 2026-11-12 08:30-03:00 (1h30 antes das 10:00 -> após o prazo de 2h!)
        testClock.setInstant(Instant.parse("2026-11-12T11:30:00Z"));

        mockMvc.perform(get("/api/public/barbershops/barbearia-pub/appointments/lookup")
                        .param("token", secondToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canCancel").value(false));

        mockMvc.perform(post("/api/public/barbershops/barbearia-pub/appointments/cancel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"%s","email":"rafael@teste.com"}
                                """.formatted(secondCode)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CANCELLATION_WINDOW_CLOSED"));
    }

    @Test
    void databaseExclusionConstraintPreventsConcurrentExactAndOverlappingBookings() throws Exception {
        AccountPrincipal owner = createOwner("concorrencia@barbearia.test", "Dono Concorrência", "52998224725");
        UUID shopId = performPaidCheckoutAndCreateBarbershop(owner, "barbearia-race");

        mockMvc.perform(put("/api/barbershop/hours").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"days\":" + validWeekJson("09:00", "18:00", null, null) + "}"))
                .andExpect(status().isOk());

        UUID serviceId = createService(owner, "Corte + Barba", 30, 7000, true);
        UUID barberId = createBarber(owner, "Barbeiro Único", true, List.of(), true, null);

        // 1) 5 threads simultâneas tentando o MESMO barbeiro e MESMO horário (14:00..14:30)
        int threadCount = 5;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Outcome>> futures = new ArrayList<>();

        for (int index = 0; index < threadCount; index++) {
            final int i = index;
            futures.add(executor.submit(() -> {
                ready.countDown();
                go.await(5, TimeUnit.SECONDS);
                try {
                    PublicAppointmentResponse response = schedulingService.createPublicAppointment(
                            "barbearia-race",
                            new CreatePublicAppointmentRequest(
                                    serviceId.toString(),
                                    barberId.toString(),
                                    "2026-11-12",
                                    "14:00",
                                    "Cliente " + i,
                                    "(11) 99999-000" + i,
                                    "cliente" + i + "@teste.com",
                                    null
                            )
                    );
                    return Outcome.success(response.id());
                } catch (ApiException exception) {
                    return Outcome.failure(exception.status(), exception.code());
                }
            }));
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        go.countDown();

        List<Outcome> outcomes = new ArrayList<>();
        for (Future<Outcome> future : futures) {
            outcomes.add(future.get(15, TimeUnit.SECONDS));
        }

        assertThat(outcomes.stream().filter(Outcome::succeeded)).hasSize(1);
        List<Outcome> failures = outcomes.stream().filter(o -> !o.succeeded()).toList();
        assertThat(failures).hasSize(4);
        assertThat(failures).allSatisfy(failure -> {
            assertThat(failure.status()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(failure.errorCode()).isEqualTo("TIME_SLOT_UNAVAILABLE");
        });

        Integer confirmedSameSlot = jdbcTemplate.queryForObject("""
                        SELECT COUNT(*)
                        FROM appointments
                        WHERE barbershop_id = ?
                          AND barber_id = ?
                          AND status = 'confirmed'
                          AND starts_at >= '2026-11-12T14:00:00-03:00'
                          AND starts_at < '2026-11-12T14:30:00-03:00'
                        """,
                Integer.class,
                shopId,
                barberId
        );
        assertThat(confirmedSameSlot).isEqualTo(1);

        // 2) Concorrência em horários SOBREPOSTOS (16:00..16:30 vs 16:15..16:45) no mesmo barbeiro
        CountDownLatch overlapReady = new CountDownLatch(2);
        CountDownLatch overlapGo = new CountDownLatch(1);
        Future<Outcome> f1600 = executor.submit(() -> {
            overlapReady.countDown();
            overlapGo.await(5, TimeUnit.SECONDS);
            try {
                PublicAppointmentResponse r = schedulingService.createPublicAppointment(
                        "barbearia-race",
                        new CreatePublicAppointmentRequest(
                                serviceId.toString(),
                                barberId.toString(),
                                "2026-11-12",
                                "16:00",
                                "Overlap A",
                                "(11) 98888-1001",
                                "overlap1@teste.com",
                                null
                        )
                );
                return Outcome.success(r.id());
            } catch (ApiException exception) {
                return Outcome.failure(exception.status(), exception.code());
            }
        });
        Future<Outcome> f1615 = executor.submit(() -> {
            overlapReady.countDown();
            overlapGo.await(5, TimeUnit.SECONDS);
            try {
                PublicAppointmentResponse r = schedulingService.createPublicAppointment(
                        "barbearia-race",
                        new CreatePublicAppointmentRequest(
                                serviceId.toString(),
                                barberId.toString(),
                                "2026-11-12",
                                "16:15",
                                "Overlap B",
                                "(11) 98888-1002",
                                "overlap2@teste.com",
                                null
                        )
                );
                return Outcome.success(r.id());
            } catch (ApiException exception) {
                return Outcome.failure(exception.status(), exception.code());
            }
        });

        assertThat(overlapReady.await(5, TimeUnit.SECONDS)).isTrue();
        overlapGo.countDown();

        List<Outcome> overlapOutcomes = List.of(
                f1600.get(15, TimeUnit.SECONDS),
                f1615.get(15, TimeUnit.SECONDS)
        );
        assertThat(overlapOutcomes.stream().filter(Outcome::succeeded)).hasSize(1);
        assertThat(overlapOutcomes.stream().filter(o -> !o.succeeded())).hasSize(1)
                .allSatisfy(failure -> {
                    assertThat(failure.status()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(failure.errorCode()).isEqualTo("TIME_SLOT_UNAVAILABLE");
                });

        Integer confirmedOverlapRows = jdbcTemplate.queryForObject("""
                        SELECT COUNT(*)
                        FROM appointments
                        WHERE barbershop_id = ?
                          AND barber_id = ?
                          AND status = 'confirmed'
                          AND starts_at >= '2026-11-12T16:00:00-03:00'
                          AND ends_at <= '2026-11-12T16:45:00-03:00'
                        """,
                Integer.class,
                shopId,
                barberId
        );
        assertThat(confirmedOverlapRows).isEqualTo(1);

        // 3) Concorrência com "Qualquer profissional" (2 barbeiros livres às 17:00 e 3 threads simultâneas -> 2 vencem, 1 recebe 409)
        UUID secondBarberId = createBarber(owner, "Barbeiro Reserva", true, List.of(), true, null);
        assertThat(secondBarberId).isNotNull();

        CountDownLatch anyReady = new CountDownLatch(3);
        CountDownLatch anyGo = new CountDownLatch(1);
        List<Future<Outcome>> anyFutures = new ArrayList<>();
        for (int index = 0; index < 3; index++) {
            final int i = index;
            anyFutures.add(executor.submit(() -> {
                anyReady.countDown();
                anyGo.await(5, TimeUnit.SECONDS);
                try {
                    PublicAppointmentResponse r = schedulingService.createPublicAppointment(
                            "barbearia-race",
                            new CreatePublicAppointmentRequest(
                                    serviceId.toString(),
                                    null,
                                    "2026-11-12",
                                    "17:00",
                                    "Any " + i,
                                    "(11) 98888-200" + i,
                                    "any" + i + "@teste.com",
                                    null
                            )
                    );
                    return Outcome.success(r.id());
                } catch (ApiException exception) {
                    return Outcome.failure(exception.status(), exception.code());
                }
            }));
        }

        assertThat(anyReady.await(5, TimeUnit.SECONDS)).isTrue();
        anyGo.countDown();

        List<Outcome> anyOutcomes = new ArrayList<>();
        for (Future<Outcome> future : anyFutures) {
            anyOutcomes.add(future.get(15, TimeUnit.SECONDS));
        }
        assertThat(anyOutcomes.stream().filter(Outcome::succeeded)).hasSize(2);
        assertThat(anyOutcomes.stream().filter(o -> !o.succeeded())).hasSize(1)
                .allSatisfy(failure -> {
                    assertThat(failure.status()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(failure.errorCode()).isEqualTo("TIME_SLOT_UNAVAILABLE");
                });

        executor.shutdownNow();
    }

    @Test
    void manualBookingsStatusTransitionsReportsAggregationAndNotificationsLog() throws Exception {
        AccountPrincipal owner = createOwner("relatorio@barbearia.test", "Dono Relatório", "52998224725");
        performPaidCheckoutAndCreateBarbershop(owner, "barbearia-report");

        UUID corteId = createService(owner, "Corte", 30, 5000, true);
        UUID barbaId = createService(owner, "Barba", 20, 3000, true);
        UUID barber1Id = createBarber(owner, "André", true, List.of(), true, null);
        UUID barber2Id = createBarber(owner, "Bruno", true, List.of(), true, null);

        // Bloqueio impede encaixe manual no mesmo horário e exclusão do bloqueio libera
        MvcResult blockResult = mockMvc.perform(post("/api/barbershop/time-blocks").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "barberId":"%s",
                                  "startsAt":"2026-11-10T12:10:00-03:00",
                                  "endsAt":"2026-11-10T12:50:00-03:00",
                                  "reason":"Almoço"
                                }
                                """.formatted(barber1Id)))
                .andExpect(status().isCreated())
                .andReturn();
        UUID blockId = UUID.fromString(jsonString(blockResult, "id"));

        mockMvc.perform(post("/api/barbershop/appointments").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "serviceId":"%s",
                                  "barberId":"%s",
                                  "date":"2026-11-10",
                                  "time":"12:15",
                                  "customerName":"Cliente Bloqueado",
                                  "customerPhone":"(11) 99999-1111",
                                  "customerEmail":"bloqueado@teste.com"
                                }
                                """.formatted(corteId, barber1Id)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TIME_SLOT_UNAVAILABLE"));

        mockMvc.perform(delete("/api/barbershop/time-blocks/{id}", blockId).with(csrf()).with(user(owner)))
                .andExpect(status().isNoContent());

        // Encaixe 1: Corte com André hoje 12:10 (sem exigir antecedência online!) -> completed
        UUID appt1 = createManualAppointment(owner, corteId, barber1Id, "2026-11-10", "12:10", "C1", "c1@teste.com");
        // Encaixe 2: Barba com André hoje 13:00 -> completed
        UUID appt2 = createManualAppointment(owner, barbaId, barber1Id, "2026-11-10", "13:00", "C2", "c2@teste.com");
        // Encaixe 3: Corte com Bruno hoje 14:00 -> no_show
        UUID appt3 = createManualAppointment(owner, corteId, barber2Id, "2026-11-10", "14:00", "C3", "c3@teste.com");
        // Encaixe 4: Barba com Bruno amanhã 10:00 -> cancelled
        UUID appt4 = createManualAppointment(owner, barbaId, barber2Id, "2026-11-11", "10:00", "C4", "c4@teste.com");
        // Encaixe 5: Corte com André amanhã 11:00 -> permanece confirmed
        createManualAppointment(owner, corteId, barber1Id, "2026-11-11", "11:00", "C5", "c5@teste.com");

        mockMvc.perform(patch("/api/barbershop/appointments/{id}/status", appt1).with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"completed\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("completed"));

        mockMvc.perform(patch("/api/barbershop/appointments/{id}/status", appt2).with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"completed\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("completed"));

        mockMvc.perform(patch("/api/barbershop/appointments/{id}/status", appt3).with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"no_show\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("no_show"));

        mockMvc.perform(patch("/api/barbershop/appointments/{id}/status", appt4).with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"cancelled\",\"reason\":\"Cliente avisou por telefone\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("cancelled"))
                .andExpect(jsonPath("$.cancelledBy").value("barbershop_staff"));

        // Segunda transição no mesmo agendamento -> 409 INVALID_STATUS_TRANSITION
        mockMvc.perform(patch("/api/barbershop/appointments/{id}/status", appt1).with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"cancelled\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));

        // Relatórios 2026-11-10 .. 2026-11-11:
        // Total=5, completed=2 (5000+3000=8000), confirmed=1 (5000), cancelled=1, no_show=1
        // Ticket médio = 8000 / 2 = 4000; Comparecimento = 2 / (2 + 1) = 66.7%
        mockMvc.perform(get("/api/barbershop/reports").with(user(owner))
                        .param("from", "2026-11-10")
                        .param("to", "2026-11-11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalAppointments").value(5))
                .andExpect(jsonPath("$.summary.completedAppointments").value(2))
                .andExpect(jsonPath("$.summary.confirmedAppointments").value(1))
                .andExpect(jsonPath("$.summary.cancelledAppointments").value(1))
                .andExpect(jsonPath("$.summary.noShowAppointments").value(1))
                .andExpect(jsonPath("$.summary.realizedRevenueMinor").value(8000))
                .andExpect(jsonPath("$.summary.projectedRevenueMinor").value(5000))
                .andExpect(jsonPath("$.summary.averageTicketMinor").value(4000))
                .andExpect(jsonPath("$.summary.attendanceRatePercent").value(66.7))
                .andExpect(jsonPath("$.topServices.length()").value(2))
                .andExpect(jsonPath("$.topServices[0].serviceName").value("Corte"))
                .andExpect(jsonPath("$.topServices[0].completedCount").value(1))
                .andExpect(jsonPath("$.topServices[0].totalCount").value(3))
                .andExpect(jsonPath("$.topServices[0].revenueMinor").value(5000))
                .andExpect(jsonPath("$.topServices[0].sharePercent").value(50.0))
                .andExpect(jsonPath("$.barberPerformance.length()").value(2))
                .andExpect(jsonPath("$.barberPerformance[0].barberName").value("André"))
                .andExpect(jsonPath("$.barberPerformance[0].completedCount").value(2))
                .andExpect(jsonPath("$.barberPerformance[0].confirmedCount").value(1))
                .andExpect(jsonPath("$.barberPerformance[0].revenueMinor").value(8000))
                .andExpect(jsonPath("$.dailySeries.length()").value(2))
                .andExpect(jsonPath("$.dailySeries[0].date").value("2026-11-10"))
                .andExpect(jsonPath("$.dailySeries[0].completedCount").value(2))
                .andExpect(jsonPath("$.dailySeries[0].noShowCount").value(1))
                .andExpect(jsonPath("$.dailySeries[0].realizedRevenueMinor").value(8000))
                .andExpect(jsonPath("$.dailySeries[1].date").value("2026-11-11"))
                .andExpect(jsonPath("$.dailySeries[1].confirmedCount").value(1))
                .andExpect(jsonPath("$.dailySeries[1].cancelledCount").value(1));

        // Notificações: 5 confirmações * 2 canais + 1 cancelamento * 2 canais = 12 registros LOGGED
        mockMvc.perform(get("/api/barbershop/notifications").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(12))
                .andExpect(jsonPath("$.items[0].status").value("LOGGED"));
    }

    @Test
    void enforcesStrictCrossShopAndBarberRoleIsolation() throws Exception {
        AccountPrincipal ownerA = createOwner("iso-a@barbearia.test", "Dono A", "52998224725");
        AccountPrincipal ownerB = createOwner("iso-b@barbearia.test", "Dono B", "11222333000181");
        UUID shopAId = performPaidCheckoutAndCreateBarbershop(ownerA, "iso-shop-a");
        performPaidCheckoutAndCreateBarbershop(ownerB, "iso-shop-b");

        UUID serviceA = createService(ownerA, "Corte A", 30, 5000, true);
        UUID barberA1 = createBarber(ownerA, "Barbeiro A1", true, List.of(), true, null);
        UUID barberA2 = createBarber(ownerA, "Barbeiro A2", true, List.of(), true, null);

        AccountPrincipal managerA = createManagerAccount(shopAId, "gerente-a@barbearia.test", "Gerente A");
        AccountPrincipal barberUser1 = createBarberAccount(shopAId, barberA1, "barbeiro1@barbearia.test", "Barbeiro A1");

        UUID apptA1 = createManualAppointment(ownerA, serviceA, barberA1, "2026-11-11", "10:00", "Cli A1", "a1@teste.com");
        UUID apptA2 = createManualAppointment(ownerA, serviceA, barberA2, "2026-11-11", "11:00", "Cli A2", "a2@teste.com");

        MvcResult shopWideBlockResult = mockMvc.perform(post("/api/barbershop/time-blocks").with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"barberId":null,"startsAt":"2026-11-11T15:00:00-03:00","endsAt":"2026-11-11T16:00:00-03:00","reason":"Reunião"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        UUID shopWideBlockId = UUID.fromString(jsonString(shopWideBlockResult, "id"));

        MvcResult barber2BlockResult = mockMvc.perform(post("/api/barbershop/time-blocks").with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"barberId":"%s","startsAt":"2026-11-11T16:00:00-03:00","endsAt":"2026-11-11T17:00:00-03:00","reason":"Folga A2"}
                                """.formatted(barberA2)))
                .andExpect(status().isCreated())
                .andReturn();
        UUID barber2BlockId = UUID.fromString(jsonString(barber2BlockResult, "id"));

        // Dono B não vê nem altera dados da Barbearia A
        mockMvc.perform(get("/api/barbershop/appointments").with(user(ownerB))
                        .param("from", "2026-11-11")
                        .param("to", "2026-11-11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());

        mockMvc.perform(patch("/api/barbershop/appointments/{id}/status", apptA1).with(csrf()).with(user(ownerB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"completed\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("APPOINTMENT_NOT_FOUND"));

        mockMvc.perform(delete("/api/barbershop/time-blocks/{id}", shopWideBlockId).with(csrf()).with(user(ownerB)))
                .andExpect(status().isNotFound());

        // Gerente A vê tudo, inclusive relatórios e notificações
        mockMvc.perform(get("/api/barbershop/reports").with(user(managerA))
                        .param("from", "2026-11-10")
                        .param("to", "2026-11-12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalAppointments").value(2));
        mockMvc.perform(get("/api/barbershop/notifications").with(user(managerA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(4));

        // BARBERSHOP_BARBER 1 vê somente os próprios agendamentos e bloqueios; 403 ao tentar outro barbeiro, loja toda, relatórios ou notificações
        mockMvc.perform(get("/api/barbershop/appointments").with(user(barberUser1))
                        .param("from", "2026-11-11")
                        .param("to", "2026-11-11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(apptA1.toString()));

        mockMvc.perform(get("/api/barbershop/appointments").with(user(barberUser1))
                        .param("from", "2026-11-11")
                        .param("to", "2026-11-11")
                        .param("barberId", barberA2.toString()))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/barbershop/appointments").with(csrf()).with(user(barberUser1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "serviceId":"%s",
                                  "barberId":"%s",
                                  "date":"2026-11-11",
                                  "time":"13:00",
                                  "customerName":"Invasão",
                                  "customerPhone":"(11) 99999-9999",
                                  "customerEmail":"invasao@teste.com"
                                }
                                """.formatted(serviceA, barberA2)))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/barbershop/appointments/{id}/status", apptA2).with(csrf()).with(user(barberUser1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"completed\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/barbershop/appointments/{id}/status", apptA1).with(csrf()).with(user(barberUser1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"completed\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("completed"));

        mockMvc.perform(post("/api/barbershop/time-blocks").with(csrf()).with(user(barberUser1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"barberId":null,"startsAt":"2026-11-11T17:00:00-03:00","endsAt":"2026-11-11T18:00:00-03:00","reason":"Loja toda"}
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/barbershop/time-blocks").with(csrf()).with(user(barberUser1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"barberId":"%s","startsAt":"2026-11-11T17:00:00-03:00","endsAt":"2026-11-11T18:00:00-03:00","reason":"Outro"}
                                """.formatted(barberA2)))
                .andExpect(status().isForbidden());

        MvcResult ownBlockResult = mockMvc.perform(post("/api/barbershop/time-blocks").with(csrf()).with(user(barberUser1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"barberId":"%s","startsAt":"2026-11-11T17:00:00-03:00","endsAt":"2026-11-11T18:00:00-03:00","reason":"Folga própria"}
                                """.formatted(barberA1)))
                .andExpect(status().isCreated())
                .andReturn();
        UUID ownBlockId = UUID.fromString(jsonString(ownBlockResult, "id"));

        mockMvc.perform(get("/api/barbershop/time-blocks").with(user(barberUser1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(ownBlockId.toString()));

        mockMvc.perform(delete("/api/barbershop/time-blocks/{id}", shopWideBlockId).with(csrf()).with(user(barberUser1)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/barbershop/time-blocks/{id}", barber2BlockId).with(csrf()).with(user(barberUser1)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/barbershop/time-blocks/{id}", ownBlockId).with(csrf()).with(user(barberUser1)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/barbershop/reports").with(user(barberUser1))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/barbershop/notifications").with(user(barberUser1))).andExpect(status().isForbidden());
    }

    @Test
    void suspendedAndBillingBlockedBarbershopsReturn503PublicAnd403InternalWrites() throws Exception {
        AccountPrincipal owner = createOwner("susp-sched@barbearia.test", "Dono Susp", "52998224725");
        AccountPrincipal platformOwner = createPlatformOwner("plat-susp@platform.test");
        UUID shopId = performPaidCheckoutAndCreateBarbershop(owner, "barbearia-susp");

        mockMvc.perform(put("/api/barbershop/hours").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"days\":" + validWeekJson("09:00", "18:00", null, null) + "}"))
                .andExpect(status().isOk());
        UUID serviceId = createService(owner, "Corte", 30, 5000, true);
        UUID barberId = createBarber(owner, "Barbeiro", true, List.of(), true, null);
        UUID apptId = createManualAppointment(owner, serviceId, barberId, "2026-11-12", "10:00", "Cli", "cli@teste.com");

        // Suspende barbearia -> 503 no público e 403 BARBERSHOP_SUSPENDED nas escritas internas
        mockMvc.perform(post("/api/platform/barbershops/{id}/suspend", shopId)
                        .with(csrf())
                        .with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Suspensão de teste\"}"))
                .andExpect(status().isOk());

        assertPublicSchedulingUnavailable("barbearia-susp", serviceId);
        assertInternalSchedulingWritesBlocked(owner, serviceId, barberId, apptId, "BARBERSHOP_SUSPENDED");

        // Reativa e coloca assinatura bloqueada após carência -> 503 público e 403 SUBSCRIPTION_BLOCKED interno
        mockMvc.perform(post("/api/platform/barbershops/{id}/reactivate", shopId)
                        .with(csrf())
                        .with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Reativação de teste\"}"))
                .andExpect(status().isOk());

        String asaasSubId = jdbcTemplate.queryForObject(
                "SELECT asaas_subscription_id FROM subscriptions WHERE owner_user_id = ?",
                String.class,
                owner.id()
        );
        mockMvc.perform(post("/api/webhooks/asaas")
                        .header("asaas-access-token", WEBHOOK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id":"evt_sched_overdue","event":"PAYMENT_CREATED","payment":{"id":"pay_sched_1","subscription":"%s","value":100.00,"dueDate":"2026-12-10"}}
                                """.formatted(asaasSubId)))
                .andExpect(status().isOk());

        testClock.setInstant(Instant.parse("2026-12-16T15:00:00Z"));
        assertPublicSchedulingUnavailable("barbearia-susp", serviceId);
        assertInternalSchedulingWritesBlocked(owner, serviceId, barberId, apptId, "SUBSCRIPTION_BLOCKED");
    }

    @Test
    void reminderJobSendsOncePerChannelAndIsIdempotent() throws Exception {
        AccountPrincipal owner = createOwner("lembrete@barbearia.test", "Dono Lembrete", "52998224725");
        UUID shopId = performPaidCheckoutAndCreateBarbershop(owner, "barbearia-lembrete");

        UUID serviceId = createService(owner, "Corte", 30, 5000, true);
        UUID barberId = createBarber(owner, "Léo", true, List.of(), true, null);

        // Agora é 2026-11-10 12:00-03:00; reminder_hours_before padrão é 2h
        // Elegível: 13:30 (dentro das próximas 2h)
        UUID eligibleAppt = createManualAppointment(owner, serviceId, barberId, "2026-11-10", "13:30", "Elegível", "elegivel@teste.com");
        // Fora da janela: 16:00 (4h à frente)
        createManualAppointment(owner, serviceId, barberId, "2026-11-10", "16:00", "Distante", "distante@teste.com");
        // Cancelado dentro da janela: 12:30 -> não deve receber lembrete
        UUID cancelledAppt = createManualAppointment(owner, serviceId, barberId, "2026-11-10", "12:30", "Cancelado", "cancelado@teste.com");
        mockMvc.perform(patch("/api/barbershop/appointments/{id}/status", cancelledAppt).with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"cancelled\"}"))
                .andExpect(status().isOk());

        int firstRunCount = appointmentReminderJob.processDueReminders();
        assertThat(firstRunCount).isEqualTo(1);

        Integer reminderCountAfterFirst = jdbcTemplate.queryForObject("""
                        SELECT COUNT(*)
                        FROM notification_deliveries
                        WHERE barbershop_id = ?
                          AND event_type = 'BOOKING_REMINDER'
                        """,
                Integer.class,
                shopId
        );
        assertThat(reminderCountAfterFirst).isEqualTo(2);

        // Segunda execução do job e disparo direto duplicado não devem criar novos lembretes
        int secondRunCount = appointmentReminderJob.processDueReminders();
        assertThat(secondRunCount).isZero();

        notificationDispatchPort.sendEmail(
                shopId,
                eligibleAppt,
                "BOOKING_REMINDER",
                "Elegível",
                "elegivel@teste.com",
                "Duplicado",
                "Corpo"
        );
        notificationDispatchPort.sendWhatsApp(
                shopId,
                eligibleAppt,
                "BOOKING_REMINDER",
                "Elegível",
                "(11) 99999-1111",
                "Duplicado"
        );

        Integer reminderCountAfterSecond = jdbcTemplate.queryForObject("""
                        SELECT COUNT(*)
                        FROM notification_deliveries
                        WHERE barbershop_id = ?
                          AND event_type = 'BOOKING_REMINDER'
                        """,
                Integer.class,
                shopId
        );
        assertThat(reminderCountAfterSecond).isEqualTo(2);
    }

    private void assertPublicSchedulingUnavailable(String slug, UUID serviceId) throws Exception {
        mockMvc.perform(get("/api/public/barbershops/{slug}/availability", slug)
                        .param("serviceId", serviceId.toString())
                        .param("date", "2026-11-12"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("BARBERSHOP_UNAVAILABLE"));

        mockMvc.perform(post("/api/public/barbershops/{slug}/appointments", slug)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "serviceId":"%s",
                                  "date":"2026-11-12",
                                  "time":"11:00",
                                  "customerName":"Teste",
                                  "customerPhone":"(11) 99999-1111",
                                  "customerEmail":"teste@teste.com"
                                }
                                """.formatted(serviceId)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("BARBERSHOP_UNAVAILABLE"));

        mockMvc.perform(get("/api/public/barbershops/{slug}/appointments/lookup", slug)
                        .param("token", "qualquer"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("BARBERSHOP_UNAVAILABLE"));

        mockMvc.perform(post("/api/public/barbershops/{slug}/appointments/cancel", slug)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"qualquer\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("BARBERSHOP_UNAVAILABLE"));
    }

    private void assertInternalSchedulingWritesBlocked(
            AccountPrincipal owner,
            UUID serviceId,
            UUID barberId,
            UUID appointmentId,
            String expectedCode
    ) throws Exception {
        mockMvc.perform(post("/api/barbershop/appointments").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "serviceId":"%s",
                                  "barberId":"%s",
                                  "date":"2026-11-12",
                                  "time":"11:00",
                                  "customerName":"Bloqueado",
                                  "customerPhone":"(11) 99999-1111",
                                  "customerEmail":"bloq@teste.com"
                                }
                                """.formatted(serviceId, barberId)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(expectedCode));

        mockMvc.perform(patch("/api/barbershop/appointments/{id}/status", appointmentId).with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"completed\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(expectedCode));

        mockMvc.perform(post("/api/barbershop/time-blocks").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"barberId":null,"startsAt":"2026-11-12T12:00:00-03:00","endsAt":"2026-11-12T13:00:00-03:00","reason":"Bloqueio"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(expectedCode));
    }

    private UUID createManualAppointment(
            AccountPrincipal actor,
            UUID serviceId,
            UUID barberId,
            String date,
            String time,
            String customerName,
            String customerEmail
    ) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/barbershop/appointments").with(csrf()).with(user(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "serviceId":"%s",
                                  "barberId":"%s",
                                  "date":"%s",
                                  "time":"%s",
                                  "customerName":"%s",
                                  "customerPhone":"(11) 99999-1111",
                                  "customerEmail":"%s"
                                }
                                """.formatted(serviceId, barberId, date, time, customerName, customerEmail)))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(jsonString(result, "id"));
    }

    private UUID createService(
            AccountPrincipal owner,
            String name,
            int durationMinutes,
            long priceMinor,
            boolean active
    ) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/barbershop/services").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","durationMinutes":%d,"priceMinor":%d,"active":%s}
                                """.formatted(name, durationMinutes, priceMinor, active)))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(jsonString(result, "id"));
    }

    private UUID createBarber(
            AccountPrincipal owner,
            String name,
            boolean allServices,
            List<UUID> serviceIds,
            boolean usesBarbershopHours,
            String businessHoursJson
    ) throws Exception {
        String serviceIdsJson = serviceIds.stream()
                .map(id -> "\"" + id + "\"")
                .collect(java.util.stream.Collectors.joining(",", "[", "]"));
        String hoursPart = businessHoursJson == null ? "null" : businessHoursJson;
        MvcResult result = mockMvc.perform(post("/api/barbershop/barbers").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name":"%s",
                                  "active":true,
                                  "allServices":%s,
                                  "serviceIds":%s,
                                  "usesBarbershopHours":%s,
                                  "businessHours":%s
                                }
                                """.formatted(name, allServices, serviceIdsJson, usesBarbershopHours, hoursPart)))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(jsonString(result, "id"));
    }

    private UUID performPaidCheckoutAndCreateBarbershop(AccountPrincipal owner, String slug) throws Exception {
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
                                {"id":"evt_setup_%s","event":"PAYMENT_CONFIRMED","payment":{"id":"%s","subscription":"%s","value":100.00,"dueDate":"2026-11-10"}}
                                """.formatted(slug, asaasPayId, asaasSubId)))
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

    private AccountPrincipal createOwner(String email, String name, String documentNumber) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO users (id, email, display_name, password_hash, role, enabled, document_number)
                VALUES (?, ?, ?, ?, 'BARBERSHOP_OWNER', TRUE, ?)
                """, id, email, name, passwordEncoder.encode("senha-segura-123"), documentNumber);
        return new AccountPrincipal(id, email, name, AccountRole.BARBERSHOP_OWNER, true, null);
    }

    private AccountPrincipal createManagerAccount(UUID barbershopId, String email, String name) {
        UUID userId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO users (id, email, display_name, password_hash, role, enabled)
                VALUES (?, ?, ?, ?, 'BARBERSHOP_MANAGER', TRUE)
                """, userId, email, name, passwordEncoder.encode("senha-segura-123"));
        jdbcTemplate.update("""
                INSERT INTO barbershop_memberships (id, barbershop_id, user_id, role, barber_id)
                VALUES (?, ?, ?, 'BARBERSHOP_MANAGER', NULL)
                """, UUID.randomUUID(), barbershopId, userId);
        return new AccountPrincipal(userId, email, name, AccountRole.BARBERSHOP_MANAGER, true, null);
    }

    private AccountPrincipal createBarberAccount(UUID barbershopId, UUID barberId, String email, String name) {
        UUID userId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO users (id, email, display_name, password_hash, role, enabled)
                VALUES (?, ?, ?, ?, 'BARBERSHOP_BARBER', TRUE)
                """, userId, email, name, passwordEncoder.encode("senha-segura-123"));
        jdbcTemplate.update("""
                INSERT INTO barbershop_memberships (id, barbershop_id, user_id, role, barber_id)
                VALUES (?, ?, ?, 'BARBERSHOP_BARBER', ?)
                """, UUID.randomUUID(), barbershopId, userId, barberId);
        return new AccountPrincipal(userId, email, name, AccountRole.BARBERSHOP_BARBER, true, null);
    }

    private AccountPrincipal createPlatformOwner(String email) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO users (id, email, display_name, password_hash, role, enabled)
                VALUES (?, ?, 'Platform Owner', ?, 'PLATFORM_OWNER', TRUE)
                """, id, email, passwordEncoder.encode("senha-segura-123"));
        return new AccountPrincipal(id, email, "Platform Owner", AccountRole.PLATFORM_OWNER, true, null);
    }

    private static String validWeekJson(String openTime, String closeTime, String breakStart, String breakEnd) {
        String breakStartJson = breakStart == null ? "null" : "\"" + breakStart + "\"";
        String breakEndJson = breakEnd == null ? "null" : "\"" + breakEnd + "\"";
        StringBuilder sb = new StringBuilder("[");
        for (int day = 1; day <= 6; day++) {
            sb.append("""
                    {"dayOfWeek":%d,"isOpen":true,"openTime":"%s","closeTime":"%s","breakStartTime":%s,"breakEndTime":%s},
                    """.formatted(day, openTime, closeTime, breakStartJson, breakEndJson));
        }
        sb.append("{\"dayOfWeek\":7,\"isOpen\":false,\"openTime\":null,\"closeTime\":null,\"breakStartTime\":null,\"breakEndTime\":null}]");
        return sb.toString();
    }

    private static String jsonString(MvcResult result, String field) throws Exception {
        String pattern = String.format(JSON_STRING_FIELD.pattern(), Pattern.quote(field));
        Matcher matcher = Pattern.compile(pattern)
                .matcher(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(matcher.find()).as("JSON field %s", field).isTrue();
        return matcher.group(1);
    }

    private record Outcome(boolean succeeded, String appointmentId, HttpStatus status, String errorCode) {
        static Outcome success(String appointmentId) {
            return new Outcome(true, appointmentId, HttpStatus.CREATED, null);
        }

        static Outcome failure(HttpStatus status, String errorCode) {
            return new Outcome(false, null, status, errorCode);
        }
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
