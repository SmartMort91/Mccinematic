package dev.reverie.core.world;

import dev.reverie.core.util.Vec3d;

/**
 * A coarse top-down snapshot of the terrain around a point: for each sampled column, the height of the
 * highest surface and what kind of surface it is. Built on the game thread (within a per-tick budget) and
 * then treated as read-only by worker threads. It is a heightmap, so overhangs, caves and interiors are not
 * represented - obstacle checks are "is the camera below the terrain top", which is the failure that matters
 * for outdoor cinematics.
 */
public final class TerrainGrid {

    public enum Surface { UNLOADED, GROUND, WATER, FOLIAGE }

    private final int originX;
    private final int originZ;
    private final int step;
    private final int nx;
    private final int nz;
    private final short[] height;
    private final byte[] surface;
    private int loadedCount;

    public TerrainGrid(int originX, int originZ, int step, int nx, int nz) {
        if (step < 1 || nx < 1 || nz < 1 || (long) nx * nz > 4_000_000L) {
            throw new IllegalArgumentException("Bad grid size");
        }
        this.originX = originX;
        this.originZ = originZ;
        this.step = step;
        this.nx = nx;
        this.nz = nz;
        this.height = new short[nx * nz];
        this.surface = new byte[nx * nz];
    }

    public int nx() {
        return nx;
    }

    public int nz() {
        return nz;
    }

    public int step() {
        return step;
    }

    public int worldX(int ix) {
        return originX + ix * step;
    }

    public int worldZ(int iz) {
        return originZ + iz * step;
    }

    public void set(int ix, int iz, int top, Surface s) {
        int i = iz * nx + ix;
        if (surface[i] == 0 && s != Surface.UNLOADED) {
            loadedCount++;
        }
        height[i] = (short) Math.max(Short.MIN_VALUE + 1, Math.min(Short.MAX_VALUE, top));
        surface[i] = (byte) s.ordinal();
    }

    public boolean in(int ix, int iz) {
        return ix >= 0 && iz >= 0 && ix < nx && iz < nz;
    }

    public boolean loaded(int ix, int iz) {
        return in(ix, iz) && surface[iz * nx + ix] != 0;
    }

    public int height(int ix, int iz) {
        return height[iz * nx + ix];
    }

    public Surface surface(int ix, int iz) {
        return in(ix, iz) ? Surface.values()[surface[iz * nx + ix]] : Surface.UNLOADED;
    }

    public int loadedColumns() {
        return loadedCount;
    }

    public double coverage() {
        return loadedCount / (double) (nx * nz);
    }

    /** Terrain top at a world position (bilinear over loaded neighbours), or NaN when nothing is known. */
    public double groundAt(double x, double z) {
        double fx = (x - originX) / step;
        double fz = (z - originZ) / step;
        int ix = (int) Math.floor(fx);
        int iz = (int) Math.floor(fz);
        double tx = fx - ix;
        double tz = fz - iz;
        double sum = 0;
        double wsum = 0;
        for (int dz = 0; dz <= 1; dz++) {
            for (int dx = 0; dx <= 1; dx++) {
                if (loaded(ix + dx, iz + dz)) {
                    double w = (dx == 0 ? 1 - tx : tx) * (dz == 0 ? 1 - tz : tz);
                    if (w > 1e-9) {
                        sum += w * height(ix + dx, iz + dz);
                        wsum += w;
                    }
                }
            }
        }
        return wsum <= 1e-9 ? Double.NaN : sum / wsum;
    }

    /** True when the point is inside (or closer than {@code margin} above) the known terrain. */
    public boolean blocked(Vec3d p, double margin) {
        double g = groundAt(p.x(), p.z());
        return !Double.isNaN(g) && p.y() < g + margin;
    }

    /** True when a straight line between two points stays above the terrain (by {@code margin}). */
    public boolean lineClear(Vec3d a, Vec3d b, double margin) {
        double len = a.distanceTo(b);
        int n = Math.max(2, (int) Math.ceil(len / Math.max(1.0, step / 2.0)));
        for (int i = 1; i < n; i++) {
            if (blocked(a.lerp(b, (double) i / n), margin)) {
                return false;
            }
        }
        return true;
    }

    /** First point along a ray that is at or below the terrain, or null if the ray never meets it. */
    public Vec3d raycast(Vec3d from, Vec3d dir, double maxDist) {
        Vec3d d = dir.normalize();
        double stepLen = Math.max(1.0, step / 2.0);
        for (double t = stepLen; t <= maxDist; t += stepLen) {
            Vec3d p = from.add(d.scale(t));
            double g = groundAt(p.x(), p.z());
            if (!Double.isNaN(g) && p.y() <= g) {
                return new Vec3d(p.x(), g, p.z());
            }
        }
        return null;
    }
}
