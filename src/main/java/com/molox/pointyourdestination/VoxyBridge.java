package com.molox.pointyourdestination;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import net.minecraft.world.level.Level;

/**
 * Reflective boundary to Voxy's public classes.
 *
 * <p>Voxy is not a compile-time or runtime dependency of this mod. Keeping all
 * Voxy type names out of the compiled class descriptors means the mod still
 * loads when Voxy is absent. The installed Voxy build is a Fabric 1.21.11 jar;
 * Roxy remaps its Minecraft references for NeoForge 1.21.1 at runtime. The
 * handles below only use Voxy's own names and primitive/JDK descriptors.</p>
 */
final class VoxyBridge {
    private final MethodHandle ofEngineNullable;
    private final MethodHandle acquireReference;
    private final MethodHandle releaseReference;
    private final MethodHandle acquireSectionIfExists;
    private final MethodHandle copySectionData;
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

        this.copySectionData = lookup.findVirtual(
                        worldSection,
                        "copyData",
                        MethodType.methodType(long[].class))
                .asType(MethodType.methodType(long[].class, Object.class));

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
        return (long[]) this.copySectionData.invokeExact(section);
    }

    void releaseSection(Object section) throws Throwable {
        int ignored = (int) this.releaseSection.invokeExact(section);
    }

    boolean isAir(long mapping) throws Throwable {
        return (boolean) this.isAirMapping.invokeExact(mapping);
    }
}
