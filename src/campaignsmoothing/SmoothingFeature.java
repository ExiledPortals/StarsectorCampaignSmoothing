package campaignsmoothing;

enum SmoothingFeature {
    MARKET_STAGGER("campaignSmoothing_marketStagger", null, "market stagger"),
    PLANET_MARKETS("campaignSmoothing_planetMarkets", "planetMarkets", "planet markets"),
    FAST_FORWARD("campaignSmoothing_fastForward", "fastForward", "fast-forward"),
    DISTANT_OBJECTS("campaignSmoothing_distantObjects", "distantObjects", "distant hyperspace objects"),
    DISTANT_FLEETS("campaignSmoothing_distantFleets", "distantFleets", "distant hyperspace fleets"),
    COMM_RELAY("campaignSmoothing_commRelay", "commRelay", "comm relay range"),
    HOVER_CHECK("campaignSmoothing_hoverCheck", "hoverCheck", "hover tooltip check");

    private final String lunaLibField;
    private final String agentSwitch;
    private final String logLabel;

    SmoothingFeature(String lunaLibField, String agentSwitch, String logLabel) {
        this.lunaLibField = lunaLibField;
        this.agentSwitch = agentSwitch;
        this.logLabel = logLabel;
    }

    String lunaLibField() {
        return lunaLibField;
    }

    String agentSwitch() {
        return agentSwitch;
    }

    boolean isSwitchedInTheAgent() {
        return agentSwitch != null;
    }

    String logLabel() {
        return logLabel;
    }
}
