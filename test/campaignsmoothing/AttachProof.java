package campaignsmoothing;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.apache.log4j.BasicConfigurator;

public final class AttachProof {

    private static final String PLANET_MARKET_TARGET_CLASS = "com.fs.starfarer.campaign.BaseCampaignEntity";
    private static final String FAST_FORWARD_TARGET_CLASS = "com.fs.starfarer.campaign.CampaignState";
    private static final String DISTANT_ENTITY_TARGET_CLASS = "com.fs.starfarer.campaign.BaseLocation";
    private static final String FLEET_UPDATE_TARGET_CLASS = "com.fs.starfarer.campaign.fleet.CampaignFleet";
    private static final String COMM_RELAY_TARGET_CLASS = "com.fs.starfarer.campaign.comms.v2.IntelManager";
    private static final String HOOK_CLASS = "campaignsmoothing.agent.PlanetMarketHook";
    private static final String FAST_FORWARD_HOOK_CLASS = "campaignsmoothing.agent.FastForwardHook";
    private static final String DISTANT_ENTITY_HOOK_CLASS = "campaignsmoothing.agent.DistantEntityHook";
    private static final String COMM_RELAY_HOOK_CLASS = "campaignsmoothing.agent.CommRelayHook";
    private static final String HOVER_CHECK_HOOK_CLASS = "campaignsmoothing.agent.HoverCheckHook";
    private static final String HULL_MOD_UPDATE_HOOK_CLASS = "campaignsmoothing.agent.HullModUpdateHook";
    private static final String FLEET_API = "Lcom/fs/starfarer/api/campaign/CampaignFleetAPI;";
    private static final String[][] FLEET_HOOKS = {
            {DISTANT_ENTITY_HOOK_CLASS, "beginFleetUpkeep", "(" + FLEET_API + "F)V"},
            {DISTANT_ENTITY_HOOK_CLASS, "endFleetUpkeep", "(" + FLEET_API + ")V"},
            {DISTANT_ENTITY_HOOK_CLASS, "advanceFleetPerson", "(Lcom/fs/starfarer/rpg/Person;F" + FLEET_API + ")V"},
            {DISTANT_ENTITY_HOOK_CLASS, "advanceFleetStats",
                    "(Lcom/fs/starfarer/campaign/fleet/MutableFleetStats;F" + FLEET_API + ")V"},
            {DISTANT_ENTITY_HOOK_CLASS, "advanceMemberBuffs", "(Lcom/fs/starfarer/campaign/BuffManager;F" + FLEET_API + ")V"},
            {DISTANT_ENTITY_HOOK_CLASS, "advanceHullModInCampaign", "(Lcom/fs/starfarer/api/combat/HullModEffect;"
                    + "Lcom/fs/starfarer/api/fleet/FleetMemberAPI;F" + FLEET_API + ")V"},
            {DISTANT_ENTITY_HOOK_CLASS, "updateFleetCounts", "(Lcom/fs/starfarer/campaign/fleet/CampaignFleet;)V"},
            {HULL_MOD_UPDATE_HOOK_CLASS, "modsWithCampaignUpdates",
                    "(Lcom/fs/starfarer/loading/specs/HullVariantSpec;)Ljava/util/List;"}
    };
    private static final String CAMPAIGN_ENGINE_CLASS = "com.fs.starfarer.campaign.CampaignEngine";
    private static final String FLEET_HOOK_DESCRIPTOR =
            "(Lcom/fs/starfarer/api/campaign/comm/IntelManagerAPI;)Lcom/fs/starfarer/api/campaign/CampaignFleetAPI;";
    private static final String RELAY_HOOK_DESCRIPTOR = "(Lcom/fs/starfarer/api/campaign/SectorEntityToken;"
            + "Lcom/fs/starfarer/api/campaign/comm/IntelManagerAPI;)Lcom/fs/starfarer/api/campaign/SectorEntityToken;";

