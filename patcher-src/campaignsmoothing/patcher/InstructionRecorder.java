package campaignsmoothing.patcher;

import java.util.ArrayList;
import java.util.List;

class InstructionRecorder extends InstructionVisitor {
    final List<Instruction> instructions = new ArrayList<>();

    InstructionRecorder() {
        super(null);
    }

    @Override
    void beforeInstruction(Instruction instruction) {
        instructions.add(instruction);
    }
}
