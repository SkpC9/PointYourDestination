package com.molox.pointyourdestination;

import java.util.function.LongPredicate;

/**
 * Read-only, hierarchical voxel traversal over Voxy's stored LOD sections.
 *
 * <p>This class is deliberately independent from Minecraft and Voxy so its
 * coordinate arithmetic can be tested without launching the game. For a Voxy
 * section at level {@code l}, one voxel is {@code 2^l} blocks wide and a
 * section is 32 voxels (and therefore {@code 32 * 2^l} blocks) per axis.
 * The level 0..4 range and storage layout are the ones used by Voxy 0.2.16-beta.</p>
 *
 * <p>The traversal walks the coarsest stored grid first. Whenever it reaches a
 * non-air coarse voxel, it descends into the eight-times-smaller children
 * intersecting the ray. The coarse voxel is occupied if any of its children is
 * occupied, so this descent does not miss fine terrain. If no finer section
 * data at all is available along the path through that voxel, the occupied
 * coarse voxel is returned as an explicitly approximate hit instead.</p>
 *
 * <p>A section Voxy reports as absent ({@code null}) means "no data stored
 * here", not confirmed air, so any gap along one level makes a no-hit at that
 * level untrustworthy: the caller retries the next finer root level instead.
 * Some Voxy builds (e.g. the Neo-Voxy port) keep fine sections while coarser
 * ones lag behind, and trusting a mixed present/missing coarse path as final
 * would miss terrain that is rendered but not yet stored coarsely.</p>
 */
final class VoxyRayTraversal {
    static final int MAX_LOD_LEVEL = 4;
    static final int SECTION_VOXELS = 32;
    static final int SECTION_VOXELS_SHIFT = 5;
    static final int SECTION_VOLUME = SECTION_VOXELS * SECTION_VOXELS * SECTION_VOXELS;

    private static final double END_TOLERANCE = 1e-9;
    private static final double PROBE_DISTANCE = 1e-6;
    private static final double TIE_TOLERANCE = 1e-9;

    @FunctionalInterface
    interface SectionSnapshots {
        /** Returns a defensive 32x32x32 snapshot, or {@code null} when Voxy has no loaded snapshot. */
        long[] get(int level, int sectionX, int sectionY, int sectionZ);
    }

    static final class Stats {
        int visitedCells;
        int sectionsLoaded;
        int missingSections;

        @Override
        public String toString() {
            return "visitedCells=" + this.visitedCells
                    + ", sectionsLoaded=" + this.sectionsLoaded
                    + ", missingSections=" + this.missingSections;
        }
    }

    record Hit(int level, int voxelX, int voxelY, int voxelZ, double entryDistance, long mapping) {
        int blockScale() {
            return 1 << this.level;
        }
    }

    record Result(Hit hit, Stats stats, int rootLevel) {
    }

    private record TraceResult(Hit hit, boolean missingData) {
    }

    private final double originX;
    private final double originY;
    private final double originZ;
    private final double directionX;
    private final double directionY;
    private final double directionZ;
    private final double maxDistance;
    private final LongPredicate isAir;
    private final SectionSnapshots snapshots;
    private final Stats stats = new Stats();

    // One cached defensive snapshot per LOD level is enough for a monotonic ray.
    private final boolean[] cacheValid = new boolean[MAX_LOD_LEVEL + 1];
    private final boolean[] cachePresent = new boolean[MAX_LOD_LEVEL + 1];
    private final int[] cacheSectionX = new int[MAX_LOD_LEVEL + 1];
    private final int[] cacheSectionY = new int[MAX_LOD_LEVEL + 1];
    private final int[] cacheSectionZ = new int[MAX_LOD_LEVEL + 1];
    private final long[][] cacheData = new long[MAX_LOD_LEVEL + 1][];

    VoxyRayTraversal(double originX, double originY, double originZ,
                     double directionX, double directionY, double directionZ,
                     double maxDistance, LongPredicate isAir, SectionSnapshots snapshots) {
        this.originX = originX;
        this.originY = originY;
        this.originZ = originZ;
        this.directionX = directionX;
        this.directionY = directionY;
        this.directionZ = directionZ;
        this.maxDistance = maxDistance;
        this.isAir = isAir;
        this.snapshots = snapshots;
    }

    Result raycast() {
        int previousLevel = -1;
        // A complete coarse grid is authoritative. If its sections are absent,
        // however, try whatever finer levels are available instead of giving up.
        for (int rootLevel = MAX_LOD_LEVEL; rootLevel >= 0; rootLevel--) {
            TraceResult result = this.trace(rootLevel, 0.0, this.maxDistance);
            if (result.hit() != null) {
                return new Result(result.hit(), this.stats, rootLevel);
            }
            if (!result.missingData()) {
                return new Result(null, this.stats, previousLevel >= 0 ? previousLevel : rootLevel);
            }
            previousLevel = rootLevel;
        }
        return new Result(null, this.stats, previousLevel);
    }

