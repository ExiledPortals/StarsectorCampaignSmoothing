package campaignsmoothing.patcher;

import static campaignsmoothing.patcher.PatchTestKit.check;

import java.io.IOException;
import java.util.List;

public final class MarketListPatchTest {

    public static void main(String[] gameJars) throws IOException {
        for (String gameJar : gameJars) {
            byte[] original = PatchTestKit.readClass(gameJar, MarketListPatch.TARGET_CLASS);
            copiesTheListOnce(gameJar, original);
            leavesAnAlreadyPatchedClassAlone(gameJar, original);
        }
        PatchTestKit.checkIgnoresOtherClasses(new MarketListPatch(), MarketListPatch.STATUS_PROPERTY,
                "com/fs/starfarer/campaign/econ/Market");
        PatchTestKit.finish("market list patch");
    }

    private static void copiesTheListOnce(String gameJar, byte[] original) {
        byte[] patched = MarketListPatch.patch(original);
        check(patched != null, gameJar + ": patch applies");
        if (patched == null) {
            return;
        }
        check(PatchTestKit.hookCalls(patched, MarketListPatch.HOOK_CLASS).equals(List.of("copyOf")),
                gameJar + ": exactly one call to the hook");
    }

    private static void leavesAnAlreadyPatchedClassAlone(String gameJar, byte[] original) {
        byte[] patched = MarketListPatch.patch(original);
        check(patched != null && MarketListPatch.patch(patched) == null,
                gameJar + ": a class that already copies the list isn't patched again");
    }
}
