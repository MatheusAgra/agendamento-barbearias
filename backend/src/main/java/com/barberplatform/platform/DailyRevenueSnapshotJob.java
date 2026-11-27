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
import java.util.List;
import java.util.Optional;

@Component
public class DailyRevenueSnapshotJob {

    private final PlatformReadRepository repository;
    private final Clock businessClock;
    private final boolean provisioningMode;

    public DailyRevenueSnapshotJob(
            PlatformReadRepository repository,
            Clock businessClock,
            @Value("${app.provision-platform-user:false}") boolean provisioningMode
    ) {
        this.repository = repository;
        this.businessClock = businessClock;
        this.provisioningMode = provisioningMode;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(1)
    @Transactional
    public void recoverMissedDaysOnStartup() {
        if (provisioningMode) {
            return;
        }
        recoverMissedDays();
    }

    @Scheduled(cron = "0 5 * * * *", zone = "${app.business-time-zone}")
    @Transactional
    public void recoverMissedDays() {
        LocalDate today = LocalDate.now(businessClock);
        LocalDate closedDate = today.minusDays(1);
        LocalDate firstRetainedDate = YearMonth.from(today).minusMonths(3).atDay(1);

        // Preenche dias fechados perdidos usando a receita salva do dia anterior.
        backfillMissedClosedDays(firstRetainedDate, today, closedDate);
        repository.deleteDailySnapshotsBefore(firstRetainedDate);
    }

    @Scheduled(cron = "0 0 0 * * *", zone = "${app.business-time-zone}")
    @Transactional
    public void captureClosedBusinessDay() {
        LocalDate today = LocalDate.now(businessClock);
        LocalDate closedDate = today.minusDays(1);
        LocalDate firstRetainedDate = YearMonth.from(today).minusMonths(3).atDay(1);

        // Recupera eventuais dias anteriores sem registro antes de gravar o fechamento de ontem.
        backfillMissedClosedDays(firstRetainedDate, today, closedDate.minusDays(1));
        // À meia-noite local, registra o valor do dia civil que acabou de fechar.
        repository.insertDailySnapshot(closedDate, repository.monthlyRecurringRevenueMinor());
        repository.deleteDailySnapshotsBefore(firstRetainedDate);
    }

    private void backfillMissedClosedDays(
            LocalDate firstRetainedDate,
            LocalDate today,
            LocalDate inclusiveEndDate
    ) {
        if (inclusiveEndDate.isBefore(firstRetainedDate)) {
            return;
        }

        Optional<OverviewResponse.DailyHistoryPoint> latestDaily = repository.latestDailySnapshot();
        LocalDate candidateStart;
        long previousRevenueMinor;

        if (latestDaily.isPresent()) {
            candidateStart = latestDaily.get().date().plusDays(1);
            previousRevenueMinor = latestDaily.get().amountMinor();
        } else {
            Optional<PlatformReadRepository.Snapshot> latestMonthly =
                    repository.latestMonthlySnapshotBefore(YearMonth.from(today));
            if (latestMonthly.isEmpty()) {
                return;
            }
            candidateStart = latestMonthly.get().month().plusMonths(1).atDay(1);
            previousRevenueMinor = latestMonthly.get().monthlyRecurringRevenueMinor();
        }

        LocalDate fillStart = candidateStart.isBefore(firstRetainedDate) ? firstRetainedDate : candidateStart;
        if (fillStart.isAfter(inclusiveEndDate)) {
            return;
        }

        List<LocalDate> missedDates = fillStart.datesUntil(inclusiveEndDate.plusDays(1)).toList();
        repository.insertDailySnapshots(missedDates, previousRevenueMinor);
    }
}
