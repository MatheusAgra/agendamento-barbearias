package com.barberplatform;

import com.barberplatform.billing.AsaasClient;
import com.barberplatform.billing.AsaasHttpClient;
import com.barberplatform.billing.AsaasProperties;
import com.barberplatform.billing.BillingMethod;
import com.barberplatform.billing.BillingProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AsaasHttpClientTest {

    @Test
    void rejectsInvalidBillingAndAsaasConfiguration() {
        BillingProperties blankName = new BillingProperties();
        blankName.setPlanName("  ");
        blankName.setPlanAmountMinor(5000);
        assertThrows(IllegalStateException.class, blankName::requireConfiguredPlan);

        BillingProperties nonPositiveAmount = new BillingProperties();
        nonPositiveAmount.setPlanName("Plano Único");
        nonPositiveAmount.setPlanAmountMinor(0);
        assertThrows(IllegalStateException.class, nonPositiveAmount::requireConfiguredPlan);

        AsaasProperties invalidBaseUrl = new AsaasProperties();
        invalidBaseUrl.setBaseUrl("ftp://asaas.invalid");
        invalidBaseUrl.setApiKey("secret-key");
        assertThrows(IllegalStateException.class, invalidBaseUrl::validateClientConfiguration);

        AsaasProperties missingApiKey = new AsaasProperties();
        missingApiKey.setBaseUrl("https://api-sandbox.asaas.com/v3");
        missingApiKey.setApiKey(" ");
        assertThrows(IllegalStateException.class, missingApiKey::validateClientConfiguration);
    }

    @Test
    void sendsExpectedCustomerSubscriptionAndCancelPayloadsToAsaas() {
        AsaasProperties properties = new AsaasProperties();
        properties.setBaseUrl("https://asaas.invalid/v3");
        properties.setApiKey("asaas-test-secret");

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        AsaasHttpClient client = new AsaasHttpClient(properties, builder);

        server.expect(requestTo("https://asaas.invalid/v3/customers"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("access_token", "asaas-test-secret"))
                .andExpect(jsonPath("$.name").value("Maria Barbeira"))
                .andExpect(jsonPath("$.email").value("maria@barbearia.test"))
                .andExpect(jsonPath("$.cpfCnpj").value("52998224725"))
                .andRespond(withSuccess("{\"id\":\"cus_001\"}", MediaType.APPLICATION_JSON));

        String customerId = client.createCustomer(
                new AsaasClient.CreateCustomerCommand("Maria Barbeira", "maria@barbearia.test", "52998224725")
        );
        assertThat(customerId).isEqualTo("cus_001");
        server.verify();
        server.reset();

        UUID localSubId = UUID.randomUUID();
        server.expect(requestTo("https://asaas.invalid/v3/subscriptions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("access_token", "asaas-test-secret"))
                .andExpect(jsonPath("$.customer").value("cus_001"))
                .andExpect(jsonPath("$.billingType").value("PIX"))
                .andExpect(jsonPath("$.cycle").value("MONTHLY"))
                .andExpect(jsonPath("$.value").value(123.45))
                .andExpect(jsonPath("$.nextDueDate").value("2026-11-19"))
                .andExpect(jsonPath("$.description").value("Plano Teste"))
                .andExpect(jsonPath("$.externalReference").value(localSubId.toString()))
                .andRespond(withSuccess("{\"id\":\"sub_001\",\"status\":\"ACTIVE\"}", MediaType.APPLICATION_JSON));

        server.expect(requestTo("https://asaas.invalid/v3/subscriptions/sub_001/payments"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("access_token", "asaas-test-secret"))
                .andRespond(withSuccess("""
                        {"data":[{"id":"pay_001","status":"PENDING","dueDate":"2026-11-19","invoiceUrl":"https://asaas.invalid/i/pay_001"}]}
                        """, MediaType.APPLICATION_JSON));

        AsaasClient.CreatedSubscription createdPix = client.createMonthlySubscription(
                new AsaasClient.CreateSubscriptionCommand(
                        "cus_001",
                        BillingMethod.PIX,
                        12_345,
                        LocalDate.of(2026, 11, 19),
                        "Plano Teste",
                        localSubId
                )
        );
        assertThat(createdPix.asaasSubscriptionId()).isEqualTo("sub_001");
        assertThat(createdPix.initialPaymentId()).isEqualTo("pay_001");
        assertThat(createdPix.checkoutUrl()).isEqualTo("https://asaas.invalid/i/pay_001");
        server.verify();
        server.reset();

        UUID cardSubId = UUID.randomUUID();
        server.expect(requestTo("https://asaas.invalid/v3/subscriptions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.billingType").value("CREDIT_CARD"))
                .andExpect(jsonPath("$.cycle").value("MONTHLY"))
                .andRespond(withSuccess("{\"id\":\"sub_002\",\"status\":\"ACTIVE\"}", MediaType.APPLICATION_JSON));

        server.expect(requestTo("https://asaas.invalid/v3/subscriptions/sub_002/payments"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"data":[{"id":"pay_002","status":"PENDING","dueDate":"2026-11-19","invoiceUrl":"https://asaas.invalid/i/pay_002"}]}
                        """, MediaType.APPLICATION_JSON));

        AsaasClient.CreatedSubscription createdCard = client.createMonthlySubscription(
                new AsaasClient.CreateSubscriptionCommand(
                        "cus_001",
                        BillingMethod.CREDIT_CARD,
                        12_345,
                        LocalDate.of(2026, 11, 19),
                        "Plano Teste",
                        cardSubId
                )
        );
        assertThat(createdCard.asaasSubscriptionId()).isEqualTo("sub_002");
        server.verify();
        server.reset();

        server.expect(requestTo("https://asaas.invalid/v3/subscriptions/sub_001"))
                .andExpect(method(HttpMethod.DELETE))
                .andExpect(header("access_token", "asaas-test-secret"))
                .andExpect(content().string(""))
                .andRespond(withSuccess("{\"deleted\":true}", MediaType.APPLICATION_JSON));

        client.cancelSubscription("sub_001");
        server.verify();
    }
}
