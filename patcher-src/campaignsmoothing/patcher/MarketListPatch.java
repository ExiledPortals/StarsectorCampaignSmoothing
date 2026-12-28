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
    private static final TargetMethod TARGET = new TargetMethod(TARGET_METHOD, TARGET_METHOD_DESCRIPTOR);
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
        return ClassPatching.rewrite(classBytes, (name, descriptor, method) ->
                TARGET.matches(name, descriptor) ? new CopyAfterLookup(method) : method);
    }

    private static boolean looksUpTheLiveListOnly(byte[] classBytes) {
        return ClassPatching.countCalls(classBytes, TARGET::matches, LIVE_LIST_LOOKUP::matches) == 1
                && ClassPatching.countCalls(classBytes, TARGET::matches, ClassPatching.CallMatcher.ANY_CALL) == 1;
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
