package campaignsmoothing.agent;

import java.util.Set;

public final class FeatureSwitches {

    public static final String PLANET_MARKETS = "planetMarkets";
    public static final String FAST_FORWARD = "fastForward";
    public static final String DISTANT_OBJECTS = "distantObjects";
    public static final String DISTANT_FLEETS = "distantFleets";
    public static final String COMM_RELAY = "commRelay";
    public static final String HOVER_CHECK = "hoverCheck";

    static boolean planetMarkets = true;
    static boolean fastForward = true;
    static boolean distantObjects = true;
    static boolean distantFleets = true;
    static boolean commRelay = true;
    static boolean hoverCheck = true;
    static boolean marketListsCopied = true;

    private FeatureSwitches() {
    }

    public static void copyMarketListsWhileMarketsAreStaggered(boolean marketsStaggered) {
        marketListsCopied = marketsStaggered;
    }

    public static void applyForLoadedSave(Set<String> switchedOffFeatures) {
        DistantEntityHook.forgetHeldTime();
        FastForwardHook.forgetOwedTime();
        planetMarkets = !switchedOffFeatures.contains(PLANET_MARKETS);
        fastForward = !switchedOffFeatures.contains(FAST_FORWARD);
        distantObjects = !switchedOffFeatures.contains(DISTANT_OBJECTS);
        distantFleets = distantObjects && !switchedOffFeatures.contains(DISTANT_FLEETS);
        commRelay = !switchedOffFeatures.contains(COMM_RELAY);
        hoverCheck = !switchedOffFeatures.contains(HOVER_CHECK);
    }
}
