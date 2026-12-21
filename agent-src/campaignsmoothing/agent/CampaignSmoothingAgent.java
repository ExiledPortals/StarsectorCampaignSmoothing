package campaignsmoothing.agent;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class CampaignSmoothingAgent {

    public static final String AGENT_LOADED_PROPERTY = "campaignsmoothing.agent.loaded";

    private static final String PATCHER_JAR_NAME = "CampaignSmoothingPatcher.jar";
    private static final String ASM_JAR_NAME = "asm.jar";
    private static final String PLANET_MARKET_PATCH_CLASS = "campaignsmoothing.patcher.PlanetMarketPatch";
    private static final String PLANET_MARKET_TARGET_CLASS = "com.fs.starfarer.campaign.BaseCampaignEntity";
    private static final String MARKET_LIST_PATCH_CLASS = "campaignsmoothing.patcher.MarketListPatch";
    private static final String MARKET_LIST_TARGET_CLASS = "com.fs.starfarer.campaign.econ.Economy";
    private static final String FAST_FORWARD_PATCH_CLASS = "campaignsmoothing.patcher.FastForwardPatch";
    private static final String FAST_FORWARD_TARGET_CLASS = "com.fs.starfarer.campaign.CampaignState";
    private static final String DISTANT_ENTITY_PATCH_CLASS = "campaignsmoothing.patcher.DistantEntityPatch";
    private static final String DISTANT_ENTITY_TARGET_CLASS = "com.fs.starfarer.campaign.BaseLocation";
    private static final String FLEET_UPDATE_PATCH_CLASS = "campaignsmoothing.patcher.FleetUpdatePatch";
    private static final String FLEET_UPDATE_TARGET_CLASS = "com.fs.starfarer.campaign.fleet.CampaignFleet";
    private static final String COMM_RELAY_PATCH_CLASS = "campaignsmoothing.patcher.CommRelayPatch";
    private static final String COMM_RELAY_TARGET_CLASS = "com.fs.starfarer.campaign.comms.v2.IntelManager";
    private static final String HOVER_CHECK_PATCH_CLASS = "campaignsmoothing.patcher.HoverCheckPatch";
    private static final String CAMPAIGN_ENGINE_CLASS = "com.fs.starfarer.campaign.CampaignEngine";
    private static final String TOOLTIP_MANAGER_GETTER = "getTooltipManager";

    private CampaignSmoothingAgent() {
    }

    public static synchronized void agentmain(String agentFolder, Instrumentation instrumentation) {
        if (System.getProperty(AGENT_LOADED_PROPERTY) != null) {
            return;
        }
        try {
            List<String> rejected = installPatches(Path.of(agentFolder), instrumentation);
            System.setProperty(AGENT_LOADED_PROPERTY, rejected.isEmpty() ? "agent loaded"
                    : "agent loaded but the game's Java runtime rejected the patched " + String.join(", ", rejected));
        } catch (Exception | LinkageError installFailure) {
            System.setProperty(AGENT_LOADED_PROPERTY, "agent loaded but couldn't install its patches: " + installFailure);
        }
    }

    private static List<String> installPatches(Path agentFolder, Instrumentation instrumentation) throws Exception {
        URL[] patcherClassPath = {
                agentFolder.resolve(PATCHER_JAR_NAME).toUri().toURL(),
                agentFolder.resolve(ASM_JAR_NAME).toUri().toURL()
        };
        ClassLoader patcherLoader = new URLClassLoader("CampaignSmoothingPatcher", patcherClassPath,
                ClassLoader.getPlatformClassLoader());
        List<String> targetClasses = new ArrayList<>();
        if (Integer.getInteger(PlanetMarketHook.TICKS_PER_CYCLE_PROPERTY, 1) > 1) {
            install(patcherLoader, PLANET_MARKET_PATCH_CLASS, instrumentation);
            targetClasses.add(PLANET_MARKET_TARGET_CLASS);
        }
        if (Boolean.getBoolean(MarketListHook.COPY_PROPERTY)) {
            install(patcherLoader, MARKET_LIST_PATCH_CLASS, instrumentation);
            targetClasses.add(MARKET_LIST_TARGET_CLASS);
        }
        if (FastForwardHook.parseMaxStep(System.getProperty(FastForwardHook.MAX_STEP_PROPERTY)) > 0f) {
            install(patcherLoader, FAST_FORWARD_PATCH_CLASS, instrumentation);
            targetClasses.add(FAST_FORWARD_TARGET_CLASS);
        }
        if (Integer.getInteger(DistantEntityHook.STEPS_PER_UPDATE_PROPERTY, 1) > 1) {
            install(patcherLoader, DISTANT_ENTITY_PATCH_CLASS, instrumentation);
            targetClasses.add(DISTANT_ENTITY_TARGET_CLASS);
            if (Boolean.getBoolean(DistantEntityHook.INCLUDE_FLEETS_PROPERTY)) {
                install(patcherLoader, FLEET_UPDATE_PATCH_CLASS, instrumentation);
                targetClasses.add(FLEET_UPDATE_TARGET_CLASS);
            }
        }
        if (Boolean.getBoolean(CommRelayHook.CACHE_PROPERTY)) {
            install(patcherLoader, COMM_RELAY_PATCH_CLASS, instrumentation);
            targetClasses.add(COMM_RELAY_TARGET_CLASS);
        }
        if (Boolean.getBoolean(HoverCheckHook.NEAR_CURSOR_ONLY_PROPERTY)) {
            install(patcherLoader, HOVER_CHECK_PATCH_CLASS, instrumentation);
            String tooltipClass = loadedTooltipClass(instrumentation);
            if (tooltipClass != null) {
                targetClasses.add(tooltipClass);
            }
        }
        List<String> rejected = new ArrayList<>();
        for (Class<?> loadedClass : instrumentation.getAllLoadedClasses()) {
            if (targetClasses.contains(loadedClass.getName())) {
                try {
                    instrumentation.retransformClasses(loadedClass);
                } catch (Exception | LinkageError | InternalError retransformFailure) {
                    rejected.add(loadedClass.getName() + " (" + retransformFailure + ")");
                }
            }
        }
        return rejected;
    }

    private static String loadedTooltipClass(Instrumentation instrumentation) {
        for (Class<?> loadedClass : instrumentation.getAllLoadedClasses()) {
            if (CAMPAIGN_ENGINE_CLASS.equals(loadedClass.getName())) {
                try {
                    return loadedClass.getMethod(TOOLTIP_MANAGER_GETTER).getReturnType().getName();
                } catch (NoSuchMethodException | LinkageError e) {
                    return null;
                }
            }
        }
        return null;
    }

    private static void install(ClassLoader patcherLoader, String patchClass, Instrumentation instrumentation)
            throws ReflectiveOperationException {
        ClassFileTransformer patch = (ClassFileTransformer) patcherLoader
                .loadClass(patchClass)
                .getConstructor()
                .newInstance();
        instrumentation.addTransformer(patch, true);
    }
}
