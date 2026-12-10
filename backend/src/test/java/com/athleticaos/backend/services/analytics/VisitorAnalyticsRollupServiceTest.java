package com.athleticaos.backend.services.analytics;

import com.athleticaos.backend.services.analytics.VisitorAnalyticsRollupRepository.DailyStatRow;
import com.athleticaos.backend.services.analytics.VisitorAnalyticsRollupRepository.RawDimensionAggregate;
import com.athleticaos.backend.services.analytics.VisitorAnalyticsRollupService.RollupSummary;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VisitorAnalyticsRollupServiceTest {

    // 2026-12-10 02:30+08:00 == 2026-12-09 18:30:00Z (today MYT = 2026-12-10, yesterday MYT = 2026-12-09)
    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-12-09T18:30:00Z"), ZoneId.of("UTC"));

    @Test
    @DisplayName("a. Aggregation computes views and distinct unique visitors per dimension (2 keys, 3 views -> views 3, unique 2)")
    void aggregation_countsViewsAndUniqueVisitorsPerDimension() {
        Instant t = LocalDate.of(2026, 12, 9).atTime(12, 0).atZone(VisitorKeyService.REPORTING_ZONE).toInstant();
        List<VisitorPageViewEvent> events = List.of(
                event(t, "tournament_detail", "tournament", "msia-7s", "en", "phone", "google.com", "MY", "key-1"),
                event(t.plusSeconds(10), "tournament_detail", "tournament", "msia-7s", "en", "phone", "google.com", "MY", "key-1"),
                event(t.plusSeconds(20), "tournament_detail", "tournament", "msia-7s", "en", "phone", "google.com", "MY", "key-2"),
                // Distinct dimension (lang=ms)
                event(t.plusSeconds(30), "tournament_detail", "tournament", "msia-7s", "ms", "phone", "google.com", "MY", "key-1")
        );

        List<RawDimensionAggregate> aggregates = VisitorAnalyticsRollupService.aggregateEventsInMemory(events);

        assertThat(aggregates).hasSize(2);
        RawDimensionAggregate enRow = aggregates.stream().filter(a -> "en".equals(a.lang())).findFirst().orElseThrow();
        RawDimensionAggregate msRow = aggregates.stream().filter(a -> "ms".equals(a.lang())).findFirst().orElseThrow();

        assertThat(enRow.views()).isEqualTo(3);
        assertThat(enRow.uniqueVisitors()).isEqualTo(2);
        assertThat(msRow.views()).isEqualTo(1);
        assertThat(msRow.uniqueVisitors()).isEqualTo(1);
    }

    @Test
    @DisplayName("b. Catch-up rolls up yesterday + missed days within 7 days, skips already-rolled earlier days, ignores days > 7 days old")
    void catchUp_respects7DayLookbackAndSkipsAlreadyRolledEarlierDays() {
        InMemoryRollupRepository repo = new InMemoryRollupRepository();

        // Yesterday (2026-12-09 MYT) — already has an old entry, still re-rolled
        Instant dec9 = mytNoon(2026, 12, 9);
        repo.rawViews.add(event(dec9, "home", null, null, "en", "desktop", null, "MY", "v1"));
        repo.dailyStats.put(
                "2026-12-09|home|||en|desktop||MY",
                new DailyStatRow(LocalDate.of(2026, 12, 9), "home", null, null, null, "en", "desktop", null, "MY", 1, 1)
        );

        // Missed day inside 7-day window (2026-12-07 MYT) — must be rolled up
        Instant dec7 = mytNoon(2026, 12, 7);
        repo.rawViews.add(event(dec7, "tournaments", null, null, "ms", "phone", null, "MY", "v2"));

        // Already rolled up day inside 7-day window, not yesterday (2026-12-06 MYT) — must be skipped
        Instant dec6 = mytNoon(2026, 12, 6);
        repo.rawViews.add(event(dec6, "teams", null, null, "en", "desktop", null, "MY", "v3"));
        repo.dailyStats.put(
                "2026-12-06|teams|||en|desktop||MY",
                new DailyStatRow(LocalDate.of(2026, 12, 6), "teams", null, null, null, "en", "desktop", null, "MY", 99, 50)
        );

        // Older than 7 days (2026-11-25 MYT) — must be ignored
        Instant nov25 = mytNoon(2026, 11, 25);
        repo.rawViews.add(event(nov25, "home", null, null, "en", "desktop", null, "MY", "v4"));

        VisitorAnalyticsRollupService service = new VisitorAnalyticsRollupService(repo, null, 90, 5000, 7, FIXED_CLOCK);

        RollupSummary summary = service.runRollupAndPurge();

        assertThat(summary.skipped()).isFalse();
        assertThat(summary.daysRolledUp()).isEqualTo(2); // Dec 7 + Dec 9
        assertThat(repo.dailyStats).containsKey("2026-12-09|home|||en|desktop||MY");
        assertThat(repo.dailyStats).containsKey("2026-12-07|tournaments|||ms|phone||MY");
        // Dec 6 was NOT re-rolled (retained pre-existing marker value 99)
        assertThat(repo.dailyStats.get("2026-12-06|teams|||en|desktop||MY").views()).isEqualTo(99);
        // Nov 25 was ignored (outside 7-day lookback)
        assertThat(repo.dailyStats.keySet()).noneMatch(k -> k.startsWith("2026-11-25|"));
    }

    @Test
    @DisplayName("c. Re-running the same day invokes upsert again with identical totals (idempotent)")
    void rerunSameDay_callsUpsertWithIdenticalTotals() {
        InMemoryRollupRepository repo = new InMemoryRollupRepository();
        Instant dec9 = mytNoon(2026, 12, 9);
        repo.rawViews.add(event(dec9, "home", null, null, "en", "phone", null, "MY", "v1"));
        repo.rawViews.add(event(dec9.plusSeconds(5), "home", null, null, "en", "phone", null, "MY", "v1"));
        repo.rawViews.add(event(dec9.plusSeconds(10), "home", null, null, "en", "phone", null, "MY", "v2"));

        VisitorAnalyticsRollupService service = new VisitorAnalyticsRollupService(repo, null, 90, 5000, 7, FIXED_CLOCK);

        int firstUpserted = service.rollupDay(LocalDate.of(2026, 12, 9));
        int secondUpserted = service.rollupDay(LocalDate.of(2026, 12, 9));

        assertThat(firstUpserted).isEqualTo(1);
        assertThat(secondUpserted).isEqualTo(1);
        assertThat(repo.upsertCalls).isEqualTo(2);
        assertThat(repo.dailyStats).hasSize(1);
        DailyStatRow row = repo.dailyStats.get("2026-12-09|home|||en|phone||MY");
        assertThat(row.views()).isEqualTo(3);
        assertThat(row.uniqueVisitors()).isEqualTo(2);
    }

    @Test
    @DisplayName("d. Advisory lock not acquired skips both rollup and purge")
    void advisoryLockNotAcquired_skipsRollupAndPurge() {
        VisitorAnalyticsRollupRepository repo = mock(VisitorAnalyticsRollupRepository.class);
        when(repo.tryAcquireAdvisoryLock()).thenReturn(false);

        VisitorAnalyticsRollupService service = new VisitorAnalyticsRollupService(repo, null, 90, 5000, 7, FIXED_CLOCK);

        RollupSummary summary = service.runRollupAndPurge();

        assertThat(summary.skipped()).isTrue();
        assertThat(summary.daysRolledUp()).isZero();
        assertThat(summary.upsertedRows()).isZero();
        assertThat(summary.purgedRawRows()).isZero();
        verify(repo, never()).findDaysWithRawViewsBetween(any(), any());
        verify(repo, never()).upsertDailyStats(any());
        verify(repo, never()).deleteOldRawViewsBatch(any(), anyInt());
    }

    @Test
    @DisplayName("e. Overlapping run when already running is skipped immediately without touching repository")
    void overlappingRun_skipsWhenAlreadyRunning() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        VisitorAnalyticsRollupRepository repo = mock(VisitorAnalyticsRollupRepository.class);
        when(repo.tryAcquireAdvisoryLock()).thenAnswer(invocation -> {
            entered.countDown();
            release.await(5, TimeUnit.SECONDS);
            return true;
        });
        when(repo.findDaysWithRawViewsBetween(any(), any())).thenReturn(List.of());
        when(repo.findAlreadyRolledUpDaysBetween(any(), any())).thenReturn(Set.of());
        when(repo.deleteOldRawViewsBatch(any(), anyInt())).thenReturn(0);

        VisitorAnalyticsRollupService service = new VisitorAnalyticsRollupService(repo, null, 90, 5000, 7, FIXED_CLOCK);

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<RollupSummary> firstRun = pool.submit(service::runRollupAndPurge);
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();

            RollupSummary overlapping = service.runRollupAndPurge();
            assertThat(overlapping.skipped()).isTrue();

            release.countDown();
            RollupSummary completed = firstRun.get(5, TimeUnit.SECONDS);
            assertThat(completed.skipped()).isFalse();
            verify(repo, times(1)).tryAcquireAdvisoryLock();
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("f. Purge loops in batches until a batch deletes fewer than batchSize rows")
    void purgeOldRawViews_loopsInBatchesUntilExhausted() {
        VisitorAnalyticsRollupRepository repo = mock(VisitorAnalyticsRollupRepository.class);
        when(repo.deleteOldRawViewsBatch(any(), anyInt()))
                .thenReturn(100, 100, 42);

        VisitorAnalyticsRollupService service = new VisitorAnalyticsRollupService(repo, null, 90, 100, 7, FIXED_CLOCK);

        int deleted = service.purgeOldRawViews();

        assertThat(deleted).isEqualTo(242);
        verify(repo, times(3)).deleteOldRawViewsBatch(any(), anyInt());
    }

    @Test
    @DisplayName("g. Entity ID resolution resolves slug and UUID refs for all entity types and leaves unresolved refs null")
    void entityIdResolution_resolvesSlugAndUuidRefs_andNullWhenUnresolved() {
        InMemoryRollupRepository repo = new InMemoryRollupRepository();
        UUID tournamentId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        UUID playerId = UUID.randomUUID();
        UUID orgId = UUID.randomUUID();
        UUID matchId = UUID.randomUUID();

        // Slug/code lookups and UUID string lookups
        repo.entityDirectory.put("tournament:msia-7s", tournamentId);
        repo.entityDirectory.put("team:" + teamId, teamId);
        repo.entityDirectory.put("player:ali-bin-abu", playerId);
        repo.entityDirectory.put("organisation:" + orgId, orgId);
        repo.entityDirectory.put("match:M-101", matchId);

        Instant dec9 = mytNoon(2026, 12, 9);
        repo.rawViews.add(event(dec9, "tournament_detail", "tournament", "msia-7s", "en", "phone", null, "MY", "v1"));
        repo.rawViews.add(event(dec9, "tournament_detail", "tournament", "missing-cup", "en", "phone", null, "MY", "v2"));
        repo.rawViews.add(event(dec9, "team_detail", "team", teamId.toString(), "en", "desktop", null, "MY", "v1"));
        repo.rawViews.add(event(dec9, "player_detail", "player", "ali-bin-abu", "ms", "phone", null, "MY", "v1"));
        repo.rawViews.add(event(dec9, "organisation_detail", "organisation", orgId.toString(), "en", "tablet", null, "SG", "v1"));
        repo.rawViews.add(event(dec9, "match_center", "match", "M-101", "en", "phone", null, "MY", "v1"));

        VisitorAnalyticsRollupService service = new VisitorAnalyticsRollupService(repo, null, 90, 5000, 7, FIXED_CLOCK);

        int upserted = service.rollupDay(LocalDate.of(2026, 12, 9));

        assertThat(upserted).isEqualTo(6);
        assertThat(repo.dailyStats.get("2026-12-09|tournament_detail|tournament|msia-7s|en|phone||MY").entityId())
                .isEqualTo(tournamentId);
        assertThat(repo.dailyStats.get("2026-12-09|tournament_detail|tournament|missing-cup|en|phone||MY").entityId())
                .isNull();
        assertThat(repo.dailyStats.get("2026-12-09|team_detail|team|" + teamId + "|en|desktop||MY").entityId())
                .isEqualTo(teamId);
        assertThat(repo.dailyStats.get("2026-12-09|player_detail|player|ali-bin-abu|ms|phone||MY").entityId())
                .isEqualTo(playerId);
        assertThat(repo.dailyStats.get("2026-12-09|organisation_detail|organisation|" + orgId + "|en|tablet||SG").entityId())
                .isEqualTo(orgId);
        assertThat(repo.dailyStats.get("2026-12-09|match_center|match|M-101|en|phone||MY").entityId())
                .isEqualTo(matchId);
    }

    private static Instant mytNoon(int year, int month, int day) {
        return LocalDate.of(year, month, day).atTime(12, 0).atZone(VisitorKeyService.REPORTING_ZONE).toInstant();
    }

    private static VisitorPageViewEvent event(
            Instant occurredAt,
            String pageType,
            String entityType,
            String entityRef,
            String lang,
            String device,
            String referrerHost,
            String country,
            String visitorKey) {
        return new VisitorPageViewEvent(
                occurredAt,
                pageType,
                entityType,
                entityRef,
                "/" + pageType,
                lang,
                device,
                referrerHost,
                country,
                visitorKey
        );
    }

    private static class InMemoryRollupRepository implements VisitorAnalyticsRollupRepository {
        final List<VisitorPageViewEvent> rawViews = new ArrayList<>();
        final Map<String, UUID> entityDirectory = new HashMap<>();
        final Map<String, DailyStatRow> dailyStats = new LinkedHashMap<>();
        int upsertCalls = 0;

        @Override
        public boolean tryAcquireAdvisoryLock() {
            return true;
        }

        @Override
        public List<LocalDate> findDaysWithRawViewsBetween(Instant fromInclusive, Instant toExclusive) {
            return rawViews.stream()
                    .filter(ev -> !ev.occurredAt().isBefore(fromInclusive) && ev.occurredAt().isBefore(toExclusive))
                    .map(ev -> ev.occurredAt().atZone(VisitorKeyService.REPORTING_ZONE).toLocalDate())
                    .distinct()
                    .sorted()
                    .toList();
        }

        @Override
        public Set<LocalDate> findAlreadyRolledUpDaysBetween(LocalDate fromInclusive, LocalDate toInclusive) {
            Set<LocalDate> result = new HashSet<>();
            for (DailyStatRow row : dailyStats.values()) {
                if (!row.day().isBefore(fromInclusive) && !row.day().isAfter(toInclusive)) {
                    result.add(row.day());
                }
            }
            return result;
        }

        @Override
        public List<RawDimensionAggregate> aggregateRawViewsForWindow(Instant fromInclusive, Instant toExclusive) {
            List<VisitorPageViewEvent> windowEvents = rawViews.stream()
                    .filter(ev -> !ev.occurredAt().isBefore(fromInclusive) && ev.occurredAt().isBefore(toExclusive))
                    .toList();
            return VisitorAnalyticsRollupService.aggregateEventsInMemory(windowEvents);
        }

        @Override
        public Map<String, UUID> resolveEntityIds(String entityType, Collection<String> entityRefs) {
            Map<String, UUID> resolved = new HashMap<>();
            for (String ref : entityRefs) {
                UUID id = entityDirectory.get(entityType + ":" + ref);
                if (id != null) {
                    resolved.put(ref, id);
                }
            }
            return resolved;
        }

        @Override
        public int upsertDailyStats(List<DailyStatRow> rows) {
            upsertCalls++;
            for (DailyStatRow row : rows) {
                String key = row.day() + "|" + row.pageType() + "|" + nvl(row.entityType()) + "|" + nvl(row.entityRef())
                        + "|" + row.lang() + "|" + row.device() + "|" + nvl(row.referrerHost()) + "|" + nvl(row.country());
                dailyStats.put(key, row);
            }
            return rows.size();
        }

        @Override
        public int deleteOldRawViewsBatch(Instant cutoffExclusive, int batchSize) {
            List<VisitorPageViewEvent> toRemove = rawViews.stream()
                    .filter(ev -> ev.occurredAt().isBefore(cutoffExclusive))
                    .limit(batchSize)
                    .toList();
            rawViews.removeAll(toRemove);
            return toRemove.size();
        }

        private static String nvl(String value) {
            return value == null ? "" : value;
        }
    }
}
