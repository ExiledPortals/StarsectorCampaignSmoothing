package campaignsmoothing.patcher;

import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;

public final class CommRelayPatch extends GamePatch {

    public static final String STATUS_PROPERTY = "campaignsmoothing.agent.commRelay";

    static final String TARGET_CLASS = "com/fs/starfarer/campaign/comms/v2/IntelManager";
    static final String HOOK_CLASS = "campaignsmoothing/agent/CommRelayHook";

    private static final String ENTITY = "Lcom/fs/starfarer/api/campaign/SectorEntityToken;";
    static final String RELAY_SEARCH = "findNearestCommRelayToReceive";
    static final String RELAY_SEARCH_DESCRIPTOR = "(" + ENTITY + ")" + ENTITY;

    private static final String RELAY_TAG = "comm_relay";
    private static final String TAG_LOOKUP = "getEntitiesWithTag";
    private static final String TAG_LOOKUP_DESCRIPTOR = "(Ljava/lang/String;)Ljava/util/List;";
    private static final MethodCall RELAYS_HOOK = MethodCall.staticMethod(HOOK_CLASS, "relaysIn",
            "(Lcom/fs/starfarer/api/campaign/LocationAPI;Ljava/lang/String;)Ljava/util/List;");

    static final List<String> VANILLA_RELAY_LOOKUPS = List.of("com/fs/starfarer/campaign/Hyperspace",
            "com/fs/starfarer/api/campaign/StarSystemAPI", "com/fs/starfarer/api/campaign/LocationAPI");

    public CommRelayPatch() {
        super(STATUS_PROPERTY, TARGET_CLASS);
    }

    @Override
    Outcome patchTarget(byte[] classBytes) {
        return Outcome.of(patch(classBytes), "patched IntelManager.findNearestCommRelayToReceive",
                "IntelManager.findNearestCommRelayToReceive isn't the vanilla relay search, so another patch or a game"
                        + " update changed it");
    }

    static byte[] patch(byte[] classBytes) {
        if (!VANILLA_RELAY_LOOKUPS.equals(relayLookups(classBytes))) {
            return null;
        }
        return ClassPatching.rewrite(classBytes, ClassWriter.COMPUTE_MAXS, (name, descriptor, method) ->
                isRelaySearch(name, descriptor) ? new RelayLookupRedirect(method) : method);
    }

    static List<String> relayLookups(byte[] classBytes) {
        List<String> lookupOwners = new ArrayList<>();
        ClassPatching.scan(classBytes, (name, descriptor) -> !isRelaySearch(name, descriptor) ? null
                : new InstructionVisitor(null) {
                    @Override
                    void visitCall(Instruction call, boolean isInterface) {
                        if (isRelayLookup(call, previousInstruction()) || MethodCall.isStaticCallTo(call, HOOK_CLASS)) {
                            lookupOwners.add(call.owner);
                        }
                    }
                });
        return lookupOwners;
    }

    private static boolean isRelaySearch(String name, String descriptor) {
        return RELAY_SEARCH.equals(name) && RELAY_SEARCH_DESCRIPTOR.equals(descriptor);
    }

    private static boolean isRelayLookup(Instruction call, Instruction loadedTag) {
        return TAG_LOOKUP.equals(call.name) && TAG_LOOKUP_DESCRIPTOR.equals(call.descriptor)
                && loadedTag != null && loadedTag.loadsConstant(RELAY_TAG);
    }

    private static final class RelayLookupRedirect extends InstructionVisitor {

        RelayLookupRedirect(MethodVisitor target) {
            super(target);
        }

        @Override
        void visitCall(Instruction call, boolean isInterface) {
            if (isRelayLookup(call, previousInstruction())) {
                emitCall(RELAYS_HOOK);
            } else {
                super.visitCall(call, isInterface);
            }
        }
    }
}
