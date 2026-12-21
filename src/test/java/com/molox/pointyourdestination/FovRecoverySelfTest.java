package com.molox.pointyourdestination;

import java.util.ArrayList;
import java.util.List;

/**
 * Dependency-free synthetic checks for the spyglass closing FOV recovery.
 * Run with: java -ea -cp <classes> com.molox.pointyourdestination.FovRecoverySelfTest
 */
public final class FovRecoverySelfTest {
    private static final double CONFIGURED_FOV = 70.0D;
    private static final double FRAME_SECONDS = 1.0D / 60.0D;
    private static final int FRAMES_PER_TICK = 3;
    private static final int MAX_RECOVERY_FRAMES = 120;

    private FovRecoverySelfTest() {
    }

    public static void main(String[] args) {
        testRestingFovTracksPlayerModifier();
        testWaterScaleFollowsEffectScale();
        testClosingRecoveryAcrossModifiersAndZoomLevels();
        testModifierChangesDuringRecoveryStaySmooth();
        System.out.println("FovRecoverySelfTest: PASS");
    }

    private static void testRestingFovTracksPlayerModifier() {
        // FOV modifiers are floats in vanilla, so allow their 1e-7 rounding.
        assertClose("default modifier", 70.0D, FovRecovery.restingFov(CONFIGURED_FOV, 1.0F), 1e-4);
        assertClose("sprint / creative flight", 77.0D, FovRecovery.restingFov(CONFIGURED_FOV, 1.1F), 1e-4);
        assertClose("Swiftness II", 91.0D, FovRecovery.restingFov(CONFIGURED_FOV, 1.3F), 1e-4);
        assertClose("upper clamp", 105.0D, FovRecovery.restingFov(CONFIGURED_FOV, 1.8F), 1e-4);
        assertClose("lower clamp", 7.0D, FovRecovery.restingFov(CONFIGURED_FOV, 0.01F), 1e-4);

        assertClose("tick smoothing", 0.7F, FovRecovery.stepFovModifier(0.1F, 1.3F), 1e-6);
        assertClose("tick smoothing continues", 1.0F, FovRecovery.stepFovModifier(0.7F, 1.3F), 1e-6);
        assertClose("tick smoothing high clamp", 1.5F, FovRecovery.stepFovModifier(1.45F, 1.8F), 1e-6);
        assertClose("tick smoothing low clamp", 0.1F, FovRecovery.stepFovModifier(0.12F, 0.0F), 1e-6);
    }

    private static void testWaterScaleFollowsEffectScale() {
        assertClose("water scale, full effects", 0.85714287D, FovRecovery.waterFovScale(1.0D), 1e-9);
        assertClose("water scale, effects off", 1.0D, FovRecovery.waterFovScale(0.0D), 1e-9);
        assertClose("water scale, half effects", (1.0D + 0.85714287D) / 2.0D,
                FovRecovery.waterFovScale(0.5D), 1e-9);
    }

    private static void testClosingRecoveryAcrossModifiersAndZoomLevels() {
        float[] modifiers = {0.5F, 1.0F, 1.1F, 1.3F, 1.5F, 1.8F};
        double[] zoomLevels = {1.0D, 2.0D, 10.0D, 40.0D};
        for (float modifier : modifiers) {
            for (double zoomLevel : zoomLevels) {
                verifyClosing("modifier=" + modifier + " zoom=" + zoomLevel,
                        modifier, modifier, zoomLevel);
            }
        }
    }

    private static void testModifierChangesDuringRecoveryStaySmooth() {
        // Swiftness expires while scoping (cached modifier starts at 1.3 and
        // now targets 1.0), and the reverse: Swiftness starts right as the
        // spyglass is released.
        verifyClosing("Swiftness expires during recovery", 1.3F, 1.0F, 10.0D);
        verifyClosing("Swiftness applied during recovery", 1.0F, 1.3F, 10.0D);
        verifyClosing("sprint ends during recovery", 1.1F, 1.0F, 10.0D);
    }

    /**
     * Simulates the real frame order: one {@code GameRenderer.tickFov()} every
     * three 60 fps frames, its partial-tick interpolation as the unzoomed FOV,
     * and the mod's closing animation with half-a-tick steps.
     */
    private static void verifyClosing(String name, float modifierBeforeRelease, float modifierAfterRelease,
                                      double zoomLevel) {
        double gameFovState = 0.1D;      // tickFov's smoothed modifier while scoping
        double gameOldFovState = 0.1D;
        float modelModifier = modifierBeforeRelease;
        double excess = 1.0D / zoomLevel - 1.0D;

        List<Double> outputs = new ArrayList<>();
        outputs.add(FovRecovery.restingFov(CONFIGURED_FOV, modelModifier) / zoomLevel);
        boolean finished = false;
        for (int frame = 0; frame < MAX_RECOVERY_FRAMES; frame++) {
            if (frame % FRAMES_PER_TICK == 0) {
                gameOldFovState = gameFovState;
                gameFovState = FovRecovery.stepFovModifier((float) gameFovState, modifierAfterRelease);
                modelModifier = FovRecovery.stepFovModifier(modelModifier, modifierAfterRelease);
            }
            double partialTick = (frame % FRAMES_PER_TICK) / (double) FRAMES_PER_TICK;
            double underlyingFov = CONFIGURED_FOV
                    * (gameOldFovState + (gameFovState - gameOldFovState) * partialTick);
            double restingFov = FovRecovery.restingFov(CONFIGURED_FOV, modelModifier);

            excess = FovRecovery.advanceClosingExcess(excess, FRAME_SECONDS);
            double closingFov = FovRecovery.closingFov(restingFov, excess);
            boolean animationFinished = FovRecovery.isClosingFinished(restingFov, closingFov);
            boolean underlyingSettled = FovRecovery.isUnderlyingSettled(underlyingFov, restingFov);
            double output = animationFinished && underlyingSettled ? underlyingFov : closingFov;

            outputs.add(output);
            if (animationFinished && underlyingSettled) {
                finished = true;
                break;
            }
        }

        assertTrue(name + ": recovery never handed back FOV", finished);
        double settledRestingFov = FovRecovery.restingFov(CONFIGURED_FOV, modifierAfterRelease);
        double finalFov = outputs.get(outputs.size() - 1);
        assertClose(name + ": final FOV", settledRestingFov, finalFov,
                FovRecovery.CLOSING_FINISHED_DELTA_DEGREES + 0.02D);

        // The old code reset its target to the configured FOV (70°) and then
        // snapped to Swiftness' real FOV (91°), a ~21° jump at the very end.
        // The fixed recovery must approach the final FOV monotonically slowly.
        int tailStart = Math.max(1, outputs.size() - 10);
        for (int i = tailStart; i < outputs.size(); i++) {
            double delta = Math.abs(outputs.get(i) - outputs.get(i - 1));
            assertTrue(name + ": late recovery step too large: " + delta,
                    delta <= Math.max(0.25D, settledRestingFov * 0.002D));
        }
    }

    private static void assertTrue(String message, boolean condition) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void assertClose(String message, double expected, double actual, double tolerance) {
        if (Math.abs(expected - actual) > tolerance) {
            throw new AssertionError(message + ": expected=" + expected + " actual=" + actual);
        }
    }
}
