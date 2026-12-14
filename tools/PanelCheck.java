package com.rustboost.command;

/**
 * Developer check for the chat panel math. Not part of the mod jar.
 *
 * <p>Covers the pure helpers: proportional bar segments, health color codes
 * and the heap formatting used by the /rustboost dashboard.</p>
 */
public final class PanelCheck {
    private static int failures;

    public static void main(String[] args) {
        // Bar segments: filled = round(width * ratio), empty = the rest.
        check("bar filled half", Panel.barFilled(12, 0.5) == 6);
        check("bar empty half", Panel.barEmpty(12, 0.5) == 6);
        check("bar filled zero", Panel.barFilled(12, 0.0) == 0);
        check("bar filled full", Panel.barFilled(12, 1.0) == 12);
        check("bar filled over one clamps", Panel.barFilled(12, 1.5) == 12);
        check("bar filled heap 47% of 12", Panel.barFilled(12, 0.47) == 6);
        check("bar empty negative clamps", Panel.barEmpty(12, -0.2) == 12);

        // Health colors: green up to 70%, yellow to 85%, red above.
        check("health green at 47%", Panel.healthCode(0.47).equals("a"));
        check("health green at 70%", Panel.healthCode(0.70).equals("a"));
        check("health yellow at 80%", Panel.healthCode(0.80).equals("e"));
        check("health red at 95%", Panel.healthCode(0.95).equals("c"));

        // FPS health: green at target, yellow from 60% of target, red below.
        check("fps green at target", Panel.fpsCode(60, 60).equals("a"));
        check("fps green above target", Panel.fpsCode(78, 60).equals("a"));
        check("fps yellow at 70% of target", Panel.fpsCode(42, 60).equals("e"));
        check("fps red at 40% of target", Panel.fpsCode(24, 60).equals("c"));

        // Heap formatting: one decimal, no trailing junk.
        check("heap format 4.7/10", Panel.heapLine(4796.0, 10240.0).equals("4.7/10.0 GB"));

        System.out.println(failures == 0 ? "PASS: panel logic" : "FAIL: " + failures);
        System.exit(failures == 0 ? 0 : 1);
    }

    private static void check(String label, boolean condition) {
        if (!condition) {
            System.out.println("FAIL: " + label);
            failures++;
        } else {
            System.out.println("ok: " + label);
        }
    }
}
