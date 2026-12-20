package com.molox.pointyourdestination;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Dependency-free synthetic checks for the Minecraft-independent traversal.
 * Run with: java -ea -cp <classes> com.molox.pointyourdestination.VoxyRayTraversalSelfTest
 */
public final class VoxyRayTraversalSelfTest {
    private static final long NON_AIR = 1L << 27;
    private static final int MAX_DISTANCE = 512;
    private static final int GROUND_Y = 64;

    private VoxyRayTraversalSelfTest() {
    }

    public static void main(String[] args) {
        testStraightDown();
        testObliqueRaysAndNegativeCoordinates();
        testAirAndUpwardRaysMiss();
        testCoarseOnlyDataFallsBackApproximately();
        testRootLevelFallback();
        System.out.println("VoxyRayTraversalSelfTest: PASS");
    }

    private static void testStraightDown() {
        VoxyRayTraversal.Result result = cast(0.5, 70.5, 0.5, 0.0, -1.0, 0.0, 128.0, 0, GROUND_Y);
        VoxyRayTraversal.Hit hit = requireHit("straight down", result);
        assertEqual("straight down level", 0, hit.level());
        assertEqual("straight down target", "[0, 64, 0]", target(result, 0.5, 70.5, 0.5, 0.0, -1.0, 0.0));
        assertClose("straight down distance", 5.5, hit.entryDistance(), 1e-7);
        assertTrue("straight down is not approximate", hit.level() == 0);
    }

    private static void testObliqueRaysAndNegativeCoordinates() {
        testOblique("oblique positive", 0.5, 90.25, 0.5, 0.25, -0.7, 0.35, 128.0, 0, GROUND_Y);
        testOblique("oblique negative xz", -123.75, 90.25, -2048.125, -0.31, -0.58, -0.41, 256.0, 0, GROUND_Y);
        testOblique("oblique crossing sections", 2047.9, 75.1, -2049.2, 0.62, -0.25, 0.44, 256.0, 0, GROUND_Y);
        testOblique("diagonal corner", 0.5, 80.5, 0.5, -1.0, -1.0, -1.0, 128.0, 0, GROUND_Y);

        Random random = new Random(0x5EEDL);
        for (int i = 0; i < 40; i++) {
            double dx = random.nextDouble() * 2.0 - 1.0;
            double dy = -(0.15 + random.nextDouble() * 0.8);
            double dz = random.nextDouble() * 2.0 - 1.0;
            double ox = random.nextDouble() * 400.0 - 200.0;
            double oy = 72.0 + random.nextDouble() * 80.0;
            double oz = random.nextDouble() * 400.0 - 200.0;
            testOblique("seeded oblique " + i, ox, oy, oz, dx, dy, dz, 2048.0, 0, GROUND_Y);
        }
    }

    private static void testOblique(String name, double ox, double oy, double oz,
                                    double dx, double dy, double dz, double maxDistance,
                                    int lowestLevel, int groundY) {
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double ux = dx / length;
        double uy = dy / length;
        double uz = dz / length;
        VoxyRayTraversal.Result result = cast(ox, oy, oz, ux, uy, uz, maxDistance, lowestLevel, groundY);
        VoxyRayTraversal.Hit hit = requireHit(name, result);
        assertEqual(name + " finest level", 0, hit.level());
        double planeY = groundY + 1.0;
        double expectedDistance = (planeY - oy) / uy;
        assertClose(name + " distance", expectedDistance, hit.entryDistance(), 1e-5);

        double inside = hit.entryDistance() + 1e-3;
        String expected = "[" + (int) Math.floor(ox + ux * inside) + ", " + groundY + ", "
                + (int) Math.floor(oz + uz * inside) + "]";
        assertEqual(name + " target", expected, target(result, ox, oy, oz, ux, uy, uz));
    }

    private static void testAirAndUpwardRaysMiss() {
        VoxyRayTraversal.Result upward = cast(0.5, 70.5, 0.5, 0.3, 0.8, -0.2, MAX_DISTANCE, 0, GROUND_Y);
        assertTrue("upward ray must miss", upward.hit() == null);

        // The ray stays above ground, although 16-block coarse cells below it
        // contain ground. Refinement must not turn coarse occupancy into a hit.
        VoxyRayTraversal.Result aboveGround = cast(0.5, 70.5, 0.5, 1.0, 0.0, 0.0, 200.0, 0, GROUND_Y);
        assertTrue("horizontal ray above flat ground must miss", aboveGround.hit() == null);
    }

    private static void testCoarseOnlyDataFallsBackApproximately() {
        VoxyRayTraversal.Result result = cast(0.5, 70.5, 0.5, 0.0, -1.0, 0.0, 128.0, 2, GROUND_Y);
        VoxyRayTraversal.Hit hit = requireHit("coarse-only fallback", result);
        assertEqual("coarse-only lod", 2, hit.level());
        assertEqual("coarse-only voxel size", 4, hit.blockScale());
        assertClose("coarse-only entry distance", 2.5, hit.entryDistance(), 1e-7);
        assertEqual("coarse-only target", "[0, 67, 0]", target(result, 0.5, 70.5, 0.5, 0.0, -1.0, 0.0));
    }

