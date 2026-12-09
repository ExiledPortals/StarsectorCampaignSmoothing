package campaignsmoothing;

import org.apache.log4j.BasicConfigurator;

public final class AttachProof {

    private static final String PLANET_MARKET_TARGET_CLASS = "com.fs.starfarer.campaign.BaseCampaignEntity";
    private static final String FAST_FORWARD_TARGET_CLASS = "com.fs.starfarer.campaign.CampaignState";
    private static final String HOOK_CLASS = "campaignsmoothing.agent.PlanetMarketHook";
    private static final String FAST_FORWARD_HOOK_CLASS = "campaignsmoothing.agent.FastForwardHook";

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
        System.setProperty(PlanetMarketHookAccess.TICKS_PER_CYCLE_PROPERTY, "8");
        System.setProperty(RuntimePatcher.FAST_FORWARD_MAX_STEP_PROPERTY, "0.0333");

        String status = RuntimePatcher.attach(stagedModFolder);
        System.out.println("attach status: " + status);

        boolean patched = status.contains("patched BaseCampaignEntity.advance")
                && status.contains("patched CampaignState.advance");
        boolean hookVisibleToGame = isVisible(HOOK_CLASS, gameLoader) && isVisible(FAST_FORWARD_HOOK_CLASS, gameLoader);
        System.out.println("hook visible to the game's class loader: " + hookVisibleToGame);
        if (!patched || !hookVisibleToGame) {
            System.out.println("FAILED: runtime attach proof");
            System.exit(1);
        }
        System.out.println("Runtime attach proof passed");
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
