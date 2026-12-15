package com.rustboost.nativebridge;

/**
 * Developer smoke test for the JNI layer. Not part of the mod jar.
 *
 * <p>Run from the project root after {@code cargo build --release}:</p>
 * <pre>
 * javac -cp build/classes/java/main -d build/classes/smoke tools/JniSmokeTest.java
 * java -cp build/classes/java/main:build/classes/smoke:src/main/resources JniSmokeTest
 * </pre>
 * The file {@code src/main/resources/natives/<platform>/librustboost.so} must exist;
 * the Gradle task {@code bundleNatives} creates it in the build output.
 */
public final class JniSmokeTest {
    private static int failures;

    public static void main(String[] args) {
        System.out.println("native load: " + NativeLib.load() + " -> " + NativeLib.describe());
        if (!NativeLib.available()) {
            System.out.println("FAIL: native layer did not load");
            System.exit(1);
        }

        double[] xs = {0.0, 3.0, 10.0, 1.0};
        double[] ys = {0.0, 4.0, 0.0, 1.0};
        double[] zs = {0.0, 0.0, 0.0, 1.0};

        long[] nativeMask = new long[1];
        long[] javaMask = new long[1];
        int nativeKept = NativeLib.distMask(0, 0, 0, 25.0, xs, ys, zs, 4, nativeMask);
        int javaKept = Kernels.javaDistMask(0, 0, 0, 25.0, xs, ys, zs, 4, javaMask);
        check("distMask count", nativeKept, javaKept);
        check("distMask bits", nativeMask[0], javaMask[0]);

        // A frame may reuse the backing arrays after most entities left.
        nativeMask[0] = -1L;
        nativeKept = NativeLib.distMask(0, 0, 0, 25, xs, ys, zs, 1, nativeMask);
        check("active prefix only", nativeKept, 1);
        check("stale mask bits cleared", nativeMask[0], 1);

        int[] nativeOut = new int[2];
        int[] javaOut = new int[2];
        int nativeCount = NativeLib.nearestK(0, 0, 0, 1e9, xs, ys, zs, 4, 2, nativeOut);
        int javaCount = Kernels.javaNearestK(0, 0, 0, 1e9, xs, ys, zs, 4, 2, javaOut);
        check("nearestK count", nativeCount, javaCount);
        check("nearestK index 0", nativeOut[0], javaOut[0]);
        check("nearestK index 1", nativeOut[1], javaOut[1]);

        double nativeGov = NativeLib.governor(100.0, 30.0, 16.0, 10.0, 200.0, 8.0);
        double javaGov = Kernels.javaGovernor(100.0, 30.0, 16.0, 10.0, 200.0, 8.0);
        System.out.println("governor native=" + nativeGov + " java=" + javaGov);
        if (Math.abs(nativeGov - javaGov) > 1.0e-9) {
            System.out.println("FAIL: governor mismatch");
            failures++;
        }

        // frustumMask: 6 floats per box (min/max xyz), 4 floats per plane
        // (a,b,c,d; inside when a*x+b*y+c*z+d >= 0). Camera at origin, +z view.
        float[] boxes = {
                -1.0f, -1.0f, 2.0f, 1.0f, 1.0f, 4.0f,   // in front, inside
                1.0f, -1.0f, -6.0f, 3.0f, 1.0f, -4.0f,  // behind the camera, culled
                -0.5f, -0.5f, 1.0f, 0.5f, 0.5f, 2.0f,   // in front, inside
        };
        float[] planes = {
                0.0f, 0.0f, 1.0f, -0.5f,
                1.0f, 0.0f, 0.0f, 2.0f,
                -1.0f, 0.0f, 0.0f, 2.0f,
                0.0f, 1.0f, 0.0f, 2.0f,
        };
        long[] nativeFMask = new long[1];
        long[] javaFMask = new long[1];
        int nativeKeptF = NativeLib.frustumMask(boxes, planes, nativeFMask);
        int javaKeptF = Kernels.javaFrustumMask(boxes, planes, javaFMask);
        check("frustumMask count", nativeKeptF, javaKeptF);
        check("frustumMask bits", nativeFMask[0], javaFMask[0]);

        System.out.println(failures == 0 ? "PASS: native and java kernels agree" : "FAIL: " + failures + " mismatch(es)");
        System.exit(failures == 0 ? 0 : 1);
    }

    private static void check(String label, long nativeValue, long javaValue) {
        if (nativeValue != javaValue) {
            System.out.println("FAIL: " + label + " native=" + nativeValue + " java=" + javaValue);
            failures++;
        } else {
            System.out.println("ok: " + label + " = " + nativeValue);
        }
    }
}
