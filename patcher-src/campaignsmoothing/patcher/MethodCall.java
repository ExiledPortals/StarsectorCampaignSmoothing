package campaignsmoothing.patcher;

import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

final class MethodCall {

    final int opcode;
    final String owner;
    final String name;
    final String descriptor;

    private MethodCall(int opcode, String owner, String name, String descriptor) {
        this.opcode = opcode;
        this.owner = owner;
        this.name = name;
        this.descriptor = descriptor;
    }

    static MethodCall onInterface(String owner, String name, String descriptor) {
        return new MethodCall(Opcodes.INVOKEINTERFACE, owner, name, descriptor);
    }

    static MethodCall onClass(String owner, String name, String descriptor) {
        return new MethodCall(Opcodes.INVOKEVIRTUAL, owner, name, descriptor);
    }

    static MethodCall constructor(String owner, String descriptor) {
        return new MethodCall(Opcodes.INVOKESPECIAL, owner, "<init>", descriptor);
    }

    static MethodCall staticMethod(String owner, String name, String descriptor) {
        return new MethodCall(Opcodes.INVOKESTATIC, owner, name, descriptor);
    }

    boolean matches(int callOpcode, String callOwner, String callName, String callDescriptor) {
        return opcode == callOpcode && owner.equals(callOwner) && name.equals(callName)
                && descriptor.equals(callDescriptor);
    }

    boolean matches(Instruction instruction) {
        return matches(instruction.opcode, instruction.owner, instruction.name, instruction.descriptor);
    }

    void emitTo(MethodVisitor method) {
        if (method != null) {
            method.visitMethodInsn(opcode, owner, name, descriptor, opcode == Opcodes.INVOKEINTERFACE);
        }
    }

    static boolean isStaticCallTo(Instruction instruction, String owner) {
        return instruction.opcode == Opcodes.INVOKESTATIC && owner.equals(instruction.owner);
    }
}
