package com.barberplatform.shared.notifications;

import java.util.UUID;

/**
 * Contrato comum para disparo e registro de notificações por e-mail e WhatsApp
 * sem acoplar os módulos de identidade, equipe e agendamento à implementação concreta.
 */
public interface NotificationDispatchPort {

    void sendEmail(
            UUID barbershopId,
            UUID appointmentId,
            String eventType,
            String recipientName,
            String recipientEmail,
            String subject,
            String body
    );

    void sendWhatsApp(
            UUID barbershopId,
            UUID appointmentId,
            String eventType,
            String recipientName,
            String recipientPhone,
            String body
    );
}
