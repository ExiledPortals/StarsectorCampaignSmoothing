package campaignsmoothing.patcher;

import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;

public final class HullModUpdatePatch extends GamePatch {

    public static final String STATUS_PROPERTY = "campaignsmoothing.agent.hullModUpdates";

    static final String TARGET_CLASS = "com/fs/starfarer/campaign/fleet/CampaignFleet";
    static final String HOOK_CLASS = "campaignsmoothing/agent/HullModUpdateHook";

    private static final String TARGET_METHOD = "advance";
    private static final String ADVANCE_DESCRIPTOR = "(F)V";
    private static final String VARIANT_CLASS = "com/fs/starfarer/loading/specs/HullVariantSpec";
    static final MethodCall ALL_MODS = MethodCall.onClass(VARIANT_CLASS, "getAllMods", "()Ljava/util/List;");
    private static final MethodCall CAMPAIGN_MODS_HOOK = MethodCall.staticMethod(HOOK_CLASS,
            "modsWithCampaignUpdates", "(L" + VARIANT_CLASS + ";)Ljava/util/List;");
    private static final MethodCall FLEET_HOOK_HULL_MOD_ADVANCE = MethodCall.staticMethod(FleetUpdatePatch.HOOK_CLASS,
            "advanceHullModInCampaign", "(Lcom/fs/starfarer/api/combat/HullModEffect;"
                    + "Lcom/fs/starfarer/api/fleet/FleetMemberAPI;FLcom/fs/starfarer/api/campaign/CampaignFleetAPI;)V");

    public HullModUpdatePatch() {
        super(STATUS_PROPERTY, TARGET_CLASS);
    }

    @Override
    Outcome patchTarget(byte[] classBytes) {
        return Outcome.of(patch(classBytes), "patched the hull mod updates in CampaignFleet.advance",
                "CampaignFleet.advance doesn't read each ship's hull mods once for their campaign update, so another"
                        + " patch or a game update changed it");
    }

    static byte[] patch(byte[] classBytes) {
        int[] calls = countCalls(classBytes);
        if (calls[0] != 1 || calls[1] != 1 || calls[2] != 0) {
            return null;
        }
        return ClassPatching.rewrite(classBytes, ClassWriter.COMPUTE_MAXS, (name, descriptor, method) ->
                isTargetMethod(name, descriptor) ? new AllModsRedirect(method) : method);
    }

    static int[] countCalls(byte[] classBytes) {
        int[] allModsUpdatesAndHookCalls = {0, 0, 0};
        ClassPatching.scan(classBytes, (name, descriptor) -> !isTargetMethod(name, descriptor) ? null
                : ClassPatching.callWatcher((opcode, owner, callName, callDescriptor) -> {
                    if (ALL_MODS.matches(opcode, owner, callName, callDescriptor)) {
                        allModsUpdatesAndHookCalls[0]++;
                    } else if (FleetUpdatePatch.HULL_MOD_ADVANCE.matches(opcode, owner, callName, callDescriptor)
                            || FLEET_HOOK_HULL_MOD_ADVANCE.matches(opcode, owner, callName, callDescriptor)) {
                        allModsUpdatesAndHookCalls[1]++;
                    } else if (CAMPAIGN_MODS_HOOK.matches(opcode, owner, callName, callDescriptor)) {
                        allModsUpdatesAndHookCalls[2]++;
                    }
                }));
        return allModsUpdatesAndHookCalls;
    }

    private static boolean isTargetMethod(String name, String descriptor) {
        return TARGET_METHOD.equals(name) && ADVANCE_DESCRIPTOR.equals(descriptor);
    }

    private static final class AllModsRedirect extends InstructionVisitor {

        AllModsRedirect(MethodVisitor target) {
            super(target);
        }

        @Override
        void visitCall(Instruction call, boolean isInterface) {
            if (ALL_MODS.matches(call)) {
                emitCall(CAMPAIGN_MODS_HOOK);
            } else {
                super.visitCall(call, isInterface);
            }
        }
    }
}
