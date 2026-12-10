package campaignsmoothing.patcher;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class DistantEntityPatch implements ClassFileTransformer {

    public static final String STATUS_PROPERTY = "campaignsmoothing.agent.distantEntities";

    static final String TARGET_CLASS = "com/fs/starfarer/campaign/BaseLocation";
    static final String HOOK_CLASS = "campaignsmoothing/agent/DistantEntityHook";

    private static final String TARGET_METHOD = "advance";
    private static final String ENTITY_INTERFACE = "com/fs/starfarer/campaign/CampaignEntity";
    private static final String ORBIT_INTERFACE = "com/fs/starfarer/api/campaign/OrbitAPI";
    private static final String ADVANCE = "advance";
    private static final String ADVANCE_DESCRIPTOR = "(F)V";
    private static final String BEGIN_STEP_METHOD = "beginLocationStep";
    private static final String BEGIN_STEP_DESCRIPTOR = "(Lcom/fs/starfarer/api/campaign/LocationAPI;F)V";
    private static final String ENTITY_HOOK_METHOD = "advanceEntity";
    private static final String ENTITY_HOOK_DESCRIPTOR = "(Lcom/fs/starfarer/api/campaign/SectorEntityToken;F)V";
    private static final String ORBIT_HOOK_METHOD = "advanceOrbit";
    private static final String ORBIT_HOOK_DESCRIPTOR = "(L" + ORBIT_INTERFACE + ";F)V";

    public DistantEntityPatch() {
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
                    ? "patched BaseLocation.advance"
                    : "skipped: BaseLocation.advance doesn't have the vanilla entity loop, so another patch"
                    + " or a game update changed it");
            return patchedBytes;
        } catch (RuntimeException failure) {
            System.setProperty(STATUS_PROPERTY, "skipped after an error: " + failure);
            return null;
        }
    }

    static byte[] patch(byte[] classBytes) {
        ClassReader reader = new ClassReader(classBytes);
        List<String> loopMethods = findEntityLoopMethods(reader);
        if (loopMethods.size() != 1) {
            return null;
        }
        String loopMethod = loopMethods.get(0);
        ClassWriter writer = new ClassWriter(reader, 0);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                return loopMethod.equals(name + descriptor) ? new EntityLoopRedirect(method) : method;
            }
        }, 0);
        return writer.toByteArray();
    }

    static List<String> findEntityLoopMethods(ClassReader reader) {
        List<String> loopMethods = new ArrayList<>();
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                if (!TARGET_METHOD.equals(name) || !descriptor.startsWith("(F") || !descriptor.endsWith(")V")) {
                    return null;
                }
                return new MethodVisitor(Opcodes.ASM9) {
                    private int entityAdvanceCalls;
                    private boolean orbitAdvanceAfterEntityAdvance;
                    private boolean callsHook;

                    @Override
                    public void visitMethodInsn(int opcode, String owner, String methodName, String methodDescriptor,
                                                boolean isInterface) {
                        if (isEntityAdvance(opcode, owner, methodName, methodDescriptor)) {
                            entityAdvanceCalls++;
                        } else if (entityAdvanceCalls > 0 && isOrbitAdvance(opcode, owner, methodName, methodDescriptor)) {
                            orbitAdvanceAfterEntityAdvance = true;
                        } else if (HOOK_CLASS.equals(owner)) {
                            callsHook = true;
                        }
                    }

                    @Override
                    public void visitEnd() {
                        if (entityAdvanceCalls == 1 && orbitAdvanceAfterEntityAdvance && !callsHook) {
                            loopMethods.add(name + descriptor);
                        }
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return loopMethods;
    }

    static boolean isEntityAdvance(int opcode, String owner, String name, String descriptor) {
        return opcode == Opcodes.INVOKEINTERFACE && ENTITY_INTERFACE.equals(owner)
                && ADVANCE.equals(name) && ADVANCE_DESCRIPTOR.equals(descriptor);
    }

    static boolean isOrbitAdvance(int opcode, String owner, String name, String descriptor) {
        return opcode == Opcodes.INVOKEINTERFACE && ORBIT_INTERFACE.equals(owner)
                && ADVANCE.equals(name) && ADVANCE_DESCRIPTOR.equals(descriptor);
    }

    private static final class EntityLoopRedirect extends MethodVisitor {

        private boolean entityAdvanceRedirected;
        private boolean orbitAdvanceRedirected;

        EntityLoopRedirect(MethodVisitor target) {
            super(Opcodes.ASM9, target);
        }

        @Override
        public void visitCode() {
            super.visitCode();
            super.visitVarInsn(Opcodes.ALOAD, 0);
            super.visitVarInsn(Opcodes.FLOAD, 1);
            super.visitMethodInsn(Opcodes.INVOKESTATIC, HOOK_CLASS, BEGIN_STEP_METHOD, BEGIN_STEP_DESCRIPTOR, false);
        }

        @Override
        public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
            if (!entityAdvanceRedirected && isEntityAdvance(opcode, owner, name, descriptor)) {
                entityAdvanceRedirected = true;
                super.visitMethodInsn(Opcodes.INVOKESTATIC, HOOK_CLASS, ENTITY_HOOK_METHOD, ENTITY_HOOK_DESCRIPTOR, false);
            } else if (entityAdvanceRedirected && !orbitAdvanceRedirected && isOrbitAdvance(opcode, owner, name, descriptor)) {
                orbitAdvanceRedirected = true;
                super.visitMethodInsn(Opcodes.INVOKESTATIC, HOOK_CLASS, ORBIT_HOOK_METHOD, ORBIT_HOOK_DESCRIPTOR, false);
            } else {
                super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
            }
        }
    }
}