    private TraceResult trace(int level, double startDistance, double endDistance) {
        if (!(endDistance > startDistance) || endDistance - startDistance < END_TOLERANCE) {
            return new TraceResult(null, false);
        }

        final int scale = 1 << level;
        final double probe = startDistance + Math.min(PROBE_DISTANCE, (endDistance - startDistance) * 0.25);

        int voxelX = floorDiv(this.originX + this.directionX * probe, scale);
        int voxelY = floorDiv(this.originY + this.directionY * probe, scale);
        int voxelZ = floorDiv(this.originZ + this.directionZ * probe, scale);
        double maxX = boundaryDistance(this.originX, this.directionX, voxelX, scale);
        double maxY = boundaryDistance(this.originY, this.directionY, voxelY, scale);
        double maxZ = boundaryDistance(this.originZ, this.directionZ, voxelZ, scale);
        double deltaX = this.directionX == 0.0 ? Double.POSITIVE_INFINITY : scale / Math.abs(this.directionX);
        double deltaY = this.directionY == 0.0 ? Double.POSITIVE_INFINITY : scale / Math.abs(this.directionY);
        double deltaZ = this.directionZ == 0.0 ? Double.POSITIVE_INFINITY : scale / Math.abs(this.directionZ);

        double entryDistance = startDistance;
        boolean sawMissingSnapshot = false;
        Hit approximateHit = null;

        while (true) {
            this.stats.visitedCells++;
            long[] section = this.snapshot(level, voxelX, voxelY, voxelZ);
            if (section == null) {
                sawMissingSnapshot = true;
            } else {
                int index = ((voxelY & 31) << 10) | ((voxelZ & 31) << 5) | (voxelX & 31);
                long mapping = section[index];
                if (!this.isAir.test(mapping)) {
                    double exitDistance = Math.min(endDistance, Math.min(maxX, Math.min(maxY, maxZ)));
                    if (level == 0) {
                        return new TraceResult(new Hit(level, voxelX, voxelY, voxelZ, entryDistance, mapping), false);
                    }

                    TraceResult finer = this.trace(level - 1, entryDistance, exitDistance);
                    if (finer.hit() != null) {
                        return finer;
                    }
                    if (finer.missingData() && approximateHit == null) {
                        // There is a coarse voxel here but the finer data along
                        // this path gapped. Keep it as a fallback hit and keep
                        // stepping: an exact finer hit elsewhere beats it.
                        approximateHit = new Hit(level, voxelX, voxelY, voxelZ, entryDistance, mapping);
                    }
                }
            }

            double nextBoundary = Math.min(maxX, Math.min(maxY, maxZ));
            if (!(nextBoundary < endDistance - END_TOLERANCE)) {
                break;
            }

            double tieTolerance = TIE_TOLERANCE * Math.max(1.0, Math.abs(nextBoundary));
            if (maxX <= nextBoundary + tieTolerance) {
                voxelX += this.directionX > 0.0 ? 1 : -1;
                maxX += deltaX;
            }
            if (maxY <= nextBoundary + tieTolerance) {
                voxelY += this.directionY > 0.0 ? 1 : -1;
                maxY += deltaY;
            }
            if (maxZ <= nextBoundary + tieTolerance) {
                voxelZ += this.directionZ > 0.0 ? 1 : -1;
                maxZ += deltaZ;
            }
            entryDistance = nextBoundary;
        }
        // A null snapshot means "this section holds no data" (Voxy's
        // acquireIfExists reports absent or unreadable sections as null rather
        // than confirmed air), so any gap along this level makes a no-hit here
        // untrustworthy: report missing so the caller retries a finer root
        // level where the data may still exist.
        if (approximateHit != null) {
            return new TraceResult(approximateHit, false);
        }
        return new TraceResult(null, sawMissingSnapshot);
    }

    private long[] snapshot(int level, int voxelX, int voxelY, int voxelZ) {
        int sectionX = voxelX >> SECTION_VOXELS_SHIFT;
        int sectionY = voxelY >> SECTION_VOXELS_SHIFT;
        int sectionZ = voxelZ >> SECTION_VOXELS_SHIFT;
        if (!this.cacheValid[level]
                || this.cacheSectionX[level] != sectionX
                || this.cacheSectionY[level] != sectionY
                || this.cacheSectionZ[level] != sectionZ) {
            long[] data = this.snapshots.get(level, sectionX, sectionY, sectionZ);
            this.cacheValid[level] = true;
            this.cachePresent[level] = data != null;
            this.cacheSectionX[level] = sectionX;
            this.cacheSectionY[level] = sectionY;
            this.cacheSectionZ[level] = sectionZ;
            this.cacheData[level] = data;
            if (data != null) {
                if (data.length != SECTION_VOLUME) {
                    throw new IllegalStateException("Unexpected Voxy section snapshot length: " + data.length);
                }
                this.stats.sectionsLoaded++;
            } else {
                this.stats.missingSections++;
            }
        }
        return this.cachePresent[level] ? this.cacheData[level] : null;
    }

    private static double boundaryDistance(double origin, double direction, int voxel, int scale) {
        if (direction > 0.0) {
            return ((double) (voxel + 1) * scale - origin) / direction;
        }
        if (direction < 0.0) {
            return ((double) voxel * scale - origin) / direction;
        }
        return Double.POSITIVE_INFINITY;
    }

    private static int floorDiv(double worldCoordinate, int scale) {
        return (int) Math.floor(worldCoordinate / scale);
    }
}
