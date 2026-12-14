package com.rustboost.nativebridge;

import com.rustboost.RustBoost;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

/**
 * Loads the Rust native layer from the mod jar and declares the JNI methods.
 *
 * <p>Call {@link #load()} once. It never throws: when the library is missing or
 * cannot load, {@link #available()} stays false and {@link Kernels} uses the
 * Java fallback.</p>
 */
public final class NativeLib {
    private static volatile boolean available;
    private static volatile String version = "unavailable";
    private static volatile String failure = "";

    private NativeLib() {
    }

    /** Loads the library for the host platform. Returns true on success. */
    public static synchronized boolean load() {
        if (available) {
            return true;
        }
        String platform = platformDir();
        String fileName = libraryFileName();
        String resource = "/natives/" + platform + "/" + fileName;

        try (InputStream in = NativeLib.class.getResourceAsStream(resource)) {
            if (in == null) {
                failure = "no native library for " + platform + " in the mod jar";
                return false;
            }
            Path dir = Files.createTempDirectory("rustboost-native");
            dir.toFile().deleteOnExit();
            Path target = dir.resolve(fileName);
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            target.toFile().deleteOnExit();
            System.load(target.toAbsolutePath().toString());
            version = nativeVersion();
            available = true;
            failure = "";
            return true;
        } catch (Throwable t) {
            failure = t.getClass().getSimpleName() + ": " + t.getMessage();
            RustBoost.LOGGER.warn("[RustBoost] Native layer not loaded ({}). Using the Java fallback.", failure);
            return false;
        }
    }

    public static boolean available() {
        return available;
    }

    public static String version() {
        return version;
    }

    public static String failure() {
        return failure;
    }

    public static String describe() {
        return available ? version + " [" + platformDir() + "]" : "java fallback (" + failure + ")";
    }

    /** Directory name used inside the jar, for example {@code linux-x86_64}. */
    public static String platformDir() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        String osPart = os.contains("win") ? "windows" : (os.contains("mac") ? "macos" : "linux");
        String archPart = (arch.contains("aarch64") || arch.contains("arm64")) ? "aarch64" : "x86_64";
        return osPart + "-" + archPart;
    }

    public static String libraryFileName() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            return "rustboost.dll";
        }
        if (os.contains("mac")) {
            return "librustboost.dylib";
        }
        return "librustboost.so";
    }

    // ------------------------------------------------------------------
    // Native entry points. Null arrays are treated as empty by the Rust side.
    // ------------------------------------------------------------------

    @Nullable
    static native String nativeVersion();

    static native int distMask(double cx, double cy, double cz, double maxSq,
                               double[] xs, double[] ys, double[] zs, int count, long[] mask);

    static native int frustumMask(float[] boxes, float[] planes, long[] mask);

    static native int nearestK(double cx, double cy, double cz, double maxSq,
                               double[] xs, double[] ys, double[] zs, int count,
                               int k, int[] out);

    static native double governor(double current, double observedMs, double targetMs,
                                  double lower, double upper, double maxStep);
}
