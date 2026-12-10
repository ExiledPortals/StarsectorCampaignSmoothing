package campaignsmoothing.patcher;

import org.objectweb.asm.MethodVisitor;

public final class PlanetMarketPatch extends GamePatch {

    public static final String STATUS_PROPERTY = "campaignsmoothing.agent.planetMarkets";

    static final String TARGET_CLASS = "com/fs/starfarer/campaign/BaseCampaignEntity";
    static final String HOOK_CLASS = "campaignsmoothing/agent/PlanetMarketHook";

    private static final String TARGET_METHOD = "advance";
    private static final String TARGET_METHOD_DESCRIPTOR = "(F)V";
    private static final String MARKET_INTERFACE = "com/fs/starfarer/api/campaign/econ/MarketAPI";
    private static final MethodCall MARKET_ADVANCE = MethodCall.onInterface(MARKET_INTERFACE, "advance", "(F)V");
    private static final MethodCall HOOK = MethodCall.staticMethod(HOOK_CLASS, "advance",
            "(L" + MARKET_INTERFACE + ";F)V");

    public PlanetMarketPatch() {
        super(STATUS_PROPERTY, TARGET_CLASS);
    }

    @Override
    Outcome patchTarget(byte[] classBytes) {
        return Outcome.of(patch(classBytes), "patched BaseCampaignEntity.advance",
                "BaseCampaignEntity.advance doesn't call MarketAPI.advance exactly once, so another patch or a game"
                        + " update changed it");
    }

    static byte[] patch(byte[] classBytes) {
        if (countMarketAdvanceCalls(classBytes) != 1) {
            return null;
        }
        return ClassPatching.rewrite(classBytes, 0, (name, descriptor, method) ->
                isTargetMethod(name, descriptor) ? new MarketAdvanceRedirect(method) : method);
    }

    static int countMarketAdvanceCalls(byte[] classBytes) {
        int[] marketAdvanceCalls = {0};
        ClassPatching.scan(classBytes, (name, descriptor) -> !isTargetMethod(name, descriptor) ? null
                : ClassPatching.callWatcher((opcode, owner, callName, callDescriptor) -> {
                    if (MARKET_ADVANCE.matches(opcode, owner, callName, callDescriptor)) {
                        marketAdvanceCalls[0]++;
                    }
                }));
        return marketAdvanceCalls[0];
    }

    private static boolean isTargetMethod(String name, String descriptor) {
        return TARGET_METHOD.equals(name) && TARGET_METHOD_DESCRIPTOR.equals(descriptor);
    }

    private static final class MarketAdvanceRedirect extends InstructionVisitor {

        MarketAdvanceRedirect(MethodVisitor target) {
            super(target);
        }

        @Override
        void visitCall(Instruction call, boolean isInterface) {
            if (MARKET_ADVANCE.matches(call)) {
                emitCall(HOOK);
            } else {
                super.visitCall(call, isInterface);
            }
        }
    }
}
