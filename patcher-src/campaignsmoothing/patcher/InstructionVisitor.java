package campaignsmoothing.patcher;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

abstract class InstructionVisitor extends MethodVisitor {

    private Instruction current;
    private Instruction previous;
    private Instruction beforePrevious;

    InstructionVisitor(MethodVisitor target) {
        super(Opcodes.ASM9, target);
    }

    void beforeInstruction(Instruction instruction) {
    }

    void afterInstruction(Instruction instruction) {
    }

    void visitCall(Instruction call, boolean isInterface) {
        super.visitMethodInsn(call.opcode, call.owner, call.name, call.descriptor, isInterface);
    }

    Instruction previousInstruction() {
        return previous;
    }

    Instruction instructionBeforePrevious() {
        return beforePrevious;
    }

    final void emitVariable(int opcode, int variable) {
        if (mv != null) {
            mv.visitVarInsn(opcode, variable);
        }
    }

    final void emitJump(int opcode, Label label) {
        if (mv != null) {
            mv.visitJumpInsn(opcode, label);
        }
    }

    final void emitCall(MethodCall call) {
        call.emitTo(mv);
    }

    private Instruction start(int opcode, int variable, String owner, String name, String descriptor) {
        return start(new Instruction(opcode, variable, owner, name, descriptor));
    }

    private Instruction start(Instruction instruction) {
        beforePrevious = previous;
        previous = current;
        current = instruction;
        beforeInstruction(current);
        return current;
    }

    private Instruction start(int opcode) {
        return start(opcode, Instruction.NO_VARIABLE, null, null, null);
    }

    @Override
    public void visitInsn(int opcode) {
        Instruction instruction = start(opcode);
        super.visitInsn(opcode);
        afterInstruction(instruction);
    }

    @Override
    public void visitIntInsn(int opcode, int operand) {
        Instruction instruction = start(opcode);
        super.visitIntInsn(opcode, operand);
        afterInstruction(instruction);
    }

    @Override
    public void visitVarInsn(int opcode, int variable) {
        Instruction instruction = start(opcode, variable, null, null, null);
        super.visitVarInsn(opcode, variable);
        afterInstruction(instruction);
    }

    @Override
    public void visitTypeInsn(int opcode, String type) {
        Instruction instruction = start(opcode, Instruction.NO_VARIABLE, type, null, null);
        super.visitTypeInsn(opcode, type);
        afterInstruction(instruction);
    }

    @Override
    public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
        Instruction instruction = start(opcode, Instruction.NO_VARIABLE, owner, name, descriptor);
        super.visitFieldInsn(opcode, owner, name, descriptor);
        afterInstruction(instruction);
    }

    @Override
    public final void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
        Instruction instruction = start(opcode, Instruction.NO_VARIABLE, owner, name, descriptor);
        visitCall(instruction, isInterface);
        afterInstruction(instruction);
    }

    @Override
    public void visitInvokeDynamicInsn(String name, String descriptor, Handle bootstrapMethodHandle,
                                       Object... bootstrapMethodArguments) {
        Instruction instruction = start(Opcodes.INVOKEDYNAMIC, Instruction.NO_VARIABLE, null, name, descriptor);
        super.visitInvokeDynamicInsn(name, descriptor, bootstrapMethodHandle, bootstrapMethodArguments);
        afterInstruction(instruction);
    }

    @Override
    public void visitJumpInsn(int opcode, Label label) {
        Instruction instruction = start(opcode);
        super.visitJumpInsn(opcode, label);
        afterInstruction(instruction);
    }

    @Override
    public void visitLdcInsn(Object value) {
        Instruction instruction = start(new Instruction(Opcodes.LDC, Instruction.NO_VARIABLE, null, null, null, value));
        super.visitLdcInsn(value);
        afterInstruction(instruction);
    }

    @Override
    public void visitIincInsn(int variable, int increment) {
        Instruction instruction = start(Opcodes.IINC, variable, null, null, null);
        super.visitIincInsn(variable, increment);
        afterInstruction(instruction);
    }

    @Override
    public void visitTableSwitchInsn(int min, int max, Label defaultLabel, Label... labels) {
        Instruction instruction = start(Opcodes.TABLESWITCH);
        super.visitTableSwitchInsn(min, max, defaultLabel, labels);
        afterInstruction(instruction);
    }

    @Override
    public void visitLookupSwitchInsn(Label defaultLabel, int[] keys, Label[] labels) {
        Instruction instruction = start(Opcodes.LOOKUPSWITCH);
        super.visitLookupSwitchInsn(defaultLabel, keys, labels);
        afterInstruction(instruction);
    }

    @Override
    public void visitMultiANewArrayInsn(String descriptor, int numDimensions) {
        Instruction instruction = start(Opcodes.MULTIANEWARRAY, Instruction.NO_VARIABLE, null, null, descriptor);
        super.visitMultiANewArrayInsn(descriptor, numDimensions);
        afterInstruction(instruction);
    }
}
