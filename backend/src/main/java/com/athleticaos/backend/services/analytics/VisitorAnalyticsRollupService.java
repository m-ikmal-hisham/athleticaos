package com.athleticaos.backend.services.analytics;

import com.athleticaos.backend.config.VisitorAnalyticsProperties;
import com.athleticaos.backend.services.analytics.VisitorAnalyticsRollupRepository.DailyStatRow;
import com.athleticaos.backend.services.analytics.VisitorAnalyticsRollupRepository.RawDimensionAggregate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Nightly rollup and retention job for public visitor analytics.
 * <p>
 * Runs at 02:30 Asia/Kuala_Lumpur on Spring's scheduler:
 * - Guards against concurrent execution via an in-memory {@link AtomicBoolean} plus a PostgreSQL
 *   transaction-scoped advisory lock ({@code pg_try_advisory_xact_lock}).
 * - Rolls up yesterday plus any missed days within the last 7 Malaysia days (never scanning all 90 days).
 * - Resolves {@code entity_ref} to {@code entity_id} for tournaments, teams, players, organisations, and matches.
 * - Upserts idempotently into {@code visitor_daily_stats}.
 * - Purges raw {@code visitor_page_views} rows older than 90 days in bounded batches.
 */
@Slf4j
@Service
public class VisitorAnalyticsRollupService {

    public static final ZoneId REPORTING_ZONE = VisitorKeyService.REPORTING_ZONE;

    private final VisitorAnalyticsRollupRepository repository;
    private final TransactionTemplate transactionTemplate;
    private final int retentionDays;
    private final int deleteBatchSize;
    private final int lookbackDays;
    private final Clock clock;
    private final AtomicBoolean running = new AtomicBoolean(false);

    @Autowired
    public VisitorAnalyticsRollupService(
            VisitorAnalyticsRollupRepository repository,
            PlatformTransactionManager transactionManager,
            VisitorAnalyticsProperties properties) {
        this(
                repository,
                new TransactionTemplate(transactionManager),
                Math.max(1, properties.getRetentionDays()),
                Math.max(1, properties.getDeleteBatchSize()),
                Math.max(1, properties.getRollupLookbackDays()),
                Clock.systemUTC()
        );
    }

    VisitorAnalyticsRollupService(
            VisitorAnalyticsRollupRepository repository,
            TransactionTemplate transactionTemplate,
            int retentionDays,
            int deleteBatchSize,
            int lookbackDays,
            Clock clock) {
        this.repository = repository;
        this.transactionTemplate = transactionTemplate;
        this.retentionDays = retentionDays;
        this.deleteBatchSize = deleteBatchSize;
        this.lookbackDays = lookbackDays;
        this.clock = clock;
    }

    @Scheduled(cron = "0 30 2 * * *", zone = "Asia/Kuala_Lumpur")
    public void runNightlyRollupAndPurge() {
        runRollupAndPurge();
    }

    /**
     * Executes rollup (yesterday + missed days within the configured 7-day lookback) and 90-day raw purge.
     * Safe to invoke manually or re-run; returns summary metrics for observability and testing.
     */
    public RollupSummary runRollupAndPurge() {
        if (!running.compareAndSet(false, true)) {
            log.warn("Visitor analytics nightly rollup skipped: previous run still in progress");
            return RollupSummary.skippedRun();
        }
        try {
            RollupSummary summary = executeInTransaction(this::doRollupAndPurge);
            if (!summary.skipped()) {
                log.info("Visitor analytics rollup complete: daysRolledUp={}, upsertedRows={}, purgedRawRows={}",
                        summary.daysRolledUp(), summary.upsertedRows(), summary.purgedRawRows());
            }
            return summary;
        } finally {
            running.set(false);
        }
    }

    /**
     * Idempotently rolls up a single Malaysia calendar day into {@code visitor_daily_stats}.
     */
    public int rollupDay(LocalDate day) {
        Instant start = day.atStartOfDay(REPORTING_ZONE).toInstant();
        Instant end = day.plusDays(1).atStartOfDay(REPORTING_ZONE).toInstant();
        List<RawDimensionAggregate> aggregates = repository.aggregateRawViewsForWindow(start, end);
        if (aggregates.isEmpty()) {
            return 0;
        }

        Map<String, Set<String>> refsByType = new HashMap<>();
        for (RawDimensionAggregate agg : aggregates) {
            if (agg.entityType() != null && agg.entityRef() != null) {
                refsByType.computeIfAbsent(agg.entityType(), k -> new HashSet<>()).add(agg.entityRef());
            }
        }

        Map<String, Map<String, UUID>> resolvedByType = new HashMap<>();
        for (Map.Entry<String, Set<String>> entry : refsByType.entrySet()) {
            resolvedByType.put(entry.getKey(), repository.resolveEntityIds(entry.getKey(), entry.getValue()));
        }

        List<DailyStatRow> rows = new ArrayList<>(aggregates.size());
        for (RawDimensionAggregate agg : aggregates) {
            UUID entityId = null;
            if (agg.entityType() != null && agg.entityRef() != null) {
                Map<String, UUID> map = resolvedByType.get(agg.entityType());
                if (map != null) {
                    entityId = map.get(agg.entityRef());
                }
            }
            rows.add(new DailyStatRow(
                    day,
                    agg.pageType(),
                    agg.entityType(),
                    agg.entityRef(),
                    entityId,
                    agg.lang(),
                    agg.device(),
                    agg.referrerHost(),
                    agg.country(),
                    agg.views(),
                    agg.uniqueVisitors()
            ));
        }

        return repository.upsertDailyStats(rows);
    }

