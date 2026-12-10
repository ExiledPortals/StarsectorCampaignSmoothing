package campaignsmoothing.patcher;

import static campaignsmoothing.patcher.PatchTestKit.check;

import java.io.IOException;
import java.util.List;

public final class CommRelayPatchTest {

    public static void main(String[] gameJars) throws IOException {
        for (String gameJar : gameJars) {
            byte[] original = PatchTestKit.readClass(gameJar, CommRelayPatch.TARGET_CLASS);
            wrapsTheRelaySearch(gameJar, original);
            leavesAnAlreadyPatchedClassAlone(gameJar, original);
        }
        ignoresOtherClasses();
        PatchTestKit.finish("comm relay patch");
    }

    private static void wrapsTheRelaySearch(String gameJar, byte[] original) {
        check(CommRelayPatch.VANILLA_CALLS.equals(CommRelayPatch.rangeCheckCalls(original)),
                gameJar + ": the range check is the vanilla relay search");
        byte[] patched = CommRelayPatch.patch(original);
        check(patched != null, gameJar + ": patch applies");
        if (patched == null) {
            return;
        }
        check(CommRelayPatch.rangeCheckCalls(patched).equals(List.of(CommRelayPatch.Call.OTHER,
                        CommRelayPatch.Call.RELAY_SEARCH, CommRelayPatch.Call.OTHER)),
                gameJar + ": the player fleet comes from the hook and the search result goes through it");
        List<String> hookCalls = PatchTestKit.hookCalls(patched, CommRelayPatch.HOOK_CLASS);
        check(hookCalls.equals(List.of("playerFleetToCheck", "nearestRelay")),
                gameJar + ": the range check calls the two hooks in order, got " + hookCalls);
        check(PatchTestKit.everyHookCallGetsThis(patched, CommRelayPatch.HOOK_CLASS),
                gameJar + ": both hooks are given the intel manager");
    }

    private static void leavesAnAlreadyPatchedClassAlone(String gameJar, byte[] original) {
        byte[] patched = CommRelayPatch.patch(original);
        check(patched != null && CommRelayPatch.patch(patched) == null,
                gameJar + ": a class without the vanilla search isn't patched again");
    }

    private static void ignoresOtherClasses() {
        PatchTestKit.checkIgnoresOtherClasses(new CommRelayPatch(), CommRelayPatch.STATUS_PROPERTY, "com/fs/starfarer/campaign/comms/v2/EventsPanel");
    }
}
