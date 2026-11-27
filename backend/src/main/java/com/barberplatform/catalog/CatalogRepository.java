package com.barberplatform.catalog;

import com.barberplatform.catalog.api.BusinessHourDayDto;
import com.barberplatform.catalog.api.ServiceItemResponse;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Repository
public class CatalogRepository {

    private static final RowMapper<ServiceItemResponse> SERVICE_MAPPER = (rs, rowNum) -> new ServiceItemResponse(
            rs.getObject("id", UUID.class).toString(),
            rs.getString("name"),
            rs.getString("description"),
            rs.getInt("duration_minutes"),
            rs.getLong("price_minor"),
            rs.getBoolean("active"),
            rs.getInt("display_order")
    );

    private static final RowMapper<BarberRecord> BARBER_MAPPER = (rs, rowNum) -> new BarberRecord(
            rs.getObject("id", UUID.class),
            rs.getString("name"),
            rs.getString("role_title"),
            rs.getString("bio"),
            rs.getString("phone"),
            rs.getBoolean("active"),
            rs.getBoolean("all_services"),
            rs.getBoolean("uses_barbershop_hours"),
            rs.getInt("display_order"),
            rs.getObject("avatar_asset_id", UUID.class)
    );

    private static final RowMapper<BusinessHourDayDto> BUSINESS_HOUR_MAPPER = (rs, rowNum) -> new BusinessHourDayDto(
            rs.getInt("day_of_week"),
            rs.getBoolean("is_open"),
            BusinessHoursValidator.formatTime(rs.getObject("open_time", LocalTime.class)),
            BusinessHoursValidator.formatTime(rs.getObject("close_time", LocalTime.class)),
            BusinessHoursValidator.formatTime(rs.getObject("break_start_time", LocalTime.class)),
            BusinessHoursValidator.formatTime(rs.getObject("break_end_time", LocalTime.class))
    );

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public CatalogRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<PublicBarbershopRecord> findPublicBarbershopBySlug(String slug) {
        List<PublicBarbershopRecord> rows = jdbcTemplate.query("""
                        SELECT id, owner_user_id, name, slug, description, address_line, neighborhood,
                               city, state, phone, instagram_handle, accent_color, status,
                               logo_asset_id, booking_slot_interval_minutes, min_booking_notice_minutes,
                               max_booking_advance_days, cancellation_deadline_hours,
                               reminder_enabled, reminder_hours_before
                        FROM barbershops
                        WHERE LOWER(slug) = LOWER(:slug)
                        """,
                new MapSqlParameterSource("slug", slug),
                (rs, rowNum) -> new PublicBarbershopRecord(
                        rs.getObject("id", UUID.class),
                        rs.getObject("owner_user_id", UUID.class),
                        rs.getString("name"),
                        rs.getString("slug"),
                        rs.getString("description"),
                        rs.getString("address_line"),
                        rs.getString("neighborhood"),
                        rs.getString("city"),
                        rs.getString("state"),
                        rs.getString("phone"),
                        rs.getString("instagram_handle"),
                        rs.getString("accent_color"),
                        rs.getString("status"),
                        rs.getObject("logo_asset_id", UUID.class),
                        rs.getInt("booking_slot_interval_minutes"),
                        rs.getInt("min_booking_notice_minutes"),
                        rs.getInt("max_booking_advance_days"),
                        rs.getInt("cancellation_deadline_hours"),
                        rs.getBoolean("reminder_enabled"),
                        rs.getInt("reminder_hours_before")
                ));
        return rows.stream().findFirst();
    }

