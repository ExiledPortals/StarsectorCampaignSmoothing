package campaignsmoothing.patcher;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;

abstract class GamePatch implements ClassFileTransformer {

    static final class Outcome {
        final byte[] patchedBytes;
        final String status;

        private Outcome(byte[] patchedBytes, String status) {
            this.patchedBytes = patchedBytes;
            this.status = status;
        }

        static Outcome withStatus(byte[] patchedBytes, String status) {
            return new Outcome(patchedBytes, status);
        }

        static Outcome of(byte[] patchedBytes, String patchedStatus, String skipReason) {
            return patchedBytes != null ? new Outcome(patchedBytes, patchedStatus) : skipped(skipReason);
        }

        static Outcome skipped(String skipReason) {
            return new Outcome(null, "skipped: " + skipReason);
        }
    }

    private final String statusProperty;
    private final String targetClass;

    GamePatch(String statusProperty, String targetClass) {
        this(statusProperty, targetClass, targetClass.replace('/', '.'));
    }

    GamePatch(String statusProperty, String targetClass, String targetDescription) {
        this.statusProperty = statusProperty;
        this.targetClass = targetClass;
        System.setProperty(statusProperty, "waiting for " + targetDescription + " to load");
    }

    abstract Outcome patchTarget(byte[] classBytes);

    boolean isTarget(String className, byte[] classBytes) {
        return targetClass.equals(className);
    }

    @Override
    public final byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined,
                                  ProtectionDomain protectionDomain, byte[] classBytes) {
        try {
            if (className == null || !isTarget(className, classBytes)) {
                return null;
            }
            Outcome outcome = patchTarget(classBytes);
            System.setProperty(statusProperty, outcome.status);
            return outcome.patchedBytes;
        } catch (RuntimeException failure) {
            System.setProperty(statusProperty, "skipped after an error: " + failure);
            return null;
        }
    }
}
