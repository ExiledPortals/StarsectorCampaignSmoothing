package campaignsmoothing.agent;

import java.util.Map;
import java.util.Set;

public final class LoadedSave {

    private LoadedSave() {
    }

    public static void start(Set<String> switchedOffFeatures, Map<String, Float> heldPlanetTimeById) {
        forgetHeldTime();
        FeatureSwitches.apply(switchedOffFeatures);
        PlanetMarketHook.restoreHeldTime(heldPlanetTimeById);
    }

    public static void forgetHeldTime() {
        DistantEntityHook.forgetHeldTime();
        FastForwardHook.forgetOwedTime();
        PlanetMarketHook.forgetHeldTime();
    }
}
