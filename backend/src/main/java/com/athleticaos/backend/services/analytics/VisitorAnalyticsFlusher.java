package com.athleticaos.backend.services.analytics;

import com.athleticaos.backend.config.VisitorAnalyticsProperties;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.PreparedStatement;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Drains {@link VisitorAnalyticsBuffer} into {@code visitor_page_views} using JDBC batch inserts.
 * <p>
 * Runs on its own single-thread daemon {@link ScheduledExecutorService} so it never shares or
 * contends with Spring's global single-thread {@code @Scheduled} executor.
 */
@Slf4j
@Component
public class VisitorAnalyticsFlusher {

    static final String INSERT_SQL = """
            INSERT INTO visitor_page_views (
                occurred_at,
                page_type,
                entity_type,
                entity_ref,
                route_template,
                lang,
                device,
                referrer_host,
                country,
                visitor_day_key
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private static final int MAX_BATCHES_PER_TICK = 25;

    private final VisitorAnalyticsBuffer buffer;
    private final JdbcTemplate jdbcTemplate;
    private final long flushIntervalMs;
    private final int flushBatchSize;
    private final ScheduledExecutorService scheduler;

    @Autowired
    public VisitorAnalyticsFlusher(
            VisitorAnalyticsBuffer buffer,
            JdbcTemplate jdbcTemplate,
            VisitorAnalyticsProperties properties) {
        this(
                buffer,
                jdbcTemplate,
                Math.max(500L, properties.getFlushIntervalMs()),
                Math.max(1, properties.getFlushBatchSize())
        );
    }

    VisitorAnalyticsFlusher(
            VisitorAnalyticsBuffer buffer,
            JdbcTemplate jdbcTemplate,
            long flushIntervalMs,
            int flushBatchSize) {
        this.buffer = buffer;
        this.jdbcTemplate = jdbcTemplate;
        this.flushIntervalMs = flushIntervalMs;
        this.flushBatchSize = flushBatchSize;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "visitor-analytics-flusher");
            t.setDaemon(true);
            return t;
        });
    }

    @PostConstruct
    void start() {
        scheduler.scheduleWithFixedDelay(
                this::flushPendingSafely,
                flushIntervalMs,
                flushIntervalMs,
                TimeUnit.MILLISECONDS
        );
    }

    @PreDestroy
    void stop() {
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            scheduler.shutdownNow();
        }
        flushAllSafely();
    }

    /**
     * Drains up to {@code MAX_BATCHES_PER_TICK} batches from the buffer.
     * Returns the total number of events inserted.
     */
    public int flushPending() {
        int totalInserted = 0;
        List<VisitorPageViewEvent> batch = new ArrayList<>(flushBatchSize);
        for (int i = 0; i < MAX_BATCHES_PER_TICK; i++) {
            batch.clear();
            int drained = buffer.drainTo(batch, flushBatchSize);
            if (drained == 0) {
                break;
            }
            insertBatch(batch);
            totalInserted += drained;
            if (drained < flushBatchSize) {
                break;
            }
        }
        return totalInserted;
    }

    void flushPendingSafely() {
        List<VisitorPageViewEvent> batch = new ArrayList<>(flushBatchSize);
        for (int i = 0; i < MAX_BATCHES_PER_TICK; i++) {
            batch.clear();
            int drained = buffer.drainTo(batch, flushBatchSize);
            if (drained == 0) {
                break;
            }
            try {
                insertBatch(batch);
            } catch (RuntimeException e) {
                log.warn("Visitor analytics batch flush failed: {} (batchSize={})",
                        e.getClass().getSimpleName(), batch.size());
                return;
            }
            if (drained < flushBatchSize) {
                break;
            }
        }
    }

    private void flushAllSafely() {
        List<VisitorPageViewEvent> batch = new ArrayList<>(flushBatchSize);
        while (true) {
            batch.clear();
            int drained = buffer.drainTo(batch, flushBatchSize);
            if (drained == 0) {
                break;
            }
            try {
                insertBatch(batch);
            } catch (RuntimeException e) {
                log.warn("Visitor analytics shutdown drain failed: {} (batchSize={})",
                        e.getClass().getSimpleName(), batch.size());
                return;
            }
        }
    }

    private void insertBatch(List<VisitorPageViewEvent> batch) {
        jdbcTemplate.batchUpdate(INSERT_SQL, batch, batch.size(), (PreparedStatement ps, VisitorPageViewEvent ev) -> {
            ps.setObject(1, OffsetDateTime.ofInstant(ev.occurredAt(), ZoneOffset.UTC));
            ps.setString(2, ev.pageType());
            setNullableString(ps, 3, ev.entityType());
            setNullableString(ps, 4, ev.entityRef());
            ps.setString(5, ev.routeTemplate());
            ps.setString(6, ev.lang());
            ps.setString(7, ev.device());
            setNullableString(ps, 8, ev.referrerHost());
            setNullableString(ps, 9, ev.country());
            ps.setString(10, ev.visitorDayKey());
        });
    }

    private static void setNullableString(PreparedStatement ps, int index, String value) throws java.sql.SQLException {
        if (value == null) {
            ps.setNull(index, Types.VARCHAR);
        } else {
            ps.setString(index, value);
        }
    }
}
