package campaignsmoothing.agent;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BattleAPI;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CustomCampaignEntityAPI;
import com.fs.starfarer.api.campaign.JumpPointAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.NascentGravityWellAPI;
import com.fs.starfarer.api.campaign.OrbitAPI;
import com.fs.starfarer.api.campaign.SectorAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.ai.CampaignFleetAIAPI;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.util.vector.Vector2f;

public final class DistantEntityHookTest {

    private static final int STEPS_PER_UPDATE = 4;
    private static final float NEAR_RANGE = 1000f;
    private static final float FAR = NEAR_RANGE * 10f;
    private static final float STEP = 0.1f;
    private static final float TOLERANCE = 0.0001f;

    private static int failures;
    private static final LocationAPI HYPERSPACE = location("hyperspace");
    private static final LocationAPI STAR_SYSTEM = location("star system");
    private static LocationAPI currentLocation;
    private static LocationAPI playerFleetLocation;
    private static boolean fastAdvance;

    private static final class Entity {
        final SectorEntityToken token;
        final OrbitAPI orbit;
        int advanceCalls;
        float advancedAmount;
        int orbitCalls;
        float orbitAmount;

        Entity(Class<? extends SectorEntityToken> type, float x, float radius) {
            Vector2f entityLocation = new Vector2f(x, 0f);
            token = stub(type, type.getSimpleName(), (methodName, args) -> {
                switch (methodName) {
                    case "advance":
                        advanceCalls++;
                        advancedAmount += (Float) args[0];
                        return null;
                    case "getLocation":
                        return entityLocation;
                    case "getRadius":
                        return radius;
                    default:
                        return null;
                }
            });
            orbit = stub(OrbitAPI.class, "orbit", (methodName, args) -> {
                if (methodName.equals("advance")) {
                    orbitCalls++;
                    orbitAmount += (Float) args[0];
                }
                return null;
            });
        }
    }

    private static final class Fleet {
        final CampaignFleetAPI api;
        final CampaignFleetAIAPI ai;
        int aiCalls;
        float aiAmount;
        float logisticsDays;
        LocationAPI location = HYPERSPACE;
        boolean slowMoving;

        Fleet(float x, boolean player, BattleAPI battle) {
            Vector2f fleetLocation = new Vector2f(x, 0f);
            api = stub(CampaignFleetAPI.class, "fleet", (methodName, args) -> {
                switch (methodName) {
                    case "getLocation":
                        return fleetLocation;
                    case "isPlayerFleet":
                        return player;
                    case "getBattle":
                        return battle;
                    case "getContainingLocation":
                        return location;
                    case "wasSlowMoving":
                        return slowMoving;
                    default:
                        return null;
                }
            });
            ai = stub(CampaignFleetAIAPI.class, "fleet ai", (methodName, args) -> {
                if (methodName.equals("advance")) {
                    aiCalls++;
                    aiAmount += (Float) args[0];
                }
                return null;
            });
        }

        void advance(float amount) {
            DistantEntityHook.advanceFleetAi(ai, amount, api);
            float days = DistantEntityHook.logisticsDaysFor(api, amount / 10f);
            if (days != DistantEntityHook.SKIPPED) {
                logisticsDays += days;
            }
        }
    }

    private interface Handler {
        Object handle(String methodName, Object[] args);
    }

