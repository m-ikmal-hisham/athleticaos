package com.athleticaos.backend.services;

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
 * In-memory rate limiter for public CSP violation reports.
 * Limits reports to a maximum of 60 per IP address within a rolling 10-minute window.
 */
@Component
public class CspReportRateLimiter {

    static final int MAX_REPORTS = 60;
    static final Duration WINDOW_DURATION = Duration.ofMinutes(10);
    static final int DEFAULT_MAX_ENTRIES = 50_000;
    private static final long CLEANUP_INTERVAL_MS = 10 * 60 * 1000L;

    private final Clock clock;
    private final int maxEntries;
    private final ConcurrentHashMap<String, List<Instant>> cache = new ConcurrentHashMap<>();
    private final Object capLock = new Object();

    @Autowired
    public CspReportRateLimiter() {
        this(Clock.systemUTC(), DEFAULT_MAX_ENTRIES);
    }

    public CspReportRateLimiter(Clock clock) {
        this(clock, DEFAULT_MAX_ENTRIES);
    }

    CspReportRateLimiter(Clock clock, int maxEntries) {
        if (maxEntries < 1) {
            throw new IllegalArgumentException("maxEntries must be at least 1");
        }
        this.clock = clock;
        this.maxEntries = maxEntries;
    }

    /**
     * Atomically checks if the IP is under the report limit and records one report if allowed.
     * Returns true if allowed, false if rate-limited.
     */
    public boolean tryAcquire(String ip) {
        if (ip == null || ip.isBlank()) {
            return true;
        }

        Instant now = clock.instant();
        enforceCapBeforeInsert(ip, now);
        Instant cutoff = now.minus(WINDOW_DURATION);
        final boolean[] acquired = new boolean[1];

        cache.compute(ip, (key, existing) -> {
            List<Instant> timestamps = (existing == null) ? new ArrayList<>() : new ArrayList<>(existing);
            timestamps.removeIf(ts -> ts.isBefore(cutoff));

            if (timestamps.size() < MAX_REPORTS) {
                timestamps.add(now);
                acquired[0] = true;
            } else {
                acquired[0] = false;
            }
            return timestamps.isEmpty() ? null : timestamps;
        });

        return acquired[0];
    }

    /**
     * Checks whether an IP is currently rate limited without modifying counts.
     */
    public boolean isRateLimited(String ip) {
        if (ip == null || ip.isBlank()) {
            return false;
        }
        List<Instant> timestamps = cache.get(ip);
        if (timestamps == null) {
            return false;
        }
        Instant cutoff = clock.instant().minus(WINDOW_DURATION);
        long count = timestamps.stream().filter(ts -> !ts.isBefore(cutoff)).count();
        return count >= MAX_REPORTS;
    }

    /**
     * Scheduled sweep removing expired/empty IP entries from memory.
     */
    @Scheduled(fixedRate = CLEANUP_INTERVAL_MS)
    public void evictExpired() {
        evictExpiredAt(clock.instant());
    }

    public void reset(String ip) {
        if (ip != null) {
            cache.remove(ip);
        }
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
        Instant cutoff = now.minus(WINDOW_DURATION);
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
