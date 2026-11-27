package com.barberplatform.scheduling;

import com.barberplatform.scheduling.api.BarbershopReportsResponse;
import com.barberplatform.scheduling.api.TimeBlockResponse;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Consultas e comandos JDBC dos módulos de agenda, bloqueios, relatórios e lembretes.
 */
@Repository
public class SchedulingRepository {

    private static final RowMapper<ShopSchedulingConfig> SHOP_CONFIG_MAPPER = (rs, rowNum) ->
            new ShopSchedulingConfig(
                    rs.getObject("id", UUID.class),
                    rs.getObject("owner_user_id", UUID.class),
                    rs.getString("name"),
                    rs.getString("slug"),
                    rs.getString("phone"),
                    rs.getString("status"),
                    rs.getInt("booking_slot_interval_minutes"),
                    rs.getInt("min_booking_notice_minutes"),
                    rs.getInt("max_booking_advance_days"),
                    rs.getInt("cancellation_deadline_hours"),
                    rs.getBoolean("reminder_enabled"),
                    rs.getInt("reminder_hours_before")
            );

    private static final RowMapper<ServiceSummaryRecord> SERVICE_MAPPER = (rs, rowNum) ->
            new ServiceSummaryRecord(
                    rs.getObject("id", UUID.class),
                    rs.getString("name"),
                    rs.getInt("duration_minutes"),
                    rs.getLong("price_minor"),
                    rs.getBoolean("active")
            );

    private static final RowMapper<BarberSummaryRecord> BARBER_MAPPER = (rs, rowNum) ->
            new BarberSummaryRecord(
                    rs.getObject("id", UUID.class),
                    rs.getString("name"),
                    rs.getBoolean("active"),
                    rs.getBoolean("all_services"),
                    rs.getBoolean("uses_barbershop_hours"),
                    rs.getInt("display_order")
            );

    private static final RowMapper<DayHoursRecord> DAY_HOURS_MAPPER = (rs, rowNum) ->
            new DayHoursRecord(
                    rs.getInt("day_of_week"),
                    rs.getBoolean("is_open"),
                    rs.getObject("open_time", LocalTime.class),
                    rs.getObject("close_time", LocalTime.class),
                    rs.getObject("break_start_time", LocalTime.class),
                    rs.getObject("break_end_time", LocalTime.class)
            );

    private static final RowMapper<AppointmentRecord> APPOINTMENT_MAPPER = (rs, rowNum) ->
            new AppointmentRecord(
                    rs.getObject("id", UUID.class),
                    rs.getObject("barbershop_id", UUID.class),
                    rs.getObject("barber_id", UUID.class),
                    rs.getObject("service_id", UUID.class),
                    rs.getString("booking_code"),
                    rs.getString("status"),
                    rs.getString("source"),
                    rs.getObject("starts_at", OffsetDateTime.class),
                    rs.getObject("ends_at", OffsetDateTime.class),
                    rs.getString("customer_name"),
                    rs.getString("customer_phone"),
                    rs.getString("customer_email"),
                    rs.getString("notes"),
                    rs.getString("service_name_snapshot"),
                    rs.getInt("service_duration_minutes_snapshot"),
                    rs.getLong("service_price_minor_snapshot"),
                    rs.getString("barber_name_snapshot"),
                    rs.getObject("cancelled_at", OffsetDateTime.class),
                    rs.getString("cancelled_by"),
                    rs.getString("cancellation_reason"),
                    rs.getObject("created_at", OffsetDateTime.class)
            );

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public SchedulingRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<ShopSchedulingConfig> findShopConfigBySlug(String slug) {
        List<ShopSchedulingConfig> rows = jdbcTemplate.query("""
                        SELECT id, owner_user_id, name, slug, phone, status,
                               booking_slot_interval_minutes, min_booking_notice_minutes,
                               max_booking_advance_days, cancellation_deadline_hours,
                               reminder_enabled, reminder_hours_before
                        FROM barbershops
                        WHERE LOWER(slug) = LOWER(:slug)
                        """,
                new MapSqlParameterSource("slug", slug),
                SHOP_CONFIG_MAPPER);
        return rows.stream().findFirst();
    }

    public Optional<ShopSchedulingConfig> findShopConfigById(UUID barbershopId) {
        List<ShopSchedulingConfig> rows = jdbcTemplate.query("""
                        SELECT id, owner_user_id, name, slug, phone, status,
                               booking_slot_interval_minutes, min_booking_notice_minutes,
                               max_booking_advance_days, cancellation_deadline_hours,
                               reminder_enabled, reminder_hours_before
                        FROM barbershops
                        WHERE id = :barbershopId
                        """,
                new MapSqlParameterSource("barbershopId", barbershopId),
                SHOP_CONFIG_MAPPER);
        return rows.stream().findFirst();
    }

