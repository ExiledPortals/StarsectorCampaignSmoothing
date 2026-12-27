package campaignsmoothing;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.HashMap;
import java.util.Map;
import org.apache.log4j.Logger;

final class PlanetMarketHookAccess {

    static final String TICKS_PER_CYCLE_PROPERTY = "campaignsmoothing.planetMarkets.ticksPerCycle";

    private static final Logger LOG = Logger.getLogger(PlanetMarketHookAccess.class);
    private static final String HOOK_CLASS = "campaignsmoothing.agent.PlanetMarketHook";
    private static final String PATCHED_STATUS_PREFIX = "patched";

    private final MethodHandle heldTimeByPlanetId;
    private final MethodHandle restoreHeldTime;

    private PlanetMarketHookAccess(MethodHandle heldTimeByPlanetId, MethodHandle restoreHeldTime) {
        this.heldTimeByPlanetId = heldTimeByPlanetId;
        this.restoreHeldTime = restoreHeldTime;
    }

    static PlanetMarketHookAccess findIfPatched() {
        String patchStatus = System.getProperty(RuntimePatcher.PLANET_MARKET_PATCH_PROPERTY, "");
        if (!patchStatus.startsWith(PATCHED_STATUS_PREFIX)) {
            return null;
        }
        try {
            Class<?> hookClass = Class.forName(HOOK_CLASS, true, ClassLoader.getSystemClassLoader());
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            return new PlanetMarketHookAccess(
                    lookup.findStatic(hookClass, "heldTimeByPlanetId", MethodType.methodType(Map.class)),
                    lookup.findStatic(hookClass, "restoreHeldTime", MethodType.methodType(void.class, Map.class)));
        } catch (ReflectiveOperationException | LinkageError e) {
            LOG.warn("Campaign Smoothing can't reach its planet market hook, so held planet time isn't kept in saves",
                    e);
            return null;
        }
    }

    Map<String, Float> heldTimeByPlanetId() {
        try {
            Map<?, ?> heldTime = (Map<?, ?>) heldTimeByPlanetId.invokeExact();
            return SavedHeldTime.secondsById(heldTime);
        } catch (Throwable e) {
            LOG.warn("Campaign Smoothing couldn't read the time held for planet markets", e);
            return new HashMap<>();
        }
    }

    void restoreHeldTime(Map<String, Float> heldTimeByPlanetId) {
        try {
            restoreHeldTime.invokeExact(heldTimeByPlanetId);
        } catch (Throwable e) {
            LOG.warn("Campaign Smoothing couldn't restore the time held for planet markets", e);
        }
    }
}
