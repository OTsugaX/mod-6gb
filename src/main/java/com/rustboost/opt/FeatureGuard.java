package com.rustboost.opt;

/**
 * Fase 0 (author's advanced plan): circuit breaker for every feature hook.
 *
 * <p>After {@code maxFailures} recorded exceptions the feature trips off for
 * {@code cooldownMs}, then self-recovers (the next call is allowed again; a
 * new failure re-trips). Never throws: {@link #allow} is the only gate a
 * feature needs to check.</p>
 */
public final class FeatureGuard {
    private final String feature;
    private final int maxFailures;
    private final long cooldownMs;

    private int failures;
    private long trippedUntilNanos;

    public FeatureGuard(String feature, int maxFailures, long cooldownMs, long nowNanos) {
        this.feature = feature;
        this.maxFailures = Math.max(1, maxFailures);
        this.cooldownMs = cooldownMs;
    }

    /** True when the feature may run right now. */
    public boolean allow(long nowNanos) {
        if (failures >= maxFailures) {
            if (nowNanos >= trippedUntilNanos) {
                // cooldown expired: give the feature one fresh window
                failures = 0;
                return true;
            }
            return false;
        }
        return true;
    }

    /** Records one failure; trips the feature at the configured limit. */
    public void recordFailure(long nowNanos) {
        failures++;
        if (failures >= maxFailures) {
            trippedUntilNanos = nowNanos + cooldownMs;
        }
    }

    /** Records a clean run: resets the failure counter. */
    public void recordSuccess(long nowNanos) {
        failures = 0;
    }

    public int failureCount() {
        return failures;
    }

    public String feature() {
        return feature;
    }
}
