package campaignsmoothing;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.HashMap;
import java.util.Map;
import org.apache.log4j.Logger;

final class PlanetMarketHookAccess {

    private static final Logger LOG = Logger.getLogger(PlanetMarketHookAccess.class);
    private static final String HOOK_CLASS = "campaignsmoothing.agent.PlanetMarketHook";
    private static final String PATCHED_STATUS_PREFIX = "patched";

    private final MethodHandle heldTimeByPlanetId;

    private PlanetMarketHookAccess(MethodHandle heldTimeByPlanetId) {
        this.heldTimeByPlanetId = heldTimeByPlanetId;
    }

    static PlanetMarketHookAccess findIfPatched() {
        String patchStatus = System.getProperty(RuntimePatcher.PLANET_MARKET_PATCH_PROPERTY, "");
        if (!patchStatus.startsWith(PATCHED_STATUS_PREFIX)) {
            return null;
        }
        try {
            Class<?> hookClass = Class.forName(HOOK_CLASS, true, ClassLoader.getSystemClassLoader());
            return new PlanetMarketHookAccess(MethodHandles.publicLookup().findStatic(hookClass, "heldTimeByPlanetId",
                    MethodType.methodType(Map.class)));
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
}
