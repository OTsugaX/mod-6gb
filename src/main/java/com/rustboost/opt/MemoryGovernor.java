package com.rustboost.opt;

import com.rustboost.RustBoost;

import java.util.Locale;

/**
 * Live memory control.
 *
 * <p>Reads the Java heap once per second and, when usage passes the configured
 * thresholds, lowers the view distance. When the heap is calm again it grows
 * the distance back to the user's base value. It never goes above the base and
 * never below {@link #minDistance()}.</p>
 */
public final class MemoryGovernor {
    public enum Level {
        CALM, MEDIUM, HIGH, CRITICAL
    }

    private static final long SAMPLE_INTERVAL_NANOS = 1_000_000_000L;
    private static final long SHRINK_INTERVAL_NANOS = 1_000_000_000L;
    private static final long GROW_INTERVAL_NANOS = 3_000_000_000L;
    private static final double RELEASE_MARGIN = 0.05;
    private static final double GC_DROP_FRACTION = 1.0 / 12.0;

    private static volatile boolean enabled = true;
    private static volatile int baseDistance;
    private static volatile int targetDistance;
    private static volatile int minDistance = 6;
    private static volatile double highThreshold = 0.82;
    private static volatile double criticalThreshold = 0.90;

    private static volatile Level level = Level.CALM;
    private static volatile double usage;
    private static volatile long usedBytes;
    private static volatile long committedBytes;
    private static volatile long maxBytes;

    private static long previousUsed;
    private static long gcDrops;
    private static long lastSampleNanos;
    private static long lastChangeNanos;

    private MemoryGovernor() {
    }

    /**
     * Samples the heap and moves the target distance. Cheap: it works at most
     * once per second. Safe to call from the client frame loop and the server
     * tick loop.
     */
    public static synchronized void tick() {
        long now = System.nanoTime();
        if (lastSampleNanos != 0L && now - lastSampleNanos < SAMPLE_INTERVAL_NANOS) {
            return;
        }
        lastSampleNanos = now;
        OsPressure.tick(now / 1_000_000L, Tuning.isEnabled());
        sampleHeap();
        GcPauseMonitor.sampleGate();
        retune(now);
    }

    /** Sets a new base distance, for example when a profile is applied. */
    public static synchronized void setBase(int chunks) {
        setBaseInternal(Math.max(2, Math.min(32, chunks)));
    }

    /** Captures the base distance the first time a value is seen. */
    public static synchronized void ensureBase(int observed) {
        if (baseDistance > 0) {
            return;
        }
        setBaseInternal(observed);
    }

    private static void setBaseInternal(int observed) {
        baseDistance = Math.max(2, Math.min(32, observed));
        targetDistance = baseDistance;
        lastChangeNanos = System.nanoTime();
    }

    private static void sampleHeap() {
        Runtime runtime = Runtime.getRuntime();
        long max = runtime.maxMemory();
        long committed = runtime.totalMemory();
        long used = Math.max(0L, committed - runtime.freeMemory());
        if (previousUsed > 0L && used + (long) (max * GC_DROP_FRACTION) < previousUsed) {
            gcDrops++;
        }
        previousUsed = used;
        maxBytes = max;
        committedBytes = committed;
        usedBytes = used;
        usage = max > 0L ? (double) used / (double) max : 0.0;
    }

    private static void retune(long now) {
        double high = highThreshold;
        double critical = Math.max(high + 0.01, criticalThreshold);

        if (usage >= critical) {
            level = Level.CRITICAL;
        } else if (usage >= high) {
            level = Level.HIGH;
        } else if (usage >= high - RELEASE_MARGIN) {
            level = (level == Level.HIGH || level == Level.CRITICAL) ? Level.HIGH : Level.MEDIUM;
        } else {
            level = Level.CALM;
        }

        // GC-aware merge: a pause pressure level can raise, never lower.
        MemoryGovernor.Level gcLevel = GcPauseMonitor.level();
        if (gcLevel != null && gcLevel.ordinal() > level.ordinal()) {
            level = gcLevel;
        }

        int base = baseDistance;
        if (base <= 0) {
            return;
        }
        int min = Math.min(Math.max(2, minDistance), base);
        int current = targetDistance > 0 ? targetDistance : base;

        int desired;
        if (!enabled) {
            desired = base;
        } else {
            switch (level) {
                case CRITICAL -> desired = min;
                case HIGH -> desired = current - 1;
                case CALM -> desired = current + 1;
                default -> desired = current;
            }
        }
        desired = Math.max(min, Math.min(base, desired));

        if (desired != current && level != Level.CRITICAL) {
            // Critical pressure drops straight to the minimum. Everything else
            // waits for the interval so the distance does not oscillate.
            boolean shrink = desired < current;
            long interval = shrink ? SHRINK_INTERVAL_NANOS : GROW_INTERVAL_NANOS;
            if (lastChangeNanos != 0L && now - lastChangeNanos < interval) {
                desired = current;
            }
        }
        if (desired != current) {
            targetDistance = desired;
            lastChangeNanos = now;
            RustBoost.LOGGER.debug("[RustBoost] Memory level {}, view distance {} -> {} (heap {}% of max)",
                    level, current, desired, Math.round(usage * 100.0));
        }
    }

    // ------------------------------------------------------------------
    // State for commands and config
    // ------------------------------------------------------------------

    public static boolean isEnabled() {
        return enabled;
    }

    public static synchronized void setEnabled(boolean value) {
        enabled = value;
        if (!value && baseDistance > 0) {
            targetDistance = baseDistance;
            lastChangeNanos = System.nanoTime();
        }
        TuningConfig.save();
        RustBoost.LOGGER.info("[RustBoost] Memory control {}.", value ? "enabled" : "disabled");
    }

    public static Level level() {
        return level;
    }

    public static double usage() {
        return usage;
    }

    public static long usedBytes() {
        return usedBytes;
    }

    public static long committedBytes() {
        return committedBytes;
    }

    public static long maxBytes() {
        return maxBytes;
    }

    public static long gcDrops() {
        return gcDrops;
    }

    public static int baseDistance() {
        return baseDistance;
    }

    public static int targetDistance() {
        return targetDistance;
    }

    public static int minDistance() {
        return minDistance;
    }

    public static double highThreshold() {
        return highThreshold;
    }

    public static double criticalThreshold() {
        return criticalThreshold;
    }

    public static synchronized void resetCounters() {
        gcDrops = 0;
    }

    public static synchronized void applyConfig(boolean control, int minViewDistance,
                                                double high, double critical, int base) {
        enabled = control;
        minDistance = Math.max(2, Math.min(32, minViewDistance));
        highThreshold = Math.max(0.30, Math.min(0.99, high));
        criticalThreshold = Math.max(highThreshold + 0.01, Math.min(0.995, critical));
        if (base > 0) {
            setBaseInternal(base);
        }
    }

    public static String statusLine() {
        double usedMb = usedBytes / 1024.0 / 1024.0;
        double committedMb = committedBytes / 1024.0 / 1024.0;
        double maxMb = maxBytes / 1024.0 / 1024.0;
        return String.format(Locale.ROOT,
                "heap=%.0f/%.0f/%.0f MB pressao=%.0f%% nivel=%s controle=%s distancia=%d->%d (min %d) gcDrops=%d gcRate=%.0fms/s gcMax=%.0fms",
                usedMb, committedMb, maxMb, usage * 100.0, level,
                enabled ? "on" : "off", baseDistance, targetDistance, minDistance, gcDrops,
                GcPauseMonitor.rateMsPerSec(), GcPauseMonitor.maxRecentPauseMs()) + " " + OsPressure.status();
    }
}
