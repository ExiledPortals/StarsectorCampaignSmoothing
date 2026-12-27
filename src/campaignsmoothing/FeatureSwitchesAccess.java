package campaignsmoothing;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.HashSet;
import java.util.Set;
import org.apache.log4j.Logger;

final class FeatureSwitchesAccess {

    private static final Logger LOG = Logger.getLogger(FeatureSwitchesAccess.class);
    private static final String SWITCHES_CLASS = "campaignsmoothing.agent.FeatureSwitches";
    static final String PLANET_MARKETS_FEATURE = "planetMarkets";
    static final String FAST_FORWARD_FEATURE = "fastForward";
    static final String DISTANT_OBJECTS_FEATURE = "distantObjects";
    static final String DISTANT_FLEETS_FEATURE = "distantFleets";
    static final String COMM_RELAY_FEATURE = "commRelay";
    static final String HOVER_CHECK_FEATURE = "hoverCheck";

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
                    lookup.findStatic(switchesClass, "applyForLoadedSave", MethodType.methodType(void.class, Set.class)),
                    lookup.findStatic(switchesClass, "copyMarketListsWhileMarketsAreStaggered",
                            MethodType.methodType(void.class, boolean.class)));
        } catch (ReflectiveOperationException | LinkageError e) {
            LOG.warn("Campaign Smoothing can't reach its feature switches, so every installed patch stays on", e);
            return null;
        }
    }

    void apply(SmoothingToggles toggles) {
        try {
            applyForLoadedSave.invokeExact(switchedOffFeatures(toggles));
        } catch (Throwable e) {
            LOG.warn("Campaign Smoothing couldn't apply its feature switches", e);
        }
    }

    private static Set<String> switchedOffFeatures(SmoothingToggles toggles) {
        Set<String> switchedOff = new HashSet<>();
        addIfOff(switchedOff, toggles.planetMarkets(), PLANET_MARKETS_FEATURE);
        addIfOff(switchedOff, toggles.fastForward(), FAST_FORWARD_FEATURE);
        addIfOff(switchedOff, toggles.distantObjects(), DISTANT_OBJECTS_FEATURE);
        addIfOff(switchedOff, toggles.distantFleets(), DISTANT_FLEETS_FEATURE);
        addIfOff(switchedOff, toggles.commRelay(), COMM_RELAY_FEATURE);
        addIfOff(switchedOff, toggles.hoverCheck(), HOVER_CHECK_FEATURE);
        return switchedOff;
    }

    private static void addIfOff(Set<String> switchedOff, boolean on, String feature) {
        if (!on) {
            switchedOff.add(feature);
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
