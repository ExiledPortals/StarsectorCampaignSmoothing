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
    private static final String FAST_FORWARD_PATCH_CLASS = "campaignsmoothing.patcher.FastForwardPatch";
    private static final String FAST_FORWARD_TARGET_CLASS = "com.fs.starfarer.campaign.CampaignState";

    private CampaignSmoothingAgent() {
    }

    public static synchronized void agentmain(String agentFolder, Instrumentation instrumentation) {
        if (System.getProperty(AGENT_LOADED_PROPERTY) != null) {
            return;
        }
        try {
            installPatches(Path.of(agentFolder), instrumentation);
            System.setProperty(AGENT_LOADED_PROPERTY, "agent loaded");
        } catch (Exception | LinkageError installFailure) {
            System.setProperty(AGENT_LOADED_PROPERTY, "agent loaded but couldn't install its patches: " + installFailure);
        }
    }

    private static void installPatches(Path agentFolder, Instrumentation instrumentation) throws Exception {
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
        if (FastForwardHook.parseMaxStep(System.getProperty(FastForwardHook.MAX_STEP_PROPERTY)) > 0f) {
            install(patcherLoader, FAST_FORWARD_PATCH_CLASS, instrumentation);
            targetClasses.add(FAST_FORWARD_TARGET_CLASS);
        }
        for (Class<?> loadedClass : instrumentation.getAllLoadedClasses()) {
            if (targetClasses.contains(loadedClass.getName())) {
                instrumentation.retransformClasses(loadedClass);
            }
        }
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
