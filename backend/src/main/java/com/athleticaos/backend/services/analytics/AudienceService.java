package com.athleticaos.backend.services.analytics;

import com.athleticaos.backend.dtos.analytics.AudienceDtos.AudienceBreakdownResponse;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.AudienceHourlyResponse;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.AudienceSummaryResponse;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.AudienceTopResponse;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.BreakdownRow;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.CsvExportRow;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.DailyPoint;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.HourlyPoint;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.TopEntityRow;
import com.athleticaos.backend.services.analytics.AudienceRepository.Dimension;
import com.athleticaos.backend.services.analytics.AudienceRepository.EntityDisplayInfo;
import com.athleticaos.backend.services.analytics.AudienceRepository.EntityType;
import com.athleticaos.backend.services.analytics.AudienceRepository.ResolvedEntityFilter;
import com.athleticaos.backend.services.analytics.AudienceRepository.SummaryTotals;
import com.athleticaos.backend.services.analytics.AudienceRepository.TopRawAggregate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Read-only query and aggregation service for the super-admin Audience page.
 * <p>
 * Exactness rule:
 * - Ranges starting within the 90-day raw retention window ({@code from >= today - 89 days}, MYT)
 *   compute all metrics directly from {@code visitor_page_views} with exact
 *   {@code COUNT(DISTINCT visitor_day_key)}.
 * - Ranges starting earlier read historical days before {@code today - 89 days} from
 *   {@code visitor_daily_stats}, flag {@code visitorsApproximate = true}, and expose
 *   {@code approximateBefore = today - 89 days}.
 */
@Service
public class AudienceService {

    public static final ZoneId REPORTING_ZONE = VisitorKeyService.REPORTING_ZONE;
    public static final int MAX_RANGE_DAYS = 366;
    public static final int RAW_RETENTION_DAYS = 90;
    static final int TOP_LIMIT = 20;
    static final int QUERY_CANDIDATE_LIMIT = 50;

    static final String METRIC_VISITORS = "visitors";
    static final String METRIC_VISITOR_DAYS = "visitor_days";

    private final AudienceRepository repository;
    private final Clock clock;

    @Autowired
    public AudienceService(AudienceRepository repository) {
        this(repository, Clock.systemUTC());
    }

    AudienceService(AudienceRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public AudienceSummaryResponse getSummary(
            LocalDate from,
            LocalDate to,
            String entityType,
            UUID entityId,
            String entityRef) {
        RangePlan plan = validateAndPlanRange(from, to);
        ResolvedEntityFilter filter = resolveOptionalFilter(entityType, entityId, entityRef);

        long totalViews = 0;
        long totalVisitors = 0;
        long phoneViews = 0;
        long msViews = 0;
        Map<LocalDate, DailyPoint> byDay = new HashMap<>();

        if (plan.hasDailySlice()) {
            SummaryTotals dailyTotals = repository.queryDailySummaryTotals(
                    plan.dailyFrom(), plan.dailyTo(), filter);
            if (dailyTotals != null) {
                totalViews += dailyTotals.views();
                totalVisitors += dailyTotals.visitors();
                phoneViews += dailyTotals.phoneViews();
                msViews += dailyTotals.msViews();
            }
            for (DailyPoint point : repository.queryDailySeries(plan.dailyFrom(), plan.dailyTo(), filter)) {
                byDay.put(point.day(), point);
            }
        }

        if (plan.hasRawSlice()) {
            SummaryTotals rawTotals = repository.queryRawSummaryTotals(
                    plan.rawStart(), plan.rawEnd(), filter);
            if (rawTotals != null) {
                totalViews += rawTotals.views();
                totalVisitors += rawTotals.visitors();
                phoneViews += rawTotals.phoneViews();
                msViews += rawTotals.msViews();
            }
            for (DailyPoint point : repository.queryRawDailySeries(plan.rawStart(), plan.rawEnd(), filter)) {
                byDay.put(point.day(), point);
            }
        }

        List<DailyPoint> series = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            series.add(byDay.getOrDefault(d, new DailyPoint(d, 0, 0)));
        }

        return new AudienceSummaryResponse(
                from,
                to,
                totalViews,
                totalVisitors,
                plan.visitorMetric(),
                plan.includesToday(),
                plan.visitorsApproximate(),
                plan.approximateBefore(),
                phoneViews,
                roundOneDecimal(phoneViews, totalViews),
                msViews,
                roundOneDecimal(msViews, totalViews),
                series
        );
    }

