package com.rustboost.opt;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.List;

/**
 * GC pause pressure for the memory governor.
 *
 * <p>Samples the {@link GarbageCollectorMXBean} deltas once per second (the
 * same cadence as {@link MemoryGovernor#tick()}) and converts them into a
 * duty-cycle rate in ms/s plus the worst recent old/full collection window.
 * A duty cycle alone never reports {@code CRITICAL}: only a single old/full
 * window over twice the target does. Levels decay after an evidence grace so
 * a single spike cannot pin the view distance down (bench review C1).</p>
 */
public final class GcPauseMonitor {
    private GcPauseMonitor() {
    }

    private static volatile boolean enabled = false; // v0.2: opt-in until the bench proves it (review I5)
    private static volatile double targetMs = 200.0;
    private static volatile MemoryGovernor.Level level = MemoryGovernor.Level.CALM;

    private static long[] lastCounts;
    private static long[] lastTimes;
    private static long lastSampleNanos;
    private static long lastEvidenceNanos;

    private static volatile double rateMsPerSec;
    private static volatile double maxRecentPauseMs;

    // Real-world JDK 21 bean name tables (review I3). Names not in either
    // table are excluded from pause accounting (v0.1 behavior for unknown GCs).
    private static final String[] YOUNG_NAMES = {"Young", "Scavenge", "Copy", "ParNew", "Minor"};
    private static final String[] OLD_NAMES = {"Old", "Full", "MarkSweep", "Major"};

    static boolean isYoungBean(String name) {
        return matches(name, YOUNG_NAMES);
    }

    static boolean isOldBean(String name) {
        return matches(name, OLD_NAMES);
    }

    static boolean isConcurrentBean(String name) {
        return name != null && name.contains("Concurrent");
    }

    private static boolean matches(String name, String[] table) {
        if (name == null) {
            return false;
        }
        for (String token : table) {
            if (name.contains(token)) {
                return true;
            }
        }
        return false;
    }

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
        double worstWindow = 0.0;
        for (int i = 0; i < beans.size(); i++) {
            long count = beans.get(i).getCollectionCount();
            long timeMs = beans.get(i).getCollectionTime();
            long dCount = count - lastCounts[i];
            long dTime = timeMs - lastTimes[i];
            String name = beans.get(i).getName();
            // Concurrent phases are not pauses (review I3): exclude entirely.
            if (dCount > 0 && dTime > 0 && !isConcurrentBean(name)
                    && (isYoungBean(name) || isOldBean(name))) {
                pauseMs += dTime;
                if (isOldBean(name) && dTime > worstWindow) {
                    worstWindow = dTime; // worst-case bound: total pause in the window
                }
            }
            lastCounts[i] = count;
            lastTimes[i] = timeMs;
        }
        lastSampleNanos = now;
        rateMsPerSec = pauseMs / windowSec;
        maxRecentPauseMs = worstWindow;
        level = decay(now, lastEvidenceNanos, level, 15_000_000_000L);
        MemoryGovernor.Level candidate = classify(rateMsPerSec, maxRecentPauseMs, targetMs, level);
        if (candidate.ordinal() > level.ordinal()) {
            level = candidate;
            lastEvidenceNanos = now;
        } else if (candidate.ordinal() < level.ordinal() && now - lastEvidenceNanos > 15_000_000_000L) {
            level = candidate;
            lastEvidenceNanos = now;
        }
    }

    /**
     * Pure decision: CRITICAL on a single old/full window over twice the
     * target, HIGH on a duty cycle above the target, CALM below half of it,
     * otherwise the current level. Zero data keeps the current level.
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

    /**
     * Level decay after an evidence grace (review C1): CRITICAL -> HIGH and
     * HIGH -> CALM when no fresh evidence renews the level. MEDIUM and CALM
     * are untouched.
     */
    public static MemoryGovernor.Level decay(long nowNanos, long lastEvidenceNanosValue,
                                             MemoryGovernor.Level current, long graceNanos) {
        if (current == MemoryGovernor.Level.CRITICAL
                && nowNanos - lastEvidenceNanosValue > graceNanos) {
            return MemoryGovernor.Level.HIGH;
        }
        if (current == MemoryGovernor.Level.HIGH
                && nowNanos - lastEvidenceNanosValue > graceNanos) {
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

    public static boolean isEnabled() {
        return enabled;
    }

    public static double targetMs() {
        return targetMs;
    }
}
