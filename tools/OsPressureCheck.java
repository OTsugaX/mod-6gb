package com.rustboost.opt;

/**
 * Developer check for the OS pressure parsing (F2). The parser is pure:
 * lines from /proc/pressure in, pressure percentages out.
 */
public final class OsPressureCheck {
    private static int failures;

    public static void main(String[] args) {
        // PSI format: "some avg10=12.34 avg60=5.00 avg300=1.00 total=12345678"
        String cpu = "some avg10=42.00 avg60=10.00 avg300=2.00 total=999999 full avg10=1.00 avg60=0.50 avg300=0.10 total=111";
        check("cpu some avg10 parsed", Math.abs(OsPressure.parsePsiSomeAvg10(cpu) - 42.0) < 0.01);
        check("no psi file -> -1", OsPressure.parsePsiSomeAvg10("") == -1.0);
        check("garbage line -> -1", OsPressure.parsePsiSomeAvg10("garbage content") == -1.0);

        String mem = "some avg10=5.55 avg60=3.00 avg300=1.00 total=222";
        check("mem some avg10 parsed", Math.abs(OsPressure.parsePsiSomeAvg10(mem) - 5.55) < 0.01);

        // meminfo: MemAvailable in kB -> GB available
        String meminfo = "MemTotal:       16384000 kB\n"
                + "MemFree:         1024000 kB\n"
                + "MemAvailable:    6144000 kB\n";
        check("memavailable parsed", Math.abs(OsPressure.parseMemAvailableKb(meminfo) - 6144000.0) < 0.5);
        check("meminfo empty -> -1", OsPressure.parseMemAvailableKb("") == -1.0);

        // Level from the friend's calibration: mem >=5/15/30 => 1/2/3, cpu >=40/60/80 => 1/2/3, combined by max.
        check("mem 10 com cpu calma -> level 1 (calibracao 5/15/30)", OsPressure.levelFrom(2.0, 10.0) == 1);
        check("calm real (cpu 2, mem 3) stays 0", OsPressure.levelFrom(2.0, 3.0) == 0);
        check("cpu 50 -> level 1", OsPressure.levelFrom(50.0, 10.0) == 1);
        check("cpu 70 -> level 2", OsPressure.levelFrom(70.0, 10.0) == 2);
        check("mem 20 with calm cpu -> level 2", OsPressure.levelFrom(10.0, 20.0) == 2);
        check("mem 35 with calm cpu -> level 3", OsPressure.levelFrom(10.0, 35.0) == 3);
        check("max wins", OsPressure.levelFrom(85.0, 35.0) == 3);

        System.out.println(failures == 0 ? "PASS: os pressure parsing" : "FAIL: " + failures);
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
