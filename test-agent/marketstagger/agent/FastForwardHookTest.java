package marketstagger.agent;

public final class FastForwardHookTest {

    private static final float SIXTY_FPS = 1f / 60f;
    private static final float MAX_STEP = 0.0333f;

    private static int failures;

    public static void main(String[] args) {
        stepCountsAtCommonSpeeds();
        gameTimePerFrameIsUnchanged();
        stepsStayWithinTenPercentOfVanillasLongestStep();
        offWhenNoMaxStepOrNoFastForward();
        maxStepSettingIsParsedSafely();
        if (failures > 0) {
            System.out.println(failures + " check(s) failed");
            System.exit(1);
        }
        System.out.println("All fast-forward hook checks passed");
    }

    private static void stepCountsAtCommonSpeeds() {
        check(FastForwardHook.stepsFor(2, SIXTY_FPS, MAX_STEP) == 1, "2x at 60 FPS runs 1 step");
        check(FastForwardHook.stepsFor(4, SIXTY_FPS, MAX_STEP) == 2, "4x at 60 FPS runs 2 steps");
        check(FastForwardHook.stepsFor(4, 0.017f, MAX_STEP) == 2, "4x with a slightly slow frame still runs 2 steps");
        check(FastForwardHook.stepsFor(8, SIXTY_FPS, MAX_STEP) == 4, "8x at 60 FPS runs 4 steps");
        check(FastForwardHook.stepsFor(4, 1f / 30f, MAX_STEP) == 4, "4x at 30 FPS keeps all 4 steps");
        check(FastForwardHook.stepsFor(4, 0.1f, MAX_STEP) == 4, "never more steps than vanilla");
        check(FastForwardHook.stepsFor(100, SIXTY_FPS, MAX_STEP) == 50, "dev-mode 100x runs 50 steps");
    }

    private static void gameTimePerFrameIsUnchanged() {
        int[] speeds = {2, 3, 4, 5, 8, 10};
        float[] frameAmounts = {SIXTY_FPS, 0.02f, 1f / 30f, 0.05f};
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

    private static void stepsStayWithinTenPercentOfVanillasLongestStep() {
        float longestAllowed = FastForwardHook.VANILLA_MAX_FRAME_SECONDS * 1.1f + 1e-6f;
        for (int vanillaSteps = 2; vanillaSteps <= 12; vanillaSteps++) {
            for (float frameAmount = 0.004f; frameAmount <= FastForwardHook.VANILLA_MAX_FRAME_SECONDS; frameAmount += 0.0005f) {
                int steps = FastForwardHook.stepsFor(vanillaSteps, frameAmount, MAX_STEP);
                float stepLength = vanillaSteps * frameAmount / steps;
                check(stepLength <= longestAllowed || steps == vanillaSteps,
                        vanillaSteps + "x at " + frameAmount + " s makes " + stepLength + " s steps");
            }
        }
    }

    private static void offWhenNoMaxStepOrNoFastForward() {
        check(FastForwardHook.stepsFor(4, SIXTY_FPS, 0f) == 4, "max step 0 keeps vanilla steps");
        check(FastForwardHook.stepsFor(1, SIXTY_FPS, MAX_STEP) == 1, "normal speed runs 1 step");
        check(FastForwardHook.stepsFor(0, SIXTY_FPS, MAX_STEP) == 0, "a speed that vanilla rounds to 0 stays 0");
        check(FastForwardHook.stepsFor(4, 0f, MAX_STEP) == 4, "a zero-length frame keeps vanilla steps");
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

    private static void check(boolean condition, String description) {
        if (!condition) {
            failures++;
            System.out.println("FAIL: " + description);
        }
    }
}