    public Optional<ServiceSummaryRecord> findServiceById(UUID barbershopId, UUID serviceId) {
        List<ServiceSummaryRecord> rows = jdbcTemplate.query("""
                        SELECT id, name, duration_minutes, price_minor, active
                        FROM barbershop_services
                        WHERE barbershop_id = :barbershopId
                          AND id = :serviceId
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("serviceId", serviceId),
                SERVICE_MAPPER);
        return rows.stream().findFirst();
    }

    public List<BarberSummaryRecord> findActiveBarbers(UUID barbershopId) {
        return jdbcTemplate.query("""
                        SELECT id, name, active, all_services, uses_barbershop_hours, display_order
                        FROM barbershop_barbers
                        WHERE barbershop_id = :barbershopId
                          AND active = TRUE
                        ORDER BY display_order ASC, LOWER(name) ASC, id ASC
                        """,
                new MapSqlParameterSource("barbershopId", barbershopId),
                BARBER_MAPPER);
    }

    public Optional<BarberSummaryRecord> findBarberById(UUID barbershopId, UUID barberId) {
        List<BarberSummaryRecord> rows = jdbcTemplate.query("""
                        SELECT id, name, active, all_services, uses_barbershop_hours, display_order
                        FROM barbershop_barbers
                        WHERE barbershop_id = :barbershopId
                          AND id = :barberId
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("barberId", barberId),
                BARBER_MAPPER);
        return rows.stream().findFirst();
    }

    public Map<UUID, Set<UUID>> findBarberServiceIdsByBarbershop(UUID barbershopId) {
        Map<UUID, Set<UUID>> result = new HashMap<>();
        jdbcTemplate.query("""
                        SELECT barber_id, service_id
                        FROM barber_services
                        WHERE barbershop_id = :barbershopId
                        """,
                new MapSqlParameterSource("barbershopId", barbershopId),
                rs -> {
                    UUID barberId = rs.getObject("barber_id", UUID.class);
                    UUID serviceId = rs.getObject("service_id", UUID.class);
                    result.computeIfAbsent(barberId, ignored -> new HashSet<>()).add(serviceId);
                });
        return result;
    }

    public boolean doesBarberPerformService(UUID barbershopId, UUID barberId, UUID serviceId) {
        Boolean exists = jdbcTemplate.queryForObject("""
                        SELECT EXISTS (
                            SELECT 1
                            FROM barber_services
                            WHERE barbershop_id = :barbershopId
                              AND barber_id = :barberId
                              AND service_id = :serviceId
                        )
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("barberId", barberId)
                        .addValue("serviceId", serviceId),
                Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    public Optional<DayHoursRecord> findBarbershopHoursForDay(UUID barbershopId, int dayOfWeek) {
        List<DayHoursRecord> rows = jdbcTemplate.query("""
                        SELECT day_of_week, is_open, open_time, close_time, break_start_time, break_end_time
                        FROM barbershop_business_hours
                        WHERE barbershop_id = :barbershopId
                          AND day_of_week = :dayOfWeek
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("dayOfWeek", dayOfWeek, Types.SMALLINT),
                DAY_HOURS_MAPPER);
        return rows.stream().findFirst();
    }

    public Map<UUID, DayHoursRecord> findBarberHoursForDayByBarbershop(UUID barbershopId, int dayOfWeek) {
        Map<UUID, DayHoursRecord> result = new HashMap<>();
        jdbcTemplate.query("""
                        SELECT barber_id, day_of_week, is_open, open_time, close_time, break_start_time, break_end_time
                        FROM barber_business_hours
                        WHERE barbershop_id = :barbershopId
                          AND day_of_week = :dayOfWeek
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("dayOfWeek", dayOfWeek, Types.SMALLINT),
                rs -> {
                    UUID barberId = rs.getObject("barber_id", UUID.class);
                    result.put(barberId, DAY_HOURS_MAPPER.mapRow(rs, 0));
                });
        return result;
    }

    public Optional<DayHoursRecord> findBarberHoursForDay(UUID barbershopId, UUID barberId, int dayOfWeek) {
        List<DayHoursRecord> rows = jdbcTemplate.query("""
                        SELECT day_of_week, is_open, open_time, close_time, break_start_time, break_end_time
                        FROM barber_business_hours
                        WHERE barbershop_id = :barbershopId
                          AND barber_id = :barberId
                          AND day_of_week = :dayOfWeek
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("barberId", barberId)
                        .addValue("dayOfWeek", dayOfWeek, Types.SMALLINT),
                DAY_HOURS_MAPPER);
        return rows.stream().findFirst();
    }

