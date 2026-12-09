package campaignsmoothing.agent;

public final class FastForwardHook {

    public static final String MAX_STEP_PROPERTY = "campaignsmoothing.fastForward.maxStepSeconds";

    static final float VANILLA_MAX_FRAME_SECONDS = 1f / 30f;

    private static final FastForwardStepPlanner PLANNER =
            new FastForwardStepPlanner(parseMaxStep(System.getProperty(MAX_STEP_PROPERTY)));

    private static float stepScale = 1f;

    private FastForwardHook() {
    }

    public static int stepsThisFrame(int vanillaSteps, float frameAmount) {
        int steps = PLANNER.stepsFor(vanillaSteps, frameAmount);
        stepScale = steps > 0 ? (float) vanillaSteps / steps : 1f;
        return steps;
    }

    public static float scaleStepAmount(float stepAmount) {
        return stepAmount * stepScale;
    }

    static float parseMaxStep(String maxStepText) {
        if (maxStepText == null) {
            return 0f;
        }
        try {
            float maxStep = Float.parseFloat(maxStepText);
            return maxStep > 0f ? Math.min(maxStep, VANILLA_MAX_FRAME_SECONDS) : 0f;
        } catch (NumberFormatException e) {
            return 0f;
        }
    }
}
