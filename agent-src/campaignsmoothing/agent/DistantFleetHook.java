package campaignsmoothing.agent;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.ai.CampaignFleetAIAPI;
import com.fs.starfarer.api.combat.HullModEffect;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.campaign.BuffManager;
import com.fs.starfarer.campaign.fleet.CampaignFleet;
import com.fs.starfarer.campaign.fleet.LogisticsModule;
import com.fs.starfarer.campaign.fleet.MutableFleetStats;
import com.fs.starfarer.rpg.Person;

public final class DistantFleetHook {

    private static final HeldTime FLEET_AI_TIME = new HeldTime();
    private static final HeldTime FLEET_LOGISTICS_DAYS = new HeldTime();
    private static final HeldTime FLEET_UPKEEP_TIME = new HeldTime();
    private static final FleetUpkeepDecisions FLEET_UPKEEP = new FleetUpkeepDecisions();

    private DistantFleetHook() {
    }

    public static void advanceFleetAi(CampaignFleetAIAPI ai, float amount, CampaignFleetAPI fleet) {
        float fleetAmount = fleetAmountFor(fleet, ai, amount, FLEET_AI_TIME);
        if (fleetAmount != DistantEntityHook.SKIPPED) {
            ai.advance(fleetAmount);
        }
    }

    public static void advanceFleetLogistics(LogisticsModule logistics, float days, CampaignFleetAPI fleet) {
        float fleetDays = logisticsDaysFor(fleet, days);
        if (fleetDays != DistantEntityHook.SKIPPED) {
            logistics.advance(fleetDays);
        }
    }

    static float logisticsDaysFor(CampaignFleetAPI fleet, float days) {
        return fleetAmountFor(fleet, fleet, days, FLEET_LOGISTICS_DAYS);
    }

    public static void beginFleetUpkeep(CampaignFleetAPI fleet, float amount) {
        float upkeepAmount = amount > 0f ? fleetAmountFor(fleet, fleet, amount, FLEET_UPKEEP_TIME) : amount;
        FLEET_UPKEEP.remember(fleet, amount, upkeepAmount);
    }

    public static void endFleetUpkeep(CampaignFleetAPI fleet) {
        FLEET_UPKEEP.end(fleet);
    }

    static float upkeepShareFor(CampaignFleetAPI fleet, float vanillaValue) {
        return FLEET_UPKEEP.shareOf(fleet, vanillaValue, DistantEntityHook.SKIPPED);
    }

    public static void advanceFleetPerson(Person person, float amount, CampaignFleetAPI fleet) {
        float personAmount = upkeepShareFor(fleet, amount);
        if (personAmount != DistantEntityHook.SKIPPED) {
            person.advance(personAmount);
        } else {
            person.setAdvanced(true);
        }
    }

    public static void advanceFleetStats(MutableFleetStats stats, float days, CampaignFleetAPI fleet) {
        float statDays = upkeepShareFor(fleet, days);
        if (statDays != DistantEntityHook.SKIPPED) {
            stats.advance(statDays);
        }
    }

    public static void advanceMemberBuffs(BuffManager buffs, float days, CampaignFleetAPI fleet) {
        float buffDays = upkeepShareFor(fleet, days);
        if (buffDays != DistantEntityHook.SKIPPED) {
            buffs.advance(buffDays);
        }
    }

    public static void advanceHullModInCampaign(HullModEffect effect, FleetMemberAPI member, float amount,
                                                CampaignFleetAPI fleet) {
        float hullModAmount = upkeepShareFor(fleet, amount);
        if (hullModAmount != DistantEntityHook.SKIPPED) {
            effect.advanceInCampaign(member, hullModAmount);
        }
    }

    public static void updateFleetCounts(CampaignFleet fleet) {
        if (upkeepShareFor(fleet, 0f) != DistantEntityHook.SKIPPED) {
            fleet.updateCounts();
        }
    }

    static void dropUnused(long step) {
        FLEET_AI_TIME.dropUnused(step);
        FLEET_LOGISTICS_DAYS.dropUnused(step);
        FLEET_UPKEEP_TIME.dropUnused(step);
    }

    static void forget() {
        FLEET_AI_TIME.forget();
        FLEET_LOGISTICS_DAYS.forget();
        FLEET_UPKEEP_TIME.forget();
        FLEET_UPKEEP.forget();
    }

    private static float fleetAmountFor(CampaignFleetAPI fleet, Object holder, float amount, HeldTime heldTime) {
        boolean staggering = DistantEntityHook.isStaggering();
        if (fleet != DistantEntityHook.advancingEntity() || !FeatureSwitches.distantFleets
                || (!staggering && !heldTime.isHoldingTime()) || fleet.isPlayerFleet()) {
            return amount;
        }
        int identity = System.identityHashCode(holder);
        if (!staggering) {
            return amount + heldTime.takeHeld(holder, identity);
        }
        boolean updatesEveryStep = fleet.getBattle() != null || fleet.wasSlowMoving();
        boolean far = !updatesEveryStep && DistantEntityHook.isFar(fleet);
        return amountFor(holder, identity, amount, far, updatesEveryStep, heldTime);
    }

    private static float amountFor(Object holder, int identity, float amount, boolean far,
                                   boolean updatesEveryStep, HeldTime heldTime) {
        long step = DistantEntityHook.currentStep();
        int record = heldTime.find(holder, identity);
        boolean catchesUpAfterUpdatingEveryStep = record != HeldTime.NOT_HELD
                && heldTime.wasUpdatedEveryStepIn(record, step - 1);
        if (far && !DistantEntityHook.isDue(identity) && !catchesUpAfterUpdatingEveryStep) {
            heldTime.hold(record != HeldTime.NOT_HELD ? record : heldTime.add(holder, identity), amount, step);
            return DistantEntityHook.SKIPPED;
        }
        if (updatesEveryStep) {
            if (record == HeldTime.NOT_HELD) {
                record = heldTime.add(holder, identity);
            }
            heldTime.markUpdatedEveryStep(record, step);
        }
        return record == HeldTime.NOT_HELD ? amount : amount + heldTime.release(record, step);
    }
}
