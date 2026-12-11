package campaignsmoothing.patcher;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.objectweb.asm.Label;

class InstructionRecorder extends InstructionVisitor {
    final List<Instruction> instructions = new ArrayList<>();
    private final List<Label> labelsBeforeNextInstruction = new ArrayList<>();
    private final Map<Label, Integer> labelPositions = new HashMap<>();
    private final Set<Label> jumpTargets = new HashSet<>();

    InstructionRecorder() {
        super(null);
    }

    @Override
    void beforeInstruction(Instruction instruction) {
        for (Label label : labelsBeforeNextInstruction) {
            labelPositions.put(label, instructions.size());
        }
        labelsBeforeNextInstruction.clear();
        instructions.add(instruction);
    }

    @Override
    public void visitLabel(Label label) {
        labelsBeforeNextInstruction.add(label);
    }

    @Override
    public void visitJumpInsn(int opcode, Label label) {
        jumpTargets.add(label);
        super.visitJumpInsn(opcode, label);
    }

    @Override
    public void visitTableSwitchInsn(int min, int max, Label defaultLabel, Label... labels) {
        jumpTargets.add(defaultLabel);
        jumpTargets.addAll(List.of(labels));
        super.visitTableSwitchInsn(min, max, defaultLabel, labels);
    }

    @Override
    public void visitLookupSwitchInsn(Label defaultLabel, int[] keys, Label[] labels) {
        jumpTargets.add(defaultLabel);
        jumpTargets.addAll(List.of(labels));
        super.visitLookupSwitchInsn(defaultLabel, keys, labels);
    }

    @Override
    public void visitTryCatchBlock(Label start, Label end, Label handler, String type) {
        jumpTargets.add(handler);
        super.visitTryCatchBlock(start, end, handler, type);
    }

    boolean isJumpTarget(int instructionIndex) {
        for (Label target : jumpTargets) {
            Integer position = labelPositions.get(target);
            if (position != null && position == instructionIndex) {
                return true;
            }
        }
        return false;
    }
}
