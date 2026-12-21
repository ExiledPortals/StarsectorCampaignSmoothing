package campaignsmoothing.patcher;

import static campaignsmoothing.patcher.PatchTestKit.check;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

public final class CommRelayPatchTest {

    public static void main(String[] gameJars) throws IOException {
        for (String gameJar : gameJars) {
            byte[] original = PatchTestKit.readClass(gameJar, CommRelayPatch.TARGET_CLASS);
            redirectsTheThreeRelayLookups(gameJar, original);
            leavesAnAlreadyPatchedClassAlone(gameJar, original);
        }
        ignoresOtherClasses();
        PatchTestKit.finish("comm relay patch");
    }

    private static void redirectsTheThreeRelayLookups(String gameJar, byte[] original) {
        check(CommRelayPatch.VANILLA_RELAY_LOOKUPS.equals(CommRelayPatch.relayLookups(original)),
                gameJar + ": the relay search looks up the comm relay tag in hyperspace, nearby systems and the"
                        + " player's location");
        byte[] patched = CommRelayPatch.patch(original);
        check(patched != null, gameJar + ": patch applies");
        if (patched == null) {
            return;
        }
        List<String> hookCalls = PatchTestKit.hookCalls(patched, CommRelayPatch.HOOK_CLASS);
        check(hookCalls.equals(Collections.nCopies(3, "relaysIn")),
                gameJar + ": all three tag lookups go through the hook, got " + hookCalls);
        check(CommRelayPatch.relayLookups(patched).equals(Collections.nCopies(3, CommRelayPatch.HOOK_CLASS)),
                gameJar + ": no tag lookup is left in the relay search");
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
