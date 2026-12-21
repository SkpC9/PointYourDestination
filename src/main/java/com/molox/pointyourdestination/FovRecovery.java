package com.molox.pointyourdestination;

/**
 * Pure FOV recovery arithmetic shared by {@link ScrollZoomHandler} and the
 * dependency-free self-test.
 *
 * <p>Vanilla does not use the configured FOV directly: the camera's effective
 * FOV is the configured value multiplied by the player's smoothed FOV
 * modifier (sprinting, Swiftness, creative flight, bows, other mods' changes
 * to {@code ComputeFovModifierEvent}) and by the fluid/death factors. The
 * spyglass zoom must recover to that effective FOV, not to the configured
 * value, otherwise the last animation frame snaps to the player's real FOV.</p>
 */
final class FovRecovery {
    /** Same clamp as {@code GameRenderer.tickFov()}. */
    static final float MIN_FOV_MODIFIER = 0.1F;
    static final float MAX_FOV_MODIFIER = 1.5F;
    /** {@code GameRenderer.getFov()} water/lava factor at fovEffectScale = 1. */
    static final double WATER_FOV_MULTIPLIER = 0.85714287D;
    static final double CLOSING_HALF_LIFE_SECONDS = 0.05D;
    static final double CLOSING_MAX_STEP_SECONDS = 0.05D;
    static final double CLOSING_FINISHED_DELTA_DEGREES = 0.05D;
    static final double CLOSING_UNDERLYING_SETTLED_FRACTION = 0.9995D;

    private FovRecovery() {
    }

    /**
     * Mirrors {@code GameRenderer.tickFov()}: the smoothed modifier moves half
     * way to the tick's target and is clamped to [0.1, 1.5].
     */
    static float stepFovModifier(float current, float target) {
        float next = current + (target - current) * 0.5F;
        return Math.max(MIN_FOV_MODIFIER, Math.min(MAX_FOV_MODIFIER, next));
    }

    /** Configured FOV times the player's current effective FOV modifier. */
    static double restingFov(double configuredFov, float fovModifier) {
        double clamped = Math.max(MIN_FOV_MODIFIER, Math.min(MAX_FOV_MODIFIER, fovModifier));
        return configuredFov * clamped;
    }

    /** Vanilla's {@code Mth.lerp(fovEffectScale, 1.0, 0.85714287F)} water/lava scale. */
    static double waterFovScale(double fovEffectScale) {
        return 1.0D + (WATER_FOV_MULTIPLIER - 1.0D) * fovEffectScale;
    }

    /** Exponential decay of the remaining zoom excess, capped to one rendered step. */
    static double advanceClosingExcess(double excess, double elapsedSeconds) {
        double decaySeconds = Math.min(CLOSING_MAX_STEP_SECONDS, Math.max(0.0D, elapsedSeconds));
        return excess * Math.pow(0.5D, decaySeconds / CLOSING_HALF_LIFE_SECONDS);
    }

    /** FOV of the closing animation, relative to the dynamic resting FOV. */
    static double closingFov(double restingFov, double excess) {
        return restingFov * (1.0D + excess);
    }

    static boolean isClosingFinished(double restingFov, double closingFov) {
        return Math.abs(restingFov - closingFov) <= CLOSING_FINISHED_DELTA_DEGREES;
    }

    /**
     * The hand-back must wait until vanilla's own smoothed FOV has reached the
     * same dynamic resting FOV, otherwise it briefly zooms back in.
     */
    static boolean isUnderlyingSettled(double underlyingFov, double restingFov) {
        return underlyingFov >= restingFov * CLOSING_UNDERLYING_SETTLED_FRACTION;
    }
}
