package com.molox.pointyourdestination;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataCache;
import com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataRepo;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiWorldProxy;
import com.seibel.distanthorizons.api.objects.DhApiResult;
import com.seibel.distanthorizons.api.objects.data.DhApiRaycastResult;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * The original Distant Horizons raycast, kept in its own optional class.
 * Nothing here is loaded unless the {@code distanthorizons} mod is present.
 */
final class DistantHorizonsBackend {
    private static final int RAYCAST_DISTANCE = 65536;
    private static IDhApiTerrainDataCache sharedCache;

    private DistantHorizonsBackend() {
    }

    static boolean tryStart(Minecraft mc, Vec3 eyePos, Vec3 lookVec, AtomicBoolean pending,
                            Consumer<RaycastResult> onClientThread) {
        IDhApiWorldProxy worldProxy = DhApi.Delayed.worldProxy;
        IDhApiTerrainDataRepo terrainRepo = DhApi.Delayed.terrainRepo;
        if (worldProxy == null || terrainRepo == null || !worldProxy.worldLoaded()) {
            return false;
        }

        IDhApiLevelWrapper levelWrapper = worldProxy.getSinglePlayerLevel();
        if (levelWrapper == null && mc.level != null) {
            String dimName = mc.level.dimension().location().toString();
            for (Object obj : worldProxy.getAllLoadedLevelsWithDimensionNameLike(dimName)) {
                levelWrapper = (IDhApiLevelWrapper) obj;
                break;
            }
        }
        if (levelWrapper == null) {
            return false;
        }

        if (sharedCache == null) {
            sharedCache = terrainRepo.createSoftCache();
        }
        if (!pending.compareAndSet(false, true)) {
            return true;
        }

        final IDhApiLevelWrapper finalLevelWrapper = levelWrapper;
        final IDhApiTerrainDataCache cache = sharedCache;
        try {
            Thread.ofPlatform().daemon(true).name("pyd-dh-raycast").start(() -> {
                RaycastResult output = null;
                try {
                    DhApiResult result = terrainRepo.raycast(
                            finalLevelWrapper,
                            eyePos.x, eyePos.y, eyePos.z,
                            (float) lookVec.x, (float) lookVec.y, (float) lookVec.z,
                            RAYCAST_DISTANCE,
                            cache
                    );
                    if (result.success && result.payload instanceof DhApiRaycastResult raycastResult) {
                        int x = (int) raycastResult.pos.x;
                        int y = raycastResult.dataPoint.topYBlockPos;
                        int z = (int) raycastResult.pos.z;
                        double distance = eyePos.distanceTo(new Vec3(x + 0.5, y + 0.5, z + 0.5));
                        output = new RaycastResult("distant_horizons", x, y, z, distance, true, -1);
                    }
                } catch (Exception e) {
                    PointYourDestination.LOGGER.error("DH raycast exception: ", e);
                } finally {
                    final RaycastResult completed = output;
                    mc.execute(() -> {
                        pending.set(false);
                        onClientThread.accept(completed);
                    });
                }
            });
        } catch (Throwable t) {
            pending.set(false);
            PointYourDestination.LOGGER.error("Unable to start Distant Horizons raycast worker", t);
            return false;
        }
        return true;
    }
}
