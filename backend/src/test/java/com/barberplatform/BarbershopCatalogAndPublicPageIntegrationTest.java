package com.barberplatform;

import com.barberplatform.billing.AsaasClient;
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
import org.springframework.dao.DataIntegrityViolationException;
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
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(BarbershopCatalogAndPublicPageIntegrationTest.TestBeansConfiguration.class)
class BarbershopCatalogAndPublicPageIntegrationTest {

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
                "TRUNCATE TABLE notification_deliveries, barber_time_blocks, appointments, barbershop_memberships, barber_business_hours, barber_services, barbershop_barbers, barbershop_business_hours, barbershop_services, media_assets, account_action_tokens, platform_audit_logs, platform_settings, billing_webhook_events, invoices, subscriptions, barbershops, monthly_platform_snapshots, daily_platform_snapshots, users"
        );
        asaasClient.reset();
        testClock.setInstant(Instant.parse("2026-11-10T15:00:00Z"));
    }

    @Test
    void servicesCrudValidatesInputsAndIsolatesTwoBarbershops() throws Exception {
        AccountPrincipal ownerWithoutShop = createOwner("sem-loja@barbearia.test", "Sem Loja", "52998224725");
        AccountPrincipal ownerA = createOwner("dono-a@barbearia.test", "Dono A", "52998224725");
        AccountPrincipal ownerB = createOwner("dono-b@barbearia.test", "Dono B", "11222333000181");
        AccountPrincipal platformOwner = createPlatformOwner("admin@platform.test");

        // Autorização: anônimo 401, plataforma 403, dono sem barbearia 404, sem CSRF 403
        mockMvc.perform(get("/api/barbershop/services")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/barbershop/services").with(user(platformOwner))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/barbershop/services").with(user(ownerWithoutShop)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BARBERSHOP_NOT_FOUND"));
        mockMvc.perform(post("/api/barbershop/services").with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Corte\",\"durationMinutes\":30,\"priceMinor\":5000}"))
                .andExpect(status().isForbidden());

        performPaidCheckoutAndCreateBarbershop(ownerA, "barbearia-a");
        performPaidCheckoutAndCreateBarbershop(ownerB, "barbearia-b");

        mockMvc.perform(get("/api/barbershop/services").with(user(ownerA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());

        // Validações de entrada -> 400
        mockMvc.perform(post("/api/barbershop/services").with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"A\",\"durationMinutes\":30,\"priceMinor\":5000}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SERVICE_NAME"));

        mockMvc.perform(post("/api/barbershop/services").with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Corte","description":"%s","durationMinutes":30,"priceMinor":5000}
                                """.formatted("x".repeat(301))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SERVICE_DESCRIPTION"));

        mockMvc.perform(post("/api/barbershop/services").with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Corte\",\"durationMinutes\":4,\"priceMinor\":5000}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SERVICE_DURATION"));

        mockMvc.perform(post("/api/barbershop/services").with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Corte\",\"durationMinutes\":481,\"priceMinor\":5000}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SERVICE_DURATION"));

        mockMvc.perform(post("/api/barbershop/services").with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Corte\",\"durationMinutes\":30,\"priceMinor\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SERVICE_PRICE"));

        mockMvc.perform(post("/api/barbershop/services").with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Corte\",\"durationMinutes\":30,\"priceMinor\":10000001}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SERVICE_PRICE"));

        // Criação de dois serviços na Barbearia A
        MvcResult createFirst = mockMvc.perform(post("/api/barbershop/services").with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"  Corte Clássico  ","description":"  Tesoura e máquina  ","durationMinutes":45,"priceMinor":5500}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Corte Clássico"))
                .andExpect(jsonPath("$.description").value("Tesoura e máquina"))
                .andExpect(jsonPath("$.durationMinutes").value(45))
                .andExpect(jsonPath("$.priceMinor").value(5500))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.displayOrder").value(0))
                .andReturn();
        UUID serviceA1 = UUID.fromString(jsonString(createFirst, "id"));

        MvcResult createSecond = mockMvc.perform(post("/api/barbershop/services").with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Barba Completa","description":null,"durationMinutes":30,"priceMinor":4000,"active":false}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.displayOrder").value(1))
                .andReturn();
        UUID serviceA2 = UUID.fromString(jsonString(createSecond, "id"));

        // Dono B não vê serviços de A e não pode editar nem excluir
        mockMvc.perform(get("/api/barbershop/services").with(user(ownerB)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());

        mockMvc.perform(put("/api/barbershop/services/{id}", serviceA1).with(csrf()).with(user(ownerB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Invadido\",\"durationMinutes\":30,\"priceMinor\":5000,\"active\":true}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SERVICE_NOT_FOUND"));

        mockMvc.perform(delete("/api/barbershop/services/{id}", serviceA1).with(csrf()).with(user(ownerB)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SERVICE_NOT_FOUND"));

        // Dono A edita serviço 1 e exclui serviço 2
        mockMvc.perform(put("/api/barbershop/services/{id}", serviceA1).with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Corte + Lavagem","description":"Acabamento na navalha","durationMinutes":60,"priceMinor":6900,"active":true}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Corte + Lavagem"))
                .andExpect(jsonPath("$.durationMinutes").value(60))
                .andExpect(jsonPath("$.priceMinor").value(6900))
                .andExpect(jsonPath("$.displayOrder").value(0));

        mockMvc.perform(delete("/api/barbershop/services/{id}", serviceA2).with(csrf()).with(user(ownerA)))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/api/barbershop/services/{id}", serviceA2).with(csrf()).with(user(ownerA)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SERVICE_NOT_FOUND"));

        mockMvc.perform(get("/api/barbershop/services").with(user(ownerA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(serviceA1.toString()))
                .andExpect(jsonPath("$.items[0].name").value("Corte + Lavagem"));
    }

    @Test
    void barbersCrudValidatesServicesCrossShopIsolationAndCustomHours() throws Exception {
        AccountPrincipal ownerA = createOwner("barbeiro-a@barbearia.test", "Dono A", "52998224725");
        AccountPrincipal ownerB = createOwner("barbeiro-b@barbearia.test", "Dono B", "11222333000181");
        UUID shopAId = performPaidCheckoutAndCreateBarbershop(ownerA, "shop-barbeiro-a");
        UUID shopBId = performPaidCheckoutAndCreateBarbershop(ownerB, "shop-barbeiro-b");

        UUID serviceA1 = createService(ownerA, "Corte", 30, 5000, true);
        UUID serviceA2 = createService(ownerA, "Barba", 25, 3500, true);
        UUID serviceB1 = createService(ownerB, "Corte B", 30, 4500, true);

        // Validações de barbeiro
        mockMvc.perform(post("/api/barbershop/barbers").with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"A\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_BARBER_NAME"));

        mockMvc.perform(post("/api/barbershop/barbers").with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Carlos","phone":"123"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PHONE"));

        // UUID malformado em serviceIds -> 400 INVALID_SERVICE_SELECTION
        mockMvc.perform(post("/api/barbershop/barbers").with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Carlos","allServices":false,"serviceIds":["invalido"]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SERVICE_SELECTION"));

        // Duplicata em serviceIds -> 400 INVALID_SERVICE_SELECTION
        mockMvc.perform(post("/api/barbershop/barbers").with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Carlos","allServices":false,"serviceIds":["%s","%s"]}
                                """.formatted(serviceA1, serviceA1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SERVICE_SELECTION"));

        // Serviço pertencente à Barbearia B -> 400 INVALID_SERVICE_SELECTION
        mockMvc.perform(post("/api/barbershop/barbers").with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Carlos","allServices":false,"serviceIds":["%s"]}
                                """.formatted(serviceB1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SERVICE_SELECTION"));

        // Horário próprio inválido quando usesBarbershopHours=false -> 400 INVALID_BUSINESS_HOURS
        mockMvc.perform(post("/api/barbershop/barbers").with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Carlos","usesBarbershopHours":false,"businessHours":[]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_BUSINESS_HOURS"));

        // Barbeiro 1: padrão (allServices=true, usesBarbershopHours=true)
        MvcResult createBarber1 = mockMvc.perform(post("/api/barbershop/barbers").with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Lucas Silva","roleTitle":"Barbeiro Sênior","bio":"Especialista em degradê.","phone":"(11) 98888-0001"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Lucas Silva"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.allServices").value(true))
                .andExpect(jsonPath("$.serviceIds").isEmpty())
                .andExpect(jsonPath("$.usesBarbershopHours").value(true))
                .andExpect(jsonPath("$.businessHours").isEmpty())
                .andExpect(jsonPath("$.displayOrder").value(0))
                .andReturn();
        UUID barberA1 = UUID.fromString(jsonString(createBarber1, "id"));

        // Proteção composta no PostgreSQL: tentativa direta de vincular barbeiro A com serviço B falha no banco
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO barber_services (barbershop_id, barber_id, service_id) VALUES (?, ?, ?)",
                shopAId, barberA1, serviceB1
        ));
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO barber_services (barbershop_id, barber_id, service_id) VALUES (?, ?, ?)",
                shopBId, barberA1, serviceB1
        ));

        // Barbeiro 2: serviços específicos e horário próprio
        String customHoursJson = validWeekJson("10:00", "20:00", "13:00", "14:00");
        MvcResult createBarber2 = mockMvc.perform(post("/api/barbershop/barbers").with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name":"Mateus Costa",
                                  "roleTitle":"Barbeiro",
                                  "bio":"Foco em barba.",
                                  "phone":"",
                                  "active":true,
                                  "allServices":false,
                                  "serviceIds":["%s","%s"],
                                  "usesBarbershopHours":false,
                                  "businessHours":%s
                                }
                                """.formatted(serviceA1, serviceA2, customHoursJson)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.phone").doesNotExist())
                .andExpect(jsonPath("$.allServices").value(false))
                .andExpect(jsonPath("$.serviceIds.length()").value(2))
                .andExpect(jsonPath("$.usesBarbershopHours").value(false))
                .andExpect(jsonPath("$.businessHours.length()").value(7))
                .andExpect(jsonPath("$.businessHours[0].dayOfWeek").value(1))
                .andExpect(jsonPath("$.businessHours[0].isOpen").value(true))
                .andExpect(jsonPath("$.businessHours[0].openTime").value("10:00"))
                .andExpect(jsonPath("$.businessHours[0].breakStartTime").value("13:00"))
                .andExpect(jsonPath("$.businessHours[6].dayOfWeek").value(7))
                .andExpect(jsonPath("$.businessHours[6].isOpen").value(false))
                .andExpect(jsonPath("$.displayOrder").value(1))
                .andReturn();
        UUID barberA2 = UUID.fromString(jsonString(createBarber2, "id"));

        // Dono B não vê nem altera nem exclui barbeiro de A
        mockMvc.perform(get("/api/barbershop/barbers").with(user(ownerB)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());

        mockMvc.perform(put("/api/barbershop/barbers/{id}", barberA2).with(csrf()).with(user(ownerB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Invasor\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BARBER_NOT_FOUND"));

        mockMvc.perform(delete("/api/barbershop/barbers/{id}", barberA2).with(csrf()).with(user(ownerB)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BARBER_NOT_FOUND"));

        // Atualizar barbeiro 2 voltando para allServices=true e usesBarbershopHours=true limpa tabelas filhas
        mockMvc.perform(put("/api/barbershop/barbers/{id}", barberA2).with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name":"Mateus Atualizado",
                                  "roleTitle":"Master",
                                  "bio":"Bio atualizada",
                                  "phone":"11977778888",
                                  "active":true,
                                  "allServices":true,
                                  "serviceIds":["%s"],
                                  "usesBarbershopHours":true,
                                  "businessHours":%s
                                }
                                """.formatted(serviceA1, customHoursJson)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Mateus Atualizado"))
                .andExpect(jsonPath("$.allServices").value(true))
                .andExpect(jsonPath("$.serviceIds").isEmpty())
                .andExpect(jsonPath("$.usesBarbershopHours").value(true))
                .andExpect(jsonPath("$.businessHours").isEmpty());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM barber_services WHERE barber_id = ?", Integer.class, barberA2))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM barber_business_hours WHERE barber_id = ?", Integer.class, barberA2))
                .isZero();

        // Também aceita allServices=false com lista vazia []
        mockMvc.perform(put("/api/barbershop/barbers/{id}", barberA1).with(csrf()).with(user(ownerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Lucas Silva","allServices":false,"serviceIds":[],"usesBarbershopHours":true}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allServices").value(false))
                .andExpect(jsonPath("$.serviceIds").isEmpty());

        mockMvc.perform(delete("/api/barbershop/barbers/{id}", barberA1).with(csrf()).with(user(ownerA)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/barbershop/barbers").with(user(ownerA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(barberA2.toString()));
    }

    @Test
    void businessHoursReturnsDefaultBeforeSaveValidatesIntervalsAndPersistsWeek() throws Exception {
        AccountPrincipal owner = createOwner("hours@barbearia.test", "Dono Expediente", "52998224725");
        performPaidCheckoutAndCreateBarbershop(owner, "barbearia-expediente");

        // Antes de configurar: configured=false com sugestão padrão
        mockMvc.perform(get("/api/barbershop/hours").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(false))
                .andExpect(jsonPath("$.days.length()").value(7))
                .andExpect(jsonPath("$.days[0].dayOfWeek").value(1))
                .andExpect(jsonPath("$.days[0].isOpen").value(true))
                .andExpect(jsonPath("$.days[0].openTime").value("09:00"))
                .andExpect(jsonPath("$.days[0].closeTime").value("19:00"))
                .andExpect(jsonPath("$.days[5].dayOfWeek").value(6))
                .andExpect(jsonPath("$.days[5].openTime").value("09:00"))
                .andExpect(jsonPath("$.days[5].closeTime").value("17:00"))
                .andExpect(jsonPath("$.days[6].dayOfWeek").value(7))
                .andExpect(jsonPath("$.days[6].isOpen").value(false))
                .andExpect(jsonPath("$.days[6].openTime").doesNotExist());

        // Falta um dia -> 400
        mockMvc.perform(put("/api/barbershop/hours").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"days":[{"dayOfWeek":1,"isOpen":true,"openTime":"09:00","closeTime":"18:00"}]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_BUSINESS_HOURS"));

        // Abertura >= fechamento -> 400
        mockMvc.perform(put("/api/barbershop/hours").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"days":%s}
                                """.formatted(validWeekJson("18:00", "09:00", null, null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_BUSINESS_HOURS"));

        // Apenas início do intervalo sem fim -> 400
        mockMvc.perform(put("/api/barbershop/hours").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"days":%s}
                                """.formatted(validWeekJson("09:00", "19:00", "12:00", null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_BUSINESS_HOURS"));

        // Intervalo fora do limite estrito (breakStartTime == openTime) -> 400
        mockMvc.perform(put("/api/barbershop/hours").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"days":%s}
                                """.formatted(validWeekJson("09:00", "19:00", "09:00", "13:00"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_BUSINESS_HOURS"));

        // Intervalo invertido -> 400
        mockMvc.perform(put("/api/barbershop/hours").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"days":%s}
                                """.formatted(validWeekJson("09:00", "19:00", "14:00", "13:00"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_BUSINESS_HOURS"));

        // Salva semana válida (enviada fora de ordem, retorna ordenada 1..7)
        String reversedValidDays = """
                [
                  {"dayOfWeek":7,"isOpen":false,"openTime":"09:00","closeTime":"18:00"},
                  {"dayOfWeek":6,"isOpen":true,"openTime":"08:30","closeTime":"16:00","breakStartTime":null,"breakEndTime":null},
                  {"dayOfWeek":5,"isOpen":true,"openTime":"09:00","closeTime":"19:00","breakStartTime":"12:00","breakEndTime":"13:30"},
                  {"dayOfWeek":4,"isOpen":true,"openTime":"09:00","closeTime":"19:00","breakStartTime":"12:00","breakEndTime":"13:30"},
                  {"dayOfWeek":3,"isOpen":true,"openTime":"09:00","closeTime":"19:00","breakStartTime":"12:00","breakEndTime":"13:30"},
                  {"dayOfWeek":2,"isOpen":true,"openTime":"09:00","closeTime":"19:00","breakStartTime":"12:00","breakEndTime":"13:30"},
                  {"dayOfWeek":1,"isOpen":true,"openTime":"09:00","closeTime":"20:00","breakStartTime":"12:30","breakEndTime":"13:30"}
                ]
                """;
        mockMvc.perform(put("/api/barbershop/hours").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"days\":" + reversedValidDays + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(true))
                .andExpect(jsonPath("$.days[0].dayOfWeek").value(1))
                .andExpect(jsonPath("$.days[0].closeTime").value("20:00"))
                .andExpect(jsonPath("$.days[0].breakStartTime").value("12:30"))
                .andExpect(jsonPath("$.days[6].dayOfWeek").value(7))
                .andExpect(jsonPath("$.days[6].isOpen").value(false))
                .andExpect(jsonPath("$.days[6].openTime").doesNotExist());

        mockMvc.perform(get("/api/barbershop/hours").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(true))
                .andExpect(jsonPath("$.days[0].openTime").value("09:00"))
                .andExpect(jsonPath("$.days[5].openTime").value("08:30"));
    }

    @Test
    void barbershopProfileFieldsNormalizeInstagramValidateAccentColorAndPreserveFallback() throws Exception {
        AccountPrincipal owner = createOwner("perfil@barbearia.test", "Dono Perfil", "52998224725");
        performPaidCheckoutOnly(owner, "evt_perfil");

        // POST com apenas 5 campos originais usa accentColor padrão 'cobalt'
        mockMvc.perform(post("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Barbearia Perfil","city":"Recife","state":"PE","phone":"81999998888","slug":"barbearia-perfil"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accentColor").value("cobalt"))
                .andExpect(jsonPath("$.description").doesNotExist())
                .andExpect(jsonPath("$.instagramHandle").doesNotExist());

        // Instagram inválido -> 400 INVALID_INSTAGRAM
        for (String badInstagram : new String[]{"@", "usuario com espaco", "https://facebook.com/barber", "a".repeat(31), "https://instagram.com/"}) {
            mockMvc.perform(put("/api/barbershop").with(csrf()).with(user(owner))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"name":"Barbearia Perfil","city":"Recife","state":"PE","phone":"81999998888","slug":"barbearia-perfil","instagramHandle":"%s"}
                                    """.formatted(badInstagram)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INSTAGRAM"));
        }

        // Cor inválida -> 400 INVALID_ACCENT_COLOR
        mockMvc.perform(put("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Barbearia Perfil","city":"Recife","state":"PE","phone":"81999998888","slug":"barbearia-perfil","accentColor":"neon"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ACCENT_COLOR"));

        // Limites de descrição, endereço e bairro
        mockMvc.perform(put("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Barbearia Perfil","city":"Recife","state":"PE","phone":"81999998888","slug":"barbearia-perfil","description":"%s"}
                                """.formatted("d".repeat(501))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_DESCRIPTION"));

        // Normalização de @usuario e URL instagram.com/usuario + cor emerald
        mockMvc.perform(put("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name":"Barbearia Perfil",
                                  "city":"Recife",
                                  "state":"PE",
                                  "phone":"81999998888",
                                  "slug":"barbearia-perfil",
                                  "description":"  Cortes clássicos e toalha quente.  ",
                                  "addressLine":"  Rua da Aurora, 420  ",
                                  "neighborhood":"  Boa Vista  ",
                                  "instagramHandle":"  @barbearia.recife_01  ",
                                  "accentColor":"emerald"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Cortes clássicos e toalha quente."))
                .andExpect(jsonPath("$.addressLine").value("Rua da Aurora, 420"))
                .andExpect(jsonPath("$.neighborhood").value("Boa Vista"))
                .andExpect(jsonPath("$.instagramHandle").value("barbearia.recife_01"))
                .andExpect(jsonPath("$.accentColor").value("emerald"));

        // URL do Instagram também normaliza para usuario e PUT sem accentColor preserva emerald
        mockMvc.perform(put("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name":"Barbearia Perfil",
                                  "city":"Recife",
                                  "state":"PE",
                                  "phone":"81999998888",
                                  "slug":"barbearia-perfil",
                                  "instagramHandle":"https://www.instagram.com/barbearia.url/?igsh=abc"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.instagramHandle").value("barbearia.url"))
                .andExpect(jsonPath("$.accentColor").value("emerald"));

        mockMvc.perform(get("/api/barbershop").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.instagramHandle").value("barbearia.url"))
                .andExpect(jsonPath("$.accentColor").value("emerald"));
    }

    @Test
    void enforcesSuspendedAndBillingBlockedOnCatalogWritesWhileAllowingGracePeriod() throws Exception {
        AccountPrincipal owner = createOwner("bloqueio@barbearia.test", "Dono Bloqueio", "52998224725");
        AccountPrincipal platformOwner = createPlatformOwner("admin-bloqueio@platform.test");
        UUID barbershopId = performPaidCheckoutAndCreateBarbershop(owner, "barbearia-bloqueio");
        UUID serviceId = createService(owner, "Corte", 30, 4500, true);
        UUID barberId = createBarber(owner, "Rafael");

        // Suspensão pela plataforma bloqueia todas as escritas de catálogo, mas mantém leitura
        mockMvc.perform(post("/api/platform/barbershops/{id}/suspend", barbershopId)
                        .with(csrf())
                        .with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Suspensão preventiva para conferência\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/barbershop/services").with(user(owner))).andExpect(status().isOk());
        mockMvc.perform(get("/api/barbershop/barbers").with(user(owner))).andExpect(status().isOk());
        mockMvc.perform(get("/api/barbershop/hours").with(user(owner))).andExpect(status().isOk());

        assertCatalogWritesBlocked(owner, serviceId, barberId, "BARBERSHOP_SUSPENDED");

        // Reativação libera escritas
        mockMvc.perform(post("/api/platform/barbershops/{id}/reactivate", barbershopId)
                        .with(csrf())
                        .with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Situação cadastral regularizada\"}"))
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
                                {"id":"evt_open_grace","event":"PAYMENT_CREATED","payment":{"id":"pay_grace_cat","subscription":"%s","value":100.00,"dueDate":"2026-12-10"}}
                                """.formatted(asaasSubId)))
                .andExpect(status().isOk());

        // 2º dia de atraso (carência 5 dias): grace_period -> escritas liberadas!
        testClock.setInstant(Instant.parse("2026-12-12T15:00:00Z"));
        mockMvc.perform(post("/api/barbershop/services").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Sobrancelha\",\"durationMinutes\":15,\"priceMinor\":2000}"))
                .andExpect(status().isCreated());

        // 6º dia de atraso: blocked -> escritas bloqueadas com SUBSCRIPTION_BLOCKED
        testClock.setInstant(Instant.parse("2026-12-16T15:00:00Z"));
        assertCatalogWritesBlocked(owner, serviceId, barberId, "SUBSCRIPTION_BLOCKED");
    }

    @Test
    void publicBarbershopEndpointReturnsActiveSafeDataHandlesAvailabilityAndMasksPrivateFields() throws Exception {
        AccountPrincipal owner = createOwner("publico@barbearia.test", "Dono Público", "52998224725");
        AccountPrincipal platformOwner = createPlatformOwner("admin-publico@platform.test");
        UUID barbershopId = performPaidCheckoutAndCreateBarbershop(owner, "barbearia-vitrine");

        // Slug inexistente -> 404
        mockMvc.perform(get("/api/public/barbershops/nao-existe"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BARBERSHOP_NOT_FOUND"));

        // Métodos não-GET na rota pública são recusados
        mockMvc.perform(post("/api/public/barbershops/barbearia-vitrine").with(csrf()))
                .andExpect(status().isUnauthorized());

        // Atualiza vitrine pública
        mockMvc.perform(put("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name":"Vitrine Barber Club",
                                  "city":"Curitiba",
                                  "state":"PR",
                                  "phone":"(41) 99999-1234",
                                  "slug":"barbearia-vitrine",
                                  "description":"Tradição e pontualidade.",
                                  "addressLine":"Av. Batel, 100",
                                  "neighborhood":"Batel",
                                  "instagramHandle":"@vitrine.barber",
                                  "accentColor":"amber"
                                }
                                """))
                .andExpect(status().isOk());

        UUID activeServiceId = createService(owner, "Corte Degradê", 45, 6000, true);
        UUID inactiveServiceId = createService(owner, "Serviço Oculto", 30, 3000, false);

        // Barbeiro ativo vinculado a um serviço ativo e um serviço inativo
        mockMvc.perform(post("/api/barbershop/barbers").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name":"Gabriel Ramos",
                                  "roleTitle":"Barbeiro",
                                  "bio":"Cortes modernos.",
                                  "phone":"41988887777",
                                  "active":true,
                                  "allServices":false,
                                  "serviceIds":["%s","%s"],
                                  "usesBarbershopHours":true
                                }
                                """.formatted(activeServiceId, inactiveServiceId)))
                .andExpect(status().isCreated());

        // Barbeiro inativo não deve aparecer
        mockMvc.perform(post("/api/barbershop/barbers").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Barbeiro Inativo","phone":"41911112222","active":false}
                                """))
                .andExpect(status().isCreated());

        // Antes de salvar expediente: hoursConfigured=false e businessHours=[]
        mockMvc.perform(get("/api/public/barbershops/Barbearia-Vitrine"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Vitrine Barber Club"))
                .andExpect(jsonPath("$.slug").value("barbearia-vitrine"))
                .andExpect(jsonPath("$.description").value("Tradição e pontualidade."))
                .andExpect(jsonPath("$.addressLine").value("Av. Batel, 100"))
                .andExpect(jsonPath("$.neighborhood").value("Batel"))
                .andExpect(jsonPath("$.city").value("Curitiba"))
                .andExpect(jsonPath("$.state").value("PR"))
                .andExpect(jsonPath("$.phone").value("(41) 99999-1234"))
                .andExpect(jsonPath("$.instagramHandle").value("vitrine.barber"))
                .andExpect(jsonPath("$.accentColor").value("amber"))
                .andExpect(jsonPath("$.hoursConfigured").value(false))
                .andExpect(jsonPath("$.businessHours").isEmpty())
                .andExpect(jsonPath("$.services.length()").value(1))
                .andExpect(jsonPath("$.services[0].id").value(activeServiceId.toString()))
                .andExpect(jsonPath("$.services[0].active").doesNotExist())
                .andExpect(jsonPath("$.barbers.length()").value(1))
                .andExpect(jsonPath("$.barbers[0].name").value("Gabriel Ramos"))
                .andExpect(jsonPath("$.barbers[0].phone").doesNotExist())
                .andExpect(jsonPath("$.barbers[0].serviceIds.length()").value(1))
                .andExpect(jsonPath("$.barbers[0].serviceIds[0]").value(activeServiceId.toString()));

        // Salva expediente -> página pública exibe hoursConfigured=true e os 7 dias
        mockMvc.perform(put("/api/barbershop/hours").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"days\":" + validWeekJson("09:00", "19:00", "12:00", "13:00") + "}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/public/barbershops/barbearia-vitrine"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hoursConfigured").value(true))
                .andExpect(jsonPath("$.businessHours.length()").value(7))
                .andExpect(jsonPath("$.businessHours[0].openTime").value("09:00"))
                .andExpect(jsonPath("$.businessHours[0].breakStartTime").value("12:00"));

        // Suspensão -> 503 neutro (sem citar suspensão ou pagamento)
        mockMvc.perform(post("/api/platform/barbershops/{id}/suspend", barbershopId)
                        .with(csrf())
                        .with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Suspensão temporária de teste\"}"))
                .andExpect(status().isOk());

        MvcResult suspendedPublic = mockMvc.perform(get("/api/public/barbershops/barbearia-vitrine"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("BARBERSHOP_UNAVAILABLE"))
                .andExpect(jsonPath("$.detail").value("Esta página está temporariamente indisponível."))
                .andReturn();
        assertThat(suspendedPublic.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .doesNotContainIgnoringCase("suspen")
                .doesNotContainIgnoringCase("pagament");

        // Reativa para testar carência vs bloqueio financeiro
        mockMvc.perform(post("/api/platform/barbershops/{id}/reactivate", barbershopId)
                        .with(csrf())
                        .with(user(platformOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Reativação para teste público\"}"))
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
                                {"id":"evt_pub_overdue","event":"PAYMENT_CREATED","payment":{"id":"pay_pub_1","subscription":"%s","value":100.00,"dueDate":"2026-12-10"}}
                                """.formatted(asaasSubId)))
                .andExpect(status().isOk());

        // Durante grace_period -> 200 OK
        testClock.setInstant(Instant.parse("2026-12-14T15:00:00Z"));
        mockMvc.perform(get("/api/public/barbershops/barbearia-vitrine"))
                .andExpect(status().isOk());

        // Após carência (blocked) -> 503 neutro
        testClock.setInstant(Instant.parse("2026-12-16T15:00:00Z"));
        MvcResult blockedPublic = mockMvc.perform(get("/api/public/barbershops/barbearia-vitrine"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("BARBERSHOP_UNAVAILABLE"))
                .andExpect(jsonPath("$.detail").value("Esta página está temporariamente indisponível."))
                .andReturn();
        assertThat(blockedPublic.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .doesNotContainIgnoringCase("assinatura")
                .doesNotContainIgnoringCase("inadimpl");
    }

    @Test
    void publicEndpointHandlesUnownedBarbershopCancelledPeriodsAndBarberCustomHours() throws Exception {
        // Barbearia sem owner_user_id: disponível apenas se houver assinatura ativa para barbershop_id
        UUID unownedShopId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO barbershops (id, name, city, state, phone, slug, status)
                VALUES (?, 'Barbearia Legada', 'Belo Horizonte', 'MG', '31999990000', 'barbearia-legada', 'active')
                """, unownedShopId);

        mockMvc.perform(get("/api/public/barbershops/barbearia-legada"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("BARBERSHOP_UNAVAILABLE"));

        jdbcTemplate.update("""
                INSERT INTO subscriptions (id, barbershop_id, plan_name, status, amount_minor, next_due_date)
                VALUES (?, ?, 'Plano Legado', 'active', 10000, '2026-12-10')
                """, UUID.randomUUID(), unownedShopId);

        mockMvc.perform(get("/api/public/barbershops/barbearia-legada"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Barbearia Legada"))
                .andExpect(jsonPath("$.accentColor").value("cobalt"))
                .andExpect(jsonPath("$.hoursConfigured").value(false))
                .andExpect(jsonPath("$.businessHours").isEmpty());

        // Barbearia com dono: assinatura cancelada mantém página pública durante período pago e bloqueia após expirar
        AccountPrincipal owner = createOwner("cancel-pub@barbearia.test", "Dono Cancel Pub", "52998224725");
        performPaidCheckoutAndCreateBarbershop(owner, "barbearia-cancel-pub");

        mockMvc.perform(post("/api/barbershop/barbers").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name":"Pedro Especial",
                                  "usesBarbershopHours":false,
                                  "businessHours":%s
                                }
                                """.formatted(validWeekJson("10:00", "16:00", null, null))))
                .andExpect(status().isCreated());

        testClock.setInstant(Instant.parse("2026-11-15T15:00:00Z"));
        mockMvc.perform(post("/api/billing/subscription/cancel").with(csrf()).with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessState").value("cancelled_active"));

        // Dentro do período pago (2026-12-10): 200 OK com horário próprio do barbeiro
        testClock.setInstant(Instant.parse("2026-12-10T15:00:00Z"));
        mockMvc.perform(get("/api/public/barbershops/barbearia-cancel-pub"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.barbers[0].usesBarbershopHours").value(false))
                .andExpect(jsonPath("$.barbers[0].businessHours.length()").value(7))
                .andExpect(jsonPath("$.barbers[0].businessHours[0].openTime").value("10:00"))
                .andExpect(jsonPath("$.barbers[0].businessHours[0].closeTime").value("16:00"));

        // Após período pago (2026-12-11): 503 BARBERSHOP_UNAVAILABLE
        testClock.setInstant(Instant.parse("2026-12-11T15:00:00Z"));
        mockMvc.perform(get("/api/public/barbershops/barbearia-cancel-pub"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("BARBERSHOP_UNAVAILABLE"));
    }

    private void assertCatalogWritesBlocked(
            AccountPrincipal owner,
            UUID serviceId,
            UUID barberId,
            String expectedCode
    ) throws Exception {
        mockMvc.perform(post("/api/barbershop/services").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Novo\",\"durationMinutes\":30,\"priceMinor\":5000}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(expectedCode));

        mockMvc.perform(put("/api/barbershop/services/{id}", serviceId).with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Editado\",\"durationMinutes\":30,\"priceMinor\":5000}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(expectedCode));

        mockMvc.perform(delete("/api/barbershop/services/{id}", serviceId).with(csrf()).with(user(owner)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(expectedCode));

        mockMvc.perform(post("/api/barbershop/barbers").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Novo Barbeiro\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(expectedCode));

        mockMvc.perform(put("/api/barbershop/barbers/{id}", barberId).with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Editado Barbeiro\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(expectedCode));

        mockMvc.perform(delete("/api/barbershop/barbers/{id}", barberId).with(csrf()).with(user(owner)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(expectedCode));

        mockMvc.perform(put("/api/barbershop/hours").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"days\":" + validWeekJson("09:00", "18:00", null, null) + "}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(expectedCode));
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

    private UUID createBarber(AccountPrincipal owner, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/barbershop/barbers").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s"}
                                """.formatted(name)))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(jsonString(result, "id"));
    }

    private UUID performPaidCheckoutAndCreateBarbershop(AccountPrincipal owner, String slug) throws Exception {
        performPaidCheckoutOnly(owner, "evt_setup_" + slug);
        MvcResult created = mockMvc.perform(post("/api/barbershop").with(csrf()).with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Barbearia %s","city":"São Paulo","state":"SP","phone":"(11) 99999-1111","slug":"%s"}
                                """.formatted(slug, slug)))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(jsonString(created, "id"));
    }

    private void performPaidCheckoutOnly(AccountPrincipal owner, String eventId) throws Exception {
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
