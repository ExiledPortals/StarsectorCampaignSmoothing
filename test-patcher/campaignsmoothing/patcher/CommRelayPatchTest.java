package campaignsmoothing.patcher;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class CommRelayPatchTest {

    private static int failures;

    public static void main(String[] gameJars) throws IOException {
        for (String gameJar : gameJars) {
            byte[] original = readTargetClass(gameJar);
            wrapsTheRelaySearch(gameJar, original);
            leavesAnAlreadyPatchedClassAlone(gameJar, original);
        }
        ignoresOtherClasses();
        if (failures > 0) {
            System.out.println(failures + " comm relay patch checks failed");
            System.exit(1);
        }
        System.out.println("All comm relay patch checks passed");
    }

    private static void wrapsTheRelaySearch(String gameJar, byte[] original) {
        check(CommRelayPatch.VANILLA_CALLS.equals(CommRelayPatch.rangeCheckCalls(new ClassReader(original))),
                gameJar + ": the range check is the vanilla relay search");
        byte[] patched = CommRelayPatch.patch(original);
        check(patched != null, gameJar + ": patch applies");
        if (patched == null) {
            return;
        }
        check(CommRelayPatch.rangeCheckCalls(new ClassReader(patched)).equals(List.of(CommRelayPatch.Call.OTHER,
                        CommRelayPatch.Call.RELAY_SEARCH, CommRelayPatch.Call.OTHER)),
                gameJar + ": the player fleet comes from the hook and the search result goes through it");
        check(hookCallsIn(patched).equals(List.of("playerFleetToCheck", "nearestRelay")),
                gameJar + ": the range check calls the two hooks in order, got " + hookCallsIn(patched));
    }

    private static void leavesAnAlreadyPatchedClassAlone(String gameJar, byte[] original) {
        byte[] patched = CommRelayPatch.patch(original);
        check(patched != null && CommRelayPatch.patch(patched) == null,
                gameJar + ": a class without the vanilla search isn't patched again");
    }

    private static void ignoresOtherClasses() {
        CommRelayPatch transformer = new CommRelayPatch();
        check(transformer.transform(null, "com/fs/starfarer/campaign/comms/v2/EventsPanel", null, null,
                new byte[0]) == null, "other classes pass through untouched");
    }

    private static List<String> hookCallsIn(byte[] classBytes) {
        List<String> hookCalls = new ArrayList<>();
        new ClassReader(classBytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String methodName, String methodDescriptor,
                                                boolean isInterface) {
                        if (opcode == Opcodes.INVOKESTATIC && CommRelayPatch.HOOK_CLASS.equals(owner)) {
                            hookCalls.add(methodName);
                        }
                    }
                };
            }
        }, 0);
        return hookCalls;
    }

    private static byte[] readTargetClass(String gameJar) throws IOException {
        try (JarFile jar = new JarFile(gameJar)) {
            ZipEntry entry = jar.getEntry(CommRelayPatch.TARGET_CLASS + ".class");
            if (entry == null) {
                throw new IOException(gameJar + " has no " + CommRelayPatch.TARGET_CLASS);
            }
            try (InputStream classStream = jar.getInputStream(entry)) {
                return classStream.readAllBytes();
            }
        }
    }

    private static void check(boolean passed, String description) {
        if (!passed) {
            failures++;
            System.out.println("FAILED: " + description);
        }
    }
}
