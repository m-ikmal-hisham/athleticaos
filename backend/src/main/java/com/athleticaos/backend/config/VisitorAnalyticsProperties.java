package com.athleticaos.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Component
@ConfigurationProperties(prefix = "app.analytics")
public class VisitorAnalyticsProperties {

    private boolean enabled = true;
    private int queueCapacity = 10_000;
    private long flushIntervalMs = 5_000L;
    private int flushBatchSize = 500;
    private int retentionDays = 90;
    private int deleteBatchSize = 5_000;
    private int rollupLookbackDays = 7;
    private int rateLimitMaxEvents = 120;
    private int rateLimitWindowMinutes = 10;
    private List<String> ownHosts = new ArrayList<>(List.of(
            "athleticaos.com",
            "www.athleticaos.com",
            "app.athleticaos.com",
            "staging.athleticaos.com",
            "localhost",
            "127.0.0.1"
    ));

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getQueueCapacity() {
        return queueCapacity;
    }

    public void setQueueCapacity(int queueCapacity) {
        this.queueCapacity = queueCapacity;
    }

    public long getFlushIntervalMs() {
        return flushIntervalMs;
    }

    public void setFlushIntervalMs(long flushIntervalMs) {
        this.flushIntervalMs = flushIntervalMs;
    }

    public int getFlushBatchSize() {
        return flushBatchSize;
    }

    public void setFlushBatchSize(int flushBatchSize) {
        this.flushBatchSize = flushBatchSize;
    }

    public int getRetentionDays() {
        return retentionDays;
    }

    public void setRetentionDays(int retentionDays) {
        this.retentionDays = retentionDays;
    }

    public int getDeleteBatchSize() {
        return deleteBatchSize;
    }

    public void setDeleteBatchSize(int deleteBatchSize) {
        this.deleteBatchSize = deleteBatchSize;
    }

    public int getRollupLookbackDays() {
        return rollupLookbackDays;
    }

    public void setRollupLookbackDays(int rollupLookbackDays) {
        this.rollupLookbackDays = rollupLookbackDays;
    }

    public int getRateLimitMaxEvents() {
        return rateLimitMaxEvents;
    }

    public void setRateLimitMaxEvents(int rateLimitMaxEvents) {
        this.rateLimitMaxEvents = rateLimitMaxEvents;
    }

    public int getRateLimitWindowMinutes() {
        return rateLimitWindowMinutes;
    }

    public void setRateLimitWindowMinutes(int rateLimitWindowMinutes) {
        this.rateLimitWindowMinutes = rateLimitWindowMinutes;
    }

    public List<String> getOwnHosts() {
        return ownHosts;
    }

    public void setOwnHosts(List<String> ownHosts) {
        if (ownHosts == null) {
            this.ownHosts = new ArrayList<>();
            return;
        }
        List<String> normalized = new ArrayList<>(ownHosts.size());
        for (String host : ownHosts) {
            if (host != null && !host.isBlank()) {
                normalized.add(host.trim().toLowerCase(Locale.ROOT));
            }
        }
        this.ownHosts = normalized;
    }

    public boolean isOwnHost(String normalizedHost) {
        if (normalizedHost == null || normalizedHost.isBlank()) {
            return false;
        }
        for (String own : ownHosts) {
            if (normalizedHost.equals(own) || normalizedHost.endsWith("." + own)) {
                return true;
            }
        }
        return false;
    }
}