    public AudienceBreakdownResponse getBreakdown(
            LocalDate from,
            LocalDate to,
            String dimensionParam,
            String entityType,
            UUID entityId,
            String entityRef) {
        RangePlan plan = validateAndPlanRange(from, to);
        Dimension dimension = Dimension.fromParam(dimensionParam);
        ResolvedEntityFilter filter = resolveOptionalFilter(entityType, entityId, entityRef);

        Map<String, long[]> merged = new LinkedHashMap<>();
        int fetchLimit = (plan.hasDailySlice() && plan.hasRawSlice()) ? QUERY_CANDIDATE_LIMIT : TOP_LIMIT;

        if (plan.hasDailySlice()) {
            for (BreakdownRow row : repository.queryDailyBreakdown(
                    plan.dailyFrom(), plan.dailyTo(), dimension, filter, fetchLimit)) {
                accumulateBreakdown(merged, row);
            }
        }

        if (plan.hasRawSlice()) {
            for (BreakdownRow row : repository.queryRawBreakdown(
                    plan.rawStart(), plan.rawEnd(), dimension, filter, fetchLimit)) {
                accumulateBreakdown(merged, row);
            }
        }

        List<BreakdownRow> rows = merged.entrySet().stream()
                .map(e -> new BreakdownRow(e.getKey(), e.getValue()[0], e.getValue()[1]))
                .sorted(Comparator
                        .comparingLong(BreakdownRow::views).reversed()
                        .thenComparing(Comparator.comparingLong(BreakdownRow::visitors).reversed())
                        .thenComparing(BreakdownRow::value, Comparator.nullsLast(String::compareTo)))
                .limit(TOP_LIMIT)
                .toList();

        long totalViews = 0;
        if (plan.hasDailySlice()) {
            SummaryTotals t = repository.queryDailySummaryTotals(plan.dailyFrom(), plan.dailyTo(), filter);
            if (t != null) {
                totalViews += t.views();
            }
        }
        if (plan.hasRawSlice()) {
            SummaryTotals t = repository.queryRawSummaryTotals(plan.rawStart(), plan.rawEnd(), filter);
            if (t != null) {
                totalViews += t.views();
            }
        }

        return new AudienceBreakdownResponse(
                dimension.paramName(),
                plan.visitorMetric(),
                plan.visitorsApproximate(),
                plan.approximateBefore(),
                totalViews,
                rows
        );
    }

    public AudienceTopResponse getTopEntities(LocalDate from, LocalDate to, String entityTypeParam) {
        RangePlan plan = validateAndPlanRange(from, to);
        EntityType entityType = EntityType.fromParam(entityTypeParam);

        List<TopRawAggregate> candidates = new ArrayList<>();
        if (plan.hasDailySlice()) {
            candidates.addAll(repository.queryDailyTopEntities(
                    plan.dailyFrom(), plan.dailyTo(), entityType, QUERY_CANDIDATE_LIMIT));
        }
        if (plan.hasRawSlice()) {
            candidates.addAll(repository.queryRawTopEntities(
                    plan.rawStart(), plan.rawEnd(), entityType, QUERY_CANDIDATE_LIMIT));
        }

        if (candidates.isEmpty()) {
            return new AudienceTopResponse(
                    entityType.paramName(),
                    plan.visitorMetric(),
                    plan.visitorsApproximate(),
                    plan.approximateBefore(),
                    List.of()
            );
        }

        Set<UUID> ids = new HashSet<>();
        Set<String> refs = new HashSet<>();
        for (TopRawAggregate agg : candidates) {
            if (agg.entityId() != null) {
                ids.add(agg.entityId());
            }
            if (agg.entityRef() != null && !agg.entityRef().isBlank()) {
                refs.add(agg.entityRef());
            }
        }

        Map<String, EntityDisplayInfo> displayInfoMap = repository.resolveEntityDisplayInfo(entityType, ids, refs);

        record MutableTop(UUID entityId, String entityRef, String displayName, long[] counts) {
        }
        Map<String, MutableTop> merged = new LinkedHashMap<>();

        for (TopRawAggregate agg : candidates) {
            EntityDisplayInfo info = null;
            if (agg.entityId() != null) {
                info = displayInfoMap.get(agg.entityId().toString());
            }
            if (info == null && agg.entityRef() != null) {
                info = displayInfoMap.get(agg.entityRef());
            }

            UUID resolvedId = info != null ? info.id() : agg.entityId();
            String canonicalRef = info != null && info.canonicalRef() != null
                    ? info.canonicalRef()
                    : (agg.entityRef() != null ? agg.entityRef()
                    : (resolvedId != null ? resolvedId.toString() : ""));
            String displayName = info != null && info.displayName() != null && !info.displayName().isBlank()
                    ? info.displayName()
                    : canonicalRef;

            String mergeKey = resolvedId != null ? "id:" + resolvedId : "ref:" + canonicalRef;
            MutableTop existing = merged.get(mergeKey);
            if (existing == null) {
                merged.put(mergeKey, new MutableTop(
                        resolvedId, canonicalRef, displayName, new long[]{agg.views(), agg.visitors()}));
            } else {
                existing.counts()[0] += agg.views();
                existing.counts()[1] += agg.visitors();
            }
        }

        List<TopEntityRow> rows = merged.values().stream()
                .map(m -> new TopEntityRow(m.entityId(), m.entityRef(), m.displayName(), m.counts()[0], m.counts()[1]))
                .sorted(Comparator
                        .comparingLong(TopEntityRow::views).reversed()
                        .thenComparing(Comparator.comparingLong(TopEntityRow::visitors).reversed())
                        .thenComparing(TopEntityRow::displayName, Comparator.nullsLast(String::compareToIgnoreCase)))
                .limit(TOP_LIMIT)
                .toList();

        return new AudienceTopResponse(
                entityType.paramName(),
                plan.visitorMetric(),
                plan.visitorsApproximate(),
                plan.approximateBefore(),
                rows
        );
    }

