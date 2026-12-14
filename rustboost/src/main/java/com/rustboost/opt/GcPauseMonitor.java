package com.rustboost.opt;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.List;

/**
 * GC pause pressure for the memory governor.
 *
 * <p>Samples the {@link GarbageCollectorMXBean} deltas once per second (the
 * same cadence as {@link MemoryGovernor#tick()}) and converts them into a
 * duty-cycle rate in ms/s plus the worst single recent pause. A duty cycle
 * alone never reports {@code CRITICAL}: only a single pause over twice the
 * target does, and only when it comes from an old/full collection - young
 * collections are frequent and harmless.</p>
 */
public final class GcPauseMonitor {
    private GcPauseMonitor() {
    }

    private static volatile boolean enabled = true;
    private static volatile double targetMs = 200.0;
    private static volatile MemoryGovernor.Level level = MemoryGovernor.Level.CALM;

    private static long[] lastCounts;
    private static long[] lastTimes;
    private static long lastSampleNanos;

    private static volatile double rateMsPerSec;
    private static volatile double maxRecentPauseMs;

    /** Reads the bean deltas and updates the rate, the worst recent pause and the level. */
    public static synchronized void sample() {
        List<GarbageCollectorMXBean> beans = ManagementFactory.getGarbageCollectorMXBeans();
        if (lastCounts == null || beans.size() != lastCounts.length) {
            lastCounts = new long[beans.size()];
            lastTimes = new long[beans.size()];
            lastSampleNanos = System.nanoTime();
            return; // first pass or bean set changed: nothing comparable yet
        }
        long now = System.nanoTime();
        double windowSec = (now - lastSampleNanos) / 1e9;
        if (windowSec <= 0) {
            return;
        }
        double pauseMs = 0.0;
        double worstSingle = 0.0;
        for (int i = 0; i < beans.size(); i++) {
            long count = beans.get(i).getCollectionCount();
            long timeMs = beans.get(i).getCollectionTime();
            long dCount = count - lastCounts[i];
            long dTime = timeMs - lastTimes[i];
            if (dCount > 0 && dTime > 0) {
                pauseMs += dTime;
                double single = (double) dTime / dCount;
                String name = beans.get(i).getName();
                boolean oldGeneration = name != null
                        && (name.contains("Old") || name.contains("Full"));
                if (oldGeneration && single > worstSingle) {
                    worstSingle = single;
                }
            }
            lastCounts[i] = count;
            lastTimes[i] = timeMs;
        }
        lastSampleNanos = now;
        rateMsPerSec = pauseMs / windowSec;
        maxRecentPauseMs = worstSingle;
        level = classify(rateMsPerSec, maxRecentPauseMs, targetMs, level);
    }

    /**
     * Pure decision: CRITICAL on a single pause over twice the target, HIGH on
     * a duty cycle above the target, CALM below half of it, otherwise the
     * current level. Zero data keeps the current level (v0.1 behavior).
     */
    public static MemoryGovernor.Level classify(double rateMsPerSecValue, double maxPauseMs,
                                                double targetMsValue, MemoryGovernor.Level current) {
        if (rateMsPerSecValue == 0.0 && maxPauseMs == 0.0) {
            return current;
        }
        if (maxPauseMs > 2.0 * targetMsValue) {
            return MemoryGovernor.Level.CRITICAL;
        }
        if (rateMsPerSecValue > targetMsValue) {
            return MemoryGovernor.Level.HIGH;
        }
        if (rateMsPerSecValue < 0.5 * targetMsValue) {
            return MemoryGovernor.Level.CALM;
        }
        return current;
    }

    public static void configure(boolean control, double targetMsValue) {
        enabled = control;
        targetMs = Math.max(50.0, targetMsValue);
        if (!control) {
            level = MemoryGovernor.Level.CALM;
            rateMsPerSec = 0.0;
            maxRecentPauseMs = 0.0;
        }
    }

    public static void sampleGate() {
        if (enabled) {
            sample();
        }
    }

    public static double rateMsPerSec() {
        return rateMsPerSec;
    }

    public static double maxRecentPauseMs() {
        return maxRecentPauseMs;
    }

    public static MemoryGovernor.Level level() {
        return enabled ? level : MemoryGovernor.Level.CALM;
    }
}
