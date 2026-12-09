package campaignsmoothing.patcher;

import java.io.IOException;
import java.io.InputStream;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class PlanetMarketPatchTest {

    private static int failures;

    public static void main(String[] gameJars) throws IOException {
        for (String gameJar : gameJars) {
            byte[] original = readTargetClass(gameJar);
            redirectsTheOneMarketAdvanceCall(gameJar, original);
            leavesAnAlreadyRedirectedClassAlone(gameJar, original);
        }
        ignoresOtherClasses();
        if (failures > 0) {
            System.out.println(failures + " planet market patch checks failed");
            System.exit(1);
        }
        System.out.println("All planet market patch checks passed");
    }

    private static void redirectsTheOneMarketAdvanceCall(String gameJar, byte[] original) {
        byte[] patched = PlanetMarketPatch.patch(original);
        check(patched != null, gameJar + ": patch applies");
        if (patched == null) {
            return;
        }
        check(PlanetMarketPatch.countMarketAdvanceCalls(new ClassReader(patched)) == 0,
                gameJar + ": no direct MarketAPI.advance call left");
        check(countHookCalls(patched) == 1, gameJar + ": exactly one call to the hook");
    }

    private static void leavesAnAlreadyRedirectedClassAlone(String gameJar, byte[] original) {
        byte[] patched = PlanetMarketPatch.patch(original);
        check(patched != null && PlanetMarketPatch.patch(patched) == null,
                gameJar + ": a class without the vanilla call isn't patched again");
    }

    private static void ignoresOtherClasses() {
        PlanetMarketPatch transformer = new PlanetMarketPatch();
        check(transformer.transform(null, "com/fs/starfarer/campaign/CampaignPlanet", null, null, new byte[0]) == null,
                "other classes pass through untouched");
    }

    private static int countHookCalls(byte[] classBytes) {
        int[] hookCalls = {0};
        new ClassReader(classBytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String methodName, String methodDescriptor,
                                                boolean isInterface) {
                        if (opcode == Opcodes.INVOKESTATIC && PlanetMarketPatch.HOOK_CLASS.equals(owner)) {
                            hookCalls[0]++;
                        }
                    }
                };
            }
        }, 0);
        return hookCalls[0];
    }

    private static byte[] readTargetClass(String gameJar) throws IOException {
        try (JarFile jar = new JarFile(gameJar)) {
            ZipEntry entry = jar.getEntry(PlanetMarketPatch.TARGET_CLASS + ".class");
            if (entry == null) {
                throw new IOException(gameJar + " has no " + PlanetMarketPatch.TARGET_CLASS);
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
