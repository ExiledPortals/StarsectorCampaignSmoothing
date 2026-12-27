package campaignsmoothing.agent;

import static campaignsmoothing.agent.Checks.check;

import java.util.Random;

public final class FastForwardHookTest {

    private static final float MAX_STEP = 0.0333f;
    private static final float SPEED_LOSS = 0.05f;
    private static final float SETTLE_SECONDS = 10f;
    private static final float MEASURE_SECONDS = 30f;
    private static final float STEADY_LONGEST_STEP = Math.min(MAX_STEP * (1f + FastForwardStepPlanner.STEADY_STRETCH),
            FastForwardHook.VANILLA_MAX_FRAME_SECONDS);
    private static final float LONGEST_STEP = FastForwardHook.VANILLA_MAX_FRAME_SECONDS + 1e-6f;

    public static void main(String[] args) {
        measuresBeforePlanning();
        lightCampaignRunsFewerLongerSteps();
        heavyCampaignDropsTheStepThatOnlyAddsFrameTime();
        heavierCampaignKeepsVanillaStepsWhenLongerStepsWouldBeNeeded();
        givesUpNoMoreSpeedThanAllowed();
        noisyFramesKeepOneStepCount();
        loadChangesMoveTheStepCountAfterAHold();
        oneLongFrameKeepsTheStepCount();
        speedChangeReplansImmediately();
        oneStepPlanRecoversWhenStepsGetCheaper();
        devModeHundredTimesPlansFewerSteps();
        pausedFramesAreNotLearnedFrom();
        offWhenNoMaxStepOrNoFastForward();
        settingsAreParsedSafely();
        Checks.finish("fast-forward hook");
    }

    private static void measuresBeforePlanning() {
        SimulatedCampaign campaign = new SimulatedCampaign(SPEED_LOSS, 0.008f, 0.002f, 0f);
        check(campaign.frame(4) == 4, "the first fast-forward frame runs vanilla's 4 steps to measure them");
        check(campaign.frame(4) == 2, "with those measured, the second frame plans 2 steps");
    }

    private static void lightCampaignRunsFewerLongerSteps() {
        SimulatedCampaign campaign = new SimulatedCampaign(SPEED_LOSS, 0.012f, 0.0015f, 0f);
        check(campaign.settle(4) == 2, "4x with 12 ms overhead and 1.5 ms steps runs 2 steps");
        float fourTimes = campaign.measure(4).speed;
        check(fourTimes > 3.95f, "it keeps 4x, was " + fourTimes);
        check(campaign.settle(2) == 1, "2x runs 1 step");
        float twoTimes = campaign.measure(2).speed;
        check(twoTimes > 1.95f, "it keeps 2x, was " + twoTimes);
    }

    private static void heavyCampaignDropsTheStepThatOnlyAddsFrameTime() {
        SimulatedCampaign campaign = new SimulatedCampaign(SPEED_LOSS, 0.0036f, 0.007f, 0f);
        int steps = campaign.settle(4);
        check(steps == 3, "4x with 3.6 ms overhead and 7 ms steps runs 3 steps, was " + steps);
        Measurement planned = campaign.measure(4);
        Measurement vanilla = SimulatedCampaign.fixedSteps(4, 4, 0.0036f, 0.007f);
        check(planned.frameSeconds < vanilla.frameSeconds * 0.85f,
                "frames take " + planned.frameSeconds + " s instead of vanilla's " + vanilla.frameSeconds);
        check(planned.speed >= vanilla.speed - 1e-3f,
                "and it runs at least vanilla's " + vanilla.speed + "x, was " + planned.speed);
    }

    private static void heavierCampaignKeepsVanillaStepsWhenLongerStepsWouldBeNeeded() {
        SimulatedCampaign campaign = new SimulatedCampaign(SPEED_LOSS, 0.0064f, 0.007f, 0f);
        int steps = campaign.settle(4);
        check(steps == 4, "4x with 6.4 ms overhead and 7 ms steps keeps vanilla's 4 steps, as 3 would need steps"
                + " longer than vanilla's, was " + steps);
    }

