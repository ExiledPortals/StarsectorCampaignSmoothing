package campaignsmoothing.agent;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.AsteroidAPI;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.JumpPointAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.NascentGravityWellAPI;
import com.fs.starfarer.api.campaign.OrbitAPI;
import com.fs.starfarer.api.campaign.SectorAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.ai.CampaignFleetAIAPI;
import com.fs.starfarer.api.combat.HullModEffect;
import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.campaign.BuffManager;
import com.fs.starfarer.campaign.fleet.CampaignFleet;
import com.fs.starfarer.campaign.fleet.LogisticsModule;
import com.fs.starfarer.campaign.fleet.MutableFleetStats;
import com.fs.starfarer.rpg.Person;
import org.lwjgl.util.vector.Vector2f;

public final class DistantEntityHook {

    public static final String STEPS_PER_UPDATE_PROPERTY = "campaignsmoothing.distantEntities.stepsPerUpdate";
    public static final String NEAR_RANGE_PROPERTY = "campaignsmoothing.distantEntities.nearRange";
    public static final String INCLUDE_FLEETS_PROPERTY = "campaignsmoothing.distantEntities.includeFleets";

    static final float SKIPPED = -1f;
    static final int MAX_STEPS_PER_UPDATE = 60;
    static final float VIEW_MARGIN = 1000f;
    private static final float DEFAULT_NEAR_RANGE = 5000f;

