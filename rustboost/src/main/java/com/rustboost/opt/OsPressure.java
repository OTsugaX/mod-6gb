package com.rustboost.opt;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * F2 (author's advanced plan): OS pressure, read from the system - not the JVM.
 *
 * <p>Sources: /proc/pressure/{cpu,memory,io} (PSI "some avg10" lines) and
 * /proc/meminfo (MemAvailable). Read-only, no network, no credentials. The
 * pure parsing helpers are covered by tools/OsPressureCheck.java.</p>
 */
public final class OsPressure {
    private OsPressure() {
    }

    // Calibration from the author's plan (levels 1/2/3).
    private static final double[] CPU_LEVELS = {40.0, 60.0, 80.0};
    private static final double[] MEM_LEVELS = {5.0, 15.0, 30.0};

    /** Parses the "some avg10=NN.NN" value from a /proc/pressure line block. -1 when absent. */
    public static double parsePsiSomeAvg10(String content) {
        if (content == null) {
            return -1.0;
        }
        for (String line : content.split("\n")) {
            line = line.trim();
            if (line.startsWith("some ")) {
                for (String token : line.split("\\s+")) {
                    if (token.startsWith("avg10=")) {
                        try {
                            return Double.parseDouble(token.substring("avg10=".length()));
                        } catch (NumberFormatException e) {
                            return -1.0;
                        }
                    }
                }
            }
        }
        return -1.0;
    }

    /** Parses MemAvailable (kB) from /proc/meminfo content. -1 when absent. */
    public static double parseMemAvailableKb(String content) {
        if (content == null) {
            return -1.0;
        }
        for (String line : content.split("\n")) {
            if (line.startsWith("MemAvailable:")) {
                String value = line.substring("MemAvailable:".length()).replace("kB", "").trim();
                try {
                    return Double.parseDouble(value);
                } catch (NumberFormatException e) {
                    return -1.0;
                }
            }
        }
        return -1.0;
    }

    /** Combined pressure level (0-3) from cpu and memory PSI avg10 values (percent). */
    public static int levelFrom(double cpuAvg10, double memAvg10) {
        int level = 0;
        for (double t : CPU_LEVELS) {
            if (cpuAvg10 >= t && level < 3) {
                level++;
            }
        }
        int memLevel = 0;
        for (double t : MEM_LEVELS) {
            if (memAvg10 >= t && memLevel < 3) {
                memLevel++;
            }
        }
        return Math.max(level, memLevel);
    }

    /** One OS sample: returns the combined level (0-3), or -1 when nothing is readable. */
    public static int sampleLevel() {
        double cpu = parsePsiSomeAvg10(readFile("/proc/pressure/cpu"));
        double mem = parsePsiSomeAvg10(readFile("/proc/pressure/memory"));
        double memAvailableKb = parseMemAvailableKb(readFile("/proc/meminfo"));
        double memPct = -1.0;
        if (memAvailableKb > 0 && mem > 0) {
            memPct = mem;
        }
        if (cpu < 0 && memPct < 0) {
            return -1;
        }
        double cpuValue = Math.max(0, cpu);
        double memValue = memPct < 0 ? 0 : memPct;
        if (cpu < 0 && memPct >= 0) {
            return levelFrom(0, memValue);
        }
        if (memPct < 0 && cpu >= 0) {
            return levelFrom(cpuValue, 0);
        }
        return levelFrom(cpuValue, memValue);
    }

    private static String readFile(String path) {
        try {
            return Files.readString(Path.of(path));
        } catch (IOException e) {
            return "";
        }
    }

    /** Human line for logs. */
    public static String describe(double cpuAvg10, double memAvg10) {
        return String.format(Locale.ROOT, "os cpu=%.1f%% mem=%.1f%%", cpuAvg10, memAvg10);
    }
}
