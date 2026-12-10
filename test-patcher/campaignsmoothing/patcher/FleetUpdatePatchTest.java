package campaignsmoothing.patcher;

import static campaignsmoothing.patcher.PatchTestKit.check;

import java.io.IOException;
import java.util.List;

public final class FleetUpdatePatchTest {

    public static void main(String[] gameJars) throws IOException {
        for (String gameJar : gameJars) {
            byte[] original = PatchTestKit.readClass(gameJar, FleetUpdatePatch.TARGET_CLASS);
            redirectsTheAiAndLogisticsAdvance(gameJar, original);
            leavesAnAlreadyPatchedClassAlone(gameJar, original);
        }
        ignoresOtherClasses();
        PatchTestKit.finish("fleet update patch");
    }

    private static void redirectsTheAiAndLogisticsAdvance(String gameJar, byte[] original) {
        byte[] patched = FleetUpdatePatch.patch(original);
        check(patched != null, gameJar + ": patch applies");
        if (patched == null) {
            return;
        }
        int[] directCalls = FleetUpdatePatch.countCalls(patched);
        check(directCalls[0] == 0 && directCalls[1] == 0, gameJar + ": no direct AI or logistics advance left");
        List<String> hookCalls = PatchTestKit.hookCalls(patched, FleetUpdatePatch.HOOK_CLASS);
        check(hookCalls.stream().filter("advanceFleetAi"::equals).count() == 1,
                gameJar + ": AI advance goes through the hook");
        check(hookCalls.stream().filter("advanceFleetLogistics"::equals).count() == 1,
                gameJar + ": logistics advance goes through the hook");
        check(PatchTestKit.everyHookCallGetsThis(patched, FleetUpdatePatch.HOOK_CLASS),
                gameJar + ": both hooks are told which fleet they advance");
    }

    private static void leavesAnAlreadyPatchedClassAlone(String gameJar, byte[] original) {
        byte[] patched = FleetUpdatePatch.patch(original);
        check(patched != null && FleetUpdatePatch.patch(patched) == null,
                gameJar + ": an already patched class isn't patched again");
    }

    private static void ignoresOtherClasses() {
        PatchTestKit.checkIgnoresOtherClasses(new FleetUpdatePatch(), FleetUpdatePatch.STATUS_PROPERTY, "com/fs/starfarer/campaign/fleet/LogisticsModule");
    }
}
