package campaignsmoothing.patcher;

record TargetMethod(String name, String descriptor) {

    boolean matches(String methodName, String methodDescriptor) {
        return name.equals(methodName) && descriptor.equals(methodDescriptor);
    }
}
