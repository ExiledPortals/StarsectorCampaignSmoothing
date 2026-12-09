package campaignsmoothing.patcher;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;

public final class FastForwardPatchTest {

    private static int failures;

    public static void main(String[] gameJars) throws IOException {
        for (String gameJar : gameJars) {
            byte[] original = readTargetClass(gameJar);
            findsTheOneFastForwardLoop(gameJar, original);
            insertsTheStepCountAndScaleCalls(gameJar, original);
            leavesAnAlreadyPatchedClassAlone(gameJar, original);
        }
        ignoresOtherClasses();
        if (failures > 0) {
            System.out.println(failures + " fast-forward patch checks failed");
            System.exit(1);
        }
        System.out.println("All fast-forward patch checks passed");
    }

    private static void findsTheOneFastForwardLoop(String gameJar, byte[] original) {
        check(FastForwardPatch.findLoopSites(new ClassReader(original)).size() == 1,
                gameJar + ": exactly one fast-forward loop found");
    }

    private static void insertsTheStepCountAndScaleCalls(String gameJar, byte[] original) {
        FastForwardPatch.LoopSite loopSite = FastForwardPatch.findLoopSites(new ClassReader(original)).get(0);
        byte[] patched = FastForwardPatch.patch(original);
        check(patched != null, gameJar + ": patch applies");
        if (patched == null) {
            return;
        }
        List<FastForwardPatch.Instruction> instructions = recordMethod(patched, loopSite);
        int stepsCall = indexOfHookCall(instructions, "stepsThisFrame");
        int scaleCall = indexOfHookCall(instructions, "scaleStepAmount");
        check(stepsCall >= 2 && scaleCall > stepsCall, gameJar + ": both hook calls present, steps first");
        if (stepsCall < 2 || scaleCall <= stepsCall) {
            return;
        }
        check(instructions.get(stepsCall - 2).opcode == Opcodes.ILOAD
                        && instructions.get(stepsCall - 2).var == loopSite.stepCountSlot
                        && instructions.get(stepsCall - 1).opcode == Opcodes.FLOAD
                        && instructions.get(stepsCall - 1).var == 1,
                gameJar + ": step count hook gets the vanilla step count and the frame amount");
        check(instructions.get(stepsCall + 1).opcode == Opcodes.ISTORE
                        && instructions.get(stepsCall + 1).var == loopSite.stepCountSlot
                        && instructions.get(stepsCall + 2).opcode == Opcodes.ICONST_0
                        && instructions.get(stepsCall + 3).opcode == Opcodes.ISTORE,
                gameJar + ": step count is stored just before the loop counter starts");
        check(instructions.get(scaleCall - 1).opcode == Opcodes.FMUL,
                gameJar + ": step amount is scaled right after the vanilla multiply");
        check(instructions.size() == loopSite.originalInstructionCount + 5,
                gameJar + ": only the five hook instructions were added");
    }

    private static void leavesAnAlreadyPatchedClassAlone(String gameJar, byte[] original) {
        byte[] patched = FastForwardPatch.patch(original);
        check(patched != null && FastForwardPatch.patch(patched) == null,
                gameJar + ": an already patched class isn't patched again");
    }

    private static void ignoresOtherClasses() {
        FastForwardPatch transformer = new FastForwardPatch();
        check(transformer.transform(null, "com/fs/starfarer/campaign/CampaignEngine", null, null, new byte[0]) == null,
                "other classes pass through untouched");
    }

    private static int indexOfHookCall(List<FastForwardPatch.Instruction> instructions, String hookMethod) {
        for (int index = 0; index < instructions.size(); index++) {
            FastForwardPatch.Instruction instruction = instructions.get(index);
            if (instruction.opcode == Opcodes.INVOKESTATIC && FastForwardPatch.HOOK_CLASS.equals(instruction.owner)
                    && hookMethod.equals(instruction.name)) {
                return index;
            }
        }
        return -1;
    }

    private static List<FastForwardPatch.Instruction> recordMethod(byte[] classBytes,
                                                                    FastForwardPatch.LoopSite loopSite) {
        List<FastForwardPatch.Instruction> recorded = new ArrayList<>();
        FastForwardPatch.recordInstructions(new ClassReader(classBytes), loopSite.methodName,
                loopSite.methodDescriptor, recorded);
        return recorded;
    }

    private static byte[] readTargetClass(String gameJar) throws IOException {
        try (JarFile jar = new JarFile(gameJar)) {
            ZipEntry entry = jar.getEntry(FastForwardPatch.TARGET_CLASS + ".class");
            if (entry == null) {
                throw new IOException(gameJar + " has no " + FastForwardPatch.TARGET_CLASS);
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
