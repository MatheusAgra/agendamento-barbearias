package com.barberplatform.billing;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.net.URI;

@Component
@ConfigurationProperties(prefix = "app.asaas")
public class AsaasProperties {

    private String baseUrl = "";
    private String apiKey = "";
    private String webhookToken = "";

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getWebhookToken() {
        return webhookToken;
    }

    public void setWebhookToken(String webhookToken) {
        this.webhookToken = webhookToken;
    }

    public void validateClientConfiguration() {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalStateException("app.asaas.base-url must be configured");
        }
        URI uri;
        try {
            uri = URI.create(baseUrl.trim());
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("app.asaas.base-url must be a valid HTTP or HTTPS URI", exception);
        }
        String scheme = uri.getScheme();
        if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))
                || uri.getHost() == null || uri.getHost().isBlank()) {
            throw new IllegalStateException("app.asaas.base-url must be a valid HTTP or HTTPS URI with host");
        }
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("app.asaas.api-key must be configured");
        }
    }
}
