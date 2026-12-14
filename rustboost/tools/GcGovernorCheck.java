package com.rustboost.opt;

/**
 * Developer check for the GC-aware decision logic. Not part of the mod jar.
 *
 * <p>Covers the pure classifier of {@link GcPauseMonitor}: the level it reports
 * for a given pause duty-cycle rate, max recent pause and target.</p>
 */
public final class GcGovernorCheck {
    private static int failures;

    public static void main(String[] args) {
        // Young-only flood: high duty-cycle rate, but no single big pause.
        // The rate may push HIGH, never CRITICAL on its own.
        check("young flood: rate high, pauses small -> HIGH",
              GcPauseMonitor.classify(250, 120, 200, MemoryGovernor.Level.MEDIUM)
                  == MemoryGovernor.Level.HIGH);

        // One heavy pause with a calm rate: the old-generation signal.
        check("single 450ms pause with calm rate -> CRITICAL",
              GcPauseMonitor.classify(50, 450, 200, MemoryGovernor.Level.CALM)
                  == MemoryGovernor.Level.CRITICAL);

        // Calm rate, small pauses: nothing to see here.
        check("calm rate and small pauses -> CALM",
              GcPauseMonitor.classify(30, 90, 200, MemoryGovernor.Level.CALM)
                  == MemoryGovernor.Level.CALM);

        // No beans / no data (SerialGC in CI, first second after launch):
        // no signal, keep the current level - v0.1 behavior.
        check("zero data keeps current level",
              GcPauseMonitor.classify(0, 0, 200, MemoryGovernor.Level.MEDIUM)
                  == MemoryGovernor.Level.MEDIUM);

        // Exactly at the target rate: not yet HIGH (strict inequality).
        check("rate at target keeps current",
              GcPauseMonitor.classify(200, 100, 200, MemoryGovernor.Level.MEDIUM)
                  == MemoryGovernor.Level.MEDIUM);

        System.out.println(failures == 0 ? "PASS: gc governor logic"
                                         : "FAIL: " + failures);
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
