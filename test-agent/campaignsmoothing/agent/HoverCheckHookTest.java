package campaignsmoothing.agent;

import static campaignsmoothing.agent.Checks.check;

import com.fs.starfarer.api.campaign.SectorEntityToken;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.lwjgl.util.vector.Vector2f;

public final class HoverCheckHookTest {

    public static void main(String[] args) {
        keepsOnlyEntitiesNearTheCursorInOrder();
        rangeFollowsTheZoom();
        leavesWhatItCanNotMeasure();
        picksTheSameEntityAsTheFullScan();
        Checks.finish("hover check hook");
    }

    private static void keepsOnlyEntitiesNearTheCursorInOrder() {
        SectorEntityToken near = entity(100f, 0f, 10f);
        SectorEntityToken far = entity(300f, 0f, 500f);
        SectorEntityToken alsoNear = entity(0f, -149f, 10f);
        List<?> kept = HoverCheckHook.entitiesNearCursor(List.of(near, far, alsoNear), new Vector2f(0f, 0f), 1f);
        check(kept.equals(List.of(near, alsoNear)), "keeps the two entities within 150 units, in order, was " + kept.size());
    }

    private static void rangeFollowsTheZoom() {
        SectorEntityToken entity = entity(250f, 0f, 500f);
        check(HoverCheckHook.entitiesNearCursor(List.of(entity), new Vector2f(0f, 0f), 1f).isEmpty(),
                "250 units away is out of range at normal zoom");
        check(HoverCheckHook.entitiesNearCursor(List.of(entity), new Vector2f(0f, 0f), 2f).size() == 1,
                "and in range zoomed out to twice the view");
    }

    private static void leavesWhatItCanNotMeasure() {
        List<Object> entities = new ArrayList<>();
        entities.add("not an entity");
        entities.add(entity(Float.NaN, 0f, 10f));
        entities.add(entityWithoutLocation());
        check(HoverCheckHook.entitiesNearCursor(entities, new Vector2f(0f, 0f), 1f).size() == 3,
                "keeps entries it can't measure for vanilla to judge");
        check(HoverCheckHook.entitiesNearCursor(entities, null, 1f) == entities, "no cursor returns the full list");
        check(HoverCheckHook.entitiesNearCursor(entities, new Vector2f(), Float.NaN) == entities,
                "an unreadable zoom returns the full list");
        check(HoverCheckHook.entitiesNearCursor(entities, new Vector2f(), 0f) == entities,
                "a zero zoom returns the full list");
    }

    private static void picksTheSameEntityAsTheFullScan() {
        Random random = new Random(3);
        int mismatches = 0;
        int picked = 0;
        for (int trial = 0; trial < 2000; trial++) {
            List<SectorEntityToken> entities = new ArrayList<>();
            for (int index = 0; index < 60; index++) {
                entities.add(entity(random.nextFloat() * 1200f - 600f, random.nextFloat() * 1200f - 600f,
                        random.nextFloat() < 0.2f ? 400f + random.nextFloat() * 400f : random.nextFloat() * 160f));
            }
            Vector2f cursor = new Vector2f(random.nextFloat() * 800f - 400f, random.nextFloat() * 800f - 400f);
            float viewMult = 0.5f + random.nextFloat() * 2.5f;
            List<?> filtered = HoverCheckHook.entitiesNearCursor(entities, cursor, viewMult);
            SectorEntityToken vanillaPick = vanillaPick(entities, cursor, viewMult);
            if (vanillaPick != vanillaPick(filtered, cursor, viewMult)) {
                mismatches++;
            }
            if (vanillaPick != null) {
                picked++;
            }
        }
        check(mismatches == 0, "the filtered list picks the same entity as the full list, differed " + mismatches + " times");
        check(picked > 200, "enough trials hovered something to be meaningful, " + picked);
    }

    private static SectorEntityToken vanillaPick(List<?> entities, Vector2f cursor, float viewMult) {
        float closest = Float.MAX_VALUE;
        float closestRadius = Float.MAX_VALUE;
        SectorEntityToken pick = null;
        for (Object candidate : entities) {
            SectorEntityToken entity = (SectorEntityToken) candidate;
            float distance = (float) Math.sqrt((cursor.x - entity.getLocation().x) * (cursor.x - entity.getLocation().x)
                    + (cursor.y - entity.getLocation().y) * (cursor.y - entity.getLocation().y));
            float radius = entity.getRadius();
            if (distance < closest && distance < radius && distance < 150f * viewMult) {
                closest = distance;
                pick = entity;
            }
            if (distance + radius < closest + closestRadius && distance < radius && distance < 150f * viewMult) {
                closest = distance;
                pick = entity;
                closestRadius = radius;
            }
        }
        return pick;
    }

    private static SectorEntityToken entity(float x, float y, float radius) {
        Vector2f location = new Vector2f(x, y);
        return token((proxy, method, args) -> {
            switch (method.getName()) {
                case "getLocation":
                    return location;
                case "getRadius":
                    return radius;
                case "equals":
                    return proxy == args[0];
                case "hashCode":
                    return System.identityHashCode(proxy);
                default:
                    return null;
            }
        });
    }

    private static SectorEntityToken entityWithoutLocation() {
        return token((proxy, method, args) -> "equals".equals(method.getName()) ? proxy == args[0]
                : "hashCode".equals(method.getName()) ? System.identityHashCode(proxy) : null);
    }

    private static SectorEntityToken token(java.lang.reflect.InvocationHandler handler) {
        return (SectorEntityToken) Proxy.newProxyInstance(HoverCheckHookTest.class.getClassLoader(),
                new Class<?>[] {SectorEntityToken.class}, handler);
    }
}
