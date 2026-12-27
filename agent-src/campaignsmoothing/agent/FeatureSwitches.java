package campaignsmoothing.agent;

public final class FeatureSwitches {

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

    public static void applyForLoadedSave(boolean planetMarketsOn, boolean fastForwardOn, boolean distantObjectsOn,
                                          boolean distantFleetsOn, boolean commRelayOn, boolean hoverCheckOn) {
        PlanetMarketHook.forgetHeldTime();
        DistantEntityHook.forgetHeldTime();
        FastForwardHook.forgetOwedTime();
        planetMarkets = planetMarketsOn;
        fastForward = fastForwardOn;
        distantObjects = distantObjectsOn;
        distantFleets = distantObjectsOn && distantFleetsOn;
        commRelay = commRelayOn;
        hoverCheck = hoverCheckOn;
    }
}