    public static void main(String[] args) {
        if (Integer.getInteger(DistantEntityHook.STEPS_PER_UPDATE_PROPERTY, 0) != STEPS_PER_UPDATE
                || !Float.toString(NEAR_RANGE).equals(System.getProperty(DistantEntityHook.NEAR_RANGE_PROPERTY))) {
            System.out.println("Run with -D" + DistantEntityHook.STEPS_PER_UPDATE_PROPERTY + "=" + STEPS_PER_UPDATE
                    + " -D" + DistantEntityHook.NEAR_RANGE_PROPERTY + "=" + NEAR_RANGE);
            System.exit(1);
        }
        Vector2f playerPosition = new Vector2f(0f, 0f);
        CampaignFleetAPI playerFleet = stub(CampaignFleetAPI.class, "player fleet", (methodName, methodArgs) -> {
            switch (methodName) {
                case "getLocation":
                    return playerPosition;
                case "getContainingLocation":
                    return playerFleetLocation;
                default:
                    return null;
            }
        });
        Global.setSector(stub(SectorAPI.class, "sector", (methodName, methodArgs) -> {
            switch (methodName) {
                case "getHyperspace":
                    return HYPERSPACE;
                case "getCurrentLocation":
                    return currentLocation;
                case "getPlayerFleet":
                    return playerFleet;
                case "isInFastAdvance":
                    return fastAdvance;
                default:
                    return null;
            }
        }));

        distantJumpPointsAdvanceOncePerUpdateWithAllTheirTime();
        distantJumpPointsSpreadOverTheSteps();
        distantGravityWellsAreStaggered();
        nearJumpPointsAdvanceEveryStep();
        largeObjectsCountAsNearByTheirEdge();
        orbitsFollowTheirObject();
        otherObjectsAdvanceEveryStep();
        distantFleetAiAndLogisticsAreStaggered();
        thePlayerFleetAndFleetsInBattleOrGoingSlowUpdateEveryStep();
        nothingIsStaggeredInStarSystems();
        nothingIsStaggeredWhileThePlayerIsElsewhere();
        nothingIsStaggeredDuringFastAdvance();

        if (failures > 0) {
            System.out.println(failures + " check(s) failed");
            System.exit(1);
        }
        System.out.println("All distant entity hook checks passed");
    }

    private static void distantJumpPointsAdvanceOncePerUpdateWithAllTheirTime() {
        reset();
        Entity jumpPoint = farJumpPoint();
        stepHyperspace(List.of(jumpPoint), List.of(), STEPS_PER_UPDATE * 3);
        check(jumpPoint.advanceCalls == 3, "distant jump point advanced once per " + STEPS_PER_UPDATE + " steps");
        check(jumpPoint.advancedAmount > STEP * STEPS_PER_UPDATE * 2 + TOLERANCE
                        && jumpPoint.advancedAmount < STEP * STEPS_PER_UPDATE * 3 + TOLERANCE,
                "distant jump point received the time of the steps it skipped, got " + jumpPoint.advancedAmount);
        stepHyperspace(List.of(jumpPoint), List.of(), STEPS_PER_UPDATE * 97);
        float elapsed = STEP * STEPS_PER_UPDATE * 100;
        check(jumpPoint.advanceCalls == 100 && elapsed - jumpPoint.advancedAmount < STEP * STEPS_PER_UPDATE,
                "distant jump point holds back at most one update of time, got " + jumpPoint.advancedAmount
                        + " of " + elapsed);
    }

    private static void distantJumpPointsSpreadOverTheSteps() {
        reset();
        List<Entity> jumpPoints = new ArrayList<>();
        for (int index = 0; index < 200; index++) {
            jumpPoints.add(farJumpPoint());
        }
        int[] callsPerStep = new int[STEPS_PER_UPDATE];
        for (int step = 0; step < STEPS_PER_UPDATE; step++) {
            int callsBefore = totalCalls(jumpPoints);
            stepHyperspace(jumpPoints, List.of(), 1);
            callsPerStep[step] = totalCalls(jumpPoints) - callsBefore;
        }
        check(totalCalls(jumpPoints) == jumpPoints.size(), "every distant jump point advanced exactly once per update");
        for (int calls : callsPerStep) {
            check(calls > 0 && calls < jumpPoints.size() / 2, "distant jump points spread over the steps, got " + calls);
        }
    }

    private static void distantGravityWellsAreStaggered() {
        reset();
        Entity gravityWell = new Entity(NascentGravityWellAPI.class, FAR, 0f);
        stepHyperspace(List.of(gravityWell), List.of(), STEPS_PER_UPDATE * 2);
        check(gravityWell.advanceCalls == 2, "distant gravity well advanced once per update");
    }

