package campaignsmoothing.patcher;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class FleetUpdatePatch implements ClassFileTransformer {

    public static final String STATUS_PROPERTY = "campaignsmoothing.agent.distantFleets";

    static final String TARGET_CLASS = "com/fs/starfarer/campaign/fleet/CampaignFleet";
    static final String HOOK_CLASS = "campaignsmoothing/agent/DistantEntityHook";

    private static final String TARGET_METHOD = "advance";
    private static final String ADVANCE = "advance";
    private static final String ADVANCE_DESCRIPTOR = "(F)V";
    private static final String AI_INTERFACE = "com/fs/starfarer/api/campaign/ai/CampaignFleetAIAPI";
    private static final String LOGISTICS_CLASS = "com/fs/starfarer/campaign/fleet/LogisticsModule";
    private static final String FLEET_API = "Lcom/fs/starfarer/api/campaign/CampaignFleetAPI;";
    private static final String AI_HOOK_METHOD = "advanceFleetAi";
    private static final String AI_HOOK_DESCRIPTOR = "(L" + AI_INTERFACE + ";F" + FLEET_API + ")V";
    private static final String LOGISTICS_HOOK_METHOD = "advanceFleetLogistics";
    private static final String LOGISTICS_HOOK_DESCRIPTOR = "(L" + LOGISTICS_CLASS + ";F" + FLEET_API + ")V";

    public FleetUpdatePatch() {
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
                    ? "patched CampaignFleet.advance"
                    : "skipped: CampaignFleet.advance doesn't advance its AI and logistics exactly once each, so"
                    + " another patch or a game update changed it");
            return patchedBytes;
        } catch (RuntimeException failure) {
            System.setProperty(STATUS_PROPERTY, "skipped after an error: " + failure);
            return null;
        }
    }

    static byte[] patch(byte[] classBytes) {
        ClassReader reader = new ClassReader(classBytes);
        int[] calls = countCalls(reader);
        if (calls[0] != 1 || calls[1] != 1) {
            return null;
        }
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                return isTargetMethod(name, descriptor) ? new FleetUpdateRedirect(method) : method;
            }
        }, 0);
        return writer.toByteArray();
    }

    static int[] countCalls(ClassReader reader) {
        int[] aiAndLogisticsCalls = {0, 0};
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
                        if (isAiAdvance(opcode, owner, methodName, methodDescriptor)) {
                            aiAndLogisticsCalls[0]++;
                        } else if (isLogisticsAdvance(opcode, owner, methodName, methodDescriptor)) {
                            aiAndLogisticsCalls[1]++;
                        }
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return aiAndLogisticsCalls;
    }

    private static boolean isTargetMethod(String name, String descriptor) {
        return TARGET_METHOD.equals(name) && ADVANCE_DESCRIPTOR.equals(descriptor);
    }

    static boolean isAiAdvance(int opcode, String owner, String name, String descriptor) {
        return opcode == Opcodes.INVOKEINTERFACE && AI_INTERFACE.equals(owner)
                && ADVANCE.equals(name) && ADVANCE_DESCRIPTOR.equals(descriptor);
    }

    static boolean isLogisticsAdvance(int opcode, String owner, String name, String descriptor) {
        return opcode == Opcodes.INVOKEVIRTUAL && LOGISTICS_CLASS.equals(owner)
                && ADVANCE.equals(name) && ADVANCE_DESCRIPTOR.equals(descriptor);
    }

    private static final class FleetUpdateRedirect extends MethodVisitor {

        FleetUpdateRedirect(MethodVisitor target) {
            super(Opcodes.ASM9, target);
        }

        @Override
        public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
            if (isAiAdvance(opcode, owner, name, descriptor)) {
                super.visitVarInsn(Opcodes.ALOAD, 0);
                super.visitMethodInsn(Opcodes.INVOKESTATIC, HOOK_CLASS, AI_HOOK_METHOD, AI_HOOK_DESCRIPTOR, false);
            } else if (isLogisticsAdvance(opcode, owner, name, descriptor)) {
                super.visitVarInsn(Opcodes.ALOAD, 0);
                super.visitMethodInsn(Opcodes.INVOKESTATIC, HOOK_CLASS, LOGISTICS_HOOK_METHOD,
                        LOGISTICS_HOOK_DESCRIPTOR, false);
            } else {
                super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
            }
        }
    }
}
