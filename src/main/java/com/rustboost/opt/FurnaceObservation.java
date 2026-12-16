package com.rustboost.opt;

import java.util.concurrent.atomic.LongAdder;

/** Session counters. The shadow probe always lets the real ticker run. */
public final class FurnaceObservation {
    private static volatile boolean enabled;
    private static volatile boolean compatible = true;
    private static volatile int maxInterval = 16;
    private static final LongAdder predictions = new LongAdder();
    private static final LongAdder divergences = new LongAdder();

    private FurnaceObservation() {}

    public static void configure(boolean value, int interval, boolean canObserve) {
        compatible = canObserve;
        maxInterval = Math.clamp(interval, 1, 64);
        enabled = value;
    }

    public static boolean requested() { return enabled; }
    public static boolean active() { return enabled && compatible && Tuning.isEnabled(); }
    public static int interval() { return maxInterval; }
    public static void setEnabled(boolean value) {
        enabled = value;
        TuningConfig.save();
    }

    public static void record(boolean changed) {
        predictions.increment();
        if (changed) divergences.increment();
    }

    public static void resetCounters() {
        predictions.reset();
        divergences.reset();
    }

    public static String status() {
        return "Fornalhas · " + (active() ? "sombra" : "inativo") + " · "
                + predictions.sum() + " previsões · " + divergences.sum() + " divergências";
    }
}
