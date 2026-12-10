package campaignsmoothing.patcher;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class HoverCheckPatch extends GamePatch {

    public static final String STATUS_PROPERTY = "campaignsmoothing.agent.hoverCheck";

    static final String CAMPAIGN_PACKAGE = "com/fs/starfarer/campaign/";
    static final String HOOK_CLASS = "campaignsmoothing/agent/HoverCheckHook";

    private static final byte[] TOOLTIP_SKIP_CHECK = "isSkipEntityTooltip".getBytes(StandardCharsets.US_ASCII);
    private static final String VECTOR_CLASS = "org/lwjgl/util/vector/Vector2f";
    private static final MethodCall NEW_VECTOR = MethodCall.constructor(VECTOR_CLASS, "(FF)V");
    private static final MethodCall VIEW_MULT = MethodCall.onClass("com/fs/starfarer/combat/CombatViewport",
            "getViewMult", "()F");
    private static final MethodCall ENTITY_LIST = MethodCall.onClass("com/fs/util/container/repo/ObjectRepository",
            "getList", "(Ljava/lang/Class;)Ljava/util/List;");
    private static final MethodCall NEAR_CURSOR_HOOK = MethodCall.staticMethod(HOOK_CLASS, "entitiesNearCursor",
            "(Ljava/util/List;L" + VECTOR_CLASS + ";F)Ljava/util/List;");
    private static final Float HOVER_RANGE = 150f;
    private static final Float JUMP_POINT_FACTOR = 0.67f;
    private static final int NOT_FOUND = -1;

    public HoverCheckPatch() {
        super(STATUS_PROPERTY, CAMPAIGN_PACKAGE, "the campaign hover tooltip class");
    }

    @Override
    boolean isTarget(String className, byte[] classBytes) {
        return isTopLevelCampaignClass(className) && contains(classBytes, TOOLTIP_SKIP_CHECK);
    }

    @Override
    Outcome patchTarget(byte[] classBytes) {
        return Outcome.of(patch(classBytes), "patched the hover tooltip check",
                "the hover tooltip check isn't the vanilla entity scan, so another patch or a game update changed it");
    }

    static byte[] patch(byte[] classBytes) {
        List<ScanSite> scanSites = findScanSites(classBytes);
        if (scanSites.size() != 1) {
            return null;
        }
        ScanSite scanSite = scanSites.get(0);
        return ClassPatching.rewrite(classBytes, 0, (name, descriptor, method) ->
                scanSite.isIn(name, descriptor) ? new NearCursorFilter(method, scanSite) : method);
    }

    static List<ScanSite> findScanSites(byte[] classBytes) {
        List<ScanSite> scanSites = new ArrayList<>();
        ClassPatching.scan(classBytes, (name, descriptor) -> !ClassPatching.takesFloatAndOneObject(descriptor) ? null
                : new InstructionRecorder() {
                    @Override
                    public void visitEnd() {
                        ScanSite scanSite = locate(name, descriptor, instructions);
                        if (scanSite != null) {
                            scanSites.add(scanSite);
                        }
                    }
                });
        return scanSites;
    }

    static boolean isTopLevelCampaignClass(String className) {
        return className.startsWith(CAMPAIGN_PACKAGE) && className.indexOf('/', CAMPAIGN_PACKAGE.length()) < 0
                && className.indexOf('$') < 0;
    }

    private static ScanSite locate(String methodName, String methodDescriptor, List<Instruction> instructions) {
        int entityList = NOT_FOUND;
        for (int index = 0; index < instructions.size(); index++) {
            Instruction instruction = instructions.get(index);
            if (MethodCall.isStaticCallTo(instruction, HOOK_CLASS)) {
                return null;
            }
            if (ENTITY_LIST.matches(instruction)) {
                if (entityList != NOT_FOUND) {
                    return null;
                }
                entityList = index;
            }
        }
        if (entityList == NOT_FOUND || entityList + 1 >= instructions.size()
                || instructions.get(entityList + 1).opcode != Opcodes.ASTORE
                || !loadsAfter(instructions, entityList, HOVER_RANGE)
                || !loadsAfter(instructions, entityList, JUMP_POINT_FACTOR)) {
            return null;
        }
        int viewMultSlot = NOT_FOUND;
        int viewMult = NOT_FOUND;
        for (int index = entityList - 1; index > 0; index--) {
            if (VIEW_MULT.matches(instructions.get(index - 1)) && instructions.get(index).opcode == Opcodes.FSTORE) {
                viewMultSlot = instructions.get(index).variable;
                viewMult = index - 1;
                break;
            }
        }
        if (viewMult == NOT_FOUND) {
            return null;
        }
        for (int index = viewMult - 1; index > 0; index--) {
            if (NEW_VECTOR.matches(instructions.get(index - 1)) && instructions.get(index).opcode == Opcodes.ASTORE) {
                return new ScanSite(methodName, methodDescriptor, entityList, instructions.get(index).variable,
                        viewMultSlot, instructions.size());
            }
        }
        return null;
    }

    private static boolean loadsAfter(List<Instruction> instructions, int start, Float constant) {
        for (int index = start + 1; index < instructions.size(); index++) {
            if (instructions.get(index).loadsConstant(constant)) {
                return true;
            }
        }
        return false;
    }

    private static boolean contains(byte[] haystack, byte[] needle) {
        outer:
        for (int start = 0; start + needle.length <= haystack.length; start++) {
            for (int offset = 0; offset < needle.length; offset++) {
                if (haystack[start + offset] != needle[offset]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    static final class ScanSite {
        final String methodName;
        final String methodDescriptor;
        final int entityListInstruction;
        final int cursorSlot;
        final int viewMultSlot;
        final int originalInstructionCount;

        ScanSite(String methodName, String methodDescriptor, int entityListInstruction, int cursorSlot,
                 int viewMultSlot, int originalInstructionCount) {
            this.methodName = methodName;
            this.methodDescriptor = methodDescriptor;
            this.entityListInstruction = entityListInstruction;
            this.cursorSlot = cursorSlot;
            this.viewMultSlot = viewMultSlot;
            this.originalInstructionCount = originalInstructionCount;
        }

        boolean isIn(String name, String descriptor) {
            return methodName.equals(name) && methodDescriptor.equals(descriptor);
        }
    }

    private static final class NearCursorFilter extends InstructionVisitor {
        private final ScanSite scanSite;
        private int instructionIndex = NOT_FOUND;

        NearCursorFilter(MethodVisitor target, ScanSite scanSite) {
            super(target);
            this.scanSite = scanSite;
        }

        @Override
        void beforeInstruction(Instruction instruction) {
            instructionIndex++;
        }

        @Override
        void afterInstruction(Instruction instruction) {
            if (instructionIndex == scanSite.entityListInstruction) {
                emitVariable(Opcodes.ALOAD, scanSite.cursorSlot);
                emitVariable(Opcodes.FLOAD, scanSite.viewMultSlot);
                emitCall(NEAR_CURSOR_HOOK);
            }
        }

        @Override
        public void visitMaxs(int maxStack, int maxLocals) {
            super.visitMaxs(maxStack + 2, maxLocals);
        }
    }
}
