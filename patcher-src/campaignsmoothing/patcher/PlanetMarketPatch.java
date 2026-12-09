package campaignsmoothing.patcher;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class PlanetMarketPatch implements ClassFileTransformer {

    public static final String STATUS_PROPERTY = "campaignsmoothing.agent.planetMarkets";

    static final String TARGET_CLASS = "com/fs/starfarer/campaign/BaseCampaignEntity";
    static final String HOOK_CLASS = "campaignsmoothing/agent/PlanetMarketHook";

    private static final String TARGET_METHOD = "advance";
    private static final String TARGET_METHOD_DESCRIPTOR = "(F)V";
    private static final String MARKET_INTERFACE = "com/fs/starfarer/api/campaign/econ/MarketAPI";
    private static final String MARKET_ADVANCE = "advance";
    private static final String MARKET_ADVANCE_DESCRIPTOR = "(F)V";
    private static final String HOOK_METHOD = "advance";
    private static final String HOOK_DESCRIPTOR = "(L" + MARKET_INTERFACE + ";F)V";

    public PlanetMarketPatch() {
        System.setProperty(STATUS_PROPERTY, "waiting for " + TARGET_CLASS.replace('/', '.') + " to load");
    }

    @Override
    public byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined,
                            ProtectionDomain protectionDomain, byte[] classBytes) {
        if (!TARGET_CLASS.equals(className)) {
            return null;
        }
        try {
            byte[] patchedBytes = patch(classBytes);
            System.setProperty(STATUS_PROPERTY, patchedBytes != null
                    ? "patched BaseCampaignEntity.advance"
                    : "skipped: BaseCampaignEntity.advance doesn't call MarketAPI.advance exactly once, so another patch"
                    + " or a game update changed it");
            return patchedBytes;
        } catch (RuntimeException failure) {
            System.setProperty(STATUS_PROPERTY, "skipped after an error: " + failure);
            return null;
        }
    }

    static byte[] patch(byte[] classBytes) {
        ClassReader reader = new ClassReader(classBytes);
        if (countMarketAdvanceCalls(reader) != 1) {
            return null;
        }
        ClassWriter writer = new ClassWriter(reader, 0);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                return isTargetMethod(name, descriptor) ? new MarketAdvanceRedirect(method) : method;
            }
        }, 0);
        return writer.toByteArray();
    }

    static int countMarketAdvanceCalls(ClassReader reader) {
        int[] marketAdvanceCalls = {0};
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                if (!isTargetMethod(name, descriptor)) {
                    return null;
                }
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String methodName, String methodDescriptor,
                                                boolean isInterface) {
                        if (isMarketAdvance(opcode, owner, methodName, methodDescriptor)) {
                            marketAdvanceCalls[0]++;
                        }
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return marketAdvanceCalls[0];
    }

    private static boolean isTargetMethod(String name, String descriptor) {
        return TARGET_METHOD.equals(name) && TARGET_METHOD_DESCRIPTOR.equals(descriptor);
    }

    private static boolean isMarketAdvance(int opcode, String owner, String name, String descriptor) {
        return opcode == Opcodes.INVOKEINTERFACE && MARKET_INTERFACE.equals(owner)
                && MARKET_ADVANCE.equals(name) && MARKET_ADVANCE_DESCRIPTOR.equals(descriptor);
    }

    private static final class MarketAdvanceRedirect extends MethodVisitor {

        MarketAdvanceRedirect(MethodVisitor target) {
            super(Opcodes.ASM9, target);
        }

        @Override
        public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
            if (isMarketAdvance(opcode, owner, name, descriptor)) {
                super.visitMethodInsn(Opcodes.INVOKESTATIC, HOOK_CLASS, HOOK_METHOD, HOOK_DESCRIPTOR, false);
            } else {
                super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
            }
        }
    }
}
