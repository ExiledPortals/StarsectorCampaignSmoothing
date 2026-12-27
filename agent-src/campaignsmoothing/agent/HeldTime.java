package campaignsmoothing.agent;

import java.lang.ref.WeakReference;
import java.util.Arrays;

final class HeldTime {

    static final int NOT_HELD = -1;
    private static final int FIRST_CAPACITY = 1024;
    private static final long NEVER = Long.MIN_VALUE;
    static final long STEPS_HELD_TIME_WAITS_FOR_ITS_OBJECT = 600;

    private Records records = new Records(FIRST_CAPACITY);
    private Records spare = new Records(FIRST_CAPACITY);

    boolean isHoldingTime() {
        return records.holdingCount > 0;
    }

    int find(Object holder, int identity) {
        return records.count == 0 ? NOT_HELD : records.find(holder, identity);
    }

    int add(Object holder, int identity) {
        if (records.count + 1 > records.capacity() / 2) {
            Records grown = new Records(records.capacity() * 2);
            records.copyKeptInto(grown, NEVER, NEVER);
            records = grown;
            spare = new Records(grown.capacity());
        }
        return records.insert(identity, new WeakReference<>(holder), 0f, NEVER, NEVER);
    }

    void hold(int record, float amount, long step) {
        if (records.held[record] == 0f && amount != 0f) {
            records.holdingCount++;
        }
        records.held[record] += amount;
        records.lastSeenStep[record] = step;
    }

    float takeHeld(Object holder, int identity) {
        int record = find(holder, identity);
        return record == NOT_HELD ? 0f : release(record);
    }

    float release(int record, long step) {
        records.lastSeenStep[record] = step;
        return release(record);
    }

    float release(int record) {
        float held = records.held[record];
        if (held != 0f) {
            records.holdingCount--;
            records.held[record] = 0f;
        }
        return held;
    }

    void markUpdatedEveryStep(int record, long step) {
        records.everyStepUpdateStep[record] = step;
        records.lastSeenStep[record] = step;
    }

    boolean wasUpdatedEveryStepIn(int record, long step) {
        return records.everyStepUpdateStep[record] == step;
    }

    void dropUnused(long step) {
        records.copyKeptInto(spare, step - 1, step - STEPS_HELD_TIME_WAITS_FOR_ITS_OBJECT);
        Records emptied = records;
        emptied.clear();
        records = spare;
        spare = emptied;
    }

    void forget() {
        records = new Records(FIRST_CAPACITY);
        spare = new Records(FIRST_CAPACITY);
    }

    private static final class Records {
        final int[] identities;
        final WeakReference<?>[] holders;
        final float[] held;
        final long[] lastSeenStep;
        final long[] everyStepUpdateStep;
        final int mask;
        int count;
        int holdingCount;

        Records(int capacity) {
            identities = new int[capacity];
            holders = new WeakReference<?>[capacity];
            held = new float[capacity];
            lastSeenStep = new long[capacity];
            everyStepUpdateStep = new long[capacity];
            mask = capacity - 1;
        }

        int capacity() {
            return identities.length;
        }

        int find(Object holder, int identity) {
            for (int index = firstIndex(identity); holders[index] != null; index = (index + 1) & mask) {
                if (identities[index] == identity && holders[index].get() == holder) {
                    return index;
                }
            }
            return NOT_HELD;
        }

        int insert(int identity, WeakReference<?> holder, float heldTime, long lastSeen, long everyStepUpdate) {
            int index = firstIndex(identity);
            while (holders[index] != null) {
                index = (index + 1) & mask;
            }
            identities[index] = identity;
            holders[index] = holder;
            held[index] = heldTime;
            lastSeenStep[index] = lastSeen;
            everyStepUpdateStep[index] = everyStepUpdate;
            count++;
            if (heldTime != 0f) {
                holdingCount++;
            }
            return index;
        }

        void copyKeptInto(Records target, long oldestStepKept, long oldestStepKeptWhileHoldingTime) {
            for (int index = 0; index < holders.length; index++) {
                WeakReference<?> holder = holders[index];
                if (holder != null && holder.get() != null && (lastSeenStep[index] >= oldestStepKept
                        || (held[index] != 0f && lastSeenStep[index] >= oldestStepKeptWhileHoldingTime))) {
                    target.insert(identities[index], holder, held[index], lastSeenStep[index],
                            everyStepUpdateStep[index]);
                }
            }
        }

        void clear() {
            if (count > 0) {
                Arrays.fill(holders, null);
                count = 0;
                holdingCount = 0;
            }
        }

        private int firstIndex(int identity) {
            return (identity ^ (identity >>> 16)) & mask;
        }
    }
}
