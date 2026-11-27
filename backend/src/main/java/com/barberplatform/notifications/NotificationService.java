package com.barberplatform.notifications;

import com.barberplatform.barbershops.BarbershopAccess;
import com.barberplatform.barbershops.BarbershopAccessResolver;
import com.barberplatform.identity.AccountPrincipal;
import com.barberplatform.notifications.api.NotificationDeliveryResponse;
import com.barberplatform.notifications.api.NotificationListResponse;
import com.barberplatform.shared.notifications.NotificationDispatchPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Serviço responsável por enviar (quando configurado) ou registrar em log notificações
 * de e-mail e WhatsApp sem interromper o fluxo principal de agendamento em caso de falha externa.
 */
@Service
public class NotificationService implements NotificationDispatchPort {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private static final String CHANNEL_EMAIL = "EMAIL";
    private static final String CHANNEL_WHATSAPP = "WHATSAPP";
    private static final String EVENT_BOOKING_REMINDER = "BOOKING_REMINDER";
    private static final String STATUS_SENT = "SENT";
    private static final String STATUS_LOGGED = "LOGGED";
    private static final String STATUS_FAILED = "FAILED";
    private static final int DEFAULT_LIST_LIMIT = 50;
    private static final int MAX_LIST_LIMIT = 200;

    private final NotificationProperties properties;
    private final NotificationRepository repository;
    private final BarbershopAccessResolver accessResolver;
    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final ObjectProvider<RestClient.Builder> restClientBuilderProvider;
    private final TransactionTemplate reminderRequiresNewTransaction;
    private final Clock businessClock;
    private final String mailHost;

    public NotificationService(
            NotificationProperties properties,
            NotificationRepository repository,
            BarbershopAccessResolver accessResolver,
            ObjectProvider<JavaMailSender> mailSenderProvider,
            ObjectProvider<RestClient.Builder> restClientBuilderProvider,
            ObjectProvider<PlatformTransactionManager> transactionManagerProvider,
            Clock businessClock,
            @Value("${spring.mail.host:}") String mailHost
    ) {
        this.properties = properties;
        this.repository = repository;
        this.accessResolver = accessResolver;
        this.mailSenderProvider = mailSenderProvider;
        this.restClientBuilderProvider = restClientBuilderProvider;
        PlatformTransactionManager txManager = transactionManagerProvider.getIfAvailable();
        if (txManager != null) {
            TransactionTemplate template = new TransactionTemplate(txManager);
            template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            this.reminderRequiresNewTransaction = template;
        } else {
            this.reminderRequiresNewTransaction = null;
        }
        this.businessClock = businessClock;
        this.mailHost = mailHost == null ? "" : mailHost.trim();
    }

    @Override
    public void sendEmail(
            UUID barbershopId,
            UUID appointmentId,
            String eventType,
            String recipientName,
            String recipientEmail,
            String subject,
            String body
    ) {
        String safeAddress = truncate(trimToNull(recipientEmail), 320);
        if (safeAddress == null || eventType == null || eventType.isBlank() || body == null) {
            return;
        }

        if (isReminder(eventType, appointmentId)
                && repository.existsReminderDelivery(appointmentId, CHANNEL_EMAIL)) {
            return;
        }

        String safeName = truncate(trimToNull(recipientName), 160);
        String safeSubject = truncate(trimToNull(subject), 200);
        String status = STATUS_LOGGED;
        String errorMessage = null;

        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (properties.isEmailEnabled() && !mailHost.isBlank() && mailSender != null) {
            try {
                SimpleMailMessage message = new SimpleMailMessage();
                String from = trimToNull(properties.getFromAddress());
                if (from != null) {
                    message.setFrom(from);
                }
                message.setTo(safeAddress);
                message.setSubject(safeSubject == null ? "Notificação" : safeSubject);
                message.setText(body);
                mailSender.send(message);
                status = STATUS_SENT;
            } catch (Exception exception) {
                status = STATUS_FAILED;
                errorMessage = truncate(resolveErrorMessage(exception), 400);
                log.warn(
                        "Falha ao enviar e-mail de notificação evento={} barbearia={} motivo={}",
                        eventType,
                        barbershopId,
                        errorMessage
                );
            }
        } else {
            log.info(
                    "Notificação por e-mail registrada [LOGGED] evento={} barbearia={} destino={}",
                    eventType,
                    barbershopId,
                    maskEmail(safeAddress)
            );
        }

        persistDeliverySafely(
                barbershopId,
                appointmentId,
                CHANNEL_EMAIL,
                eventType,
                safeName,
                safeAddress,
                safeSubject,
                body,
                status,
                errorMessage
        );
    }

