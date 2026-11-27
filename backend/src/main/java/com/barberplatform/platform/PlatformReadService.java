package com.barberplatform.platform;

import com.barberplatform.platform.api.BarbershopDetailResponse;
import com.barberplatform.platform.api.BarbershopRow;
import com.barberplatform.platform.api.InvoiceRow;
import com.barberplatform.platform.api.OverviewResponse;
import com.barberplatform.platform.api.PageResponse;
import com.barberplatform.platform.api.SubscriptionRow;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class PlatformReadService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_SEARCH_LENGTH = 120;
    private static final int OVERVIEW_OVERDUE_LIMIT = 3;
    private static final int BARBERSHOP_DETAIL_SUBSCRIPTION_LIMIT = 20;
    private static final int BARBERSHOP_DETAIL_INVOICE_LIMIT = 20;
    private static final int BARBERSHOP_DETAIL_AUDIT_LOG_LIMIT = 20;
    private static final Pattern LIKE_SPECIAL_CHARACTERS = Pattern.compile("([%_\\\\])");

    private final PlatformReadRepository repository;
    private final Clock businessClock;

    public PlatformReadService(PlatformReadRepository repository, Clock businessClock) {
        this.repository = repository;
        this.businessClock = businessClock;
    }

    public OverviewResponse overview(int months) {
        if (months != 3 && months != 6 && months != 12) {
            throw badRequest("months must be 3, 6, or 12");
        }

        OffsetDateTime asOf = OffsetDateTime.now(businessClock);
        LocalDate asOfDate = asOf.toLocalDate();
        YearMonth currentMonth = YearMonth.from(asOfDate);
        int historyMonths = months == 3 ? 4 : months;
        YearMonth firstMonth = currentMonth.minusMonths(historyMonths - 1L);
        LocalDate firstDailyDate = currentMonth.minusMonths(3).atDay(1);
        long monthlyRecurringRevenueMinor = repository.monthlyRecurringRevenueMinor();
        long activeBarbershops = repository.activeBarbershops();
        long activeSubscriptions = repository.activeSubscriptions();
        PlatformReadRepository.OverdueTotals overdueTotals = repository.overdueTotals(asOfDate);

        Map<YearMonth, PlatformReadRepository.Snapshot> snapshots = new HashMap<>();
        for (PlatformReadRepository.Snapshot snapshot : repository.snapshots(firstMonth, currentMonth)) {
            snapshots.put(snapshot.month(), snapshot);
        }

        PlatformReadRepository.Snapshot previousMonth = snapshots.get(currentMonth.minusMonths(1));
        List<OverviewResponse.MonthlyHistoryPoint> history = history(
                historyMonths, currentMonth, monthlyRecurringRevenueMinor, snapshots
        );
        List<OverviewResponse.DailyHistoryPoint> dailyHistory = repository.dailySnapshots(
                firstDailyDate,
                asOfDate.minusDays(1)
        );

        return new OverviewResponse(
                asOf,
                asOfDate,
                "BRL",
                monthlyRecurringRevenueMinor,
                activeBarbershops,
                activeSubscriptions,
                overdueTotals.amountMinor(),
                overdueTotals.invoiceCount(),
                previousMonth == null
                        ? null
                        : percentageChange(monthlyRecurringRevenueMinor, previousMonth.monthlyRecurringRevenueMinor()),
                previousMonth == null
                        ? null
                        : activeBarbershops - previousMonth.activeBarbershops(),
                history,
                dailyHistory,
                repository.overdueInvoices(asOfDate, OVERVIEW_OVERDUE_LIMIT)
        );
    }

    public PageResponse<BarbershopRow> barbershops(
            String query,
            String filterValue,
            int page,
            int size
    ) {
        validatePage(page, size);
        BarbershopFilter filter;
        try {
            filter = BarbershopFilter.parse(filterValue);
        } catch (IllegalArgumentException exception) {
            throw badRequest(exception.getMessage());
        }
        return repository.barbershops(
                searchPattern(query),
                filter,
                LocalDate.now(businessClock),
                page,
                size,
                offset(page, size)
        );
    }

    public BarbershopDetailResponse barbershop(UUID id) {
        LocalDate asOfDate = LocalDate.now(businessClock);
        List<BarbershopRow> barbershops = repository.barbershop(id, asOfDate);
        if (barbershops.isEmpty()) {
            throw notFound("Barbershop not found");
        }
        return new BarbershopDetailResponse(
                barbershops.getFirst(),
                repository.subscriptionsForBarbershop(id, BARBERSHOP_DETAIL_SUBSCRIPTION_LIMIT),
                repository.invoicesForBarbershop(id, asOfDate, BARBERSHOP_DETAIL_INVOICE_LIMIT),
                repository.auditLogsForBarbershop(id, BARBERSHOP_DETAIL_AUDIT_LOG_LIMIT)
        );
    }

    public PageResponse<SubscriptionRow> subscriptions(String query, int page, int size) {
        validatePage(page, size);
        return repository.subscriptionPage(searchPattern(query), page, size, offset(page, size));
    }

    public PageResponse<InvoiceRow> invoices(
            String query,
            boolean overdueOnly,
            int page,
            int size
    ) {
        validatePage(page, size);
        return repository.invoices(
                searchPattern(query),
                overdueOnly,
                LocalDate.now(businessClock),
                page,
                size,
                offset(page, size)
        );
    }

    public InvoiceRow invoice(UUID id) {
        List<InvoiceRow> invoices = repository.invoice(id, LocalDate.now(businessClock));
        if (invoices.isEmpty()) {
            throw notFound("Invoice not found");
        }
        return invoices.getFirst();
    }

    private static List<OverviewResponse.MonthlyHistoryPoint> history(
            int months,
            YearMonth currentMonth,
            long currentRevenue,
            Map<YearMonth, PlatformReadRepository.Snapshot> snapshots
    ) {
        return java.util.stream.IntStream.range(0, months)
                .mapToObj(index -> {
                    YearMonth month = currentMonth.minusMonths(months - 1L - index);
                    if (month.equals(currentMonth)) {
                        return new OverviewResponse.MonthlyHistoryPoint(month.toString(), currentRevenue);
                    }
                    PlatformReadRepository.Snapshot snapshot = snapshots.get(month);
                    return new OverviewResponse.MonthlyHistoryPoint(
                            month.toString(),
                            snapshot == null ? null : snapshot.monthlyRecurringRevenueMinor()
                    );
                })
                .toList();
    }

    private static BigDecimal percentageChange(long current, long previous) {
        if (previous <= 0) {
            return null;
        }
        return BigDecimal.valueOf(current)
                .subtract(BigDecimal.valueOf(previous))
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(previous), 2, RoundingMode.HALF_UP);
    }

    private static String searchPattern(String query) {
        String normalized = query == null ? "" : query.trim();
        if (normalized.length() > MAX_SEARCH_LENGTH) {
            throw badRequest("q must be at most 120 characters");
        }
        if (normalized.isEmpty()) {
            return "";
        }
        String escaped = LIKE_SPECIAL_CHARACTERS.matcher(normalized).replaceAll("\\\\$1");
        return "%" + escaped + "%";
    }

    private static void validatePage(int page, int size) {
        if (page < 0) {
            throw badRequest("page must be zero or greater");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw badRequest("size must be between 1 and 100");
        }
    }

    private static long offset(int page, int size) {
        return Math.multiplyExact((long) page, size);
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }
}