    public List<OccupiedInterval> findConfirmedAppointmentsOverlapping(
            UUID barbershopId,
            OffsetDateTime windowStart,
            OffsetDateTime windowEnd
    ) {
        return jdbcTemplate.query("""
                        SELECT barber_id, starts_at, ends_at
                        FROM appointments
                        WHERE barbershop_id = :barbershopId
                          AND status = 'confirmed'
                          AND starts_at < :windowEnd
                          AND ends_at > :windowStart
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("windowStart", windowStart)
                        .addValue("windowEnd", windowEnd),
                (rs, rowNum) -> new OccupiedInterval(
                        rs.getObject("barber_id", UUID.class),
                        rs.getObject("starts_at", OffsetDateTime.class),
                        rs.getObject("ends_at", OffsetDateTime.class)
                ));
    }

    public Map<UUID, Long> countConfirmedAppointmentsByBarberInRange(
            UUID barbershopId,
            OffsetDateTime rangeStart,
            OffsetDateTime rangeEnd
    ) {
        Map<UUID, Long> counts = new HashMap<>();
        jdbcTemplate.query("""
                        SELECT barber_id, COUNT(*)::bigint AS total
                        FROM appointments
                        WHERE barbershop_id = :barbershopId
                          AND status = 'confirmed'
                          AND starts_at >= :rangeStart
                          AND starts_at < :rangeEnd
                        GROUP BY barber_id
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("rangeStart", rangeStart)
                        .addValue("rangeEnd", rangeEnd),
                rs -> {
                    counts.put(rs.getObject("barber_id", UUID.class), rs.getLong("total"));
                });
        return counts;
    }

