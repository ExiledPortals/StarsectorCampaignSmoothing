package campaignsmoothing.agent;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

public final class PlanetMarketHook {

    public static final String TICKS_PER_CYCLE_PROPERTY = "campaignsmoothing.planetMarkets.ticksPerCycle";

    private static final long CALLS_BETWEEN_SWEEPS = 100_000;

    private static final class MarketTurn {
        final int bucket;
        int calls;
        float pendingAmount;
        long lastCallSerial;

        MarketTurn(int bucket) {
            this.bucket = bucket;
        }
    }

    private static final int TICKS_PER_CYCLE = Math.max(1, Integer.getInteger(TICKS_PER_CYCLE_PROPERTY, 1));
    private static final Map<MarketAPI, MarketTurn> TURN_BY_MARKET = new IdentityHashMap<>();
    private static final Map<String, Float> RESTORED_TIME_BY_PLANET_ID = new HashMap<>();
    private static int nextBucket;
    private static long callSerial;
    private static long lastSweepSerial;
    private static long restoredAtCallSerial;

    private PlanetMarketHook() {
    }

    public static void advance(MarketAPI planetMarket, float amount) {
        callSerial++;
        if (callSerial - lastSweepSerial >= CALLS_BETWEEN_SWEEPS) {
            forgetMarketsNotSeenSince(callSerial - 2 * CALLS_BETWEEN_SWEEPS);
            if (callSerial - restoredAtCallSerial >= CALLS_BETWEEN_SWEEPS) {
                RESTORED_TIME_BY_PLANET_ID.clear();
            }
            lastSweepSerial = callSerial;
        }
        if (TICKS_PER_CYCLE <= 1 || !FeatureSwitches.planetMarkets || isInPlayerLocation(planetMarket)) {
            MarketTurn marketTurn = TURN_BY_MARKET.remove(planetMarket);
            float heldAmount = (marketTurn == null ? 0f : marketTurn.pendingAmount) + claimRestoredTime(planetMarket);
            planetMarket.advance(heldAmount + amount);
            return;
        }
        MarketTurn marketTurn = TURN_BY_MARKET.get(planetMarket);
        if (marketTurn == null) {
            marketTurn = new MarketTurn(nextBucket);
            marketTurn.pendingAmount = claimRestoredTime(planetMarket);
            nextBucket = (nextBucket + 1) % TICKS_PER_CYCLE;
            TURN_BY_MARKET.put(planetMarket, marketTurn);
        }
        marketTurn.lastCallSerial = callSerial;
        marketTurn.pendingAmount += amount;
        if (marketTurn.calls++ % TICKS_PER_CYCLE == marketTurn.bucket) {
            float dueAmount = marketTurn.pendingAmount;
            marketTurn.pendingAmount = 0f;
            planetMarket.advance(dueAmount);
        }
    }

    public static Map<String, Float> heldTimeByPlanetId() {
        Map<String, Float> heldTimeByPlanetId = new HashMap<>(RESTORED_TIME_BY_PLANET_ID);
        for (Map.Entry<MarketAPI, MarketTurn> heldEntry : TURN_BY_MARKET.entrySet()) {
            float pendingAmount = heldEntry.getValue().pendingAmount;
            MarketAPI planetMarket = heldEntry.getKey();
            SectorEntityToken planet = planetMarket.getPrimaryEntity();
            if (pendingAmount > 0f && planetMarket.isPlanetConditionMarketOnly() && planet != null
                    && planet.getContainingLocation() != null) {
                heldTimeByPlanetId.merge(planet.getId(), pendingAmount, Float::sum);
            }
        }
        return heldTimeByPlanetId;
    }

    public static void restoreHeldTime(Map<String, Float> heldTimeByPlanetId) {
        forgetHeldTime();
        RESTORED_TIME_BY_PLANET_ID.putAll(heldTimeByPlanetId);
        restoredAtCallSerial = callSerial;
    }

    static void forgetHeldTime() {
        TURN_BY_MARKET.clear();
        RESTORED_TIME_BY_PLANET_ID.clear();
    }

    private static float claimRestoredTime(MarketAPI planetMarket) {
        if (RESTORED_TIME_BY_PLANET_ID.isEmpty()) {
            return 0f;
        }
        SectorEntityToken planet = planetMarket.getPrimaryEntity();
        Float restoredAmount = planet == null ? null : RESTORED_TIME_BY_PLANET_ID.remove(planet.getId());
        return restoredAmount == null ? 0f : restoredAmount;
    }

    static int heldMarketCount() {
        return TURN_BY_MARKET.size();
    }

    static float pendingAmountFor(MarketAPI planetMarket) {
        MarketTurn marketTurn = TURN_BY_MARKET.get(planetMarket);
        return marketTurn == null ? 0f : marketTurn.pendingAmount;
    }

    private static void forgetMarketsNotSeenSince(long oldestKeptCallSerial) {
        TURN_BY_MARKET.values().removeIf(marketTurn -> marketTurn.lastCallSerial < oldestKeptCallSerial);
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
