package com.barberplatform.barbershops;

import com.barberplatform.barbershops.api.BarbershopResponse;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class BarbershopRepository {

    private static final String SELECT_COLUMNS = """
            SELECT id, name, city, state, phone, slug, status,
                   description, address_line, neighborhood, instagram_handle, accent_color,
                   logo_asset_id, booking_slot_interval_minutes, min_booking_notice_minutes,
                   max_booking_advance_days, cancellation_deadline_hours,
                   reminder_enabled, reminder_hours_before
            FROM barbershops
            """;

    private static final RowMapper<BarbershopResponse> BARBERSHOP_MAPPER = (rs, rowNum) -> {
        UUID logoAssetId = rs.getObject("logo_asset_id", UUID.class);
        return new BarbershopResponse(
                rs.getObject("id", UUID.class).toString(),
                rs.getString("name"),
                rs.getString("city"),
                rs.getString("state"),
                rs.getString("phone"),
                rs.getString("slug"),
                rs.getString("status"),
                rs.getString("description"),
                rs.getString("address_line"),
                rs.getString("neighborhood"),
                rs.getString("instagram_handle"),
                rs.getString("accent_color"),
                logoAssetId == null ? null : "/api/public/media/" + logoAssetId,
                rs.getInt("booking_slot_interval_minutes"),
                rs.getInt("min_booking_notice_minutes"),
                rs.getInt("max_booking_advance_days"),
                rs.getInt("cancellation_deadline_hours"),
                rs.getBoolean("reminder_enabled"),
                rs.getInt("reminder_hours_before")
        );
    };

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public BarbershopRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<BarbershopResponse> findById(UUID id) {
        List<BarbershopResponse> rows = jdbcTemplate.query(
                SELECT_COLUMNS + " WHERE id = :id",
                new MapSqlParameterSource("id", id),
                BARBERSHOP_MAPPER
        );
        return rows.stream().findFirst();
    }

    public Optional<BarbershopResponse> findByOwnerUserId(UUID ownerUserId) {
        List<BarbershopResponse> rows = jdbcTemplate.query(
                SELECT_COLUMNS + " WHERE owner_user_id = :ownerUserId",
                new MapSqlParameterSource("ownerUserId", ownerUserId),
                BARBERSHOP_MAPPER
        );
        return rows.stream().findFirst();
    }

    public boolean existsBySlugIgnoreCaseExcludingId(String slug, UUID excludedId) {
        if (excludedId == null) {
            Boolean exists = jdbcTemplate.queryForObject("""
                            SELECT EXISTS (
                                SELECT 1
                                FROM barbershops
                                WHERE LOWER(slug) = LOWER(:slug)
                            )
                            """,
                    new MapSqlParameterSource("slug", slug),
                    Boolean.class);
            return Boolean.TRUE.equals(exists);
        }
        Boolean exists = jdbcTemplate.queryForObject("""
                        SELECT EXISTS (
                            SELECT 1
                            FROM barbershops
                            WHERE LOWER(slug) = LOWER(:slug)
                              AND id <> :excludedId
                        )
                        """,
                new MapSqlParameterSource()
                        .addValue("slug", slug)
                        .addValue("excludedId", excludedId),
                Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    public void insertBarbershop(
            UUID id,
            UUID ownerUserId,
            String name,
            String city,
            String state,
            String phone,
            String slug,
            String description,
            String addressLine,
            String neighborhood,
            String instagramHandle,
            String accentColor,
            int bookingSlotIntervalMinutes,
            int minBookingNoticeMinutes,
            int maxBookingAdvanceDays,
            int cancellationDeadlineHours,
            boolean reminderEnabled,
            int reminderHoursBefore
    ) {
        jdbcTemplate.update("""
                        INSERT INTO barbershops (
                            id, owner_user_id, name, city, state, phone, slug, status,
                            description, address_line, neighborhood, instagram_handle, accent_color,
                            booking_slot_interval_minutes, min_booking_notice_minutes,
                            max_booking_advance_days, cancellation_deadline_hours,
                            reminder_enabled, reminder_hours_before
                        ) VALUES (
                            :id, :ownerUserId, :name, :city, :state, :phone, :slug, 'active',
                            :description, :addressLine, :neighborhood, :instagramHandle, :accentColor,
                            :bookingSlotIntervalMinutes, :minBookingNoticeMinutes,
                            :maxBookingAdvanceDays, :cancellationDeadlineHours,
                            :reminderEnabled, :reminderHoursBefore
                        )
                        """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("ownerUserId", ownerUserId)
                        .addValue("name", name)
                        .addValue("city", city)
                        .addValue("state", state)
                        .addValue("phone", phone)
                        .addValue("slug", slug)
                        .addValue("description", description, Types.VARCHAR)
                        .addValue("addressLine", addressLine, Types.VARCHAR)
                        .addValue("neighborhood", neighborhood, Types.VARCHAR)
                        .addValue("instagramHandle", instagramHandle, Types.VARCHAR)
                        .addValue("accentColor", accentColor)
                        .addValue("bookingSlotIntervalMinutes", bookingSlotIntervalMinutes)
                        .addValue("minBookingNoticeMinutes", minBookingNoticeMinutes)
                        .addValue("maxBookingAdvanceDays", maxBookingAdvanceDays)
                        .addValue("cancellationDeadlineHours", cancellationDeadlineHours)
                        .addValue("reminderEnabled", reminderEnabled)
                        .addValue("reminderHoursBefore", reminderHoursBefore));
    }

    public void linkBillingRecordsToBarbershop(UUID ownerUserId, UUID barbershopId) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("ownerUserId", ownerUserId)
                .addValue("barbershopId", barbershopId);

        jdbcTemplate.update("""
                UPDATE subscriptions
                SET barbershop_id = :barbershopId
                WHERE owner_user_id = :ownerUserId
                  AND barbershop_id IS NULL
                """, params);

        jdbcTemplate.update("""
                UPDATE invoices
                SET barbershop_id = :barbershopId
                WHERE owner_user_id = :ownerUserId
                  AND barbershop_id IS NULL
                """, params);
    }

    public int updateBarbershop(
            UUID id,
            String name,
            String city,
            String state,
            String phone,
            String slug,
            String description,
            String addressLine,
            String neighborhood,
            String instagramHandle,
            String accentColor,
            int bookingSlotIntervalMinutes,
            int minBookingNoticeMinutes,
            int maxBookingAdvanceDays,
            int cancellationDeadlineHours,
            boolean reminderEnabled,
            int reminderHoursBefore
    ) {
        return jdbcTemplate.update("""
                        UPDATE barbershops
                        SET name = :name,
                            city = :city,
                            state = :state,
                            phone = :phone,
                            slug = :slug,
                            description = :description,
                            address_line = :addressLine,
                            neighborhood = :neighborhood,
                            instagram_handle = :instagramHandle,
                            accent_color = :accentColor,
                            booking_slot_interval_minutes = :bookingSlotIntervalMinutes,
                            min_booking_notice_minutes = :minBookingNoticeMinutes,
                            max_booking_advance_days = :maxBookingAdvanceDays,
                            cancellation_deadline_hours = :cancellationDeadlineHours,
                            reminder_enabled = :reminderEnabled,
                            reminder_hours_before = :reminderHoursBefore
                        WHERE id = :id
                        """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("name", name)
                        .addValue("city", city)
                        .addValue("state", state)
                        .addValue("phone", phone)
                        .addValue("slug", slug)
                        .addValue("description", description, Types.VARCHAR)
                        .addValue("addressLine", addressLine, Types.VARCHAR)
                        .addValue("neighborhood", neighborhood, Types.VARCHAR)
                        .addValue("instagramHandle", instagramHandle, Types.VARCHAR)
                        .addValue("accentColor", accentColor)
                        .addValue("bookingSlotIntervalMinutes", bookingSlotIntervalMinutes)
                        .addValue("minBookingNoticeMinutes", minBookingNoticeMinutes)
                        .addValue("maxBookingAdvanceDays", maxBookingAdvanceDays)
                        .addValue("cancellationDeadlineHours", cancellationDeadlineHours)
                        .addValue("reminderEnabled", reminderEnabled)
                        .addValue("reminderHoursBefore", reminderHoursBefore));
    }
}
