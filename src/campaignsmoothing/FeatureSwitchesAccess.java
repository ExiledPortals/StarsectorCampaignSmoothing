package campaignsmoothing;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.apache.log4j.Logger;

final class FeatureSwitchesAccess {

    private static final Logger LOG = Logger.getLogger(FeatureSwitchesAccess.class);
    private static final String SWITCHES_CLASS = "campaignsmoothing.agent.FeatureSwitches";

    private final MethodHandle applyForLoadedSave;
    private final MethodHandle copyMarketLists;

    private FeatureSwitchesAccess(MethodHandle applyForLoadedSave, MethodHandle copyMarketLists) {
        this.applyForLoadedSave = applyForLoadedSave;
        this.copyMarketLists = copyMarketLists;
    }

    static FeatureSwitchesAccess find() {
        if (System.getProperty(RuntimePatcher.AGENT_LOADED_PROPERTY) == null) {
            return null;
        }
        try {
            Class<?> switchesClass = Class.forName(SWITCHES_CLASS, true, ClassLoader.getSystemClassLoader());
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            return new FeatureSwitchesAccess(
                    lookup.findStatic(switchesClass, "applyForLoadedSave", MethodType.methodType(void.class,
                            boolean.class, boolean.class, boolean.class, boolean.class, boolean.class, boolean.class)),
                    lookup.findStatic(switchesClass, "copyMarketListsWhileMarketsAreStaggered",
                            MethodType.methodType(void.class, boolean.class)));
        } catch (ReflectiveOperationException | LinkageError e) {
            LOG.warn("Campaign Smoothing can't reach its feature switches, so every installed patch stays on", e);
            return null;
        }
    }

    void apply(SmoothingToggles toggles) {
        try {
            applyForLoadedSave.invokeExact(toggles.planetMarkets(), toggles.fastForward(), toggles.distantObjects(),
                    toggles.distantFleets(), toggles.commRelay(), toggles.hoverCheck());
        } catch (Throwable e) {
            LOG.warn("Campaign Smoothing couldn't apply its feature switches", e);
        }
    }

    void copyMarketListsWhileMarketsAreStaggered(boolean marketsStaggered) {
        try {
            copyMarketLists.invokeExact(marketsStaggered);
        } catch (Throwable e) {
            LOG.warn("Campaign Smoothing couldn't switch its market list copies", e);
        }
    }
}
