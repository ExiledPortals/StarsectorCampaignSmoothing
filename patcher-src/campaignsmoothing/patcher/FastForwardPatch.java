package campaignsmoothing.patcher;

import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class FastForwardPatch extends GamePatch {

    public static final String STATUS_PROPERTY = "campaignsmoothing.agent.fastForward";

    static final String TARGET_CLASS = "com/fs/starfarer/campaign/CampaignState";
    static final String HOOK_CLASS = "campaignsmoothing/agent/FastForwardHook";

    private static final String TARGET_METHOD = "advance";
    private static final String ENGINE_CLASS = "com/fs/starfarer/campaign/CampaignEngine";
    private static final String ENGINE_ADVANCE = "advance";
    private static final MethodCall STEPS_HOOK = MethodCall.staticMethod(HOOK_CLASS, "stepsThisFrame", "(IF)I");
    private static final MethodCall SCALE_HOOK = MethodCall.staticMethod(HOOK_CLASS, "scaleStepAmount", "(F)F");
    private static final MethodCall STEP_FINISHED_HOOK = MethodCall.staticMethod(HOOK_CLASS, "stepFinished", "()V");
    private static final MethodCall ROUND = MethodCall.staticMethod("java/lang/Math", "round", "(F)I");
    private static final int FRAME_AMOUNT_SLOT = 1;
    private static final int NOT_FOUND = -1;

    public FastForwardPatch() {
        super(STATUS_PROPERTY, TARGET_CLASS);
    }

    @Override
    Outcome patchTarget(byte[] classBytes) {
        return Outcome.of(patch(classBytes), "patched CampaignState.advance",
                "CampaignState.advance doesn't have the vanilla fast-forward loop, so another patch or a game update"
                        + " changed it");
    }

    static byte[] patch(byte[] classBytes) {
        List<LoopSite> loopSites = findLoopSites(classBytes);
        if (loopSites.size() != 1) {
            return null;
        }
        LoopSite loopSite = loopSites.get(0);
        return ClassPatching.rewrite(classBytes, 0, (name, descriptor, method) ->
                loopSite.isIn(name, descriptor) ? new LoopRewriter(method, loopSite) : method);
    }

    static List<LoopSite> findLoopSites(byte[] classBytes) {
        List<LoopSite> loopSites = new ArrayList<>();
        ClassPatching.scan(classBytes, (name, descriptor) -> {
            if (!TARGET_METHOD.equals(name) || !ClassPatching.takesFloatAndOneObject(descriptor)) {
                return null;
            }
            return new InstructionRecorder() {
                @Override
                public void visitEnd() {
                    LoopSite loopSite = locate(name, descriptor, this);
                    if (loopSite != null) {
                        loopSites.add(loopSite);
                    }
                }
            };
        });
        return loopSites;
    }

    static List<Instruction> recordInstructions(byte[] classBytes, String methodName, String methodDescriptor) {
        List<Instruction> recorded = new ArrayList<>();
        ClassPatching.scan(classBytes, (name, descriptor) -> {
            if (!methodName.equals(name) || !methodDescriptor.equals(descriptor)) {
                return null;
            }
            return new InstructionRecorder() {
                @Override
                public void visitEnd() {
                    recorded.addAll(instructions);
                }
            };
        });
        return recorded;
    }

    private static LoopSite locate(String methodName, String methodDescriptor, InstructionRecorder recorder) {
        List<Instruction> instructions = recorder.instructions;
        int engineAdvance = NOT_FOUND;
        for (int index = 0; index < instructions.size(); index++) {
            Instruction instruction = instructions.get(index);
            if (MethodCall.isStaticCallTo(instruction, HOOK_CLASS)) {
                return null;
            }
            if (isEngineAdvance(instruction)) {
                if (engineAdvance != NOT_FOUND) {
                    return null;
                }
                engineAdvance = index;
            }
        }
        if (engineAdvance == NOT_FOUND) {
            return null;
        }
        int amountMultiply = findAmountMultiply(instructions, engineAdvance);
        if (amountMultiply == NOT_FOUND) {
            return null;
        }
        int loopCounterSlot = NOT_FOUND;
        int stepCountSlot = NOT_FOUND;
        for (int index = engineAdvance + 1; index + 2 < instructions.size(); index++) {
            Instruction counter = instructions.get(index);
            Instruction bound = instructions.get(index + 1);
            Instruction comparison = instructions.get(index + 2);
            if (counter.opcode == Opcodes.ILOAD && bound.opcode == Opcodes.ILOAD
                    && (comparison.opcode == Opcodes.IF_ICMPLT || comparison.opcode == Opcodes.IF_ICMPGE)
                    && instructions.get(index - 1).is(Opcodes.IINC, counter.variable)) {
                loopCounterSlot = counter.variable;
                stepCountSlot = bound.variable;
                break;
            }
        }
        if (loopCounterSlot == NOT_FOUND) {
            return null;
        }
        int loopStart = NOT_FOUND;
        for (int index = amountMultiply - 1; index > 0; index--) {
            if (instructions.get(index).is(Opcodes.ISTORE, loopCounterSlot)
                    && instructions.get(index - 1).opcode == Opcodes.ICONST_0) {
                loopStart = index - 1;
                break;
            }
        }
        if (loopStart == NOT_FOUND || !roundsSpeedupIntoSlot(instructions, loopStart, stepCountSlot)) {
            return null;
        }
        int stepsHook = firstStepCountReadBefore(recorder, loopStart, stepCountSlot);
        return new LoopSite(methodName, methodDescriptor, stepsHook, amountMultiply, engineAdvance, stepCountSlot,
                instructions.size());
    }

    private static int firstStepCountReadBefore(InstructionRecorder recorder, int loopStart, int stepCountSlot) {
        List<Instruction> instructions = recorder.instructions;
        int lastStore = NOT_FOUND;
        for (int index = 0; index < loopStart; index++) {
            if (writesSlot(instructions.get(index), stepCountSlot)) {
                lastStore = index;
            }
        }
        for (int index = lastStore + 1; index < loopStart; index++) {
            if (instructions.get(index).is(Opcodes.ILOAD, stepCountSlot)) {
                return alwaysReachesLoop(recorder, index, loopStart, stepCountSlot) ? index : loopStart;
            }
        }
        return loopStart;
    }

    private static boolean alwaysReachesLoop(InstructionRecorder recorder, int from, int loopStart, int stepCountSlot) {
        for (int index = from; index < loopStart; index++) {
            Instruction instruction = recorder.instructions.get(index);
            if (changesControlFlow(instruction.opcode) || writesSlot(instruction, stepCountSlot)
                    || (index > from && recorder.isJumpTarget(index))) {
                return false;
            }
        }
        return !recorder.isJumpTarget(loopStart);
    }

    private static boolean writesSlot(Instruction instruction, int slot) {
        return instruction.is(Opcodes.ISTORE, slot) || instruction.is(Opcodes.IINC, slot);
    }

    private static boolean changesControlFlow(int opcode) {
        return (opcode >= Opcodes.IFEQ && opcode <= Opcodes.RETURN) || opcode == Opcodes.ATHROW
                || opcode == Opcodes.IFNULL || opcode == Opcodes.IFNONNULL;
    }

    private static boolean isEngineAdvance(Instruction instruction) {
        return instruction.opcode == Opcodes.INVOKEVIRTUAL && ENGINE_CLASS.equals(instruction.owner)
                && ENGINE_ADVANCE.equals(instruction.name) && ClassPatching.takesFloatAndOneObject(instruction.descriptor);
    }

    private static int findAmountMultiply(List<Instruction> instructions, int engineAdvance) {
        for (int index = engineAdvance - 1; index >= 2; index--) {
            if (instructions.get(index).opcode == Opcodes.FMUL) {
                Instruction frameAmount = instructions.get(index - 2);
                Instruction stepScale = instructions.get(index - 1);
                boolean multipliesFrameAmount = frameAmount.is(Opcodes.FLOAD, FRAME_AMOUNT_SLOT)
                        && stepScale.opcode == Opcodes.FLOAD;
                return multipliesFrameAmount ? index : NOT_FOUND;
            }
        }
        return NOT_FOUND;
    }

    private static boolean roundsSpeedupIntoSlot(List<Instruction> instructions, int loopStart, int stepCountSlot) {
        for (int index = 0; index + 1 < loopStart; index++) {
            if (ROUND.matches(instructions.get(index)) && instructions.get(index + 1).is(Opcodes.ISTORE, stepCountSlot)) {
                return true;
            }
        }
        return false;
    }

    static final class LoopSite {
        final String methodName;
        final String methodDescriptor;
        final int stepsHookInstruction;
        final int amountMultiplyInstruction;
        final int engineAdvanceInstruction;
        final int stepCountSlot;
        final int originalInstructionCount;

        LoopSite(String methodName, String methodDescriptor, int stepsHookInstruction, int amountMultiplyInstruction,
                 int engineAdvanceInstruction, int stepCountSlot, int originalInstructionCount) {
            this.methodName = methodName;
            this.methodDescriptor = methodDescriptor;
            this.stepsHookInstruction = stepsHookInstruction;
            this.amountMultiplyInstruction = amountMultiplyInstruction;
            this.engineAdvanceInstruction = engineAdvanceInstruction;
            this.stepCountSlot = stepCountSlot;
            this.originalInstructionCount = originalInstructionCount;
        }

        boolean isIn(String name, String descriptor) {
            return methodName.equals(name) && methodDescriptor.equals(descriptor);
        }
    }

    private static final class LoopRewriter extends InstructionVisitor {
        private final LoopSite loopSite;
        private int instructionIndex = NOT_FOUND;

        LoopRewriter(MethodVisitor target, LoopSite loopSite) {
            super(target);
            this.loopSite = loopSite;
        }

        @Override
        void beforeInstruction(Instruction instruction) {
            instructionIndex++;
            if (instructionIndex == loopSite.stepsHookInstruction) {
                emitVariable(Opcodes.ILOAD, loopSite.stepCountSlot);
                emitVariable(Opcodes.FLOAD, FRAME_AMOUNT_SLOT);
                emitCall(STEPS_HOOK);
                emitVariable(Opcodes.ISTORE, loopSite.stepCountSlot);
            }
        }

        @Override
        void afterInstruction(Instruction instruction) {
            if (instructionIndex == loopSite.amountMultiplyInstruction) {
                emitCall(SCALE_HOOK);
            } else if (instructionIndex == loopSite.engineAdvanceInstruction) {
                emitCall(STEP_FINISHED_HOOK);
            }
        }

        @Override
        public void visitMaxs(int maxStack, int maxLocals) {
            super.visitMaxs(maxStack + 2, maxLocals);
        }
    }
}
