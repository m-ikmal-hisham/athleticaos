package com.athleticaos.backend.services;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory rate limiters for account email actions:
 * - Forgot password: max 3 per email/hour, max 10 per IP/hour
 * - Resend invite: max 5 per user ID/hour
 */
@Component
public class AccountRateLimiter {

    private static final int FORGOT_PASSWORD_MAX_EMAIL = 3;
    private static final int FORGOT_PASSWORD_MAX_IP = 10;
    private static final int RESEND_INVITE_MAX_USER = 5;

    private static final Duration WINDOW_1_HOUR = Duration.ofHours(1);
    static final int DEFAULT_MAX_ENTRIES = 50_000;
    private static final long CLEANUP_INTERVAL_MS = 10 * 60 * 1000L;

    private final Clock clock;
    private final int maxEntries;
    private final ConcurrentHashMap<String, List<Instant>> emailCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, List<Instant>> ipCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, List<Instant>> resendUserCache = new ConcurrentHashMap<>();
    private final Object emailCapLock = new Object();
    private final Object ipCapLock = new Object();
    private final Object resendCapLock = new Object();

    @Autowired
    public AccountRateLimiter() {
        this(Clock.systemUTC(), DEFAULT_MAX_ENTRIES);
    }

    public AccountRateLimiter(Clock clock) {
        this(clock, DEFAULT_MAX_ENTRIES);
    }

    AccountRateLimiter(Clock clock, int maxEntries) {
        if (maxEntries < 1) {
            throw new IllegalArgumentException("maxEntries must be at least 1");
        }
        this.clock = clock;
        this.maxEntries = maxEntries;
    }

    /**
     * Atomically checks and records an attempt for forgot-password.
     * Returns true if allowed, false if rate limited.
     */
    public boolean tryAcquireForgotPassword(String email, String ip) {
        Instant now = clock.instant();
        Instant cutoff = now.minus(WINDOW_1_HOUR);

        String normalizedEmail = (email != null) ? email.trim().toLowerCase(Locale.ROOT) : "";
        String normalizedIp = (ip != null) ? ip.trim() : "";

        // Check if either is already over limit
        if (!normalizedEmail.isEmpty() && isCountExceeded(emailCache.get(normalizedEmail), cutoff, FORGOT_PASSWORD_MAX_EMAIL)) {
            return false;
        }
        if (!normalizedIp.isEmpty() && isCountExceeded(ipCache.get(normalizedIp), cutoff, FORGOT_PASSWORD_MAX_IP)) {
            return false;
        }

        // Atomically record for email
        if (!normalizedEmail.isEmpty()) {
            boolean acquiredEmail = recordTimestampIfAllowed(emailCache, emailCapLock, normalizedEmail, now, cutoff, FORGOT_PASSWORD_MAX_EMAIL);
            if (!acquiredEmail) {
                return false;
            }
        }

        // Atomically record for IP
        if (!normalizedIp.isEmpty()) {
            boolean acquiredIp = recordTimestampIfAllowed(ipCache, ipCapLock, normalizedIp, now, cutoff, FORGOT_PASSWORD_MAX_IP);
            if (!acquiredIp) {
                return false;
            }
        }

        return true;
    }

    /**
     * Atomically checks and records a resend-invite attempt for a user ID.
     * Returns true if allowed, false if rate limited.
     */
    public boolean tryAcquireResendInvite(UUID userId) {
        if (userId == null) {
            return true;
        }
        Instant now = clock.instant();
        Instant cutoff = now.minus(WINDOW_1_HOUR);
        return recordTimestampIfAllowed(resendUserCache, resendCapLock, userId, now, cutoff, RESEND_INVITE_MAX_USER);
    }

    /**
     * Scheduled sweep removing expired/empty entries from all caches.
     */
    @Scheduled(fixedRate = CLEANUP_INTERVAL_MS)
    public void evictExpired() {
        Instant now = clock.instant();
        evictExpiredFrom(emailCache, now);
        evictExpiredFrom(ipCache, now);
        evictExpiredFrom(resendUserCache, now);
    }

    private <K> boolean recordTimestampIfAllowed(ConcurrentHashMap<K, List<Instant>> map, Object capLock, K key, Instant now, Instant cutoff, int max) {
        enforceCapBeforeInsert(map, capLock, key, now);
        final boolean[] allowed = new boolean[1];
        map.compute(key, (k, existing) -> {
            List<Instant> timestamps = (existing == null) ? new ArrayList<>() : new ArrayList<>(existing);
            timestamps.removeIf(ts -> ts.isBefore(cutoff));
            if (timestamps.size() < max) {
                timestamps.add(now);
                allowed[0] = true;
            } else {
                allowed[0] = false;
            }
            return timestamps.isEmpty() ? null : timestamps;
        });
        return allowed[0];
    }

    private <K> void enforceCapBeforeInsert(ConcurrentHashMap<K, List<Instant>> map, Object capLock, K key, Instant now) {
        if (map.containsKey(key) || map.size() < maxEntries) {
            return;
        }
        synchronized (capLock) {
            if (map.containsKey(key) || map.size() < maxEntries) {
                return;
            }
            evictExpiredFrom(map, now);
            if (map.size() >= maxEntries) {
                K oldestKey = null;
                Instant oldestLatestTs = null;
                for (Map.Entry<K, List<Instant>> entry : map.entrySet()) {
                    Instant latest = latestTimestamp(entry.getValue());
                    if (oldestLatestTs == null || latest.isBefore(oldestLatestTs)) {
                        oldestLatestTs = latest;
                        oldestKey = entry.getKey();
                    }
                }
                if (oldestKey != null) {
                    map.remove(oldestKey);
                }
            }
        }
    }

    private <K> void evictExpiredFrom(ConcurrentHashMap<K, List<Instant>> map, Instant now) {
        Instant cutoff = now.minus(WINDOW_1_HOUR);
        for (K key : map.keySet()) {
            map.computeIfPresent(key, (k, existing) -> {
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

    private boolean isCountExceeded(List<Instant> timestamps, Instant cutoff, int max) {
        if (timestamps == null) {
            return false;
        }
        long count = timestamps.stream().filter(ts -> !ts.isBefore(cutoff)).count();
        return count >= max;
    }

    public void clear() {
        emailCache.clear();
        ipCache.clear();
        resendUserCache.clear();
    }

    int emailCacheSize() {
        return emailCache.size();
    }

    int ipCacheSize() {
        return ipCache.size();
    }

    int resendUserCacheSize() {
        return resendUserCache.size();
    }
}
