package com.rustboost.opt;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Developer check for the memory decision logic. Not part of the mod jar.
 *
 * <p>It drives the private state with reflection so the thresholds, the rate
 * limit and the restore path can be checked without a running game or a full
 * heap.</p>
 */
public final class MemoryGovernorCheck {
    private static int failures;

    public static void main(String[] args) throws Exception {
        MemoryGovernor.ensureBase(12);
        expect("base", MemoryGovernor.baseDistance(), 12);
        expect("initial target", MemoryGovernor.targetDistance(), 12);

        // Critical pressure: jump straight to the minimum.
        set("usage", 0.95);
        retune(System.nanoTime());
        expect("critical level", MemoryGovernor.level().ordinal(), MemoryGovernor.Level.CRITICAL.ordinal());
        expect("critical target", MemoryGovernor.targetDistance(), MemoryGovernor.minDistance());

        // High pressure: one chunk down per second, but not faster.
        set("usage", 0.85);
        set("targetDistance", 12);
        set("lastChangeNanos", System.nanoTime() - 5_000_000_000L);
        retune(System.nanoTime());
        expect("high shrink", MemoryGovernor.targetDistance(), 11);

        set("lastChangeNanos", System.nanoTime());
        retune(System.nanoTime());
        expect("high rate limit", MemoryGovernor.targetDistance(), 11);

        // Calm: grow one chunk every three seconds, never above the base.
        set("usage", 0.40);
        set("targetDistance", 11);
        set("lastChangeNanos", System.nanoTime() - 5_000_000_000L);
        retune(System.nanoTime());
        expect("calm grow", MemoryGovernor.targetDistance(), 12);

        set("usage", 0.40);
        set("targetDistance", 12);
        set("lastChangeNanos", System.nanoTime() - 5_000_000_000L);
        retune(System.nanoTime());
        expect("calm cap at base", MemoryGovernor.targetDistance(), 12);

        // Medium pressure: hold the current value.
        set("usage", 0.80);
        set("level", MemoryGovernor.Level.MEDIUM);
        set("targetDistance", 9);
        set("lastChangeNanos", System.nanoTime() - 5_000_000_000L);
        retune(System.nanoTime());
        expect("medium hold", MemoryGovernor.targetDistance(), 9);

        // Disabled control restores the base.
        set("usage", 0.95);
        set("targetDistance", 6);
        Field enabled = MemoryGovernor.class.getDeclaredField("enabled");
        enabled.setAccessible(true);
        enabled.setBoolean(null, false);
        retune(System.nanoTime());
        expect("disabled restore", MemoryGovernor.targetDistance(), 12);

        System.out.println(failures == 0 ? "PASS: memory governor logic" : "FAIL: " + failures);
        System.exit(failures == 0 ? 0 : 1);
    }

    private static void retune(long now) throws Exception {
        Method m = MemoryGovernor.class.getDeclaredMethod("retune", long.class);
        m.setAccessible(true);
        m.invoke(null, now);
    }

    private static void set(String name, Object value) throws Exception {
        Field f = MemoryGovernor.class.getDeclaredField(name);
        f.setAccessible(true);
        if (f.getType() == double.class) {
            f.setDouble(null, (Double) value);
        } else if (f.getType() == int.class) {
            f.setInt(null, (Integer) value);
        } else if (f.getType() == long.class) {
            f.setLong(null, (Long) value);
        } else {
            f.set(null, value);
        }
    }

    private static void expect(String label, int actual, int expected) {
        if (actual != expected) {
            System.out.println("FAIL: " + label + " actual=" + actual + " expected=" + expected);
            failures++;
        } else {
            System.out.println("ok: " + label + " = " + actual);
        }
    }
}
