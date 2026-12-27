package campaignsmoothing;

import com.fs.starfarer.api.Global;
import java.util.HashMap;
import java.util.Map;

final class SavedHeldTime {

    private static final String MARKETS_KEY = "campaignSmoothing_heldMarketSeconds";
    private static final String PLANET_MARKETS_KEY = "campaignSmoothing_heldPlanetMarketSeconds";

    private SavedHeldTime() {
    }

    static void store(Map<String, Float> heldTimeByMarketId, Map<String, Float> heldTimeByPlanetId) {
        Map<String, Object> persistentData = Global.getSector().getPersistentData();
        putIfAny(persistentData, MARKETS_KEY, heldTimeByMarketId);
        putIfAny(persistentData, PLANET_MARKETS_KEY, heldTimeByPlanetId);
    }

    static void remove() {
        Map<String, Object> persistentData = Global.getSector().getPersistentData();
        persistentData.remove(MARKETS_KEY);
        persistentData.remove(PLANET_MARKETS_KEY);
    }

    static Map<String, Float> takeMarketTime() {
        return secondsById(Global.getSector().getPersistentData().remove(MARKETS_KEY));
    }

    static Map<String, Float> takePlanetMarketTime() {
        return secondsById(Global.getSector().getPersistentData().remove(PLANET_MARKETS_KEY));
    }

    static Map<String, Float> secondsById(Object savedSeconds) {
        Map<String, Float> secondsById = new HashMap<>();
        if (!(savedSeconds instanceof Map<?, ?> savedMap)) {
            return secondsById;
        }
        for (Map.Entry<?, ?> savedEntry : savedMap.entrySet()) {
            if (savedEntry.getKey() instanceof String id && savedEntry.getValue() instanceof Float seconds
                    && seconds > 0f) {
                secondsById.put(id, seconds);
            }
        }
        return secondsById;
    }

    private static void putIfAny(Map<String, Object> persistentData, String key, Map<String, Float> secondsById) {
        if (secondsById.isEmpty()) {
            persistentData.remove(key);
        } else {
            persistentData.put(key, new HashMap<>(secondsById));
        }
    }
}
