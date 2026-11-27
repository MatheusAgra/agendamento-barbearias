package com.barberplatform.platform;

import com.barberplatform.platform.api.OverviewResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeMap;

@Component
public class MonthlyRevenueSnapshotJob {

    private final PlatformReadRepository repository;
    private final Clock businessClock;
    private final boolean provisioningMode;

    public MonthlyRevenueSnapshotJob(
            PlatformReadRepository repository,
            Clock businessClock,
            @Value("${app.provision-platform-user:false}") boolean provisioningMode
    ) {
        this.repository = repository;
        this.businessClock = businessClock;
        this.provisioningMode = provisioningMode;
    }

    /**
     * Executa na inicialização após a recuperação diária para preencher fechamentos mensais perdidos.
     */
    @EventListener(ApplicationReadyEvent.class)
    @Order(2)
    @Transactional
    public void recoverMissedMonthsOnStartup() {
        if (provisioningMode) {
            return;
        }
        recoverMissedMonths();
    }

    /**
     * Fecha o mês civil recém-encerrado na virada do mês no fuso de negócio.
     */
    @Scheduled(cron = "0 1 0 1 * *", zone = "${app.business-time-zone}")
    @Transactional
    public void captureClosedBusinessMonth() {
        recoverMissedMonths();

        YearMonth currentMonth = YearMonth.from(LocalDate.now(businessClock));
        YearMonth lastCompletedMonth = currentMonth.minusMonths(1);
        if (!repository.snapshots(lastCompletedMonth, lastCompletedMonth).isEmpty()) {
            return;
        }

        LocalDate monthEndDate = lastCompletedMonth.atEndOfMonth();
        long revenueMinor = repository.dailySnapshots(monthEndDate, monthEndDate).stream()
                .findFirst()
                .map(OverviewResponse.DailyHistoryPoint::amountMinor)
                .orElseGet(repository::monthlyRecurringRevenueMinor);
        long activeBarbershops = repository.activeBarbershops();

        repository.insertMonthlySnapshotIfAbsent(lastCompletedMonth, revenueMinor, activeBarbershops);
    }

    /**
     * Recupera meses civis encerrados sem registro a partir da primeira referência histórica real.
     */
    @Scheduled(cron = "0 6 * * * *", zone = "${app.business-time-zone}")
    @Transactional
    public void recoverMissedMonths() {
        YearMonth currentMonth = YearMonth.from(LocalDate.now(businessClock));
        YearMonth lastCompletedMonth = currentMonth.minusMonths(1);

        Optional<YearMonth> earliestMonthly = repository.earliestMonthlySnapshotMonth();
        Optional<YearMonth> earliestDailyMonth = repository.earliestDailySnapshotDate().map(YearMonth::from);

        YearMonth firstMonth = earliestMonth(earliestMonthly, earliestDailyMonth);
        if (firstMonth == null || firstMonth.isAfter(lastCompletedMonth)) {
            return;
        }

        Map<YearMonth, PlatformReadRepository.Snapshot> existingSnapshots = new HashMap<>();
        for (PlatformReadRepository.Snapshot snapshot : repository.snapshots(firstMonth, lastCompletedMonth)) {
            existingSnapshots.put(snapshot.month(), snapshot);
        }

        NavigableMap<LocalDate, Long> dailyByDate = new TreeMap<>();
        for (OverviewResponse.DailyHistoryPoint point : repository.dailySnapshots(
                firstMonth.atDay(1),
                lastCompletedMonth.atEndOfMonth()
        )) {
            dailyByDate.put(point.date(), point.amountMinor());
        }

        Long lastKnownRevenueMinor = null;
        Long lastKnownActiveBarbershops = null;

        for (YearMonth month = firstMonth; !month.isAfter(lastCompletedMonth); month = month.plusMonths(1)) {
            PlatformReadRepository.Snapshot existing = existingSnapshots.get(month);
            if (existing != null) {
                lastKnownRevenueMinor = existing.monthlyRecurringRevenueMinor();
                lastKnownActiveBarbershops = existing.activeBarbershops();
                continue;
            }

            Long revenueMinor = resolveMonthlyRevenue(month, dailyByDate, lastKnownRevenueMinor);
            if (revenueMinor == null) {
                continue;
            }

            long activeBarbershops = lastKnownActiveBarbershops != null
                    ? lastKnownActiveBarbershops
                    : repository.activeBarbershops();

            repository.insertMonthlySnapshotIfAbsent(month, revenueMinor, activeBarbershops);
            lastKnownRevenueMinor = revenueMinor;
            lastKnownActiveBarbershops = activeBarbershops;
        }
    }

    private static Long resolveMonthlyRevenue(
            YearMonth month,
            NavigableMap<LocalDate, Long> dailyByDate,
            Long lastKnownRevenueMinor
    ) {
        LocalDate monthEnd = month.atEndOfMonth();
        Long exactEndRevenue = dailyByDate.get(monthEnd);
        if (exactEndRevenue != null) {
            return exactEndRevenue;
        }

        Map.Entry<LocalDate, Long> latestInMonth = dailyByDate
                .subMap(month.atDay(1), true, monthEnd, true)
                .lastEntry();
        if (latestInMonth != null) {
            return latestInMonth.getValue();
        }

        return lastKnownRevenueMinor;
    }

    private static YearMonth earliestMonth(Optional<YearMonth> first, Optional<YearMonth> second) {
        if (first.isPresent() && second.isPresent()) {
            return first.get().isBefore(second.get()) ? first.get() : second.get();
        }
        return first.orElse(second.orElse(null));
    }
}
