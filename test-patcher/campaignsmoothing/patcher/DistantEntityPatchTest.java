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

public final class DistantEntityPatchTest {

    private static int failures;

    public static void main(String[] gameJars) throws IOException {
        for (String gameJar : gameJars) {
            byte[] original = readTargetClass(gameJar);
            redirectsTheEntityAndOrbitAdvance(gameJar, original);
            leavesAnAlreadyPatchedClassAlone(gameJar, original);
        }
        ignoresOtherClasses();
        if (failures > 0) {
            System.out.println(failures + " distant entity patch checks failed");
            System.exit(1);
        }
        System.out.println("All distant entity patch checks passed");
    }

    private static void redirectsTheEntityAndOrbitAdvance(String gameJar, byte[] original) {
        Map<String, Integer> before = countCalls(original);
        byte[] patched = DistantEntityPatch.patch(original);
        check(patched != null, gameJar + ": patch applies");
        if (patched == null) {
            return;
        }
        Map<String, Integer> after = countCalls(patched);
        check(after.getOrDefault("beginLocationStep", 0) == 1, gameJar + ": the location step is announced once");
        check(after.getOrDefault("advanceEntity", 0) == 1, gameJar + ": entity advance goes through the hook");
        check(after.getOrDefault("advanceOrbit", 0) == 1, gameJar + ": orbit advance goes through the hook");
        check(after.getOrDefault("entity advance", 0) == before.get("entity advance") - 1,
                gameJar + ": no direct entity advance left in the loop");
        check(after.getOrDefault("orbit advance", 0) == before.get("orbit advance") - 1,
                gameJar + ": only the entity loop's orbit advance was redirected");
    }

    private static void leavesAnAlreadyPatchedClassAlone(String gameJar, byte[] original) {
        byte[] patched = DistantEntityPatch.patch(original);
        check(patched != null && DistantEntityPatch.patch(patched) == null,
                gameJar + ": an already patched class isn't patched again");
    }

    private static void ignoresOtherClasses() {
        DistantEntityPatch transformer = new DistantEntityPatch();
        check(transformer.transform(null, "com/fs/starfarer/campaign/StarSystem", null, null, new byte[0]) == null,
                "other classes pass through untouched");
    }

    private static Map<String, Integer> countCalls(byte[] classBytes) {
        Map<String, Integer> calls = new HashMap<>();
        new ClassReader(classBytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                if (!name.equals("advance")) {
                    return null;
                }
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String methodName, String methodDescriptor,
                                                boolean isInterface) {
                        if (opcode == Opcodes.INVOKESTATIC && DistantEntityPatch.HOOK_CLASS.equals(owner)) {
                            calls.merge(methodName, 1, Integer::sum);
                        } else if (DistantEntityPatch.isEntityAdvance(opcode, owner, methodName, methodDescriptor)) {
                            calls.merge("entity advance", 1, Integer::sum);
                        } else if (DistantEntityPatch.isOrbitAdvance(opcode, owner, methodName, methodDescriptor)) {
                            calls.merge("orbit advance", 1, Integer::sum);
                        }
                    }
                };
            }
        }, 0);
        return calls;
    }

    private static byte[] readTargetClass(String gameJar) throws IOException {
        try (JarFile jar = new JarFile(gameJar)) {
            ZipEntry entry = jar.getEntry(DistantEntityPatch.TARGET_CLASS + ".class");
            if (entry == null) {
                throw new IOException(gameJar + " has no " + DistantEntityPatch.TARGET_CLASS);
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
