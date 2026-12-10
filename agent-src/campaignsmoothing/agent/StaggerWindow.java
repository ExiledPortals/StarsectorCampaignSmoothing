package campaignsmoothing.agent;

final class StaggerWindow {

    private final int stepsPerUpdate;
    private long currentStep = -1;
    private int dueSlot;

    StaggerWindow(int stepsPerUpdate) {
        this.stepsPerUpdate = stepsPerUpdate;
    }

    boolean beginStep() {
        currentStep++;
        dueSlot = (int) (currentStep % stepsPerUpdate);
        return dueSlot == 0;
    }

    void reset() {
        currentStep = -1;
    }

    long currentStep() {
        return currentStep;
    }

    boolean isDue(int identity) {
        return (identity & Integer.MAX_VALUE) % stepsPerUpdate == dueSlot;
    }
}
