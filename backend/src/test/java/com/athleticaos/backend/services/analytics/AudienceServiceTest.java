package com.athleticaos.backend.services.analytics;

import com.athleticaos.backend.dtos.analytics.AudienceDtos.AudienceBreakdownResponse;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.AudienceHourlyResponse;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.AudienceSummaryResponse;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.AudienceTopResponse;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.BreakdownRow;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.CsvExportRow;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.DailyPoint;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.HourlyPoint;
import com.athleticaos.backend.services.analytics.AudienceRepository.Dimension;
import com.athleticaos.backend.services.analytics.AudienceRepository.EntityDisplayInfo;
import com.athleticaos.backend.services.analytics.AudienceRepository.EntityType;
import com.athleticaos.backend.services.analytics.AudienceRepository.SummaryTotals;
import com.athleticaos.backend.services.analytics.AudienceRepository.TopRawAggregate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AudienceServiceTest {

    // 2026-12-10 14:30:00+08:00 (Asia/Kuala_Lumpur) == 2026-12-10 06:30:00Z
    private static final Instant FIXED_NOW = Instant.parse("2026-12-10T06:30:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
    private static final LocalDate TODAY_MYT = LocalDate.of(2026, 12, 10);
    // 90 inclusive days: 2026-09-12 .. 2026-12-10
    private static final LocalDate RAW_WINDOW_START = LocalDate.of(2026, 9, 12);

    private AudienceRepository repository;
    private AudienceService service;

    @BeforeEach
    void setUp() {
        repository = mock(AudienceRepository.class);
        service = new AudienceService(repository, FIXED_CLOCK);
    }

    // ─── Parameter validation ────────────────────────────────────────────────────────

    @Test
    void validation_rejectsInvalidRangesAndDimensions() {
        // Range > 366 days
        assertThatThrownBy(() -> service.getSummary(TODAY_MYT.minusDays(366), TODAY_MYT, null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("366");

        // from after to
        assertThatThrownBy(() -> service.getSummary(TODAY_MYT, TODAY_MYT.minusDays(1), null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("from");

        // to in future
        assertThatThrownBy(() -> service.getSummary(TODAY_MYT, TODAY_MYT.plusDays(1), null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("future");

        // unknown dimension
        assertThatThrownBy(() -> service.getBreakdown(TODAY_MYT, TODAY_MYT, "os", null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("dimension");

        // unknown entityType
        assertThatThrownBy(() -> service.getTopEntities(TODAY_MYT, TODAY_MYT, "stadium"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("entityType");

        // partial entity filter
        assertThatThrownBy(() -> service.getSummary(TODAY_MYT, TODAY_MYT, "tournament", null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.getSummary(TODAY_MYT, TODAY_MYT, null, UUID.randomUUID(), null))
                .isInstanceOf(IllegalArgumentException.class);

        // hourly out of bounds (future or before 90-day raw retention)
        assertThatThrownBy(() -> service.getHourly(TODAY_MYT.plusDays(1), null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("future");
        assertThatThrownBy(() -> service.getHourly(RAW_WINDOW_START.minusDays(1), null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("90");
    }

    // ─── Exact raw-table path (within 90-day retention window) ───────────────────────

    @Test
    void summary_singleDayToday_usesRawOnlyAndLabelsVisitors() {
        Instant expectedStart = TODAY_MYT.atStartOfDay(AudienceService.REPORTING_ZONE).toInstant();
        when(repository.queryRawSummaryTotals(expectedStart, FIXED_NOW, null))
                .thenReturn(new SummaryTotals(200, 80, 150, 50));
        when(repository.queryRawDailySeries(expectedStart, FIXED_NOW, null))
                .thenReturn(List.of(new DailyPoint(TODAY_MYT, 200, 80)));

        AudienceSummaryResponse resp = service.getSummary(TODAY_MYT, TODAY_MYT, null, null, null);

        assertThat(resp.totalViews()).isEqualTo(200);
        assertThat(resp.totalVisitors()).isEqualTo(80);
        assertThat(resp.visitorMetric()).isEqualTo("visitors");
        assertThat(resp.includesToday()).isTrue();
        assertThat(resp.visitorsApproximate()).isFalse();
        assertThat(resp.approximateBefore()).isNull();
        assertThat(resp.phoneSharePct()).isEqualTo(75.0);
        assertThat(resp.msSharePct()).isEqualTo(25.0);
        assertThat(resp.series()).containsExactly(new DailyPoint(TODAY_MYT, 200, 80));

        verify(repository, never()).queryDailySummaryTotals(any(), any(), any());
        verify(repository, never()).queryDailySeries(any(), any(), any());
    }

    @Test
    void summary_within90Days_usesRawOnlyFillsGapDaysAndLabelsVisitorDays() {
        LocalDate from = TODAY_MYT.minusDays(2); // 2026-12-08 .. 2026-12-10
        Instant expectedStart = from.atStartOfDay(AudienceService.REPORTING_ZONE).toInstant();

        when(repository.queryRawSummaryTotals(expectedStart, FIXED_NOW, null))
                .thenReturn(new SummaryTotals(300, 140, 210, 90));
        when(repository.queryRawDailySeries(expectedStart, FIXED_NOW, null))
                .thenReturn(List.of(
                        new DailyPoint(from, 100, 50),
                        // 2026-12-09 missing -> should be zero-filled
                        new DailyPoint(TODAY_MYT, 200, 90)
                ));

        AudienceSummaryResponse resp = service.getSummary(from, TODAY_MYT, null, null, null);

        assertThat(resp.visitorMetric()).isEqualTo("visitor_days");
        assertThat(resp.visitorsApproximate()).isFalse();
        assertThat(resp.approximateBefore()).isNull();
        assertThat(resp.series()).containsExactly(
                new DailyPoint(LocalDate.of(2026, 12, 8), 100, 50),
                new DailyPoint(LocalDate.of(2026, 12, 9), 0, 0),
                new DailyPoint(LocalDate.of(2026, 12, 10), 200, 90)
        );
        verify(repository, never()).queryDailySummaryTotals(any(), any(), any());
    }

    // ─── Historical + Raw merge when range starts before 90-day window ───────────────

    @Test
    void summary_spanningBeforeRawWindow_mergesDailyStatsAndRawAndFlagsApproximate() {
        LocalDate from = RAW_WINDOW_START.minusDays(2); // 2026-09-10
        LocalDate dailyTo = RAW_WINDOW_START.minusDays(1); // 2026-09-11
        Instant rawStart = RAW_WINDOW_START.atStartOfDay(AudienceService.REPORTING_ZONE).toInstant();

        when(repository.queryDailySummaryTotals(from, dailyTo, null))
                .thenReturn(new SummaryTotals(500, 220, 300, 100));
        when(repository.queryDailySeries(from, dailyTo, null))
                .thenReturn(List.of(new DailyPoint(from, 500, 220)));

        when(repository.queryRawSummaryTotals(rawStart, FIXED_NOW, null))
                .thenReturn(new SummaryTotals(500, 180, 400, 300));
        when(repository.queryRawDailySeries(rawStart, FIXED_NOW, null))
                .thenReturn(List.of(new DailyPoint(TODAY_MYT, 500, 180)));

        AudienceSummaryResponse resp = service.getSummary(from, TODAY_MYT, null, null, null);

        assertThat(resp.totalViews()).isEqualTo(1000);
        assertThat(resp.totalVisitors()).isEqualTo(400);
        assertThat(resp.visitorsApproximate()).isTrue();
        assertThat(resp.approximateBefore()).isEqualTo(RAW_WINDOW_START);
        assertThat(resp.phoneSharePct()).isEqualTo(70.0);
        assertThat(resp.msSharePct()).isEqualTo(40.0);
        assertThat(resp.series()).hasSize(92);
        assertThat(resp.series().get(0)).isEqualTo(new DailyPoint(from, 500, 220));
        assertThat(resp.series().get(resp.series().size() - 1)).isEqualTo(new DailyPoint(TODAY_MYT, 500, 180));
    }

    // ─── Breakdown merge & sorting ───────────────────────────────────────────────────

    @Test
    void breakdown_mergesHistoricalAndRawAndSortsDescending() {
        LocalDate from = RAW_WINDOW_START.minusDays(1);
        when(repository.queryDailyBreakdown(eq(from), eq(from), eq(Dimension.DEVICE), eq(null), anyInt()))
                .thenReturn(List.of(
                        new BreakdownRow("desktop", 60, 40),
                        new BreakdownRow("phone", 50, 30)
                ));
        when(repository.queryRawBreakdown(any(), eq(FIXED_NOW), eq(Dimension.DEVICE), eq(null), anyInt()))
                .thenReturn(List.of(
                        new BreakdownRow("phone", 100, 70),
                        new BreakdownRow("tablet", 10, 8)
                ));
        when(repository.queryDailySummaryTotals(from, from, null))
                .thenReturn(new SummaryTotals(110, 70, 50, 0));
        when(repository.queryRawSummaryTotals(any(), eq(FIXED_NOW), eq(null)))
                .thenReturn(new SummaryTotals(110, 78, 100, 0));

        AudienceBreakdownResponse resp = service.getBreakdown(from, TODAY_MYT, "device", null, null, null);

        assertThat(resp.visitorsApproximate()).isTrue();
        assertThat(resp.totalViews()).isEqualTo(220);
        assertThat(resp.rows()).containsExactly(
                new BreakdownRow("phone", 150, 100),
                new BreakdownRow("desktop", 60, 40),
                new BreakdownRow("tablet", 10, 8)
        );
    }

    // ─── Top-N resolution, slug+UUID merge, and name fallback ────────────────────────

    @Test
    void topEntities_mergesSlugAndUuidAndFallsBackToRefWhenMissing() {
        UUID tourId = UUID.randomUUID();
        when(repository.queryRawTopEntities(any(), eq(FIXED_NOW), eq(EntityType.TOURNAMENT), anyInt()))
                .thenReturn(List.of(
                        new TopRawAggregate(null, "asia-rugby-2026", 120, 60),
                        new TopRawAggregate(null, tourId.toString(), 30, 15),
                        new TopRawAggregate(null, "deleted-cup-2025", 45, 20)
                ));
        EntityDisplayInfo tourInfo = new EntityDisplayInfo(tourId, "asia-rugby-2026", "Asia Rugby Championship 2026");
        when(repository.resolveEntityDisplayInfo(eq(EntityType.TOURNAMENT), any(), any()))
                .thenReturn(Map.of(
                        tourId.toString(), tourInfo,
                        "asia-rugby-2026", tourInfo
                ));

        AudienceTopResponse resp = service.getTopEntities(TODAY_MYT, TODAY_MYT, "tournament");

        assertThat(resp.rows()).hasSize(2);
        assertThat(resp.rows().get(0).entityId()).isEqualTo(tourId);
        assertThat(resp.rows().get(0).entityRef()).isEqualTo("asia-rugby-2026");
        assertThat(resp.rows().get(0).displayName()).isEqualTo("Asia Rugby Championship 2026");
        assertThat(resp.rows().get(0).views()).isEqualTo(150);
        assertThat(resp.rows().get(0).visitors()).isEqualTo(75);

        // Missing entity falls back to raw entityRef
        assertThat(resp.rows().get(1).entityId()).isNull();
        assertThat(resp.rows().get(1).entityRef()).isEqualTo("deleted-cup-2025");
        assertThat(resp.rows().get(1).displayName()).isEqualTo("deleted-cup-2025");
        assertThat(resp.rows().get(1).views()).isEqualTo(45);
    }

    // ─── Hourly 24-bucket zero-fill ──────────────────────────────────────────────────

    @Test
    void hourly_fillsAll24Hours() {
        when(repository.queryRawHourly(any(), eq(FIXED_NOW), eq(null)))
                .thenReturn(List.of(
                        new HourlyPoint(9, 42, 18),
                        new HourlyPoint(14, 110, 55)
                ));
        when(repository.queryRawSummaryTotals(any(), eq(FIXED_NOW), eq(null)))
                .thenReturn(new SummaryTotals(152, 65, 100, 40));

        AudienceHourlyResponse resp = service.getHourly(TODAY_MYT, null, null, null);

        assertThat(resp.isToday()).isTrue();
        assertThat(resp.totalViews()).isEqualTo(152);
        assertThat(resp.totalVisitors()).isEqualTo(65);
        assertThat(resp.hours()).hasSize(24);
        assertThat(resp.hours().get(0)).isEqualTo(new HourlyPoint(0, 0, 0));
        assertThat(resp.hours().get(9)).isEqualTo(new HourlyPoint(9, 42, 18));
        assertThat(resp.hours().get(14)).isEqualTo(new HourlyPoint(14, 110, 55));
        assertThat(resp.hours().get(23)).isEqualTo(new HourlyPoint(23, 0, 0));
    }

    // ─── CSV escaping & formula neutralisation ───────────────────────────────────────

    @Test
    void csvFormatter_neutralisesFormulasAndEscapesSpecialChars() {
        assertThat(AudienceCsvFormatter.escapeCell("=SUM(A1:A2)")).isEqualTo("'=SUM(A1:A2)");
        assertThat(AudienceCsvFormatter.escapeCell("+cmd|' /C calc'!A0")).isEqualTo("'+cmd|' /C calc'!A0");
        assertThat(AudienceCsvFormatter.escapeCell("-1+1")).isEqualTo("'-1+1");
        assertThat(AudienceCsvFormatter.escapeCell("@SUM(1+1)")).isEqualTo("'@SUM(1+1)");
        assertThat(AudienceCsvFormatter.escapeCell("a,b")).isEqualTo("\"a,b\"");
        assertThat(AudienceCsvFormatter.escapeCell("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"");
        assertThat(AudienceCsvFormatter.escapeCell("=1,2")).isEqualTo("\"'=1,2\"");
    }

    @Test
    void exportCsv_formatsRowsWithoutVisitorKey() {
        when(repository.queryRawCsvRows(any(), eq(FIXED_NOW), eq(null)))
                .thenReturn(List.of(
                        new CsvExportRow(TODAY_MYT, "home", "phone", "en", 80, 35),
                        new CsvExportRow(TODAY_MYT, "=bad", "desktop", "ms", 12, 9)
                ));

        String csv = service.exportCsv(TODAY_MYT, TODAY_MYT, null, null, null);

        assertThat(csv).startsWith("day,page_type,device,lang,views,visitors\n");
        assertThat(csv).contains("2026-12-10,home,phone,en,80,35\n");
        assertThat(csv).contains("2026-12-10,'=bad,desktop,ms,12,9\n");
        assertThat(csv).doesNotContain("visitor_day_key");
    }
}