    public boolean hasActiveSubscriptionForBarbershop(UUID barbershopId) {
        Boolean exists = jdbcTemplate.queryForObject("""
                        SELECT EXISTS (
                            SELECT 1
                            FROM subscriptions
                            WHERE barbershop_id = :barbershopId
                              AND status = 'active'
                        )
                        """,
                new MapSqlParameterSource("barbershopId", barbershopId),
                Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    public List<ServiceItemResponse> findServicesByBarbershop(UUID barbershopId, boolean activeOnly) {
        String sql = """
                SELECT id, name, description, duration_minutes, price_minor, active, display_order
                FROM barbershop_services
                WHERE barbershop_id = :barbershopId
                """
                + (activeOnly ? " AND active = TRUE " : "")
                + " ORDER BY display_order ASC, LOWER(name) ASC, id ASC";
        return jdbcTemplate.query(
                sql,
                new MapSqlParameterSource("barbershopId", barbershopId),
                SERVICE_MAPPER
        );
    }

    public Optional<ServiceItemResponse> findServiceByIdAndBarbershopId(UUID barbershopId, UUID serviceId) {
        List<ServiceItemResponse> rows = jdbcTemplate.query("""
                        SELECT id, name, description, duration_minutes, price_minor, active, display_order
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

    public boolean hasAppointmentsForService(UUID barbershopId, UUID serviceId) {
        Boolean exists = jdbcTemplate.queryForObject("""
                        SELECT EXISTS (
                            SELECT 1
                            FROM appointments
                            WHERE barbershop_id = :barbershopId
                              AND service_id = :serviceId
                        )
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("serviceId", serviceId),
                Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    public boolean hasAppointmentsForBarber(UUID barbershopId, UUID barberId) {
        Boolean exists = jdbcTemplate.queryForObject("""
                        SELECT EXISTS (
                            SELECT 1
                            FROM appointments
                            WHERE barbershop_id = :barbershopId
                              AND barber_id = :barberId
                        )
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("barberId", barberId),
                Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    public int nextServiceDisplayOrder(UUID barbershopId) {
        Integer next = jdbcTemplate.queryForObject("""
                        SELECT COALESCE(MAX(display_order), -1) + 1
                        FROM barbershop_services
                        WHERE barbershop_id = :barbershopId
                        """,
                new MapSqlParameterSource("barbershopId", barbershopId),
                Integer.class);
        return next == null ? 0 : next;
    }

    public void insertService(
            UUID id,
            UUID barbershopId,
            String name,
            String description,
            int durationMinutes,
            long priceMinor,
            boolean active,
            int displayOrder,
            OffsetDateTime now
    ) {
        jdbcTemplate.update("""
                        INSERT INTO barbershop_services (
                            id, barbershop_id, name, description, duration_minutes, price_minor,
                            active, display_order, created_at, updated_at
                        ) VALUES (
                            :id, :barbershopId, :name, :description, :durationMinutes, :priceMinor,
                            :active, :displayOrder, :now, :now
                        )
                        """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("barbershopId", barbershopId)
                        .addValue("name", name)
                        .addValue("description", description, Types.VARCHAR)
                        .addValue("durationMinutes", durationMinutes)
                        .addValue("priceMinor", priceMinor)
                        .addValue("active", active)
                        .addValue("displayOrder", displayOrder)
                        .addValue("now", now));
    }

    public int updateService(
            UUID id,
            UUID barbershopId,
            String name,
            String description,
            int durationMinutes,
            long priceMinor,
            boolean active,
            OffsetDateTime now
    ) {
        return jdbcTemplate.update("""
                        UPDATE barbershop_services
                        SET name = :name,
                            description = :description,
                            duration_minutes = :durationMinutes,
                            price_minor = :priceMinor,
                            active = :active,
                            updated_at = :now
                        WHERE id = :id
                          AND barbershop_id = :barbershopId
                        """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("barbershopId", barbershopId)
                        .addValue("name", name)
                        .addValue("description", description, Types.VARCHAR)
                        .addValue("durationMinutes", durationMinutes)
                        .addValue("priceMinor", priceMinor)
                        .addValue("active", active)
                        .addValue("now", now));
    }

    public int deleteService(UUID barbershopId, UUID serviceId) {
        return jdbcTemplate.update("""
                        DELETE FROM barbershop_services
                        WHERE id = :serviceId
                          AND barbershop_id = :barbershopId
                        """,
                new MapSqlParameterSource()
                        .addValue("serviceId", serviceId)
                        .addValue("barbershopId", barbershopId));
    }

    public Set<UUID> findExistingServiceIdsForBarbershop(UUID barbershopId, Collection<UUID> serviceIds) {
        if (serviceIds.isEmpty()) {
            return Set.of();
        }
        List<UUID> found = jdbcTemplate.query("""
                        SELECT id
                        FROM barbershop_services
                        WHERE barbershop_id = :barbershopId
                          AND id IN (:serviceIds)
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("serviceIds", serviceIds),
                (rs, rowNum) -> rs.getObject("id", UUID.class));
        return new HashSet<>(found);
    }

    public List<BarberRecord> findBarbersByBarbershop(UUID barbershopId, boolean activeOnly) {
        String sql = """
                SELECT id, name, role_title, bio, phone, active,
                       all_services, uses_barbershop_hours, display_order, avatar_asset_id
                FROM barbershop_barbers
                WHERE barbershop_id = :barbershopId
                """
                + (activeOnly ? " AND active = TRUE " : "")
                + " ORDER BY display_order ASC, LOWER(name) ASC, id ASC";
        return jdbcTemplate.query(
                sql,
                new MapSqlParameterSource("barbershopId", barbershopId),
                BARBER_MAPPER
        );
    }

    public Optional<BarberRecord> findBarberByIdAndBarbershopId(UUID barbershopId, UUID barberId) {
        List<BarberRecord> rows = jdbcTemplate.query("""
                        SELECT id, name, role_title, bio, phone, active,
                               all_services, uses_barbershop_hours, display_order, avatar_asset_id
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

    public int nextBarberDisplayOrder(UUID barbershopId) {
        Integer next = jdbcTemplate.queryForObject("""
                        SELECT COALESCE(MAX(display_order), -1) + 1
                        FROM barbershop_barbers
                        WHERE barbershop_id = :barbershopId
                        """,
                new MapSqlParameterSource("barbershopId", barbershopId),
                Integer.class);
        return next == null ? 0 : next;
    }

    public void insertBarber(
            UUID id,
            UUID barbershopId,
            String name,
            String roleTitle,
            String bio,
            String phone,
            boolean active,
            boolean allServices,
            boolean usesBarbershopHours,
            int displayOrder,
            OffsetDateTime now
    ) {
        jdbcTemplate.update("""
                        INSERT INTO barbershop_barbers (
                            id, barbershop_id, name, role_title, bio, phone, active,
                            all_services, uses_barbershop_hours, display_order, created_at, updated_at
                        ) VALUES (
                            :id, :barbershopId, :name, :roleTitle, :bio, :phone, :active,
                            :allServices, :usesBarbershopHours, :displayOrder, :now, :now
                        )
                        """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("barbershopId", barbershopId)
                        .addValue("name", name)
                        .addValue("roleTitle", roleTitle, Types.VARCHAR)
                        .addValue("bio", bio, Types.VARCHAR)
                        .addValue("phone", phone, Types.VARCHAR)
                        .addValue("active", active)
                        .addValue("allServices", allServices)
                        .addValue("usesBarbershopHours", usesBarbershopHours)
                        .addValue("displayOrder", displayOrder)
                        .addValue("now", now));
    }

    public int updateBarber(
            UUID id,
            UUID barbershopId,
            String name,
            String roleTitle,
            String bio,
            String phone,
            boolean active,
            boolean allServices,
            boolean usesBarbershopHours,
            OffsetDateTime now
    ) {
        return jdbcTemplate.update("""
                        UPDATE barbershop_barbers
                        SET name = :name,
                            role_title = :roleTitle,
                            bio = :bio,
                            phone = :phone,
                            active = :active,
                            all_services = :allServices,
                            uses_barbershop_hours = :usesBarbershopHours,
                            updated_at = :now
                        WHERE id = :id
                          AND barbershop_id = :barbershopId
                        """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("barbershopId", barbershopId)
                        .addValue("name", name)
                        .addValue("roleTitle", roleTitle, Types.VARCHAR)
                        .addValue("bio", bio, Types.VARCHAR)
                        .addValue("phone", phone, Types.VARCHAR)
                        .addValue("active", active)
                        .addValue("allServices", allServices)
                        .addValue("usesBarbershopHours", usesBarbershopHours)
                        .addValue("now", now));
    }

    public int deleteBarber(UUID barbershopId, UUID barberId) {
        return jdbcTemplate.update("""
                        DELETE FROM barbershop_barbers
                        WHERE id = :barberId
                          AND barbershop_id = :barbershopId
                        """,
                new MapSqlParameterSource()
                        .addValue("barberId", barberId)
                        .addValue("barbershopId", barbershopId));
    }

    public Map<UUID, List<String>> findBarberServiceIdsByBarbershop(UUID barbershopId, boolean activeServicesOnly) {
        String sql = """
                SELECT bs.barber_id, bs.service_id
                FROM barber_services bs
                JOIN barbershop_services s
                  ON s.barbershop_id = bs.barbershop_id
                 AND s.id = bs.service_id
                WHERE bs.barbershop_id = :barbershopId
                """
                + (activeServicesOnly ? " AND s.active = TRUE " : "")
                + " ORDER BY s.display_order ASC, LOWER(s.name) ASC, s.id ASC";

        Map<UUID, List<String>> result = new HashMap<>();
        jdbcTemplate.query(
                sql,
                new MapSqlParameterSource("barbershopId", barbershopId),
                rs -> {
                    UUID barberId = rs.getObject("barber_id", UUID.class);
                    UUID serviceId = rs.getObject("service_id", UUID.class);
                    result.computeIfAbsent(barberId, ignored -> new ArrayList<>()).add(serviceId.toString());
                }
        );
        return result;
    }

    public List<String> findBarberServiceIdsForBarber(UUID barbershopId, UUID barberId) {
        return jdbcTemplate.query("""
                        SELECT bs.service_id
                        FROM barber_services bs
                        JOIN barbershop_services s
                          ON s.barbershop_id = bs.barbershop_id
                         AND s.id = bs.service_id
                        WHERE bs.barbershop_id = :barbershopId
                          AND bs.barber_id = :barberId
                        ORDER BY s.display_order ASC, LOWER(s.name) ASC, s.id ASC
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("barberId", barberId),
                (rs, rowNum) -> rs.getObject("service_id", UUID.class).toString());
    }

    public void replaceBarberServices(UUID barbershopId, UUID barberId, List<UUID> serviceIds) {
        jdbcTemplate.update("""
                        DELETE FROM barber_services
                        WHERE barbershop_id = :barbershopId
                          AND barber_id = :barberId
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("barberId", barberId));

        if (serviceIds.isEmpty()) {
            return;
        }

        SqlParameterSource[] batch = serviceIds.stream()
                .map(serviceId -> new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("barberId", barberId)
                        .addValue("serviceId", serviceId))
                .toArray(SqlParameterSource[]::new);

        jdbcTemplate.batchUpdate("""
                INSERT INTO barber_services (barbershop_id, barber_id, service_id)
                VALUES (:barbershopId, :barberId, :serviceId)
                """, batch);
    }

    public List<BusinessHourDayDto> findBarbershopHours(UUID barbershopId) {
        return jdbcTemplate.query("""
                        SELECT day_of_week, is_open, open_time, close_time, break_start_time, break_end_time
                        FROM barbershop_business_hours
                        WHERE barbershop_id = :barbershopId
                        ORDER BY day_of_week ASC
                        """,
                new MapSqlParameterSource("barbershopId", barbershopId),
                BUSINESS_HOUR_MAPPER);
    }

    public void replaceBarbershopHours(
            UUID barbershopId,
            List<BusinessHoursValidator.ValidatedBusinessHourDay> days
    ) {
        jdbcTemplate.update("""
                        DELETE FROM barbershop_business_hours
                        WHERE barbershop_id = :barbershopId
                        """,
                new MapSqlParameterSource("barbershopId", barbershopId));

        if (days.isEmpty()) {
            return;
        }

        SqlParameterSource[] batch = days.stream()
                .map(day -> hourParameters(day).addValue("barbershopId", barbershopId))
                .toArray(SqlParameterSource[]::new);

        jdbcTemplate.batchUpdate("""
                INSERT INTO barbershop_business_hours (
                    barbershop_id, day_of_week, is_open, open_time, close_time, break_start_time, break_end_time
                ) VALUES (
                    :barbershopId, :dayOfWeek, :isOpen, :openTime, :closeTime, :breakStartTime, :breakEndTime
                )
                """, batch);
    }

    public Map<UUID, List<BusinessHourDayDto>> findBarberHoursByBarbershop(UUID barbershopId) {
        Map<UUID, List<BusinessHourDayDto>> result = new HashMap<>();
        jdbcTemplate.query("""
                        SELECT barber_id, day_of_week, is_open, open_time, close_time, break_start_time, break_end_time
                        FROM barber_business_hours
                        WHERE barbershop_id = :barbershopId
                        ORDER BY day_of_week ASC
                        """,
                new MapSqlParameterSource("barbershopId", barbershopId),
                rs -> {
                    UUID barberId = rs.getObject("barber_id", UUID.class);
                    result.computeIfAbsent(barberId, ignored -> new ArrayList<>())
                            .add(BUSINESS_HOUR_MAPPER.mapRow(rs, 0));
                });
        return result;
    }

    public void replaceBarberHours(
            UUID barbershopId,
            UUID barberId,
            List<BusinessHoursValidator.ValidatedBusinessHourDay> days
    ) {
        jdbcTemplate.update("""
                        DELETE FROM barber_business_hours
                        WHERE barbershop_id = :barbershopId
                          AND barber_id = :barberId
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("barberId", barberId));

        if (days.isEmpty()) {
            return;
        }

        SqlParameterSource[] batch = days.stream()
                .map(day -> hourParameters(day)
                        .addValue("barbershopId", barbershopId)
                        .addValue("barberId", barberId))
                .toArray(SqlParameterSource[]::new);

        jdbcTemplate.batchUpdate("""
                INSERT INTO barber_business_hours (
                    barbershop_id, barber_id, day_of_week, is_open, open_time, close_time, break_start_time, break_end_time
                ) VALUES (
                    :barbershopId, :barberId, :dayOfWeek, :isOpen, :openTime, :closeTime, :breakStartTime, :breakEndTime
                )
                """, batch);
    }

    private static MapSqlParameterSource hourParameters(BusinessHoursValidator.ValidatedBusinessHourDay day) {
        return new MapSqlParameterSource()
                .addValue("dayOfWeek", day.dayOfWeek(), Types.SMALLINT)
                .addValue("isOpen", day.isOpen())
                .addValue("openTime", day.openTime(), Types.TIME)
                .addValue("closeTime", day.closeTime(), Types.TIME)
                .addValue("breakStartTime", day.breakStartTime(), Types.TIME)
                .addValue("breakEndTime", day.breakEndTime(), Types.TIME);
    }

    public record PublicBarbershopRecord(
            UUID id,
            UUID ownerUserId,
            String name,
            String slug,
            String description,
            String addressLine,
            String neighborhood,
            String city,
            String state,
            String phone,
            String instagramHandle,
            String accentColor,
            String status,
            UUID logoAssetId,
            int bookingSlotIntervalMinutes,
            int minBookingNoticeMinutes,
            int maxBookingAdvanceDays,
            int cancellationDeadlineHours,
            boolean reminderEnabled,
            int reminderHoursBefore
    ) {
        public String logoUrl() {
            return logoAssetId == null ? null : "/api/public/media/" + logoAssetId;
        }
    }

    public record BarberRecord(
            UUID id,
            String name,
            String roleTitle,
            String bio,
            String phone,
            boolean active,
            boolean allServices,
            boolean usesBarbershopHours,
            int displayOrder,
            UUID avatarAssetId
    ) {
        public String avatarUrl() {
            return avatarAssetId == null ? null : "/api/public/media/" + avatarAssetId;
        }
    }
}
