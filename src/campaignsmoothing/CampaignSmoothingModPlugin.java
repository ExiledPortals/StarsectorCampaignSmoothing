package campaignsmoothing;

import com.fs.starfarer.api.BaseModPlugin;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorAPI;
import com.fs.starfarer.api.campaign.econ.EconomyAPI;
import java.util.Map;
import org.apache.log4j.Logger;
import org.lwjgl.input.Keyboard;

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
    private static final String PROFILER_HOTKEY_SETTING = "campaignSmoothingProfilerHotkey";
    private static final String PROFILER_KEY_SETTING = "campaignSmoothingProfilerKey";
    private static final String PROFILES_FOLDER_NAME = "profiles";
    private static final int DEFAULT_TICKS_PER_CYCLE = 8;
    private static final float DEFAULT_FAST_FORWARD_MAX_STEP = 0.0333f;
    private static final float DEFAULT_FAST_FORWARD_MAX_SPEED_LOSS = 0.05f;
    private static final int DEFAULT_DISTANT_STEPS = 8;
    private static final float DEFAULT_DISTANT_RANGE = 5000f;
    private static final int DEFAULT_PROFILER_KEY = Keyboard.KEY_F12;

    private boolean standingDown;
    private VanillaMarketAdvance vanillaMarketAdvance;
    private MarketStaggerScript marketStagger;
    private HeldMarketTimeDelivery heldMarketTimeDelivery;
    private boolean patcherHooksFound;
    private PlanetMarketHookAccess planetMarketHook;
    private ProfilerAccess profiler;
    private LoadedSaveAccess loadedSave;
    private LunaLibSettings lunaLib;

    @Override
    public void onApplicationLoad() {
        if (Global.getSettings().getModManager().isModEnabled(OLD_MOD_ID)) {
            LOG.warn("Campaign Smoothing off: Market Stagger, its old version, is still enabled. "
                    + "Delete the Market Stagger folder from your mods folder");
            standingDown = true;
            return;
        }
        attachPatcherOnce();
        lunaLib = LunaLibSettings.findIfEnabled(MOD_ID);
    }

    @Override
    public void onGameLoad(boolean newGame) {
        vanillaMarketAdvance = null;
        marketStagger = null;
        heldMarketTimeDelivery = null;
        if (standingDown) {
            return;
        }
        attachPatcherOnce();
        findPatcherHooksOnce();
        SmoothingToggles toggles = SmoothingToggles.read(lunaLib, ModSettings.booleanOr(PROFILER_HOTKEY_SETTING, true),
                ModSettings.intOr(PROFILER_KEY_SETTING, DEFAULT_PROFILER_KEY));
        startLoadedSave(toggles, SavedHeldTime.takePlanetMarketTime());
        addProfilerHotkey(toggles);
        boolean prepatcherSchedulesMarkets = PrepatcherDetector.isPrepatcherSchedulingMarkets();
        logPatchStatuses(prepatcherSchedulesMarkets);
        boolean marketsStaggered = prepatcherSchedulesMarkets || startMarketStagger(toggles);
        if (loadedSave != null) {
            loadedSave.copyMarketListsWhileMarketsAreStaggered(marketsStaggered);
        }
        handBackSavedMarketTime(SavedHeldTime.takeMarketTime());
    }

    @Override
    public void onNewGame() {
        if (loadedSave != null) {
            loadedSave.forgetHeldTime();
        }
    }

    private void startLoadedSave(SmoothingToggles toggles, Map<String, Float> heldPlanetTimeById) {
        if (loadedSave != null) {
            loadedSave.start(toggles, heldPlanetTimeById);
        }
        if (!toggles.switchedOffFeatures().isEmpty()) {
            LOG.info("Campaign Smoothing features switched off in its settings for this save: "
                    + toggles.switchedOffLabels());
        }
    }

    private static void logPatchStatuses(boolean prepatcherSchedulesMarkets) {
        if (prepatcherSchedulesMarkets) {
            LOG.info("Campaign Smoothing market updates off: StarsectorPrepatcher's market scheduler already spreads "
                    + "them out. The other Campaign Smoothing patches stay on");
        } else {
            logPatchStatus("planet market patch", RuntimePatcher.PLANET_MARKET_PATCH_PROPERTY);
        }
        logPatchStatus("market list patch", RuntimePatcher.MARKET_LIST_PATCH_PROPERTY);
        logPatchStatus("fast-forward patch", RuntimePatcher.FAST_FORWARD_PATCH_PROPERTY);
        logPatchStatus("hover tooltip patch", RuntimePatcher.HOVER_CHECK_PATCH_PROPERTY);
    }

    private void handBackSavedMarketTime(Map<String, Float> savedMarketTime) {
        if (marketStagger != null) {
            marketStagger.restoreHeldTime(savedMarketTime);
        } else if (!savedMarketTime.isEmpty()) {
            heldMarketTimeDelivery = new HeldMarketTimeDelivery(savedMarketTime);
            Global.getSector().addTransientScript(heldMarketTimeDelivery);
        }
    }

    private boolean startMarketStagger(SmoothingToggles toggles) {
        if (!toggles.isOn(SmoothingFeature.MARKET_STAGGER)) {
            return false;
        }
        int ticksPerCycle = ticksPerCycle();
        if (ticksPerCycle <= 1) {
            LOG.info("Campaign Smoothing off: " + TICKS_PER_CYCLE_SETTING + " is " + ticksPerCycle);
            return false;
        }
        SectorAPI sector = Global.getSector();
        EconomyAPI economy = sector.getEconomy();
        try {
            vanillaMarketAdvance = VanillaMarketAdvance.find(economy);
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOG.warn("Campaign Smoothing off: can't reach the economy's skipMarketAdvance flag on "
                    + economy.getClass().getName(), e);
            return false;
        }
        vanillaMarketAdvance.setSkipped(economy, true);
        if (!sector.hasTransientScript(MarketStaggerScript.class)) {
            marketStagger = new MarketStaggerScript(vanillaMarketAdvance, ticksPerCycle);
            sector.addTransientScript(marketStagger);
        }
        LOG.info("Campaign Smoothing on: each market advances once every " + ticksPerCycle + " campaign ticks");
        return true;
    }

    @Override
    public void beforeGameSave() {
        try {
            SavedHeldTime.store(heldMarketTime(), heldPlanetMarketTimeOfThisSave());
        } catch (RuntimeException storeFailure) {
            LOG.warn("Campaign Smoothing couldn't keep the time markets are holding in this save", storeFailure);
        }
        if (vanillaMarketAdvance != null) {
            vanillaMarketAdvance.setSkipped(Global.getSector().getEconomy(), false);
        }
    }

    @Override
    public void afterGameSave() {
        SavedHeldTime.remove();
        if (vanillaMarketAdvance != null) {
            vanillaMarketAdvance.setSkipped(Global.getSector().getEconomy(), true);
        }
    }

    @Override
    public void onGameSaveFailed() {
        afterGameSave();
    }

    private Map<String, Float> heldPlanetMarketTimeOfThisSave() {
        boolean heldTimeIsResetOnLoad = loadedSave != null;
        return planetMarketHook == null || !heldTimeIsResetOnLoad ? Map.of() : planetMarketHook.heldTimeByPlanetId();
    }

    private Map<String, Float> heldMarketTime() {
        if (marketStagger != null) {
            return marketStagger.heldTimeByMarketId();
        }
        return heldMarketTimeDelivery == null ? Map.of() : heldMarketTimeDelivery.heldTimeByMarketId();
    }

    private void attachPatcherOnce() {
        if (RuntimePatcher.attachTriedInThisProcess() || !configurePatcher()) {
            return;
        }
        String modFolder = Global.getSettings().getModManager().getModSpec(MOD_ID).getPath();
        LOG.info("Campaign Smoothing runtime patcher: " + RuntimePatcher.attach(modFolder));
    }

    private static boolean configurePatcher() {
        int ticksPerCycle = ticksPerCycle();
        float fastForwardMaxStep = ModSettings.floatOr(FAST_FORWARD_MAX_STEP_SETTING, DEFAULT_FAST_FORWARD_MAX_STEP);
        int distantStepsPerUpdate = ModSettings.intOr(DISTANT_STEPS_SETTING, DEFAULT_DISTANT_STEPS);
        boolean cacheCommRelay = ModSettings.booleanOr(COMM_RELAY_CACHE_SETTING, true);
        boolean fastHoverCheck = ModSettings.booleanOr(FAST_HOVER_CHECK_SETTING, true);
        boolean profilerHotkey = ModSettings.booleanOr(PROFILER_HOTKEY_SETTING, true);
        if (ticksPerCycle <= 1 && fastForwardMaxStep <= 0f && distantStepsPerUpdate <= 1 && !cacheCommRelay
                && !fastHoverCheck && !profilerHotkey) {
            return false;
        }
        configureMarketPatches(ticksPerCycle);
        configureFastForwardPatch(fastForwardMaxStep);
        configureDistantEntityPatch(distantStepsPerUpdate);
        switchOnIf(cacheCommRelay, RuntimePatcher.COMM_RELAY_CACHE_PROPERTY);
        switchOnIf(fastHoverCheck, RuntimePatcher.HOVER_CHECK_NEAR_CURSOR_PROPERTY);
        return true;
    }

    private static void configureMarketPatches(int ticksPerCycle) {
        if (ticksPerCycle <= 1) {
            return;
        }
        System.setProperty(RuntimePatcher.MARKET_LIST_COPY_PROPERTY, "true");
        if (ModSettings.booleanOr(PATCH_PLANET_MARKETS_SETTING, true)) {
            System.setProperty(RuntimePatcher.PLANET_MARKET_TICKS_PER_CYCLE_PROPERTY,
                    Integer.toString(ticksPerCycle));
        }
    }

    private static void configureFastForwardPatch(float fastForwardMaxStep) {
        if (fastForwardMaxStep <= 0f) {
            return;
        }
        float maxSpeedLoss = ModSettings.floatOr(FAST_FORWARD_MAX_SPEED_LOSS_SETTING, DEFAULT_FAST_FORWARD_MAX_SPEED_LOSS);
        System.setProperty(RuntimePatcher.FAST_FORWARD_MAX_STEP_PROPERTY, Float.toString(fastForwardMaxStep));
        System.setProperty(RuntimePatcher.FAST_FORWARD_MAX_SPEED_LOSS_PROPERTY, Float.toString(maxSpeedLoss));
    }

    private static void configureDistantEntityPatch(int distantStepsPerUpdate) {
        if (distantStepsPerUpdate <= 1) {
            return;
        }
        float nearRange = ModSettings.floatOr(DISTANT_RANGE_SETTING, DEFAULT_DISTANT_RANGE);
        boolean includeFleets = ModSettings.booleanOr(DISTANT_FLEETS_SETTING, true);
        System.setProperty(RuntimePatcher.DISTANT_ENTITY_STEPS_PROPERTY, Integer.toString(distantStepsPerUpdate));
        System.setProperty(RuntimePatcher.DISTANT_ENTITY_RANGE_PROPERTY, Float.toString(nearRange));
        System.setProperty(RuntimePatcher.DISTANT_ENTITY_FLEETS_PROPERTY, Boolean.toString(includeFleets));
    }

    private static void switchOnIf(boolean wanted, String property) {
        if (wanted) {
            System.setProperty(property, "true");
        }
    }

    private void findPatcherHooksOnce() {
        if (patcherHooksFound) {
            return;
        }
        planetMarketHook = PlanetMarketHookAccess.findIfPatched();
        loadedSave = LoadedSaveAccess.find();
        profiler = ProfilerAccess.find();
        patcherHooksFound = true;
    }

    private void addProfilerHotkey(SmoothingToggles toggles) {
        SectorAPI sector = Global.getSector();
        if (profiler == null || sector.hasTransientScript(ProfilerHotkeyScript.class)) {
            return;
        }
        String profilesFolder = Global.getSettings().getModManager().getModSpec(MOD_ID).getPath()
                + System.getProperty("file.separator") + PROFILES_FOLDER_NAME;
        int hotkey = toggles.profilerHotkey() ? toggles.profilerKey() : ProfilerHotkeyScript.NO_HOTKEY;
        sector.addTransientScript(new ProfilerHotkeyScript(profiler, hotkey, profilesFolder));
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
