package campaignsmoothing.patcher;

import static campaignsmoothing.patcher.PatchTestKit.check;

import java.io.IOException;
import java.util.function.UnaryOperator;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class ObfuscatedNameRelinkTest {

    private static final String SETTINGS = "relinktest/Settings";
    private static final String CALLER = "relinktest/Caller";
    private static final String STATIC_METHOD = "while.new";
    private static final String STATIC_FIELD = "while.Object";
    private static final String INSTANCE_METHOD = "class.super";
    private static final String INSTANCE_FIELD = "null.void";

    private ObfuscatedNameRelinkTest() {
    }

    public static void main(String[] gameJars) throws Exception {
        relinkedCallsReachTheObfuscatedMembers();
        for (String gameJar : gameJars) {
            patchedGameClassesKeepNoIllegalNames(gameJar);
        }
        PatchTestKit.finish("obfuscated name relink");
    }

    private static void relinkedCallsReachTheObfuscatedMembers() throws Exception {
        byte[] caller = callerClass();
        check(!ObfuscatedNameRelinker.illegalNames(caller).isEmpty(),
                "the unpatched caller refers to the obfuscated names");
        check(ObfuscatedNameRelinker.illegalNames(settingsClass())
                        .containsAll(java.util.List.of(INSTANCE_METHOD, INSTANCE_FIELD)),
                "the scan also finds obfuscated names a class declares itself");
        byte[] relinked = ClassPatching.rewrite(caller, ClassWriter.COMPUTE_MAXS, (name, descriptor, method) -> method);
        check(ObfuscatedNameRelinker.illegalNames(relinked).isEmpty(), "the relinked caller keeps no illegal names, found "
                + ObfuscatedNameRelinker.illegalNames(relinked));
        TestLoader loader = new TestLoader();
        loader.define(SETTINGS, settingsClass());
        Class<?> callerClass = loader.define(CALLER, relinked);
        Object result = callerClass.getMethod("run").invoke(null);
        check(Float.valueOf(2.5f + 7 + 42 + 9).equals(result),
                "relinked static and instance calls and field reads and writes return what the members hold, got "
                        + result);
    }

    private static void patchedGameClassesKeepNoIllegalNames(String gameJar) throws IOException {
        checkPatched(gameJar, PlanetMarketPatch.TARGET_CLASS, PlanetMarketPatch::patch);
        checkPatched(gameJar, MarketListPatch.TARGET_CLASS, MarketListPatch::patch);
        checkPatched(gameJar, FastForwardPatch.TARGET_CLASS, FastForwardPatch::patch);
        checkPatched(gameJar, DistantEntityPatch.TARGET_CLASS, DistantEntityPatch::patch);
        checkPatched(gameJar, FleetUpdatePatch.TARGET_CLASS, FleetUpdatePatch::patch);
        checkPatched(gameJar, CommRelayPatch.TARGET_CLASS, CommRelayPatch::patch);
        checkPatched(gameJar, HoverCheckPatchTest.tooltipManagerClass(gameJar), HoverCheckPatch::patch);
    }

    private static void checkPatched(String gameJar, String className, UnaryOperator<byte[]> patch)
            throws IOException {
        byte[] patched = patch.apply(PatchTestKit.readClass(gameJar, className));
        check(patched != null && ObfuscatedNameRelinker.illegalNames(patched).isEmpty(),
                gameJar + ": patched " + className + " keeps no illegal names, found "
                        + (patched == null ? "no patch" : ObfuscatedNameRelinker.illegalNames(patched)));
    }

    private static byte[] settingsClass() {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, SETTINGS, null, "java/lang/Object", null);
        FieldVisitor staticField = writer.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, STATIC_FIELD, "I", null,
                null);
        staticField.visitEnd();
        FieldVisitor instanceField = writer.visitField(Opcodes.ACC_PUBLIC, INSTANCE_FIELD, "I", null, null);
        instanceField.visitEnd();

        MethodVisitor init = writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(0, 0);
        init.visitEnd();

        MethodVisitor classInit = writer.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
        classInit.visitCode();
        classInit.visitIntInsn(Opcodes.BIPUSH, 7);
        classInit.visitFieldInsn(Opcodes.PUTSTATIC, SETTINGS, STATIC_FIELD, "I");
        classInit.visitInsn(Opcodes.RETURN);
        classInit.visitMaxs(0, 0);
        classInit.visitEnd();

        MethodVisitor staticMethod = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, STATIC_METHOD, "()F",
                null, null);
        staticMethod.visitCode();
        staticMethod.visitLdcInsn(2.5f);
        staticMethod.visitInsn(Opcodes.FRETURN);
        staticMethod.visitMaxs(0, 0);
        staticMethod.visitEnd();

        MethodVisitor instanceMethod = writer.visitMethod(Opcodes.ACC_PUBLIC, INSTANCE_METHOD, "(I)I", null, null);
        instanceMethod.visitCode();
        instanceMethod.visitVarInsn(Opcodes.ILOAD, 1);
        instanceMethod.visitInsn(Opcodes.ICONST_1);
        instanceMethod.visitInsn(Opcodes.IADD);
        instanceMethod.visitInsn(Opcodes.IRETURN);
        instanceMethod.visitMaxs(0, 0);
        instanceMethod.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static byte[] callerClass() {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, CALLER, null, "java/lang/Object", null);
        MethodVisitor run = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "run", "()Ljava/lang/Object;",
                null, null);
        run.visitCode();
        run.visitTypeInsn(Opcodes.NEW, SETTINGS);
        run.visitInsn(Opcodes.DUP);
        run.visitMethodInsn(Opcodes.INVOKESPECIAL, SETTINGS, "<init>", "()V", false);
        run.visitVarInsn(Opcodes.ASTORE, 0);
        run.visitVarInsn(Opcodes.ALOAD, 0);
        run.visitIntInsn(Opcodes.BIPUSH, 9);
        run.visitFieldInsn(Opcodes.PUTFIELD, SETTINGS, INSTANCE_FIELD, "I");

        run.visitMethodInsn(Opcodes.INVOKESTATIC, SETTINGS, STATIC_METHOD, "()F", false);
        run.visitFieldInsn(Opcodes.GETSTATIC, SETTINGS, STATIC_FIELD, "I");
        run.visitInsn(Opcodes.I2F);
        run.visitInsn(Opcodes.FADD);
        run.visitVarInsn(Opcodes.ALOAD, 0);
        run.visitIntInsn(Opcodes.BIPUSH, 41);
        run.visitMethodInsn(Opcodes.INVOKEVIRTUAL, SETTINGS, INSTANCE_METHOD, "(I)I", false);
        run.visitInsn(Opcodes.I2F);
        run.visitInsn(Opcodes.FADD);
        run.visitVarInsn(Opcodes.ALOAD, 0);
        run.visitFieldInsn(Opcodes.GETFIELD, SETTINGS, INSTANCE_FIELD, "I");
        run.visitInsn(Opcodes.I2F);
        run.visitInsn(Opcodes.FADD);
        run.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Float", "valueOf", "(F)Ljava/lang/Float;", false);
        run.visitInsn(Opcodes.ARETURN);
        run.visitMaxs(0, 0);
        run.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static final class TestLoader extends ClassLoader {

        TestLoader() {
            super(ClassLoader.getSystemClassLoader());
        }

        Class<?> define(String internalName, byte[] classBytes) {
            return defineClass(internalName.replace('/', '.'), classBytes, 0, classBytes.length);
        }
    }
}
