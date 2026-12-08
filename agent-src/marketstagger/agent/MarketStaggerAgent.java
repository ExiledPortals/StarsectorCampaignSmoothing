package marketstagger.agent;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;

public final class MarketStaggerAgent {

    public static final String AGENT_LOADED_PROPERTY = "marketstagger.agent.loaded";

    private static final String PATCHER_JAR_NAME = "MarketStaggerPatcher.jar";
    private static final String ASM_JAR_NAME = "asm.jar";
    private static final String PLANET_MARKET_PATCH_CLASS = "marketstagger.patcher.PlanetMarketPatch";
    private static final String PLANET_MARKET_TARGET_CLASS = "com.fs.starfarer.campaign.BaseCampaignEntity";

    private MarketStaggerAgent() {
    }

    public static synchronized void agentmain(String agentFolder, Instrumentation instrumentation) {
        if (System.getProperty(AGENT_LOADED_PROPERTY) != null) {
            return;
        }
        try {
            installPlanetMarketPatch(Path.of(agentFolder), instrumentation);
            System.setProperty(AGENT_LOADED_PROPERTY, "agent loaded");
        } catch (Exception | LinkageError installFailure) {
            System.setProperty(AGENT_LOADED_PROPERTY, "agent loaded but couldn't install its patches: " + installFailure);
        }
    }

    private static void installPlanetMarketPatch(Path agentFolder, Instrumentation instrumentation) throws Exception {
        URL[] patcherClassPath = {
                agentFolder.resolve(PATCHER_JAR_NAME).toUri().toURL(),
                agentFolder.resolve(ASM_JAR_NAME).toUri().toURL()
        };
        ClassLoader patcherLoader = new URLClassLoader("MarketStaggerPatcher", patcherClassPath,
                ClassLoader.getPlatformClassLoader());
        ClassFileTransformer planetMarketPatch = (ClassFileTransformer) patcherLoader
                .loadClass(PLANET_MARKET_PATCH_CLASS)
                .getConstructor()
                .newInstance();
        instrumentation.addTransformer(planetMarketPatch, true);
        for (Class<?> loadedClass : instrumentation.getAllLoadedClasses()) {
            if (loadedClass.getName().equals(PLANET_MARKET_TARGET_CLASS)) {
                instrumentation.retransformClasses(loadedClass);
            }
        }
    }
}
