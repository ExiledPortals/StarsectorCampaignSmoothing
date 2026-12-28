package campaignsmoothing.patcher;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import org.objectweb.asm.Opcodes;

final class PatchTestKit {

    private static int failures;

    private PatchTestKit() {
    }

    static void check(boolean passed, String description) {
        if (!passed) {
            failures++;
            System.out.println("FAILED: " + description);
        }
    }

    static void finish(String suite) {
        if (failures > 0) {
            System.out.println(failures + " " + suite + " checks failed");
            System.exit(1);
        }
        System.out.println("All " + suite + " checks passed");
    }

    static void checkIgnoresOtherClasses(GamePatch patch, String statusProperty, String otherClass) {
        String waiting = System.getProperty(statusProperty);
        byte[] transformed = patch.transform(null, otherClass, null, null, new byte[0]);
        check(transformed == null && waiting != null && waiting.startsWith("waiting for ")
                        && waiting.equals(System.getProperty(statusProperty)),
                otherClass + " passes through untouched and the patch keeps waiting for its class");
    }

    static boolean everyHookCallGetsThis(byte[] classBytes, String hookClass) {
        int[] hookCallsAndThisPassed = {0, 0};
        ClassPatching.scan(classBytes, (name, descriptor) -> new InstructionVisitor(null) {
            @Override
            void visitCall(Instruction call, boolean isInterface) {
                if (MethodCall.isStaticCallTo(call, hookClass)) {
                    hookCallsAndThisPassed[0]++;
                    Instruction previous = previousInstruction();
                    if (previous != null && previous.is(Opcodes.ALOAD, 0)) {
                        hookCallsAndThisPassed[1]++;
                    }
                }
            }
        });
        return hookCallsAndThisPassed[0] > 0 && hookCallsAndThisPassed[0] == hookCallsAndThisPassed[1];
    }

    static byte[] readClass(String gameJar, String className) throws IOException {
        try (JarFile jar = new JarFile(gameJar)) {
            ZipEntry entry = jar.getEntry(className + ".class");
            if (entry == null) {
                throw new IOException(gameJar + " has no " + className);
            }
            try (InputStream classStream = jar.getInputStream(entry)) {
                return classStream.readAllBytes();
            }
        }
    }

    static List<Instruction> recordInstructions(byte[] classBytes, String methodName, String methodDescriptor) {
        List<Instruction> recorded = new ArrayList<>();
        ClassPatching.scan(classBytes, (name, descriptor) -> {
            if (!methodName.equals(name) || !methodDescriptor.equals(descriptor)) {
                return null;
            }
            return new InstructionRecorder() {
                @Override
                public void visitEnd() {
                    recorded.addAll(instructions);
                }
            };
        });
        return recorded;
    }

    static List<String> hookCalls(byte[] classBytes, String hookClass) {
        List<String> hookCalls = new ArrayList<>();
        ClassPatching.scanCalls(classBytes, (name, descriptor) -> true,
                (opcode, owner, callName, callDescriptor) -> {
                    if (MethodCall.isStaticCallTo(new Instruction(opcode, Instruction.NO_VARIABLE, owner, callName,
                            callDescriptor), hookClass)) {
                        hookCalls.add(callName);
                    }
                });
        return hookCalls;
    }
}
