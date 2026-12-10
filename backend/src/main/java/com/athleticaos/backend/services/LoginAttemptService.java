package com.athleticaos.backend.services;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory brute-force and password-spraying login protection.
 * Tracks failed attempts per IP address (5 failures -> 15 min lock) and
 * per normalised email address (10 failures within 15 min -> 15 min lock).
 *
 * Uses ConcurrentHashMap — no Redis or database dependency.
 * Entries expire after the window/lockout duration and are bounded by a hard cap.
 */
@Service
public class LoginAttemptService {

    private static final int MAX_IP_ATTEMPTS = 5;
    private static final int MAX_EMAIL_ATTEMPTS = 10;
    private static final Duration WINDOW_DURATION = Duration.ofMinutes(15);
    private static final Duration LOCKOUT_DURATION = Duration.ofMinutes(15);
    static final int DEFAULT_MAX_ENTRIES = 50_000;
    private static final long CLEANUP_INTERVAL_MS = 10 * 60 * 1000L;

    private final Clock clock;
    private final int maxEntries;
    private final ConcurrentHashMap<String, AttemptRecord> attemptsCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AttemptRecord> emailAttemptsCache = new ConcurrentHashMap<>();
    private final Object ipCapLock = new Object();
    private final Object emailCapLock = new Object();

    @Autowired
    public LoginAttemptService() {
        this(Clock.systemUTC(), DEFAULT_MAX_ENTRIES);
    }

    public LoginAttemptService(Clock clock) {
        this(clock, DEFAULT_MAX_ENTRIES);
    }

    LoginAttemptService(Clock clock, int maxEntries) {
        if (maxEntries < 1) {
            throw new IllegalArgumentException("maxEntries must be at least 1");
        }
        this.clock = clock;
        this.maxEntries = maxEntries;
    }

    /**
     * Check if a given IP is currently locked out.
     * Also cleans up expired entries opportunistically.
     */
    public boolean isBlocked(String ip) {
        if (ip == null || ip.isBlank()) {
            return false;
        }
        return isKeyBlocked(attemptsCache, ip);
    }

    /**
     * Returns the remaining lockout time in minutes (rounded up) for an IP, or 0 if not locked.
     */
    public long getRemainingLockoutMinutes(String ip) {
        if (ip == null || ip.isBlank()) {
            return 0;
        }
        return getKeyRemainingLockoutMinutes(attemptsCache, ip);
    }

    /**
     * Record a failed attempt from the given IP.
     * After MAX_IP_ATTEMPTS failures within the window, the IP is locked out.
     */
    public void recordFailure(String ip) {
        if (ip == null || ip.isBlank()) {
            return;
        }
        recordKeyFailure(attemptsCache, ipCapLock, ip, MAX_IP_ATTEMPTS);
    }

    /**
     * Record a successful attempt — resets the failure counter for the IP.
     */
    public void recordSuccess(String ip) {
        if (ip == null || ip.isBlank()) {
            return;
        }
        attemptsCache.remove(ip);
    }

    /**
     * Check if a given email (normalised via trim + lowercase) is currently locked out from /login.
     */
    public boolean isEmailBlocked(String email) {
        String normalized = normalizeEmail(email);
        if (normalized == null) {
            return false;
        }
        return isKeyBlocked(emailAttemptsCache, normalized);
    }

    /**
     * Returns the remaining lockout time in minutes (rounded up) for an email, or 0 if not locked.
     */
    public long getEmailRemainingLockoutMinutes(String email) {
        String normalized = normalizeEmail(email);
        if (normalized == null) {
            return 0;
        }
        return getKeyRemainingLockoutMinutes(emailAttemptsCache, normalized);
    }

    /**
     * Record a failed /login attempt for the given email (normalised via trim + lowercase).
     * Counts failures regardless of whether an account exists.
     */
    public void recordEmailFailure(String email) {
        String normalized = normalizeEmail(email);
        if (normalized == null) {
            return;
        }
        recordKeyFailure(emailAttemptsCache, emailCapLock, normalized, MAX_EMAIL_ATTEMPTS);
    }

    /**
     * Record a successful /login — resets the failure counter for the normalised email.
     */
    public void recordEmailSuccess(String email) {
        String normalized = normalizeEmail(email);
        if (normalized == null) {
            return;
        }
        emailAttemptsCache.remove(normalized);
    }

    /**
     * Scheduled sweep removing expired IP and email entries from memory.
     */
    @Scheduled(fixedRate = CLEANUP_INTERVAL_MS)
    public void evictExpired() {
        Instant now = clock.instant();
        evictExpiredFrom(attemptsCache, now);
        evictExpiredFrom(emailAttemptsCache, now);
    }

    public void clear() {
        attemptsCache.clear();
        emailAttemptsCache.clear();
    }

    int ipCacheSize() {
        return attemptsCache.size();
    }

