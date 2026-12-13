package campaignsmoothing;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.apache.log4j.Logger;

final class FeatureSwitchesAccess {

    private static final Logger LOG = Logger.getLogger(FeatureSwitchesAccess.class);
    private static final String SWITCHES_CLASS = "campaignsmoothing.agent.FeatureSwitches";

    private final MethodHandle applyForLoadedSave;

    private FeatureSwitchesAccess(MethodHandle applyForLoadedSave) {
        this.applyForLoadedSave = applyForLoadedSave;
    }

    static FeatureSwitchesAccess find() {
        if (System.getProperty(RuntimePatcher.AGENT_LOADED_PROPERTY) == null) {
            return null;
        }
        try {
            Class<?> switchesClass = Class.forName(SWITCHES_CLASS, true, ClassLoader.getSystemClassLoader());
            return new FeatureSwitchesAccess(MethodHandles.publicLookup().findStatic(switchesClass,
                    "applyForLoadedSave", MethodType.methodType(void.class, boolean.class, boolean.class,
                            boolean.class, boolean.class, boolean.class, boolean.class)));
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
}
