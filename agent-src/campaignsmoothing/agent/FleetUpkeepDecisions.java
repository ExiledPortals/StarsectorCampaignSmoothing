package campaignsmoothing.agent;

import java.util.Arrays;

final class FleetUpkeepDecisions {

    static final int FLEETS_REMEMBERED = 8;

    private final Object[] fleets = new Object[FLEETS_REMEMBERED];
    private final float[] vanillaAmounts = new float[FLEETS_REMEMBERED];
    private final float[] upkeepAmounts = new float[FLEETS_REMEMBERED];
    private int newestSlot;

    void remember(Object fleet, float vanillaAmount, float upkeepAmount) {
        newestSlot = (newestSlot + 1) % FLEETS_REMEMBERED;
        fleets[newestSlot] = fleet;
        vanillaAmounts[newestSlot] = vanillaAmount;
        upkeepAmounts[newestSlot] = upkeepAmount;
    }

    void end(Object fleet) {
        for (int age = 0; age < FLEETS_REMEMBERED; age++) {
            if (fleets[slotOfAge(age)] == fleet) {
                for (int ended = 0; ended <= age; ended++) {
                    fleets[newestSlot] = null;
                    newestSlot = slotOfAge(1);
                }
                return;
            }
        }
    }

    float shareOf(Object fleet, float vanillaValue, float skipped) {
        for (int age = 0; age < FLEETS_REMEMBERED; age++) {
            int slot = slotOfAge(age);
            if (fleets[slot] == fleet) {
                return share(slot, vanillaValue, skipped);
            }
        }
        return vanillaValue;
    }

    void forget() {
        Arrays.fill(fleets, null);
    }

    private int slotOfAge(int age) {
        return (newestSlot - age + FLEETS_REMEMBERED) % FLEETS_REMEMBERED;
    }

    private float share(int slot, float vanillaValue, float skipped) {
        float upkeepAmount = upkeepAmounts[slot];
        float vanillaAmount = vanillaAmounts[slot];
        if (upkeepAmount == skipped) {
            return skipped;
        }
        if (upkeepAmount == vanillaAmount || !(vanillaAmount > 0f)) {
            return vanillaValue;
        }
        return vanillaValue == vanillaAmount ? upkeepAmount : vanillaValue * upkeepAmount / vanillaAmount;
    }
}
