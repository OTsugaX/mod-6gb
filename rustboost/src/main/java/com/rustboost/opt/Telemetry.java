package com.rustboost.opt;

import com.rustboost.RustBoost;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;

/**
 * One CSV line per second of play: the session telemetry that feeds the bench
 * (docs/sessao-3) without anyone pressing F3. Appends to
 * {@code logs/telemetry-<session-start>.csv}, one file per game session.
 * Measurement only: it writes a file and changes nothing in the game.
 */
public final class Telemetry {
    private Telemetry() {
    }

    private static volatile boolean enabled = true;
    private static Path sessionFile;
    private static boolean headerWritten;

    public static String header() {
        return "time,fps,frame_ms,tick_ms,radius,culled,heap_pct,gc_rate_ms_s,gc_max_ms";
    }

    /** The numeric part of the line, comma separated (pure, covered by TelemetryCheck). */
    public static String formatValues(double fps, double frameMs, double tickMs, double radius,
                                      long culled, double heapPct, double gcRate, double gcMax) {
        return String.format(java.util.Locale.ROOT, "%.1f,%.1f,%.1f,%.1f,%d,%.1f,%.1f,%.1f",
                fps, frameMs, tickMs, radius, culled, heapPct, gcRate, gcMax);
    }

    /** Called once per second of play from the client frame loop. */
    public static void onSecond(double fps, double frameMs, double tickMs, double radius,
                                long culled, double heapUsedBytes, double heapMaxBytes,
                                double gcRate, double gcMax) {
        if (!enabled) {
            return;
        }
        double heapPct = heapMaxBytes > 0 ? 100.0 * heapUsedBytes / heapMaxBytes : 0.0;
        String line = Instant.now().toString() + "," + formatValues(
                fps, frameMs, tickMs, radius, culled, heapPct, gcRate, gcMax);
        try {
            if (sessionFile == null) {
                Path logs = FMLPaths.GAMEDIR.get().resolve("logs");
                Files.createDirectories(logs);
                sessionFile = logs.resolve("telemetry-"
                        + Instant.now().toString().substring(0, 16).replace(':', '-') + ".csv");
                headerWritten = false;
            }
            if (!headerWritten) {
                Files.writeString(sessionFile, header() + "\n", StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                headerWritten = true;
            }
            Files.writeString(sessionFile, line + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            RustBoost.LOGGER.warn("[RustBoost] telemetry write failed once: {}", e.toString());
            enabled = false; // kill-switch: never spam the log
        }
    }

    public static void configure(boolean value) {
        enabled = value;
    }

    public static boolean isEnabled() {
        return enabled;
    }
}