    public List<OccupiedInterval> findTimeBlocksOverlapping(
            UUID barbershopId,
            OffsetDateTime windowStart,
            OffsetDateTime windowEnd
    ) {
        return jdbcTemplate.query("""
                        SELECT barber_id, starts_at, ends_at
                        FROM barber_time_blocks
                        WHERE barbershop_id = :barbershopId
                          AND starts_at < :windowEnd
                          AND ends_at > :windowStart
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("windowStart", windowStart)
                        .addValue("windowEnd", windowEnd),
                (rs, rowNum) -> new OccupiedInterval(
                        rs.getObject("barber_id", UUID.class),
                        rs.getObject("starts_at", OffsetDateTime.class),
                        rs.getObject("ends_at", OffsetDateTime.class)
                ));
    }

    public void lockBarberForBooking(UUID barberId) {
        jdbcTemplate.queryForObject(
                "SELECT pg_advisory_xact_lock(hashtextextended(:lockKey, 0))",
                new MapSqlParameterSource("lockKey", "appointment_barber:" + barberId),
                Object.class
        );
    }

    public boolean existsOverlappingTimeBlock(
            UUID barbershopId,
            UUID barberId,
            OffsetDateTime startsAt,
            OffsetDateTime endsAt
    ) {
        Boolean exists = jdbcTemplate.queryForObject("""
                        SELECT EXISTS (
                            SELECT 1
                            FROM barber_time_blocks
                            WHERE barbershop_id = :barbershopId
                              AND (barber_id IS NULL OR barber_id = :barberId)
                              AND starts_at < :endsAt
                              AND ends_at > :startsAt
                        )
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("barberId", barberId)
                        .addValue("startsAt", startsAt)
                        .addValue("endsAt", endsAt),
                Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    public void insertAppointment(
            UUID id,
            UUID barbershopId,
            UUID barberId,
            UUID serviceId,
            String bookingCode,
            String managementTokenHash,
            String status,
            String source,
            OffsetDateTime startsAt,
            OffsetDateTime endsAt,
            String customerName,
            String customerPhone,
            String customerEmail,
            String notes,
            String serviceNameSnapshot,
            int serviceDurationMinutesSnapshot,
            long servicePriceMinorSnapshot,
            String barberNameSnapshot,
            UUID createdByUserId,
            OffsetDateTime now
    ) {
        jdbcTemplate.update("""
                        INSERT INTO appointments (
                            id, barbershop_id, barber_id, service_id, booking_code,
                            management_token_hash, status, source, starts_at, ends_at,
                            customer_name, customer_phone, customer_email, notes,
                            service_name_snapshot, service_duration_minutes_snapshot,
                            service_price_minor_snapshot, barber_name_snapshot,
                            created_by_user_id, created_at, updated_at
                        ) VALUES (
                            :id, :barbershopId, :barberId, :serviceId, :bookingCode,
                            :managementTokenHash, :status, :source, :startsAt, :endsAt,
                            :customerName, :customerPhone, :customerEmail, :notes,
                            :serviceNameSnapshot, :serviceDurationMinutesSnapshot,
                            :servicePriceMinorSnapshot, :barberNameSnapshot,
                            :createdByUserId, :now, :now
                        )
                        """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("barbershopId", barbershopId)
                        .addValue("barberId", barberId)
                        .addValue("serviceId", serviceId)
                        .addValue("bookingCode", bookingCode)
                        .addValue("managementTokenHash", managementTokenHash)
                        .addValue("status", status)
                        .addValue("source", source)
                        .addValue("startsAt", startsAt)
                        .addValue("endsAt", endsAt)
                        .addValue("customerName", customerName)
                        .addValue("customerPhone", customerPhone)
                        .addValue("customerEmail", customerEmail)
                        .addValue("notes", notes, Types.VARCHAR)
                        .addValue("serviceNameSnapshot", serviceNameSnapshot)
                        .addValue("serviceDurationMinutesSnapshot", serviceDurationMinutesSnapshot)
                        .addValue("servicePriceMinorSnapshot", servicePriceMinorSnapshot)
                        .addValue("barberNameSnapshot", barberNameSnapshot)
                        .addValue("createdByUserId", createdByUserId, Types.OTHER)
                        .addValue("now", now));
    }

    public Optional<AppointmentRecord> findAppointmentByTokenHash(
            UUID barbershopId,
            String tokenHash,
            boolean forUpdate
    ) {
        String sql = """
                SELECT id, barbershop_id, barber_id, service_id, booking_code, status, source,
                       starts_at, ends_at, customer_name, customer_phone, customer_email, notes,
                       service_name_snapshot, service_duration_minutes_snapshot,
                       service_price_minor_snapshot, barber_name_snapshot,
                       cancelled_at, cancelled_by, cancellation_reason, created_at
                FROM appointments
                WHERE barbershop_id = :barbershopId
                  AND management_token_hash = :tokenHash
                """ + (forUpdate ? " FOR UPDATE" : "");
        List<AppointmentRecord> rows = jdbcTemplate.query(
                sql,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("tokenHash", tokenHash),
                APPOINTMENT_MAPPER);
        return rows.stream().findFirst();
    }

    public Optional<AppointmentRecord> findAppointmentByCodeAndEmail(
            UUID barbershopId,
            String bookingCode,
            String normalizedEmail,
            boolean forUpdate
    ) {
        String sql = """
                SELECT id, barbershop_id, barber_id, service_id, booking_code, status, source,
                       starts_at, ends_at, customer_name, customer_phone, customer_email, notes,
                       service_name_snapshot, service_duration_minutes_snapshot,
                       service_price_minor_snapshot, barber_name_snapshot,
                       cancelled_at, cancelled_by, cancellation_reason, created_at
                FROM appointments
                WHERE barbershop_id = :barbershopId
                  AND UPPER(booking_code) = UPPER(:bookingCode)
                  AND customer_email = :customerEmail
                """ + (forUpdate ? " FOR UPDATE" : "");
        List<AppointmentRecord> rows = jdbcTemplate.query(
                sql,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("bookingCode", bookingCode)
                        .addValue("customerEmail", normalizedEmail),
                APPOINTMENT_MAPPER);
        return rows.stream().findFirst();
    }

    public Optional<AppointmentRecord> findAppointmentById(
            UUID barbershopId,
            UUID appointmentId,
            boolean forUpdate
    ) {
        String sql = """
                SELECT id, barbershop_id, barber_id, service_id, booking_code, status, source,
                       starts_at, ends_at, customer_name, customer_phone, customer_email, notes,
                       service_name_snapshot, service_duration_minutes_snapshot,
                       service_price_minor_snapshot, barber_name_snapshot,
                       cancelled_at, cancelled_by, cancellation_reason, created_at
                FROM appointments
                WHERE barbershop_id = :barbershopId
                  AND id = :appointmentId
                """ + (forUpdate ? " FOR UPDATE" : "");
        List<AppointmentRecord> rows = jdbcTemplate.query(
                sql,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("appointmentId", appointmentId),
                APPOINTMENT_MAPPER);
        return rows.stream().findFirst();
    }

    public int updateAppointmentToCancelled(
            UUID barbershopId,
            UUID appointmentId,
            String cancelledBy,
            String cancellationReason,
            OffsetDateTime now
    ) {
        return jdbcTemplate.update("""
                        UPDATE appointments
                        SET status = 'cancelled',
                            cancelled_at = :now,
                            cancelled_by = :cancelledBy,
                            cancellation_reason = :cancellationReason,
                            updated_at = :now
                        WHERE barbershop_id = :barbershopId
                          AND id = :appointmentId
                          AND status = 'confirmed'
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("appointmentId", appointmentId)
                        .addValue("cancelledBy", cancelledBy)
                        .addValue("cancellationReason", cancellationReason, Types.VARCHAR)
                        .addValue("now", now));
    }

    public int updateAppointmentTerminalStatus(
            UUID barbershopId,
            UUID appointmentId,
            String newStatus,
            OffsetDateTime now
    ) {
        return jdbcTemplate.update("""
                        UPDATE appointments
                        SET status = :newStatus,
                            updated_at = :now
                        WHERE barbershop_id = :barbershopId
                          AND id = :appointmentId
                          AND status = 'confirmed'
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("appointmentId", appointmentId)
                        .addValue("newStatus", newStatus)
                        .addValue("now", now));
    }

    public List<AppointmentRecord> listAppointments(
            UUID barbershopId,
            OffsetDateTime fromStart,
            OffsetDateTime toEndExclusive,
            UUID barberId,
            String status
    ) {
        StringBuilder sql = new StringBuilder("""
                SELECT id, barbershop_id, barber_id, service_id, booking_code, status, source,
                       starts_at, ends_at, customer_name, customer_phone, customer_email, notes,
                       service_name_snapshot, service_duration_minutes_snapshot,
                       service_price_minor_snapshot, barber_name_snapshot,
                       cancelled_at, cancelled_by, cancellation_reason, created_at
                FROM appointments
                WHERE barbershop_id = :barbershopId
                  AND starts_at >= :fromStart
                  AND starts_at < :toEndExclusive
                """);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("barbershopId", barbershopId)
                .addValue("fromStart", fromStart)
                .addValue("toEndExclusive", toEndExclusive);

        if (barberId != null) {
            sql.append(" AND barber_id = :barberId");
            params.addValue("barberId", barberId);
        }
        if (status != null) {
            sql.append(" AND status = :status");
            params.addValue("status", status);
        }
        sql.append(" ORDER BY starts_at ASC, id ASC");

        return jdbcTemplate.query(sql.toString(), params, APPOINTMENT_MAPPER);
    }

    public List<TimeBlockResponse> listTimeBlocks(
            UUID barbershopId,
            OffsetDateTime fromStart,
            OffsetDateTime toEndExclusive,
            UUID barberId,
            boolean barberScopedOnly
    ) {
        StringBuilder sql = new StringBuilder("""
                SELECT b.id, b.barber_id, bb.name AS barber_name,
                       b.starts_at, b.ends_at, b.reason, b.created_at
                FROM barber_time_blocks b
                LEFT JOIN barbershop_barbers bb
                  ON bb.barbershop_id = b.barbershop_id
                 AND bb.id = b.barber_id
                WHERE b.barbershop_id = :barbershopId
                """);
        MapSqlParameterSource params = new MapSqlParameterSource("barbershopId", barbershopId);

        if (barberScopedOnly || barberId != null) {
            sql.append(" AND b.barber_id = :barberId");
            params.addValue("barberId", barberId);
        }
        if (fromStart != null && toEndExclusive != null) {
            sql.append(" AND b.starts_at < :toEndExclusive AND b.ends_at > :fromStart");
            params.addValue("fromStart", fromStart);
            params.addValue("toEndExclusive", toEndExclusive);
        }
        sql.append(" ORDER BY b.starts_at ASC, b.id ASC LIMIT 500");

        return jdbcTemplate.query(sql.toString(), params, (rs, rowNum) -> {
            UUID rowBarberId = rs.getObject("barber_id", UUID.class);
            return new TimeBlockResponse(
                    rs.getObject("id", UUID.class).toString(),
                    rowBarberId == null ? null : rowBarberId.toString(),
                    rs.getString("barber_name"),
                    rs.getObject("starts_at", OffsetDateTime.class),
                    rs.getObject("ends_at", OffsetDateTime.class),
                    rs.getString("reason"),
                    rs.getObject("created_at", OffsetDateTime.class)
            );
        });
    }

    public void insertTimeBlock(
            UUID id,
            UUID barbershopId,
            UUID barberId,
            OffsetDateTime startsAt,
            OffsetDateTime endsAt,
            String reason,
            UUID createdByUserId,
            OffsetDateTime now
    ) {
        jdbcTemplate.update("""
                        INSERT INTO barber_time_blocks (
                            id, barbershop_id, barber_id, starts_at, ends_at,
                            reason, created_by_user_id, created_at
                        ) VALUES (
                            :id, :barbershopId, :barberId, :startsAt, :endsAt,
                            :reason, :createdByUserId, :now
                        )
                        """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("barbershopId", barbershopId)
                        .addValue("barberId", barberId, Types.OTHER)
                        .addValue("startsAt", startsAt)
                        .addValue("endsAt", endsAt)
                        .addValue("reason", reason)
                        .addValue("createdByUserId", createdByUserId, Types.OTHER)
                        .addValue("now", now));
    }

    public Optional<TimeBlockOwnerRecord> findTimeBlockById(UUID barbershopId, UUID blockId) {
        List<TimeBlockOwnerRecord> rows = jdbcTemplate.query("""
                        SELECT id, barber_id
                        FROM barber_time_blocks
                        WHERE barbershop_id = :barbershopId
                          AND id = :blockId
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("blockId", blockId),
                (rs, rowNum) -> new TimeBlockOwnerRecord(
                        rs.getObject("id", UUID.class),
                        rs.getObject("barber_id", UUID.class)
                ));
        return rows.stream().findFirst();
    }

    public int deleteTimeBlock(UUID barbershopId, UUID blockId) {
        return jdbcTemplate.update("""
                        DELETE FROM barber_time_blocks
                        WHERE barbershop_id = :barbershopId
                          AND id = :blockId
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("blockId", blockId));
    }

    public BarbershopReportsResponse.ReportSummary aggregateReportSummary(
            UUID barbershopId,
            OffsetDateTime fromStart,
            OffsetDateTime toEndExclusive
    ) {
        return jdbcTemplate.queryForObject("""
                        SELECT COUNT(*)::bigint AS total_appointments,
                               COUNT(*) FILTER (WHERE status = 'completed')::bigint AS completed_appointments,
                               COUNT(*) FILTER (WHERE status = 'confirmed')::bigint AS confirmed_appointments,
                               COUNT(*) FILTER (WHERE status = 'cancelled')::bigint AS cancelled_appointments,
                               COUNT(*) FILTER (WHERE status = 'no_show')::bigint AS no_show_appointments,
                               COALESCE(SUM(service_price_minor_snapshot) FILTER (WHERE status = 'completed'), 0)::bigint AS realized_revenue_minor,
                               COALESCE(SUM(service_price_minor_snapshot) FILTER (WHERE status = 'confirmed'), 0)::bigint AS projected_revenue_minor
                        FROM appointments
                        WHERE barbershop_id = :barbershopId
                          AND starts_at >= :fromStart
                          AND starts_at < :toEndExclusive
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("fromStart", fromStart)
                        .addValue("toEndExclusive", toEndExclusive),
                (rs, rowNum) -> {
                    long total = rs.getLong("total_appointments");
                    long completed = rs.getLong("completed_appointments");
                    long confirmed = rs.getLong("confirmed_appointments");
                    long cancelled = rs.getLong("cancelled_appointments");
                    long noShow = rs.getLong("no_show_appointments");
                    long realized = rs.getLong("realized_revenue_minor");
                    long projected = rs.getLong("projected_revenue_minor");
                    long averageTicket = completed > 0 ? Math.round((double) realized / completed) : 0L;
                    double attendanceRate = computeAttendanceRate(completed, noShow);
                    return new BarbershopReportsResponse.ReportSummary(
                            total,
                            completed,
                            confirmed,
                            cancelled,
                            noShow,
                            realized,
                            projected,
                            averageTicket,
                            attendanceRate
                    );
                });
    }

    public List<RawServiceReportRow> aggregateTopServices(
            UUID barbershopId,
            OffsetDateTime fromStart,
            OffsetDateTime toEndExclusive
    ) {
        return jdbcTemplate.query("""
                        SELECT a.service_id,
                               COALESCE(MAX(s.name), MAX(a.service_name_snapshot)) AS service_name,
                               COUNT(*) FILTER (WHERE a.status = 'completed')::bigint AS completed_count,
                               COUNT(*)::bigint AS total_count,
                               COALESCE(SUM(a.service_price_minor_snapshot) FILTER (WHERE a.status = 'completed'), 0)::bigint AS revenue_minor
                        FROM appointments a
                        LEFT JOIN barbershop_services s
                          ON s.barbershop_id = a.barbershop_id
                         AND s.id = a.service_id
                        WHERE a.barbershop_id = :barbershopId
                          AND a.starts_at >= :fromStart
                          AND a.starts_at < :toEndExclusive
                        GROUP BY a.service_id
                        ORDER BY completed_count DESC, total_count DESC, revenue_minor DESC, service_name ASC
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("fromStart", fromStart)
                        .addValue("toEndExclusive", toEndExclusive),
                (rs, rowNum) -> new RawServiceReportRow(
                        rs.getObject("service_id", UUID.class).toString(),
                        rs.getString("service_name"),
                        rs.getLong("completed_count"),
                        rs.getLong("total_count"),
                        rs.getLong("revenue_minor")
                ));
    }

    public List<BarbershopReportsResponse.BarberReportItem> aggregateBarberPerformance(
            UUID barbershopId,
            OffsetDateTime fromStart,
            OffsetDateTime toEndExclusive
    ) {
        return jdbcTemplate.query("""
                        SELECT a.barber_id,
                               COALESCE(MAX(b.name), MAX(a.barber_name_snapshot)) AS barber_name,
                               COUNT(*) FILTER (WHERE a.status = 'completed')::bigint AS completed_count,
                               COUNT(*) FILTER (WHERE a.status = 'confirmed')::bigint AS confirmed_count,
                               COUNT(*) FILTER (WHERE a.status = 'cancelled')::bigint AS cancelled_count,
                               COUNT(*) FILTER (WHERE a.status = 'no_show')::bigint AS no_show_count,
                               COALESCE(SUM(a.service_price_minor_snapshot) FILTER (WHERE a.status = 'completed'), 0)::bigint AS revenue_minor
                        FROM appointments a
                        LEFT JOIN barbershop_barbers b
                          ON b.barbershop_id = a.barbershop_id
                         AND b.id = a.barber_id
                        WHERE a.barbershop_id = :barbershopId
                          AND a.starts_at >= :fromStart
                          AND a.starts_at < :toEndExclusive
                        GROUP BY a.barber_id
                        ORDER BY revenue_minor DESC, completed_count DESC, confirmed_count DESC, barber_name ASC
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("fromStart", fromStart)
                        .addValue("toEndExclusive", toEndExclusive),
                (rs, rowNum) -> new BarbershopReportsResponse.BarberReportItem(
                        rs.getObject("barber_id", UUID.class).toString(),
                        rs.getString("barber_name"),
                        rs.getLong("completed_count"),
                        rs.getLong("confirmed_count"),
                        rs.getLong("cancelled_count"),
                        rs.getLong("no_show_count"),
                        rs.getLong("revenue_minor")
                ));
    }

    public Map<LocalDate, BarbershopReportsResponse.DailyReportPoint> aggregateDailySeriesByDate(
            UUID barbershopId,
            OffsetDateTime fromStart,
            OffsetDateTime toEndExclusive,
            String timeZone
    ) {
        Map<LocalDate, BarbershopReportsResponse.DailyReportPoint> byDate = new HashMap<>();
        jdbcTemplate.query("""
                        SELECT (a.starts_at AT TIME ZONE :timeZone)::date AS local_date,
                               COUNT(*) FILTER (WHERE a.status = 'completed')::bigint AS completed_count,
                               COUNT(*) FILTER (WHERE a.status = 'confirmed')::bigint AS confirmed_count,
                               COUNT(*) FILTER (WHERE a.status = 'cancelled')::bigint AS cancelled_count,
                               COUNT(*) FILTER (WHERE a.status = 'no_show')::bigint AS no_show_count,
                               COALESCE(SUM(a.service_price_minor_snapshot) FILTER (WHERE a.status = 'completed'), 0)::bigint AS realized_revenue_minor
                        FROM appointments a
                        WHERE a.barbershop_id = :barbershopId
                          AND a.starts_at >= :fromStart
                          AND a.starts_at < :toEndExclusive
                        GROUP BY local_date
                        ORDER BY local_date ASC
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("fromStart", fromStart)
                        .addValue("toEndExclusive", toEndExclusive)
                        .addValue("timeZone", timeZone),
                rs -> {
                    LocalDate date = rs.getObject("local_date", LocalDate.class);
                    byDate.put(date, new BarbershopReportsResponse.DailyReportPoint(
                            date,
                            rs.getLong("completed_count"),
                            rs.getLong("confirmed_count"),
                            rs.getLong("cancelled_count"),
                            rs.getLong("no_show_count"),
                            rs.getLong("realized_revenue_minor")
                    ));
                });
        return byDate;
    }

    public List<DueReminderRecord> findDueAppointmentsForReminder(OffsetDateTime now) {
        return jdbcTemplate.query("""
                        SELECT a.id, a.barbershop_id, b.owner_user_id, b.name AS barbershop_name,
                               b.slug AS barbershop_slug, b.status AS barbershop_status,
                               a.booking_code, a.starts_at, a.service_name_snapshot,
                               a.barber_name_snapshot, a.customer_name,
                               a.customer_phone, a.customer_email,
                               b.cancellation_deadline_hours
                        FROM appointments a
                        JOIN barbershops b ON b.id = a.barbershop_id
                        WHERE a.status = 'confirmed'
                          AND b.status = 'active'
                          AND b.reminder_enabled = TRUE
                          AND a.starts_at > :now
                          AND a.starts_at <= :now + (b.reminder_hours_before * INTERVAL '1 hour')
                          AND NOT (
                              EXISTS (
                                  SELECT 1
                                  FROM notification_deliveries nd
                                  WHERE nd.appointment_id = a.id
                                    AND nd.event_type = 'BOOKING_REMINDER'
                                    AND nd.channel = 'EMAIL'
                              )
                              AND EXISTS (
                                  SELECT 1
                                  FROM notification_deliveries nd
                                  WHERE nd.appointment_id = a.id
                                    AND nd.event_type = 'BOOKING_REMINDER'
                                    AND nd.channel = 'WHATSAPP'
                              )
                          )
                        ORDER BY a.starts_at ASC, a.id ASC
                        LIMIT 200
                        """,
                new MapSqlParameterSource("now", now),
                (rs, rowNum) -> new DueReminderRecord(
                        rs.getObject("id", UUID.class),
                        rs.getObject("barbershop_id", UUID.class),
                        rs.getObject("owner_user_id", UUID.class),
                        rs.getString("barbershop_name"),
                        rs.getString("barbershop_slug"),
                        rs.getString("barbershop_status"),
                        rs.getString("booking_code"),
                        rs.getObject("starts_at", OffsetDateTime.class),
                        rs.getString("service_name_snapshot"),
                        rs.getString("barber_name_snapshot"),
                        rs.getString("customer_name"),
                        rs.getString("customer_phone"),
                        rs.getString("customer_email"),
                        rs.getInt("cancellation_deadline_hours")
                ));
    }

    private static double computeAttendanceRate(long completed, long noShow) {
        long denominator = completed + noShow;
        if (denominator <= 0) {
            return 0.0;
        }
        return Math.round((completed * 1000.0) / denominator) / 10.0;
    }

    public record ShopSchedulingConfig(
            UUID id,
            UUID ownerUserId,
            String name,
            String slug,
            String phone,
            String status,
            int bookingSlotIntervalMinutes,
            int minBookingNoticeMinutes,
            int maxBookingAdvanceDays,
            int cancellationDeadlineHours,
            boolean reminderEnabled,
            int reminderHoursBefore
    ) {
    }

    public record ServiceSummaryRecord(
            UUID id,
            String name,
            int durationMinutes,
            long priceMinor,
            boolean active
    ) {
    }

    public record BarberSummaryRecord(
            UUID id,
            String name,
            boolean active,
            boolean allServices,
            boolean usesBarbershopHours,
            int displayOrder
    ) {
    }

    public record DayHoursRecord(
            int dayOfWeek,
            boolean isOpen,
            LocalTime openTime,
            LocalTime closeTime,
            LocalTime breakStartTime,
            LocalTime breakEndTime
    ) {
    }

    public record OccupiedInterval(
            UUID barberId,
            OffsetDateTime startsAt,
            OffsetDateTime endsAt
    ) {
    }

    public record AppointmentRecord(
            UUID id,
            UUID barbershopId,
            UUID barberId,
            UUID serviceId,
            String bookingCode,
            String status,
            String source,
            OffsetDateTime startsAt,
            OffsetDateTime endsAt,
            String customerName,
            String customerPhone,
            String customerEmail,
            String notes,
            String serviceNameSnapshot,
            int serviceDurationMinutesSnapshot,
            long servicePriceMinorSnapshot,
            String barberNameSnapshot,
            OffsetDateTime cancelledAt,
            String cancelledBy,
            String cancellationReason,
            OffsetDateTime createdAt
    ) {
    }

    public record TimeBlockOwnerRecord(
            UUID id,
            UUID barberId
    ) {
    }

    public record RawServiceReportRow(
            String serviceId,
            String serviceName,
            long completedCount,
            long totalCount,
            long revenueMinor
    ) {
    }

    public record DueReminderRecord(
            UUID appointmentId,
            UUID barbershopId,
            UUID ownerUserId,
            String barbershopName,
            String barbershopSlug,
            String barbershopStatus,
            String bookingCode,
            OffsetDateTime startsAt,
            String serviceName,
            String barberName,
            String customerName,
            String customerPhone,
            String customerEmail,
            int cancellationDeadlineHours
    ) {
    }
}
