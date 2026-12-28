package campaignsmoothing;

import org.apache.log4j.Logger;

public final class RuntimePatcher {

    public static final String AGENT_LOADED_PROPERTY = "campaignsmoothing.agent.loaded";
    public static final String PLANET_MARKET_PATCH_PROPERTY = "campaignsmoothing.agent.planetMarkets";
    public static final String PLANET_MARKET_TICKS_PER_CYCLE_PROPERTY = "campaignsmoothing.planetMarkets.ticksPerCycle";
    public static final String MARKET_LIST_PATCH_PROPERTY = "campaignsmoothing.agent.marketLists";
    public static final String MARKET_LIST_COPY_PROPERTY = "campaignsmoothing.marketLists.copy";
    public static final String FAST_FORWARD_PATCH_PROPERTY = "campaignsmoothing.agent.fastForward";
    public static final String FAST_FORWARD_MAX_STEP_PROPERTY = "campaignsmoothing.fastForward.maxStepSeconds";
    public static final String FAST_FORWARD_MAX_SPEED_LOSS_PROPERTY = "campaignsmoothing.fastForward.maxSpeedLoss";
    public static final String DISTANT_ENTITY_PATCH_PROPERTY = "campaignsmoothing.agent.distantEntities";
    public static final String DISTANT_ENTITY_STEPS_PROPERTY = "campaignsmoothing.distantEntities.stepsPerUpdate";
    public static final String DISTANT_ENTITY_RANGE_PROPERTY = "campaignsmoothing.distantEntities.nearRange";
    public static final String DISTANT_ENTITY_FLEETS_PROPERTY = "campaignsmoothing.distantEntities.includeFleets";
    public static final String DISTANT_FLEET_PATCH_PROPERTY = "campaignsmoothing.agent.distantFleets";
    public static final String COMM_RELAY_PATCH_PROPERTY = "campaignsmoothing.agent.commRelay";
    public static final String COMM_RELAY_CACHE_PROPERTY = "campaignsmoothing.commRelay.cache";
    public static final String HOVER_CHECK_PATCH_PROPERTY = "campaignsmoothing.agent.hoverCheck";
    public static final String HOVER_CHECK_NEAR_CURSOR_PROPERTY = "campaignsmoothing.hoverCheck.nearCursorOnly";

    private static final Logger LOG = Logger.getLogger(RuntimePatcher.class);
    private static final String AGENT_FOLDER_NAME = "agent";
    private static final String AGENT_JAR_NAME = "CampaignSmoothingAgent.jar";
    private static final String ATTACH_TRIED_PROPERTY = "campaignsmoothing.agent.attachTried";

    private RuntimePatcher() {
    }

    public static boolean attachTriedInThisProcess() {
        return System.getProperty(ATTACH_TRIED_PROPERTY) != null;
    }

    public static String attach(String modFolder) {
        System.setProperty(ATTACH_TRIED_PROPERTY, "true");
        if (System.getProperty(AGENT_LOADED_PROPERTY) != null) {
            return status();
        }
        String separator = System.getProperty("file.separator");
        String agentFolder = modFolder + separator + AGENT_FOLDER_NAME;
        String agentJar = agentFolder + separator + AGENT_JAR_NAME;
        String loadFailure;
        if (AttachSupport.isAvailable()) {
            loadFailure = AttachModuleLoader.load(agentJar, agentFolder);
            if (loadFailure != null && System.getProperty(AGENT_LOADED_PROPERTY) == null) {
                LOG.warn("Campaign Smoothing couldn't attach the runtime patcher (" + loadFailure
                        + "), so it loads in-process instead");
                loadFailure = InProcessAgentLoader.load(agentJar, agentFolder);
            }
        } else {
            LOG.info("Campaign Smoothing: this game's Java runtime has no attach support, so the runtime patcher "
                    + "loads in-process instead");
            loadFailure = InProcessAgentLoader.load(agentJar, agentFolder);
        }
        return loadFailure != null ? loadFailure : status();
    }

    private static String status() {
        return System.getProperty(AGENT_LOADED_PROPERTY, "agent didn't report back") + "; planet markets: "
                + System.getProperty(PLANET_MARKET_PATCH_PROPERTY, "off") + "; market lists: "
                + System.getProperty(MARKET_LIST_PATCH_PROPERTY, "off") + "; fast-forward: "
                + System.getProperty(FAST_FORWARD_PATCH_PROPERTY, "off") + "; distant hyperspace objects: "
                + System.getProperty(DISTANT_ENTITY_PATCH_PROPERTY, "off") + "; distant hyperspace fleets: "
                + System.getProperty(DISTANT_FLEET_PATCH_PROPERTY, "off") + "; comm relay range: "
                + System.getProperty(COMM_RELAY_PATCH_PROPERTY, "off") + "; hover tooltip check: "
                + System.getProperty(HOVER_CHECK_PATCH_PROPERTY, "off");
    }
}
