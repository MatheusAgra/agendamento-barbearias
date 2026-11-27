package com.barberplatform.notifications;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Propriedades de disparo de notificações por e-mail, webhook de WhatsApp e URL pública base.
 */
@Component
@ConfigurationProperties(prefix = "app.notifications")
public class NotificationProperties {

    private boolean emailEnabled = false;
    private String fromAddress = "no-reply@barberplatform.local";
    private String whatsappWebhookUrl = "";
    private String whatsappWebhookToken = "";

    @Value("${app.public-base-url:http://127.0.0.1:5173}")
    private String publicBaseUrl = "http://127.0.0.1:5173";

    public boolean isEmailEnabled() {
        return emailEnabled;
    }

    public void setEmailEnabled(boolean emailEnabled) {
        this.emailEnabled = emailEnabled;
    }

    public String getFromAddress() {
        return fromAddress;
    }

    public void setFromAddress(String fromAddress) {
        this.fromAddress = fromAddress;
    }

    public String getWhatsappWebhookUrl() {
        return whatsappWebhookUrl;
    }

    public void setWhatsappWebhookUrl(String whatsappWebhookUrl) {
        this.whatsappWebhookUrl = whatsappWebhookUrl;
    }

    public String getWhatsappWebhookToken() {
        return whatsappWebhookToken;
    }

    public void setWhatsappWebhookToken(String whatsappWebhookToken) {
        this.whatsappWebhookToken = whatsappWebhookToken;
    }

    public String getPublicBaseUrl() {
        return publicBaseUrl;
    }

    public void setPublicBaseUrl(String publicBaseUrl) {
        this.publicBaseUrl = publicBaseUrl;
    }

    public String normalizedPublicBaseUrl() {
        if (publicBaseUrl == null || publicBaseUrl.isBlank()) {
            return "http://127.0.0.1:5173";
        }
        String trimmed = publicBaseUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed.isEmpty() ? "http://127.0.0.1:5173" : trimmed;
    }
}
