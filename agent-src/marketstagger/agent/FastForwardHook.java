package marketstagger.agent;

public final class FastForwardHook {

    public static final String MAX_STEP_PROPERTY = "marketstagger.fastForward.maxStepSeconds";

    static final float VANILLA_MAX_FRAME_SECONDS = 1f / 30f;

    private static final float STEP_ROUNDING_ALLOWANCE = 0.1f;
    private static final float MAX_STEP_SECONDS = parseMaxStep(System.getProperty(MAX_STEP_PROPERTY));

    private static float stepScale = 1f;

    private FastForwardHook() {
    }

    public static int stepsThisFrame(int vanillaSteps, float frameAmount) {
        int steps = stepsFor(vanillaSteps, frameAmount, MAX_STEP_SECONDS);
        stepScale = steps > 0 ? (float) vanillaSteps / steps : 1f;
        return steps;
    }

    public static float scaleStepAmount(float stepAmount) {
        return stepAmount * stepScale;
    }

    static int stepsFor(int vanillaSteps, float frameAmount, float maxStepSeconds) {
        if (vanillaSteps <= 1 || maxStepSeconds <= 0f || frameAmount <= 0f) {
            return vanillaSteps;
        }
        int steps = (int) Math.ceil(vanillaSteps * frameAmount / maxStepSeconds - STEP_ROUNDING_ALLOWANCE);
        return Math.max(1, Math.min(vanillaSteps, steps));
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