    public static void main(String[] args) throws ClassNotFoundException {
        BasicConfigurator.configure();
        String stagedModFolder = args[0];
        ClassLoader gameLoader = ClassLoader.getSystemClassLoader();
        if (!AttachSupport.isAvailable()) {
            System.out.println("This Java runtime has no attach support, so the mod leaves the runtime patcher off");
            return;
        }
        Class.forName(PLANET_MARKET_TARGET_CLASS, false, gameLoader);
        Class.forName(FAST_FORWARD_TARGET_CLASS, false, gameLoader);
        Class.forName(DISTANT_ENTITY_TARGET_CLASS, false, gameLoader);
        Class.forName(COMM_RELAY_TARGET_CLASS, false, gameLoader);
        Class.forName(FLEET_UPDATE_TARGET_CLASS, false, gameLoader);
        loadTooltipManagerClass(gameLoader);
        System.setProperty(PlanetMarketHookAccess.TICKS_PER_CYCLE_PROPERTY, "8");
        System.setProperty(RuntimePatcher.FAST_FORWARD_MAX_STEP_PROPERTY, "0.0333");
        System.setProperty(RuntimePatcher.DISTANT_ENTITY_STEPS_PROPERTY, "8");
        System.setProperty(RuntimePatcher.DISTANT_ENTITY_FLEETS_PROPERTY, "true");
        System.setProperty(RuntimePatcher.COMM_RELAY_CACHE_PROPERTY, "true");
        System.setProperty(RuntimePatcher.HOVER_CHECK_NEAR_CURSOR_PROPERTY, "true");
        System.setProperty(RuntimePatcher.HULL_MOD_UPDATE_SKIP_EMPTY_PROPERTY, "true");

        String status = RuntimePatcher.attach(stagedModFolder);
        System.out.println("attach status: " + status);

        boolean patched = status.contains("patched BaseCampaignEntity.advance")
                && status.contains("patched CampaignState.advance")
                && status.contains("patched BaseLocation.advance and advanceEvenIfPaused")
                && status.contains("patched CampaignFleet.advance")
                && status.contains("patched IntelManager.isPlayerInRangeOfCommRelay")
                && status.contains("patched the hover tooltip check")
                && status.contains("patched the hull mod updates in CampaignFleet.advance");
        boolean hookVisibleToGame = isVisible(HOOK_CLASS, gameLoader) && isVisible(FAST_FORWARD_HOOK_CLASS, gameLoader)
                && isVisible(DISTANT_ENTITY_HOOK_CLASS, gameLoader) && isVisible(COMM_RELAY_HOOK_CLASS, gameLoader)
                && isVisible(HOVER_CHECK_HOOK_CLASS, gameLoader) && isVisible(HULL_MOD_UPDATE_HOOK_CLASS, gameLoader);
        System.out.println("hook visible to the game's class loader: " + hookVisibleToGame);
        boolean commRelayHooksCallable = commRelayHooksCallable(gameLoader);
        System.out.println("comm relay hooks callable as patched: " + commRelayHooksCallable);
        boolean fleetHooksResolve = fleetHooksResolve(gameLoader);
        System.out.println("fleet and hull mod hooks resolve as patched: " + fleetHooksResolve);
        if (!patched || !hookVisibleToGame || !commRelayHooksCallable || !fleetHooksResolve) {
            System.out.println("FAILED: runtime attach proof");
            System.exit(1);
        }
        System.out.println("Runtime attach proof passed");
    }

    private static boolean commRelayHooksCallable(ClassLoader gameLoader) {
        try {
            Class<?> hook = Class.forName(COMM_RELAY_HOOK_CLASS, false, gameLoader);
            MethodHandle fleetHook = MethodHandles.publicLookup().findStatic(hook, "playerFleetToCheck",
                    MethodType.fromMethodDescriptorString(FLEET_HOOK_DESCRIPTOR, gameLoader));
            MethodHandle relayHook = MethodHandles.publicLookup().findStatic(hook, "nearestRelay",
                    MethodType.fromMethodDescriptorString(RELAY_HOOK_DESCRIPTOR, gameLoader));
            Object fleet = fleetHook.invoke((Object) null);
            Object relay = relayHook.invoke(fleet, null);
            return fleet == null && relay == null;
        } catch (Throwable failure) {
            System.out.println("the comm relay hooks the patch calls failed: " + failure);
            return false;
        }
    }

    private static boolean fleetHooksResolve(ClassLoader gameLoader) {
        for (String[] hook : FLEET_HOOKS) {
            try {
                MethodHandles.publicLookup().findStatic(Class.forName(hook[0], false, gameLoader), hook[1],
                        MethodType.fromMethodDescriptorString(hook[2], gameLoader));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                System.out.println("the hook " + hook[0] + "." + hook[1] + hook[2] + " doesn't resolve: " + failure);
                return false;
            }
        }
        return true;
    }

    private static void loadTooltipManagerClass(ClassLoader gameLoader) throws ClassNotFoundException {
        try {
            Class<?> engine = Class.forName(CAMPAIGN_ENGINE_CLASS, false, gameLoader);
            Class.forName(engine.getMethod("getTooltipManager").getReturnType().getName(), false, gameLoader);
        } catch (NoSuchMethodException e) {
            throw new ClassNotFoundException("CampaignEngine has no getTooltipManager", e);
        }
    }

    private static boolean isVisible(String className, ClassLoader loader) {
        try {
            Class.forName(className, false, loader);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }
}