    private static void givesUpNoMoreSpeedThanAllowed() {
        float[] overheads = {0.002f, 0.006f, 0.012f, 0.02f, 0.03f};
        float[] stepCosts = {0.0005f, 0.002f, 0.005f, 0.01f};
        int[] speeds = {2, 3, 4, 8};
        float[] speedLosses = {0f, SPEED_LOSS, 0.2f};
        for (float speedLoss : speedLosses) {
            for (float overhead : overheads) {
                for (float stepCost : stepCosts) {
                    for (int vanillaSteps : speeds) {
                        SimulatedCampaign campaign = new SimulatedCampaign(speedLoss, overhead, stepCost, 0f);
                        int steps = campaign.settle(vanillaSteps);
                        Measurement planned = campaign.measure(vanillaSteps);
                        float bestSpeed = 0f;
                        for (int fixed = 1; fixed <= vanillaSteps; fixed++) {
                            bestSpeed = Math.max(bestSpeed,
                                    SimulatedCampaign.fixedSteps(vanillaSteps, fixed, overhead, stepCost).speed);
                        }
                        String setup = vanillaSteps + "x with " + overhead + " s overhead and " + stepCost
                                + " s steps, giving up at most " + speedLoss;
                        check(planned.speed >= bestSpeed * (1f - speedLoss) - 1e-3f,
                                setup + " runs " + planned.speed + "x with " + steps + " steps, best is " + bestSpeed);
                        check(planned.longestStep <= LONGEST_STEP, setup + " makes " + planned.longestStep + " s steps");
                        check(planned.mostSecondsAheadOfVanilla <= 1e-4,
                                setup + " gets ahead of vanilla's game time by " + planned.mostSecondsAheadOfVanilla);
                    }
                }
            }
        }
    }

    private static void noisyFramesKeepOneStepCount() {
        SimulatedCampaign campaign = new SimulatedCampaign(SPEED_LOSS, 0.008f, 0.004f, 0.4f);
        int settled = campaign.settle(4);
        Measurement noisy = campaign.measure(4);
        check(settled == 2, "4x with 8 ms overhead and 4 ms steps, both jittering by 40%, runs 2 steps, was " + settled);
        check(noisy.stepCountChanges == 0, "and never changes step count, changed " + noisy.stepCountChanges + " times");
        check(noisy.longestStep <= LONGEST_STEP, "no step is longer than vanilla's, was " + noisy.longestStep);
        check(noisy.mostSecondsBehindVanilla <= 4 * FastForwardHook.VANILLA_MAX_FRAME_SECONDS,
                "slow frames fall at most one vanilla frame behind, fell " + noisy.mostSecondsBehindVanilla + " s");
        check(noisy.speed > 3.95f, "and it keeps 4x, was " + noisy.speed);
    }

    private static void loadChangesMoveTheStepCountAfterAHold() {
        SimulatedCampaign campaign = new SimulatedCampaign(SPEED_LOSS, 0.008f, 0.002f, 0f);
        check(campaign.settle(4) == 2, "starts at 2 steps");
        campaign.setCosts(0.0036f, 0.007f);
        check(campaign.runFor(4, 0.3f) == 2, "a third of a second into heavier frames it still runs 2 steps");
        check(campaign.settle(4) == 3, "later it moves to 3 steps");
        campaign.setCosts(0.008f, 0.002f);
        check(campaign.settle(4) == 2, "back on light frames it returns to 2 steps");
    }

