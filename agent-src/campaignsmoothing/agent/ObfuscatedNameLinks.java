package campaignsmoothing.agent;

import java.lang.invoke.CallSite;
import java.lang.invoke.ConstantCallSite;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandleInfo;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

public final class ObfuscatedNameLinks {

    private ObfuscatedNameLinks() {
    }

    public static CallSite link(MethodHandles.Lookup caller, String linkName, MethodType type, int referenceKind,
                                Class<?> owner, String memberName) throws ReflectiveOperationException {
        return new ConstantCallSite(target(caller, type, referenceKind, owner, memberName).asType(type));
    }

    private static MethodHandle target(MethodHandles.Lookup caller, MethodType type, int referenceKind,
                                       Class<?> owner, String memberName) throws ReflectiveOperationException {
        switch (referenceKind) {
            case MethodHandleInfo.REF_getStatic:
                return caller.findStaticGetter(owner, memberName, type.returnType());
            case MethodHandleInfo.REF_putStatic:
                return caller.findStaticSetter(owner, memberName, type.parameterType(0));
            case MethodHandleInfo.REF_getField:
                return caller.findGetter(owner, memberName, type.returnType());
            case MethodHandleInfo.REF_putField:
                return caller.findSetter(owner, memberName, type.parameterType(1));
            case MethodHandleInfo.REF_invokeStatic:
                return caller.findStatic(owner, memberName, type);
            case MethodHandleInfo.REF_invokeVirtual:
            case MethodHandleInfo.REF_invokeInterface:
                return caller.findVirtual(owner, memberName, type.dropParameterTypes(0, 1));
            case MethodHandleInfo.REF_invokeSpecial:
                return caller.findSpecial(owner, memberName, type.dropParameterTypes(0, 1), caller.lookupClass());
            default:
                throw new IllegalArgumentException("unknown reference kind " + referenceKind);
        }
    }
}
