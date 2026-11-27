package com.barberplatform.scheduling;

import com.barberplatform.barbershops.BarbershopAccessResolver;
import com.barberplatform.scheduling.SchedulingRepository.DueReminderRecord;
import com.barberplatform.shared.notifications.NotificationDispatchPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Rotina periódica para disparo idempotente de lembretes próximos aos agendamentos confirmados.
 */
@Component
public class AppointmentReminderJob {

    private static final Logger log = LoggerFactory.getLogger(AppointmentReminderJob.class);
    private static final DateTimeFormatter DATE_BR_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

    private final SchedulingRepository repository;
    private final BarbershopAccessResolver accessResolver;
    private final NotificationDispatchPort notificationDispatchPort;
    private final Clock businessClock;
    private final boolean provisioningMode;

    public AppointmentReminderJob(
            SchedulingRepository repository,
            BarbershopAccessResolver accessResolver,
            NotificationDispatchPort notificationDispatchPort,
            Clock businessClock,
            @Value("${app.provision-platform-user:false}") boolean provisioningMode
    ) {
        this.repository = repository;
        this.accessResolver = accessResolver;
        this.notificationDispatchPort = notificationDispatchPort;
        this.businessClock = businessClock;
        this.provisioningMode = provisioningMode;
    }

    @Scheduled(fixedDelayString = "PT10M")
    public void scheduledProcessDueReminders() {
        if (provisioningMode) {
            return;
        }
        processDueReminders();
    }

    public int processDueReminders() {
        OffsetDateTime now = OffsetDateTime.now(businessClock);
        List<DueReminderRecord> dueAppointments = repository.findDueAppointmentsForReminder(now);
        int processedCount = 0;

        for (DueReminderRecord item : dueAppointments) {
            if (!accessResolver.isOperationallyAvailableForPublic(
                    item.barbershopId(),
                    item.ownerUserId(),
                    item.barbershopStatus()
            )) {
                continue;
            }

            ZonedDateTime localStart = item.startsAt().atZoneSameInstant(businessClock.getZone());
            String formattedDate = localStart.toLocalDate().format(DATE_BR_FORMATTER);
            String formattedTime = localStart.toLocalTime().format(TIME_FORMATTER);

            String subject = "Lembrete de agendamento (%s) — %s"
                    .formatted(item.bookingCode(), item.barbershopName());
            String emailBody = """
                    Olá, %s!

                    Passando para lembrar do seu agendamento em %s.
                    Código: %s
                    Serviço: %s
                    Profissional: %s
                    Data e horário: %s às %s
                    """.formatted(
                    item.customerName(),
                    item.barbershopName(),
                    item.bookingCode(),
                    item.serviceName(),
                    item.barberName(),
                    formattedDate,
                    formattedTime
            );

            String whatsappBody = "Lembrete %s: seu horário para %s com %s é em %s às %s (código %s)."
                    .formatted(
                            item.barbershopName(),
                            item.serviceName(),
                            item.barberName(),
                            formattedDate,
                            formattedTime,
                            item.bookingCode()
                    );

            try {
                notificationDispatchPort.sendEmail(
                        item.barbershopId(),
                        item.appointmentId(),
                        "BOOKING_REMINDER",
                        item.customerName(),
                        item.customerEmail(),
                        subject,
                        emailBody
                );
                notificationDispatchPort.sendWhatsApp(
                        item.barbershopId(),
                        item.appointmentId(),
                        "BOOKING_REMINDER",
                        item.customerName(),
                        item.customerPhone(),
                        whatsappBody
                );
                processedCount++;
            } catch (Exception exception) {
                log.warn(
                        "Erro inesperado ao processar lembrete appointmentId={} motivo={}",
                        item.appointmentId(),
                        exception.getMessage()
                );
            }
        }

        return processedCount;
    }
}
