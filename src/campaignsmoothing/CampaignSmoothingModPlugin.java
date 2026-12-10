package campaignsmoothing;

import com.fs.starfarer.api.BaseModPlugin;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorAPI;
import com.fs.starfarer.api.campaign.econ.EconomyAPI;
import org.apache.log4j.Logger;

public class CampaignSmoothingModPlugin extends BaseModPlugin {

    private static final Logger LOG = Global.getLogger(CampaignSmoothingModPlugin.class);
    private static final String MOD_ID = "campaignSmoothing";
    private static final String OLD_MOD_ID = "marketStagger";
    private static final String TICKS_PER_CYCLE_SETTING = "campaignSmoothingTicksPerCycle";
    private static final String PATCH_PLANET_MARKETS_SETTING = "campaignSmoothingPatchPlanetMarkets";
    private static final String FAST_FORWARD_MAX_STEP_SETTING = "campaignSmoothingFastForwardMaxStepSeconds";
    private static final String FAST_FORWARD_MAX_SPEED_LOSS_SETTING = "campaignSmoothingFastForwardMaxSpeedLoss";
    private static final String DISTANT_STEPS_SETTING = "campaignSmoothingDistantStepsPerUpdate";
    private static final String DISTANT_RANGE_SETTING = "campaignSmoothingDistantRange";
    private static final String DISTANT_FLEETS_SETTING = "campaignSmoothingDistantFleets";
    private static final String COMM_RELAY_CACHE_SETTING = "campaignSmoothingCacheCommRelay";
    private static final String FAST_HOVER_CHECK_SETTING = "campaignSmoothingFastHoverCheck";
    private static final String SKIP_EMPTY_HULL_MOD_UPDATES_SETTING = "campaignSmoothingSkipEmptyHullModUpdates";
    private static final int DEFAULT_TICKS_PER_CYCLE = 8;
    private static final float DEFAULT_FAST_FORWARD_MAX_STEP = 0.0333f;
    private static final float DEFAULT_FAST_FORWARD_MAX_SPEED_LOSS = 0.05f;
    private static final int DEFAULT_DISTANT_STEPS = 8;
    private static final float DEFAULT_DISTANT_RANGE = 5000f;

    private boolean standingDown;
    private VanillaMarketAdvance vanillaMarketAdvance;
    private PlanetMarketHookAccess planetMarketHook;

    @Override
    public void onApplicationLoad() {
        if (PrepatcherDetector.isPrepatcherRunning()) {
            LOG.info("Campaign Smoothing off: StarsectorPrepatcher is running and already schedules market updates");
            standingDown = true;
            return;
        }
        if (Global.getSettings().getModManager().isModEnabled(OLD_MOD_ID)) {
            LOG.warn("Campaign Smoothing off: Market Stagger, its old version, is still enabled. "
                    + "Delete the Market Stagger folder from your mods folder");
            standingDown = true;
            return;
        }
        int ticksPerCycle = ticksPerCycle();
        boolean patchPlanetMarkets = ticksPerCycle > 1 && ModSettings.booleanOr(PATCH_PLANET_MARKETS_SETTING, true);
        float fastForwardMaxStep = ModSettings.floatOr(FAST_FORWARD_MAX_STEP_SETTING, DEFAULT_FAST_FORWARD_MAX_STEP);
        int distantStepsPerUpdate = ModSettings.intOr(DISTANT_STEPS_SETTING, DEFAULT_DISTANT_STEPS);
        boolean cacheCommRelay = ModSettings.booleanOr(COMM_RELAY_CACHE_SETTING, true);
        boolean fastHoverCheck = ModSettings.booleanOr(FAST_HOVER_CHECK_SETTING, true);
        boolean skipEmptyHullModUpdates = ModSettings.booleanOr(SKIP_EMPTY_HULL_MOD_UPDATES_SETTING, true);
        if (!patchPlanetMarkets && fastForwardMaxStep <= 0f && distantStepsPerUpdate <= 1 && !cacheCommRelay
                && !fastHoverCheck && !skipEmptyHullModUpdates) {
            return;
        }
        if (!AttachSupport.isAvailable()) {
            LOG.info("Campaign Smoothing runtime patcher off: this game's Java runtime has no attach support, "
                    + "so the campaign runs as in vanilla");
            return;
        }
        if (patchPlanetMarkets) {
            System.setProperty(PlanetMarketHookAccess.TICKS_PER_CYCLE_PROPERTY, Integer.toString(ticksPerCycle));
        }
        if (fastForwardMaxStep > 0f) {
            System.setProperty(RuntimePatcher.FAST_FORWARD_MAX_STEP_PROPERTY, Float.toString(fastForwardMaxStep));
            System.setProperty(RuntimePatcher.FAST_FORWARD_MAX_SPEED_LOSS_PROPERTY,
                    Float.toString(
                    ModSettings.floatOr(FAST_FORWARD_MAX_SPEED_LOSS_SETTING, DEFAULT_FAST_FORWARD_MAX_SPEED_LOSS)));
        }
        if (distantStepsPerUpdate > 1) {
            System.setProperty(RuntimePatcher.DISTANT_ENTITY_STEPS_PROPERTY, Integer.toString(distantStepsPerUpdate));
            System.setProperty(RuntimePatcher.DISTANT_ENTITY_RANGE_PROPERTY,
                    Float.toString(ModSettings.floatOr(DISTANT_RANGE_SETTING, DEFAULT_DISTANT_RANGE)));
            System.setProperty(RuntimePatcher.DISTANT_ENTITY_FLEETS_PROPERTY,
                    Boolean.toString(ModSettings.booleanOr(DISTANT_FLEETS_SETTING, true)));
        }
        if (cacheCommRelay) {
            System.setProperty(RuntimePatcher.COMM_RELAY_CACHE_PROPERTY, "true");
        }
        if (fastHoverCheck) {
            System.setProperty(RuntimePatcher.HOVER_CHECK_NEAR_CURSOR_PROPERTY, "true");
        }
        if (skipEmptyHullModUpdates) {
            System.setProperty(RuntimePatcher.HULL_MOD_UPDATE_SKIP_EMPTY_PROPERTY, "true");
        }
        String modFolder = Global.getSettings().getModManager().getModSpec(MOD_ID).getPath();
        LOG.info("Campaign Smoothing runtime patcher: " + RuntimePatcher.attach(modFolder));
        planetMarketHook = PlanetMarketHookAccess.findIfPatched();
    }

