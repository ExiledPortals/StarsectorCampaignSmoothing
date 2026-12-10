package campaignsmoothing.patcher;

import static campaignsmoothing.patcher.PatchTestKit.check;

import java.io.IOException;
import java.util.List;

public final class PlanetMarketPatchTest {

    public static void main(String[] gameJars) throws IOException {
        for (String gameJar : gameJars) {
            byte[] original = PatchTestKit.readClass(gameJar, PlanetMarketPatch.TARGET_CLASS);
            redirectsTheOneMarketAdvanceCall(gameJar, original);
            leavesAnAlreadyRedirectedClassAlone(gameJar, original);
        }
        ignoresOtherClasses();
        PatchTestKit.finish("planet market patch");
    }

    private static void redirectsTheOneMarketAdvanceCall(String gameJar, byte[] original) {
        byte[] patched = PlanetMarketPatch.patch(original);
        check(patched != null, gameJar + ": patch applies");
        if (patched == null) {
            return;
        }
        check(PlanetMarketPatch.countMarketAdvanceCalls(patched) == 0, gameJar + ": no direct MarketAPI.advance call left");
        check(PatchTestKit.hookCalls(patched, PlanetMarketPatch.HOOK_CLASS).equals(List.of("advance")),
                gameJar + ": exactly one call to the hook");
    }

    private static void leavesAnAlreadyRedirectedClassAlone(String gameJar, byte[] original) {
        byte[] patched = PlanetMarketPatch.patch(original);
        check(patched != null && PlanetMarketPatch.patch(patched) == null,
                gameJar + ": a class without the vanilla call isn't patched again");
    }

    private static void ignoresOtherClasses() {
        PatchTestKit.checkIgnoresOtherClasses(new PlanetMarketPatch(), PlanetMarketPatch.STATUS_PROPERTY, "com/fs/starfarer/campaign/CampaignPlanet");
    }
}
