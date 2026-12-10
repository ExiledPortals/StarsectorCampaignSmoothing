package campaignsmoothing.agent;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.JumpPointAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.NascentGravityWellAPI;
import com.fs.starfarer.api.campaign.OrbitAPI;
import com.fs.starfarer.api.campaign.SectorAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.ai.CampaignFleetAIAPI;
import com.fs.starfarer.campaign.fleet.LogisticsModule;
import java.util.Arrays;
import org.lwjgl.util.vector.Vector2f;

public final class DistantEntityHook {

    public static final String STEPS_PER_UPDATE_PROPERTY = "campaignsmoothing.distantEntities.stepsPerUpdate";
    public static final String NEAR_RANGE_PROPERTY = "campaignsmoothing.distantEntities.nearRange";
    public static final String INCLUDE_FLEETS_PROPERTY = "campaignsmoothing.distantEntities.includeFleets";

    static final float SKIPPED = -1f;
    private static final float DEFAULT_NEAR_RANGE = 5000f;

    private static final int STEPS_PER_UPDATE = Math.max(1, Integer.getInteger(STEPS_PER_UPDATE_PROPERTY, 1));
    private static final float NEAR_RANGE = parseNearRange(System.getProperty(NEAR_RANGE_PROPERTY));
    private static final float[] PENDING_AMOUNT_BY_SLOT = new float[STEPS_PER_UPDATE];
    private static final ClassValue<Boolean> STAGGERED_TYPE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return JumpPointAPI.class.isAssignableFrom(type) || NascentGravityWellAPI.class.isAssignableFrom(type);
        }
    };

    private static long stepIndex;
    private static boolean staggering;
    private static int dueSlot;
    private static float stepAmount;
    private static float dueAmount;
    private static float playerX;
    private static float playerY;
    private static float lastEntityAmount;

    private DistantEntityHook() {
    }

    public static void beginLocationStep(LocationAPI location, float amount) {
        staggering = false;
        if (STEPS_PER_UPDATE <= 1) {
            return;
        }
        SectorAPI sector = Global.getSector();
        if (sector == null || location == null || location != sector.getHyperspace() || sector.isPaused()) {
            return;
        }
        CampaignFleetAPI player = sector.getPlayerFleet();
        Vector2f playerLocation = player == null ? null : player.getLocation();
        if (!(amount > 0f) || playerLocation == null || sector.isInFastAdvance()
                || location != sector.getCurrentLocation() || player.getContainingLocation() != location) {
            Arrays.fill(PENDING_AMOUNT_BY_SLOT, 0f);
            return;
        }
        for (int slot = 0; slot < STEPS_PER_UPDATE; slot++) {
            PENDING_AMOUNT_BY_SLOT[slot] += amount;
        }
        dueSlot = (int) (stepIndex++ % STEPS_PER_UPDATE);
        dueAmount = PENDING_AMOUNT_BY_SLOT[dueSlot];
        PENDING_AMOUNT_BY_SLOT[dueSlot] = 0f;
        stepAmount = amount;
        playerX = playerLocation.x;
        playerY = playerLocation.y;
        staggering = true;
    }

    public static void advanceEntity(SectorEntityToken entity, float amount) {
        lastEntityAmount = staggering && STAGGERED_TYPE.get(entity.getClass()) ? amountFor(entity, amount) : amount;
        if (lastEntityAmount != SKIPPED) {
            entity.advance(lastEntityAmount);
        }
    }

    public static void advanceOrbit(OrbitAPI orbit, float amount) {
        if (lastEntityAmount != SKIPPED) {
            orbit.advance(lastEntityAmount);
        }
    }

    public static void advanceFleetAi(CampaignFleetAIAPI ai, float amount, CampaignFleetAPI fleet) {
        float fleetAmount = fleetAmountFor(fleet, amount);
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
        float fleetAmount = fleetAmountFor(fleet, stepAmount);
        if (fleetAmount == SKIPPED) {
            return SKIPPED;
        }
        return fleetAmount == stepAmount ? days : days * (fleetAmount / stepAmount);
    }

    static float fleetAmountFor(CampaignFleetAPI fleet, float amount) {
        if (!staggering || fleet.isPlayerFleet() || fleet.getBattle() != null || fleet.wasSlowMoving()
                || fleet.getContainingLocation() != Global.getSector().getCurrentLocation()) {
            return amount;
        }
        return amountFor(fleet, amount);
    }

    static float amountFor(SectorEntityToken entity, float amount) {
        if (!staggering) {
            return amount;
        }
        Vector2f entityLocation = entity.getLocation();
        if (entityLocation == null) {
            return amount;
        }
        float dx = entityLocation.x - playerX;
        float dy = entityLocation.y - playerY;
        float nearReach = NEAR_RANGE + Math.max(0f, entity.getRadius());
        if (dx * dx + dy * dy <= nearReach * nearReach) {
            return amount;
        }
        int slot = (System.identityHashCode(entity) & Integer.MAX_VALUE) % STEPS_PER_UPDATE;
        return slot == dueSlot ? dueAmount : SKIPPED;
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
