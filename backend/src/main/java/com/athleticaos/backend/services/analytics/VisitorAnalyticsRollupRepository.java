package com.athleticaos.backend.services.analytics;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * JDBC persistence operations for nightly visitor analytics rollup and 90-day raw row retention.
 */
public interface VisitorAnalyticsRollupRepository {

    boolean tryAcquireAdvisoryLock();

    List<LocalDate> findDaysWithRawViewsBetween(Instant fromInclusive, Instant toExclusive);

    Set<LocalDate> findAlreadyRolledUpDaysBetween(LocalDate fromInclusive, LocalDate toInclusive);

    List<RawDimensionAggregate> aggregateRawViewsForWindow(Instant fromInclusive, Instant toExclusive);

    Map<String, UUID> resolveEntityIds(String entityType, Collection<String> entityRefs);

    int upsertDailyStats(List<DailyStatRow> rows);

    int deleteOldRawViewsBatch(Instant cutoffExclusive, int batchSize);

    record RawDimensionAggregate(
            String pageType,
            String entityType,
            String entityRef,
            String lang,
            String device,
            String referrerHost,
            String country,
            int views,
            int uniqueVisitors
    ) {
    }

    record DailyStatRow(
            LocalDate day,
            String pageType,
            String entityType,
            String entityRef,
            UUID entityId,
            String lang,
            String device,
            String referrerHost,
            String country,
            int views,
            int uniqueVisitors
    ) {
    }
}

@Repository
class JdbcVisitorAnalyticsRollupRepository implements VisitorAnalyticsRollupRepository {

    private static final String ADVISORY_LOCK_KEY = "athleticaos_visitor_analytics_rollup";

    private static final String UPSERT_DAILY_STATS_SQL = """
            INSERT INTO visitor_daily_stats (
                day,
                page_type,
                entity_type,
                entity_ref,
                entity_id,
                lang,
                device,
                referrer_host,
                country,
                views,
                unique_visitors,
                updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NOW())
            ON CONFLICT ON CONSTRAINT uq_visitor_daily_stats_dims DO UPDATE SET
                views = EXCLUDED.views,
                unique_visitors = EXCLUDED.unique_visitors,
                entity_id = COALESCE(EXCLUDED.entity_id, visitor_daily_stats.entity_id),
                updated_at = NOW()
            """;

    private static final String DELETE_OLD_RAW_BATCH_SQL = """
            DELETE FROM visitor_page_views
            WHERE id IN (
                SELECT id
                FROM visitor_page_views
                WHERE occurred_at < ?
                ORDER BY occurred_at
                LIMIT ?
            )
            """;

    private final JdbcTemplate jdbcTemplate;
    private final NamedParameterJdbcTemplate namedJdbcTemplate;

    JdbcVisitorAnalyticsRollupRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.namedJdbcTemplate = new NamedParameterJdbcTemplate(jdbcTemplate);
    }

    @Override
    public boolean tryAcquireAdvisoryLock() {
        Boolean acquired = jdbcTemplate.queryForObject(
                "SELECT pg_try_advisory_xact_lock(hashtext(?))",
                Boolean.class,
                ADVISORY_LOCK_KEY
        );
        return Boolean.TRUE.equals(acquired);
    }

    @Override
    public List<LocalDate> findDaysWithRawViewsBetween(Instant fromInclusive, Instant toExclusive) {
        String sql = """
                SELECT DISTINCT (occurred_at AT TIME ZONE 'Asia/Kuala_Lumpur')::date AS day
                FROM visitor_page_views
                WHERE occurred_at >= ? AND occurred_at < ?
                ORDER BY day
                """;
        return jdbcTemplate.query(
                sql,
                (rs, rowNum) -> rs.getDate("day").toLocalDate(),
                OffsetDateTime.ofInstant(fromInclusive, ZoneOffset.UTC),
                OffsetDateTime.ofInstant(toExclusive, ZoneOffset.UTC)
        );
    }

    @Override
    public Set<LocalDate> findAlreadyRolledUpDaysBetween(LocalDate fromInclusive, LocalDate toInclusive) {
        String sql = """
                SELECT DISTINCT day
                FROM visitor_daily_stats
                WHERE day >= ? AND day <= ?
                """;
        List<LocalDate> days = jdbcTemplate.query(
                sql,
                (rs, rowNum) -> rs.getDate("day").toLocalDate(),
                Date.valueOf(fromInclusive),
                Date.valueOf(toInclusive)
        );
        return new HashSet<>(days);
    }

    @Override
    public List<RawDimensionAggregate> aggregateRawViewsForWindow(Instant fromInclusive, Instant toExclusive) {
        String sql = """
                SELECT
                    page_type,
                    entity_type,
                    entity_ref,
                    lang,
                    device,
                    referrer_host,
                    country,
                    COUNT(*)::int AS views,
                    COUNT(DISTINCT visitor_day_key)::int AS unique_visitors
                FROM visitor_page_views
                WHERE occurred_at >= ? AND occurred_at < ?
                GROUP BY page_type, entity_type, entity_ref, lang, device, referrer_host, country
                """;
        return jdbcTemplate.query(
                sql,
                (rs, rowNum) -> new RawDimensionAggregate(
                        rs.getString("page_type"),
                        rs.getString("entity_type"),
                        rs.getString("entity_ref"),
                        rs.getString("lang"),
                        rs.getString("device"),
                        rs.getString("referrer_host"),
                        trimFixedChar(rs.getString("country")),
                        rs.getInt("views"),
                        rs.getInt("unique_visitors")
                ),
                OffsetDateTime.ofInstant(fromInclusive, ZoneOffset.UTC),
                OffsetDateTime.ofInstant(toExclusive, ZoneOffset.UTC)
        );
    }

    @Override
    public Map<String, UUID> resolveEntityIds(String entityType, Collection<String> entityRefs) {
        if (entityType == null || entityRefs == null || entityRefs.isEmpty()) {
            return Map.of();
        }
        String table;
        String refColumn;
        switch (entityType) {
            case "tournament" -> {
                table = "tournaments";
                refColumn = "slug";
            }
            case "team" -> {
                table = "teams";
                refColumn = "slug";
            }
            case "player" -> {
                table = "players";
                refColumn = "slug";
            }
            case "organisation" -> {
                table = "organisations";
                refColumn = "slug";
            }
            case "match" -> {
                table = "matches";
                refColumn = "match_code";
            }
            default -> {
                return Map.of();
            }
        }

        Map<String, UUID> resolved = new HashMap<>();
        Set<String> refSet = new HashSet<>();
        Set<UUID> uuidCandidates = new HashSet<>();
        for (String ref : entityRefs) {
            if (ref == null || ref.isBlank()) {
                continue;
            }
            refSet.add(ref);
            try {
                uuidCandidates.add(UUID.fromString(ref));
            } catch (IllegalArgumentException ignored) {
                // Not a UUID; slug/code lookup only
            }
        }

        if (!refSet.isEmpty()) {
            String byRefSql = "SELECT " + refColumn + " AS ref_val, id FROM " + table
                    + " WHERE " + refColumn + " IN (:refs)";
            namedJdbcTemplate.query(byRefSql, new MapSqlParameterSource("refs", refSet), rs -> {
                String refVal = rs.getString("ref_val");
                UUID id = rs.getObject("id", UUID.class);
                if (refVal != null && id != null) {
                    resolved.put(refVal, id);
                }
            });
        }

        if (!uuidCandidates.isEmpty()) {
            String byIdSql = "SELECT id FROM " + table + " WHERE id IN (:ids)";
            namedJdbcTemplate.query(byIdSql, new MapSqlParameterSource("ids", uuidCandidates), rs -> {
                UUID id = rs.getObject("id", UUID.class);
                if (id != null) {
                    resolved.putIfAbsent(id.toString(), id);
                }
            });
        }

        return resolved;
    }

    @Override
    public int upsertDailyStats(List<DailyStatRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return 0;
        }
        jdbcTemplate.batchUpdate(UPSERT_DAILY_STATS_SQL, rows, 500, (PreparedStatement ps, DailyStatRow row) -> {
            ps.setDate(1, Date.valueOf(row.day()));
            ps.setString(2, row.pageType());
            setNullableString(ps, 3, row.entityType());
            setNullableString(ps, 4, row.entityRef());
            if (row.entityId() == null) {
                ps.setNull(5, Types.OTHER);
            } else {
                ps.setObject(5, row.entityId());
            }
            ps.setString(6, row.lang());
            ps.setString(7, row.device());
            setNullableString(ps, 8, row.referrerHost());
            setNullableString(ps, 9, row.country());
            ps.setInt(10, row.views());
            ps.setInt(11, row.uniqueVisitors());
        });
        return rows.size();
    }

    @Override
    public int deleteOldRawViewsBatch(Instant cutoffExclusive, int batchSize) {
        return jdbcTemplate.update(
                DELETE_OLD_RAW_BATCH_SQL,
                OffsetDateTime.ofInstant(cutoffExclusive, ZoneOffset.UTC),
                batchSize
        );
    }

    private static void setNullableString(PreparedStatement ps, int index, String value) throws java.sql.SQLException {
        if (value == null) {
            ps.setNull(index, Types.VARCHAR);
        } else {
            ps.setString(index, value);
        }
    }

    private static String trimFixedChar(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
