package com.barberplatform.platform;

import com.barberplatform.platform.api.AuditLogRow;
import com.barberplatform.platform.api.BarbershopRow;
import com.barberplatform.platform.api.InvoiceRow;
import com.barberplatform.platform.api.OverviewResponse;
import com.barberplatform.platform.api.PageResponse;
import com.barberplatform.platform.api.SubscriptionRow;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class PlatformReadRepository {

    private static final String BARBERSHOP_BASE = """
            FROM barbershops b
            LEFT JOIN LATERAL (
                SELECT s.plan_name, s.status, s.amount_minor, s.next_due_date
                FROM subscriptions s
                WHERE s.barbershop_id = b.id
                ORDER BY s.created_at DESC, s.id DESC
                LIMIT 1
            ) latest_subscription ON TRUE
            WHERE (:pattern = ''
                OR b.name ILIKE :pattern ESCAPE '\\'
                OR COALESCE(b.city, '') ILIKE :pattern ESCAPE '\\'
                OR COALESCE(b.state, '') ILIKE :pattern ESCAPE '\\')
              AND (
                :filter = 'all'
                OR (:filter = 'active' AND b.status = 'active')
                OR (:filter = 'overdue' AND EXISTS (
                    SELECT 1 FROM invoices i
                    WHERE i.barbershop_id = b.id
                      AND i.status = 'open'
                      AND i.balance_minor > 0
                      AND i.due_date < :asOfDate
                ))
                OR (:filter = 'cancelled' AND latest_subscription.status = 'cancelled')
              )
            """;

    private static final String INVOICE_SELECT = """
            SELECT i.id, i.barbershop_id, b.name AS barbershop_name,
                   i.amount_minor, i.balance_minor, i.due_date, i.status,
                   (i.status = 'open' AND i.balance_minor > 0 AND i.due_date < :asOfDate) AS overdue
            FROM invoices i
            JOIN barbershops b ON b.id = i.barbershop_id
            """;

    private static final RowMapper<BarbershopRow> BARBERSHOP_ROW_MAPPER = (resultSet, rowNumber) ->
            new BarbershopRow(
                    resultSet.getObject("id", UUID.class).toString(),
                    resultSet.getString("name"),
                    resultSet.getString("city"),
                    resultSet.getString("state"),
                    resultSet.getString("status"),
                    resultSet.getString("plan_name"),
                    resultSet.getString("subscription_status"),
                    resultSet.getObject("next_due_date", LocalDate.class),
                    resultSet.getObject("amount_minor", Long.class),
                    resultSet.getBoolean("has_overdue_invoice")
            );

    private static final RowMapper<SubscriptionRow> SUBSCRIPTION_ROW_MAPPER = (resultSet, rowNumber) ->
            new SubscriptionRow(
                    resultSet.getObject("id", UUID.class).toString(),
                    resultSet.getObject("barbershop_id", UUID.class).toString(),
                    resultSet.getString("barbershop_name"),
                    resultSet.getString("plan_name"),
                    resultSet.getLong("amount_minor"),
                    resultSet.getString("status"),
                    resultSet.getObject("next_due_date", LocalDate.class)
            );

    private static final RowMapper<InvoiceRow> INVOICE_ROW_MAPPER = (resultSet, rowNumber) ->
            new InvoiceRow(
                    resultSet.getObject("id", UUID.class).toString(),
                    resultSet.getObject("barbershop_id", UUID.class).toString(),
                    resultSet.getString("barbershop_name"),
                    resultSet.getLong("amount_minor"),
                    resultSet.getLong("balance_minor"),
                    resultSet.getObject("due_date", LocalDate.class),
                    resultSet.getString("status"),
                    resultSet.getBoolean("overdue")
            );

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public PlatformReadRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public long monthlyRecurringRevenueMinor() {
        return jdbcTemplate.queryForObject("""
                SELECT COALESCE(SUM(amount_minor), 0)::bigint
                FROM subscriptions
                WHERE status = 'active'
                """, Map.of(), Long.class);
    }

    public void insertDailySnapshot(LocalDate businessDate, long revenueMinor) {
        jdbcTemplate.update("""
                INSERT INTO daily_platform_snapshots (
                    business_date, monthly_recurring_revenue_minor
                ) VALUES (:businessDate, :revenueMinor)
                ON CONFLICT (business_date) DO NOTHING
                """, new MapSqlParameterSource()
                .addValue("businessDate", businessDate)
                .addValue("revenueMinor", revenueMinor));
    }

    public void insertDailySnapshots(List<LocalDate> businessDates, long revenueMinor) {
        if (businessDates.isEmpty()) {
            return;
        }
        SqlParameterSource[] batch = businessDates.stream()
                .map(date -> new MapSqlParameterSource()
                        .addValue("businessDate", date)
                        .addValue("revenueMinor", revenueMinor))
                .toArray(SqlParameterSource[]::new);
        jdbcTemplate.batchUpdate("""
                INSERT INTO daily_platform_snapshots (
                    business_date, monthly_recurring_revenue_minor
                ) VALUES (:businessDate, :revenueMinor)
                ON CONFLICT (business_date) DO NOTHING
                """, batch);
    }

    public Optional<OverviewResponse.DailyHistoryPoint> latestDailySnapshot() {
        List<OverviewResponse.DailyHistoryPoint> rows = jdbcTemplate.query("""
                        SELECT business_date, monthly_recurring_revenue_minor
                        FROM daily_platform_snapshots
                        ORDER BY business_date DESC
                        LIMIT 1
                        """,
                Map.of(),
                (resultSet, rowNumber) -> new OverviewResponse.DailyHistoryPoint(
                        resultSet.getObject("business_date", LocalDate.class),
                        resultSet.getLong("monthly_recurring_revenue_minor")
                ));
        return rows.stream().findFirst();
    }

    public Optional<Snapshot> latestMonthlySnapshotBefore(YearMonth monthExclusive) {
        List<Snapshot> rows = jdbcTemplate.query("""
                        SELECT period_month, monthly_recurring_revenue_minor, active_barbershops
                        FROM monthly_platform_snapshots
                        WHERE period_month < :monthStart
                        ORDER BY period_month DESC
                        LIMIT 1
                        """,
                new MapSqlParameterSource("monthStart", monthExclusive.atDay(1)),
                (resultSet, rowNumber) -> new Snapshot(
                        YearMonth.from(resultSet.getObject("period_month", LocalDate.class)),
                        resultSet.getLong("monthly_recurring_revenue_minor"),
                        resultSet.getLong("active_barbershops")
                ));
        return rows.stream().findFirst();
    }

    public Optional<YearMonth> earliestMonthlySnapshotMonth() {
        LocalDate earliest = jdbcTemplate.queryForObject(
                "SELECT MIN(period_month) FROM monthly_platform_snapshots",
                Map.of(),
                LocalDate.class
        );
        return Optional.ofNullable(earliest).map(YearMonth::from);
    }

    public Optional<LocalDate> earliestDailySnapshotDate() {
        LocalDate earliest = jdbcTemplate.queryForObject(
                "SELECT MIN(business_date) FROM daily_platform_snapshots",
                Map.of(),
                LocalDate.class
        );
        return Optional.ofNullable(earliest);
    }

    public void insertMonthlySnapshotIfAbsent(
            YearMonth periodMonth,
            long monthlyRecurringRevenueMinor,
            long activeBarbershops
    ) {
        jdbcTemplate.update("""
                INSERT INTO monthly_platform_snapshots (
                    period_month, monthly_recurring_revenue_minor, active_barbershops
                ) VALUES (:periodMonth, :revenueMinor, :activeBarbershops)
                ON CONFLICT (period_month) DO NOTHING
                """, new MapSqlParameterSource()
                .addValue("periodMonth", periodMonth.atDay(1))
                .addValue("revenueMinor", monthlyRecurringRevenueMinor)
                .addValue("activeBarbershops", activeBarbershops));
    }

    public int deleteDailySnapshotsBefore(LocalDate firstRetainedDate) {
        return jdbcTemplate.update("""
                DELETE FROM daily_platform_snapshots
                WHERE business_date < :firstRetainedDate
                """, new MapSqlParameterSource("firstRetainedDate", firstRetainedDate));
    }

    public long activeBarbershops() {
        return jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM barbershops
                WHERE status = 'active'
                """, Map.of(), Long.class);
    }

    public long activeSubscriptions() {
        return jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM subscriptions
                WHERE status = 'active'
                """, Map.of(), Long.class);
    }

    public OverdueTotals overdueTotals(LocalDate asOfDate) {
        return jdbcTemplate.queryForObject("""
                SELECT COALESCE(SUM(balance_minor), 0)::bigint AS amount_minor, COUNT(*) AS invoice_count
                FROM invoices
                WHERE status = 'open'
                  AND balance_minor > 0
                  AND due_date < :asOfDate
                """, new MapSqlParameterSource("asOfDate", asOfDate),
                (resultSet, rowNumber) -> new OverdueTotals(
                        resultSet.getLong("amount_minor"),
                        resultSet.getLong("invoice_count")
                ));
    }

    public List<Snapshot> snapshots(YearMonth firstMonth, YearMonth lastMonth) {
        LocalDate firstDate = firstMonth.atDay(1);
        LocalDate lastDate = lastMonth.atDay(1);
        return jdbcTemplate.query("""
                        SELECT period_month, monthly_recurring_revenue_minor, active_barbershops
                        FROM monthly_platform_snapshots
                        WHERE period_month BETWEEN :firstDate AND :lastDate
                        ORDER BY period_month
                        """,
                new MapSqlParameterSource()
                        .addValue("firstDate", firstDate)
                        .addValue("lastDate", lastDate),
                (resultSet, rowNumber) -> new Snapshot(
                        YearMonth.from(resultSet.getObject("period_month", LocalDate.class)),
                        resultSet.getLong("monthly_recurring_revenue_minor"),
                        resultSet.getLong("active_barbershops")
                ));
    }

    public List<OverviewResponse.DailyHistoryPoint> dailySnapshots(
            LocalDate firstDate,
            LocalDate lastDate
    ) {
        if (lastDate.isBefore(firstDate)) {
            return List.of();
        }
        return jdbcTemplate.query("""
                        SELECT business_date, monthly_recurring_revenue_minor
                        FROM daily_platform_snapshots
                        WHERE business_date BETWEEN :firstDate AND :lastDate
                        ORDER BY business_date
                        """,
                new MapSqlParameterSource()
                        .addValue("firstDate", firstDate)
                        .addValue("lastDate", lastDate),
                (resultSet, rowNumber) -> new OverviewResponse.DailyHistoryPoint(
                        resultSet.getObject("business_date", LocalDate.class),
                        resultSet.getLong("monthly_recurring_revenue_minor")
                ));
    }

    public List<OverviewResponse.OverdueInvoiceSummary> overdueInvoices(LocalDate asOfDate, int limit) {
        return jdbcTemplate.query("""
                        SELECT i.id, i.barbershop_id, b.name AS barbershop_name,
                               i.balance_minor AS amount_minor, i.due_date
                        FROM invoices i
                        JOIN barbershops b ON b.id = i.barbershop_id
                        WHERE i.status = 'open'
                          AND i.balance_minor > 0
                          AND i.due_date < :asOfDate
                        ORDER BY i.due_date ASC, i.id ASC
                        LIMIT :limit
                        """,
                new MapSqlParameterSource()
                        .addValue("asOfDate", asOfDate)
                        .addValue("limit", limit),
                (resultSet, rowNumber) -> new OverviewResponse.OverdueInvoiceSummary(
                        resultSet.getObject("id", UUID.class).toString(),
                        resultSet.getObject("barbershop_id", UUID.class).toString(),
                        resultSet.getString("barbershop_name"),
                        resultSet.getLong("amount_minor"),
                        resultSet.getObject("due_date", LocalDate.class),
                        java.time.temporal.ChronoUnit.DAYS.between(
                                resultSet.getObject("due_date", LocalDate.class), asOfDate
                        )
                ));
    }

    public PageResponse<BarbershopRow> barbershops(
            String pattern,
            BarbershopFilter filter,
            LocalDate asOfDate,
            int page,
            int size,
            long offset
    ) {
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("pattern", pattern)
                .addValue("filter", filter.parameterValue())
                .addValue("asOfDate", asOfDate);
        long total = jdbcTemplate.queryForObject("SELECT COUNT(*) " + BARBERSHOP_BASE, parameters, Long.class);

        String sql = """
                SELECT b.id, b.name, b.city, b.state, b.status,
                       latest_subscription.plan_name,
                       latest_subscription.status AS subscription_status,
                       latest_subscription.next_due_date,
                       latest_subscription.amount_minor,
                       EXISTS (
                           SELECT 1 FROM invoices i
                           WHERE i.barbershop_id = b.id
                             AND i.status = 'open'
                             AND i.balance_minor > 0
                             AND i.due_date < :asOfDate
                       ) AS has_overdue_invoice
                """ + BARBERSHOP_BASE + " ORDER BY LOWER(b.name), b.id LIMIT :size OFFSET :offset";
        parameters.addValue("size", size).addValue("offset", offset);
        List<BarbershopRow> items = jdbcTemplate.query(sql, parameters, BARBERSHOP_ROW_MAPPER);
        return new PageResponse<>(items, total, page, size);
    }

    public List<BarbershopRow> barbershop(UUID id, LocalDate asOfDate) {
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("asOfDate", asOfDate);
        return jdbcTemplate.query("""
                SELECT b.id, b.name, b.city, b.state, b.status,
                       latest_subscription.plan_name,
                       latest_subscription.status AS subscription_status,
                       latest_subscription.next_due_date,
                       latest_subscription.amount_minor,
                       EXISTS (
                           SELECT 1 FROM invoices i
                           WHERE i.barbershop_id = b.id
                             AND i.status = 'open'
                             AND i.balance_minor > 0
                             AND i.due_date < :asOfDate
                       ) AS has_overdue_invoice
                FROM barbershops b
                LEFT JOIN LATERAL (
                    SELECT s.plan_name, s.status, s.amount_minor, s.next_due_date
                    FROM subscriptions s
                    WHERE s.barbershop_id = b.id
                    ORDER BY s.created_at DESC, s.id DESC
                    LIMIT 1
                ) latest_subscription ON TRUE
                WHERE b.id = :id
                """, parameters, BARBERSHOP_ROW_MAPPER);
    }

    public PageResponse<SubscriptionRow> subscriptionPage(String pattern, int page, int size, long offset) {
        MapSqlParameterSource parameters = new MapSqlParameterSource("pattern", pattern)
                .addValue("size", size)
                .addValue("offset", offset);
        String from = """
                FROM subscriptions s
                JOIN barbershops b ON b.id = s.barbershop_id
                WHERE (:pattern = ''
                    OR b.name ILIKE :pattern ESCAPE '\\'
                    OR COALESCE(s.plan_name, '') ILIKE :pattern ESCAPE '\\'
                    OR s.id::text ILIKE :pattern ESCAPE '\\')
                """;
        long total = jdbcTemplate.queryForObject("SELECT COUNT(*) " + from, parameters, Long.class);
        List<SubscriptionRow> items = jdbcTemplate.query("""
                        SELECT s.id, s.barbershop_id, b.name AS barbershop_name,
                               s.plan_name, s.amount_minor, s.status, s.next_due_date
                        """ + from + " ORDER BY s.created_at DESC, s.id DESC LIMIT :size OFFSET :offset",
                parameters, SUBSCRIPTION_ROW_MAPPER);
        return new PageResponse<>(items, total, page, size);
    }

    public PageResponse<InvoiceRow> invoices(
            String pattern,
            boolean overdueOnly,
            LocalDate asOfDate,
            int page,
            int size,
            long offset
    ) {
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("pattern", pattern)
                .addValue("overdueOnly", overdueOnly)
                .addValue("asOfDate", asOfDate)
                .addValue("size", size)
                .addValue("offset", offset);
        String where = """
                WHERE (:pattern = ''
                    OR b.name ILIKE :pattern ESCAPE '\\'
                    OR i.id::text ILIKE :pattern ESCAPE '\\')
                  AND (NOT :overdueOnly OR (
                    i.status = 'open' AND i.balance_minor > 0 AND i.due_date < :asOfDate
                  ))
                """;
        String from = " FROM invoices i JOIN barbershops b ON b.id = i.barbershop_id " + where;
        long total = jdbcTemplate.queryForObject("SELECT COUNT(*)" + from, parameters, Long.class);
        List<InvoiceRow> items = jdbcTemplate.query(INVOICE_SELECT + where
                        + " ORDER BY i.due_date, i.id LIMIT :size OFFSET :offset",
                parameters, INVOICE_ROW_MAPPER);
        return new PageResponse<>(items, total, page, size);
    }

    public List<InvoiceRow> invoicesForBarbershop(UUID barbershopId, LocalDate asOfDate, int limit) {
        return jdbcTemplate.query(INVOICE_SELECT + """
                        WHERE i.barbershop_id = :barbershopId
                        ORDER BY i.due_date DESC, i.id DESC
                        LIMIT :limit
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("asOfDate", asOfDate)
                        .addValue("limit", limit),
                INVOICE_ROW_MAPPER);
    }

    public List<InvoiceRow> invoice(UUID id, LocalDate asOfDate) {
        return jdbcTemplate.query(INVOICE_SELECT + " WHERE i.id = :id",
                new MapSqlParameterSource().addValue("id", id).addValue("asOfDate", asOfDate),
                INVOICE_ROW_MAPPER);
    }

    public List<SubscriptionRow> subscriptionsForBarbershop(UUID barbershopId, int limit) {
        return jdbcTemplate.query("""
                        SELECT s.id, s.barbershop_id, b.name AS barbershop_name,
                               s.plan_name, s.amount_minor, s.status, s.next_due_date
                        FROM subscriptions s
                        JOIN barbershops b ON b.id = s.barbershop_id
                        WHERE s.barbershop_id = :barbershopId
                        ORDER BY s.created_at DESC, s.id DESC
                        LIMIT :limit
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("limit", limit),
                SUBSCRIPTION_ROW_MAPPER);
    }

    public List<AuditLogRow> auditLogsForBarbershop(UUID barbershopId, int limit) {
        return jdbcTemplate.query(
                PlatformManagementRepository.AUDIT_LOG_SELECT + """
                        WHERE l.barbershop_id = :barbershopId
                        ORDER BY l.created_at DESC, l.id DESC
                        LIMIT :limit
                        """,
                new MapSqlParameterSource()
                        .addValue("barbershopId", barbershopId)
                        .addValue("limit", limit),
                PlatformManagementRepository.AUDIT_LOG_ROW_MAPPER
        );
    }

    public record OverdueTotals(long amountMinor, long invoiceCount) {
    }

    public record Snapshot(YearMonth month, long monthlyRecurringRevenueMinor, long activeBarbershops) {
    }
}
