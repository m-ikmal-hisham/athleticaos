package com.athleticaos.backend.services.analytics;

import com.athleticaos.backend.config.VisitorAnalyticsProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Bounded in-memory queue for public visitor page-view events.
 * Request threads only perform non-blocking {@link #offer(VisitorPageViewEvent)} calls.
 * When full, events are dropped and counted, emitting a WARN log at most once per minute.
 */
@Slf4j
@Component
public class VisitorAnalyticsBuffer {

    static final long DROP_WARN_INTERVAL_MS = 60_000L;

    private final LinkedBlockingQueue<VisitorPageViewEvent> queue;
    private final int capacity;
    private final Clock clock;
    private final AtomicLong totalDropped = new AtomicLong(0L);
    private final AtomicLong droppedSinceLastWarn = new AtomicLong(0L);
    private final AtomicLong lastWarnEpochMs = new AtomicLong(Long.MIN_VALUE);

    @Autowired
    public VisitorAnalyticsBuffer(VisitorAnalyticsProperties properties) {
        this(Math.max(1, properties.getQueueCapacity()), Clock.systemUTC());
    }

    public VisitorAnalyticsBuffer(int capacity, Clock clock) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be at least 1");
        }
        this.capacity = capacity;
        this.queue = new LinkedBlockingQueue<>(capacity);
        this.clock = clock;
    }

    /**
     * Non-blocking enqueue. Returns true if accepted, false if the queue is full.
     */
    public boolean offer(VisitorPageViewEvent event) {
        if (event == null) {
            return false;
        }
        if (queue.offer(event)) {
            return true;
        }
        recordDrop();
        return false;
    }

    public int drainTo(List<VisitorPageViewEvent> target, int maxElements) {
        return queue.drainTo(target, maxElements);
    }

    public int size() {
        return queue.size();
    }

    public int capacity() {
        return capacity;
    }

    public long totalDropped() {
        return totalDropped.get();
    }

    private void recordDrop() {
        totalDropped.incrementAndGet();
        long pending = droppedSinceLastWarn.incrementAndGet();
        long nowMs = clock.millis();
        long prev = lastWarnEpochMs.get();
        if (prev == Long.MIN_VALUE || (nowMs - prev) >= DROP_WARN_INTERVAL_MS) {
            if (lastWarnEpochMs.compareAndSet(prev, nowMs)) {
                long reported = droppedSinceLastWarn.getAndSet(0L);
                if (reported <= 0L) {
                    reported = pending;
                }
                log.warn("Visitor analytics buffer full (capacity={}); dropped {} page-view event(s) (totalDropped={})",
                        capacity, reported, totalDropped.get());
            }
        }
    }
}
