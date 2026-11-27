package com.barberplatform.billing;

import com.barberplatform.shared.api.ApiException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Component
public class AsaasHttpClient implements AsaasClient {

    private final AsaasProperties asaasProperties;
    private final RestClient.Builder restClientBuilder;

    @Autowired
    public AsaasHttpClient(AsaasProperties asaasProperties) {
        this(asaasProperties, RestClient.builder());
    }

    public AsaasHttpClient(AsaasProperties asaasProperties, RestClient.Builder restClientBuilder) {
        this.asaasProperties = asaasProperties;
        this.restClientBuilder = restClientBuilder;
    }

    @Override
    public String createCustomer(CreateCustomerCommand command) {
        RestClient client = configuredClient();
        try {
            AsaasIdResponse response = client.post()
                    .uri("/customers")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "name", command.name(),
                            "email", command.email(),
                            "cpfCnpj", command.documentNumber()
                    ))
                    .retrieve()
                    .body(AsaasIdResponse.class);
            if (response == null || response.id() == null || response.id().isBlank()) {
                throw gatewayError();
            }
            return response.id().trim();
        } catch (RestClientException exception) {
            throw gatewayError(exception);
        }
    }

    @Override
    public CreatedSubscription createMonthlySubscription(CreateSubscriptionCommand command) {
        if (command.amountMinor() <= 0) {
            throw new IllegalArgumentException("Subscription amountMinor must be positive");
        }
        RestClient client = configuredClient();
        BigDecimal value = BigDecimal.valueOf(command.amountMinor(), 2);
        try {
            AsaasSubscriptionResponse subscriptionResponse = client.post()
                    .uri("/subscriptions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "customer", command.asaasCustomerId(),
                            "billingType", command.billingMethod().name(),
                            "value", value,
                            "nextDueDate", command.nextDueDate().toString(),
                            "cycle", "MONTHLY",
                            "description", command.planName(),
                            "externalReference", command.localSubscriptionId().toString()
                    ))
                    .retrieve()
                    .body(AsaasSubscriptionResponse.class);

            if (subscriptionResponse == null || subscriptionResponse.id() == null
                    || subscriptionResponse.id().isBlank()) {
                throw gatewayError();
            }

            AsaasPaymentsResponse paymentsResponse = client.get()
                    .uri("/subscriptions/{id}/payments", subscriptionResponse.id().trim())
                    .retrieve()
                    .body(AsaasPaymentsResponse.class);

            if (paymentsResponse == null || paymentsResponse.data() == null || paymentsResponse.data().isEmpty()) {
                throw gatewayError();
            }

            AsaasPaymentItem initialPayment = paymentsResponse.data().getFirst();
            if (initialPayment.id() == null || initialPayment.id().isBlank()
                    || initialPayment.invoiceUrl() == null || initialPayment.invoiceUrl().isBlank()) {
                throw gatewayError();
            }

            LocalDate dueDate = initialPayment.dueDate() != null && !initialPayment.dueDate().isBlank()
                    ? LocalDate.parse(initialPayment.dueDate().trim())
                    : command.nextDueDate();

            String paymentStatus = initialPayment.status() != null && !initialPayment.status().isBlank()
                    ? initialPayment.status().trim()
                    : "PENDING";

            return new CreatedSubscription(
                    subscriptionResponse.id().trim(),
                    initialPayment.id().trim(),
                    initialPayment.invoiceUrl().trim(),
                    dueDate,
                    paymentStatus
            );
        } catch (RestClientException exception) {
            throw gatewayError(exception);
        }
    }

    @Override
    public void cancelSubscription(String asaasSubscriptionId) {
        if (asaasSubscriptionId == null || asaasSubscriptionId.isBlank()) {
            throw new IllegalArgumentException("asaasSubscriptionId is required");
        }
        RestClient client = configuredClient();
        try {
            client.delete()
                    .uri("/subscriptions/{id}", asaasSubscriptionId.trim())
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException exception) {
            throw gatewayError(exception);
        }
    }

    private RestClient configuredClient() {
        asaasProperties.validateClientConfiguration();
        String baseUrl = asaasProperties.getBaseUrl().trim();
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        return restClientBuilder
                .clone()
                .baseUrl(baseUrl)
                .defaultHeader("access_token", asaasProperties.getApiKey().trim())
                .defaultHeader("Accept", MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    private static ApiException gatewayError() {
        return new ApiException(
                HttpStatus.BAD_GATEWAY,
                "ASAAS_GATEWAY_ERROR",
                "Não foi possível gerar a cobrança no provedor de pagamento."
        );
    }

    private static ApiException gatewayError(RestClientException exception) {
        return new ApiException(
                HttpStatus.BAD_GATEWAY,
                "ASAAS_GATEWAY_ERROR",
                "Não foi possível comunicar com o provedor de pagamento."
        );
    }

    record AsaasIdResponse(String id) {
    }

    record AsaasSubscriptionResponse(String id, String status, String nextDueDate) {
    }

    record AsaasPaymentsResponse(List<AsaasPaymentItem> data) {
    }

    record AsaasPaymentItem(String id, String status, String dueDate, String invoiceUrl) {
    }
}
