package campaignsmoothing.patcher;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class FastForwardPatch implements ClassFileTransformer {

    public static final String STATUS_PROPERTY = "campaignsmoothing.agent.fastForward";

    static final String TARGET_CLASS = "com/fs/starfarer/campaign/CampaignState";
    static final String HOOK_CLASS = "campaignsmoothing/agent/FastForwardHook";

    private static final String TARGET_METHOD = "advance";
    private static final String ENGINE_CLASS = "com/fs/starfarer/campaign/CampaignEngine";
    private static final String ENGINE_ADVANCE = "advance";
    private static final String STEPS_METHOD = "stepsThisFrame";
    private static final String STEPS_DESCRIPTOR = "(IF)I";
    private static final String SCALE_METHOD = "scaleStepAmount";
    private static final String SCALE_DESCRIPTOR = "(F)F";
    private static final int FRAME_AMOUNT_SLOT = 1;

    public FastForwardPatch() {
        System.setProperty(STATUS_PROPERTY, "waiting for " + TARGET_CLASS.replace('/', '.') + " to load");
    }

    @Override
    public byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined,
                            ProtectionDomain protectionDomain, byte[] classBytes) {
        if (!TARGET_CLASS.equals(className)) {
            return null;
        }
        try {
            byte[] patchedBytes = patch(classBytes);
            System.setProperty(STATUS_PROPERTY, patchedBytes != null
                    ? "patched CampaignState.advance"
                    : "skipped: CampaignState.advance doesn't have the vanilla fast-forward loop, so another patch"
                    + " or a game update changed it");
            return patchedBytes;
        } catch (RuntimeException failure) {
            System.setProperty(STATUS_PROPERTY, "skipped after an error: " + failure);
            return null;
        }
    }

    static byte[] patch(byte[] classBytes) {
        ClassReader reader = new ClassReader(classBytes);
        List<LoopSite> loopSites = findLoopSites(reader);
        if (loopSites.size() != 1) {
            return null;
        }
        LoopSite loopSite = loopSites.get(0);
        ClassWriter writer = new ClassWriter(reader, 0);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                return loopSite.isIn(name, descriptor) ? new LoopRewriter(method, loopSite) : method;
            }
        }, 0);
        return writer.toByteArray();
    }

    static List<LoopSite> findLoopSites(ClassReader reader) {
        List<LoopSite> loopSites = new ArrayList<>();
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                if (!TARGET_METHOD.equals(name) || !isFloatAndInputDescriptor(descriptor)) {
                    return null;
                }
                return new InstructionRecorder() {
                    @Override
                    public void visitEnd() {
                        LoopSite loopSite = locate(name, descriptor, instructions);
                        if (loopSite != null) {
                            loopSites.add(loopSite);
                        }
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return loopSites;
    }

    static void recordInstructions(ClassReader reader, String methodName, String methodDescriptor,
                                   List<Instruction> recorded) {
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                if (!methodName.equals(name) || !methodDescriptor.equals(descriptor)) {
                    return null;
                }
                return new InstructionRecorder() {
                    @Override
                    public void visitEnd() {
                        recorded.addAll(instructions);
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
    }

    private static boolean isFloatAndInputDescriptor(String descriptor) {
        return descriptor.startsWith("(FL") && descriptor.endsWith(";)V") && descriptor.indexOf(';') == descriptor.length() - 3;
    }

    private static LoopSite locate(String methodName, String methodDescriptor, List<Instruction> instructions) {
        int engineAdvance = -1;
        for (int index = 0; index < instructions.size(); index++) {
            Instruction instruction = instructions.get(index);
            if (instruction.opcode == Opcodes.INVOKESTATIC && HOOK_CLASS.equals(instruction.owner)) {
                return null;
            }
            if (instruction.opcode == Opcodes.INVOKEVIRTUAL && ENGINE_CLASS.equals(instruction.owner)
                    && ENGINE_ADVANCE.equals(instruction.name) && isFloatAndInputDescriptor(instruction.descriptor)) {
                if (engineAdvance >= 0) {
                    return null;
                }
                engineAdvance = index;
            }
        }
        if (engineAdvance < 0) {
            return null;
        }
        int amountMultiply = findAmountMultiply(instructions, engineAdvance);
        if (amountMultiply < 0) {
            return null;
        }
        int loopCounterSlot = -1;
        int stepCountSlot = -1;
        for (int index = engineAdvance + 1; index + 2 < instructions.size(); index++) {
            Instruction counter = instructions.get(index);
            Instruction bound = instructions.get(index + 1);
            Instruction comparison = instructions.get(index + 2);
            if (counter.opcode == Opcodes.ILOAD && bound.opcode == Opcodes.ILOAD
                    && (comparison.opcode == Opcodes.IF_ICMPLT || comparison.opcode == Opcodes.IF_ICMPGE)
                    && instructions.get(index - 1).opcode == Opcodes.IINC
                    && instructions.get(index - 1).var == counter.var) {
                loopCounterSlot = counter.var;
                stepCountSlot = bound.var;
                break;
            }
        }
        if (loopCounterSlot < 0) {
            return null;
        }
        int loopStart = -1;
        for (int index = amountMultiply - 1; index > 0; index--) {
            Instruction store = instructions.get(index);
            if (store.opcode == Opcodes.ISTORE && store.var == loopCounterSlot
                    && instructions.get(index - 1).opcode == Opcodes.ICONST_0) {
                loopStart = index - 1;
                break;
            }
        }
        if (loopStart < 0 || !roundsSpeedupIntoSlot(instructions, loopStart, stepCountSlot)) {
            return null;
        }
        return new LoopSite(methodName, methodDescriptor, loopStart, amountMultiply, stepCountSlot,
                instructions.size());
    }

    private static int findAmountMultiply(List<Instruction> instructions, int engineAdvance) {
        for (int index = engineAdvance - 1; index >= 2; index--) {
            if (instructions.get(index).opcode == Opcodes.FMUL) {
                Instruction frameAmount = instructions.get(index - 2);
                Instruction stepScale = instructions.get(index - 1);
                boolean multipliesFrameAmount = frameAmount.opcode == Opcodes.FLOAD
                        && frameAmount.var == FRAME_AMOUNT_SLOT && stepScale.opcode == Opcodes.FLOAD;
                return multipliesFrameAmount ? index : -1;
            }
        }
        return -1;
    }

    private static boolean roundsSpeedupIntoSlot(List<Instruction> instructions, int loopStart, int stepCountSlot) {
        for (int index = 0; index + 1 < loopStart; index++) {
            Instruction round = instructions.get(index);
            Instruction store = instructions.get(index + 1);
            if (round.opcode == Opcodes.INVOKESTATIC && "java/lang/Math".equals(round.owner)
                    && "round".equals(round.name) && "(F)I".equals(round.descriptor)
                    && store.opcode == Opcodes.ISTORE && store.var == stepCountSlot) {
                return true;
            }
        }
        return false;
    }

    static final class LoopSite {
        final String methodName;
        final String methodDescriptor;
        final int loopStartInstruction;
        final int amountMultiplyInstruction;
        final int stepCountSlot;
        final int originalInstructionCount;

        LoopSite(String methodName, String methodDescriptor, int loopStartInstruction, int amountMultiplyInstruction,
                 int stepCountSlot, int originalInstructionCount) {
            this.methodName = methodName;
            this.methodDescriptor = methodDescriptor;
            this.loopStartInstruction = loopStartInstruction;
            this.amountMultiplyInstruction = amountMultiplyInstruction;
            this.stepCountSlot = stepCountSlot;
            this.originalInstructionCount = originalInstructionCount;
        }

        boolean isIn(String name, String descriptor) {
            return methodName.equals(name) && methodDescriptor.equals(descriptor);
        }
    }

    static final class Instruction {
        final int opcode;
        final int var;
        final String owner;
        final String name;
        final String descriptor;

        Instruction(int opcode, int var, String owner, String name, String descriptor) {
            this.opcode = opcode;
            this.var = var;
            this.owner = owner;
            this.name = name;
            this.descriptor = descriptor;
        }
    }

    private abstract static class InstructionCounter extends MethodVisitor {

        InstructionCounter(MethodVisitor target) {
            super(Opcodes.ASM9, target);
        }

        abstract void beforeInstruction(int opcode, int var, String owner, String name, String descriptor);

        void afterInstruction() {
        }

        @Override
        public void visitInsn(int opcode) {
            beforeInstruction(opcode, -1, null, null, null);
            super.visitInsn(opcode);
            afterInstruction();
        }

        @Override
        public void visitIntInsn(int opcode, int operand) {
            beforeInstruction(opcode, -1, null, null, null);
            super.visitIntInsn(opcode, operand);
            afterInstruction();
        }

        @Override
        public void visitVarInsn(int opcode, int var) {
            beforeInstruction(opcode, var, null, null, null);
            super.visitVarInsn(opcode, var);
            afterInstruction();
        }

        @Override
        public void visitTypeInsn(int opcode, String type) {
            beforeInstruction(opcode, -1, type, null, null);
            super.visitTypeInsn(opcode, type);
            afterInstruction();
        }

        @Override
        public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
            beforeInstruction(opcode, -1, owner, name, descriptor);
            super.visitFieldInsn(opcode, owner, name, descriptor);
            afterInstruction();
        }

        @Override
        public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
            beforeInstruction(opcode, -1, owner, name, descriptor);
            super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
            afterInstruction();
        }

        @Override
        public void visitInvokeDynamicInsn(String name, String descriptor, Handle bootstrapMethodHandle,
                                           Object... bootstrapMethodArguments) {
            beforeInstruction(Opcodes.INVOKEDYNAMIC, -1, null, name, descriptor);
            super.visitInvokeDynamicInsn(name, descriptor, bootstrapMethodHandle, bootstrapMethodArguments);
            afterInstruction();
        }

        @Override
        public void visitJumpInsn(int opcode, Label label) {
            beforeInstruction(opcode, -1, null, null, null);
            super.visitJumpInsn(opcode, label);
            afterInstruction();
        }

        @Override
        public void visitLdcInsn(Object value) {
            beforeInstruction(Opcodes.LDC, -1, null, null, null);
            super.visitLdcInsn(value);
            afterInstruction();
        }

        @Override
        public void visitIincInsn(int var, int increment) {
            beforeInstruction(Opcodes.IINC, var, null, null, null);
            super.visitIincInsn(var, increment);
            afterInstruction();
        }

        @Override
        public void visitTableSwitchInsn(int min, int max, Label defaultLabel, Label... labels) {
            beforeInstruction(Opcodes.TABLESWITCH, -1, null, null, null);
            super.visitTableSwitchInsn(min, max, defaultLabel, labels);
            afterInstruction();
        }

        @Override
        public void visitLookupSwitchInsn(Label defaultLabel, int[] keys, Label[] labels) {
            beforeInstruction(Opcodes.LOOKUPSWITCH, -1, null, null, null);
            super.visitLookupSwitchInsn(defaultLabel, keys, labels);
            afterInstruction();
        }

        @Override
        public void visitMultiANewArrayInsn(String descriptor, int numDimensions) {
            beforeInstruction(Opcodes.MULTIANEWARRAY, -1, null, null, descriptor);
            super.visitMultiANewArrayInsn(descriptor, numDimensions);
            afterInstruction();
        }
    }

    private static class InstructionRecorder extends InstructionCounter {
        final List<Instruction> instructions = new ArrayList<>();

        InstructionRecorder() {
            super(null);
        }

        @Override
        void beforeInstruction(int opcode, int var, String owner, String name, String descriptor) {
            instructions.add(new Instruction(opcode, var, owner, name, descriptor));
        }
    }

    private static final class LoopRewriter extends InstructionCounter {
        private final LoopSite loopSite;
        private int instructionIndex = -1;

        LoopRewriter(MethodVisitor target, LoopSite loopSite) {
            super(target);
            this.loopSite = loopSite;
        }

        @Override
        void beforeInstruction(int opcode, int var, String owner, String name, String descriptor) {
            instructionIndex++;
            if (instructionIndex == loopSite.loopStartInstruction) {
                mv.visitVarInsn(Opcodes.ILOAD, loopSite.stepCountSlot);
                mv.visitVarInsn(Opcodes.FLOAD, FRAME_AMOUNT_SLOT);
                mv.visitMethodInsn(Opcodes.INVOKESTATIC, HOOK_CLASS, STEPS_METHOD, STEPS_DESCRIPTOR, false);
                mv.visitVarInsn(Opcodes.ISTORE, loopSite.stepCountSlot);
            }
        }

        @Override
        void afterInstruction() {
            if (instructionIndex == loopSite.amountMultiplyInstruction) {
                mv.visitMethodInsn(Opcodes.INVOKESTATIC, HOOK_CLASS, SCALE_METHOD, SCALE_DESCRIPTOR, false);
            }
        }

        @Override
        public void visitMaxs(int maxStack, int maxLocals) {
            super.visitMaxs(maxStack + 2, maxLocals);
        }
    }
}
