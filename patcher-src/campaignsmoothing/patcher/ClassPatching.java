package campaignsmoothing.patcher;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import java.util.function.BiPredicate;

final class ClassPatching {

    interface MethodRewriter {
        MethodVisitor rewrite(String name, String descriptor, MethodVisitor method);
    }

    interface MethodScanner {
        MethodVisitor scan(String name, String descriptor);
    }

    private ClassPatching() {
    }

    static byte[] rewrite(byte[] classBytes, MethodRewriter rewriter) {
        ClassReader reader = new ClassReader(classBytes);
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                MethodVisitor method = new ObfuscatedNameRelinker(
                        super.visitMethod(access, name, descriptor, signature, exceptions));
                return rewriter.rewrite(name, descriptor, method);
            }
        }, 0);
        return writer.toByteArray();
    }

    static int countCalls(byte[] classBytes, BiPredicate<String, String> scannedMethods, CallMatcher counted) {
        int[] matchingCalls = {0};
        scanCalls(classBytes, scannedMethods, (opcode, owner, name, descriptor) -> {
            if (counted.matches(opcode, owner, name, descriptor)) {
                matchingCalls[0]++;
            }
        });
        return matchingCalls[0];
    }

    static void scanCalls(byte[] classBytes, BiPredicate<String, String> scannedMethods, CallListener listener) {
        scan(classBytes, (name, descriptor) -> scannedMethods.test(name, descriptor) ? callWatcher(listener) : null);
    }

    static void scan(byte[] classBytes, MethodScanner scanner) {
        new ClassReader(classBytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                return scanner.scan(name, descriptor);
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
    }

    static boolean takesFloatAndOneObject(String descriptor) {
        return descriptor.startsWith("(FL") && descriptor.endsWith(";)V")
                && descriptor.indexOf(';') == descriptor.length() - 3;
    }

    private static MethodVisitor callWatcher(CallListener listener) {
        return new MethodVisitor(Opcodes.ASM9) {
            @Override
            public void visitMethodInsn(int opcode, String owner, String name, String descriptor,
                                        boolean isInterface) {
                listener.onCall(opcode, owner, name, descriptor);
            }
        };
    }

    interface CallListener {
        void onCall(int opcode, String owner, String name, String descriptor);
    }

    interface CallMatcher {
        CallMatcher ANY_CALL = (opcode, owner, name, descriptor) -> true;

        boolean matches(int opcode, String owner, String name, String descriptor);
    }
}