    private static void nearJumpPointsAdvanceEveryStep() {
        reset();
        Entity nearby = new Entity(JumpPointAPI.class, NEAR_RANGE - 1f, 0f);
        stepHyperspace(List.of(nearby), List.of(), STEPS_PER_UPDATE * 2);
        check(nearby.advanceCalls == STEPS_PER_UPDATE * 2, "nearby jump point advanced every step");
        check(Math.abs(nearby.advancedAmount - STEP * STEPS_PER_UPDATE * 2) < TOLERANCE,
                "nearby jump point received each step's time");
    }

    private static void largeObjectsCountAsNearByTheirEdge() {
        reset();
        Entity large = new Entity(JumpPointAPI.class, NEAR_RANGE + 500f, 600f);
        stepHyperspace(List.of(large), List.of(), STEPS_PER_UPDATE);
        check(large.advanceCalls == STEPS_PER_UPDATE, "jump point whose edge is in range advanced every step");
    }

    private static void orbitsFollowTheirObject() {
        reset();
        Entity jumpPoint = farJumpPoint();
        stepHyperspace(List.of(jumpPoint), List.of(), STEPS_PER_UPDATE * 2);
        check(jumpPoint.orbitCalls == jumpPoint.advanceCalls, "orbit advanced only when its jump point advanced");
        check(Math.abs(jumpPoint.orbitAmount - jumpPoint.advancedAmount) < TOLERANCE,
                "orbit received the same time as its jump point");
    }

    private static void otherObjectsAdvanceEveryStep() {
        reset();
        Entity sensorGhost = new Entity(CustomCampaignEntityAPI.class, FAR, 0f);
        Entity fleet = new Entity(CampaignFleetAPI.class, FAR, 0f);
        int steps = STEPS_PER_UPDATE * 2;
        stepHyperspace(List.of(sensorGhost, fleet), List.of(), steps);
        check(sensorGhost.advanceCalls == steps && sensorGhost.orbitCalls == steps,
                "distant custom entity advanced every step");
        check(fleet.advanceCalls == steps, "distant fleet's own advance runs every step");
    }

    private static void distantFleetAiAndLogisticsAreStaggered() {
        reset();
        Fleet fleet = new Fleet(FAR, false, null);
        stepHyperspace(List.of(), List.of(fleet), STEPS_PER_UPDATE * 25);
        check(fleet.aiCalls == 25, "distant fleet AI updated once per update, got " + fleet.aiCalls);
        float elapsed = STEP * STEPS_PER_UPDATE * 25;
        check(elapsed - fleet.aiAmount < STEP * STEPS_PER_UPDATE && fleet.aiAmount <= elapsed + TOLERANCE,
                "distant fleet AI received the skipped time, got " + fleet.aiAmount + " of " + elapsed);
        check(Math.abs(fleet.logisticsDays - fleet.aiAmount / 10f) < TOLERANCE,
                "distant fleet logistics received the same share of time in days, got " + fleet.logisticsDays);
    }

    private static void thePlayerFleetAndFleetsInBattleOrGoingSlowUpdateEveryStep() {
        reset();
        Fleet player = new Fleet(FAR, true, null);
        Fleet fighting = new Fleet(FAR, false, stub(BattleAPI.class, "battle", (methodName, args) -> null));
        Fleet near = new Fleet(NEAR_RANGE - 1f, false, null);
        Fleet goingSlow = new Fleet(FAR, false, null);
        goingSlow.slowMoving = true;
        int steps = STEPS_PER_UPDATE * 2;
        stepHyperspace(List.of(), List.of(player, fighting, near, goingSlow), steps);
        check(goingSlow.aiCalls == steps, "fleet going slow, as through a storm, updated every step");
        check(player.aiCalls == steps, "player fleet updated every step");
        check(fighting.aiCalls == steps, "fleet in a battle updated every step");
        check(near.aiCalls == steps && Math.abs(near.logisticsDays - STEP * steps / 10f) < TOLERANCE,
                "nearby fleet updated every step");
    }

