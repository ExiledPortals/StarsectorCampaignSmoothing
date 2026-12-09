package campaignsmoothing.agent;

import java.util.Random;

public final class FastForwardHookTest {

    private static final float SIXTY_FPS = 1f / 60f;
    private static final float MAX_STEP = 0.0333f;
    private static final int SETTLE_FRAMES = 1500;

    private static int failures;

    public static void main(String[] args) {
        stepCountsAtCommonSpeeds();
        jitteryFramesKeepOneStepCount();
        sustainedSlowFramesAddAStepAndRecover();
        oneLongFrameGetsExtraStepsOnlyForItself();
        speedChangeReplansImmediately();
        gameTimePerFrameIsUnchanged();
        stepLengthsStayBounded();
        offWhenNoMaxStepOrNoFastForward();
        maxStepSettingIsParsedSafely();
        if (failures > 0) {
            System.out.println(failures + " check(s) failed");
            System.exit(1);
        }
        System.out.println("All fast-forward hook checks passed");
    }

    private static void stepCountsAtCommonSpeeds() {
        check(settledSteps(2, SIXTY_FPS) == 1, "2x at 60 FPS runs 1 step");
        check(settledSteps(4, SIXTY_FPS) == 2, "4x at 60 FPS runs 2 steps");
        check(settledSteps(4, 0.0175f) == 2, "4x at 57 FPS still runs 2 steps");
        check(settledSteps(8, SIXTY_FPS) == 4, "8x at 60 FPS runs 4 steps");
        check(settledSteps(4, 1f / 30f) == 4, "4x at 30 FPS keeps all 4 steps");
        check(settledSteps(100, SIXTY_FPS) == 46, "dev-mode 100x runs 46 steps");
    }

    private static void jitteryFramesKeepOneStepCount() {
        FastForwardStepPlanner planner = new FastForwardStepPlanner(MAX_STEP);
        Random random = new Random(1);
        for (int frame = 0; frame < SETTLE_FRAMES; frame++) {
            planner.stepsFor(1, 0.008f + random.nextFloat() * 0.018f);
        }
        int changes = 0;
        for (int frame = 0; frame < 6000; frame++) {
            float frameAmount = 0.008f + random.nextFloat() * 0.018f;
            int steps = planner.stepsFor(4, frameAmount);
            if (frameAmount <= 0.024f && steps != 2) {
                changes++;
            }
        }
        check(changes == 0, "4x with frames jittering between 8 and 26 ms runs 2 steps in every frame under 24 ms, missed "
                + changes + " times");
        int previous = -1;
        FastForwardStepPlanner alternating = new FastForwardStepPlanner(MAX_STEP);
        int alternatingChanges = 0;
        previous = -1;
        for (int frame = 0; frame < 6000; frame++) {
            int steps = alternating.stepsFor(4, frame % 2 == 0 ? 0.014f : 0.021f);
            if (frame > 0 && steps != previous) {
                alternatingChanges++;
            }
            previous = steps;
        }
        check(alternatingChanges == 0, "4x with frames alternating 14 and 21 ms never changes step count, changed "
                + alternatingChanges + " times");
    }

    private static void sustainedSlowFramesAddAStepAndRecover() {
        FastForwardStepPlanner planner = new FastForwardStepPlanner(MAX_STEP);
        int steps = runFrames(planner, 4, SIXTY_FPS, SETTLE_FRAMES);
        check(steps == 2, "starts at 2 steps at 60 FPS");
        steps = runFrames(planner, 4, 0.021f, SETTLE_FRAMES);
        check(steps == 3, "a long stretch of 21 ms frames moves to 3 steps, was " + steps);
        steps = runFrames(planner, 4, SIXTY_FPS, SETTLE_FRAMES);
        check(steps == 2, "back at 60 FPS it returns to 2 steps, was " + steps);
    }

    private static void oneLongFrameGetsExtraStepsOnlyForItself() {
        FastForwardStepPlanner planner = new FastForwardStepPlanner(MAX_STEP);
        runFrames(planner, 4, SIXTY_FPS, SETTLE_FRAMES);
        int spikeSteps = planner.stepsFor(4, 1f / 30f);
        int nextSteps = planner.stepsFor(4, SIXTY_FPS);
        check(spikeSteps == 3, "a single 33 ms frame runs 3 steps, was " + spikeSteps);
        check(nextSteps == 2, "the frame after it goes back to 2 steps, was " + nextSteps);
        int mildSpikeSteps = planner.stepsFor(4, 0.024f);
        check(mildSpikeSteps == 2, "a single 24 ms frame keeps 2 steps, was " + mildSpikeSteps);
    }

    private static void speedChangeReplansImmediately() {
        FastForwardStepPlanner planner = new FastForwardStepPlanner(MAX_STEP);
        runFrames(planner, 4, SIXTY_FPS, SETTLE_FRAMES);
        check(planner.stepsFor(8, SIXTY_FPS) == 4, "switching from 4x to 8x runs 4 steps on the first frame");
        check(planner.stepsFor(2, SIXTY_FPS) == 1, "switching to 2x runs 1 step on the first frame");
        check(planner.stepsFor(1, SIXTY_FPS) == 1, "normal speed runs 1 step");
        FastForwardStepPlanner warmedAtNormalSpeed = new FastForwardStepPlanner(MAX_STEP);
        runFrames(warmedAtNormalSpeed, 1, SIXTY_FPS, SETTLE_FRAMES);
        check(warmedAtNormalSpeed.stepsFor(4, 0.024f) == 2,
                "after a while at normal speed, a slow first fast-forward frame still plans 2 steps");
    }

