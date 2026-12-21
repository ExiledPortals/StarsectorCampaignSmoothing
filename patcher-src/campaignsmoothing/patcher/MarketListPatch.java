package campaignsmoothing.patcher;

import org.objectweb.asm.MethodVisitor;

public final class MarketListPatch extends GamePatch {

    public static final String STATUS_PROPERTY = "campaignsmoothing.agent.marketLists";

    static final String TARGET_CLASS = "com/fs/starfarer/campaign/econ/Economy";
    static final String HOOK_CLASS = "campaignsmoothing/agent/MarketListHook";

    private static final String TARGET_METHOD = "getMarkets";
    private static final String TARGET_METHOD_DESCRIPTOR =
            "(Lcom/fs/starfarer/api/campaign/LocationAPI;)Ljava/util/List;";
    private static final MethodCall LIVE_LIST_LOOKUP = MethodCall.onClass(
            "com/fs/starfarer/campaign/econ/reach/ReachEconomy", TARGET_METHOD, TARGET_METHOD_DESCRIPTOR);
    private static final MethodCall COPY_HOOK = MethodCall.staticMethod(HOOK_CLASS, "copyOf",
            "(Ljava/util/List;)Ljava/util/List;");

    public MarketListPatch() {
        super(STATUS_PROPERTY, TARGET_CLASS);
    }

    @Override
    Outcome patchTarget(byte[] classBytes) {
        return Outcome.of(patch(classBytes), "patched Economy.getMarkets",
                "Economy.getMarkets isn't the vanilla market lookup, so another patch or a game update changed it");
    }

    static byte[] patch(byte[] classBytes) {
        if (!looksUpTheLiveListOnly(classBytes)) {
            return null;
        }
        return ClassPatching.rewrite(classBytes, 0, (name, descriptor, method) ->
                isTargetMethod(name, descriptor) ? new CopyAfterLookup(method) : method);
    }

    private static boolean looksUpTheLiveListOnly(byte[] classBytes) {
        int[] liveListLookups = {0};
        int[] otherCalls = {0};
        ClassPatching.scan(classBytes, (name, descriptor) -> !isTargetMethod(name, descriptor) ? null
                : ClassPatching.callWatcher((opcode, owner, callName, callDescriptor) -> {
                    if (LIVE_LIST_LOOKUP.matches(opcode, owner, callName, callDescriptor)) {
                        liveListLookups[0]++;
                    } else {
                        otherCalls[0]++;
                    }
                }));
        return liveListLookups[0] == 1 && otherCalls[0] == 0;
    }

    private static boolean isTargetMethod(String name, String descriptor) {
        return TARGET_METHOD.equals(name) && TARGET_METHOD_DESCRIPTOR.equals(descriptor);
    }

    private static final class CopyAfterLookup extends InstructionVisitor {

        CopyAfterLookup(MethodVisitor target) {
            super(target);
        }

        @Override
        void afterInstruction(Instruction instruction) {
            if (LIVE_LIST_LOOKUP.matches(instruction)) {
                emitCall(COPY_HOOK);
            }
        }
    }
}
