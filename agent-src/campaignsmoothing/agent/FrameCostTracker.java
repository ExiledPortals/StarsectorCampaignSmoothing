package campaignsmoothing.agent;

final class FrameCostTracker {

    static final float SMOOTHING_SECONDS = 2f;
    static final float MOST_WEIGHTED_FRAME_SECONDS = 0.25f;
    static final float OUTLIER_FACTOR = 3f;

    private static final float NANOS_PER_SECOND = 1e9f;
    private static final long NOT_STARTED = Long.MIN_VALUE;

    private long frameStartNanos = NOT_STARTED;
    private boolean measuringFrame;
    private long stepStartNanos = NOT_STARTED;
    private long stepNanosThisFrame;
    private int stepsFinished;
    private float stepSeconds = Float.NaN;
    private float overheadSeconds = Float.NaN;

    float frameStarting(long nowNanos, boolean measure) {
        float frameSeconds = 0f;
        if (measuringFrame && frameStartNanos != NOT_STARTED && nowNanos > frameStartNanos) {
            frameSeconds = (nowNanos - frameStartNanos) / NANOS_PER_SECOND;
            learnFrom(frameSeconds);
        }
        frameStartNanos = nowNanos;
        measuringFrame = measure;
        stepStartNanos = NOT_STARTED;
        stepNanosThisFrame = 0L;
        stepsFinished = 0;
        return frameSeconds;
    }

    void stepStarting(long nowNanos) {
        stepStartNanos = nowNanos;
    }

    void stepFinished(long nowNanos) {
        if (stepStartNanos != NOT_STARTED) {
            stepNanosThisFrame += nowNanos - stepStartNanos;
            stepsFinished++;
            stepStartNanos = NOT_STARTED;
        }
    }

    boolean isKnown() {
        return !Float.isNaN(stepSeconds) && !Float.isNaN(overheadSeconds);
    }

    float predictedFrameSeconds(int steps) {
        return overheadSeconds + steps * stepSeconds;
    }

    private void learnFrom(float frameSeconds) {
        float weight = 1f - (float) Math.exp(-Math.min(frameSeconds, MOST_WEIGHTED_FRAME_SECONDS) / SMOOTHING_SECONDS);
        float stepTimeSeconds = stepNanosThisFrame / NANOS_PER_SECOND;
        if (stepsFinished > 0) {
            stepSeconds = blend(stepSeconds, stepTimeSeconds / stepsFinished, weight);
        }
        if (!Float.isNaN(stepSeconds)) {
            overheadSeconds = blend(overheadSeconds, Math.max(0f, frameSeconds - stepTimeSeconds), weight);
        }
    }

    private static float blend(float estimate, float sample, float weight) {
        if (Float.isNaN(estimate) || estimate <= 0f) {
            return sample;
        }
        float limitedSample = Math.max(estimate / OUTLIER_FACTOR, Math.min(estimate * OUTLIER_FACTOR, sample));
        return estimate + (limitedSample - estimate) * weight;
    }
}
