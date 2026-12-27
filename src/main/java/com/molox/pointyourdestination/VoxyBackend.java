package com.molox.pointyourdestination;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

/**
 * Optional Voxy backend.
 *
 * <p>All Voxy objects stay on the raycast worker thread after the engine lookup.
 * The world engine is kept alive by one Voxy reference for the duration of the
 * query. Section data is copied while the section reference is held and is
 * released immediately afterwards; the worker only reads those copies.</p>
 */
final class VoxyBackend {
    private static final double MAX_RAY_DISTANCE = 65536.0;
    private static final double INSIDE_CELL_EPSILON = 1.0e-3;
    private static final Object INIT_LOCK = new Object();

    private static volatile VoxyBridge bridge;
    private static volatile boolean bridgeInitializationFailed;
    private static volatile Throwable bridgeInitializationError;

    private VoxyBackend() {
    }

    static boolean isLoaded() {
        return ModList.get().isLoaded("voxy");
    }

    /**
     * @return true when this backend took responsibility for this click (either
     *         by starting a query or by reporting why it could not); false allows
     *         the caller to try Distant Horizons and then the normal fallback.
     */
    static boolean tryStart(Minecraft mc, Vec3 eyePos, Vec3 lookVec, AtomicBoolean pending,
                            Consumer<RaycastResult> onClientThread) {
        if (mc.level == null || mc.player == null) {
            return false;
        }
        if (!pending.compareAndSet(false, true)) {
            return true;
        }

        VoxyBridge access;
        try {
            access = getBridge();
        } catch (Throwable t) {
            pending.set(false);
            return false;
        }

        final Session session;
        try {
            session = Session.open(access, mc.level);
        } catch (Throwable t) {
            pending.set(false);
            PointYourDestination.LOGGER.warn("[PYD/Voxy] Could not obtain the current world engine: {}", describe(t), t);
            return false;
        }
        if (session == null) {
            pending.set(false);
            return false;
        }

        final Vec3 direction = lookVec.normalize();
        try {
            Thread.ofPlatform().daemon(true).name("pyd-voxy-raycast").start(() -> runQuery(mc, session, eyePos, direction, pending, onClientThread));
        } catch (Throwable t) {
            closeQuietly(session);
            pending.set(false);
            PointYourDestination.LOGGER.warn("[PYD/Voxy] Could not start the raycast worker: {}", describe(t), t);
            return false;
        }
        return true;
    }

    private static VoxyBridge getBridge() throws Throwable {
        VoxyBridge current = bridge;
        if (current != null) {
            return current;
        }
        synchronized (INIT_LOCK) {
            if (bridge != null) {
                return bridge;
            }
            if (bridgeInitializationFailed) {
                throw bridgeInitializationError;
            }
            try {
                bridge = VoxyBridge.create();
                return bridge;
            } catch (Throwable t) {
                bridgeInitializationFailed = true;
                bridgeInitializationError = t;
                PointYourDestination.LOGGER.warn("[PYD/Voxy] Voxy classes are present but the reflective bridge could not be initialized: {}", describe(t), t);
                throw t;
            }
        }
    }

    private static void runQuery(Minecraft mc, Session session, Vec3 eyePos, Vec3 direction,
                                 AtomicBoolean pending, Consumer<RaycastResult> onClientThread) {
        RaycastResult output = null;
        try {
            VoxyRayTraversal.Result traversal = new VoxyRayTraversal(
                    eyePos.x, eyePos.y, eyePos.z,
                    direction.x, direction.y, direction.z,
                    MAX_RAY_DISTANCE,
                    session::isAirMapping,
                    session::snapshot
            ).raycast();

            VoxyRayTraversal.Hit hit = traversal.hit();
            if (hit != null) {
                int blockScale = hit.blockScale();
                int minX = hit.voxelX() * blockScale;
                int minY = hit.voxelY() * blockScale;
                int minZ = hit.voxelZ() * blockScale;
                double insideDistance = Math.min(MAX_RAY_DISTANCE, hit.entryDistance() + INSIDE_CELL_EPSILON);
                Vec3 inside = eyePos.add(direction.scale(insideDistance));
                int targetX = clamp((int) Math.floor(inside.x), minX, minX + blockScale - 1);
                int targetY = clamp((int) Math.floor(inside.y), minY, minY + blockScale - 1);
                int targetZ = clamp((int) Math.floor(inside.z), minZ, minZ + blockScale - 1);
                boolean approximate = hit.level() > 0;

                output = new RaycastResult("voxy", targetX, targetY, targetZ,
                        hit.entryDistance(), approximate, hit.level());
            }
        } catch (Throwable t) {
            PointYourDestination.LOGGER.error("[PYD/Voxy] Raycast failed: " + describe(t), t);
        } finally {
            closeQuietly(session);
        }

        final RaycastResult completed = output;
        mc.execute(() -> {
            pending.set(false);
            onClientThread.accept(completed);
        });
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    private static void closeQuietly(Session session) {
        try {
            session.close();
        } catch (Throwable t) {
            PointYourDestination.LOGGER.warn("[PYD/Voxy] Failed to release the Voxy world engine reference: {}", describe(t), t);
        }
    }

    private static String describe(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current.getClass().getName() + ": " + current.getMessage();
    }

    private static final class Session {
        private final VoxyBridge access;
        private final Object engine;
        private boolean closed;

        private Session(VoxyBridge access, Object engine) {
            this.access = access;
            this.engine = engine;
        }

        static Session open(VoxyBridge access, Level level) throws Throwable {
            Object engine = access.getEngine(level);
            if (engine == null) {
                return null;
            }
            access.acquireEngineReference(engine);
            return new Session(access, engine);
        }

        boolean isAirMapping(long mapping) {
            try {
                return this.access.isAir(mapping);
            } catch (Throwable t) {
                throw new IllegalStateException("Voxy Mapper.isAir failed", t);
            }
        }

        long[] snapshot(int level, int sectionX, int sectionY, int sectionZ) {
            final Object section;
            try {
                section = this.access.acquireSectionIfExists(this.engine, level, sectionX, sectionY, sectionZ);
            } catch (Throwable t) {
                throw new IllegalStateException("Voxy WorldEngine.acquireIfExists failed", t);
            }
            if (section == null) {
                return null;
            }
            try {
                return this.access.copySectionData(section);
            } catch (Throwable t) {
                throw new IllegalStateException("Voxy WorldSection data copy failed", t);
            } finally {
                try {
                    this.access.releaseSection(section);
                } catch (Throwable t) {
                    PointYourDestination.LOGGER.warn("[PYD/Voxy] Failed to release a Voxy section: {}", describe(t), t);
                }
            }
        }

        public void close() throws Throwable {
            if (this.closed) {
                return;
            }
            this.closed = true;
            this.access.releaseEngineReference(this.engine);
        }
    }
}