    private static void oneLongFrameKeepsTheStepCount() {
        SimulatedCampaign campaign = new SimulatedCampaign(SPEED_LOSS, 0.008f, 0.002f, 0f);
        campaign.settle(4);
        double behindBeforeHitch = campaign.secondsBehindVanilla;
        campaign.addOneOffDelay(0.2f);
        campaign.frame(4);
        check(campaign.frame(4) == 2, "the frame after a 200 ms frame still runs 2 steps");
        check(campaign.longestStepLastFrame <= LONGEST_STEP,
                "its steps are no longer than vanilla's, were " + campaign.longestStepLastFrame);
        double behindAfterHitch = campaign.secondsBehindVanilla - behindBeforeHitch;
        check(behindAfterHitch > 0.01, "so it falls behind vanilla's game time, by " + behindAfterHitch + " s");
        campaign.runFor(4, 0.5f);
        double behindLater = campaign.secondsBehindVanilla - behindBeforeHitch;
        check(Math.abs(behindLater) <= 1e-4, "and catches up within half a second, still " + behindLater + " s behind");
        campaign.addOneOffDelay(0.2f);
        campaign.frame(4);
        campaign.frame(4);
        double behindBeforePause = campaign.secondsBehindVanilla;
        campaign.paused = true;
        campaign.runFor(4, 1f);
        campaign.paused = false;
        check(Math.abs(campaign.secondsBehindVanilla - behindBeforePause) <= 1e-5,
                "time owed from a slow frame is neither paid nor added to while paused");
        campaign.runFor(1, 1f);
        double behindAfterNormalSpeed = campaign.secondsBehindVanilla - behindBeforeHitch;
        check(Math.abs(behindAfterNormalSpeed) <= 1e-4,
                "and is paid at normal speed after fast-forward ends, still " + behindAfterNormalSpeed + " s behind");
        campaign.settle(4);
        Measurement afterShortHitch = campaign.measure(4);
        check(afterShortHitch.stepCountChanges == 0, "nor in the seconds after it, changed " + afterShortHitch.stepCountChanges);
        campaign.addOneOffDelay(2f);
        campaign.frame(4);
        Measurement afterLongHitch = campaign.measure(4);
        check(afterLongHitch.stepCountChanges == 0 && campaign.frame(4) == 2,
                "a 2 second hitch doesn't change the step count either, changed " + afterLongHitch.stepCountChanges);
    }

    private static void speedChangeReplansImmediately() {
        SimulatedCampaign campaign = new SimulatedCampaign(SPEED_LOSS, 0.008f, 0.002f, 0f);
        campaign.settle(4);
        int firstAtEight = campaign.frame(8);
        check(firstAtEight != 2, "switching from 4x to 8x replans on the first frame");
        check(campaign.settle(8) == firstAtEight, "to the step count it keeps at 8x");
        check(campaign.frame(1) == 1, "normal speed runs 1 step");
        check(campaign.frame(4) == 2, "back at 4x it plans 2 steps on the first frame");
    }

    private static void pausedFramesAreNotLearnedFrom() {
        SimulatedCampaign campaign = new SimulatedCampaign(SPEED_LOSS, 0.0036f, 0.007f, 0f);
        check(campaign.settle(4) == 3, "starts at 3 steps");
        campaign.paused = true;
        campaign.setCosts(0.004f, 0.0001f);
        campaign.runFor(4, 30f);
        campaign.paused = false;
        campaign.setCosts(0.0036f, 0.007f);
        Measurement resumed = campaign.measure(4);
        check(resumed.stepCountChanges == 0, "after 30 seconds paused with fast-forward on, it keeps 3 steps, changed "
                + resumed.stepCountChanges + " times");
    }

    private static void oneStepPlanRecoversWhenStepsGetCheaper() {
        SimulatedCampaign campaign = new SimulatedCampaign(SPEED_LOSS, 0.001f, 0.05f, 0f);
        check(campaign.settle(3) == 1, "3x with 50 ms steps runs 1 step");
        campaign.setCosts(0.010f, 0.006f);
        int steps = campaign.settle(3);
        float speed = campaign.measure(3).speed;
        check(steps >= 2 && speed > 2.85f, "once steps take 6 ms it runs " + steps + " steps at " + speed + "x");
    }

    private static void devModeHundredTimesPlansFewerSteps() {
        SimulatedCampaign campaign = new SimulatedCampaign(SPEED_LOSS, 0.010f, 0.009f, 0f);
        int steps = campaign.settle(100);
        Measurement planned = campaign.measure(100);
        float bestSpeed = 0f;
        for (int fixed = 1; fixed <= 100; fixed++) {
            bestSpeed = Math.max(bestSpeed, SimulatedCampaign.fixedSteps(100, fixed, 0.010f, 0.009f).speed);
        }
        Measurement vanilla = SimulatedCampaign.fixedSteps(100, 100, 0.010f, 0.009f);
        check(steps < 100 && planned.frameSeconds < vanilla.frameSeconds * 0.5f,
                "100x with 9 ms steps runs " + steps + " steps in " + planned.frameSeconds + " s frames");
        check(planned.speed >= bestSpeed * (1f - SPEED_LOSS) - 1e-3f,
                "at " + planned.speed + "x, best is " + bestSpeed);
    }

