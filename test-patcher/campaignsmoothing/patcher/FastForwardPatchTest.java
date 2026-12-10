package campaignsmoothing.patcher;

import static campaignsmoothing.patcher.PatchTestKit.check;

import java.io.IOException;
import java.util.List;
import org.objectweb.asm.Opcodes;

public final class FastForwardPatchTest {

    public static void main(String[] gameJars) throws IOException {
        for (String gameJar : gameJars) {
            byte[] original = PatchTestKit.readClass(gameJar, FastForwardPatch.TARGET_CLASS);
            findsTheOneFastForwardLoop(gameJar, original);
            insertsTheHookCalls(gameJar, original);
            leavesAnAlreadyPatchedClassAlone(gameJar, original);
        }
        ignoresOtherClasses();
        PatchTestKit.finish("fast-forward patch");
    }

    private static void findsTheOneFastForwardLoop(String gameJar, byte[] original) {
        check(FastForwardPatch.findLoopSites(original).size() == 1, gameJar + ": exactly one fast-forward loop found");
    }

    private static void insertsTheHookCalls(String gameJar, byte[] original) {
        FastForwardPatch.LoopSite loopSite = FastForwardPatch.findLoopSites(original).get(0);
        byte[] patched = FastForwardPatch.patch(original);
        check(patched != null, gameJar + ": patch applies");
        if (patched == null) {
            return;
        }
        List<Instruction> instructions = FastForwardPatch.recordInstructions(patched, loopSite.methodName,
                loopSite.methodDescriptor);
        int stepsCall = indexOfHookCall(instructions, "stepsThisFrame");
        int scaleCall = indexOfHookCall(instructions, "scaleStepAmount");
        int finishedCall = indexOfHookCall(instructions, "stepFinished");
        check(stepsCall >= 2 && scaleCall > stepsCall && finishedCall > scaleCall,
                gameJar + ": all three hook calls present, in loop order");
        if (stepsCall < 2 || scaleCall <= stepsCall || finishedCall <= scaleCall) {
            return;
        }
        check(instructions.get(stepsCall - 2).is(Opcodes.ILOAD, loopSite.stepCountSlot)
                        && instructions.get(stepsCall - 1).is(Opcodes.FLOAD, 1),
                gameJar + ": step count hook gets the vanilla step count and the frame amount");
        check(instructions.get(stepsCall + 1).is(Opcodes.ISTORE, loopSite.stepCountSlot)
                        && instructions.get(stepsCall + 2).opcode == Opcodes.ICONST_0
                        && instructions.get(stepsCall + 3).opcode == Opcodes.ISTORE,
                gameJar + ": step count is stored just before the loop counter starts");
        check(instructions.get(scaleCall - 1).opcode == Opcodes.FMUL,
                gameJar + ": step amount is scaled right after the vanilla multiply");
        Instruction engineAdvance = instructions.get(finishedCall - 1);
        check(engineAdvance.opcode == Opcodes.INVOKEVIRTUAL && "advance".equals(engineAdvance.name),
                gameJar + ": the step end is marked right after the engine advances");
        check(instructions.size() == loopSite.originalInstructionCount + 6,
                gameJar + ": only the six hook instructions were added");
    }

    private static void leavesAnAlreadyPatchedClassAlone(String gameJar, byte[] original) {
        byte[] patched = FastForwardPatch.patch(original);
        check(patched != null && FastForwardPatch.patch(patched) == null,
                gameJar + ": an already patched class isn't patched again");
    }

    private static void ignoresOtherClasses() {
        PatchTestKit.checkIgnoresOtherClasses(new FastForwardPatch(), FastForwardPatch.STATUS_PROPERTY, "com/fs/starfarer/campaign/CampaignEngine");
    }

    private static int indexOfHookCall(List<Instruction> instructions, String hookMethod) {
        for (int index = 0; index < instructions.size(); index++) {
            Instruction instruction = instructions.get(index);
            if (MethodCall.isStaticCallTo(instruction, FastForwardPatch.HOOK_CLASS)
                    && hookMethod.equals(instruction.name)) {
                return index;
            }
        }
        return -1;
    }
}
