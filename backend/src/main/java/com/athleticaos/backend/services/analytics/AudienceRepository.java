package com.athleticaos.backend.services.analytics;

import com.athleticaos.backend.dtos.analytics.AudienceDtos.BreakdownRow;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.CsvExportRow;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.DailyPoint;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.HourlyPoint;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Read-only JDBC queries for the super-admin Audience dashboard.
 * <p>
 * Uses {@link NamedParameterJdbcTemplate} with parameterised SQL only and targets the indexes
 * created in {@code V178__visitor_analytics.sql}. Never selects or returns {@code visitor_day_key}.
 */
public interface AudienceRepository {

    enum Dimension {
        PAGE_TYPE("page_type", "page_type", "page_type"),
        DEVICE("device", "device", "device"),
        LANG("lang", "lang", "lang"),
        COUNTRY("country", "NULLIF(BTRIM(country), '')", "NULLIF(BTRIM(country), '')"),
        REFERRER_HOST("referrer_host", "referrer_host", "referrer_host");

        private final String paramName;
        private final String rawExpr;
        private final String dailyExpr;

        Dimension(String paramName, String rawExpr, String dailyExpr) {
            this.paramName = paramName;
            this.rawExpr = rawExpr;
            this.dailyExpr = dailyExpr;
        }

        public String paramName() {
            return paramName;
        }

        public String rawExpr() {
            return rawExpr;
        }

        public String dailyExpr() {
            return dailyExpr;
        }

        public static Dimension fromParam(String value) {
            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException("Parameter 'dimension' is required.");
            }
            for (Dimension d : values()) {
                if (d.paramName.equals(value)) {
                    return d;
                }
            }
            throw new IllegalArgumentException(
                    "Invalid dimension '" + value + "'. Allowed: page_type, device, lang, country, referrer_host.");
        }
    }

    enum EntityType {
        TOURNAMENT("tournament"),
        TEAM("team"),
        PLAYER("player"),
        ORGANISATION("organisation"),
        MATCH("match");

        private final String paramName;

        EntityType(String paramName) {
            this.paramName = paramName;
        }

        public String paramName() {
            return paramName;
        }

        public static EntityType fromParam(String value) {
            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException("Parameter 'entityType' is required.");
            }
            for (EntityType t : values()) {
                if (t.paramName.equals(value)) {
                    return t;
                }
            }
            throw new IllegalArgumentException(
                    "Invalid entityType '" + value + "'. Allowed: tournament, team, player, organisation, match.");
        }
    }

    record ResolvedEntityFilter(
            EntityType entityType,
            UUID entityId,
            Set<String> entityRefs
    ) {
    }

    record SummaryTotals(
            long views,
            long visitors,
            long phoneViews,
            long msViews
    ) {
    }

    record TopRawAggregate(
            UUID entityId,
            String entityRef,
            long views,
            long visitors
    ) {
    }

    record EntityDisplayInfo(
            UUID id,
            String canonicalRef,
            String displayName
    ) {
    }

    ResolvedEntityFilter resolveEntityFilter(EntityType entityType, UUID entityId, String entityRef);

    // ─── Raw table (visitor_page_views) queries — exact visitor_day_key distincts ────

    SummaryTotals queryRawSummaryTotals(Instant startInclusive, Instant endExclusive, ResolvedEntityFilter filter);

    List<DailyPoint> queryRawDailySeries(Instant startInclusive, Instant endExclusive, ResolvedEntityFilter filter);

    List<BreakdownRow> queryRawBreakdown(
            Instant startInclusive,
            Instant endExclusive,
            Dimension dimension,
            ResolvedEntityFilter filter,
            int limit);

    List<TopRawAggregate> queryRawTopEntities(
            Instant startInclusive,
            Instant endExclusive,
            EntityType entityType,
            int limit);

    List<HourlyPoint> queryRawHourly(Instant startInclusive, Instant endExclusive, ResolvedEntityFilter filter);

    List<CsvExportRow> queryRawCsvRows(Instant startInclusive, Instant endExclusive, ResolvedEntityFilter filter);

    // ─── Rollup table (visitor_daily_stats) queries — historical (> 90 days) ────────

    SummaryTotals queryDailySummaryTotals(LocalDate fromInclusive, LocalDate toInclusive, ResolvedEntityFilter filter);

    List<DailyPoint> queryDailySeries(LocalDate fromInclusive, LocalDate toInclusive, ResolvedEntityFilter filter);

    List<BreakdownRow> queryDailyBreakdown(
            LocalDate fromInclusive,
            LocalDate toInclusive,
            Dimension dimension,
            ResolvedEntityFilter filter,
            int limit);

    List<TopRawAggregate> queryDailyTopEntities(
            LocalDate fromInclusive,
            LocalDate toInclusive,
            EntityType entityType,
            int limit);

    List<CsvExportRow> queryDailyCsvRows(LocalDate fromInclusive, LocalDate toInclusive, ResolvedEntityFilter filter);

    // ─── Entity display-name resolution ──────────────────────────────────────────────

    Map<String, EntityDisplayInfo> resolveEntityDisplayInfo(
            EntityType entityType,
            Collection<UUID> entityIds,
            Collection<String> entityRefs);
}

