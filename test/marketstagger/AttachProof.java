package marketstagger;

import org.apache.log4j.BasicConfigurator;

public final class AttachProof {

    private static final String PLANET_MARKET_TARGET_CLASS = "com.fs.starfarer.campaign.BaseCampaignEntity";
    private static final String HOOK_CLASS = "marketstagger.agent.PlanetMarketHook";

    public static void main(String[] args) throws ClassNotFoundException {
        BasicConfigurator.configure();
        String stagedModFolder = args[0];
        ClassLoader gameLoader = ClassLoader.getSystemClassLoader();
        Class.forName(PLANET_MARKET_TARGET_CLASS, false, gameLoader);

        String status = RuntimePatcher.attach(stagedModFolder);
        System.out.println("attach status: " + status);

        boolean patched = status.contains("patched BaseCampaignEntity.advance");
        boolean hookVisibleToGame = isVisible(HOOK_CLASS, gameLoader);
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
