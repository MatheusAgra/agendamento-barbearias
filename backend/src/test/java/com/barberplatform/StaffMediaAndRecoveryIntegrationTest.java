package com.barberplatform;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StaffMediaAndRecoveryIntegrationTest {

    private static final String INITIAL_PASSWORD = "SenhaInicial123";
    private static final String NEW_PASSWORD = "OutraSenha123";
    private static final String MANAGER_EMAIL = "gerente@barbearia.test";
    private static final String BARBER_EMAIL = "barbeiro@barbearia.test";
    private static final String STAFF_PATH = "/api/barbershop/staff";
    private static final String LOGO_PATH = "/api/barbershop/logo";
    private static final String FORGOT_PASSWORD_PATH = "/api/auth/forgot-password";
    private static final String UNIFORM_RESPONSE =
            "Se houver uma conta ativa com este e-mail, enviaremos as instruções para redefinir sua senha.";
    private static final Pattern LINK_TOKEN = Pattern.compile("/set-password\\?token=([A-Za-z0-9_-]+)");
    private static final String PROFILE = """
            {"name":"Barbearia Central","city":"São Paulo","state":"SP",
             "phone":"11988880000","slug":"barbearia-central"}
            """;
    private static final String SERVICE = """
            {"name":"Corte","durationMinutes":30,"priceMinor":5000}
            """;
    private static final String HOURS = """
            {"days":[
             {"dayOfWeek":1,"isOpen":true,"openTime":"09:00","closeTime":"18:00"},
             {"dayOfWeek":2,"isOpen":false},{"dayOfWeek":3,"isOpen":false},
             {"dayOfWeek":4,"isOpen":false},{"dayOfWeek":5,"isOpen":false},
             {"dayOfWeek":6,"isOpen":false},{"dayOfWeek":7,"isOpen":false}
            ]}
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void resetDatabase() {
        assertThat(jdbcTemplate.queryForObject("SELECT current_schema()", String.class)).isEqualTo("backend_test");
        jdbcTemplate.execute("""
                TRUNCATE TABLE notification_deliveries, barber_time_blocks, appointments, barbershop_memberships,
                    barber_business_hours, barber_services, barbershop_barbers, barbershop_business_hours,
                    barbershop_services, media_assets, account_action_tokens, platform_audit_logs, platform_settings,
                    billing_webhook_events, invoices, subscriptions, barbershops, monthly_platform_snapshots,
                    daily_platform_snapshots, users
                """);
    }

    @Test
    void invitesActivateManagerAndBarberAccountsWithDifferentPermissions() throws Exception {
        Shop shop = createShop("central");
        String manager = createManager(shop.owner());
        consume(tokenFrom(JsonPath.read(manager, "$.actionLink.path")), NEW_PASSWORD);
        MockHttpSession managerSession = login(MANAGER_EMAIL, NEW_PASSWORD);

        String barber = responseBody(json(post(STAFF_PATH + "/barbers/{barberId}/account", shop.barberId())
                        .session(shop.owner()), """
                        {"email":"barbeiro@barbearia.test"}
                        """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.member.role").value("BARBERSHOP_BARBER"))
                .andExpect(jsonPath("$.member.status").value("PENDING_INVITE"))
                .andExpect(jsonPath("$.member.barberId").value(shop.barberId().toString())));
        consume(tokenFrom(JsonPath.read(barber, "$.actionLink.path")), NEW_PASSWORD);
        MockHttpSession barberSession = login(BARBER_EMAIL, NEW_PASSWORD);

        json(post(STAFF_PATH + "/barbers/{barberId}/account", shop.barberId()).session(shop.owner()), """
                {"email":"outra-conta@barbearia.test"}
                """)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BARBER_ACCOUNT_ALREADY_EXISTS"));
        mockMvc.perform(get("/api/session").session(barberSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.barberId").value(shop.barberId().toString()));
        mockMvc.perform(get(STAFF_PATH).session(shop.owner()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[*].status", contains("ACTIVE", "ACTIVE")));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM notification_deliveries WHERE event_type = 'STAFF_INVITE' AND barbershop_id = ?
                """, Integer.class, shop.id())).isEqualTo(2);

        json(put("/api/barbershop").session(managerSession), PROFILE).andExpect(status().isOk());
        String service = responseBody(json(post("/api/barbershop/services").session(managerSession), SERVICE)
                .andExpect(status().isCreated()));
        String serviceId = JsonPath.read(service, "$.id");
        json(put("/api/barbershop/services/{id}", serviceId).session(managerSession), SERVICE)
                .andExpect(status().isOk());
        json(put("/api/barbershop/barbers/{id}", shop.barberId()).session(managerSession), """
                {"name":"Barbeiro Principal"}
                """).andExpect(status().isOk());
        json(put("/api/barbershop/hours").session(managerSession), HOURS).andExpect(status().isOk());
        mockMvc.perform(get(STAFF_PATH).session(managerSession)).andExpect(status().isForbidden());
        json(post("/api/billing/checkout").session(managerSession), "{}").andExpect(status().isForbidden());

        mockMvc.perform(get("/api/barbershop").session(barberSession)).andExpect(status().isOk());
        mockMvc.perform(get("/api/barbershop/services").session(barberSession)).andExpect(status().isOk());
        json(put("/api/barbershop/services/{id}", serviceId).session(barberSession), SERVICE)
                .andExpect(status().isForbidden());
        json(put("/api/barbershop/barbers/{id}", shop.barberId()).session(barberSession), """
                {"name":"Barbeiro Principal"}
                """).andExpect(status().isForbidden());
        json(put("/api/barbershop/hours").session(barberSession), HOURS).andExpect(status().isForbidden());
        json(put("/api/barbershop").session(barberSession), PROFILE).andExpect(status().isForbidden());
        mockMvc.perform(get(STAFF_PATH).session(barberSession)).andExpect(status().isForbidden());
    }

    @Test
    void isolatesStaffAndAvatarWritesBetweenBarbershops() throws Exception {
        Shop shopA = createShop("central");
        Shop shopB = createShop("bairro");
        String userId = JsonPath.read(createManager(shopB.owner()), "$.member.userId");

        json(post(STAFF_PATH + "/barbers/{barberId}/account", shopB.barberId()).session(shopA.owner()), """
                {"email":"barbeiro@barbearia.test"}
                """)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BARBER_NOT_FOUND"));
        for (String operation : new String[]{"disable", "enable", "reset-link"}) {
            mockMvc.perform(post(STAFF_PATH + "/{userId}/{operation}", userId, operation)
                            .session(shopA.owner()).with(csrf()))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("STAFF_MEMBER_NOT_FOUND"));
        }
        upload(avatarPath(shopB), shopA.owner(), image("png"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BARBER_NOT_FOUND"));
        mockMvc.perform(get(STAFF_PATH).session(shopA.owner()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void staffLinkRenewalAndDisablingRevokeOldLinksAndSessions() throws Exception {
        Shop shop = createShop("central");
        String manager = createManager(shop.owner());
        String managerId = JsonPath.read(manager, "$.member.userId");
        String firstToken = tokenFrom(JsonPath.read(manager, "$.actionLink.path"));

        json(post(STAFF_PATH + "/managers").session(shop.owner()), """
                {"name":"Outro gerente","email":" GERENTE@BARBEARIA.TEST "}
                """)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));
        String renewedInvite = responseBody(mockMvc.perform(post(STAFF_PATH + "/{id}/reset-link", managerId)
                        .session(shop.owner()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.purpose").value("INVITE")));
        json(post("/api/auth/password-links/consume"), passwordPayload(firstToken, NEW_PASSWORD))
                .andExpect(status().isBadRequest());
        consume(tokenFrom(JsonPath.read(renewedInvite, "$.path")), NEW_PASSWORD);
        MockHttpSession managerSession = login(MANAGER_EMAIL, NEW_PASSWORD);

        mockMvc.perform(post(STAFF_PATH + "/{id}/disable", managerId).session(shop.owner()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISABLED"));
        mockMvc.perform(get("/api/barbershop").session(managerSession)).andExpect(status().isUnauthorized());
        mockMvc.perform(post(STAFF_PATH + "/{id}/enable", managerId).session(shop.owner()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        mockMvc.perform(post(STAFF_PATH + "/{id}/reset-link", managerId).session(shop.owner()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.purpose").value("PASSWORD_RESET"));
    }

    @Test
    void uploadsImagesBySignatureReplacesPreviousAssetsAndDeletesThem() throws Exception {
        Shop shop = createShop("central");
        byte[] png = image("png");
        String pngUrl = uploadAndRead(LOGO_PATH, shop.owner(), "image/png", png);
        String jpegUrl = uploadAndRead(LOGO_PATH, shop.owner(), "image/jpeg", image("jpeg"));
        mockMvc.perform(get(pngUrl)).andExpect(status().isNotFound());

        byte[] webp = Base64.getDecoder().decode("UklGRh4AAABXRUJQVlA4TBEAAAAvAAAAAAdQrVoUtP+BiOh/AAA=");
        String avatarUrl = uploadAndRead(avatarPath(shop), shop.owner(), "image/webp", webp);
        for (byte[] invalid : new byte[][]{
                "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes(StandardCharsets.UTF_8),
                "<html>".getBytes(StandardCharsets.UTF_8),
                new byte[]{1, 2, 3},
                new byte[0],
                Arrays.copyOf(png, 2_097_153)
        }) {
            upload(LOGO_PATH, shop.owner(), invalid)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_IMAGE_FILE"));
        }
        mockMvc.perform(get(jpegUrl)).andExpect(status().isOk());
        for (var asset : Map.of(LOGO_PATH, jpegUrl, avatarPath(shop), avatarUrl).entrySet()) {
            mockMvc.perform(delete(asset.getKey()).session(shop.owner()).with(csrf()))
                    .andExpect(status().isNoContent());
            mockMvc.perform(get(asset.getValue())).andExpect(status().isNotFound());
        }
    }

    @Test
    void forgotPasswordUsesUniformResponseAndRevokesExistingSessionAfterReset() throws Exception {
        Shop shop = createShop("central");
        String firstResponse = forgotPassword("""
                {"email":" DONO-CENTRAL@BARBEARIA.TEST "}
                """);
        String firstToken = latestResetToken();
        String secondResponse = forgotPassword("""
                {"email":"dono-central@barbearia.test"}
                """);
        String secondToken = latestResetToken();
        assertThat(firstResponse).isEqualTo(secondResponse).isEqualTo(forgotPassword("""
                {"email":"ausente@barbearia.test"}
                """));
        createManager(shop.owner());
        assertThat(forgotPassword("""
                {"email":"gerente@barbearia.test"}
                """)).isEqualTo(firstResponse);
        assertThat(firstResponse).doesNotContain(firstToken, secondToken);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM account_action_tokens WHERE purpose = 'PASSWORD_RESET' AND used_at IS NULL
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM notification_deliveries
                WHERE event_type = 'PASSWORD_RESET' AND recipient_address = 'dono-central@barbearia.test'
                """, Integer.class)).isEqualTo(2);
        json(post(FORGOT_PASSWORD_PATH), """
                {"email":"invalido"}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_EMAIL"));
        json(post(FORGOT_PASSWORD_PATH), """
                {"email":" "}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_EMAIL"));
        json(post("/api/auth/password-links/consume"), passwordPayload(firstToken, NEW_PASSWORD))
                .andExpect(status().isBadRequest());
        consume(secondToken, NEW_PASSWORD);
        mockMvc.perform(get("/api/barbershop").session(shop.owner())).andExpect(status().isUnauthorized());
        mockMvc.perform(loginRequest("dono-central@barbearia.test", INITIAL_PASSWORD))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/barbershop").session(login("dono-central@barbearia.test", NEW_PASSWORD)))
                .andExpect(status().isOk());
    }

    private Shop createShop(String slug) throws Exception {
        UUID ownerId = UUID.randomUUID();
        UUID shopId = UUID.randomUUID();
        UUID barberId = UUID.randomUUID();
        String email = "dono-" + slug + "@barbearia.test";
        jdbcTemplate.update("""
                INSERT INTO users (id, email, display_name, password_hash, role)
                VALUES (?, ?, 'Dono', ?, 'BARBERSHOP_OWNER')
                """, ownerId, email, passwordEncoder.encode(INITIAL_PASSWORD));
        jdbcTemplate.update("""
                INSERT INTO barbershops (id, name, city, state, status, slug, owner_user_id, phone)
                VALUES (?, 'Barbearia', 'São Paulo', 'SP', 'active', ?, ?, '11988880000')
                """, shopId, slug, ownerId);
        jdbcTemplate.update("""
                INSERT INTO subscriptions (id, barbershop_id, owner_user_id, status, amount_minor)
                VALUES (?, ?, ?, 'active', 10000)
                """, UUID.randomUUID(), shopId, ownerId);
        jdbcTemplate.update("""
                INSERT INTO barbershop_barbers (id, barbershop_id, name) VALUES (?, ?, 'Barbeiro')
                """, barberId, shopId);
        return new Shop(shopId, barberId, login(email, INITIAL_PASSWORD));
    }

    private String createManager(MockHttpSession owner) throws Exception {
        return responseBody(json(post(STAFF_PATH + "/managers").session(owner), """
                {"name":"Nome Gerente","email":"gerente@barbearia.test"}
                """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.member.role").value("BARBERSHOP_MANAGER"))
                .andExpect(jsonPath("$.member.enabled").value(false))
                .andExpect(jsonPath("$.member.status").value("PENDING_INVITE"))
                .andExpect(jsonPath("$.actionLink.purpose").value("INVITE")));
    }

    private MockHttpSession login(String email, String password) throws Exception {
        return (MockHttpSession) mockMvc.perform(loginRequest(email, password))
                .andExpect(status().isNoContent())
                .andReturn().getRequest().getSession(false);
    }

    private static MockHttpServletRequestBuilder loginRequest(String email, String password) {
        return post("/api/session/login").with(csrf())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("email", email)
                .param("password", password);
    }

    private void consume(String token, String password) throws Exception {
        json(post("/api/auth/password-links/consume"), passwordPayload(token, password)).andExpect(status().isOk());
    }

    private static String passwordPayload(String token, String password) {
        return """
                {"token":"%s","password":"%s"}
                """.formatted(token, password);
    }

    private String forgotPassword(String body) throws Exception {
        return responseBody(json(post(FORGOT_PASSWORD_PATH), body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(UNIFORM_RESPONSE)));
    }

    private String latestResetToken() {
        return tokenFrom(jdbcTemplate.queryForObject("""
                SELECT body FROM notification_deliveries
                WHERE event_type = 'PASSWORD_RESET' ORDER BY created_at DESC LIMIT 1
                """, String.class));
    }

    private static String tokenFrom(String link) {
        var matcher = LINK_TOKEN.matcher(link);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private String uploadAndRead(String path, MockHttpSession session, String type, byte[] data) throws Exception {
        String body = responseBody(upload(path, session, data)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contentType").value(type))
                .andExpect(jsonPath("$.sizeBytes").value(data.length)));
        String url = JsonPath.read(body, "$.url");

        mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(content().contentType(type))
                .andExpect(content().bytes(data))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Cache-Control", containsString("max-age=86400")))
                .andExpect(header().string("Cache-Control", containsString("public")));
        return url;
    }

    private ResultActions upload(String path, MockHttpSession session, byte[] data) throws Exception {
        return mockMvc.perform(multipart(path)
                .file(new MockMultipartFile("file", "imagem.bin", MediaType.APPLICATION_OCTET_STREAM_VALUE, data))
                .session(session).with(csrf()));
    }

    private static byte[] image(String format) throws Exception {
        var output = new ByteArrayOutputStream();
        assertThat(ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), format, output)).isTrue();
        return output.toByteArray();
    }

    private static String avatarPath(Shop shop) {
        return "/api/barbershop/barbers/" + shop.barberId() + "/avatar";
    }

    private ResultActions json(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mockMvc.perform(request.with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String responseBody(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private record Shop(UUID id, UUID barberId, MockHttpSession owner) {
    }
}