    @Override
    public void sendWhatsApp(
            UUID barbershopId,
            UUID appointmentId,
            String eventType,
            String recipientName,
            String recipientPhone,
            String body
    ) {
        String safePhone = truncate(trimToNull(recipientPhone), 320);
        if (safePhone == null || eventType == null || eventType.isBlank() || body == null) {
            return;
        }

        if (isReminder(eventType, appointmentId)
                && repository.existsReminderDelivery(appointmentId, CHANNEL_WHATSAPP)) {
            return;
        }

        String safeName = truncate(trimToNull(recipientName), 160);
        String webhookUrl = trimToNull(properties.getWhatsappWebhookUrl());
        String status = STATUS_LOGGED;
        String errorMessage = null;

        if (webhookUrl != null) {
            try {
                RestClient.Builder builder = restClientBuilderProvider.getIfAvailable(RestClient::builder);
                RestClient client = builder.clone().build();

                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("phone", safePhone);
                payload.put("message", body);
                payload.put("eventType", eventType);
                payload.put("recipientName", safeName);

                RestClient.RequestBodySpec requestSpec = client.post()
                        .uri(webhookUrl)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(payload);

                String webhookToken = trimToNull(properties.getWhatsappWebhookToken());
                if (webhookToken != null) {
                    requestSpec = requestSpec.header(HttpHeaders.AUTHORIZATION, "Bearer " + webhookToken);
                }

                requestSpec.retrieve().toBodilessEntity();
                status = STATUS_SENT;
            } catch (Exception exception) {
                status = STATUS_FAILED;
                errorMessage = truncate(resolveErrorMessage(exception), 400);
                log.warn(
                        "Falha ao enviar WhatsApp via webhook evento={} barbearia={} motivo={}",
                        eventType,
                        barbershopId,
                        errorMessage
                );
            }
        } else {
            log.info(
                    "Notificação por WhatsApp registrada [LOGGED] evento={} barbearia={} telefone={}",
                    eventType,
                    barbershopId,
                    maskPhone(safePhone)
            );
        }

        persistDeliverySafely(
                barbershopId,
                appointmentId,
                CHANNEL_WHATSAPP,
                eventType,
                safeName,
                safePhone,
                null,
                body,
                status,
                errorMessage
        );
    }

    @Transactional(readOnly = true)
    public NotificationListResponse listForBarbershop(AccountPrincipal principal, int limit) {
        BarbershopAccess access = accessResolver.resolveForManagementRead(principal);
        int normalizedLimit = limit <= 0 ? DEFAULT_LIST_LIMIT : Math.min(limit, MAX_LIST_LIMIT);
        List<NotificationDeliveryResponse> items = repository.findRecentByBarbershop(access.barbershopId(), normalizedLimit)
                .stream()
                .map(this::withFormattedZone)
                .toList();
        return new NotificationListResponse(items);
    }

    private NotificationDeliveryResponse withFormattedZone(NotificationDeliveryResponse item) {
        OffsetDateTime createdAt = item.createdAt() == null
                ? null
                : item.createdAt().atZoneSameInstant(businessClock.getZone()).toOffsetDateTime();
        String safeBody = item.body() == null
                ? null
                : item.body().replaceAll("token=[A-Za-z0-9_-]+", "token=***");
        return new NotificationDeliveryResponse(
                item.id(),
                item.appointmentId(),
                item.channel(),
                item.eventType(),
                item.recipientName(),
                item.recipientAddress(),
                item.subject(),
                safeBody,
                item.status(),
                item.errorMessage(),
                createdAt
        );
    }

    private void persistDeliverySafely(
            UUID barbershopId,
            UUID appointmentId,
            String channel,
            String eventType,
            String recipientName,
            String recipientAddress,
            String subject,
            String body,
            String status,
            String errorMessage
    ) {
        OffsetDateTime now = OffsetDateTime.now(businessClock);
        UUID deliveryId = UUID.randomUUID();

        // Lembretes usam transação isolada para capturar duplicidade sem abortar a transação chamadora.
        if (isReminder(eventType, appointmentId)) {
            try {
                if (reminderRequiresNewTransaction != null) {
                    reminderRequiresNewTransaction.executeWithoutResult(tx ->
                            repository.insertDelivery(
                                    deliveryId,
                                    barbershopId,
                                    appointmentId,
                                    channel,
                                    eventType,
                                    recipientName,
                                    recipientAddress,
                                    subject,
                                    body,
                                    status,
                                    errorMessage,
                                    now
                            ));
                } else {
                    repository.insertDelivery(
                            deliveryId,
                            barbershopId,
                            appointmentId,
                            channel,
                            eventType,
                            recipientName,
                            recipientAddress,
                            subject,
                            body,
                            status,
                            errorMessage,
                            now
                    );
                }
            } catch (DuplicateKeyException exception) {
                log.debug(
                        "Lembrete duplicado ignorado de forma idempotente appointmentId={} channel={}",
                        appointmentId,
                        channel
                );
            }
            return;
        }

        repository.insertDelivery(
                deliveryId,
                barbershopId,
                appointmentId,
                channel,
                eventType,
                recipientName,
                recipientAddress,
                subject,
                body,
                status,
                errorMessage,
                now
        );
    }

    private static boolean isReminder(String eventType, UUID appointmentId) {
        return EVENT_BOOKING_REMINDER.equals(eventType) && appointmentId != null;
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    private static String resolveErrorMessage(Exception exception) {
        String message = exception.getMessage();
        if (message == null || message.isBlank()) {
            return exception.getClass().getSimpleName();
        }
        return message.trim();
    }

    private static String maskEmail(String email) {
        int atIndex = email.indexOf('@');
        if (atIndex <= 1) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(atIndex);
    }

    private static String maskPhone(String phone) {
        String digits = phone.replaceAll("[^0-9]", "");
        if (digits.length() <= 4) {
            return "***";
        }
        return "***" + digits.substring(digits.length() - 4);
    }
}
