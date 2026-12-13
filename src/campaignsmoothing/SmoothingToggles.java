package campaignsmoothing;

record SmoothingToggles(boolean marketStagger, boolean planetMarkets, boolean fastForward, boolean distantObjects,
                        boolean distantFleets, boolean commRelay, boolean hoverCheck, boolean profilerHotkey,
                        int profilerKey) {

    static final String MARKET_STAGGER_FIELD = "campaignSmoothing_marketStagger";
    static final String PLANET_MARKETS_FIELD = "campaignSmoothing_planetMarkets";
    static final String FAST_FORWARD_FIELD = "campaignSmoothing_fastForward";
    static final String DISTANT_OBJECTS_FIELD = "campaignSmoothing_distantObjects";
    static final String DISTANT_FLEETS_FIELD = "campaignSmoothing_distantFleets";
    static final String COMM_RELAY_FIELD = "campaignSmoothing_commRelay";
    static final String HOVER_CHECK_FIELD = "campaignSmoothing_hoverCheck";
    static final String PROFILER_HOTKEY_FIELD = "campaignSmoothing_profilerHotkey";
    static final String PROFILER_KEY_FIELD = "campaignSmoothing_profilerKey";

    static SmoothingToggles read(LunaLibSettings lunaLib, boolean profilerHotkeyFallback, int profilerKeyFallback) {
        if (lunaLib == null) {
            return new SmoothingToggles(true, true, true, true, true, true, true, profilerHotkeyFallback,
                    profilerKeyFallback);
        }
        return new SmoothingToggles(
                lunaLib.booleanOr(MARKET_STAGGER_FIELD, true),
                lunaLib.booleanOr(PLANET_MARKETS_FIELD, true),
                lunaLib.booleanOr(FAST_FORWARD_FIELD, true),
                lunaLib.booleanOr(DISTANT_OBJECTS_FIELD, true),
                lunaLib.booleanOr(DISTANT_FLEETS_FIELD, true),
                lunaLib.booleanOr(COMM_RELAY_FIELD, true),
                lunaLib.booleanOr(HOVER_CHECK_FIELD, true),
                lunaLib.booleanOr(PROFILER_HOTKEY_FIELD, profilerHotkeyFallback),
                lunaLib.intOr(PROFILER_KEY_FIELD, profilerKeyFallback));
    }

    String switchedOff() {
        StringBuilder off = new StringBuilder();
        appendIfOff(off, marketStagger, "market stagger");
        appendIfOff(off, planetMarkets, "planet markets");
        appendIfOff(off, fastForward, "fast-forward");
        appendIfOff(off, distantObjects, "distant hyperspace objects");
        appendIfOff(off, distantObjects && distantFleets, "distant hyperspace fleets");
        appendIfOff(off, commRelay, "comm relay range");
        appendIfOff(off, hoverCheck, "hover tooltip check");
        return off.toString();
    }

    private static void appendIfOff(StringBuilder off, boolean on, String feature) {
        if (!on) {
            off.append(off.length() == 0 ? "" : ", ").append(feature);
        }
    }
}
