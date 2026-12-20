package com.molox.pointyourdestination;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

public class ScrollZoomHandler {
    private static final double AUTO_ZOOM_BLOCK_SCREEN_FRACTION = 0.15;

    private static int zoomLevel = 10;
    private static double smoothZoomLevel = 1.0;
    private static long lastRenderTime = -1;
    private static boolean wasUsingSpyglass = false;

    private static boolean autoZoomActive = false;
    private static boolean wasAutoZoomKeyDown = false;
    private static boolean scrollLocked = false;
    private static double autoZoomStartSmooth = 1.0;
    private static double autoZoomTarget = 10.0;
    private static long autoZoomStartTime = -1;
    private static final long AUTO_ZOOM_ANIM_MS = 300;

    private static boolean isClosingAnimation = false;
    private static double closingFovExcess = 0.0;
    private static long closingLastUpdateTime = -1;
    private static final double CLOSING_HALF_LIFE_SECONDS = 0.05;
    private static final double CLOSING_MAX_STEP_SECONDS = 0.05;
    private static final double CLOSING_FINISHED_DELTA_DEGREES = 0.05;
    private static final double CLOSING_UNDERLYING_SETTLED_FRACTION = 0.9995;
    private static final long JUST_ZOOM_SETTLE_MS = 750;
    private static boolean justZoomOwnsFov = false;
    private static long justZoomSettleStart = -1;

