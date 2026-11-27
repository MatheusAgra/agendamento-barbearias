package com.barberplatform.platform;

import com.barberplatform.platform.api.AuditLogRow;
import com.barberplatform.platform.api.PageResponse;
import com.barberplatform.platform.api.SubscriptionRow;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class PlatformManagementRepository {

    static final String AUDIT_LOG_SELECT = """
            SELECT l.id, l.actor_user_id, l.actor_name, l.actor_email, l.actor_role,
                   l.action_type, l.target_type, l.target_id, l.barbershop_id,
                   b.name AS barbershop_name, l.reason, l.previous_state, l.new_state, l.created_at
            FROM platform_audit_logs l
            LEFT JOIN barbershops b ON b.id = l.barbershop_id
            """;

    static final RowMapper<AuditLogRow> AUDIT_LOG_ROW_MAPPER = (rs, rowNum) -> {
        UUID barbershopId = rs.getObject("barbershop_id", UUID.class);
        return new AuditLogRow(
                rs.getObject("id", UUID.class).toString(),
                rs.getObject("actor_user_id", UUID.class).toString(),
                rs.getString("actor_name"),
                rs.getString("actor_email"),
                rs.getString("actor_role"),
                rs.getString("action_type"),
                rs.getString("target_type"),
                rs.getObject("target_id", UUID.class).toString(),
                barbershopId == null ? null : barbershopId.toString(),
                rs.getString("barbershop_name"),
                rs.getString("reason"),
                rs.getString("previous_state"),
                rs.getString("new_state"),
                rs.getObject("created_at", OffsetDateTime.class)
        );
    };

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public PlatformManagementRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<BarbershopState> findBarbershopStatusForUpdate(UUID id) {
        List<BarbershopState> rows = jdbcTemplate.query("""
                        SELECT id, status
                        FROM barbershops
                        WHERE id = :id
                        FOR UPDATE
                        """,
                new MapSqlParameterSource("id", id),
                (rs, rowNum) -> new BarbershopState(rs.getObject("id", UUID.class), rs.getString("status")));
        return rows.stream().findFirst();
    }

    public void updateBarbershopStatus(UUID id, String status) {
        jdbcTemplate.update("""
                        UPDATE barbershops
                        SET status = :status
                        WHERE id = :id
                        """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("status", status));
    }

    public void insertAuditLog(
            UUID id,
            UUID actorUserId,
            String actorName,
            String actorEmail,
            String actorRole,
            String actionType,
            String targetType,
            UUID targetId,
            UUID barbershopId,
            String reason,
            String previousState,
            String newState,
            OffsetDateTime createdAt
    ) {
        jdbcTemplate.update("""
                        INSERT INTO platform_audit_logs (
                            id, actor_user_id, actor_name, actor_email, actor_role,
                            action_type, target_type, target_id, barbershop_id,
                            reason, previous_state, new_state, created_at
                        ) VALUES (
                            :id, :actorUserId, :actorName, :actorEmail, :actorRole,
                            :actionType, :targetType, :targetId, :barbershopId,
                            :reason, :previousState, :newState, :createdAt
                        )
                        """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("actorUserId", actorUserId)
                        .addValue("actorName", actorName)
                        .addValue("actorEmail", actorEmail)
                        .addValue("actorRole", actorRole)
                        .addValue("actionType", actionType)
                        .addValue("targetType", targetType)
                        .addValue("targetId", targetId)
                        .addValue("barbershopId", barbershopId)
                        .addValue("reason", reason)
                        .addValue("previousState", previousState)
                        .addValue("newState", newState)
                        .addValue("createdAt", createdAt));
    }

    public Optional<SubscriptionRow> findSubscriptionRow(UUID subscriptionId) {
        List<SubscriptionRow> rows = jdbcTemplate.query("""
                        SELECT s.id, s.barbershop_id, b.name AS barbershop_name,
                               s.plan_name, s.amount_minor, s.status, s.next_due_date
                        FROM subscriptions s
                        LEFT JOIN barbershops b ON b.id = s.barbershop_id
                        WHERE s.id = :subscriptionId
                        """,
                new MapSqlParameterSource("subscriptionId", subscriptionId),
                (rs, rowNum) -> {
                    UUID barbershopId = rs.getObject("barbershop_id", UUID.class);
                    return new SubscriptionRow(
                            rs.getObject("id", UUID.class).toString(),
                            barbershopId == null ? null : barbershopId.toString(),
                            rs.getString("barbershop_name"),
                            rs.getString("plan_name"),
                            rs.getLong("amount_minor"),
                            rs.getString("status"),
                            rs.getObject("next_due_date", LocalDate.class)
                    );
                });
        return rows.stream().findFirst();
    }

    public PageResponse<AuditLogRow> auditLogs(
            UUID barbershopId,
            String actionType,
            int page,
            int size,
            long offset
    ) {
        MapSqlParameterSource parameters = new MapSqlParameterSource();
        List<String> conditions = new ArrayList<>();
        if (barbershopId != null) {
            conditions.add("l.barbershop_id = :barbershopId");
            parameters.addValue("barbershopId", barbershopId);
        }
        if (actionType != null) {
            conditions.add("l.action_type = :actionType");
            parameters.addValue("actionType", actionType);
        }
        String where = conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);

        long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM platform_audit_logs l" + where,
                parameters,
                Long.class
        );

        parameters.addValue("size", size).addValue("offset", offset);
        List<AuditLogRow> items = jdbcTemplate.query(
                AUDIT_LOG_SELECT + where + " ORDER BY l.created_at DESC, l.id DESC LIMIT :size OFFSET :offset",
                parameters,
                AUDIT_LOG_ROW_MAPPER
        );
        return new PageResponse<>(items, total, page, size);
    }

    public record BarbershopState(UUID id, String status) {
    }
}
