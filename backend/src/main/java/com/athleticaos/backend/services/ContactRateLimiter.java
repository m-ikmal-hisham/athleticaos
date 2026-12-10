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
 * In-memory rate limiter for public contact form submissions.
 * Limits submissions to a maximum of 5 submissions per IP address
 * within a rolling 1-hour window.
 */
@Component
public class ContactRateLimiter {

    private static final int MAX_SUBMISSIONS = 5;
    private static final Duration WINDOW_DURATION = Duration.ofHours(1);
    static final int DEFAULT_MAX_ENTRIES = 50_000;
    private static final long CLEANUP_INTERVAL_MS = 10 * 60 * 1000L;

    private final Clock clock;
    private final int maxEntries;
    private final ConcurrentHashMap<String, List<Instant>> cache = new ConcurrentHashMap<>();
    private final Object capLock = new Object();

    @Autowired
    public ContactRateLimiter() {
        this(Clock.systemUTC(), DEFAULT_MAX_ENTRIES);
    }

    public ContactRateLimiter(Clock clock) {
        this(clock, DEFAULT_MAX_ENTRIES);
    }

    ContactRateLimiter(Clock clock, int maxEntries) {
        if (maxEntries < 1) {
            throw new IllegalArgumentException("maxEntries must be at least 1");
        }
        this.clock = clock;
        this.maxEntries = maxEntries;
    }

    /**
     * Atomically check if the IP is allowed to submit and record the submission if allowed.
     * Returns true if allowed (under the limit), false if rate-limited.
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

            if (timestamps.size() < MAX_SUBMISSIONS) {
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
     * Checks whether an IP is currently rate limited without modifying attempt counts.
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
        return count >= MAX_SUBMISSIONS;
    }

    /**
     * Records a submission for an IP.
     */
    public void recordSubmission(String ip) {
        if (ip == null || ip.isBlank()) {
            return;
        }
        Instant now = clock.instant();
        enforceCapBeforeInsert(ip, now);
        Instant cutoff = now.minus(WINDOW_DURATION);
        cache.compute(ip, (key, existing) -> {
            List<Instant> timestamps = (existing == null) ? new ArrayList<>() : new ArrayList<>(existing);
            timestamps.removeIf(ts -> ts.isBefore(cutoff));
            timestamps.add(now);
            return timestamps;
        });
    }

    /**
     * Scheduled sweep removing expired/empty IP entries from memory.
     */
    @Scheduled(fixedRate = CLEANUP_INTERVAL_MS)
    public void evictExpired() {
        evictExpiredAt(clock.instant());
    }

    /**
     * Resets rate limit state for a given IP.
     */
    public void reset(String ip) {
        if (ip != null) {
            cache.remove(ip);
        }
    }

    /**
     * Clears all rate limiter state.
     */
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
