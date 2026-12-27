package campaignsmoothing;

import com.fs.starfarer.api.Global;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.apache.log4j.Logger;

final class LunaLibSettings {

    private static final Logger LOG = Logger.getLogger(LunaLibSettings.class);
    private static final String LUNALIB_MOD_ID = "lunalib";
    private static final String SETTINGS_CLASS = "lunalib.lunaSettings.LunaSettings";

    private final String modId;
    private final MethodHandle getBoolean;
    private final MethodHandle getInt;

    private LunaLibSettings(String modId, MethodHandle getBoolean, MethodHandle getInt) {
        this.modId = modId;
        this.getBoolean = getBoolean;
        this.getInt = getInt;
    }

    static LunaLibSettings findIfEnabled(String modId) {
        if (!Global.getSettings().getModManager().isModEnabled(LUNALIB_MOD_ID)) {
            return null;
        }
        try {
            Class<?> settingsClass = Class.forName(SETTINGS_CLASS, false, LunaLibSettings.class.getClassLoader());
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            return new LunaLibSettings(modId,
                    lookup.findStatic(settingsClass, "getBoolean",
                            MethodType.methodType(Boolean.class, String.class, String.class)),
                    lookup.findStatic(settingsClass, "getInt",
                            MethodType.methodType(Integer.class, String.class, String.class)));
        } catch (ReflectiveOperationException | LinkageError e) {
            LOG.warn("Campaign Smoothing can't read its LunaLib settings, so it uses settings.json instead", e);
            return null;
        }
    }

    boolean booleanOr(String fieldId, boolean fallback) {
        try {
            Boolean value = (Boolean) getBoolean.invokeExact(modId, fieldId);
            return value == null ? fallback : value;
        } catch (Throwable readFailure) {
            logReadFailure(fieldId, fallback, readFailure);
            return fallback;
        }
    }

    int intOr(String fieldId, int fallback) {
        try {
            Integer value = (Integer) getInt.invokeExact(modId, fieldId);
            return value == null ? fallback : value;
        } catch (Throwable readFailure) {
            logReadFailure(fieldId, fallback, readFailure);
            return fallback;
        }
    }

    private static void logReadFailure(String fieldId, Object fallback, Throwable readFailure) {
        LOG.warn("Campaign Smoothing can't read " + fieldId + " from LunaLib's settings, so it uses " + fallback,
                readFailure);
    }
}
