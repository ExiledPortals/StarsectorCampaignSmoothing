package campaignsmoothing.agent;

final class FastForwardStepPlanner {

    static final float RAISE_ALLOWANCE = 0.1f;
    static final float LOWER_MARGIN = 0.04f;
    static final float SPIKE_ALLOWANCE = 1.5f;
    static final float SMOOTHING = 0.005f;

    private final float maxStepSeconds;
    private float smoothedFrameAmount;
    private int planVanillaSteps = -1;
    private int steadySteps;

    FastForwardStepPlanner(float maxStepSeconds) {
        this.maxStepSeconds = maxStepSeconds;
    }

    int stepsFor(int vanillaSteps, float frameAmount) {
        if (maxStepSeconds <= 0f || frameAmount <= 0f) {
            return vanillaSteps;
        }
        if (smoothedFrameAmount <= 0f) {
            smoothedFrameAmount = frameAmount;
        } else {
            smoothedFrameAmount += (frameAmount - smoothedFrameAmount) * SMOOTHING;
        }
        if (vanillaSteps <= 1) {
            planVanillaSteps = -1;
            return vanillaSteps;
        }
        float steadyIdealSteps = idealSteps(vanillaSteps, smoothedFrameAmount);
        if (vanillaSteps != planVanillaSteps) {
            planVanillaSteps = vanillaSteps;
            steadySteps = limit((int) Math.ceil(steadyIdealSteps / (1f + RAISE_ALLOWANCE)), vanillaSteps);
        }
        while (steadySteps < vanillaSteps && steadyIdealSteps > steadySteps * (1f + RAISE_ALLOWANCE)) {
            steadySteps++;
        }
        while (steadySteps > 1 && steadyIdealSteps < (steadySteps - 1) * (1f + RAISE_ALLOWANCE) * (1f - LOWER_MARGIN)) {
            steadySteps--;
        }
        int spikeSteps = (int) Math.ceil(idealSteps(vanillaSteps, frameAmount) / SPIKE_ALLOWANCE);
        return limit(Math.max(steadySteps, spikeSteps), vanillaSteps);
    }

    private float idealSteps(int vanillaSteps, float frameAmount) {
        return vanillaSteps * frameAmount / maxStepSeconds;
    }

    private static int limit(int steps, int vanillaSteps) {
        return Math.max(1, Math.min(vanillaSteps, steps));
    }
}
