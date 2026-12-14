package com.rustboost.opt;

/**
 * Developer check for the telemetry CSV line format. Not part of the mod jar.
 */
public final class TelemetryCheck {
    private static int failures;

    public static void main(String[] args) {
        check("header", Telemetry.header().equals(
                "time,fps,frame_ms,tick_ms,radius,culled,heap_pct,gc_rate_ms_s,gc_max_ms"));
        check("values line", Telemetry.formatValues(60.0, 16.7, 2.4, 96.0, 127, 47.0, 0.0, 0.0)
                .equals("60.0,16.7,2.4,96.0,127,47.0,0.0,0.0"));
        check("values line with gc data", Telemetry.formatValues(78.0, 12.8, 11.6, 96.0, 542, 28.0, 40.0, 120.0)
                .equals("78.0,12.8,11.6,96.0,542,28.0,40.0,120.0"));

        System.out.println(failures == 0 ? "PASS: telemetry format" : "FAIL: " + failures);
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