    private static void testRootLevelFallback() {
        VoxyRayTraversal.Result result = cast(0.5, 70.5, 0.5, 0.0, -1.0, 0.0, 128.0, 0, GROUND_Y, 3);
        VoxyRayTraversal.Hit hit = requireHit("root-level fallback", result);
        assertEqual("root-level fallback finds finer data", 0, hit.level());
        assertEqual("root-level fallback root", 3, result.rootLevel());
    }

    private static VoxyRayTraversal.Result cast(double ox, double oy, double oz,
                                                double dx, double dy, double dz,
                                                double maxDistance, int lowestLevel, int groundY) {
        return cast(ox, oy, oz, dx, dy, dz, maxDistance, lowestLevel, groundY, VoxyRayTraversal.MAX_LOD_LEVEL);
    }

    private static VoxyRayTraversal.Result cast(double ox, double oy, double oz,
                                                double dx, double dy, double dz,
                                                double maxDistance, int lowestLevel, int groundY, int highestLevel) {
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return new VoxyRayTraversal(
                ox, oy, oz, dx / length, dy / length, dz / length,
                maxDistance,
                mapping -> (mapping & NON_AIR) == 0L,
                new FlatGround(groundY, lowestLevel, highestLevel)
        ).raycast();
    }

    private static VoxyRayTraversal.Hit requireHit(String name, VoxyRayTraversal.Result result) {
        if (result.hit() == null) {
            throw new AssertionError(name + " unexpectedly missed: " + result.stats());
        }
        return result.hit();
    }

    private static String target(VoxyRayTraversal.Result result, double ox, double oy, double oz,
                                 double dx, double dy, double dz) {
        VoxyRayTraversal.Hit hit = result.hit();
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double inside = hit.entryDistance() + 1e-3;
        int x = (int) Math.floor(ox + dx / length * inside);
        int y = (int) Math.floor(oy + dy / length * inside);
        int z = (int) Math.floor(oz + dz / length * inside);
        int scale = hit.blockScale();
        x = Math.max(hit.voxelX() * scale, Math.min(hit.voxelX() * scale + scale - 1, x));
        y = Math.max(hit.voxelY() * scale, Math.min(hit.voxelY() * scale + scale - 1, y));
        z = Math.max(hit.voxelZ() * scale, Math.min(hit.voxelZ() * scale + scale - 1, z));
        return "[" + x + ", " + y + ", " + z + "]";
    }

    private static void assertTrue(String message, boolean condition) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void assertEqual(String message, Object expected, Object actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError(message + ": expected=" + expected + " actual=" + actual);
        }
    }

    private static void assertClose(String message, double expected, double actual, double tolerance) {
        if (Math.abs(expected - actual) > tolerance) {
            throw new AssertionError(message + ": expected=" + expected + " actual=" + actual);
        }
    }

    /** Flat terrain whose highest solid block is {@code groundY}. */
    private static final class FlatGround implements VoxyRayTraversal.SectionSnapshots {
        private final int groundY;
        private final int lowestLevel;
        private final int highestLevel;
        private final Map<Long, long[]> cache = new HashMap<>();

        private FlatGround(int groundY, int lowestLevel, int highestLevel) {
            this.groundY = groundY;
            this.lowestLevel = lowestLevel;
            this.highestLevel = highestLevel;
        }

        @Override
        public long[] get(int level, int sectionX, int sectionY, int sectionZ) {
            if (level < this.lowestLevel || level > this.highestLevel) {
                return null;
            }
            long key = ((long) level << 60)
                    ^ ((long) sectionY << 40)
                    ^ ((long) sectionZ << 20)
                    ^ (sectionX & 0xFFFFFL);
            return this.cache.computeIfAbsent(key, ignored -> this.build(level, sectionX, sectionY, sectionZ));
        }

        private long[] build(int level, int sectionX, int sectionY, int sectionZ) {
            long[] data = new long[VoxyRayTraversal.SECTION_VOLUME];
            int scale = 1 << level;
            boolean nonEmpty = false;
            for (int localY = 0; localY < 32; localY++) {
                long worldVoxelY = ((long) sectionY << 5) + localY;
                if (worldVoxelY * scale > this.groundY) {
                    continue;
                }
                nonEmpty = true;
                int base = localY << 10;
                for (int localZ = 0; localZ < 32; localZ++) {
                    int row = base | (localZ << 5);
                    for (int localX = 0; localX < 32; localX++) {
                        data[row | localX] = NON_AIR;
                    }
                }
            }
            // Voxy's acquireIfExists returns null for empty sections.
            return nonEmpty ? data : null;
        }
    }
}
