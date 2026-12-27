package campaignsmoothing;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.econ.EconomyAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketConditionAPI;
import com.fs.starfarer.campaign.econ.Market;
import com.fs.starfarer.rpg.Person;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

final class MarketStaggerScript implements EveryFrameScript {

    private static final class MarketAdvancer implements StaggeredScheduler.Advancer<MarketAPI> {
        @Override
        public void advance(MarketAPI market, float amount) {
            market.advance(amount);
        }

        @Override
        public void skip(MarketAPI market) {
            if (!(market instanceof Market gameMarket)) {
                return;
            }
            Set<Person> marketPeople = gameMarket.getPeople();
            if (marketPeople == null) {
                return;
            }
            for (Person person : marketPeople) {
                person.setAdvanced(true);
            }
        }
    }

    private final VanillaMarketAdvance vanillaMarketAdvance;
    private final StaggeredScheduler<MarketAPI> scheduler;
    private long lastClockTimestamp;

    MarketStaggerScript(VanillaMarketAdvance vanillaMarketAdvance, int ticksPerCycle) {
        this.vanillaMarketAdvance = vanillaMarketAdvance;
        this.scheduler = new StaggeredScheduler<>(ticksPerCycle, new MarketAdvancer());
        this.lastClockTimestamp = Global.getSector().getClock().getTimestamp();
    }

    @Override
    public boolean isDone() {
        return false;
    }

    @Override
    public boolean runWhilePaused() {
        return true;
    }

    @Override
    public void advance(float amount) {
        SectorAPI sector = Global.getSector();
        EconomyAPI economy = sector.getEconomy();
        long clockTimestamp = sector.getClock().getTimestamp();
        boolean gameTimePassedThisStep = clockTimestamp != lastClockTimestamp;
        lastClockTimestamp = clockTimestamp;
        if (!vanillaMarketAdvance.controls(economy)) {
            return;
        }
        vanillaMarketAdvance.setSkipped(economy, true);
        if (!sector.isPaused()) {
            LocationAPI playerLocation = sector.getCurrentLocation();
            scheduler.advance(economy.getMarketsCopy(), amount,
                    market -> playerLocation != null && locationOf(market) == playerLocation);
        } else if (gameTimePassedThisStep) {
            scheduler.holdAll(economy.getMarketsCopy(), amount);
        } else {
            advanceConditionsThatRunWhilePaused(economy, amount);
        }
    }

    Map<String, Float> heldTimeByMarketId() {
        Map<String, Float> heldTimeByMarketId = new HashMap<>();
        scheduler.forEachHeld((market, heldAmount) -> heldTimeByMarketId.put(market.getId(), heldAmount));
        return heldTimeByMarketId;
    }

    void restoreHeldTime(Map<String, Float> heldTimeByMarketId) {
        if (heldTimeByMarketId.isEmpty()) {
            return;
        }
        for (MarketAPI market : Global.getSector().getEconomy().getMarketsCopy()) {
            Float heldAmount = heldTimeByMarketId.get(market.getId());
            if (heldAmount != null) {
                scheduler.hold(market, heldAmount);
            }
        }
    }

    private static LocationAPI locationOf(MarketAPI market) {
        LocationAPI location = market.getContainingLocation();
        if (location != null) {
            return location;
        }
        SectorEntityToken primaryEntity = market.getPrimaryEntity();
        return primaryEntity == null ? null : primaryEntity.getContainingLocation();
    }

    private static void advanceConditionsThatRunWhilePaused(EconomyAPI economy, float amount) {
        for (MarketAPI market : economy.getMarketsCopy()) {
            for (MarketConditionAPI condition : new ArrayList<>(market.getConditions())) {
                if (condition.getPlugin().runWhilePaused()) {
                    condition.getPlugin().advance(amount);
                }
            }
        }
    }
}
