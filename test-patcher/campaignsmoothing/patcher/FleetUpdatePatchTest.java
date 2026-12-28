package campaignsmoothing.patcher;

import static campaignsmoothing.patcher.PatchTestKit.check;

import java.io.IOException;
import org.objectweb.asm.Opcodes;
import java.util.List;

public final class FleetUpdatePatchTest {

    public static void main(String[] gameJars) throws IOException {
        for (String gameJar : gameJars) {
            byte[] original = PatchTestKit.readClass(gameJar, FleetUpdatePatch.TARGET_CLASS);
            redirectsTheAiAndLogisticsAdvance(gameJar, original);
            redirectsTheFleetUpkeep(gameJar, original);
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
        check(FleetUpdatePatch.countCalls(patched, FleetUpdatePatch.AI_ADVANCE) == 0
                        && FleetUpdatePatch.countCalls(patched, FleetUpdatePatch.LOGISTICS_ADVANCE) == 0,
                gameJar + ": no direct AI or logistics advance left");
        List<String> hookCalls = PatchTestKit.hookCalls(patched, FleetUpdatePatch.HOOK_CLASS);
        check(count(hookCalls, "advanceFleetAi") == 1, gameJar + ": AI advance goes through the hook");
        check(count(hookCalls, "advanceFleetLogistics") == 1, gameJar + ": logistics advance goes through the hook");
    }

    private static void redirectsTheFleetUpkeep(String gameJar, byte[] original) {
        check(FleetUpdatePatch.countUpkeepCalls(original) == 6,
                gameJar + ": CampaignFleet.advance has the commander, officer, stat, buff, hull mod and ship count"
                        + " updates, got " + FleetUpdatePatch.countUpkeepCalls(original));
        byte[] patched = FleetUpdatePatch.patch(original);
        if (patched == null) {
            return;
        }
        check(FleetUpdatePatch.countUpkeepCalls(patched) == 0, gameJar + ": no direct upkeep update left");
        List<String> hookCalls = PatchTestKit.hookCalls(patched, FleetUpdatePatch.HOOK_CLASS);
        check(!hookCalls.isEmpty() && hookCalls.get(0).equals("beginFleetUpkeep")
                        && count(hookCalls, "beginFleetUpkeep") == 1,
                gameJar + ": the fleet decides its upkeep once, before anything else");
        check(count(hookCalls, "advanceFleetPerson") == 2, gameJar + ": commander and officers go through the hook");
        check(count(hookCalls, "advanceFleetStats") == 1, gameJar + ": fleet stats go through the hook");
        check(count(hookCalls, "advanceMemberBuffs") == 1, gameJar + ": ship buffs go through the hook");
        check(count(hookCalls, "advanceHullModInCampaign") == 1, gameJar + ": hull mod updates go through the hook");
        check(count(hookCalls, "updateFleetCounts") == 1, gameJar + ": ship counts go through the hook");
        int returns = countReturns(original);
        check(returns > 0 && count(hookCalls, "endFleetUpkeep") == returns && countReturns(patched) == returns
                        && endHookPrecedesEveryReturn(patched),
                gameJar + ": every return of the fleet update ends its upkeep decision, got "
                        + count(hookCalls, "endFleetUpkeep") + " of " + returns);
        check(hookCalls.size() == 9 + returns, gameJar + ": no other call goes through the hook, got " + hookCalls);
    }

    private static void leavesAnAlreadyPatchedClassAlone(String gameJar, byte[] original) {
        byte[] patched = FleetUpdatePatch.patch(original);
        check(patched != null && FleetUpdatePatch.patch(patched) == null,
                gameJar + ": an already patched class isn't patched again");
    }

    private static void ignoresOtherClasses() {
        PatchTestKit.checkIgnoresOtherClasses(new FleetUpdatePatch(), FleetUpdatePatch.STATUS_PROPERTY, "com/fs/starfarer/campaign/fleet/LogisticsModule");
    }

    private static int countReturns(byte[] classBytes) {
        int[] returns = {0};
        ClassPatching.scan(classBytes, (name, descriptor) -> !"advance".equals(name) || !"(F)V".equals(descriptor)
                ? null : new InstructionVisitor(null) {
                    @Override
                    void afterInstruction(Instruction instruction) {
                        if (instruction.opcode == Opcodes.RETURN) {
                            returns[0]++;
                        }
                    }
                });
        return returns[0];
    }

    private static boolean endHookPrecedesEveryReturn(byte[] classBytes) {
        boolean[] allEnded = {true};
        ClassPatching.scan(classBytes, (name, descriptor) -> !"advance".equals(name) || !"(F)V".equals(descriptor)
                ? null : new InstructionVisitor(null) {
                    @Override
                    void afterInstruction(Instruction instruction) {
                        Instruction previous = previousInstruction();
                        if (instruction.opcode == Opcodes.RETURN && (previous == null
                                || !MethodCall.isStaticCallTo(previous, FleetUpdatePatch.HOOK_CLASS)
                                || !"endFleetUpkeep".equals(previous.name))) {
                            allEnded[0] = false;
                        }
                    }
                });
        return allEnded[0];
    }

    private static long count(List<String> hookCalls, String hook) {
        return hookCalls.stream().filter(hook::equals).count();
    }
}
