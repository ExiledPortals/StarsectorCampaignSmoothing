package campaignsmoothing;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.Set;
import org.apache.log4j.Logger;

final class LoadedSaveAccess {

    private static final Logger LOG = Logger.getLogger(LoadedSaveAccess.class);
    private static final String LOADED_SAVE_CLASS = "campaignsmoothing.agent.LoadedSave";
    private static final String SWITCHES_CLASS = "campaignsmoothing.agent.FeatureSwitches";

    private final MethodHandle start;
    private final MethodHandle forgetHeldTime;
    private final MethodHandle copyMarketLists;

    private LoadedSaveAccess(MethodHandle start, MethodHandle forgetHeldTime, MethodHandle copyMarketLists) {
        this.start = start;
        this.forgetHeldTime = forgetHeldTime;
        this.copyMarketLists = copyMarketLists;
    }

    static LoadedSaveAccess find() {
        if (System.getProperty(RuntimePatcher.AGENT_LOADED_PROPERTY) == null) {
            return null;
        }
        try {
            ClassLoader agentLoader = ClassLoader.getSystemClassLoader();
            Class<?> loadedSaveClass = Class.forName(LOADED_SAVE_CLASS, true, agentLoader);
            Class<?> switchesClass = Class.forName(SWITCHES_CLASS, true, agentLoader);
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            return new LoadedSaveAccess(
                    lookup.findStatic(loadedSaveClass, "start",
                            MethodType.methodType(void.class, Set.class, Map.class)),
                    lookup.findStatic(loadedSaveClass, "forgetHeldTime", MethodType.methodType(void.class)),
                    lookup.findStatic(switchesClass, "copyMarketListsWhileMarketsAreStaggered",
                            MethodType.methodType(void.class, boolean.class)));
        } catch (ReflectiveOperationException | LinkageError e) {
            LOG.warn("Campaign Smoothing can't reach its runtime patcher's save handling, so every installed patch "
                    + "stays on and held time isn't reset between saves", e);
            return null;
        }
    }

    void start(SmoothingToggles toggles, Map<String, Float> heldPlanetTimeById) {
        try {
            start.invokeExact(toggles.switchedOffAgentSwitches(), heldPlanetTimeById);
        } catch (Throwable e) {
            LOG.warn("Campaign Smoothing couldn't apply its feature switches and held planet time", e);
        }
    }

    void forgetHeldTime() {
        try {
            forgetHeldTime.invokeExact();
        } catch (Throwable e) {
            LOG.warn("Campaign Smoothing couldn't forget the time held for the last save", e);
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