    public AudienceHourlyResponse getHourly(
            LocalDate day,
            String entityType,
            UUID entityId,
            String entityRef) {
        if (day == null) {
            throw new IllegalArgumentException("Parameter 'day' is required.");
        }
        LocalDate today = todayMYT();
        LocalDate earliestRawDay = rawWindowStart(today);
        if (day.isAfter(today)) {
            throw new IllegalArgumentException("Parameter 'day' cannot be in the future.");
        }
        if (day.isBefore(earliestRawDay)) {
            throw new IllegalArgumentException(
                    "Hourly data is only available within the last " + RAW_RETENTION_DAYS + " days.");
        }

        ResolvedEntityFilter filter = resolveOptionalFilter(entityType, entityId, entityRef);
        boolean isToday = day.equals(today);
        Instant start = day.atStartOfDay(REPORTING_ZONE).toInstant();
        Instant end = isToday ? clock.instant() : day.plusDays(1).atStartOfDay(REPORTING_ZONE).toInstant();

        List<HourlyPoint> rawHours = repository.queryRawHourly(start, end, filter);
        Map<Integer, HourlyPoint> byHour = new HashMap<>();
        for (HourlyPoint p : rawHours) {
            byHour.put(p.hour(), p);
        }

        List<HourlyPoint> filled = new ArrayList<>(24);
        for (int h = 0; h < 24; h++) {
            filled.add(byHour.getOrDefault(h, new HourlyPoint(h, 0, 0)));
        }

        SummaryTotals totals = repository.queryRawSummaryTotals(start, end, filter);
        long totalViews = totals != null ? totals.views() : 0;
        long totalVisitors = totals != null ? totals.visitors() : 0;

        return new AudienceHourlyResponse(day, isToday, totalViews, totalVisitors, filled);
    }

    public String exportCsv(
            LocalDate from,
            LocalDate to,
            String entityType,
            UUID entityId,
            String entityRef) {
        RangePlan plan = validateAndPlanRange(from, to);
        ResolvedEntityFilter filter = resolveOptionalFilter(entityType, entityId, entityRef);

        List<CsvExportRow> rows = new ArrayList<>();
        if (plan.hasDailySlice()) {
            rows.addAll(repository.queryDailyCsvRows(plan.dailyFrom(), plan.dailyTo(), filter));
        }
        if (plan.hasRawSlice()) {
            rows.addAll(repository.queryRawCsvRows(plan.rawStart(), plan.rawEnd(), filter));
        }

        rows.sort(Comparator
                .comparing(CsvExportRow::day)
                .thenComparing(Comparator.comparingLong(CsvExportRow::views).reversed())
                .thenComparing(CsvExportRow::pageType, Comparator.nullsLast(String::compareTo))
                .thenComparing(CsvExportRow::device, Comparator.nullsLast(String::compareTo))
                .thenComparing(CsvExportRow::lang, Comparator.nullsLast(String::compareTo)));

        return AudienceCsvFormatter.format(rows);
    }

