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

        String status = RuntimePatcher.attach(stagedModFolder);
        System.out.println("attach status: " + status);

        boolean patched = status.contains("patched BaseCampaignEntity.advance")
                && status.contains("patched CampaignState.advance")
                && status.contains("patched BaseLocation.advance and advanceEvenIfPaused")
                && status.contains("patched CampaignFleet.advance")
                && status.contains("patched IntelManager.isPlayerInRangeOfCommRelay")
                && status.contains("patched the hover tooltip check");
        boolean hookVisibleToGame = isVisible(HOOK_CLASS, gameLoader) && isVisible(FAST_FORWARD_HOOK_CLASS, gameLoader)
                && isVisible(DISTANT_ENTITY_HOOK_CLASS, gameLoader) && isVisible(COMM_RELAY_HOOK_CLASS, gameLoader)
                && isVisible(HOVER_CHECK_HOOK_CLASS, gameLoader);
        System.out.println("hook visible to the game's class loader: " + hookVisibleToGame);
        boolean commRelayHooksCallable = commRelayHooksCallable(gameLoader);
        System.out.println("comm relay hooks callable as patched: " + commRelayHooksCallable);
        if (!patched || !hookVisibleToGame || !commRelayHooksCallable) {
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
