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

public final class CommRelayPatch implements ClassFileTransformer {

    public static final String STATUS_PROPERTY = "campaignsmoothing.agent.commRelay";

    static final String TARGET_CLASS = "com/fs/starfarer/campaign/comms/v2/IntelManager";
    static final String HOOK_CLASS = "campaignsmoothing/agent/CommRelayHook";

    static final String RANGE_CHECK = "isPlayerInRangeOfCommRelay";
    static final String RANGE_CHECK_DESCRIPTOR = "()Z";

    private static final String GLOBAL_CLASS = "com/fs/starfarer/api/Global";
    private static final String GET_SECTOR = "getSector";
    private static final String GET_SECTOR_DESCRIPTOR = "()Lcom/fs/starfarer/api/campaign/SectorAPI;";
    private static final String SECTOR_CLASS = "com/fs/starfarer/api/campaign/SectorAPI";
    private static final String GET_PLAYER_FLEET = "getPlayerFleet";
    private static final String GET_PLAYER_FLEET_DESCRIPTOR = "()Lcom/fs/starfarer/api/campaign/CampaignFleetAPI;";
    private static final String RELAY_SEARCH = "findNearestCommRelayToReceive";
    private static final String RELAY_SEARCH_DESCRIPTOR =
            "(Lcom/fs/starfarer/api/campaign/SectorEntityToken;)Lcom/fs/starfarer/api/campaign/SectorEntityToken;";
    private static final String FLEET_HOOK = "playerFleetToCheck";
    private static final String FLEET_HOOK_DESCRIPTOR =
            "(Lcom/fs/starfarer/api/campaign/comm/IntelManagerAPI;)Lcom/fs/starfarer/api/campaign/CampaignFleetAPI;";
    private static final String RELAY_HOOK = "nearestRelay";
    private static final String RELAY_HOOK_DESCRIPTOR = "(Lcom/fs/starfarer/api/campaign/SectorEntityToken;"
            + "Lcom/fs/starfarer/api/campaign/comm/IntelManagerAPI;)Lcom/fs/starfarer/api/campaign/SectorEntityToken;";

    enum Call { SECTOR, PLAYER_FLEET, RELAY_SEARCH, OTHER }

    static final List<Call> VANILLA_CALLS = List.of(Call.SECTOR, Call.PLAYER_FLEET, Call.RELAY_SEARCH);

    public CommRelayPatch() {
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
                    ? "patched IntelManager.isPlayerInRangeOfCommRelay"
                    : "skipped: IntelManager.isPlayerInRangeOfCommRelay isn't the vanilla relay search, so another"
                    + " patch or a game update changed it");
            return patchedBytes;
        } catch (RuntimeException failure) {
            System.setProperty(STATUS_PROPERTY, "skipped after an error: " + failure);
            return null;
        }
    }

    static byte[] patch(byte[] classBytes) {
        ClassReader reader = new ClassReader(classBytes);
        if (!VANILLA_CALLS.equals(rangeCheckCalls(reader))) {
            return null;
        }
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                return isRangeCheck(name, descriptor) ? new RelaySearchRedirect(method) : method;
            }
        }, 0);
        return writer.toByteArray();
    }

    static List<Call> rangeCheckCalls(ClassReader reader) {
        List<Call> calls = new ArrayList<>();
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                if (!isRangeCheck(name, descriptor)) {
                    return null;
                }
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String methodName, String methodDescriptor,
                                                boolean isInterface) {
                        calls.add(callOf(opcode, owner, methodName, methodDescriptor));
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return calls;
    }

    private static boolean isRangeCheck(String name, String descriptor) {
        return RANGE_CHECK.equals(name) && RANGE_CHECK_DESCRIPTOR.equals(descriptor);
    }

    private static Call callOf(int opcode, String owner, String name, String descriptor) {
        if (opcode == Opcodes.INVOKESTATIC && GLOBAL_CLASS.equals(owner) && GET_SECTOR.equals(name)
                && GET_SECTOR_DESCRIPTOR.equals(descriptor)) {
            return Call.SECTOR;
        }
        if (opcode == Opcodes.INVOKEINTERFACE && SECTOR_CLASS.equals(owner) && GET_PLAYER_FLEET.equals(name)
                && GET_PLAYER_FLEET_DESCRIPTOR.equals(descriptor)) {
            return Call.PLAYER_FLEET;
        }
        if (opcode == Opcodes.INVOKEVIRTUAL && TARGET_CLASS.equals(owner) && RELAY_SEARCH.equals(name)
                && RELAY_SEARCH_DESCRIPTOR.equals(descriptor)) {
            return Call.RELAY_SEARCH;
        }
        return Call.OTHER;
    }

    private static final class RelaySearchRedirect extends MethodVisitor {

        RelaySearchRedirect(MethodVisitor target) {
            super(Opcodes.ASM9, target);
        }

        @Override
        public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
            switch (callOf(opcode, owner, name, descriptor)) {
                case SECTOR:
                    super.visitVarInsn(Opcodes.ALOAD, 0);
                    break;
                case PLAYER_FLEET:
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, HOOK_CLASS, FLEET_HOOK, FLEET_HOOK_DESCRIPTOR, false);
                    break;
                case RELAY_SEARCH:
                    super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
                    super.visitVarInsn(Opcodes.ALOAD, 0);
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, HOOK_CLASS, RELAY_HOOK, RELAY_HOOK_DESCRIPTOR, false);
                    break;
                default:
                    super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
                    break;
            }
        }
    }
}
