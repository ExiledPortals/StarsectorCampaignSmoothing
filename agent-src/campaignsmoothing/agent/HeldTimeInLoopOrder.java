package campaignsmoothing.agent;

import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;

final class HeldTimeInLoopOrder {

    private static final int FIRST_CAPACITY = 1024;
    private static final int RESYNC_LOOKAHEAD = 4;

    private final HeldTime overflow;
    private WeakReference<?>[] holders = new WeakReference<?>[FIRST_CAPACITY];
    private float[] held = new float[FIRST_CAPACITY];
    private int count;
    private int cursor;
    private WeakReference<?>[] nextHolders = new WeakReference<?>[FIRST_CAPACITY];
    private float[] nextHeld = new float[FIRST_CAPACITY];
    private int nextCount;
    private boolean rebuilding;
    private Map<Object, Integer> positionsNotYetVisited;
    private WeakReference<?> takenReference;
    private long step;

    HeldTimeInLoopOrder(HeldTime overflow) {
        this.overflow = overflow;
    }

    void beginStep(long step) {
        finishStep();
        this.step = step;
    }

    int visit(Object holder, int identity) {
        if (!rebuilding) {
            if (cursor < count && holderAt(cursor) == holder) {
                return cursor++;
            }
            startRebuilding();
        }
        float carried = takeHeldTimeOf(holder, identity);
        ensureNextCapacity(nextCount + 1);
        nextHolders[nextCount] = takenReference != null ? takenReference : new WeakReference<>(holder);
        nextHeld[nextCount] = carried;
        return nextCount++;
    }

    void hold(int position, float amount) {
        (rebuilding ? nextHeld : held)[position] += amount;
    }

    float release(int position) {
        float[] heldByPosition = rebuilding ? nextHeld : held;
        float released = heldByPosition[position];
        heldByPosition[position] = 0f;
        return released;
    }

    void moveAllToOverflow() {
        finishStep();
        moveToOverflow(0, count);
        Arrays.fill(holders, 0, count, null);
        count = 0;
    }

    void forget() {
        holders = new WeakReference<?>[FIRST_CAPACITY];
        held = new float[FIRST_CAPACITY];
        nextHolders = new WeakReference<?>[FIRST_CAPACITY];
        nextHeld = new float[FIRST_CAPACITY];
        count = 0;
        cursor = 0;
        nextCount = 0;
        rebuilding = false;
        positionsNotYetVisited = null;
    }

    private void finishStep() {
        moveToOverflow(cursor, count);
        if (rebuilding) {
            WeakReference<?>[] oldHolders = holders;
            float[] oldHeld = held;
            Arrays.fill(oldHolders, 0, count, null);
            holders = nextHolders;
            held = nextHeld;
            count = nextCount;
            nextHolders = oldHolders;
            nextHeld = oldHeld;
            nextCount = 0;
            rebuilding = false;
            positionsNotYetVisited = null;
        } else {
            Arrays.fill(holders, cursor, count, null);
            count = cursor;
        }
        cursor = 0;
    }

    private void startRebuilding() {
        ensureNextCapacity(Math.max(cursor, count));
        System.arraycopy(holders, 0, nextHolders, 0, cursor);
        System.arraycopy(held, 0, nextHeld, 0, cursor);
        nextCount = cursor;
        rebuilding = true;
    }

    private float takeHeldTimeOf(Object holder, int identity) {
        takenReference = null;
        int lookaheadEnd = Math.min(count, cursor + RESYNC_LOOKAHEAD);
        for (int position = cursor; position < lookaheadEnd; position++) {
            if (holderAt(position) == holder) {
                moveToOverflow(cursor, position);
                cursor = position + 1;
                takenReference = holders[position];
                return held[position];
            }
        }
        int record = overflow.find(holder, identity);
        if (record != HeldTime.NOT_HELD) {
            float overflowTime = overflow.release(record, step);
            if (overflowTime != 0f) {
                return overflowTime;
            }
        }
        Integer position = positionsNotYetVisited().get(holder);
        if (position == null || position < cursor || holders[position] == null) {
            return 0f;
        }
        takenReference = holders[position];
        holders[position] = null;
        return held[position];
    }

    private Map<Object, Integer> positionsNotYetVisited() {
        if (positionsNotYetVisited == null) {
            positionsNotYetVisited = new IdentityHashMap<>();
            for (int position = cursor; position < count; position++) {
                Object holder = holderAt(position);
                if (holder != null) {
                    positionsNotYetVisited.put(holder, position);
                }
            }
        }
        return positionsNotYetVisited;
    }

    private Object holderAt(int position) {
        WeakReference<?> holder = holders[position];
        return holder == null ? null : holder.get();
    }

    private void moveToOverflow(int from, int to) {
        for (int position = from; position < to; position++) {
            Object holder = holderAt(position);
            if (holder != null && held[position] != 0f) {
                int identity = System.identityHashCode(holder);
                int record = overflow.find(holder, identity);
                overflow.hold(record != HeldTime.NOT_HELD ? record : overflow.add(holder, identity), held[position],
                        step);
            }
        }
    }

    private void ensureNextCapacity(int needed) {
        if (needed > nextHolders.length) {
            int capacity = Math.max(needed, nextHolders.length * 2);
            nextHolders = Arrays.copyOf(nextHolders, capacity);
            nextHeld = Arrays.copyOf(nextHeld, capacity);
        }
    }
}
