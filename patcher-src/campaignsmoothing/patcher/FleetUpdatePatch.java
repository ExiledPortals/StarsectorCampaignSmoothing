package campaignsmoothing.patcher;

import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class FleetUpdatePatch extends GamePatch {

    public static final String STATUS_PROPERTY = "campaignsmoothing.agent.distantFleets";

    static final String TARGET_CLASS = "com/fs/starfarer/campaign/fleet/CampaignFleet";
    static final String HOOK_CLASS = "campaignsmoothing/agent/DistantEntityHook";

    private static final String TARGET_METHOD = "advance";
    private static final String ADVANCE_DESCRIPTOR = "(F)V";
    private static final String AI_INTERFACE = "com/fs/starfarer/api/campaign/ai/CampaignFleetAIAPI";
    private static final String LOGISTICS_CLASS = "com/fs/starfarer/campaign/fleet/LogisticsModule";
    private static final String FLEET_API = "Lcom/fs/starfarer/api/campaign/CampaignFleetAPI;";
    private static final MethodCall AI_ADVANCE = MethodCall.onInterface(AI_INTERFACE, "advance", ADVANCE_DESCRIPTOR);
    private static final MethodCall LOGISTICS_ADVANCE = MethodCall.onClass(LOGISTICS_CLASS, "advance",
            ADVANCE_DESCRIPTOR);
    private static final MethodCall AI_HOOK = MethodCall.staticMethod(HOOK_CLASS, "advanceFleetAi",
            "(L" + AI_INTERFACE + ";F" + FLEET_API + ")V");
    private static final MethodCall LOGISTICS_HOOK = MethodCall.staticMethod(HOOK_CLASS, "advanceFleetLogistics",
            "(L" + LOGISTICS_CLASS + ";F" + FLEET_API + ")V");

    public FleetUpdatePatch() {
        super(STATUS_PROPERTY, TARGET_CLASS);
    }

    @Override
    Outcome patchTarget(byte[] classBytes) {
        return Outcome.of(patch(classBytes), "patched CampaignFleet.advance",
                "CampaignFleet.advance doesn't advance its AI and logistics exactly once each, so another patch or a"
                        + " game update changed it");
    }

    static byte[] patch(byte[] classBytes) {
        int[] calls = countCalls(classBytes);
        if (calls[0] != 1 || calls[1] != 1) {
            return null;
        }
        return ClassPatching.rewrite(classBytes, ClassWriter.COMPUTE_MAXS, (name, descriptor, method) ->
                isTargetMethod(name, descriptor) ? new FleetUpdateRedirect(method) : method);
    }

    static int[] countCalls(byte[] classBytes) {
        int[] aiAndLogisticsCalls = {0, 0};
        ClassPatching.scan(classBytes, (name, descriptor) -> !isTargetMethod(name, descriptor) ? null
                : ClassPatching.callWatcher((opcode, owner, callName, callDescriptor) -> {
                    if (AI_ADVANCE.matches(opcode, owner, callName, callDescriptor)) {
                        aiAndLogisticsCalls[0]++;
                    } else if (LOGISTICS_ADVANCE.matches(opcode, owner, callName, callDescriptor)) {
                        aiAndLogisticsCalls[1]++;
                    }
                }));
        return aiAndLogisticsCalls;
    }

    private static boolean isTargetMethod(String name, String descriptor) {
        return TARGET_METHOD.equals(name) && ADVANCE_DESCRIPTOR.equals(descriptor);
    }

    private static final class FleetUpdateRedirect extends InstructionVisitor {

        FleetUpdateRedirect(MethodVisitor target) {
            super(target);
        }

        @Override
        void visitCall(Instruction call, boolean isInterface) {
            if (AI_ADVANCE.matches(call)) {
                emitVariable(Opcodes.ALOAD, 0);
                emitCall(AI_HOOK);
            } else if (LOGISTICS_ADVANCE.matches(call)) {
                emitVariable(Opcodes.ALOAD, 0);
                emitCall(LOGISTICS_HOOK);
            } else {
                super.visitCall(call, isInterface);
            }
        }
    }
}
