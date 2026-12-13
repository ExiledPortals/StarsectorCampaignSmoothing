package campaignsmoothing.agent;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public final class PlanetMarketHook {

    public static final String TICKS_PER_CYCLE_PROPERTY = "campaignsmoothing.planetMarkets.ticksPerCycle";

    private static final long CALLS_BETWEEN_SWEEPS = 100_000;

    private static final class HeldTime {
        final int bucket;
        int calls;
        float pendingAmount;
        long lastCallSerial;

        HeldTime(int bucket) {
            this.bucket = bucket;
        }
    }

    private static final int TICKS_PER_CYCLE = Math.max(1, Integer.getInteger(TICKS_PER_CYCLE_PROPERTY, 1));
    private static final Map<MarketAPI, HeldTime> HELD_TIME_BY_MARKET = new IdentityHashMap<>();
    private static int nextBucket;
    private static long callSerial;
    private static long lastSweepSerial;

    private PlanetMarketHook() {
    }

    public static void advance(MarketAPI planetMarket, float amount) {
        callSerial++;
        if (callSerial - lastSweepSerial >= CALLS_BETWEEN_SWEEPS) {
            forgetMarketsNotSeenSince(callSerial - 2 * CALLS_BETWEEN_SWEEPS);
            lastSweepSerial = callSerial;
        }
        if (TICKS_PER_CYCLE <= 1 || !FeatureSwitches.planetMarkets || isInPlayerLocation(planetMarket)) {
            HeldTime heldTime = HELD_TIME_BY_MARKET.remove(planetMarket);
            planetMarket.advance(heldTime == null ? amount : heldTime.pendingAmount + amount);
            return;
        }
        HeldTime heldTime = HELD_TIME_BY_MARKET.get(planetMarket);
        if (heldTime == null) {
            heldTime = new HeldTime(nextBucket);
            nextBucket = (nextBucket + 1) % TICKS_PER_CYCLE;
            HELD_TIME_BY_MARKET.put(planetMarket, heldTime);
        }
        heldTime.lastCallSerial = callSerial;
        heldTime.pendingAmount += amount;
        if (heldTime.calls++ % TICKS_PER_CYCLE == heldTime.bucket) {
            float dueAmount = heldTime.pendingAmount;
            heldTime.pendingAmount = 0f;
            planetMarket.advance(dueAmount);
        }
    }

    public static void advanceHeldTime() {
        List<Map.Entry<MarketAPI, HeldTime>> heldEntries = new ArrayList<>(HELD_TIME_BY_MARKET.entrySet());
        HELD_TIME_BY_MARKET.clear();
        for (Map.Entry<MarketAPI, HeldTime> heldEntry : heldEntries) {
            float pendingAmount = heldEntry.getValue().pendingAmount;
            if (pendingAmount > 0f) {
                heldEntry.getKey().advance(pendingAmount);
            }
        }
    }

    public static void forgetHeldTime() {
        HELD_TIME_BY_MARKET.clear();
    }

    static int heldMarketCount() {
        return HELD_TIME_BY_MARKET.size();
    }

    static float pendingAmountFor(MarketAPI planetMarket) {
        HeldTime heldTime = HELD_TIME_BY_MARKET.get(planetMarket);
        return heldTime == null ? 0f : heldTime.pendingAmount;
    }

    private static void forgetMarketsNotSeenSince(long oldestKeptCallSerial) {
        HELD_TIME_BY_MARKET.values().removeIf(heldTime -> heldTime.lastCallSerial < oldestKeptCallSerial);
    }

    private static boolean isInPlayerLocation(MarketAPI planetMarket) {
        SectorAPI sector = Global.getSector();
        if (sector == null) {
            return true;
        }
        LocationAPI playerLocation = sector.getCurrentLocation();
        SectorEntityToken planet = planetMarket.getPrimaryEntity();
        return playerLocation == null || planet == null || planet.getContainingLocation() == playerLocation;
    }
}
