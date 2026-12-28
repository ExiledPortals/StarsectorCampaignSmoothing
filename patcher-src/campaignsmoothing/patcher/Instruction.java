package campaignsmoothing.patcher;

import org.objectweb.asm.Opcodes;

final class Instruction {

    static final int NO_VARIABLE = -1;

    final int opcode;
    final int variable;
    final String owner;
    final String name;
    final String descriptor;
    final Object constant;

    Instruction(int opcode, int variable, String owner, String name, String descriptor) {
        this(opcode, variable, owner, name, descriptor, null);
    }

    Instruction(int opcode, int variable, String owner, String name, String descriptor, Object constant) {
        this.opcode = opcode;
        this.variable = variable;
        this.owner = owner;
        this.name = name;
        this.descriptor = descriptor;
        this.constant = constant;
    }

    boolean is(int expectedOpcode, int expectedVariable) {
        return opcode == expectedOpcode && variable == expectedVariable;
    }

    boolean loadsConstant(Object expected) {
        return opcode == Opcodes.LDC && expected.equals(constant);
    }

    boolean changesControlFlow() {
        return (opcode >= Opcodes.IFEQ && opcode <= Opcodes.RETURN) || opcode == Opcodes.IFNULL
                || opcode == Opcodes.IFNONNULL || opcode == Opcodes.ATHROW;
    }
}
