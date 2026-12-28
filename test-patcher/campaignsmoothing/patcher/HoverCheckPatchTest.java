package campaignsmoothing.patcher;

import static campaignsmoothing.patcher.PatchTestKit.check;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

public final class HoverCheckPatchTest {

    private static final String CAMPAIGN_ENGINE = "com/fs/starfarer/campaign/CampaignEngine";

    public static void main(String[] gameJars) throws IOException {
        HoverCheckPatch patch = new HoverCheckPatch();
        for (String gameJar : gameJars) {
            List<String> targets = targetClasses(patch, gameJar);
            String tooltipClass = tooltipManagerClass(gameJar);
            check(targets.size() == 1 && targets.get(0).equals(tooltipClass),
                    gameJar + ": the only matching class is the tooltip manager " + tooltipClass + ", found " + targets);
            if (targets.size() == 1) {
                byte[] original = PatchTestKit.readClass(gameJar, targets.get(0));
                filtersTheEntityListRightAfterItIsFetched(gameJar, original);
                leavesAnAlreadyPatchedClassAlone(gameJar, original, patch);
                refusesAChangedConstant(gameJar, original, 150f, 200f, "a longer hover range");
                refusesAChangedConstant(gameJar, original, 0.67f, 1f, "a different jump point factor");
            }
        }
        PatchTestKit.checkIgnoresOtherClasses(patch, HoverCheckPatch.STATUS_PROPERTY, CAMPAIGN_ENGINE);
        check(!HoverCheckPatch.isTopLevelCampaignClass("com/fs/starfarer/campaign/fleet/CampaignFleet")
                        && !HoverCheckPatch.isTopLevelCampaignClass("com/fs/starfarer/campaign/F$1")
                        && HoverCheckPatch.isTopLevelCampaignClass("com/fs/starfarer/campaign/F"),
                "only top-level campaign classes are candidates");
        PatchTestKit.finish("hover check patch");
    }

    private static void filtersTheEntityListRightAfterItIsFetched(String gameJar, byte[] original) {
        HoverCheckPatch.ScanSite scanSite = HoverCheckPatch.findScanSites(original).get(0);
        byte[] patched = HoverCheckPatch.patch(original);
        check(patched != null, gameJar + ": patch applies");
        if (patched == null) {
            return;
        }
        List<Instruction> instructions = PatchTestKit.recordInstructions(patched, scanSite.methodName,
                scanSite.methodDescriptor);
        int list = scanSite.entityListInstruction;
        check(instructions.get(list + 1).is(Opcodes.ALOAD, scanSite.cursorSlot)
                        && instructions.get(list + 2).is(Opcodes.FLOAD, scanSite.viewMultSlot)
                        && MethodCall.isStaticCallTo(instructions.get(list + 3), HoverCheckPatch.HOOK_CLASS)
                        && "entitiesNearCursor".equals(instructions.get(list + 3).name)
                        && instructions.get(list + 4).opcode == Opcodes.ASTORE,
                gameJar + ": the entity list goes through the hook with the cursor and view scale before it's stored");
        int originalSize = PatchTestKit.recordInstructions(original, scanSite.methodName, scanSite.methodDescriptor)
                .size();
        check(instructions.size() == originalSize + 3,
                gameJar + ": only the three hook instructions were added");
        check(PatchTestKit.hookCalls(patched, HoverCheckPatch.HOOK_CLASS).size() == 1,
                gameJar + ": the hook is called once");
    }

    private static void leavesAnAlreadyPatchedClassAlone(String gameJar, byte[] original, HoverCheckPatch patch) {
        byte[] patched = HoverCheckPatch.patch(original);
        GamePatch.Outcome outcome = patched == null ? null : patch.patchTarget(patched);
        check(outcome != null && outcome.patchedBytes == null && outcome.status.startsWith("skipped: "),
                gameJar + ": an already patched class isn't patched again and the status says why");
    }

    private static void refusesAChangedConstant(String gameJar, byte[] original, float vanilla, float changed,
                                                String change) {
        int[] replaced = {0};
        byte[] changedClass = ClassPatching.rewrite(original, (name, descriptor, method) ->
                new MethodVisitor(Opcodes.ASM9, method) {
                    @Override
                    public void visitLdcInsn(Object value) {
                        if (Float.valueOf(vanilla).equals(value)) {
                            replaced[0]++;
                            super.visitLdcInsn(changed);
                        } else {
                            super.visitLdcInsn(value);
                        }
                    }
                });
        check(replaced[0] > 0 && HoverCheckPatch.patch(changedClass) == null,
                gameJar + ": a game version with " + change + " isn't patched");
    }

    private static List<String> targetClasses(HoverCheckPatch patch, String gameJar) throws IOException {
        List<String> targets = new ArrayList<>();
        try (JarFile jar = new JarFile(gameJar)) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!name.endsWith(".class")) {
                    continue;
                }
                String className = name.substring(0, name.length() - ".class".length());
                if (!HoverCheckPatch.isTopLevelCampaignClass(className)) {
                    continue;
                }
                try (InputStream classStream = jar.getInputStream(entry)) {
                    if (patch.isTarget(className, classStream.readAllBytes())) {
                        targets.add(className);
                    }
                }
            }
        }
        return targets;
    }

    static String tooltipManagerClass(String gameJar) throws IOException {
        String[] returnType = {null};
        new ClassReader(PatchTestKit.readClass(gameJar, CAMPAIGN_ENGINE)).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                if ("getTooltipManager".equals(name)) {
                    returnType[0] = Type.getReturnType(descriptor).getInternalName();
                }
                return null;
            }
        }, ClassReader.SKIP_CODE);
        return returnType[0];
    }
}