@Repository
class JdbcAudienceRepository implements AudienceRepository {

    private final NamedParameterJdbcTemplate jdbc;

    JdbcAudienceRepository(JdbcTemplate jdbcTemplate) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbcTemplate);
    }

    @Override
    public ResolvedEntityFilter resolveEntityFilter(EntityType entityType, UUID entityId, String entityRef) {
        Set<String> refs = new LinkedHashSet<>();
        UUID resolvedId = entityId;
        if (entityRef != null && !entityRef.isBlank()) {
            refs.add(entityRef.trim());
            if (resolvedId == null) {
                try {
                    resolvedId = UUID.fromString(entityRef.trim());
                } catch (IllegalArgumentException ignored) {
                    // Slug or match_code
                }
            }
        }
        if (resolvedId != null) {
            refs.add(resolvedId.toString());
        }

        String table;
        String refCol;
        switch (entityType) {
            case TOURNAMENT -> {
                table = "tournaments";
                refCol = "slug";
            }
            case TEAM -> {
                table = "teams";
                refCol = "slug";
            }
            case PLAYER -> {
                table = "players";
                refCol = "slug";
            }
            case ORGANISATION -> {
                table = "organisations";
                refCol = "slug";
            }
            case MATCH -> {
                table = "matches";
                refCol = "match_code";
            }
            default -> throw new IllegalArgumentException("Unsupported entityType: " + entityType);
        }

        if (resolvedId != null) {
            String sql = "SELECT id, " + refCol + " AS ref_val FROM " + table + " WHERE id = :id";
            List<Map<String, Object>> found = jdbc.queryForList(sql, new MapSqlParameterSource("id", resolvedId));
            if (!found.isEmpty()) {
                Object refVal = found.get(0).get("ref_val");
                if (refVal instanceof String s && !s.isBlank()) {
                    refs.add(s);
                }
                return new ResolvedEntityFilter(entityType, resolvedId, Set.copyOf(refs));
            }
        }

        if (entityRef != null && !entityRef.isBlank()) {
            String sql = "SELECT id, " + refCol + " AS ref_val FROM " + table + " WHERE " + refCol + " = :ref";
            List<Map<String, Object>> found = jdbc.queryForList(sql, new MapSqlParameterSource("ref", entityRef.trim()));
            if (!found.isEmpty()) {
                UUID id = (UUID) found.get(0).get("id");
                Object refVal = found.get(0).get("ref_val");
                if (id != null) {
                    resolvedId = id;
                    refs.add(id.toString());
                }
                if (refVal instanceof String s && !s.isBlank()) {
                    refs.add(s);
                }
            }
        }

        return new ResolvedEntityFilter(entityType, resolvedId, Set.copyOf(refs));
    }

    // ─── Raw table queries (visitor_page_views) ──────────────────────────────────────

    @Override
    public SummaryTotals queryRawSummaryTotals(
            Instant startInclusive,
            Instant endExclusive,
            ResolvedEntityFilter filter) {
        MapSqlParameterSource params = rawTimeParams(startInclusive, endExclusive);
        String filterSql = appendRawEntityFilter(params, filter);
        String sql = """
                SELECT
                    COUNT(*)::bigint AS views,
                    COUNT(DISTINCT visitor_day_key)::bigint AS visitors,
                    COUNT(*) FILTER (WHERE device = 'phone')::bigint AS phone_views,
                    COUNT(*) FILTER (WHERE lang = 'ms')::bigint AS ms_views
                FROM visitor_page_views
                WHERE occurred_at >= :start AND occurred_at < :end
                """ + filterSql;

        return jdbc.queryForObject(sql, params, (rs, rowNum) -> new SummaryTotals(
                rs.getLong("views"),
                rs.getLong("visitors"),
                rs.getLong("phone_views"),
                rs.getLong("ms_views")
        ));
    }

    @Override
    public List<DailyPoint> queryRawDailySeries(
            Instant startInclusive,
            Instant endExclusive,
            ResolvedEntityFilter filter) {
        MapSqlParameterSource params = rawTimeParams(startInclusive, endExclusive);
        String filterSql = appendRawEntityFilter(params, filter);
        String sql = """
                SELECT
                    (occurred_at AT TIME ZONE 'Asia/Kuala_Lumpur')::date AS day,
                    COUNT(*)::bigint AS views,
                    COUNT(DISTINCT visitor_day_key)::bigint AS visitors
                FROM visitor_page_views
                WHERE occurred_at >= :start AND occurred_at < :end
                """ + filterSql + """
                GROUP BY 1
                ORDER BY 1
                """;

        return jdbc.query(sql, params, (rs, rowNum) -> new DailyPoint(
                rs.getDate("day").toLocalDate(),
                rs.getLong("views"),
                rs.getLong("visitors")
        ));
    }

    @Override
    public List<BreakdownRow> queryRawBreakdown(
            Instant startInclusive,
            Instant endExclusive,
            Dimension dimension,
            ResolvedEntityFilter filter,
            int limit) {
        MapSqlParameterSource params = rawTimeParams(startInclusive, endExclusive)
                .addValue("limit", limit);
        String filterSql = appendRawEntityFilter(params, filter);
        String dimExpr = dimension.rawExpr();
        String sql = "SELECT " + dimExpr + " AS dim_val, "
                + "COUNT(*)::bigint AS views, "
                + "COUNT(DISTINCT visitor_day_key)::bigint AS visitors "
                + "FROM visitor_page_views "
                + "WHERE occurred_at >= :start AND occurred_at < :end "
                + filterSql
                + "GROUP BY 1 "
                + "ORDER BY views DESC, visitors DESC, dim_val ASC NULLS LAST "
                + "LIMIT :limit";

        return jdbc.query(sql, params, (rs, rowNum) -> new BreakdownRow(
                trimOrNull(rs.getString("dim_val")),
                rs.getLong("views"),
                rs.getLong("visitors")
        ));
    }

    @Override
    public List<TopRawAggregate> queryRawTopEntities(
            Instant startInclusive,
            Instant endExclusive,
            EntityType entityType,
            int limit) {
        MapSqlParameterSource params = rawTimeParams(startInclusive, endExclusive)
                .addValue("entityType", entityType.paramName())
                .addValue("limit", limit);
        String sql = """
                SELECT
                    entity_ref,
                    COUNT(*)::bigint AS views,
                    COUNT(DISTINCT visitor_day_key)::bigint AS visitors
                FROM visitor_page_views
                WHERE occurred_at >= :start AND occurred_at < :end
                  AND entity_type = :entityType
                  AND entity_ref IS NOT NULL
                GROUP BY entity_ref
                ORDER BY views DESC, visitors DESC, entity_ref ASC
                LIMIT :limit
                """;

        return jdbc.query(sql, params, (rs, rowNum) -> new TopRawAggregate(
                null,
                rs.getString("entity_ref"),
                rs.getLong("views"),
                rs.getLong("visitors")
        ));
    }

    @Override
    public List<HourlyPoint> queryRawHourly(
            Instant startInclusive,
            Instant endExclusive,
            ResolvedEntityFilter filter) {
        MapSqlParameterSource params = rawTimeParams(startInclusive, endExclusive);
        String filterSql = appendRawEntityFilter(params, filter);
        String sql = """
                SELECT
                    EXTRACT(HOUR FROM (occurred_at AT TIME ZONE 'Asia/Kuala_Lumpur'))::int AS hour_of_day,
                    COUNT(*)::bigint AS views,
                    COUNT(DISTINCT visitor_day_key)::bigint AS visitors
                FROM visitor_page_views
                WHERE occurred_at >= :start AND occurred_at < :end
                """ + filterSql + """
                GROUP BY 1
                ORDER BY 1
                """;

        return jdbc.query(sql, params, (rs, rowNum) -> new HourlyPoint(
                rs.getInt("hour_of_day"),
                rs.getLong("views"),
                rs.getLong("visitors")
        ));
    }

    @Override
    public List<CsvExportRow> queryRawCsvRows(
            Instant startInclusive,
            Instant endExclusive,
            ResolvedEntityFilter filter) {
        MapSqlParameterSource params = rawTimeParams(startInclusive, endExclusive);
        String filterSql = appendRawEntityFilter(params, filter);
        String sql = """
                SELECT
                    (occurred_at AT TIME ZONE 'Asia/Kuala_Lumpur')::date AS day,
                    page_type,
                    device,
                    lang,
                    COUNT(*)::bigint AS views,
                    COUNT(DISTINCT visitor_day_key)::bigint AS visitors
                FROM visitor_page_views
                WHERE occurred_at >= :start AND occurred_at < :end
                """ + filterSql + """
                GROUP BY 1, page_type, device, lang
                ORDER BY 1 ASC, views DESC, page_type ASC, device ASC, lang ASC
                """;

        return jdbc.query(sql, params, (rs, rowNum) -> new CsvExportRow(
                rs.getDate("day").toLocalDate(),
                rs.getString("page_type"),
                rs.getString("device"),
                rs.getString("lang"),
                rs.getLong("views"),
                rs.getLong("visitors")
        ));
    }

    // ─── Daily stats queries (visitor_daily_stats) ───────────────────────────────────

    @Override
    public SummaryTotals queryDailySummaryTotals(
            LocalDate fromInclusive,
            LocalDate toInclusive,
            ResolvedEntityFilter filter) {
        MapSqlParameterSource params = dailyDateParams(fromInclusive, toInclusive);
        String filterSql = appendDailyEntityFilter(params, filter);
        String sql = """
                SELECT
                    COALESCE(SUM(views), 0)::bigint AS views,
                    COALESCE(SUM(unique_visitors), 0)::bigint AS visitors,
                    COALESCE(SUM(CASE WHEN device = 'phone' THEN views ELSE 0 END), 0)::bigint AS phone_views,
                    COALESCE(SUM(CASE WHEN lang = 'ms' THEN views ELSE 0 END), 0)::bigint AS ms_views
                FROM visitor_daily_stats
                WHERE day >= :fromDay AND day <= :toDay
                """ + filterSql;

        return jdbc.queryForObject(sql, params, (rs, rowNum) -> new SummaryTotals(
                rs.getLong("views"),
                rs.getLong("visitors"),
                rs.getLong("phone_views"),
                rs.getLong("ms_views")
        ));
    }

    @Override
    public List<DailyPoint> queryDailySeries(
            LocalDate fromInclusive,
            LocalDate toInclusive,
            ResolvedEntityFilter filter) {
        MapSqlParameterSource params = dailyDateParams(fromInclusive, toInclusive);
        String filterSql = appendDailyEntityFilter(params, filter);
        String sql = """
                SELECT
                    day,
                    COALESCE(SUM(views), 0)::bigint AS views,
                    COALESCE(SUM(unique_visitors), 0)::bigint AS visitors
                FROM visitor_daily_stats
                WHERE day >= :fromDay AND day <= :toDay
                """ + filterSql + """
                GROUP BY day
                ORDER BY day
                """;

        return jdbc.query(sql, params, (rs, rowNum) -> new DailyPoint(
                rs.getDate("day").toLocalDate(),
                rs.getLong("views"),
                rs.getLong("visitors")
        ));
    }

    @Override
    public List<BreakdownRow> queryDailyBreakdown(
            LocalDate fromInclusive,
            LocalDate toInclusive,
            Dimension dimension,
            ResolvedEntityFilter filter,
            int limit) {
        MapSqlParameterSource params = dailyDateParams(fromInclusive, toInclusive)
                .addValue("limit", limit);
        String filterSql = appendDailyEntityFilter(params, filter);
        String dimExpr = dimension.dailyExpr();
        String sql = "SELECT " + dimExpr + " AS dim_val, "
                + "COALESCE(SUM(views), 0)::bigint AS views, "
                + "COALESCE(SUM(unique_visitors), 0)::bigint AS visitors "
                + "FROM visitor_daily_stats "
                + "WHERE day >= :fromDay AND day <= :toDay "
                + filterSql
                + "GROUP BY 1 "
                + "ORDER BY views DESC, visitors DESC, dim_val ASC NULLS LAST "
                + "LIMIT :limit";

        return jdbc.query(sql, params, (rs, rowNum) -> new BreakdownRow(
                trimOrNull(rs.getString("dim_val")),
                rs.getLong("views"),
                rs.getLong("visitors")
        ));
    }

    @Override
    public List<TopRawAggregate> queryDailyTopEntities(
            LocalDate fromInclusive,
            LocalDate toInclusive,
            EntityType entityType,
            int limit) {
        MapSqlParameterSource params = dailyDateParams(fromInclusive, toInclusive)
                .addValue("entityType", entityType.paramName())
                .addValue("limit", limit);
        String sql = """
                SELECT
                    entity_id,
                    entity_ref,
                    COALESCE(SUM(views), 0)::bigint AS views,
                    COALESCE(SUM(unique_visitors), 0)::bigint AS visitors
                FROM visitor_daily_stats
                WHERE day >= :fromDay AND day <= :toDay
                  AND entity_type = :entityType
                  AND (entity_id IS NOT NULL OR entity_ref IS NOT NULL)
                GROUP BY entity_id, entity_ref
                ORDER BY views DESC, visitors DESC
                LIMIT :limit
                """;

        return jdbc.query(sql, params, (rs, rowNum) -> new TopRawAggregate(
                rs.getObject("entity_id", UUID.class),
                rs.getString("entity_ref"),
                rs.getLong("views"),
                rs.getLong("visitors")
        ));
    }

    @Override
    public List<CsvExportRow> queryDailyCsvRows(
            LocalDate fromInclusive,
            LocalDate toInclusive,
            ResolvedEntityFilter filter) {
        MapSqlParameterSource params = dailyDateParams(fromInclusive, toInclusive);
        String filterSql = appendDailyEntityFilter(params, filter);
        String sql = """
                SELECT
                    day,
                    page_type,
                    device,
                    lang,
                    COALESCE(SUM(views), 0)::bigint AS views,
                    COALESCE(SUM(unique_visitors), 0)::bigint AS visitors
                FROM visitor_daily_stats
                WHERE day >= :fromDay AND day <= :toDay
                """ + filterSql + """
                GROUP BY day, page_type, device, lang
                ORDER BY day ASC, views DESC, page_type ASC, device ASC, lang ASC
                """;

        return jdbc.query(sql, params, (rs, rowNum) -> new CsvExportRow(
                rs.getDate("day").toLocalDate(),
                rs.getString("page_type"),
                rs.getString("device"),
                rs.getString("lang"),
                rs.getLong("views"),
                rs.getLong("visitors")
        ));
    }

    // ─── Entity display-name resolution ──────────────────────────────────────────────

    @Override
    public Map<String, EntityDisplayInfo> resolveEntityDisplayInfo(
            EntityType entityType,
            Collection<UUID> entityIds,
            Collection<String> entityRefs) {
        Set<UUID> idSet = new HashSet<>();
        if (entityIds != null) {
            for (UUID id : entityIds) {
                if (id != null) {
                    idSet.add(id);
                }
            }
        }
        Set<String> refSet = new HashSet<>();
        if (entityRefs != null) {
            for (String ref : entityRefs) {
                if (ref != null && !ref.isBlank()) {
                    String trimmed = ref.trim();
                    refSet.add(trimmed);
                    try {
                        idSet.add(UUID.fromString(trimmed));
                    } catch (IllegalArgumentException ignored) {
                        // Not a UUID; lookup by slug/code
                    }
                }
            }
        }
        if (idSet.isEmpty() && refSet.isEmpty()) {
            return Map.of();
        }

        List<String> whereParts = new ArrayList<>(2);
        MapSqlParameterSource params = new MapSqlParameterSource();
        String baseSql;
        String idCol;
        String refCol;

        switch (entityType) {
            case TOURNAMENT -> {
                baseSql = "SELECT id, slug AS canonical_ref, name AS display_name FROM tournaments";
                idCol = "id";
                refCol = "slug";
            }
            case TEAM -> {
                baseSql = "SELECT id, slug AS canonical_ref, name AS display_name FROM teams";
                idCol = "id";
                refCol = "slug";
            }
            case PLAYER -> {
                baseSql = """
                        SELECT
                            p.id,
                            p.slug AS canonical_ref,
                            NULLIF(BTRIM(CONCAT_WS(' ', NULLIF(BTRIM(per.first_name), ''), NULLIF(BTRIM(per.last_name), ''))), '') AS display_name
                        FROM players p
                        LEFT JOIN persons per ON p.person_id = per.id
                        """;
                idCol = "p.id";
                refCol = "p.slug";
            }
            case ORGANISATION -> {
                baseSql = "SELECT id, slug AS canonical_ref, name AS display_name FROM organisations";
                idCol = "id";
                refCol = "slug";
            }
            case MATCH -> {
                baseSql = """
                        SELECT
                            m.id,
                            m.match_code AS canonical_ref,
                            CASE
                                WHEN COALESCE(NULLIF(BTRIM(ht.name), ''), NULLIF(BTRIM(m.home_team_placeholder), '')) IS NOT NULL
                                 AND COALESCE(NULLIF(BTRIM(at.name), ''), NULLIF(BTRIM(m.away_team_placeholder), '')) IS NOT NULL
                                THEN COALESCE(NULLIF(BTRIM(ht.name), ''), NULLIF(BTRIM(m.home_team_placeholder), ''))
                                     || ' v '
                                     || COALESCE(NULLIF(BTRIM(at.name), ''), NULLIF(BTRIM(m.away_team_placeholder), ''))
                                ELSE NULLIF(BTRIM(m.match_code), '')
                            END AS display_name
                        FROM matches m
                        LEFT JOIN teams ht ON m.home_team_id = ht.id
                        LEFT JOIN teams at ON m.away_team_id = at.id
                        """;
                idCol = "m.id";
                refCol = "m.match_code";
            }
            default -> {
                return Map.of();
            }
        }

        if (!idSet.isEmpty()) {
            whereParts.add(idCol + " IN (:ids)");
            params.addValue("ids", idSet);
        }
        if (!refSet.isEmpty()) {
            whereParts.add(refCol + " IN (:refs)");
            params.addValue("refs", refSet);
        }

        String sql = baseSql + " WHERE " + String.join(" OR ", whereParts);
        Map<String, EntityDisplayInfo> result = new HashMap<>();
        jdbc.query(sql, params, rs -> {
            UUID id = rs.getObject("id", UUID.class);
            String canonicalRef = trimOrNull(rs.getString("canonical_ref"));
            String displayName = trimOrNull(rs.getString("display_name"));
            if (id != null) {
                EntityDisplayInfo info = new EntityDisplayInfo(
                        id,
                        canonicalRef != null ? canonicalRef : id.toString(),
                        displayName
                );
                result.put(id.toString(), info);
                if (canonicalRef != null) {
                    result.put(canonicalRef, info);
                }
            }
        });
        return result;
    }

    // ─── Helpers ─────────────────────────────────────────────────────────────────────

    private static MapSqlParameterSource rawTimeParams(Instant startInclusive, Instant endExclusive) {
        return new MapSqlParameterSource()
                .addValue("start", OffsetDateTime.ofInstant(startInclusive, ZoneOffset.UTC))
                .addValue("end", OffsetDateTime.ofInstant(endExclusive, ZoneOffset.UTC));
    }

    private static MapSqlParameterSource dailyDateParams(LocalDate fromInclusive, LocalDate toInclusive) {
        return new MapSqlParameterSource()
                .addValue("fromDay", Date.valueOf(fromInclusive))
                .addValue("toDay", Date.valueOf(toInclusive));
    }

    private static String appendRawEntityFilter(MapSqlParameterSource params, ResolvedEntityFilter filter) {
        if (filter == null) {
            return "";
        }
        params.addValue("filterEntityType", filter.entityType().paramName());
        if (filter.entityRefs() == null || filter.entityRefs().isEmpty()) {
            return " AND 1 = 0 ";
        }
        params.addValue("filterEntityRefs", filter.entityRefs());
        return " AND entity_type = :filterEntityType AND entity_ref IN (:filterEntityRefs) ";
    }

    private static String appendDailyEntityFilter(MapSqlParameterSource params, ResolvedEntityFilter filter) {
        if (filter == null) {
            return "";
        }
        params.addValue("filterEntityType", filter.entityType().paramName());
        if (filter.entityId() != null) {
            params.addValue("filterEntityId", filter.entityId());
            return " AND entity_type = :filterEntityType AND entity_id = :filterEntityId ";
        }
        if (filter.entityRefs() == null || filter.entityRefs().isEmpty()) {
            return " AND 1 = 0 ";
        }
        params.addValue("filterEntityRefs", filter.entityRefs());
        return " AND entity_type = :filterEntityType AND entity_ref IN (:filterEntityRefs) ";
    }

    private static String trimOrNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
