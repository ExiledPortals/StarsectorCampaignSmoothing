package marketstagger;

import com.fs.starfarer.api.BaseModPlugin;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorAPI;
import com.fs.starfarer.api.campaign.econ.EconomyAPI;
import org.apache.log4j.Logger;

public class MarketStaggerModPlugin extends BaseModPlugin {

    private static final Logger LOG = Global.getLogger(MarketStaggerModPlugin.class);
    private static final String MOD_ID = "marketStagger";
    private static final String TICKS_PER_CYCLE_SETTING = "marketStaggerTicksPerCycle";
    private static final String PATCH_PLANET_MARKETS_SETTING = "marketStaggerPatchPlanetMarkets";

    private boolean prepatcherRunning;
    private VanillaMarketAdvance vanillaMarketAdvance;

    @Override
    public void onApplicationLoad() {
        prepatcherRunning = PrepatcherDetector.isPrepatcherRunning();
        if (prepatcherRunning) {
            LOG.info("Market Stagger off: StarsectorPrepatcher is running and already schedules market updates");
            return;
        }
        if (ticksPerCycle() <= 1 || !Global.getSettings().getBoolean(PATCH_PLANET_MARKETS_SETTING)) {
            return;
        }
        String modFolder = Global.getSettings().getModManager().getModSpec(MOD_ID).getPath();
        LOG.info("Market Stagger runtime patcher: " + RuntimePatcher.attach(modFolder));
    }

    @Override
    public void onGameLoad(boolean newGame) {
        vanillaMarketAdvance = null;
        if (prepatcherRunning) {
            return;
        }
        int ticksPerCycle = ticksPerCycle();
        if (ticksPerCycle <= 1) {
            LOG.info("Market Stagger off: " + TICKS_PER_CYCLE_SETTING + " is " + ticksPerCycle);
            return;
        }
        String planetMarketPatch = System.getProperty(RuntimePatcher.PLANET_MARKET_PATCH_PROPERTY);
        if (planetMarketPatch != null) {
            LOG.info("Market Stagger planet market patch: " + planetMarketPatch);
        }
        SectorAPI sector = Global.getSector();
        EconomyAPI economy = sector.getEconomy();
        try {
            vanillaMarketAdvance = VanillaMarketAdvance.find(economy);
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOG.warn("Market Stagger off: can't reach the economy's skipMarketAdvance flag on "
                    + economy.getClass().getName(), e);
            return;
        }
        vanillaMarketAdvance.setSkipped(economy, true);
        if (!sector.hasTransientScript(MarketStaggerScript.class)) {
            sector.addTransientScript(new MarketStaggerScript(vanillaMarketAdvance, ticksPerCycle));
        }
        LOG.info("Market Stagger on: each market advances once every " + ticksPerCycle + " campaign ticks");
    }

    @Override
    public void beforeGameSave() {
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

    private static int ticksPerCycle() {
        return Global.getSettings().getInt(TICKS_PER_CYCLE_SETTING);
    }
}
