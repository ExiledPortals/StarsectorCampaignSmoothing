package campaignsmoothing.patcher;

import static campaignsmoothing.patcher.PatchTestKit.check;

import java.io.IOException;
import java.util.List;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class FastForwardPatchTest {

    private static final MethodCall OTHER_PATCH_HOOK = MethodCall.staticMethod("other/Patch", "beginFrame", "(I)V");

    public static void main(String[] gameJars) throws IOException {
        for (String gameJar : gameJars) {
            byte[] original = PatchTestKit.readClass(gameJar, FastForwardPatch.TARGET_CLASS);
            findsTheOneFastForwardLoop(gameJar, original);
            insertsTheHookCalls(gameJar, original);
            leavesAnAlreadyPatchedClassAlone(gameJar, original);
            countsTheStepsBeforeAnotherPatchReadsTheStepCount(gameJar, original);
            keepsTheStepsHookAtTheLoopWhenTheReadIsInABranch(gameJar, original);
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
        List<Instruction> instructions = PatchTestKit.recordInstructions(patched, loopSite.methodName,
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
        int originalSize = PatchTestKit.recordInstructions(original, loopSite.methodName, loopSite.methodDescriptor)
                .size();
        check(instructions.size() == originalSize + 6,
                gameJar + ": only the six hook instructions were added");
    }

    private static void countsTheStepsBeforeAnotherPatchReadsTheStepCount(String gameJar, byte[] original) {
        FastForwardPatch.LoopSite loopSite = FastForwardPatch.findLoopSites(original).get(0);
        byte[] withReader = insertStepCountRead(original, loopSite, false);
        byte[] patched = FastForwardPatch.patch(withReader);
        check(patched != null, gameJar + ": patch applies over another patch's step count read");
        if (patched == null) {
            return;
        }
        List<Instruction> instructions = PatchTestKit.recordInstructions(patched, loopSite.methodName,
                loopSite.methodDescriptor);
        int stepsCall = indexOfHookCall(instructions, "stepsThisFrame");
        int otherRead = indexOfCall(instructions, OTHER_PATCH_HOOK);
        check(stepsCall >= 0 && otherRead == stepsCall + 3
                        && instructions.get(stepsCall + 1).is(Opcodes.ISTORE, loopSite.stepCountSlot)
                        && instructions.get(stepsCall + 2).is(Opcodes.ILOAD, loopSite.stepCountSlot),
                gameJar + ": the step count hook runs just before another patch reads the step count ahead of the loop");
    }

    private static void keepsTheStepsHookAtTheLoopWhenTheReadIsInABranch(String gameJar, byte[] original) {
        FastForwardPatch.LoopSite loopSite = FastForwardPatch.findLoopSites(original).get(0);
        byte[] patched = FastForwardPatch.patch(insertStepCountRead(original, loopSite, true));
        check(patched != null, gameJar + ": patch applies over a step count read inside a branch");
        if (patched == null) {
            return;
        }
        List<Instruction> instructions = PatchTestKit.recordInstructions(patched, loopSite.methodName,
                loopSite.methodDescriptor);
        int stepsCall = indexOfHookCall(instructions, "stepsThisFrame");
        check(stepsCall >= 0 && instructions.get(stepsCall + 2).opcode == Opcodes.ICONST_0
                        && instructions.get(stepsCall + 3).opcode == Opcodes.ISTORE,
                gameJar + ": a read only some paths reach leaves the step count hook at the loop start");
    }

    private static byte[] insertStepCountRead(byte[] original, FastForwardPatch.LoopSite loopSite, boolean inBranch) {
        ClassReader reader = new ClassReader(original);
        ClassWriter writer = new ClassWriter(0);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                if (!loopSite.isIn(name, descriptor)) {
                    return method;
                }
                return new InstructionVisitor(method) {
                    private int stores;
                    private int index = -1;

                    @Override
                    void beforeInstruction(Instruction instruction) {
                        index++;
                        if (!inBranch && index == loopSite.stepsHookInstruction) {
                            emitRead();
                        }
                    }

                    @Override
                    void afterInstruction(Instruction instruction) {
                        if (inBranch && instruction.is(Opcodes.ISTORE, loopSite.stepCountSlot) && ++stores == 3) {
                            emitRead();
                        }
                    }

                    private void emitRead() {
                        emitVariable(Opcodes.ILOAD, loopSite.stepCountSlot);
                        emitCall(OTHER_PATCH_HOOK);
                    }

                    @Override
                    public void visitMaxs(int maxStack, int maxLocals) {
                        super.visitMaxs(maxStack + 1, maxLocals);
                    }
                };
            }
        }, 0);
        return writer.toByteArray();
    }

    private static int indexOfCall(List<Instruction> instructions, MethodCall call) {
        for (int index = 0; index < instructions.size(); index++) {
            if (call.matches(instructions.get(index))) {
                return index;
            }
        }
        return -1;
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
