package campaignsmoothing.agent;

final class FastForwardStepPlanner {

    static final float STEADY_STRETCH = 0.1f;
    static final float FRAME_STRETCH = 0.5f;
    static final float SWITCH_MARGIN = 0.02f;
    static final float HOLD_SECONDS = 1f;

    private static final float SHORTEST_PREDICTED_FRAME_SECONDS = 1e-4f;
    private static final float TIE_TOLERANCE = 1e-4f;
    private static final int NO_PLAN = -1;

    private final float maxStepSeconds;
    private final float maxSpeedLoss;
    private final FrameCostTracker costs = new FrameCostTracker();
    private int planVanillaSteps = NO_PLAN;
    private int plannedSteps;
    private boolean planCoversWantedTime;
    private float unpreferredSeconds;
    private float owedGameSeconds;
    private float stepScale = 1f;

    FastForwardStepPlanner(float maxStepSeconds, float maxSpeedLoss) {
        this.maxStepSeconds = maxStepSeconds;
        this.maxSpeedLoss = maxSpeedLoss;
    }

    int stepsFor(int vanillaSteps, float frameAmount, long nowNanos, boolean paused) {
        float lastFrameSeconds = costs.frameStarting(nowNanos, !paused);
        int steps = chooseSteps(vanillaSteps, frameAmount, lastFrameSeconds);
        stepScale = scaleFor(vanillaSteps, steps, frameAmount, paused);
        return steps;
    }

    void forgetOwedTime() {
        owedGameSeconds = 0f;
    }

    float stepStarting(float stepAmount, long nowNanos) {
        costs.stepStarting(nowNanos);
        return stepAmount * stepScale;
    }

    void stepFinished(long nowNanos) {
        costs.stepFinished(nowNanos);
    }

    private int chooseSteps(int vanillaSteps, float frameAmount, float lastFrameSeconds) {
        if (maxStepSeconds <= 0f || vanillaSteps <= 1 || !costs.isKnown()) {
            planVanillaSteps = NO_PLAN;
            planCoversWantedTime = true;
            return vanillaSteps;
        }
        if (frameAmount <= 0f) {
            return vanillaSteps;
        }
        int preferred = preferredSteps(vanillaSteps);
        if (vanillaSteps != planVanillaSteps) {
            planVanillaSteps = vanillaSteps;
            adoptPlan(preferred);
        } else if (preferred == plannedSteps) {
            unpreferredSeconds = 0f;
        } else {
            unpreferredSeconds += lastFrameSeconds;
            if (unpreferredSeconds >= HOLD_SECONDS) {
                adoptPlan(preferred);
            }
        }
        planCoversWantedTime = coversWantedTime(vanillaSteps, plannedSteps);
        return plannedSteps;
    }

    private void adoptPlan(int steps) {
        plannedSteps = steps;
        unpreferredSeconds = 0f;
    }

    private int preferredSteps(int vanillaSteps) {
        float bestSpeed = 0f;
        for (int steps = 1; steps <= vanillaSteps; steps++) {
            bestSpeed = Math.max(bestSpeed, speedWith(vanillaSteps, steps));
        }
        float strictFloor = bestSpeed * (1f - Math.max(0f, maxSpeedLoss - SWITCH_MARGIN)) * (1f - TIE_TOLERANCE);
        int fewest = vanillaSteps;
        for (int steps = 1; steps <= vanillaSteps; steps++) {
            if (speedWith(vanillaSteps, steps) >= strictFloor) {
                fewest = steps;
                break;
            }
        }
        boolean keepPlan = planVanillaSteps == vanillaSteps && plannedSteps < fewest
                && speedWith(vanillaSteps, plannedSteps) >= bestSpeed * (1f - maxSpeedLoss) * (1f - TIE_TOLERANCE);
        return keepPlan ? plannedSteps : fewest;
    }

    private float speedWith(int vanillaSteps, int steps) {
        float frameSeconds = predictedFrameSeconds(steps);
        return Math.min(wantedGameSeconds(vanillaSteps, frameSeconds), steps * steadyLongestStep()) / frameSeconds;
    }

    private boolean coversWantedTime(int vanillaSteps, int steps) {
        float frameSeconds = predictedFrameSeconds(steps);
        return steps * steadyLongestStep() >= wantedGameSeconds(vanillaSteps, frameSeconds) * (1f - TIE_TOLERANCE);
    }

    private float predictedFrameSeconds(int steps) {
        return Math.max(SHORTEST_PREDICTED_FRAME_SECONDS, costs.predictedFrameSeconds(steps));
    }

    private static float wantedGameSeconds(int vanillaSteps, float frameSeconds) {
        return vanillaSteps * Math.min(frameSeconds, FastForwardHook.VANILLA_MAX_FRAME_SECONDS);
    }

    private float steadyLongestStep() {
        return Math.min(maxStepSeconds * (1f + STEADY_STRETCH), FastForwardHook.VANILLA_MAX_FRAME_SECONDS);
    }

    private float frameLongestStep() {
        return Math.min(maxStepSeconds * (1f + FRAME_STRETCH), FastForwardHook.VANILLA_MAX_FRAME_SECONDS);
    }

    private float scaleFor(int vanillaSteps, int steps, float frameAmount, boolean paused) {
        if (steps <= 0 || frameAmount <= 0f) {
            return steps <= 0 || steps == vanillaSteps ? 1f : (float) vanillaSteps / steps;
        }
        float owedThisFrame = paused ? 0f : owedGameSeconds;
        if (steps == vanillaSteps && owedThisFrame <= 0f) {
            return 1f;
        }
        float wantedSeconds = vanillaSteps * frameAmount + owedThisFrame;
        float longestStep = Math.max(frameAmount, planCoversWantedTime ? frameLongestStep() : steadyLongestStep());
        float deliveredSeconds = Math.min(wantedSeconds, steps * longestStep);
        if (!paused) {
            float mostOwedSeconds = Math.max(vanillaSteps * FastForwardHook.VANILLA_MAX_FRAME_SECONDS, owedThisFrame);
            owedGameSeconds = Math.min(wantedSeconds - deliveredSeconds, mostOwedSeconds);
        }
        return deliveredSeconds / (steps * frameAmount);
    }
}
