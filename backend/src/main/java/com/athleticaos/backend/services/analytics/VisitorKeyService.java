package com.athleticaos.backend.services.analytics;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Computes a daily, non-reversible, non-linkable visitor key:
 * {@code SHA-256(dailySalt + clientIp + userAgent + MalaysiaDate)}.
 * <p>
 * The 256-bit salt is generated with {@link SecureRandom} at startup and rotated at midnight
 * {@code Asia/Kuala_Lumpur}. It is held exclusively in JVM memory and is never logged or persisted.
 * Note: an application restart also generates a fresh salt, which can cause a small unique-visitor
 * over-count on deploy days; this trade-off is accepted to avoid ever persisting salt material.
 */
@Service
public class VisitorKeyService {

    public static final ZoneId REPORTING_ZONE = ZoneId.of("Asia/Kuala_Lumpur");
    private static final int SALT_BYTES = 32;
    private static final byte SEPARATOR = '|';

    private final Clock clock;
    private final SecureRandom secureRandom;
    private final AtomicReference<DailySalt> currentSalt;

    @Autowired
    public VisitorKeyService() {
        this(Clock.systemUTC(), new SecureRandom());
    }

    public VisitorKeyService(Clock clock, SecureRandom secureRandom) {
        this.clock = clock;
        this.secureRandom = secureRandom;
        this.currentSalt = new AtomicReference<>(generateSalt(currentMalaysiaDate()));
    }

    /**
     * Proactively rotates the in-memory salt at midnight Malaysia time (Asia/Kuala_Lumpur).
     */
    @Scheduled(cron = "0 0 0 * * *", zone = "Asia/Kuala_Lumpur")
    public void rotateSaltForToday() {
        LocalDate today = currentMalaysiaDate();
        currentSalt.updateAndGet(existing ->
                existing != null && existing.date().equals(today) ? existing : generateSalt(today));
    }

    /**
     * Computes a 64-character lowercase hex SHA-256 visitor key for the current Malaysia reporting day.
     * Lazily rotates the salt if the Malaysia calendar date has rolled over before the scheduled tick ran.
     */
    public String computeDailyKey(String clientIp, String userAgent) {
        LocalDate today = currentMalaysiaDate();
        DailySalt salt = getOrRotateSalt(today);

        MessageDigest digest = newSha256();
        digest.update(salt.bytes());
        digest.update(SEPARATOR);
        digest.update(nullToEmpty(clientIp).getBytes(StandardCharsets.UTF_8));
        digest.update(SEPARATOR);
        digest.update(nullToEmpty(userAgent).getBytes(StandardCharsets.UTF_8));
        digest.update(SEPARATOR);
        digest.update(today.toString().getBytes(StandardCharsets.UTF_8));

        return HexFormat.of().formatHex(digest.digest());
    }

    LocalDate currentSaltDate() {
        return currentSalt.get().date();
    }

    private DailySalt getOrRotateSalt(LocalDate today) {
        DailySalt existing = currentSalt.get();
        if (existing != null && existing.date().equals(today)) {
            return existing;
        }
        return currentSalt.updateAndGet(curr ->
                curr != null && curr.date().equals(today) ? curr : generateSalt(today));
    }

    private DailySalt generateSalt(LocalDate date) {
        byte[] bytes = new byte[SALT_BYTES];
        secureRandom.nextBytes(bytes);
        return new DailySalt(date, bytes);
    }

    private LocalDate currentMalaysiaDate() {
        return LocalDate.now(clock.withZone(REPORTING_ZONE));
    }

    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private record DailySalt(LocalDate date, byte[] bytes) {
    }
}
