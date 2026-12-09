package campaignsmoothing;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.apache.log4j.Logger;

final class PlanetMarketHookAccess {

    static final String TICKS_PER_CYCLE_PROPERTY = "campaignsmoothing.planetMarkets.ticksPerCycle";

    private static final Logger LOG = Logger.getLogger(PlanetMarketHookAccess.class);
    private static final String HOOK_CLASS = "campaignsmoothing.agent.PlanetMarketHook";
    private static final String PATCHED_STATUS_PREFIX = "patched";

    private final MethodHandle advanceHeldTime;
    private final MethodHandle forgetHeldTime;

    private PlanetMarketHookAccess(MethodHandle advanceHeldTime, MethodHandle forgetHeldTime) {
        this.advanceHeldTime = advanceHeldTime;
        this.forgetHeldTime = forgetHeldTime;
    }

    static PlanetMarketHookAccess findIfPatched() {
        String patchStatus = System.getProperty(RuntimePatcher.PLANET_MARKET_PATCH_PROPERTY, "");
        if (!patchStatus.startsWith(PATCHED_STATUS_PREFIX)) {
            return null;
        }
        try {
            Class<?> hookClass = Class.forName(HOOK_CLASS, true, ClassLoader.getSystemClassLoader());
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            MethodType noArguments = MethodType.methodType(void.class);
            return new PlanetMarketHookAccess(
                    lookup.findStatic(hookClass, "advanceHeldTime", noArguments),
                    lookup.findStatic(hookClass, "forgetHeldTime", noArguments));
        } catch (ReflectiveOperationException | LinkageError e) {
            LOG.warn("Campaign Smoothing can't reach its planet market hook, so held planet time isn't handed over"
                    + " before saves", e);
            return null;
        }
    }

    void advanceHeldTime() {
        invoke(advanceHeldTime, "hand held time to planet markets");
    }

    void forgetHeldTime() {
        invoke(forgetHeldTime, "forget held planet market time");
    }

    private static void invoke(MethodHandle hookMethod, String action) {
        try {
            hookMethod.invokeExact();
        } catch (Throwable e) {
            LOG.warn("Campaign Smoothing couldn't " + action, e);
        }
    }
}
