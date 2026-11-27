package com.barberplatform.billing;

import com.barberplatform.billing.api.AsaasWebhookPayload;
import com.barberplatform.shared.api.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

@RestController
@RequestMapping("/api/webhooks")
public class AsaasWebhookController {

    private final AsaasProperties asaasProperties;
    private final BillingService billingService;
    private final ObjectMapper objectMapper;

    public AsaasWebhookController(
            AsaasProperties asaasProperties,
            BillingService billingService,
            ObjectMapper objectMapper
    ) {
        this.asaasProperties = asaasProperties;
        this.billingService = billingService;
        this.objectMapper = objectMapper;
    }

    @PostMapping("/asaas")
    public ResponseEntity<Map<String, Object>> receiveAsaasWebhook(
            HttpServletRequest request,
            @RequestBody(required = false) String rawBody
    ) {
        String configuredToken = asaasProperties.getWebhookToken();
        String providedToken = request.getHeader("asaas-access-token");

        if (configuredToken == null || configuredToken.isBlank()
                || providedToken == null || providedToken.isBlank()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        boolean matches = MessageDigest.isEqual(
                configuredToken.getBytes(StandardCharsets.UTF_8),
                providedToken.getBytes(StandardCharsets.UTF_8)
        );
        if (!matches) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        if (rawBody == null || rawBody.isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_WEBHOOK_PAYLOAD",
                    "Corpo do evento de webhook ausente."
            );
        }

        AsaasWebhookPayload payload;
        try {
            payload = objectMapper.readValue(rawBody, AsaasWebhookPayload.class);
        } catch (JacksonException exception) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_WEBHOOK_PAYLOAD",
                    "Não foi possível ler o evento de webhook em JSON."
            );
        }

        billingService.processAsaasWebhook(payload, rawBody);
        return ResponseEntity.ok(Map.of("received", true));
    }
}
