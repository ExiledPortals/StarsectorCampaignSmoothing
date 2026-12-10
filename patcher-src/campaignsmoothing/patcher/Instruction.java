package campaignsmoothing.patcher;

final class Instruction {

    static final int NO_VARIABLE = -1;

    final int opcode;
    final int variable;
    final String owner;
    final String name;
    final String descriptor;

    Instruction(int opcode, int variable, String owner, String name, String descriptor) {
        this.opcode = opcode;
        this.variable = variable;
        this.owner = owner;
        this.name = name;
        this.descriptor = descriptor;
    }

    boolean is(int expectedOpcode, int expectedVariable) {
        return opcode == expectedOpcode && variable == expectedVariable;
    }
}
