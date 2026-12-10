package campaignsmoothing;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.SettingsAPI;
import org.json.JSONObject;

final class ModSettings {

    private ModSettings() {
    }

    static int intOr(String key, int fallback) {
        return isSet(key) ? settings().getInt(key) : fallback;
    }

    static float floatOr(String key, float fallback) {
        return isSet(key) ? settings().getFloat(key) : fallback;
    }

    static boolean booleanOr(String key, boolean fallback) {
        return isSet(key) ? settings().getBoolean(key) : fallback;
    }

    private static boolean isSet(String key) {
        JSONObject settingsJson = settings().getSettingsJSON();
        return settingsJson != null && settingsJson.has(key);
    }

    private static SettingsAPI settings() {
        return Global.getSettings();
    }
}
