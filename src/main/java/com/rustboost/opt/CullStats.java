package com.rustboost.opt;

/**
 * Per-second history of skipped entity draws.
 *
 * <p>{@link #sample()} runs once per client frame: it takes the delta of the
 * global counter and stores it in the bucket of the current second. Then
 * {@link #perSecond(int)} gives an average over the last seconds.</p>
 */
public final class CullStats {
    /** Power of two so the bucket index is a cheap mask. */
    private static final int CAPACITY = 32;
    private static final long[] COUNTS = new long[CAPACITY];
    private static final long[] STAMPS = new long[CAPACITY];
    private static long lastTotal;
    private static boolean primed;

    private CullStats() {
    }

    /** Call once per rendered frame, on the render thread. */
    public static void sample() {
        long total = Tuning.culledEntities();
        long delta = total - lastTotal;
        lastTotal = total;
        if (!primed) {
            // Skip the first delta so a counter that already grew before the
            // first sample does not inflate the rate.
            primed = true;
            return;
        }
        if (delta <= 0) {
            return;
        }
        long second = System.nanoTime() / 1_000_000_000L;
        int index = (int) (second & (CAPACITY - 1));
        synchronized (CullStats.class) {
            if (STAMPS[index] != second) {
                STAMPS[index] = second;
                COUNTS[index] = 0;
            }
            COUNTS[index] += delta;
        }
    }

    /** Average skipped draws per second over the last {@code window} seconds. */
    public static long perSecond(int window) {
        int span = Math.max(1, Math.min(window, CAPACITY - 1));
        long now = System.nanoTime() / 1_000_000_000L;
        long from = now - span + 1;
        long sum = 0;
        synchronized (CullStats.class) {
            for (int i = 0; i < CAPACITY; i++) {
                if (STAMPS[i] >= from) {
                    sum += COUNTS[i];
                }
            }
        }
        return Math.round((double) sum / span);
    }

    public static void reset() {
        synchronized (CullStats.class) {
            java.util.Arrays.fill(COUNTS, 0L);
            java.util.Arrays.fill(STAMPS, 0L);
            lastTotal = Tuning.culledEntities();
            primed = true;
        }
    }
}
