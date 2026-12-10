package campaignsmoothing.patcher;

import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

final class ObfuscatedNameRelinker extends MethodVisitor {

    private static final String LINK_NAME = "obfuscatedMember";
    private static final Handle LINK = new Handle(Opcodes.H_INVOKESTATIC, "campaignsmoothing/agent/ObfuscatedNameLinks",
            "link", "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;"
            + "ILjava/lang/Class;Ljava/lang/String;)Ljava/lang/invoke/CallSite;", false);
    private static final String ILLEGAL_NAME_CHARACTERS = ".;[/<>";
    private static final int NAME_AND_TYPE_TAG = 12;

    ObfuscatedNameRelinker(MethodVisitor method) {
        super(Opcodes.ASM9, method);
    }

    static boolean isIllegalMemberName(String name) {
        if (name.equals("<init>") || name.equals("<clinit>")) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            if (ILLEGAL_NAME_CHARACTERS.indexOf(name.charAt(i)) >= 0) {
                return true;
            }
        }
        return false;
    }

    static List<String> illegalNames(byte[] classBytes) {
        List<String> found = new ArrayList<>();
        ClassReader reader = new ClassReader(classBytes);
        char[] buffer = new char[reader.getMaxStringLength()];
        for (int item = 1; item < reader.getItemCount(); item++) {
            int offset = reader.getItem(item);
            if (offset > 0 && classBytes[offset - 1] == NAME_AND_TYPE_TAG) {
                String name = reader.readUTF8(offset, buffer);
                if (isIllegalMemberName(name)) {
                    found.add(name);
                }
            }
        }
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public FieldVisitor visitField(int access, String name, String descriptor, String signature,
                                           Object value) {
                if (isIllegalMemberName(name)) {
                    found.add(name);
                }
                return null;
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                if (isIllegalMemberName(name)) {
                    found.add(name);
                }
                return null;
            }
        }, ClassReader.SKIP_CODE);
        return found;
    }

    @Override
    public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
        if (!isIllegalMemberName(name)) {
            super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
            return;
        }
        String linkDescriptor = opcode == Opcodes.INVOKESTATIC ? descriptor : withReceiver(owner, descriptor);
        super.visitInvokeDynamicInsn(LINK_NAME, linkDescriptor, LINK, methodReferenceKind(opcode),
                Type.getObjectType(owner), name);
    }

    @Override
    public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
        if (!isIllegalMemberName(name)) {
            super.visitFieldInsn(opcode, owner, name, descriptor);
            return;
        }
        String receiver = Type.getObjectType(owner).getDescriptor();
        String linkDescriptor;
        int referenceKind;
        switch (opcode) {
            case Opcodes.GETSTATIC:
                linkDescriptor = "()" + descriptor;
                referenceKind = Opcodes.H_GETSTATIC;
                break;
            case Opcodes.PUTSTATIC:
                linkDescriptor = "(" + descriptor + ")V";
                referenceKind = Opcodes.H_PUTSTATIC;
                break;
            case Opcodes.GETFIELD:
                linkDescriptor = "(" + receiver + ")" + descriptor;
                referenceKind = Opcodes.H_GETFIELD;
                break;
            default:
                linkDescriptor = "(" + receiver + descriptor + ")V";
                referenceKind = Opcodes.H_PUTFIELD;
                break;
        }
        super.visitInvokeDynamicInsn(LINK_NAME, linkDescriptor, LINK, referenceKind, Type.getObjectType(owner), name);
    }

    private static String withReceiver(String owner, String descriptor) {
        return "(" + Type.getObjectType(owner).getDescriptor() + descriptor.substring(1);
    }

    private static int methodReferenceKind(int opcode) {
        switch (opcode) {
            case Opcodes.INVOKESTATIC:
                return Opcodes.H_INVOKESTATIC;
            case Opcodes.INVOKESPECIAL:
                return Opcodes.H_INVOKESPECIAL;
            case Opcodes.INVOKEINTERFACE:
                return Opcodes.H_INVOKEINTERFACE;
            default:
                return Opcodes.H_INVOKEVIRTUAL;
        }
    }
}
