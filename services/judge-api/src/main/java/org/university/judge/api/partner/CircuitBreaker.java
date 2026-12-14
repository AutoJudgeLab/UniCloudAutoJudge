package org.university.judge.api.partner;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Minimal, thread-safe circuit breaker for one partner module.
 *
 * <ul>
 *   <li>CLOSED: calls pass; {@code failureThreshold} consecutive failures open the circuit.</li>
 *   <li>OPEN: no calls for {@code openDuration}; pending deliveries simply wait in PostgreSQL.</li>
 *   <li>HALF_OPEN: exactly one probe call; success closes, failure re-opens.</li>
 * </ul>
 *
 * <p>Nothing is lost while the circuit is open: the durable row stays due and is retried later.
 */
public final class CircuitBreaker {

    public enum State { CLOSED, OPEN, HALF_OPEN }

    private final int failureThreshold;
    private final Duration openDuration;
    private final Clock clock;

    private State state = State.CLOSED;
    private int consecutiveFailures;
    private Instant openedAt;
    private boolean probeInFlight;

    public CircuitBreaker(int failureThreshold, Duration openDuration, Clock clock) {
        if (failureThreshold < 1) throw new IllegalArgumentException("failureThreshold must be at least 1");
        if (openDuration == null || openDuration.isNegative() || openDuration.isZero())
            throw new IllegalArgumentException("openDuration must be positive");
        this.failureThreshold = failureThreshold;
        this.openDuration = openDuration;
        this.clock = clock;
    }

    /** True when a call may be made now. In HALF_OPEN only one caller gets permission. */
    public synchronized boolean tryAcquire() {
        if (state == State.OPEN && !clock.instant().isBefore(openedAt.plus(openDuration))) {
            state = State.HALF_OPEN;
            probeInFlight = false;
        }
        return switch (state) {
            case CLOSED -> true;
            case OPEN -> false;
            case HALF_OPEN -> {
                if (probeInFlight) yield false;
                probeInFlight = true;
                yield true;
            }
        };
    }

    public synchronized void onSuccess() {
        state = State.CLOSED;
        consecutiveFailures = 0;
        probeInFlight = false;
        openedAt = null;
    }

    public synchronized void onFailure() {
        probeInFlight = false;
        if (state == State.HALF_OPEN) {
            open();
            return;
        }
        consecutiveFailures++;
        if (consecutiveFailures >= failureThreshold) open();
    }

    /** Releases a HALF_OPEN permission when no call was actually made (for example, nothing was due). */
    public synchronized void release() {
        probeInFlight = false;
    }

    public synchronized State state() {
        if (state == State.OPEN && !clock.instant().isBefore(openedAt.plus(openDuration))) return State.HALF_OPEN;
        return state;
    }

    private void open() {
        state = State.OPEN;
        openedAt = clock.instant();
        consecutiveFailures = 0;
    }
}
