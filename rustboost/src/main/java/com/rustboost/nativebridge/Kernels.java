package com.rustboost.nativebridge;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Front door for the math kernels. Uses the Rust native layer when it is
 * loaded, and an equivalent Java implementation otherwise. Both paths return
 * the same results (see the Rust unit tests and the Java smoke test).
 */
public final class Kernels {
    private static final AtomicLong NATIVE_CALLS = new AtomicLong();
    private static final AtomicLong FALLBACK_CALLS = new AtomicLong();

    private Kernels() {
    }

    public static long nativeCalls() {
        return NATIVE_CALLS.get();
    }

    public static long fallbackCalls() {
        return FALLBACK_CALLS.get();
    }

    /**
     * Sets one bit per candidate that lies within {@code maxSq} of the center.
     * Clears all bits first. Returns the number of candidates kept.
     */
    public static int distMask(double cx, double cy, double cz, double maxSq,
                               double[] xs, double[] ys, double[] zs, int count, long[] mask) {
        int n = Math.min(count, Math.min(xs.length, Math.min(ys.length, zs.length)));
        if (NativeLib.available()) {
            try {
                int kept = NativeLib.distMask(cx, cy, cz, maxSq, xs, ys, zs, n, mask);
                if (kept >= 0) {
                    NATIVE_CALLS.incrementAndGet();
                    return kept;
                }
            } catch (Throwable ignored) {
                // fall through to Java
            }
        }
        FALLBACK_CALLS.incrementAndGet();
        return javaDistMask(cx, cy, cz, maxSq, xs, ys, zs, n, mask);
    }

    /**
     * Writes the {@code k} nearest candidates into {@code out}, sorted by
     * distance. Returns how many were written.
     */
    public static int nearestK(double cx, double cy, double cz, double maxSq,
                               double[] xs, double[] ys, double[] zs, int count,
                               int k, int[] out) {
        int n = Math.min(count, Math.min(xs.length, Math.min(ys.length, zs.length)));
        if (NativeLib.available()) {
            try {
                int written = NativeLib.nearestK(cx, cy, cz, maxSq, xs, ys, zs, n, k, out);
                if (written >= 0) {
                    NATIVE_CALLS.incrementAndGet();
                    return written;
                }
            } catch (Throwable ignored) {
                // fall through to Java
            }
        }
        FALLBACK_CALLS.incrementAndGet();
        return javaNearestK(cx, cy, cz, maxSq, xs, ys, zs, n, k, out);
    }

    /** Moves a live threshold toward a target time, in a damped way. */
    public static double governor(double current, double observedMs, double targetMs,
                                  double lower, double upper, double maxStep) {
        if (NativeLib.available()) {
            try {
                double next = NativeLib.governor(current, observedMs, targetMs, lower, upper, maxStep);
                if (Double.isFinite(next)) {
                    NATIVE_CALLS.incrementAndGet();
                    return next;
                }
            } catch (Throwable ignored) {
                // fall through to Java
            }
        }
        FALLBACK_CALLS.incrementAndGet();
        return javaGovernor(current, observedMs, targetMs, lower, upper, maxStep);
    }

    // ------------------------------------------------------------------
    // Java fallbacks (same behaviour as native/rustboost/src/kernels.rs)
    // ------------------------------------------------------------------

    static int javaDistMask(double cx, double cy, double cz, double maxSq,
                            double[] xs, double[] ys, double[] zs, int n, long[] mask) {
        java.util.Arrays.fill(mask, 0L);
        int capacity = mask.length * 64;
        int limit = Math.min(n, capacity);
        int kept = 0;
        for (int i = 0; i < limit; i++) {
            double dx = xs[i] - cx;
            double dy = ys[i] - cy;
            double dz = zs[i] - cz;
            if (dx * dx + dy * dy + dz * dz <= maxSq) {
                mask[i >> 6] |= 1L << (i & 63);
                kept++;
            }
        }
        return kept;
    }

    static int javaNearestK(double cx, double cy, double cz, double maxSq,
                            double[] xs, double[] ys, double[] zs, int n, int k, int[] out) {
        int limit = Math.min(k, out.length);
        if (limit <= 0 || n <= 0) {
            return 0;
        }
        int size = 0;
        double[] bestDist = new double[limit + 1];
        int[] bestIdx = new int[limit + 1];

        for (int i = 0; i < n; i++) {
            double dx = xs[i] - cx;
            double dy = ys[i] - cy;
            double dz = zs[i] - cz;
            double d = dx * dx + dy * dy + dz * dz;
            if (d > maxSq) {
                continue;
            }
            if (size == limit && d >= bestDist[size - 1]) {
                continue;
            }
            int pos = size;
            while (pos > 0 && bestDist[pos - 1] > d) {
                pos--;
            }
            int move = Math.min(size, limit - pos);
            if (move > 0) {
                System.arraycopy(bestDist, pos, bestDist, pos + 1, move);
                System.arraycopy(bestIdx, pos, bestIdx, pos + 1, move);
            }
            bestDist[pos] = d;
            bestIdx[pos] = i;
            if (size < limit) {
                size++;
            }
        }
        System.arraycopy(bestIdx, 0, out, 0, size);
        return size;
    }

    static double javaGovernor(double current, double observedMs, double targetMs,
                               double lower, double upper, double maxStep) {
        if (!Double.isFinite(observedMs) || !Double.isFinite(targetMs) || targetMs <= 0.0) {
            return Math.max(lower, Math.min(upper, current));
        }
        double error = 1.0 - (observedMs / targetMs);
        double factor = Math.max(-0.05, Math.min(0.09, error * 0.18));
        double proposed = current * (1.0 + factor);
        double step = Math.max(-maxStep, Math.min(maxStep, proposed - current));
        return Math.max(lower, Math.min(upper, current + step));
    }
}
