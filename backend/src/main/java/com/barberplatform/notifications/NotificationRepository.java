package com.barberplatform.notifications;

import com.barberplatform.notifications.api.NotificationDeliveryResponse;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Persistência e consulta do histórico de notificações enviadas ou registradas em log.
 */
@Repository
public class NotificationRepository {

    private static final RowMapper<NotificationDeliveryResponse> DELIVERY_MAPPER = (rs, rowNum) -> {
        UUID appointmentId = rs.getObject("appointment_id", UUID.class);
        return new NotificationDeliveryResponse(
                rs.getObject("id", UUID.class).toString(),
                appointmentId == null ? null : appointmentId.toString(),
                rs.getString("channel"),
                rs.getString("event_type"),
                rs.getString("recipient_name"),
                rs.getString("recipient_address"),
                rs.getString("subject"),
                rs.getString("body"),
                rs.getString("status"),
                rs.getString("error_message"),
                rs.getObject("created_at", OffsetDateTime.class)
        );
    };

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public NotificationRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void insertDelivery(
            UUID id,
            UUID barbershopId,
            UUID appointmentId,
            String channel,
            String eventType,
            String recipientName,
            String recipientAddress,
            String subject,
            String body,
            String status,
            String errorMessage,
            OffsetDateTime createdAt
    ) {
        jdbcTemplate.update("""
                        INSERT INTO notification_deliveries (
                            id, barbershop_id, appointment_id, channel, event_type,
                            recipient_name, recipient_address, subject, body,
                            status, error_message, created_at
                        ) VALUES (
                            :id, :barbershopId, :appointmentId, :channel, :eventType,
                            :recipientName, :recipientAddress, :subject, :body,
                            :status, :errorMessage, :createdAt
                        )
                        """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("barbershopId", barbershopId, Types.OTHER)
                        .addValue("appointmentId", appointmentId, Types.OTHER)
                        .addValue("channel", channel)
                        .addValue("eventType", eventType)
                        .addValue("recipientName", recipientName, Types.VARCHAR)
                        .addValue("recipientAddress", recipientAddress)
                        .addValue("subject", subject, Types.VARCHAR)
                        .addValue("body", body)
                        .addValue("status", status)
                        .addValue("errorMessage", errorMessage, Types.VARCHAR)
                        .addValue("createdAt", createdAt));
    }

    public boolean existsReminderDelivery(UUID appointmentId, String channel) {
        Boolean exists = jdbcTemplate.queryForObject("""
                        SELECT EXISTS (
                            SELECT 1
                            FROM notification_deliveries
                            WHERE appointment_id = :appointmentId
                              AND event_type = 'BOOKING_REMINDER'
                              AND channel = :channel
                        )
                        """,
                new MapSqlParameterSource()
                        .addValue("appointmentId", appointmentId)
                        .addValue("channel", channel),
                Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    public List<NotificationDeliveryResponse> findRecentByBarbershop(UUID barbershopId, int limit) {
        return jdbcTemplate.query("""
                        SELECT id, appointment_id, channel, event_type,
                               recipient_name, recipient_address, subject, body,
                               status, error_message, created_at
                        FROM notification_deliveries
                        WHERE barbershop_id = :barbershopId
                        ORDER BY created_at DESC, id DESC
                        LIMIT :limit
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("limit", limit),
                DELIVERY_MAPPER);
    }
}
