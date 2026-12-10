package campaignsmoothing.agent;

import com.fs.starfarer.api.campaign.SectorEntityToken;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import org.lwjgl.util.vector.Vector2f;

final class DistanceChecks {

    static final int RECHECK_EVERY = 8;
    static final float DRIFT_ALLOWANCE = 500f;
    static final int MATCH_LOOKAHEAD = 64;

    private static final int INITIAL_CAPACITY = 1024;

    private static final class LoopRecord {
        WeakReference<?>[] entities = new WeakReference<?>[INITIAL_CAPACITY];
        boolean[] staggered = new boolean[INITIAL_CAPACITY];
        int[] identities = new int[INITIAL_CAPACITY];
        boolean[] far = new boolean[INITIAL_CAPACITY];
        float[] clearances = new float[INITIAL_CAPACITY];
        int[] measuredAtStep = new int[INITIAL_CAPACITY];
        int count;

        void growTo(int capacity) {
            entities = Arrays.copyOf(entities, capacity);
            staggered = Arrays.copyOf(staggered, capacity);
            identities = Arrays.copyOf(identities, capacity);
            far = Arrays.copyOf(far, capacity);
            clearances = Arrays.copyOf(clearances, capacity);
            measuredAtStep = Arrays.copyOf(measuredAtStep, capacity);
        }
    }

    private LoopRecord current = new LoopRecord();
    private LoopRecord previous = new LoopRecord();
    private final float[] playerXAtStep = new float[RECHECK_EVERY];
    private final float[] playerYAtStep = new float[RECHECK_EVERY];
    private final float[] playerMovedSince = new float[RECHECK_EVERY];
    private int previousCursor;
    private boolean measurementsReusable;
    private boolean reusable;
    private int step;
    private float playerX;
    private float playerY;
    private boolean recordedThisStep;
    private boolean replaying;
    private int replayCursor;
    private int bookkeepingCursor;

    void startRecording(float playerX, float playerY) {
        LoopRecord older = previous;
        previous = current;
        current = older;
        current.count = 0;
        measurementsReusable = reusable;
        reusable = true;
        previousCursor = 0;
        bookkeepingCursor = 0;
        step++;
        this.playerX = playerX;
        this.playerY = playerY;
        playerXAtStep[slotOfStep(step)] = playerX;
        playerYAtStep[slotOfStep(step)] = playerY;
        for (int age = 0; age < RECHECK_EVERY; age++) {
            int earlier = slotOfStep(step - age);
            playerMovedSince[age] = (float) Math.hypot(playerX - playerXAtStep[earlier],
                    playerY - playerYAtStep[earlier]);
        }
        recordedThisStep = true;
    }

    void discard() {
        recordedThisStep = false;
        replaying = false;
        reusable = false;
    }

    int record(SectorEntityToken entity, float nearRange) {
        int position = current.count;
        if (position == current.entities.length) {
            current.growTo(position * 2);
        }
        current.count++;
        int match = findInPreviousStep(entity);
        if (match >= 0) {
            current.entities[position] = previous.entities[match];
            current.staggered[position] = previous.staggered[match];
            current.identities[position] = previous.identities[match];
        } else {
            current.entities[position] = new WeakReference<>(entity);
            current.staggered[position] = DistantEntityHook.isStaggeredType(entity);
            current.identities[position] = System.identityHashCode(entity);
        }
        if (!current.staggered[position]) {
            current.far[position] = false;
        } else if (match >= 0 && measurementsReusable && stillFar(match, position, nearRange)) {
            current.far[position] = true;
            current.clearances[position] = previous.clearances[match];
            current.measuredAtStep[position] = previous.measuredAtStep[match];
        } else {
            measure(position, entity, nearRange);
        }
        return position;
    }

    int recallInBookkeeping(SectorEntityToken entity) {
        if (!recordedThisStep) {
            return -1;
        }
        int position = findInThisStep(entity, bookkeepingCursor);
        if (position >= 0) {
            bookkeepingCursor = position + 1;
        }
        return position;
    }

    void startReplay() {
        replaying = recordedThisStep;
        recordedThisStep = false;
        replayCursor = 0;
    }

    int recall(SectorEntityToken entity) {
        if (!replaying) {
            return -1;
        }
        int position = findInThisStep(entity, replayCursor);
        if (position >= 0) {
            replayCursor = position + 1;
        }
        return position;
    }

    private int findInThisStep(SectorEntityToken entity, int from) {
        int end = Math.min(current.count, from + MATCH_LOOKAHEAD);
        for (int position = from; position < end; position++) {
            if (current.entities[position].get() == entity) {
                return position;
            }
        }
        return -1;
    }

    boolean staggeredAt(int position) {
        return current.staggered[position];
    }

    boolean farAt(int position) {
        return current.far[position];
    }

    int identityAt(int position) {
        return current.identities[position];
    }

    private int findInPreviousStep(SectorEntityToken entity) {
        int end = Math.min(previous.count, previousCursor + MATCH_LOOKAHEAD);
        for (int candidate = previousCursor; candidate < end; candidate++) {
            if (previous.entities[candidate].get() == entity) {
                previousCursor = candidate + 1;
                return candidate;
            }
        }
        return -1;
    }

    private boolean stillFar(int match, int position, float nearRange) {
        if (Math.floorMod(position + step, RECHECK_EVERY) == 0) {
            return false;
        }
        int age = step - previous.measuredAtStep[match];
        return age >= 0 && age < RECHECK_EVERY
                && previous.clearances[match] - playerMovedSince[age] - DRIFT_ALLOWANCE > nearRange;
    }

    private void measure(int position, SectorEntityToken entity, float nearRange) {
        boolean isFar = false;
        float clearance = Float.NEGATIVE_INFINITY;
        Vector2f entityLocation = entity.getLocation();
        if (entityLocation != null) {
            float dx = entityLocation.x - playerX;
            float dy = entityLocation.y - playerY;
            float radius = Math.max(0f, entity.getRadius());
            float nearReach = nearRange + radius;
            float distanceSquared = dx * dx + dy * dy;
            isFar = distanceSquared > nearReach * nearReach;
            if (isFar) {
                clearance = (float) Math.sqrt(distanceSquared) - radius;
            }
        }
        current.far[position] = isFar;
        current.clearances[position] = clearance;
        current.measuredAtStep[position] = step;
    }

    private static int slotOfStep(int step) {
        return Math.floorMod(step, RECHECK_EVERY);
    }
}
