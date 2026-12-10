package campaignsmoothing.patcher;

import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class DistantEntityPatch extends GamePatch {

    public static final String STATUS_PROPERTY = "campaignsmoothing.agent.distantEntities";

    static final String TARGET_CLASS = "com/fs/starfarer/campaign/BaseLocation";
    static final String HOOK_CLASS = "campaignsmoothing/agent/DistantEntityHook";
    static final String ENTITY_LOOP_METHOD = "advance";
    static final String BOOKKEEPING_LOOP_METHOD = "advanceEvenIfPaused";

    private static final String ENTITY_INTERFACE = "com/fs/starfarer/campaign/CampaignEntity";
    private static final String ORBIT_INTERFACE = "com/fs/starfarer/api/campaign/OrbitAPI";
    private static final String LOCATION_API = "Lcom/fs/starfarer/api/campaign/LocationAPI;";
    private static final String ENTITY_API = "Lcom/fs/starfarer/api/campaign/SectorEntityToken;";
    static final MethodCall ENTITY_ADVANCE = MethodCall.onInterface(ENTITY_INTERFACE, "advance", "(F)V");
    static final MethodCall ORBIT_ADVANCE = MethodCall.onInterface(ORBIT_INTERFACE, "advance", "(F)V");
    private static final MethodCall IS_EXPIRED = MethodCall.onInterface(ENTITY_INTERFACE, "isExpired", "()Z");
    private static final MethodCall GET_ORBIT = MethodCall.onInterface(ENTITY_INTERFACE, "getOrbit",
            "()L" + ORBIT_INTERFACE + ";");
    private static final String SET_CONTAINING_LOCATION = "setContainingLocation";
    private static final String GET_INDICATOR = "getIndicator";
    private static final MethodCall BEGIN_STEP_HOOK = MethodCall.staticMethod(HOOK_CLASS, "beginLocationStep",
            "(" + LOCATION_API + "F)V");
    private static final MethodCall SKIP_STEP_HOOK = MethodCall.staticMethod(HOOK_CLASS, "skipsEntityStep",
            "(" + ENTITY_API + "F)Z");
    private static final MethodCall ENTITY_HOOK = MethodCall.staticMethod(HOOK_CLASS, "advanceEntity",
            "(" + ENTITY_API + "F)V");
    private static final MethodCall ORBIT_HOOK = MethodCall.staticMethod(HOOK_CLASS, "advanceOrbit",
            "(L" + ORBIT_INTERFACE + ";F)V");
    private static final MethodCall BEGIN_BOOKKEEPING_HOOK = MethodCall.staticMethod(HOOK_CLASS,
            "beginBookkeepingStep", "(" + LOCATION_API + ")V");
    private static final MethodCall SKIP_BOOKKEEPING_HOOK = MethodCall.staticMethod(HOOK_CLASS, "skipsBookkeeping",
            "(" + ENTITY_API + ")Z");
    private static final MethodCall SKIP_INDICATOR_HOOK = MethodCall.staticMethod(HOOK_CLASS,
            "skipsIndicatorUpdate", "(" + ENTITY_API + ")Z");
    private static final int NO_LOOP = -1;
    private static final int AMOUNT_SLOT = 1;

    public DistantEntityPatch() {
        super(STATUS_PROPERTY, TARGET_CLASS);
    }

    @Override
    Outcome patchTarget(byte[] classBytes) {
        PatchSites sites = findPatchSites(classBytes);
        return Outcome.withStatus(patch(classBytes, sites), statusFor(sites));
    }

    static String statusFor(PatchSites sites) {
        if (sites.alreadyPatched) {
            return "skipped: BaseLocation is already patched";
        }
        if (sites.entityLoopMethod == null) {
            return "skipped: BaseLocation.advance doesn't have the vanilla entity loop, so another patch"
                    + " or a game update changed it";
        }
        if (sites.bookkeepingLoopMethod == null) {
            return "patched BaseLocation.advance; left advanceEvenIfPaused alone, as it doesn't have the vanilla"
                    + " entity loop";
        }
        if (sites.indicatorLoopNumber == NO_LOOP) {
            return "patched BaseLocation.advance and advanceEvenIfPaused; left the map marker loop alone, as"
                    + " advanceEvenIfPaused doesn't have the vanilla one";
        }
        return "patched BaseLocation.advance and advanceEvenIfPaused, map markers included";
    }

    static byte[] patch(byte[] classBytes) {
        return patch(classBytes, findPatchSites(classBytes));
    }

    private static byte[] patch(byte[] classBytes, PatchSites sites) {
        if (sites.entityLoopMethod == null) {
            return null;
        }
        return ClassPatching.rewrite(classBytes, 0, (name, descriptor, method) -> {
            if (sites.entityLoopMethod.equals(name + descriptor)) {
                return new EntityLoopRedirect(method);
            }
            if ((name + descriptor).equals(sites.bookkeepingLoopMethod)) {
                return new BookkeepingLoopSkip(method, sites.bookkeepingLoopNumber, sites.indicatorLoopNumber);
            }
            return method;
        });
    }

    static final class PatchSites {
        boolean alreadyPatched;
        String entityLoopMethod;
        String bookkeepingLoopMethod;
        int bookkeepingLoopNumber = NO_LOOP;
        int indicatorLoopNumber = NO_LOOP;
    }

    static PatchSites findPatchSites(byte[] classBytes) {
        List<String> entityLoopMethods = new ArrayList<>();
        List<String> bookkeepingLoopMethods = new ArrayList<>();
        List<Integer> bookkeepingLoopNumbers = new ArrayList<>();
        List<Integer> indicatorLoopNumbers = new ArrayList<>();
        PatchSites sites = new PatchSites();
        ClassPatching.scan(classBytes, (name, descriptor) -> {
            if (!descriptor.startsWith("(F") || !descriptor.endsWith(")V")) {
                return null;
            }
            if (ENTITY_LOOP_METHOD.equals(name)) {
                return new EntityLoopRedirect(null) {
                    @Override
                    public void visitEnd() {
                        sites.alreadyPatched |= callsHook;
                        if (entityAdvanceCalls == 1 && entityAdvanceRedirected && orbitAdvanceRedirected) {
                            entityLoopMethods.add(name + descriptor);
                        }
                    }
                };
            }
            if (BOOKKEEPING_LOOP_METHOD.equals(name)) {
                return new BookkeepingLoopSkip(null, NO_LOOP, NO_LOOP) {
                    @Override
                    public void visitEnd() {
                        sites.alreadyPatched |= callsHook;
                        if (bookkeepingLoops.size() == 1) {
                            bookkeepingLoopMethods.add(name + descriptor);
                            bookkeepingLoopNumbers.add(bookkeepingLoops.get(0));
                            indicatorLoopNumbers.add(indicatorLoops.size() == 1
                                    && indicatorLoops.get(0) < bookkeepingLoops.get(0) ? indicatorLoops.get(0) : NO_LOOP);
                        }
                    }
                };
            }
            return null;
        });
        if (sites.alreadyPatched || entityLoopMethods.size() != 1) {
            return sites;
        }
        sites.entityLoopMethod = entityLoopMethods.get(0);
        if (bookkeepingLoopMethods.size() == 1) {
            sites.bookkeepingLoopMethod = bookkeepingLoopMethods.get(0);
            sites.bookkeepingLoopNumber = bookkeepingLoopNumbers.get(0);
            sites.indicatorLoopNumber = indicatorLoopNumbers.get(0);
        }
        return sites;
    }

    private abstract static class HookedLoop extends InstructionVisitor {

        boolean callsHook;

        HookedLoop(MethodVisitor target) {
            super(target);
        }

        @Override
        void beforeInstruction(Instruction instruction) {
            if (MethodCall.isStaticCallTo(instruction, HOOK_CLASS)) {
                callsHook = true;
            }
        }
    }

    private static class EntityLoopRedirect extends HookedLoop {

        private enum ExpiredCheck { LOOKING, CHECKED, LIVE_BRANCH, NEXT_ENTITY_BRANCH, AT_LIVE_ENTITY, DONE }

        int entityAdvanceCalls;
        boolean entityAdvanceRedirected;
        boolean orbitAdvanceRedirected;
        private ExpiredCheck expiredCheck = ExpiredCheck.LOOKING;
        private int entityVariable;
        private Label liveEntityLabel;
        private Label nextEntityLabel;
        private Instruction entityOrbitCall;

        EntityLoopRedirect(MethodVisitor target) {
            super(target);
        }

        @Override
        public void visitCode() {
            super.visitCode();
            emitVariable(Opcodes.ALOAD, 0);
            emitVariable(Opcodes.FLOAD, AMOUNT_SLOT);
            emitCall(BEGIN_STEP_HOOK);
        }

        @Override
        void beforeInstruction(Instruction instruction) {
            super.beforeInstruction(instruction);
            if (expiredCheck == ExpiredCheck.CHECKED && instruction.opcode != Opcodes.IFEQ) {
                expiredCheck = ExpiredCheck.LOOKING;
            } else if (expiredCheck == ExpiredCheck.AT_LIVE_ENTITY) {
                expiredCheck = ExpiredCheck.DONE;
                emitVariable(Opcodes.ALOAD, entityVariable);
                emitVariable(Opcodes.FLOAD, AMOUNT_SLOT);
                emitCall(SKIP_STEP_HOOK);
                emitJump(Opcodes.IFNE, nextEntityLabel);
            }
        }

        @Override
        public void visitJumpInsn(int opcode, Label label) {
            super.visitJumpInsn(opcode, label);
            if (expiredCheck == ExpiredCheck.CHECKED) {
                liveEntityLabel = label;
                expiredCheck = ExpiredCheck.LIVE_BRANCH;
            } else if (expiredCheck == ExpiredCheck.LIVE_BRANCH) {
                nextEntityLabel = label;
                expiredCheck = opcode == Opcodes.GOTO ? ExpiredCheck.NEXT_ENTITY_BRANCH : ExpiredCheck.LOOKING;
            }
        }

        @Override
        public void visitLabel(Label label) {
            super.visitLabel(label);
            if (expiredCheck == ExpiredCheck.NEXT_ENTITY_BRANCH) {
                expiredCheck = label == liveEntityLabel ? ExpiredCheck.AT_LIVE_ENTITY : ExpiredCheck.LOOKING;
            }
        }

        @Override
        void visitCall(Instruction call, boolean isInterface) {
            Instruction loadedBefore = previousInstruction();
            if (expiredCheck == ExpiredCheck.LOOKING && loadedBefore != null
                    && loadedBefore.opcode == Opcodes.ALOAD && IS_EXPIRED.matches(call)) {
                entityVariable = loadedBefore.variable;
                expiredCheck = ExpiredCheck.CHECKED;
            }
            if (expiredCheck == ExpiredCheck.DONE && GET_ORBIT.matches(call) && loadedBefore != null
                    && loadedBefore.is(Opcodes.ALOAD, entityVariable)) {
                entityOrbitCall = call;
            }
            if (ENTITY_ADVANCE.matches(call)) {
                entityAdvanceCalls++;
                if (!entityAdvanceRedirected && advancesTheCheckedEntity()) {
                    entityAdvanceRedirected = true;
                    emitCall(ENTITY_HOOK);
                    return;
                }
            } else if (entityAdvanceRedirected && !orbitAdvanceRedirected && ORBIT_ADVANCE.matches(call)
                    && advancesTheEntitysOrbit()) {
                orbitAdvanceRedirected = true;
                emitCall(ORBIT_HOOK);
                return;
            }
            super.visitCall(call, isInterface);
        }

        private boolean advancesTheCheckedEntity() {
            Instruction receiver = instructionBeforePrevious();
            return expiredCheck == ExpiredCheck.DONE && receiver != null && receiver.is(Opcodes.ALOAD, entityVariable)
                    && passesTheStepAmount();
        }

        private boolean advancesTheEntitysOrbit() {
            return entityOrbitCall != null && instructionBeforePrevious() == entityOrbitCall && passesTheStepAmount();
        }

        private boolean passesTheStepAmount() {
            Instruction amount = previousInstruction();
            return amount != null && amount.is(Opcodes.FLOAD, AMOUNT_SLOT);
        }
    }

    private static class BookkeepingLoopSkip extends HookedLoop {

        private enum LoopHead { LOOKING, NULL_BRANCH, NEXT_ENTITY_BRANCH, AT_ENTITY, BODY_START }

        final List<Integer> bookkeepingLoops = new ArrayList<>();
        final List<Integer> indicatorLoops = new ArrayList<>();
        private final int loopToSkip;
        private final int indicatorLoopToSkip;
        private LoopHead loopHead = LoopHead.LOOKING;
        private int loopNumber;
        private int entityVariable;
        private Label entityLabel;
        private Label nextEntityLabel;

        BookkeepingLoopSkip(MethodVisitor target, int loopToSkip, int indicatorLoopToSkip) {
            super(target);
            this.loopToSkip = loopToSkip;
            this.indicatorLoopToSkip = indicatorLoopToSkip;
        }

        @Override
        public void visitCode() {
            super.visitCode();
            emitVariable(Opcodes.ALOAD, 0);
            emitCall(BEGIN_BOOKKEEPING_HOOK);
        }

        @Override
        void beforeInstruction(Instruction instruction) {
            super.beforeInstruction(instruction);
            if (loopHead == LoopHead.NULL_BRANCH && instruction.opcode != Opcodes.GOTO) {
                loopHead = LoopHead.LOOKING;
            } else if (loopHead == LoopHead.AT_ENTITY) {
                loopHead = LoopHead.BODY_START;
                if (loopNumber == loopToSkip || loopNumber == indicatorLoopToSkip) {
                    emitVariable(Opcodes.ALOAD, entityVariable);
                    emitCall(loopNumber == loopToSkip ? SKIP_BOOKKEEPING_HOOK : SKIP_INDICATOR_HOOK);
                    emitJump(Opcodes.IFNE, nextEntityLabel);
                }
            } else if (loopHead == LoopHead.BODY_START && isBranch(instruction.opcode)) {
                loopHead = LoopHead.LOOKING;
            }
        }

        @Override
        public void visitJumpInsn(int opcode, Label label) {
            super.visitJumpInsn(opcode, label);
            Instruction loadedBefore = previousInstruction();
            if (opcode == Opcodes.IFNONNULL && loadedBefore != null && loadedBefore.opcode == Opcodes.ALOAD) {
                entityVariable = loadedBefore.variable;
                entityLabel = label;
                loopHead = LoopHead.NULL_BRANCH;
            } else if (loopHead == LoopHead.NULL_BRANCH) {
                nextEntityLabel = label;
                loopHead = LoopHead.NEXT_ENTITY_BRANCH;
            }
        }

        @Override
        public void visitLabel(Label label) {
            super.visitLabel(label);
            if (loopHead == LoopHead.NEXT_ENTITY_BRANCH) {
                loopHead = LoopHead.LOOKING;
                if (label == entityLabel) {
                    loopNumber++;
                    loopHead = LoopHead.AT_ENTITY;
                }
            }
        }

        @Override
        void visitCall(Instruction call, boolean isInterface) {
            super.visitCall(call, isInterface);
            if (loopHead == LoopHead.BODY_START && call.opcode == Opcodes.INVOKEINTERFACE
                    && ENTITY_INTERFACE.equals(call.owner) && SET_CONTAINING_LOCATION.equals(call.name)) {
                bookkeepingLoops.add(loopNumber);
            }
            if (loopHead == LoopHead.BODY_START && call.opcode == Opcodes.INVOKEINTERFACE
                    && ENTITY_INTERFACE.equals(call.owner) && GET_INDICATOR.equals(call.name)) {
                indicatorLoops.add(loopNumber);
            }
            if (loopHead == LoopHead.BODY_START) {
                loopHead = LoopHead.LOOKING;
            }
        }

        private static boolean isBranch(int opcode) {
            return (opcode >= Opcodes.IFEQ && opcode <= Opcodes.RETURN) || opcode == Opcodes.IFNULL
                    || opcode == Opcodes.IFNONNULL || opcode == Opcodes.ATHROW;
        }
    }
}