    @Override
    public void onGameLoad(boolean newGame) {
        vanillaMarketAdvance = null;
        if (planetMarketHook != null) {
            planetMarketHook.forgetHeldTime();
        }
        if (standingDown) {
            return;
        }
        logPatchStatus("planet market patch", RuntimePatcher.PLANET_MARKET_PATCH_PROPERTY);
        logPatchStatus("fast-forward patch", RuntimePatcher.FAST_FORWARD_PATCH_PROPERTY);
        logPatchStatus("hover tooltip patch", RuntimePatcher.HOVER_CHECK_PATCH_PROPERTY);
        int ticksPerCycle = ticksPerCycle();
        if (ticksPerCycle <= 1) {
            LOG.info("Campaign Smoothing off: " + TICKS_PER_CYCLE_SETTING + " is " + ticksPerCycle);
            return;
        }
        SectorAPI sector = Global.getSector();
        EconomyAPI economy = sector.getEconomy();
        try {
            vanillaMarketAdvance = VanillaMarketAdvance.find(economy);
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOG.warn("Campaign Smoothing off: can't reach the economy's skipMarketAdvance flag on "
                    + economy.getClass().getName(), e);
            return;
        }
        vanillaMarketAdvance.setSkipped(economy, true);
        if (!sector.hasTransientScript(MarketStaggerScript.class)) {
            sector.addTransientScript(new MarketStaggerScript(vanillaMarketAdvance, ticksPerCycle));
        }
        LOG.info("Campaign Smoothing on: each market advances once every " + ticksPerCycle + " campaign ticks");
    }

    @Override
    public void beforeGameSave() {
        if (planetMarketHook != null) {
            planetMarketHook.advanceHeldTime();
        }
        if (vanillaMarketAdvance != null) {
            vanillaMarketAdvance.setSkipped(Global.getSector().getEconomy(), false);
        }
    }

    @Override
    public void afterGameSave() {
        if (vanillaMarketAdvance != null) {
            vanillaMarketAdvance.setSkipped(Global.getSector().getEconomy(), true);
        }
    }

    @Override
    public void onGameSaveFailed() {
        afterGameSave();
    }

    private static void logPatchStatus(String patchName, String statusProperty) {
        String status = System.getProperty(statusProperty);
        if (status != null) {
            LOG.info("Campaign Smoothing " + patchName + ": " + status);
        }
    }

    private static int ticksPerCycle() {
        return ModSettings.intOr(TICKS_PER_CYCLE_SETTING, DEFAULT_TICKS_PER_CYCLE);
    }
}