    private static final int STEPS_PER_UPDATE = parseStepsPerUpdate(Integer.getInteger(STEPS_PER_UPDATE_PROPERTY, 1));
    private static final float NEAR_RANGE = parseNearRange(System.getProperty(NEAR_RANGE_PROPERTY));
    private static final StaggerWindow WINDOW = new StaggerWindow(STEPS_PER_UPDATE);
    private static final HeldTime ENTITY_TIME = new HeldTime();
    private static final HeldTimeInLoopOrder ENTITY_TIME_IN_LOOP_ORDER = new HeldTimeInLoopOrder(ENTITY_TIME);
    private static final HeldTime FLEET_AI_TIME = new HeldTime();
    private static final HeldTime FLEET_LOGISTICS_DAYS = new HeldTime();
    private static final HeldTime FLEET_UPKEEP_TIME = new HeldTime();
    private static final FleetUpkeepDecisions FLEET_UPKEEP = new FleetUpkeepDecisions();
    private static final DistanceChecks DISTANCE_CHECKS = new DistanceChecks();
    private static final ClassValue<Boolean> STAGGERED_TYPE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return JumpPointAPI.class.isAssignableFrom(type) || NascentGravityWellAPI.class.isAssignableFrom(type)
                    || AsteroidAPI.class.isAssignableFrom(type);
        }
    };

    private static final int RECENT_TYPES_REMEMBERED = 8;
    private static final Class<?>[] RECENT_TYPES = new Class<?>[RECENT_TYPES_REMEMBERED];
    private static final boolean[] RECENT_TYPES_STAGGERED = new boolean[RECENT_TYPES_REMEMBERED];
    private static int nextRecentType;
    private static boolean staggering;
    private static boolean handingOverHeldTime;
    private static boolean skippingBookkeeping;
    private static int sectorIdentity;
    private static float playerX;
    private static float playerY;
    private static float nearRange = NEAR_RANGE;
    private static SectorEntityToken steppedEntity;
    private static float entityAmount;
    private static SectorEntityToken advancingEntity;
    private static boolean indicatorsRecorded;

    private DistantEntityHook() {
    }

    public static void beginLocationStep(LocationAPI location, float amount) {
        staggering = false;
        handingOverHeldTime = false;
        SectorAPI sector = STEPS_PER_UPDATE > 1 && FeatureSwitches.distantObjects && location != null
                ? Global.getSector() : null;
        if (sector == null || sector.isPaused()) {
            return;
        }
        if (location != sector.getHyperspace()) {
            handingOverHeldTime = ENTITY_TIME.isHoldingTime();
            return;
        }
        forgetAnotherSave(sector);
        DISTANCE_CHECKS.startReplay();
        if (!(amount > 0f) || Float.isInfinite(amount) || !staggersIn(location, sector)) {
            DISTANCE_CHECKS.discard();
            ENTITY_TIME_IN_LOOP_ORDER.moveAllToOverflow();
            handingOverHeldTime = ENTITY_TIME.isHoldingTime();
            return;
        }
        boolean startsNewWindow = WINDOW.beginStep();
        long step = WINDOW.currentStep();
        ENTITY_TIME_IN_LOOP_ORDER.beginStep(step);
        if (startsNewWindow) {
            ENTITY_TIME.dropUnused(step);
            FLEET_AI_TIME.dropUnused(step);
            FLEET_LOGISTICS_DAYS.dropUnused(step);
            FLEET_UPKEEP_TIME.dropUnused(step);
        }
        staggering = true;
    }

    public static void beginBookkeepingStep(LocationAPI location) {
        skippingBookkeeping = false;
        indicatorsRecorded = false;
        SectorAPI sector = hyperspaceSector(location);
        if (sector == null) {
            return;
        }
        skippingBookkeeping = !sector.isPaused() && staggersIn(location, sector);
        if (skippingBookkeeping) {
            DISTANCE_CHECKS.startRecording(playerX, playerY);
        } else {
            DISTANCE_CHECKS.discard();
        }
    }

    public static boolean skipsIndicatorUpdate(SectorEntityToken entity) {
        if (!skippingBookkeeping) {
            return false;
        }
        indicatorsRecorded = true;
        int position = DISTANCE_CHECKS.record(entity, nearRange);
        return DISTANCE_CHECKS.farAt(position) && !WINDOW.isDue(DISTANCE_CHECKS.identityAt(position));
    }

    public static boolean skipsBookkeeping(SectorEntityToken entity) {
        if (!skippingBookkeeping) {
            return false;
        }
        if (!indicatorsRecorded) {
            return DISTANCE_CHECKS.farAt(DISTANCE_CHECKS.record(entity, nearRange));
        }
        int position = DISTANCE_CHECKS.recallInBookkeeping(entity);
        return position >= 0 ? DISTANCE_CHECKS.farAt(position) : isStaggeredType(entity) && isFar(entity);
    }

    public static boolean skipsEntityStep(SectorEntityToken entity, float amount) {
        steppedEntity = entity;
        if (!staggering) {
            if (!handingOverHeldTime || !isStaggeredType(entity)) {
                entityAmount = amount;
                return false;
            }
            entityAmount = withHeldTime(entity, System.identityHashCode(entity), amount, ENTITY_TIME);
            return false;
        }
        int recorded = DISTANCE_CHECKS.recall(entity);
        if (recorded >= 0 ? !DISTANCE_CHECKS.staggeredAt(recorded) : !isStaggeredType(entity)) {
            entityAmount = amount;
            return false;
        }
        int identity = recorded >= 0 ? DISTANCE_CHECKS.identityAt(recorded) : System.identityHashCode(entity);
        boolean far = recorded >= 0 ? DISTANCE_CHECKS.farAt(recorded) : isFar(entity);
        int position = ENTITY_TIME_IN_LOOP_ORDER.visit(entity, identity);
        if (far && !WINDOW.isDue(identity)) {
            ENTITY_TIME_IN_LOOP_ORDER.hold(position, amount);
            steppedEntity = null;
            entityAmount = SKIPPED;
            return true;
        }
        entityAmount = amount + ENTITY_TIME_IN_LOOP_ORDER.release(position);
        return false;
    }

    public static void advanceEntity(SectorEntityToken entity, float vanillaAmount) {
        if (entity != steppedEntity || entityAmount == SKIPPED) {
            entityAmount = vanillaAmount;
        }
        steppedEntity = null;
        advancingEntity = entity;
        try {
            entity.advance(entityAmount);
        } finally {
            advancingEntity = null;
        }
        float timeTheVanillaLoopWontMoveItFor = entityAmount - vanillaAmount;
        if (timeTheVanillaLoopWontMoveItFor > 0f) {
            moveByVelocity(entity, timeTheVanillaLoopWontMoveItFor);
        }
    }

    public static void advanceOrbit(OrbitAPI orbit, float vanillaAmount) {
        orbit.advance(entityAmount);
    }

    public static void advanceFleetAi(CampaignFleetAIAPI ai, float amount, CampaignFleetAPI fleet) {
        float fleetAmount = fleetAmountFor(fleet, ai, amount, FLEET_AI_TIME);
        if (fleetAmount != SKIPPED) {
            ai.advance(fleetAmount);
        }
    }

    public static void advanceFleetLogistics(LogisticsModule logistics, float days, CampaignFleetAPI fleet) {
        float fleetDays = logisticsDaysFor(fleet, days);
        if (fleetDays != SKIPPED) {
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
        return FLEET_UPKEEP.shareOf(fleet, vanillaValue, SKIPPED);
    }

    public static void advanceFleetPerson(Person person, float amount, CampaignFleetAPI fleet) {
        float personAmount = upkeepShareFor(fleet, amount);
        if (personAmount != SKIPPED) {
            person.advance(personAmount);
        } else {
            person.setAdvanced(true);
        }
    }

    public static void advanceFleetStats(MutableFleetStats stats, float days, CampaignFleetAPI fleet) {
        float statDays = upkeepShareFor(fleet, days);
        if (statDays != SKIPPED) {
            stats.advance(statDays);
        }
    }

    public static void advanceMemberBuffs(BuffManager buffs, float days, CampaignFleetAPI fleet) {
        float buffDays = upkeepShareFor(fleet, days);
        if (buffDays != SKIPPED) {
            buffs.advance(buffDays);
        }
    }

    public static void advanceHullModInCampaign(HullModEffect effect, FleetMemberAPI member, float amount,
                                                CampaignFleetAPI fleet) {
        float hullModAmount = upkeepShareFor(fleet, amount);
        if (hullModAmount != SKIPPED) {
            effect.advanceInCampaign(member, hullModAmount);
        }
    }

    public static void updateFleetCounts(CampaignFleet fleet) {
        if (upkeepShareFor(fleet, 0f) != SKIPPED) {
            fleet.updateCounts();
        }
    }

    private static float fleetAmountFor(CampaignFleetAPI fleet, Object holder, float amount, HeldTime heldTime) {
        if (fleet != advancingEntity || !FeatureSwitches.distantFleets || (!staggering && !heldTime.isHoldingTime())
                || fleet.isPlayerFleet()) {
            return amount;
        }
        int identity = System.identityHashCode(holder);
        if (!staggering) {
            return withHeldTime(holder, identity, amount, heldTime);
        }
        boolean updatesEveryStep = fleet.getBattle() != null || fleet.wasSlowMoving();
        return amountFor(holder, identity, amount, !updatesEveryStep && isFar(fleet), updatesEveryStep, heldTime);
    }

    private static float amountFor(Object holder, int identity, float amount, boolean far,
                                   boolean updatesEveryStep, HeldTime heldTime) {
        long step = WINDOW.currentStep();
        int record = heldTime.find(holder, identity);
        boolean catchesUpAfterUpdatingEveryStep = record != HeldTime.NOT_HELD
                && heldTime.wasUpdatedEveryStepIn(record, step - 1);
        if (far && !WINDOW.isDue(identity) && !catchesUpAfterUpdatingEveryStep) {
            heldTime.hold(record != HeldTime.NOT_HELD ? record : heldTime.add(holder, identity), amount, step);
            return SKIPPED;
        }
        if (updatesEveryStep) {
            if (record == HeldTime.NOT_HELD) {
                record = heldTime.add(holder, identity);
            }
            heldTime.markUpdatedEveryStep(record, step);
        }
        return record == HeldTime.NOT_HELD ? amount : amount + heldTime.release(record, step);
    }

    private static float withHeldTime(Object holder, int identity, float amount, HeldTime heldTime) {
        int record = heldTime.find(holder, identity);
        return record == HeldTime.NOT_HELD ? amount : amount + heldTime.release(record);
    }

    private static SectorAPI hyperspaceSector(LocationAPI location) {
        if (STEPS_PER_UPDATE <= 1 || !FeatureSwitches.distantObjects || location == null) {
            return null;
        }
        SectorAPI sector = Global.getSector();
        return sector != null && location == sector.getHyperspace() ? sector : null;
    }

    public static void forgetHeldTime() {
        sectorIdentity = 0;
        staggering = false;
        handingOverHeldTime = false;
        skippingBookkeeping = false;
        steppedEntity = null;
        advancingEntity = null;
        forgetHeldTimeOfAnotherSave();
    }

    private static void forgetAnotherSave(SectorAPI sector) {
        int identityOfThisSector = System.identityHashCode(sector);
        if (identityOfThisSector == sectorIdentity) {
            return;
        }
        sectorIdentity = identityOfThisSector;
        forgetHeldTimeOfAnotherSave();
    }

    private static void forgetHeldTimeOfAnotherSave() {
        WINDOW.reset();
        ENTITY_TIME.forget();
        ENTITY_TIME_IN_LOOP_ORDER.forget();
        FLEET_AI_TIME.forget();
        FLEET_LOGISTICS_DAYS.forget();
        FLEET_UPKEEP_TIME.forget();
        FLEET_UPKEEP.forget();
    }

    private static boolean staggersIn(LocationAPI location, SectorAPI sector) {
        CampaignFleetAPI player = sector.getPlayerFleet();
        Vector2f playerLocation = player == null ? null : player.getLocation();
        if (playerLocation == null || sector.isInFastAdvance() || location != sector.getCurrentLocation()
                || player.getContainingLocation() != location) {
            return false;
        }
        playerX = playerLocation.x;
        playerY = playerLocation.y;
        nearRange = Math.max(NEAR_RANGE, reachOfTheView(sector.getViewport()));
        return true;
    }

    private static float reachOfTheView(ViewportAPI viewport) {
        if (viewport == null) {
            return 0f;
        }
        float reach = (float) Math.hypot(viewport.getVisibleWidth() * 0.5f, viewport.getVisibleHeight() * 0.5f)
                + VIEW_MARGIN;
        Vector2f viewCentre = viewport.getCenter();
        if (viewCentre != null) {
            reach += (float) Math.hypot(viewCentre.x - playerX, viewCentre.y - playerY);
        }
        return Float.isFinite(reach) ? reach : 0f;
    }

    static boolean isStaggeredType(SectorEntityToken entity) {
        Class<?> type = entity.getClass();
        for (int recent = 0; recent < RECENT_TYPES_REMEMBERED; recent++) {
            if (RECENT_TYPES[recent] == type) {
                return RECENT_TYPES_STAGGERED[recent];
            }
        }
        boolean staggeredType = STAGGERED_TYPE.get(type);
        RECENT_TYPES[nextRecentType] = type;
        RECENT_TYPES_STAGGERED[nextRecentType] = staggeredType;
        nextRecentType = (nextRecentType + 1) % RECENT_TYPES_REMEMBERED;
        return staggeredType;
    }

    private static boolean isFar(SectorEntityToken entity) {
        Vector2f entityLocation = entity.getLocation();
        if (entityLocation == null) {
            return false;
        }
        float dx = entityLocation.x - playerX;
        float dy = entityLocation.y - playerY;
        float nearReach = nearRange + Math.max(0f, entity.getRadius());
        return dx * dx + dy * dy > nearReach * nearReach;
    }

    private static void moveByVelocity(SectorEntityToken entity, float amount) {
        Vector2f velocity = entity.getVelocity();
        if (velocity == null || (velocity.x == 0f && velocity.y == 0f)) {
            return;
        }
        Vector2f entityLocation = entity.getLocation();
        if (entityLocation != null) {
            entityLocation.x += velocity.x * amount;
            entityLocation.y += velocity.y * amount;
        }
    }

    static int parseStepsPerUpdate(int stepsPerUpdate) {
        return Math.max(1, Math.min(MAX_STEPS_PER_UPDATE, stepsPerUpdate));
    }

    static float parseNearRange(String value) {
        if (value == null) {
            return DEFAULT_NEAR_RANGE;
        }
        try {
            float nearRange = Float.parseFloat(value.trim());
            return Float.isFinite(nearRange) && nearRange >= 0f ? nearRange : DEFAULT_NEAR_RANGE;
        } catch (NumberFormatException notANumber) {
            return DEFAULT_NEAR_RANGE;
        }
    }
}
