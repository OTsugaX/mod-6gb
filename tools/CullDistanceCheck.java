package com.rustboost.opt;

import com.rustboost.nativebridge.Kernels;

/** Exercises the frame mask and the dispatcher's live distance check together. */
public final class CullDistanceCheck {
    public static void main(String[] args) {
        double radius = 96;
        double[] batchX = {95, 96, 97, 104, 105, 2048, 2048, 96};
        double[] currentX = {95, 96, 97, 104, 105, 2048, 96, 2048};
        boolean[] expectedCull = {false, false, true, true, true, true, false, false};
        double[] zero = new double[batchX.length];
        long[] mask = new long[1];
        Kernels.distMask(0, 0, 0, radius * radius, batchX, zero, zero, batchX.length, mask);
        for (int i = 0; i < batchX.length; i++) {
            boolean outsideBatch = (mask[0] & (1L << i)) == 0;
            boolean culled = outsideBatch && CullCache.outsideLiveRadius(currentX[i] * currentX[i], radius);
            if (culled != expectedCull[i]) {
                throw new AssertionError("Unexpected cull for batch distance " + batchX[i]
                        + " and render distance " + currentX[i]);
            }
        }
        System.out.println("PASS: live culling distance");
    }
}