    private static void offWhenNoMaxStepOrNoFastForward() {
        FastForwardStepPlanner off = new FastForwardStepPlanner(0f, SPEED_LOSS);
        long nanos = 0L;
        boolean alwaysVanilla = true;
        for (int frame = 0; frame < 100; frame++) {
            nanos += 16_000_000L;
            alwaysVanilla &= off.stepsFor(4, 0.016f, nanos, false) == 4 && off.stepStarting(0.016f, nanos) == 0.016f;
        }
        check(alwaysVanilla, "max step 0 keeps vanilla steps at their vanilla length");
        SimulatedCampaign campaign = new SimulatedCampaign(SPEED_LOSS, 0.008f, 0.002f, 0f);
        campaign.settle(4);
        check(campaign.frame(1) == 1, "normal speed runs 1 step");
        check(campaign.frame(0) == 0, "a speed that vanilla rounds to 0 stays 0");
        campaign.frame(1);
        check(campaign.gameTimeOverVanillaLastFrame == 0f && campaign.longestStepLastFrame > 0f,
                "normal speed doesn't scale the step");
    }

    private static void settingsAreParsedSafely() {
        check(FastForwardHook.parseMaxStep("0.0333") == 0.0333f, "reads the max step");
        check(FastForwardHook.parseMaxStep(null) == 0f, "missing max step is off");
        check(FastForwardHook.parseMaxStep("-1") == 0f, "negative max step is off");
        check(FastForwardHook.parseMaxStep("abc") == 0f, "unreadable max step is off");
        check(FastForwardHook.parseMaxStep("NaN") == 0f, "NaN max step is off");
        check(FastForwardHook.parseMaxStep("0.5") == FastForwardHook.VANILLA_MAX_FRAME_SECONDS,
                "a max step above vanilla's longest step is capped to it");
        check(FastForwardHook.parseMaxStep("Infinity") == FastForwardHook.VANILLA_MAX_FRAME_SECONDS,
                "an infinite max step is capped too");
        check(FastForwardHook.parseMaxSpeedLoss("0.05") == 0.05f, "reads the max speed loss");
        check(FastForwardHook.parseMaxSpeedLoss(null) == 0f, "missing max speed loss gives up no speed");
        check(FastForwardHook.parseMaxSpeedLoss("-1") == 0f, "negative max speed loss gives up no speed");
        check(FastForwardHook.parseMaxSpeedLoss("abc") == 0f, "unreadable max speed loss gives up no speed");
        check(FastForwardHook.parseMaxSpeedLoss("NaN") == 0f, "NaN max speed loss gives up no speed");
        check(FastForwardHook.parseMaxSpeedLoss("0.9") == FastForwardHook.MOST_SPEED_LOSS,
                "a max speed loss above half is capped to half");
        check(FastForwardHook.parseMaxSpeedLoss("Infinity") == FastForwardHook.MOST_SPEED_LOSS,
                "an infinite max speed loss is capped too");
    }

    private static final class Measurement {
        float speed;
        float frameSeconds;
        float longestStep;
        double mostSecondsAheadOfVanilla;
        double mostSecondsBehindVanilla;
        int stepCountChanges;
    }

    private static final class SimulatedCampaign {
        private static final float NANOS_PER_SECOND = 1e9f;

        private final FastForwardStepPlanner planner;
        private final Random noise = new Random(7);
        private final float noiseShare;
        private float overheadSeconds;
        private float stepSeconds;
        private float oneOffDelaySeconds;
        boolean paused;
        private long nanos = 1_000_000_000L;
        private float lastFrameSeconds = 1f / 60f;
        private float gameSecondsLastFrame;
        float gameTimeOverVanillaLastFrame;
        float longestStepLastFrame;
        double secondsBehindVanilla;