    @SubscribeEvent
    public void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        JustZoomCompat.updateSuppression(mc, isSpyglassZoomActive(mc.player));
    }

    @SubscribeEvent
    public void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        if (!Config.SCROLL_ZOOM_ENABLED.get()) return;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        boolean spyglassZoomActive = isSpyglassZoomActive(player);
        // Re-check here as well as on the client tick. This closes the tiny
        // window where a Just Zoom key-down and a scroll arrive before the next tick.
        JustZoomCompat.updateSuppression(mc, spyglassZoomActive);
        // Outside spyglass zoom, let Just Zoom handle the scroll it owns.
        if (JustZoomCompat.isZooming()) return;
        if (!spyglassZoomActive) return;

        if (scrollLocked) {
            event.setCanceled(true);
            return;
        }

        int min = (int) Math.round(Config.SCROLL_ZOOM_MIN.get());
        int max = (int) Math.round(Config.SCROLL_ZOOM_MAX.get());
        int step = (int) Math.max(1, Math.round(zoomLevel * 0.15));

        zoomLevel = Mth.clamp(zoomLevel + (int) Math.signum(event.getScrollDeltaY()) * step, min, max);
        autoZoomActive = false;

        event.setCanceled(true);
    }

    private static boolean isSpyglassZoomActive(LocalPlayer player) {
        return Config.SCROLL_ZOOM_ENABLED.get()
                && player != null
                && player.isUsingItem()
                && player.getUseItem().is(Items.SPYGLASS);
    }

    @SubscribeEvent
    public void onComputeFov(ViewportEvent.ComputeFov event) {
        if (!Config.SCROLL_ZOOM_ENABLED.get()) {
            smoothZoomLevel = 1.0;
            wasUsingSpyglass = false;
            isClosingAnimation = false;
            autoZoomActive = false;
            scrollLocked = false;
            lastRenderTime = -1;
            justZoomOwnsFov = false;
            justZoomSettleStart = -1;
            return;
        }

        long now = System.currentTimeMillis();
        if (JustZoomCompat.isZooming()) {
            // This covers Just Zoom usage outside the spyglass. During spyglass
            // zoom its key state is suppressed, so this mod owns FOV instead.
            // Forget any previous spyglass state so releasing Just Zoom later
            // cannot revive a stale closing animation and make the FOV jump.
            justZoomOwnsFov = true;
            justZoomSettleStart = -1;
            wasUsingSpyglass = false;
            isClosingAnimation = false;
            autoZoomActive = false;
            scrollLocked = false;
            wasAutoZoomKeyDown = ModKeybinds.AUTO_ZOOM.isDown();
            lastRenderTime = now;
            return;
        }
        if (!event.usedConfiguredFov()) return;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;

        boolean usingSpyglass = player.isUsingItem() && player.getUseItem().is(Items.SPYGLASS);
        double baseFov = mc.options.fov().get().intValue();

        if (justZoomOwnsFov) {
            if (usingSpyglass) {
                // Just Zoom was released while the spyglass is still in use:
                // this mod takes back control and ramps in from its own target.
                justZoomOwnsFov = false;
                justZoomSettleStart = -1;
                smoothZoomLevel = 1.0;
                lastRenderTime = now;
            } else {
                // Just Zoom performs its own smooth FOV return after its key is
                // released. Leave its value untouched until it has settled back
                // near the configured FOV, rather than snapping to our baseline.
                if (justZoomSettleStart < 0) {
                    justZoomSettleStart = now;
                }
                boolean settled = event.getFOV() >= baseFov * 0.99;
                boolean timedOut = now - justZoomSettleStart >= JUST_ZOOM_SETTLE_MS;
                if (!settled && !timedOut) {
                    lastRenderTime = now;
                    return;
                }
                justZoomOwnsFov = false;
                justZoomSettleStart = -1;
            }
        }

        if (!usingSpyglass) {
            if (wasUsingSpyglass) {
                isClosingAnimation = true;
                // Start from the actual smoothed zoom. The old cap at 10x
                // made higher zoom levels jump immediately to 10x on release.
                double startSmooth = Math.max(1.0, smoothZoomLevel);
                // Follow vanilla/Just Zoom's release feel: each tick closes half
                // of the remaining FOV difference, fast first then gradually.
                closingFovExcess = 1.0 / startSmooth - 1.0;
                closingLastUpdateTime = now;
            }
            wasUsingSpyglass = false;
            wasAutoZoomKeyDown = false;
            scrollLocked = false;
            autoZoomActive = false;
            lastRenderTime = -1;

            if (isClosingAnimation) {
                // Value before this mod changes it. Vanilla's tickFov also
                // recovers from the spyglass modifier (0.1) on its own ticks.
                // Do not hand FOV back while that underlying value is still low,
                // otherwise it briefly zooms back in after our animation ends.
                double underlyingFov = event.getFOV();
                // Half-life of 50 ms matches one vanilla tick: measure the
                // remaining difference from normal FOV and halve it per tick.
                // Cap one rendered frame to one tick so a hitch cannot turn
                // the final part into a sudden jump.
                double elapsedSeconds = Math.max(0.0, (now - closingLastUpdateTime) / 1000.0);
                closingLastUpdateTime = now;
                double decaySeconds = Math.min(CLOSING_MAX_STEP_SECONDS, elapsedSeconds);
                closingFovExcess *= Math.pow(0.5, decaySeconds / CLOSING_HALF_LIFE_SECONDS);
                double closingFov = baseFov * (1.0 + closingFovExcess);
                smoothZoomLevel = 1.0 / (1.0 + closingFovExcess);
                boolean animationFinished = Math.abs(baseFov - closingFov)
                        <= CLOSING_FINISHED_DELTA_DEGREES;
                boolean underlyingSettled = underlyingFov
                        >= baseFov * CLOSING_UNDERLYING_SETTLED_FRACTION;
                if (animationFinished && underlyingSettled) {
                    isClosingAnimation = false;
                    closingFovExcess = 0.0;
                    smoothZoomLevel = 1.0;
                    event.setFOV(baseFov);
                } else {
                    event.setFOV(closingFov);
                }
            }
            // Outside our own spyglass use and its closing transition, leave
            // FOV alone. Other mods may legitimately lower it for right-click
            // aiming, weapon scopes or their own zoom keys.
            return;
        }

        isClosingAnimation = false;

        boolean isAutoZoomKeyDown = ModKeybinds.AUTO_ZOOM.isDown();
        if (isAutoZoomKeyDown && !wasAutoZoomKeyDown) {
            triggerAutoZoom(mc, player);
        }
        wasAutoZoomKeyDown = isAutoZoomKeyDown;

        int min = (int) Math.round(Config.SCROLL_ZOOM_MIN.get());
        int max = (int) Math.round(Config.SCROLL_ZOOM_MAX.get());

        if (!wasUsingSpyglass) {
            smoothZoomLevel = 1.0;
            lastRenderTime = now;
            wasUsingSpyglass = true;
        }

        if (autoZoomActive) {
            long elapsed = now - autoZoomStartTime;
            if (elapsed >= AUTO_ZOOM_ANIM_MS) {
                smoothZoomLevel = autoZoomTarget;
                zoomLevel = (int) Math.round(autoZoomTarget);
                scrollLocked = false;
                autoZoomActive = false;
            } else {
                double t = (double) elapsed / AUTO_ZOOM_ANIM_MS;
                double ease = (1 - Math.cos(t * Math.PI)) / 2.0;
                double logStart = Math.log(autoZoomStartSmooth);
                double logTarget = Math.log(autoZoomTarget);
                smoothZoomLevel = Math.exp(logStart + (logTarget - logStart) * ease);
            }
        } else {
            zoomLevel = Mth.clamp(zoomLevel, min, max);
            double deltaSeconds = (now - lastRenderTime) / 1000.0;
            double logSmooth = Math.log(Math.max(smoothZoomLevel, 0.01));
            double logTarget = Math.log(zoomLevel);
            double factor = 1.0 - Math.pow(0.001, deltaSeconds);
            smoothZoomLevel = Math.exp(logSmooth + (logTarget - logSmooth) * factor);
        }

        lastRenderTime = now;

        event.setFOV(baseFov / smoothZoomLevel);
    }

    @SubscribeEvent
    public void onCalculatePlayerTurn(CalculatePlayerTurnEvent event) {
        if (!Config.SCROLL_ZOOM_ENABLED.get()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (!mc.player.isUsingItem() || !mc.player.getUseItem().is(Items.SPYGLASS)) return;
        if (JustZoomCompat.isZooming()) return;
        if (smoothZoomLevel <= 0) return;

        double s = event.getMouseSensitivity();
        double d2 = s * 0.6 + 0.2;
        double d3 = d2 * d2 * d2;
        double targetD3 = d3 * (6.0 / smoothZoomLevel);
        double targetD2 = Math.cbrt(targetD3);
        double targetSensitivity = (targetD2 - 0.2) / 0.6;
        event.setMouseSensitivity(targetSensitivity);
    }

    private static void triggerAutoZoom(Minecraft mc, LocalPlayer player) {
        Vec3 eyePos = player.getEyePosition();
        Vec3 lookVec = player.getLookAngle();
        Vec3 farPos = eyePos.add(lookVec.scale(1024.0));
        ClipContext ctx = new ClipContext(eyePos, farPos,
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player);
        BlockHitResult hit = mc.level.clip(ctx);

        double targetZoom;
        if (hit.getType() != HitResult.Type.MISS) {
            double distance = eyePos.distanceTo(Vec3.atCenterOf(hit.getBlockPos()));
            double baseFov = mc.options.fov().get().intValue();
            double angularSizeDeg = Math.toDegrees(2.0 * Math.atan(0.5 / distance));
            double targetFov = angularSizeDeg / AUTO_ZOOM_BLOCK_SCREEN_FRACTION;
            targetZoom = baseFov / targetFov;
        } else {
            targetZoom = 10.0;
        }

        int min = (int) Math.round(Config.SCROLL_ZOOM_MIN.get());
        int max = (int) Math.round(Config.SCROLL_ZOOM_MAX.get());
        targetZoom = Mth.clamp(targetZoom, min, max);

        autoZoomStartSmooth = smoothZoomLevel;
        autoZoomTarget = targetZoom;
        autoZoomStartTime = System.currentTimeMillis();
        autoZoomActive = true;
        scrollLocked = true;
    }
}
