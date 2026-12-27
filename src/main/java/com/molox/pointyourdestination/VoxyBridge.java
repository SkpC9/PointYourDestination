package com.molox.pointyourdestination;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import java.util.Arrays;

import net.minecraft.world.level.Level;

/**
 * Reflective boundary to Voxy's public classes.
 *
 * <p>Voxy is not a compile-time or runtime dependency of this mod. Keeping all
 * Voxy type names out of the compiled class descriptors means the mod still
 * loads when Voxy is absent. Two Voxy API generations are supported:
 * official Voxy 0.2.x (e.g. the Fabric 1.21.11 jar that Roxy remaps for
 * NeoForge 1.21.1 at runtime) exposes {@code WorldSection.copyData()}, while
 * the Voxy 0.5.x / Neo-Voxy (NHblock714 lineage) port replaced it with a
 * pooled {@code WorldSection.materialize()}. The bridge binds whichever
 * exists; for materialize() it takes its own defensive copy so the snapshot
 * stays valid after the section is released. The handles below only use
 * Voxy's own names and primitive/JDK descriptors.</p>
 */
final class VoxyBridge {
    private final MethodHandle ofEngineNullable;
    private final MethodHandle acquireReference;
    private final MethodHandle releaseReference;
    private final MethodHandle acquireSectionIfExists;
    /** {@code WorldSection.copyData()} when the installed Voxy exposes it; null on the 0.5.x API. */
    private final MethodHandle copySectionData;
    /** {@code WorldSection.materialize()} fallback for Voxy 0.5.x / Neo-Voxy; null when copyData exists. */
    private final MethodHandle materializeSection;
    private final MethodHandle releaseSection;
    private final MethodHandle isAirMapping;

    private VoxyBridge() throws ReflectiveOperationException {
        Class<?> worldIdentifier = loadVoxyClass("me.cortex.voxy.commonImpl.WorldIdentifier");
        Class<?> worldEngine = loadVoxyClass("me.cortex.voxy.common.world.WorldEngine");
        Class<?> worldSection = loadVoxyClass("me.cortex.voxy.common.world.WorldSection");
        Class<?> mapper = loadVoxyClass("me.cortex.voxy.common.world.other.Mapper");

        MethodHandles.Lookup lookup = MethodHandles.lookup();

        this.ofEngineNullable = lookup.findStatic(
                        worldIdentifier,
                        "ofEngineNullable",
                        MethodType.methodType(worldEngine, Level.class))
                .asType(MethodType.methodType(Object.class, Level.class));

        this.acquireReference = lookup.findVirtual(
                        worldEngine,
                        "acquireRef",
                        MethodType.methodType(void.class))
                .asType(MethodType.methodType(void.class, Object.class));

        this.releaseReference = lookup.findVirtual(
                        worldEngine,
                        "releaseRef",
                        MethodType.methodType(void.class))
                .asType(MethodType.methodType(void.class, Object.class));

        this.acquireSectionIfExists = lookup.findVirtual(
                        worldEngine,
                        "acquireIfExists",
                        MethodType.methodType(worldSection, int.class, int.class, int.class, int.class))
                .asType(MethodType.methodType(Object.class, Object.class, int.class, int.class, int.class, int.class));

        MethodHandle copyDataHandle = null;
        MethodHandle materializeHandle = null;
        try {
            copyDataHandle = lookup.findVirtual(
                            worldSection,
                            "copyData",
                            MethodType.methodType(long[].class))
                    .asType(MethodType.methodType(long[].class, Object.class));
        } catch (NoSuchMethodException e) {
            // Voxy 0.5.x / Neo-Voxy: copyData() was replaced by a pooled
            // materialize(); keep the same defensive-copy contract on our side.
            materializeHandle = lookup.findVirtual(
                            worldSection,
                            "materialize",
                            MethodType.methodType(long[].class))
                    .asType(MethodType.methodType(long[].class, Object.class));
        }
        this.copySectionData = copyDataHandle;
        this.materializeSection = materializeHandle;

        this.releaseSection = lookup.findVirtual(
                        worldSection,
                        "release",
                        MethodType.methodType(int.class))
                .asType(MethodType.methodType(int.class, Object.class));

        this.isAirMapping = lookup.findStatic(
                mapper,
                "isAir",
                MethodType.methodType(boolean.class, long.class));
    }

    static VoxyBridge create() throws ReflectiveOperationException {
        return new VoxyBridge();
    }

    private static Class<?> loadVoxyClass(String name) throws ClassNotFoundException {
        ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
        ClassNotFoundException contextFailure = null;
        if (contextLoader != null) {
            try {
                return Class.forName(name, false, contextLoader);
            } catch (ClassNotFoundException e) {
                contextFailure = e;
            }
        }
        try {
            return Class.forName(name, false, VoxyBridge.class.getClassLoader());
        } catch (ClassNotFoundException e) {
            if (contextFailure != null) {
                e.addSuppressed(contextFailure);
            }
            throw e;
        }
    }

    Object getEngine(Level level) throws Throwable {
        return (Object) this.ofEngineNullable.invokeExact(level);
    }

    void acquireEngineReference(Object engine) throws Throwable {
        this.acquireReference.invokeExact(engine);
    }

    void releaseEngineReference(Object engine) throws Throwable {
        this.releaseReference.invokeExact(engine);
    }

    Object acquireSectionIfExists(Object engine, int level, int sectionX, int sectionY, int sectionZ) throws Throwable {
        return (Object) this.acquireSectionIfExists.invokeExact(engine, level, sectionX, sectionY, sectionZ);
    }

    long[] copySectionData(Object section) throws Throwable {
        if (this.copySectionData != null) {
            return (long[]) this.copySectionData.invokeExact(section);
        }
        // materialize() hands back the section's live (possibly pooled) array;
        // copy it so the snapshot survives the section release that follows.
        long[] live = (long[]) this.materializeSection.invokeExact(section);
        return Arrays.copyOf(live, live.length);
    }

    void releaseSection(Object section) throws Throwable {
        int ignored = (int) this.releaseSection.invokeExact(section);
    }

    boolean isAir(long mapping) throws Throwable {
        return (boolean) this.isAirMapping.invokeExact(mapping);
    }
}