    // ─── Validation & planning ───────────────────────────────────────────────────────

    private RangePlan validateAndPlanRange(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw new IllegalArgumentException("Parameters 'from' and 'to' are required.");
        }
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("Parameter 'from' must not be after 'to'.");
        }
        LocalDate today = todayMYT();
        if (to.isAfter(today)) {
            throw new IllegalArgumentException("Parameter 'to' cannot be in the future.");
        }
        long inclusiveDays = ChronoUnit.DAYS.between(from, to) + 1;
        if (inclusiveDays > MAX_RANGE_DAYS) {
            throw new IllegalArgumentException("Date range cannot exceed " + MAX_RANGE_DAYS + " days.");
        }

        LocalDate rawStartDay = rawWindowStart(today);
        boolean approximate = from.isBefore(rawStartDay);
        LocalDate dailyFrom = null;
        LocalDate dailyTo = null;
        if (approximate) {
            dailyFrom = from;
            LocalDate dayBeforeRaw = rawStartDay.minusDays(1);
            dailyTo = to.isBefore(dayBeforeRaw) ? to : dayBeforeRaw;
        }

        Instant rawStart = null;
        Instant rawEnd = null;
        if (!to.isBefore(rawStartDay)) {
            LocalDate sliceStartDay = from.isBefore(rawStartDay) ? rawStartDay : from;
            rawStart = sliceStartDay.atStartOfDay(REPORTING_ZONE).toInstant();
            rawEnd = to.equals(today)
                    ? clock.instant()
                    : to.plusDays(1).atStartOfDay(REPORTING_ZONE).toInstant();
        }

        String visitorMetric = from.equals(to) ? METRIC_VISITORS : METRIC_VISITOR_DAYS;
        boolean includesToday = to.equals(today);

        return new RangePlan(
                dailyFrom,
                dailyTo,
                rawStart,
                rawEnd,
                visitorMetric,
                includesToday,
                approximate,
                approximate ? rawStartDay : null
        );
    }

    private ResolvedEntityFilter resolveOptionalFilter(String entityType, UUID entityId, String entityRef) {
        boolean hasType = entityType != null && !entityType.isBlank();
        boolean hasId = entityId != null;
        boolean hasRef = entityRef != null && !entityRef.isBlank();

        if (!hasType && !hasId && !hasRef) {
            return null;
        }
        if (!hasType) {
            throw new IllegalArgumentException("Parameter 'entityType' is required when filtering by entity.");
        }
        if (!hasId && !hasRef) {
            throw new IllegalArgumentException(
                    "Parameter 'entityId' or 'entityRef' is required when 'entityType' is provided.");
        }
        EntityType parsedType = EntityType.fromParam(entityType.trim());
        return repository.resolveEntityFilter(parsedType, entityId, hasRef ? entityRef.trim() : null);
    }

    private LocalDate todayMYT() {
        return LocalDate.now(clock.withZone(REPORTING_ZONE));
    }

    static LocalDate rawWindowStart(LocalDate todayMYT) {
        return todayMYT.minusDays(RAW_RETENTION_DAYS - 1L);
    }

    private static void accumulateBreakdown(Map<String, long[]> merged, BreakdownRow row) {
        String key = row.value();
        long[] acc = merged.computeIfAbsent(key, k -> new long[2]);
        acc[0] += row.views();
        acc[1] += row.visitors();
    }

    private static double roundOneDecimal(long part, long total) {
        if (total <= 0 || part <= 0) {
            return 0.0;
        }
        return Math.round((part * 1000.0) / total) / 10.0;
    }

    private record RangePlan(
            LocalDate dailyFrom,
            LocalDate dailyTo,
            Instant rawStart,
            Instant rawEnd,
            String visitorMetric,
            boolean includesToday,
            boolean visitorsApproximate,
            LocalDate approximateBefore
    ) {
        boolean hasDailySlice() {
            return dailyFrom != null && dailyTo != null && !dailyFrom.isAfter(dailyTo);
        }

        boolean hasRawSlice() {
            return rawStart != null && rawEnd != null && !Objects.equals(rawStart, rawEnd);
        }
    }
}