    private static void nothingIsStaggeredInStarSystems() {
        reset();
        Entity jumpPoint = farJumpPoint();
        Fleet fleet = new Fleet(FAR, false, null);
        fleet.location = STAR_SYSTEM;
        for (int step = 0; step < STEPS_PER_UPDATE; step++) {
            DistantEntityHook.beginLocationStep(STAR_SYSTEM, STEP);
            DistantEntityHook.advanceEntity(jumpPoint.token, STEP);
            fleet.advance(STEP);
        }
        check(jumpPoint.advanceCalls == STEPS_PER_UPDATE, "star system jump point advanced every step");
        check(fleet.aiCalls == STEPS_PER_UPDATE, "star system fleet updated every step");
    }

    private static void nothingIsStaggeredWhileThePlayerIsElsewhere() {
        reset();
        currentLocation = STAR_SYSTEM;
        playerFleetLocation = STAR_SYSTEM;
        Entity jumpPoint = farJumpPoint();
        Fleet fleet = new Fleet(FAR, false, null);
        stepHyperspace(List.of(jumpPoint), List.of(fleet), STEPS_PER_UPDATE);
        check(jumpPoint.advanceCalls == STEPS_PER_UPDATE,
                "hyperspace jump point advanced every step while the player is away");
        check(fleet.aiCalls == STEPS_PER_UPDATE, "hyperspace fleet updated every step while the player is away");
    }

    private static void nothingIsStaggeredDuringFastAdvance() {
        reset();
        fastAdvance = true;
        Entity jumpPoint = farJumpPoint();
        stepHyperspace(List.of(jumpPoint), List.of(), STEPS_PER_UPDATE);
        check(jumpPoint.advanceCalls == STEPS_PER_UPDATE, "jump point advanced every step during fast advance");
    }

    private static void stepHyperspace(List<Entity> entities, List<Fleet> fleets, int steps) {
        for (int step = 0; step < steps; step++) {
            DistantEntityHook.beginLocationStep(HYPERSPACE, STEP);
            for (Entity entity : entities) {
                DistantEntityHook.advanceEntity(entity.token, STEP);
                DistantEntityHook.advanceOrbit(entity.orbit, STEP);
            }
            for (Fleet fleet : fleets) {
                fleet.advance(STEP);
            }
        }
    }

    private static Entity farJumpPoint() {
        return new Entity(JumpPointAPI.class, FAR, 0f);
    }

    private static void reset() {
        currentLocation = HYPERSPACE;
        playerFleetLocation = HYPERSPACE;
        fastAdvance = true;
        DistantEntityHook.beginLocationStep(HYPERSPACE, STEP);
        fastAdvance = false;
    }

    private static int totalCalls(List<Entity> entities) {
        int calls = 0;
        for (Entity entity : entities) {
            calls += entity.advanceCalls;
        }
        return calls;
    }

    private static LocationAPI location(String name) {
        return stub(LocationAPI.class, name, (methodName, args) -> null);
    }

    private static <T> T stub(Class<T> type, String name, Handler handler) {
        return type.cast(Proxy.newProxyInstance(DistantEntityHookTest.class.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "toString":
                            return name;
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        default:
                            Object result = handler.handle(method.getName(), args);
                            return result != null || !method.getReturnType().isPrimitive()
                                    ? result : defaultValue(method.getReturnType());
                    }
                }));
    }

    private static Object defaultValue(Class<?> primitive) {
        if (primitive == boolean.class) {
            return false;
        }
        if (primitive == float.class) {
            return 0f;
        }
        if (primitive == int.class) {
            return 0;
        }
        if (primitive == void.class) {
            return null;
        }
        throw new IllegalArgumentException("no default for " + primitive);
    }

    private static void check(boolean condition, String description) {
        if (!condition) {
            failures++;
            System.out.println("FAIL: " + description);
        }
    }
}
