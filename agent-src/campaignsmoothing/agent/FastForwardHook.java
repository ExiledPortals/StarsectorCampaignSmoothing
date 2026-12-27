package campaignsmoothing.agent;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorAPI;

public final class FastForwardHook {

    public static final String MAX_STEP_PROPERTY = "campaignsmoothing.fastForward.maxStepSeconds";
    public static final String MAX_SPEED_LOSS_PROPERTY = "campaignsmoothing.fastForward.maxSpeedLoss";

    static final float VANILLA_MAX_FRAME_SECONDS = 1f / 30f;
    static final float MOST_SPEED_LOSS = 0.5f;

    private static final FastForwardStepPlanner PLANNER = new FastForwardStepPlanner(
            parseMaxStep(System.getProperty(MAX_STEP_PROPERTY)),
            parseMaxSpeedLoss(System.getProperty(MAX_SPEED_LOSS_PROPERTY)));

    private FastForwardHook() {
    }

    public static int stepsThisFrame(int vanillaSteps, float frameAmount) {
        if (!FeatureSwitches.fastForward) {
            return vanillaSteps;
        }
        return PLANNER.stepsFor(vanillaSteps, frameAmount, System.nanoTime(), isPaused());
    }

    public static float scaleStepAmount(float stepAmount) {
        if (!FeatureSwitches.fastForward) {
            return stepAmount;
        }
        return PLANNER.stepStarting(stepAmount, System.nanoTime());
    }

    public static void stepFinished() {
        if (!FeatureSwitches.fastForward) {
            return;
        }
        PLANNER.stepFinished(System.nanoTime());
    }

    static void forgetOwedTime() {
        PLANNER.forgetOwedTime();
    }

    private static boolean isPaused() {
        SectorAPI sector = Global.getSector();
        return sector == null || sector.isPaused();
    }

    static float parseMaxStep(String maxStepText) {
        float maxStep = parseNonNegative(maxStepText);
        return maxStep > 0f ? Math.min(maxStep, VANILLA_MAX_FRAME_SECONDS) : 0f;
    }

    static float parseMaxSpeedLoss(String maxSpeedLossText) {
        return Math.min(parseNonNegative(maxSpeedLossText), MOST_SPEED_LOSS);
    }

    private static float parseNonNegative(String text) {
        if (text == null) {
            return 0f;
        }
        try {
            float value = Float.parseFloat(text);
            return value > 0f ? value : 0f;
        } catch (NumberFormatException e) {
            return 0f;
        }
    }
}
