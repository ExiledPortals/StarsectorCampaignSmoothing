package campaignsmoothing.agent;

import java.util.Arrays;

final class DistanceChecks {

    private static final int INITIAL_CAPACITY = 1024;
    private static final int RESYNC_LOOKAHEAD = 4;

    private int[] checkedIdentities = new int[INITIAL_CAPACITY];
    private boolean[] checkedFar = new boolean[INITIAL_CAPACITY];
    private int checkCount;
    private boolean recordedThisStep;
    private boolean replaying;
    private int replayCursor;

    void startRecording() {
        checkCount = 0;
        recordedThisStep = true;
    }

    void discard() {
        recordedThisStep = false;
        replaying = false;
    }

    void remember(int identity, boolean far) {
        if (checkCount == checkedIdentities.length) {
            checkedIdentities = Arrays.copyOf(checkedIdentities, checkCount * 2);
            checkedFar = Arrays.copyOf(checkedFar, checkCount * 2);
        }
        checkedIdentities[checkCount] = identity;
        checkedFar[checkCount] = far;
        checkCount++;
    }

    void startReplay() {
        replaying = recordedThisStep;
        recordedThisStep = false;
        replayCursor = 0;
    }

    Boolean recall(int identity) {
        if (!replaying) {
            return null;
        }
        for (int ahead = 0; ahead < RESYNC_LOOKAHEAD && replayCursor + ahead < checkCount; ahead++) {
            if (checkedIdentities[replayCursor + ahead] == identity) {
                replayCursor += ahead + 1;
                return checkedFar[replayCursor - 1];
            }
        }
        return null;
    }
}
