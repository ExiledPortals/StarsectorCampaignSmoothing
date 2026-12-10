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
    private static final String PERSON_CLASS = "com/fs/starfarer/rpg/Person";
    private static final String STATS_CLASS = "com/fs/starfarer/campaign/fleet/MutableFleetStats";
    private static final String BUFFS_CLASS = "com/fs/starfarer/campaign/BuffManager";
    private static final String HULL_MOD_EFFECT = "com/fs/starfarer/api/combat/HullModEffect";
    private static final String MEMBER_API = "Lcom/fs/starfarer/api/fleet/FleetMemberAPI;";
    private static final String FLEET_API = "Lcom/fs/starfarer/api/campaign/CampaignFleetAPI;";
    private static final MethodCall AI_ADVANCE = MethodCall.onInterface(AI_INTERFACE, "advance", ADVANCE_DESCRIPTOR);
    private static final MethodCall LOGISTICS_ADVANCE = MethodCall.onClass(LOGISTICS_CLASS, "advance",
            ADVANCE_DESCRIPTOR);
    static final MethodCall PERSON_ADVANCE = MethodCall.onClass(PERSON_CLASS, "advance", ADVANCE_DESCRIPTOR);
    static final MethodCall STATS_ADVANCE = MethodCall.onClass(STATS_CLASS, "advance", ADVANCE_DESCRIPTOR);
    static final MethodCall BUFFS_ADVANCE = MethodCall.onClass(BUFFS_CLASS, "advance", ADVANCE_DESCRIPTOR);
    static final MethodCall HULL_MOD_ADVANCE = MethodCall.onInterface(HULL_MOD_EFFECT, "advanceInCampaign",
            "(" + MEMBER_API + "F)V");
    static final MethodCall UPDATE_COUNTS = MethodCall.onClass(TARGET_CLASS, "updateCounts", "()V");
    private static final MethodCall AI_HOOK = MethodCall.staticMethod(HOOK_CLASS, "advanceFleetAi",
            "(L" + AI_INTERFACE + ";F" + FLEET_API + ")V");
    private static final MethodCall LOGISTICS_HOOK = MethodCall.staticMethod(HOOK_CLASS, "advanceFleetLogistics",
            "(L" + LOGISTICS_CLASS + ";F" + FLEET_API + ")V");
    private static final MethodCall BEGIN_UPKEEP_HOOK = MethodCall.staticMethod(HOOK_CLASS, "beginFleetUpkeep",
            "(" + FLEET_API + "F)V");
    private static final MethodCall END_UPKEEP_HOOK = MethodCall.staticMethod(HOOK_CLASS, "endFleetUpkeep",
            "(" + FLEET_API + ")V");
    private static final MethodCall PERSON_HOOK = MethodCall.staticMethod(HOOK_CLASS, "advanceFleetPerson",
            "(L" + PERSON_CLASS + ";F" + FLEET_API + ")V");
    private static final MethodCall STATS_HOOK = MethodCall.staticMethod(HOOK_CLASS, "advanceFleetStats",
            "(L" + STATS_CLASS + ";F" + FLEET_API + ")V");
    private static final MethodCall BUFFS_HOOK = MethodCall.staticMethod(HOOK_CLASS, "advanceMemberBuffs",
            "(L" + BUFFS_CLASS + ";F" + FLEET_API + ")V");
    private static final MethodCall HULL_MOD_HOOK = MethodCall.staticMethod(HOOK_CLASS, "advanceHullModInCampaign",
            "(L" + HULL_MOD_EFFECT + ";" + MEMBER_API + "F" + FLEET_API + ")V");
    private static final MethodCall UPDATE_COUNTS_HOOK = MethodCall.staticMethod(HOOK_CLASS, "updateFleetCounts",
            "(L" + TARGET_CLASS + ";)V");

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

    static int countUpkeepCalls(byte[] classBytes) {
        int[] upkeepCalls = {0};
        ClassPatching.scan(classBytes, (name, descriptor) -> !isTargetMethod(name, descriptor) ? null
                : ClassPatching.callWatcher((opcode, owner, callName, callDescriptor) -> {
                    if (upkeepHookFor(opcode, owner, callName, callDescriptor) != null) {
                        upkeepCalls[0]++;
                    }
                }));
        return upkeepCalls[0];
    }

    private static boolean isTargetMethod(String name, String descriptor) {
        return TARGET_METHOD.equals(name) && ADVANCE_DESCRIPTOR.equals(descriptor);
    }

    private static MethodCall upkeepHookFor(int opcode, String owner, String name, String descriptor) {
        if (PERSON_ADVANCE.matches(opcode, owner, name, descriptor)) {
            return PERSON_HOOK;
        }
        if (STATS_ADVANCE.matches(opcode, owner, name, descriptor)) {
            return STATS_HOOK;
        }
        if (BUFFS_ADVANCE.matches(opcode, owner, name, descriptor)) {
            return BUFFS_HOOK;
        }
        if (HULL_MOD_ADVANCE.matches(opcode, owner, name, descriptor)) {
            return HULL_MOD_HOOK;
        }
        if (UPDATE_COUNTS.matches(opcode, owner, name, descriptor)) {
            return UPDATE_COUNTS_HOOK;
        }
        return null;
    }

    private static final class FleetUpdateRedirect extends InstructionVisitor {

        FleetUpdateRedirect(MethodVisitor target) {
            super(target);
        }

        @Override
        public void visitCode() {
            super.visitCode();
            emitVariable(Opcodes.ALOAD, 0);
            emitVariable(Opcodes.FLOAD, 1);
            emitCall(BEGIN_UPKEEP_HOOK);
        }

        @Override
        public void visitInsn(int opcode) {
            if (opcode == Opcodes.RETURN) {
                emitVariable(Opcodes.ALOAD, 0);
                emitCall(END_UPKEEP_HOOK);
            }
            super.visitInsn(opcode);
        }

        @Override
        void visitCall(Instruction call, boolean isInterface) {
            MethodCall upkeepHook = upkeepHookFor(call.opcode, call.owner, call.name, call.descriptor);
            if (AI_ADVANCE.matches(call)) {
                emitVariable(Opcodes.ALOAD, 0);
                emitCall(AI_HOOK);
            } else if (LOGISTICS_ADVANCE.matches(call)) {
                emitVariable(Opcodes.ALOAD, 0);
                emitCall(LOGISTICS_HOOK);
            } else if (upkeepHook == UPDATE_COUNTS_HOOK) {
                emitCall(UPDATE_COUNTS_HOOK);
            } else if (upkeepHook != null) {
                emitVariable(Opcodes.ALOAD, 0);
                emitCall(upkeepHook);
            } else {
                super.visitCall(call, isInterface);
            }
        }
    }
}
