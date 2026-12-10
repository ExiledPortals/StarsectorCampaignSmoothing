package campaignsmoothing.patcher;

import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class CommRelayPatch extends GamePatch {

    public static final String STATUS_PROPERTY = "campaignsmoothing.agent.commRelay";

    static final String TARGET_CLASS = "com/fs/starfarer/campaign/comms/v2/IntelManager";
    static final String HOOK_CLASS = "campaignsmoothing/agent/CommRelayHook";

    static final String RANGE_CHECK = "isPlayerInRangeOfCommRelay";
    static final String RANGE_CHECK_DESCRIPTOR = "()Z";

    private static final String ENTITY = "Lcom/fs/starfarer/api/campaign/SectorEntityToken;";
    private static final String INTEL_MANAGER = "Lcom/fs/starfarer/api/campaign/comm/IntelManagerAPI;";
    private static final MethodCall GET_SECTOR = MethodCall.staticMethod("com/fs/starfarer/api/Global", "getSector",
            "()Lcom/fs/starfarer/api/campaign/SectorAPI;");
    private static final MethodCall GET_PLAYER_FLEET = MethodCall.onInterface(
            "com/fs/starfarer/api/campaign/SectorAPI", "getPlayerFleet",
            "()Lcom/fs/starfarer/api/campaign/CampaignFleetAPI;");
    private static final MethodCall RELAY_SEARCH = MethodCall.onClass(TARGET_CLASS, "findNearestCommRelayToReceive",
            "(" + ENTITY + ")" + ENTITY);
    private static final MethodCall FLEET_HOOK = MethodCall.staticMethod(HOOK_CLASS, "playerFleetToCheck",
            "(" + INTEL_MANAGER + ")Lcom/fs/starfarer/api/campaign/CampaignFleetAPI;");
    private static final MethodCall RELAY_HOOK = MethodCall.staticMethod(HOOK_CLASS, "nearestRelay",
            "(" + ENTITY + INTEL_MANAGER + ")" + ENTITY);

    enum Call { SECTOR, PLAYER_FLEET, RELAY_SEARCH, OTHER }

    static final List<Call> VANILLA_CALLS = List.of(Call.SECTOR, Call.PLAYER_FLEET, Call.RELAY_SEARCH);

    public CommRelayPatch() {
        super(STATUS_PROPERTY, TARGET_CLASS);
    }

    @Override
    Outcome patchTarget(byte[] classBytes) {
        return Outcome.of(patch(classBytes), "patched IntelManager.isPlayerInRangeOfCommRelay",
                "IntelManager.isPlayerInRangeOfCommRelay isn't the vanilla relay search, so another patch or a game"
                        + " update changed it");
    }

    static byte[] patch(byte[] classBytes) {
        if (!VANILLA_CALLS.equals(rangeCheckCalls(classBytes))) {
            return null;
        }
        return ClassPatching.rewrite(classBytes, ClassWriter.COMPUTE_MAXS, (name, descriptor, method) ->
                isRangeCheck(name, descriptor) ? new RelaySearchRedirect(method) : method);
    }

    static List<Call> rangeCheckCalls(byte[] classBytes) {
        List<Call> calls = new ArrayList<>();
        ClassPatching.scan(classBytes, (name, descriptor) -> !isRangeCheck(name, descriptor) ? null
                : ClassPatching.callWatcher((opcode, owner, callName, callDescriptor) ->
                        calls.add(callOf(opcode, owner, callName, callDescriptor))));
        return calls;
    }

    private static boolean isRangeCheck(String name, String descriptor) {
        return RANGE_CHECK.equals(name) && RANGE_CHECK_DESCRIPTOR.equals(descriptor);
    }

    private static Call callOf(int opcode, String owner, String name, String descriptor) {
        if (GET_SECTOR.matches(opcode, owner, name, descriptor)) {
            return Call.SECTOR;
        }
        if (GET_PLAYER_FLEET.matches(opcode, owner, name, descriptor)) {
            return Call.PLAYER_FLEET;
        }
        if (RELAY_SEARCH.matches(opcode, owner, name, descriptor)) {
            return Call.RELAY_SEARCH;
        }
        return Call.OTHER;
    }

    private static final class RelaySearchRedirect extends InstructionVisitor {

        RelaySearchRedirect(MethodVisitor target) {
            super(target);
        }

        @Override
        void visitCall(Instruction call, boolean isInterface) {
            switch (callOf(call.opcode, call.owner, call.name, call.descriptor)) {
                case SECTOR:
                    emitVariable(Opcodes.ALOAD, 0);
                    break;
                case PLAYER_FLEET:
                    emitCall(FLEET_HOOK);
                    break;
                case RELAY_SEARCH:
                    super.visitCall(call, isInterface);
                    emitVariable(Opcodes.ALOAD, 0);
                    emitCall(RELAY_HOOK);
                    break;
                default:
                    super.visitCall(call, isInterface);
                    break;
            }
        }
    }
}
