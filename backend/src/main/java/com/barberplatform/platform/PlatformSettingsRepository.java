package com.barberplatform.platform;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class PlatformSettingsRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public PlatformSettingsRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<PersistedSettings> findSettings() {
        List<PersistedSettings> rows = jdbcTemplate.query("""
                        SELECT ps.plan_name,
                               ps.plan_amount_minor,
                               ps.grace_period_days,
                               ps.updated_at,
                               u.display_name AS updated_by_name
                        FROM platform_settings ps
                        LEFT JOIN users u ON u.id = ps.updated_by_user_id
                        WHERE ps.id = 1
                        """,
                Map.of(),
                (rs, rowNum) -> new PersistedSettings(
                        rs.getString("plan_name"),
                        rs.getLong("plan_amount_minor"),
                        rs.getInt("grace_period_days"),
                        rs.getObject("updated_at", OffsetDateTime.class),
                        rs.getString("updated_by_name")
                ));
        return rows.stream().findFirst();
    }

    public void upsertSettings(
            String planName,
            long planAmountMinor,
            int gracePeriodDays,
            OffsetDateTime updatedAt,
            UUID updatedByUserId
    ) {
        jdbcTemplate.update("""
                INSERT INTO platform_settings (
                    id, plan_name, plan_amount_minor, grace_period_days, updated_at, updated_by_user_id
                ) VALUES (
                    1, :planName, :planAmountMinor, :gracePeriodDays, :updatedAt, :updatedByUserId
                )
                ON CONFLICT (id) DO UPDATE SET
                    plan_name = EXCLUDED.plan_name,
                    plan_amount_minor = EXCLUDED.plan_amount_minor,
                    grace_period_days = EXCLUDED.grace_period_days,
                    updated_at = EXCLUDED.updated_at,
                    updated_by_user_id = EXCLUDED.updated_by_user_id
                """, new MapSqlParameterSource()
                .addValue("planName", planName)
                .addValue("planAmountMinor", planAmountMinor)
                .addValue("gracePeriodDays", gracePeriodDays)
                .addValue("updatedAt", updatedAt)
                .addValue("updatedByUserId", updatedByUserId));
    }

    public record PersistedSettings(
            String planName,
            long planAmountMinor,
            int gracePeriodDays,
            OffsetDateTime updatedAt,
            String updatedByName
    ) {
    }
}
