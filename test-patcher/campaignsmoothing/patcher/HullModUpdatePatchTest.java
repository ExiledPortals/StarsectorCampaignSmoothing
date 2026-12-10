package campaignsmoothing.patcher;

import static campaignsmoothing.patcher.PatchTestKit.check;

import java.io.IOException;
import java.util.List;

public final class HullModUpdatePatchTest {

    public static void main(String[] gameJars) throws IOException {
        for (String gameJar : gameJars) {
            byte[] original = PatchTestKit.readClass(gameJar, HullModUpdatePatch.TARGET_CLASS);
            redirectsTheHullModList(gameJar, original);
            worksAfterTheFleetUpdatePatch(gameJar, original);
            theFleetUpdatePatchWorksAfterIt(gameJar, original);
            leavesAnAlreadyPatchedClassAlone(gameJar, original);
        }
        ignoresOtherClasses();
        PatchTestKit.finish("hull mod update patch");
    }

    private static void redirectsTheHullModList(String gameJar, byte[] original) {
        int[] originalCalls = HullModUpdatePatch.countCalls(original);
        check(originalCalls[0] == 1 && originalCalls[1] == 1,
                gameJar + ": CampaignFleet.advance reads each ship's hull mods once for their campaign update");
        byte[] patched = HullModUpdatePatch.patch(original);
        check(patched != null, gameJar + ": patch applies");
        if (patched == null) {
            return;
        }
        int[] patchedCalls = HullModUpdatePatch.countCalls(patched);
        check(patchedCalls[0] == 0 && patchedCalls[1] == 1 && patchedCalls[2] == 1,
                gameJar + ": the hull mod list comes from the hook and every hull mod update is still called");
        check(PatchTestKit.hookCalls(patched, HullModUpdatePatch.HOOK_CLASS).equals(List.of("modsWithCampaignUpdates")),
                gameJar + ": only the hull mod list goes through the hook");
    }

    private static void worksAfterTheFleetUpdatePatch(String gameJar, byte[] original) {
        byte[] fleetPatched = FleetUpdatePatch.patch(original);
        byte[] bothPatched = fleetPatched == null ? null : HullModUpdatePatch.patch(fleetPatched);
        check(bothPatched != null && HullModUpdatePatch.countCalls(bothPatched)[2] == 1
                        && PatchTestKit.hookCalls(bothPatched, FleetUpdatePatch.HOOK_CLASS)
                        .contains("advanceHullModInCampaign"),
                gameJar + ": the hull mod list patch applies on top of the fleet update patch");
    }

    private static void theFleetUpdatePatchWorksAfterIt(String gameJar, byte[] original) {
        byte[] hullModPatched = HullModUpdatePatch.patch(original);
        byte[] bothPatched = hullModPatched == null ? null : FleetUpdatePatch.patch(hullModPatched);
        check(bothPatched != null && FleetUpdatePatch.countUpkeepCalls(bothPatched) == 0
                        && HullModUpdatePatch.countCalls(bothPatched)[2] == 1,
                gameJar + ": the fleet update patch applies on top of the hull mod list patch");
    }

    private static void leavesAnAlreadyPatchedClassAlone(String gameJar, byte[] original) {
        byte[] patched = HullModUpdatePatch.patch(original);
        check(patched != null && HullModUpdatePatch.patch(patched) == null,
                gameJar + ": an already patched class isn't patched again");
    }

    private static void ignoresOtherClasses() {
        PatchTestKit.checkIgnoresOtherClasses(new HullModUpdatePatch(), HullModUpdatePatch.STATUS_PROPERTY,
                "com/fs/starfarer/campaign/fleet/LogisticsModule");
    }
}