        SimulatedCampaign(float speedLoss, float overheadSeconds, float stepSeconds, float noiseShare) {
            planner = new FastForwardStepPlanner(MAX_STEP, speedLoss);
            this.overheadSeconds = overheadSeconds;
            this.stepSeconds = stepSeconds;
            this.noiseShare = noiseShare;
        }

        static Measurement fixedSteps(int vanillaSteps, int steps, float overheadSeconds, float stepSeconds) {
            float frameSeconds = overheadSeconds + steps * stepSeconds;
            float frameAmount = Math.min(frameSeconds, FastForwardHook.VANILLA_MAX_FRAME_SECONDS);
            float stepLength = Math.min(vanillaSteps * frameAmount / steps, STEADY_LONGEST_STEP);
            Measurement measurement = new Measurement();
            measurement.frameSeconds = frameSeconds;
            measurement.speed = steps * stepLength / frameSeconds;
            return measurement;
        }

        void setCosts(float overheadSeconds, float stepSeconds) {
            this.overheadSeconds = overheadSeconds;
            this.stepSeconds = stepSeconds;
        }

        void addOneOffDelay(float seconds) {
            oneOffDelaySeconds = seconds;
        }

        int settle(int vanillaSteps) {
            return runFor(vanillaSteps, SETTLE_SECONDS);
        }

        int runFor(int vanillaSteps, float seconds) {
            long end = nanos + (long) (seconds * NANOS_PER_SECOND);
            int steps = frame(vanillaSteps);
            while (nanos < end) {
                steps = frame(vanillaSteps);
            }
            return steps;
        }

        Measurement measure(int vanillaSteps) {
            Measurement measurement = new Measurement();
            long start = nanos;
            long end = nanos + (long) (MEASURE_SECONDS * NANOS_PER_SECOND);
            double gameSeconds = 0;
            int frames = 0;
            int previousSteps = -1;
            double secondsBehindAtStart = secondsBehindVanilla;
            while (nanos < end) {
                int steps = frame(vanillaSteps);
                gameSeconds += gameSecondsLastFrame;
                frames++;
                if (previousSteps >= 0 && steps != previousSteps) {
                    measurement.stepCountChanges++;
                }
                previousSteps = steps;
                measurement.longestStep = Math.max(measurement.longestStep, longestStepLastFrame);
                measurement.mostSecondsAheadOfVanilla = Math.max(measurement.mostSecondsAheadOfVanilla,
                        -secondsBehindVanilla);
                measurement.mostSecondsBehindVanilla = Math.max(measurement.mostSecondsBehindVanilla,
                        secondsBehindVanilla - secondsBehindAtStart);
            }
            float realSeconds = (nanos - start) / NANOS_PER_SECOND;
            measurement.speed = (float) (gameSeconds / realSeconds);
            measurement.frameSeconds = realSeconds / frames;
            return measurement;
        }

        int frame(int vanillaSteps) {
            float frameAmount = Math.min(lastFrameSeconds, FastForwardHook.VANILLA_MAX_FRAME_SECONDS);
            long frameStart = nanos;
            int steps = planner.stepsFor(vanillaSteps, frameAmount, nanos, paused);
            gameSecondsLastFrame = 0f;
            longestStepLastFrame = 0f;
            for (int step = 0; step < steps; step++) {
                float stepAmount = planner.stepStarting(frameAmount, nanos);
                gameSecondsLastFrame += stepAmount;
                longestStepLastFrame = Math.max(longestStepLastFrame, stepAmount);
                nanos += toNanos(stepSeconds * jitter());
                planner.stepFinished(nanos);
            }
            gameTimeOverVanillaLastFrame = gameSecondsLastFrame - vanillaSteps * frameAmount;
            secondsBehindVanilla -= gameTimeOverVanillaLastFrame;
            nanos += toNanos(overheadSeconds * jitter() + oneOffDelaySeconds);
            oneOffDelaySeconds = 0f;
            lastFrameSeconds = (nanos - frameStart) / NANOS_PER_SECOND;
            return steps;
        }

        private float jitter() {
            return noiseShare <= 0f ? 1f : 1f + (noise.nextFloat() * 2f - 1f) * noiseShare;
        }

        private static long toNanos(float seconds) {
            return (long) (seconds * NANOS_PER_SECOND);
        }
    }
}
