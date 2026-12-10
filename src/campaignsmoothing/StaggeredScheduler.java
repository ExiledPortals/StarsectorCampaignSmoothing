package campaignsmoothing;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

public final class StaggeredScheduler<T> {

    public interface Advancer<T> {
        void advance(T item, float amount);
    }

    private static final class Slot {
        final int bucket;
        float pendingAmount;
        long lastSeenTick;

        Slot(int bucket) {
            this.bucket = bucket;
        }
    }

    private final int ticksPerCycle;
    private final Advancer<T> advancer;
    private final Map<T, Slot> slotsByItem = new IdentityHashMap<>();
    private int nextNewItemBucket;
    private boolean holdingTime;
    private long tick;

    public StaggeredScheduler(int ticksPerCycle, Advancer<T> advancer) {
        if (ticksPerCycle < 1) {
            throw new IllegalArgumentException("ticksPerCycle must be at least 1, was " + ticksPerCycle);
        }
        this.ticksPerCycle = ticksPerCycle;
        this.advancer = advancer;
    }

    public void advance(List<T> items, float amount) {
        advance(items, amount, item -> false);
    }

    public void advance(List<T> items, float amount, Predicate<T> runsEveryTick) {
        int dueBucket = (int) (tick % ticksPerCycle);
        for (T item : items) {
            Slot slot = slotsByItem.get(item);
            if (slot == null) {
                slot = new Slot(nextNewItemBucket);
                nextNewItemBucket = (nextNewItemBucket + 1) % ticksPerCycle;
                slotsByItem.put(item, slot);
            }
            slot.pendingAmount += amount;
            slot.lastSeenTick = tick;
            if (slot.bucket == dueBucket || runsEveryTick.test(item)) {
                float dueAmount = slot.pendingAmount;
                slot.pendingAmount = 0f;
                advancer.advance(item, dueAmount);
            }
        }
        holdingTime = ticksPerCycle > 1;
        if (dueBucket == ticksPerCycle - 1) {
            long currentTick = tick;
            slotsByItem.values().removeIf(slot -> slot.lastSeenTick != currentTick);
        }
        tick++;
    }

    public boolean isHoldingTime() {
        return holdingTime;
    }

    public void handOverHeldTime(List<T> items) {
        holdingTime = false;
        for (T item : items) {
            Slot slot = slotsByItem.get(item);
            if (slot != null && slot.pendingAmount > 0f) {
                float heldAmount = slot.pendingAmount;
                slot.pendingAmount = 0f;
                advancer.advance(item, heldAmount);
            }
        }
    }

    float pendingAmountFor(T item) {
        Slot slot = slotsByItem.get(item);
        return slot == null ? 0f : slot.pendingAmount;
    }

    int trackedItemCount() {
        return slotsByItem.size();
    }
}