    /**
     * Deletes raw {@code visitor_page_views} rows older than {@code retentionDays} in bounded batches.
     */
    public int purgeOldRawViews() {
        Instant cutoff = clock.instant().minus(Duration.ofDays(retentionDays));
        int totalDeleted = 0;
        while (true) {
            int deleted = repository.deleteOldRawViewsBatch(cutoff, deleteBatchSize);
            totalDeleted += deleted;
            if (deleted < deleteBatchSize) {
                break;
            }
        }
        return totalDeleted;
    }

    /**
     * Pure in-memory aggregation helper mirroring the SQL GROUP BY semantics (used in unit tests).
     */
    static List<RawDimensionAggregate> aggregateEventsInMemory(List<VisitorPageViewEvent> events) {
        record DimKey(
                String pageType,
                String entityType,
                String entityRef,
                String lang,
                String device,
                String referrerHost,
                String country
        ) {
        }

        Map<DimKey, List<String>> keysByDim = new LinkedHashMap<>();
        for (VisitorPageViewEvent ev : events) {
            DimKey dim = new DimKey(
                    ev.pageType(),
                    ev.entityType(),
                    ev.entityRef(),
                    ev.lang(),
                    ev.device(),
                    ev.referrerHost(),
                    ev.country()
            );
            keysByDim.computeIfAbsent(dim, k -> new ArrayList<>()).add(ev.visitorDayKey());
        }

        List<RawDimensionAggregate> result = new ArrayList<>(keysByDim.size());
        for (Map.Entry<DimKey, List<String>> entry : keysByDim.entrySet()) {
            DimKey dim = entry.getKey();
            List<String> keys = entry.getValue();
            int uniqueCount = new HashSet<>(keys).size();
            result.add(new RawDimensionAggregate(
                    dim.pageType(),
                    dim.entityType(),
                    dim.entityRef(),
                    dim.lang(),
                    dim.device(),
                    dim.referrerHost(),
                    dim.country(),
                    keys.size(),
                    uniqueCount
            ));
        }
        return result;
    }

    private RollupSummary doRollupAndPurge() {
        if (!repository.tryAcquireAdvisoryLock()) {
            log.info("Visitor analytics nightly rollup skipped: advisory lock held by another session");
            return RollupSummary.skippedRun();
        }

        LocalDate today = LocalDate.now(clock.withZone(REPORTING_ZONE));
        LocalDate yesterday = today.minusDays(1);
        LocalDate windowStartDay = today.minusDays(lookbackDays);

        Instant lookbackStart = windowStartDay.atStartOfDay(REPORTING_ZONE).toInstant();
        Instant todayStart = today.atStartOfDay(REPORTING_ZONE).toInstant();

        List<LocalDate> rawDays = repository.findDaysWithRawViewsBetween(lookbackStart, todayStart);
        Set<LocalDate> alreadyRolledUp = repository.findAlreadyRolledUpDaysBetween(windowStartDay, yesterday);

        int daysRolledUp = 0;
        int upsertedRows = 0;
        for (LocalDate day : rawDays) {
            if (day.isBefore(windowStartDay) || !day.isBefore(today)) {
                continue;
            }
            // Always roll up yesterday (idempotent overwrite), plus any missed day within the 7-day lookback.
            if (day.equals(yesterday) || !alreadyRolledUp.contains(day)) {
                upsertedRows += rollupDay(day);
                daysRolledUp++;
            }
        }

        int purgedRawRows = purgeOldRawViews();
        return new RollupSummary(false, daysRolledUp, upsertedRows, purgedRawRows);
    }

    private RollupSummary executeInTransaction(java.util.function.Supplier<RollupSummary> action) {
        if (transactionTemplate == null) {
            return action.get();
        }
        RollupSummary result = transactionTemplate.execute(status -> action.get());
        return result != null ? result : RollupSummary.skippedRun();
    }

    public record RollupSummary(boolean skipped, int daysRolledUp, int upsertedRows, int purgedRawRows) {
        public static RollupSummary skippedRun() {
            return new RollupSummary(true, 0, 0, 0);
        }
    }
}