    int emailCacheSize() {
        return emailAttemptsCache.size();
    }

    static String normalizeEmail(String email) {
        if (email == null) {
            return null;
        }
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        return normalized.isEmpty() ? null : normalized;
    }

    private boolean isKeyBlocked(ConcurrentHashMap<String, AttemptRecord> cache, String key) {
        AttemptRecord record = cache.get(key);
        if (record == null) {
            return false;
        }

        Instant now = clock.instant();
        if (record.lockedUntil != null && !now.isBefore(record.lockedUntil)) {
            cache.remove(key, record);
            return false;
        }

        return record.lockedUntil != null && now.isBefore(record.lockedUntil);
    }

    private long getKeyRemainingLockoutMinutes(ConcurrentHashMap<String, AttemptRecord> cache, String key) {
        AttemptRecord record = cache.get(key);
        if (record == null || record.lockedUntil == null) {
            return 0;
        }

        Instant now = clock.instant();
        long remainingMs = record.lockedUntil.toEpochMilli() - now.toEpochMilli();
        if (remainingMs <= 0) {
            cache.remove(key, record);
            return 0;
        }

        return (long) Math.ceil(remainingMs / 60000.0);
    }

    private void recordKeyFailure(ConcurrentHashMap<String, AttemptRecord> cache, Object capLock, String key, int maxAttempts) {
        Instant now = clock.instant();
        enforceCapBeforeInsert(cache, capLock, key, now);

        Instant cutoff = now.minus(WINDOW_DURATION);
        cache.compute(key, (k, existing) -> {
            if (existing == null) {
                List<Instant> timestamps = new ArrayList<>();
                timestamps.add(now);
                Instant lockUntil = (1 >= maxAttempts) ? now.plus(LOCKOUT_DURATION) : null;
                return new AttemptRecord(timestamps, lockUntil, now);
            }

            // Already locked and not yet expired: keep the existing lockout
            if (existing.lockedUntil != null && now.isBefore(existing.lockedUntil)) {
                return existing;
            }

            // Previous lockout expired: start fresh
            if (existing.lockedUntil != null) {
                List<Instant> timestamps = new ArrayList<>();
                timestamps.add(now);
                Instant lockUntil = (1 >= maxAttempts) ? now.plus(LOCKOUT_DURATION) : null;
                return new AttemptRecord(timestamps, lockUntil, now);
            }

            List<Instant> timestamps = new ArrayList<>(existing.failureTimestamps.size() + 1);
            for (Instant ts : existing.failureTimestamps) {
                if (ts.isAfter(cutoff)) {
                    timestamps.add(ts);
                }
            }
            timestamps.add(now);

            Instant lockUntil = (timestamps.size() >= maxAttempts) ? now.plus(LOCKOUT_DURATION) : null;
            return new AttemptRecord(timestamps, lockUntil, now);
        });
    }

    private void enforceCapBeforeInsert(ConcurrentHashMap<String, AttemptRecord> cache, Object capLock, String key, Instant now) {
        if (cache.containsKey(key) || cache.size() < maxEntries) {
            return;
        }
        synchronized (capLock) {
            if (cache.containsKey(key) || cache.size() < maxEntries) {
                return;
            }
            evictExpiredFrom(cache, now);
            if (cache.size() >= maxEntries) {
                String oldestKey = null;
                Instant oldestTime = null;
                for (Map.Entry<String, AttemptRecord> entry : cache.entrySet()) {
                    Instant activity = entry.getValue().lastActivityAt;
                    if (oldestTime == null || activity.isBefore(oldestTime)) {
                        oldestTime = activity;
                        oldestKey = entry.getKey();
                    }
                }
                if (oldestKey != null) {
                    cache.remove(oldestKey);
                }
            }
        }
    }

    private void evictExpiredFrom(ConcurrentHashMap<String, AttemptRecord> cache, Instant now) {
        Instant cutoff = now.minus(WINDOW_DURATION);
        for (String key : cache.keySet()) {
            cache.computeIfPresent(key, (k, record) -> isExpired(record, now, cutoff) ? null : record);
        }
    }

    private boolean isExpired(AttemptRecord record, Instant now, Instant cutoff) {
        if (record.lockedUntil != null) {
            return !now.isBefore(record.lockedUntil);
        }
        return !record.lastActivityAt.isAfter(cutoff);
    }

    /**
     * Internal record for tracking attempts within the rolling window and lockout state.
     */
    private static class AttemptRecord {
        final List<Instant> failureTimestamps;
        final Instant lockedUntil;
        final Instant lastActivityAt;

        AttemptRecord(List<Instant> failureTimestamps, Instant lockedUntil, Instant lastActivityAt) {
            this.failureTimestamps = failureTimestamps;
            this.lockedUntil = lockedUntil;
            this.lastActivityAt = lastActivityAt;
        }
    }
}
