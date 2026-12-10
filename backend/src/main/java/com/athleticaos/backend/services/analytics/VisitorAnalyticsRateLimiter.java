package com.athleticaos.backend.services.analytics;

import com.athleticaos.backend.config.VisitorAnalyticsProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory rate limiter for public visitor analytics page-view beacons.
 * Limits events per client IP within a rolling window (default: 120 events / 10 minutes),
 * following the same bounded-cache pattern as {@code CspReportRateLimiter}.
 */
@Component
public class VisitorAnalyticsRateLimiter {

    static final int DEFAULT_MAX_EVENTS = 120;
    static final Duration DEFAULT_WINDOW_DURATION = Duration.ofMinutes(10);
    static final int DEFAULT_MAX_ENTRIES = 50_000;
    private static final long CLEANUP_INTERVAL_MS = 10 * 60 * 1000L;

    private final Clock clock;
    private final int maxEvents;
    private final Duration windowDuration;
    private final int maxEntries;
    private final ConcurrentHashMap<String, List<Instant>> cache = new ConcurrentHashMap<>();
    private final Object capLock = new Object();

    @Autowired
    public VisitorAnalyticsRateLimiter(VisitorAnalyticsProperties properties) {
        this(
                Clock.systemUTC(),
                Math.max(1, properties.getRateLimitMaxEvents()),
                Duration.ofMinutes(Math.max(1, properties.getRateLimitWindowMinutes())),
                DEFAULT_MAX_ENTRIES
        );
    }

    public VisitorAnalyticsRateLimiter(Clock clock) {
        this(clock, DEFAULT_MAX_EVENTS, DEFAULT_WINDOW_DURATION, DEFAULT_MAX_ENTRIES);
    }

    VisitorAnalyticsRateLimiter(Clock clock, int maxEvents, Duration windowDuration, int maxEntries) {
        if (maxEvents < 1) {
            throw new IllegalArgumentException("maxEvents must be at least 1");
        }
        if (maxEntries < 1) {
            throw new IllegalArgumentException("maxEntries must be at least 1");
        }
        this.clock = clock;
        this.maxEvents = maxEvents;
        this.windowDuration = windowDuration;
        this.maxEntries = maxEntries;
    }

    /**
     * Atomically checks if the IP is under the limit and records one event if allowed.
     * Returns true if allowed, false if rate-limited.
     */
    public boolean tryAcquire(String ip) {
        if (ip == null || ip.isBlank()) {
            return true;
        }

        Instant now = clock.instant();
        enforceCapBeforeInsert(ip, now);
        Instant cutoff = now.minus(windowDuration);
        final boolean[] acquired = new boolean[1];

        cache.compute(ip, (key, existing) -> {
            List<Instant> timestamps = (existing == null) ? new ArrayList<>() : new ArrayList<>(existing);
            timestamps.removeIf(ts -> ts.isBefore(cutoff));

            if (timestamps.size() < maxEvents) {
                timestamps.add(now);
                acquired[0] = true;
            } else {
                acquired[0] = false;
            }
            return timestamps.isEmpty() ? null : timestamps;
        });

        return acquired[0];
    }

    @Scheduled(fixedRate = CLEANUP_INTERVAL_MS)
    public void evictExpired() {
        evictExpiredAt(clock.instant());
    }

    public void clear() {
        cache.clear();
    }

    int cacheSize() {
        return cache.size();
    }

    private void enforceCapBeforeInsert(String key, Instant now) {
        if (cache.containsKey(key) || cache.size() < maxEntries) {
            return;
        }
        synchronized (capLock) {
            if (cache.containsKey(key) || cache.size() < maxEntries) {
                return;
            }
            evictExpiredAt(now);
            if (cache.size() >= maxEntries) {
                String oldestKey = null;
                Instant oldestLatestTs = null;
                for (Map.Entry<String, List<Instant>> entry : cache.entrySet()) {
                    Instant latest = latestTimestamp(entry.getValue());
                    if (oldestLatestTs == null || latest.isBefore(oldestLatestTs)) {
                        oldestLatestTs = latest;
                        oldestKey = entry.getKey();
                    }
                }
                if (oldestKey != null) {
                    cache.remove(oldestKey);
                }
            }
        }
    }

    private void evictExpiredAt(Instant now) {
        Instant cutoff = now.minus(windowDuration);
        for (String key : cache.keySet()) {
            cache.computeIfPresent(key, (k, existing) -> {
                List<Instant> active = new ArrayList<>(existing.size());
                for (Instant ts : existing) {
                    if (!ts.isBefore(cutoff)) {
                        active.add(ts);
                    }
                }
                return active.isEmpty() ? null : active;
            });
        }
    }

    private static Instant latestTimestamp(List<Instant> timestamps) {
        if (timestamps == null || timestamps.isEmpty()) {
            return Instant.MIN;
        }
        Instant latest = timestamps.get(0);
        for (int i = 1; i < timestamps.size(); i++) {
            Instant ts = timestamps.get(i);
            if (ts.isAfter(latest)) {
                latest = ts;
            }
        }
        return latest;
    }
}
