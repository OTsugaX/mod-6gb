package com.rustboost.opt;

import com.rustboost.nativebridge.Kernels;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;

/**
 * Per-frame culling batch.
 *
 * <p>Once per frame the positions of all rendered entities are copied into
 * plain arrays and one Rust call marks the ones inside the live radius. The
 * mixin on {@code EntityRenderDispatcher#shouldRender} then checks one bit
 * per entity and confirms rejected candidates against the current camera.</p>
 */
public final class CullCache {
    private static double[] xs = new double[1024];
    private static double[] ys = new double[1024];
    private static double[] zs = new double[1024];
    private static long[] mask = new long[16];
    private static final Int2IntMap SLOT_BY_ID = new Int2IntOpenHashMap(1024);
    private static int count;
    private static boolean fresh;

    private CullCache() {
    }

    /** Rebuilds the batch. Called on the render thread before the frame is drawn. */
    public static void refresh(ClientLevel level, Vec3 camera, double radius) {
        fresh = false;
        SLOT_BY_ID.clear();
        int n = 0;
        for (Entity entity : level.entitiesForRendering()) {
            if (n == xs.length) {
                grow();
            }
            xs[n] = entity.getX();
            ys[n] = entity.getY();
            zs[n] = entity.getZ();
            SLOT_BY_ID.put(entity.getId(), n);
            n++;
        }
        count = n;

        int words = Math.max(1, (n + 63) >>> 6);
        if (mask.length < words) {
            mask = new long[words];
        }
        if (n > 0) {
            Kernels.distMask(camera.x, camera.y, camera.z, radius * radius, xs, ys, zs, n, mask);
        } else {
            Arrays.fill(mask, 0L);
        }
        fresh = true;
    }

    /** True when this entity is outside the live radius and can be skipped. */
    public static boolean shouldCull(Entity entity) {
        if (!fresh || !Tuning.isEnabled()) {
            return false;
        }
        int slot = SLOT_BY_ID.getOrDefault(entity.getId(), -1);
        if (slot < 0 || slot >= count) {
            return false;
        }
        boolean inside = (mask[slot >> 6] & (1L << (slot & 63))) != 0L;
        return !inside;
    }

    /** A camera or entity can move inside the radius after the frame batch was built. */
    public static boolean shouldCull(Entity entity, double camX, double camY, double camZ) {
        return shouldCull(entity) && outsideLiveRadius(entity.distanceToSqr(camX, camY, camZ),
                Tuning.entityCullDistance());
    }

    static boolean outsideLiveRadius(double distanceSquared, double radius) {
        return distanceSquared > radius * radius;
    }

    private static void grow() {
        int size = xs.length * 2;
        xs = Arrays.copyOf(xs, size);
        ys = Arrays.copyOf(ys, size);
        zs = Arrays.copyOf(zs, size);
    }
}
