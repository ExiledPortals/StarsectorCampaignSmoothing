package campaignsmoothing.patcher;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class FleetUpdatePatchTest {

    private static int failures;

    public static void main(String[] gameJars) throws IOException {
        for (String gameJar : gameJars) {
            byte[] original = readTargetClass(gameJar);
            redirectsTheAiAndLogisticsAdvance(gameJar, original);
            leavesAnAlreadyPatchedClassAlone(gameJar, original);
        }
        ignoresOtherClasses();
        if (failures > 0) {
            System.out.println(failures + " fleet update patch checks failed");
            System.exit(1);
        }
        System.out.println("All fleet update patch checks passed");
    }

    private static void redirectsTheAiAndLogisticsAdvance(String gameJar, byte[] original) {
        byte[] patched = FleetUpdatePatch.patch(original);
        check(patched != null, gameJar + ": patch applies");
        if (patched == null) {
            return;
        }
        int[] directCalls = FleetUpdatePatch.countCalls(new ClassReader(patched));
        check(directCalls[0] == 0 && directCalls[1] == 0, gameJar + ": no direct AI or logistics advance left");
        Map<String, Integer> hookCalls = countHookCalls(patched);
        check(hookCalls.getOrDefault("advanceFleetAi", 0) == 1, gameJar + ": AI advance goes through the hook");
        check(hookCalls.getOrDefault("advanceFleetLogistics", 0) == 1,
                gameJar + ": logistics advance goes through the hook");
    }

    private static void leavesAnAlreadyPatchedClassAlone(String gameJar, byte[] original) {
        byte[] patched = FleetUpdatePatch.patch(original);
        check(patched != null && FleetUpdatePatch.patch(patched) == null,
                gameJar + ": an already patched class isn't patched again");
    }

    private static void ignoresOtherClasses() {
        FleetUpdatePatch transformer = new FleetUpdatePatch();
        check(transformer.transform(null, "com/fs/starfarer/campaign/fleet/LogisticsModule", null, null,
                new byte[0]) == null, "other classes pass through untouched");
    }

    private static Map<String, Integer> countHookCalls(byte[] classBytes) {
        Map<String, Integer> calls = new HashMap<>();
        new ClassReader(classBytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String methodName, String methodDescriptor,
                                                boolean isInterface) {
                        if (opcode == Opcodes.INVOKESTATIC && FleetUpdatePatch.HOOK_CLASS.equals(owner)) {
                            calls.merge(methodName, 1, Integer::sum);
                        }
                    }
                };
            }
        }, 0);
        return calls;
    }

    private static byte[] readTargetClass(String gameJar) throws IOException {
        try (JarFile jar = new JarFile(gameJar)) {
            ZipEntry entry = jar.getEntry(FleetUpdatePatch.TARGET_CLASS + ".class");
            if (entry == null) {
                throw new IOException(gameJar + " has no " + FleetUpdatePatch.TARGET_CLASS);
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