    private static void gameTimePerFrameIsUnchanged() {
        int[] speeds = {2, 3, 4, 5, 8, 10};
        float[] frameAmounts = {SIXTY_FPS, 0.02f, 1f / 30f, 0.005f};
        for (int vanillaSteps : speeds) {
            for (float frameAmount : frameAmounts) {
                int steps = FastForwardHook.stepsThisFrame(vanillaSteps, frameAmount);
                float total = 0f;
                for (int step = 0; step < steps; step++) {
                    total += FastForwardHook.scaleStepAmount(frameAmount);
                }
                check(Math.abs(total - vanillaSteps * frameAmount) < 1e-5,
                        vanillaSteps + "x at " + frameAmount + " s keeps the same game time per frame, was " + total);
            }
        }
    }

    private static void stepLengthsStayBounded() {
        float steadyLongest = FastForwardHook.VANILLA_MAX_FRAME_SECONDS * (1f + FastForwardStepPlanner.RAISE_ALLOWANCE) + 1e-6f;
        float spikeLongest = FastForwardHook.VANILLA_MAX_FRAME_SECONDS * FastForwardStepPlanner.SPIKE_ALLOWANCE + 1e-6f;
        for (int vanillaSteps = 2; vanillaSteps <= 12; vanillaSteps++) {
            for (float frameAmount = 0.004f; frameAmount <= FastForwardHook.VANILLA_MAX_FRAME_SECONDS; frameAmount += 0.0005f) {
                FastForwardStepPlanner planner = new FastForwardStepPlanner(MAX_STEP);
                int steps = runFrames(planner, vanillaSteps, frameAmount, SETTLE_FRAMES);
                float stepLength = vanillaSteps * frameAmount / steps;
                check(stepLength <= steadyLongest || steps == vanillaSteps,
                        vanillaSteps + "x at a steady " + frameAmount + " s makes " + stepLength + " s steps");
                int spikeSteps = planner.stepsFor(vanillaSteps, FastForwardHook.VANILLA_MAX_FRAME_SECONDS);
                float spikeStepLength = vanillaSteps * FastForwardHook.VANILLA_MAX_FRAME_SECONDS / spikeSteps;
                check(spikeStepLength <= spikeLongest || spikeSteps == vanillaSteps,
                        vanillaSteps + "x with a 33 ms frame after " + frameAmount + " s frames makes " + spikeStepLength + " s steps");
            }
        }
    }

    private static void offWhenNoMaxStepOrNoFastForward() {
        check(new FastForwardStepPlanner(0f).stepsFor(4, SIXTY_FPS) == 4, "max step 0 keeps vanilla steps");
        FastForwardStepPlanner planner = new FastForwardStepPlanner(MAX_STEP);
        check(planner.stepsFor(1, SIXTY_FPS) == 1, "normal speed runs 1 step");
        check(planner.stepsFor(0, SIXTY_FPS) == 0, "a speed that vanilla rounds to 0 stays 0");
        check(planner.stepsFor(4, 0f) == 4, "a zero-length frame keeps vanilla steps");
        FastForwardHook.stepsThisFrame(1, SIXTY_FPS);
        check(FastForwardHook.scaleStepAmount(SIXTY_FPS) == SIXTY_FPS, "normal speed doesn't scale the step");
    }

    private static void maxStepSettingIsParsedSafely() {
        check(FastForwardHook.parseMaxStep("0.0333") == 0.0333f, "reads the max step");
        check(FastForwardHook.parseMaxStep(null) == 0f, "missing setting is off");
        check(FastForwardHook.parseMaxStep("-1") == 0f, "negative setting is off");
        check(FastForwardHook.parseMaxStep("abc") == 0f, "unreadable setting is off");
        check(FastForwardHook.parseMaxStep("NaN") == 0f, "NaN setting is off");
        check(FastForwardHook.parseMaxStep("0.5") == FastForwardHook.VANILLA_MAX_FRAME_SECONDS,
                "a setting above vanilla's longest step is capped to it");
        check(FastForwardHook.parseMaxStep("Infinity") == FastForwardHook.VANILLA_MAX_FRAME_SECONDS,
                "an infinite setting is capped too");
    }

    private static int settledSteps(int vanillaSteps, float frameAmount) {
        return runFrames(new FastForwardStepPlanner(MAX_STEP), vanillaSteps, frameAmount, SETTLE_FRAMES);
    }

    private static int runFrames(FastForwardStepPlanner planner, int vanillaSteps, float frameAmount, int frames) {
        int steps = 0;
        for (int frame = 0; frame < frames; frame++) {
            steps = planner.stepsFor(vanillaSteps, frameAmount);
        }
        return steps;
    }

    private static void check(boolean condition, String description) {
        if (!condition) {
            failures++;
            System.out.println("FAIL: " + description);
        }
    }
}
