package campaignsmoothing.agent;

import com.fs.starfarer.api.campaign.SectorEntityToken;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.util.vector.Vector2f;

public final class HoverCheckHook {

    public static final String NEAR_CURSOR_ONLY_PROPERTY = "campaignsmoothing.hoverCheck.nearCursorOnly";

    static final float VANILLA_HOVER_RANGE = 150f;
    static final float RANGE_MARGIN = 1.01f;

    private HoverCheckHook() {
    }

    public static List<?> entitiesNearCursor(List<?> entities, Vector2f cursor, float viewMult) {
        float range = VANILLA_HOVER_RANGE * viewMult * RANGE_MARGIN;
        if (!FeatureSwitches.hoverCheck || entities == null || cursor == null || !(range > 0f) || Float.isInfinite(range)) {
            return entities;
        }
        float rangeSquared = range * range;
        List<Object> nearCursor = new ArrayList<>();
        for (Object entity : entities) {
            if (!(entity instanceof SectorEntityToken) || isNear((SectorEntityToken) entity, cursor, rangeSquared)) {
                nearCursor.add(entity);
            }
        }
        return nearCursor;
    }

    private static boolean isNear(SectorEntityToken entity, Vector2f cursor, float rangeSquared) {
        Vector2f location = entity.getLocation();
        if (location == null) {
            return true;
        }
        float distanceX = location.x - cursor.x;
        float distanceY = location.y - cursor.y;
        return !(distanceX * distanceX + distanceY * distanceY >= rangeSquared);
    }
}
