package com.athleticaos.backend.dtos.analytics;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Read-only response DTOs for the super-admin Audience analytics endpoints ({@code /api/admin/audience/*}).
 * Never contains {@code visitor_day_key} or any visitor-identifying fields.
 */
public final class AudienceDtos {

    private AudienceDtos() {
    }

    public record DailyPoint(
            LocalDate day,
            long views,
            long visitors
    ) {
    }

    public record AudienceSummaryResponse(
            LocalDate from,
            LocalDate to,
            long totalViews,
            long totalVisitors,
            String visitorMetric,
            boolean includesToday,
            boolean visitorsApproximate,
            LocalDate approximateBefore,
            long phoneViews,
            double phoneSharePct,
            long msViews,
            double msSharePct,
            List<DailyPoint> series
    ) {
    }

    public record BreakdownRow(
            String value,
            long views,
            long visitors
    ) {
    }

    public record AudienceBreakdownResponse(
            String dimension,
            String visitorMetric,
            boolean visitorsApproximate,
            LocalDate approximateBefore,
            long totalViews,
            List<BreakdownRow> rows
    ) {
    }

    public record TopEntityRow(
            UUID entityId,
            String entityRef,
            String displayName,
            long views,
            long visitors
    ) {
    }

    public record AudienceTopResponse(
            String entityType,
            String visitorMetric,
            boolean visitorsApproximate,
            LocalDate approximateBefore,
            List<TopEntityRow> rows
    ) {
    }

    public record HourlyPoint(
            int hour,
            long views,
            long visitors
    ) {
    }

    public record AudienceHourlyResponse(
            LocalDate day,
            boolean isToday,
            long totalViews,
            long totalVisitors,
            List<HourlyPoint> hours
    ) {
    }

    public record CsvExportRow(
            LocalDate day,
            String pageType,
            String device,
            String lang,
            long views,
            long visitors
    ) {
    }
}
