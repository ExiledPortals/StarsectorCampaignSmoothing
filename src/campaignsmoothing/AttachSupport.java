package campaignsmoothing;

public final class AttachSupport {

    private static final String ATTACH_MODULE = "jdk.attach";

    private AttachSupport() {
    }

    public static boolean isAvailable() {
        return ModuleLayer.boot().findModule(ATTACH_MODULE).isPresent();
    }
}
