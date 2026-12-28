package campaignsmoothing.agent;

import static campaignsmoothing.agent.Checks.check;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.AsteroidAPI;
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
import com.fs.starfarer.api.combat.ViewportAPI;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.lwjgl.util.vector.Vector2f;

public final class DistantEntityHookTest {

    private static final int STEPS_PER_UPDATE = 4;
    private static final float NEAR_RANGE = 1000f;
    private static final float FAR = NEAR_RANGE * 10f;
    private static final float STEP = 0.1f;
    private static final float TOLERANCE = 0.0001f;

    private static final LocationAPI HYPERSPACE = location("hyperspace");
    private static final LocationAPI STAR_SYSTEM = location("star system");
    private static LocationAPI currentLocation;
    private static LocationAPI playerFleetLocation;
    private static boolean fastAdvance;
    private static boolean paused;
    private static final Vector2f PLAYER_POSITION = new Vector2f();
    private static CampaignFleetAPI playerFleet;
    private static ViewportAPI viewport;

    private static final class Entity {
        final SectorEntityToken token;
        final OrbitAPI orbit;
        final Vector2f entityLocation;
        final Vector2f velocity = new Vector2f();
        int advanceCalls;
        float advancedAmount;
        int orbitCalls;
        float orbitAmount;
        int locationReads;
        final List<EveryFrameScript> scripts = new ArrayList<>();

        Entity(Class<? extends SectorEntityToken> type, float x, float radius) {
            entityLocation = new Vector2f(x, 0f);
            token = stub(type, type.getSimpleName(), (methodName, args) -> {
                switch (methodName) {
                    case "advance":
                        advanceCalls++;
                        advancedAmount += (Float) args[0];
                        return null;
                    case "getLocation":
                        locationReads++;
                        return entityLocation;
                    case "getRadius":
                        return radius;
                    case "getVelocity":
                        return velocity;
                    case "getScripts":
                        return scripts;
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

        void step(float amount) {
            if (DistantEntityHook.skipsEntityStep(token, amount)) {
                return;
            }
            DistantEntityHook.advanceEntity(token, amount);
            DistantEntityHook.advanceOrbit(orbit, amount);
            entityLocation.x += velocity.x * amount;
            entityLocation.y += velocity.y * amount;
        }
    }

    private static final class Fleet {
        final CampaignFleetAPI api;
        CampaignFleetAIAPI ai;
        int aiCalls;
        float aiAmount;
        float logisticsDays;
        int upkeepCalls;
        float upkeepAmount;
        float upkeepDays;
        Runnable duringUpdate;
        final Vector2f fleetLocation;
        LocationAPI location = HYPERSPACE;
        boolean slowMoving;
        boolean aiSwitchedOff;

        Fleet(float x, boolean player, BattleAPI battle) {
            fleetLocation = new Vector2f(x, 0f);
            api = stub(CampaignFleetAPI.class, "fleet", (methodName, args) -> {
                switch (methodName) {
                    case "advance":
                        runAiAndLogistics((Float) args[0]);
                        return null;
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
            ai = countingAi();
        }

        void replaceAi() {
            ai = countingAi();
        }

        private CampaignFleetAIAPI countingAi() {
            return stub(CampaignFleetAIAPI.class, "fleet ai", (methodName, args) -> {
                if (methodName.equals("advance")) {
                    aiCalls++;
                    aiAmount += (Float) args[0];
                }
                return null;
            });
        }

        void advance(float amount) {
            if (!DistantEntityHook.skipsEntityStep(api, amount)) {
                DistantEntityHook.advanceEntity(api, amount);
            }
        }

        void runAiAndLogistics(float amount) {
            DistantFleetHook.beginFleetUpkeep(api, amount);
            if (duringUpdate != null) {
                duringUpdate.run();
            }
            if (!aiSwitchedOff) {
                DistantFleetHook.advanceFleetAi(ai, amount, api);
            }
            float days = DistantFleetHook.logisticsDaysFor(api, amount / 10f);
            if (days != DistantEntityHook.SKIPPED) {
                logisticsDays += days;
            }
            float upkeepSeconds = DistantFleetHook.upkeepShareFor(api, amount);
            if (upkeepSeconds != DistantEntityHook.SKIPPED) {
                upkeepCalls++;
                upkeepAmount += upkeepSeconds;
                upkeepDays += DistantFleetHook.upkeepShareFor(api, amount / 10f);
            }
            DistantFleetHook.endFleetUpkeep(api);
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
        playerFleet = stub(CampaignFleetAPI.class, "player fleet", (methodName, methodArgs) -> {
            switch (methodName) {
                case "getLocation":
                    return PLAYER_POSITION;
                case "getContainingLocation":
                    return playerFleetLocation;
                default:
                    return null;
            }
        });

        distantJumpPointsAdvanceOncePerUpdateWithAllTheirTime();
        distantObjectsRunningScriptsAdvanceEveryStep();
        distantJumpPointsSpreadOverTheSteps();
        distantGravityWellsAreStaggered();
        distantAsteroidsAreStaggered();
        skippedObjectsStillMoveByTheirVelocity();
        objectsLeavingRangeGetNoTimeTwice();
        objectsEnteringRangeGetTheTimeTheySkipped();
        fleetsCrossingTheRangeGetTheirTimeOnce();
        nearJumpPointsAdvanceEveryStep();
        largeObjectsCountAsNearByTheirEdge();
        orbitsFollowTheirObject();
        otherObjectsAdvanceEveryStep();
        distantFleetAiAndLogisticsAreStaggered();
        distantFleetUpkeepFollowsItsAi();
        nearFleetsAndThePlayerFleetGetTheirUpkeepEveryStep();
        aFleetAdvancedDuringAnotherFleetsUpdateKeepsBothUpkeeps();
        aFleetAdvancedAgainDuringItsOwnUpdateKeepsItsUpkeep();
        upkeepDecisionsEndWithTheFleetsUpdate();
        fleetsAdvancedOutsideTheLocationLoopGetTheUpkeepTheyAreGiven();
        thePlayerFleetAndFleetsInBattleOrGoingSlowUpdateEveryStep();
        nothingIsStaggeredInStarSystems();
        nothingIsStaggeredWhileThePlayerIsElsewhere();
        nothingIsStaggeredDuringFastAdvance();
        distantStaggeredObjectsSkipTheirBookkeeping();
        theUpdateLoopReusesTheBookkeepingDistanceChecks();
        distantObjectsUpdateTheirMapMarkersOnlyOnTheirTurn();
        theBookkeepingReusesTheMapMarkerDistanceChecks();
        fleetsStartingOrStoppingToGoSlowGetTheirTimeOnce();
        distanceChecksStayRightWhenTheUpdateLoopSeesFewerObjects();
        aDistantObjectIsCheckedAgainAsSoonAsThePlayerMovesTowardIt();
        aDistantObjectIsCheckedAgainAsSoonAsTheViewZoomsOut();
        aDistantObjectThatJumpsCloseIsFoundWithinAFewSteps();
        anotherObjectInTheSameLoopPositionIsCheckedAgain();
        distanceChecksDontKeepRemovedObjectsAlive();
        distanceChecksFollowObjectsAddedAndRemovedAheadOfThem();
        skippedObjectsDontReadTheirPositionAgain();
        bookkeepingRunsWhilePaused();
        objectsOnScreenAreNeverStaggered();
        newObjectsNearThePlayerGetOneStep();
        fleetsAdvancedOutsideTheLocationLoopGetTheAmountTheyAreGiven();
        fleetsUpdateOnTheStepAfterTheyStopGoingSlow();
        timeHeldWhenStaggeringStopsIsHandedOverAtTheNextUpdate();
        distantObjectsGetEveryStepFromTheirFirstOne();
        fleetsLeavingHyperspaceGetTheTimeTheyWereOwed();
        fleetsWhoseAiIsSwitchedOffGetNoAiTimeForThoseSteps();
        objectsSharingAnIdentityHoldTheirOwnTime();
        heldTimeSurvivesTheTableGrowing();
        heldTimeOfObjectsThatLeftTheGameIsDropped();
        aReplacedFleetAiGetsNoTimeHeldForTheOldOne();
        heldTimeFollowsObjectsWhenTheLoopChanges();
        asteroidsMovedIntoAStarSystemGetTheTimeTheyHeld();
        anotherSaveStartsWithNoHeldTime();
        stepsPerUpdateIsCapped();
        anInfiniteStepIsNotStaggered();
        bookkeepingRunsOutsideHyperspaceAndWhileThePlayerIsElsewhere();

        Checks.finish("distant entity hook");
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

    private static void distantObjectsRunningScriptsAdvanceEveryStep() {
        reset();
        Entity jumpPoint = farJumpPoint();
        jumpPoint.scripts.add(stub(EveryFrameScript.class, "script", (methodName, args) -> null));
        stepHyperspace(List.of(jumpPoint), List.of(), STEPS_PER_UPDATE * 3);
        check(jumpPoint.advanceCalls == STEPS_PER_UPDATE * 3,
                "a distant jump point running a mod's script advances every step, got " + jumpPoint.advanceCalls);
        check(Math.abs(jumpPoint.advancedAmount - STEP * STEPS_PER_UPDATE * 3) < TOLERANCE,
                "and gets each step's time once, got " + jumpPoint.advancedAmount);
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

    private static void distantAsteroidsAreStaggered() {
        reset();
        Entity asteroid = new Entity(AsteroidAPI.class, FAR, 0f);
        stepHyperspace(List.of(asteroid), List.of(), STEPS_PER_UPDATE * 2);
        check(asteroid.advanceCalls == 2, "distant asteroid advanced once per update");
    }

    private static void skippedObjectsStillMoveByTheirVelocity() {
        reset();
        Entity jumpPoint = farJumpPoint();
        jumpPoint.velocity.set(5f, -2f);
        int steps = STEPS_PER_UPDATE * 3;
        stepHyperspace(List.of(jumpPoint), List.of(), steps);
        check(jumpPoint.advanceCalls == 3, "drifting distant jump point is still staggered");
        check(Math.abs(jumpPoint.entityLocation.x - (FAR + 5f * jumpPoint.advancedAmount)) < TOLERANCE
                        && Math.abs(jumpPoint.entityLocation.y + 2f * jumpPoint.advancedAmount) < TOLERANCE,
                "distant jump point moved by its velocity for all the time it received, got "
                        + jumpPoint.entityLocation + " after " + jumpPoint.advancedAmount + " s");
        jumpPoint.entityLocation.x = NEAR_RANGE - 1f;
        float xBefore = jumpPoint.entityLocation.x;
        float advancedBefore = jumpPoint.advancedAmount;
        stepHyperspace(List.of(jumpPoint), List.of(), 1);
        check(Math.abs(jumpPoint.entityLocation.x - xBefore - 5f * (jumpPoint.advancedAmount - advancedBefore))
                        < TOLERANCE,
                "jump point coming into range moves for the time it catches up on");
    }

    private static void objectsLeavingRangeGetNoTimeTwice() {
        reset();
        Entity jumpPoint = new Entity(JumpPointAPI.class, NEAR_RANGE - 1f, 0f);
        int steps = 0;
        for (int nearSteps = 1; nearSteps < STEPS_PER_UPDATE * 2; nearSteps++) {
            jumpPoint.entityLocation.x = NEAR_RANGE - 1f;
            stepHyperspace(List.of(jumpPoint), List.of(), nearSteps);
            jumpPoint.entityLocation.x = FAR;
            stepHyperspace(List.of(jumpPoint), List.of(), STEPS_PER_UPDATE);
            steps += nearSteps + STEPS_PER_UPDATE;
        }
        float elapsed = STEP * steps;
        check(jumpPoint.advancedAmount <= elapsed + TOLERANCE,
                "jump point moving out of range never receives time twice, got " + jumpPoint.advancedAmount
                        + " of " + elapsed);
        check(elapsed - jumpPoint.advancedAmount < STEP * STEPS_PER_UPDATE,
                "jump point moving out of range holds back at most one update of time, got "
                        + jumpPoint.advancedAmount + " of " + elapsed);
    }

    private static void objectsEnteringRangeGetTheTimeTheySkipped() {
        reset();
        Entity jumpPoint = new Entity(JumpPointAPI.class, NEAR_RANGE - 1f, 0f);
        stepHyperspace(List.of(jumpPoint), List.of(), 1);
        int steps = 1;
        for (int farSteps = 1; farSteps < STEPS_PER_UPDATE * 2; farSteps++) {
            jumpPoint.entityLocation.x = FAR;
            stepHyperspace(List.of(jumpPoint), List.of(), farSteps);
            jumpPoint.entityLocation.x = NEAR_RANGE - 1f;
            stepHyperspace(List.of(jumpPoint), List.of(), 1);
            steps += farSteps + 1;
            float elapsed = STEP * steps;
            check(Math.abs(jumpPoint.advancedAmount - elapsed) < TOLERANCE,
                    "jump point coming into range catches up on the time it skipped, got "
                            + jumpPoint.advancedAmount + " of " + elapsed);
        }
    }

    private static void fleetsCrossingTheRangeGetTheirTimeOnce() {
        reset();
        Fleet fleet = new Fleet(NEAR_RANGE - 1f, false, null);
        int steps = 0;
        for (int round = 1; round < STEPS_PER_UPDATE * 2; round++) {
            fleet.api.getLocation().x = NEAR_RANGE - 1f;
            stepHyperspace(List.of(), List.of(fleet), round);
            fleet.api.getLocation().x = FAR;
            stepHyperspace(List.of(), List.of(fleet), STEPS_PER_UPDATE);
            steps += round + STEPS_PER_UPDATE;
        }
        fleet.api.getLocation().x = NEAR_RANGE - 1f;
        stepHyperspace(List.of(), List.of(fleet), 1);
        steps++;
        float elapsed = STEP * steps;
        check(Math.abs(fleet.aiAmount - elapsed) < TOLERANCE,
                "fleet AI crossing the range receives each second once, got " + fleet.aiAmount + " of " + elapsed);
        check(Math.abs(fleet.logisticsDays - elapsed / 10f) < TOLERANCE,
                "fleet logistics crossing the range receives each day once, got " + fleet.logisticsDays);
        check(Math.abs(fleet.upkeepAmount - elapsed) < TOLERANCE && Math.abs(fleet.upkeepDays - elapsed / 10f) < TOLERANCE,
                "fleet upkeep crossing the range receives each second and day once, got " + fleet.upkeepAmount
                        + " seconds and " + fleet.upkeepDays + " days");
    }

    private static void fleetsStartingOrStoppingToGoSlowGetTheirTimeOnce() {
        reset();
        Fleet fleet = new Fleet(FAR, false, null);
        int steps = 0;
        for (int round = 1; round < STEPS_PER_UPDATE * 2; round++) {
            fleet.slowMoving = true;
            stepHyperspace(List.of(), List.of(fleet), round);
            fleet.slowMoving = false;
            stepHyperspace(List.of(), List.of(fleet), STEPS_PER_UPDATE + round % 3);
            steps += round + STEPS_PER_UPDATE + round % 3;
        }
        fleet.slowMoving = true;
        stepHyperspace(List.of(), List.of(fleet), 1);
        steps++;
        float elapsed = STEP * steps;
        check(Math.abs(fleet.aiAmount - elapsed) < TOLERANCE,
                "distant fleet starting and stopping to go slow receives each second once, got " + fleet.aiAmount
                        + " of " + elapsed);
        check(Math.abs(fleet.logisticsDays - elapsed / 10f) < TOLERANCE,
                "distant fleet starting and stopping to go slow receives each day once, got " + fleet.logisticsDays);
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
        fleet.fleetLocation.x = 0f;
        stepHyperspace(List.of(), List.of(fleet), 1);
        float elapsedWhenNear = elapsed + STEP;
        check(Math.abs(fleet.aiAmount - elapsedWhenNear) < TOLERANCE
                        && Math.abs(fleet.logisticsDays * 10f - elapsedWhenNear) < TOLERANCE,
                "distant fleet AI and logistics each get all their time once the fleet comes near, got "
                        + fleet.aiAmount + " seconds and " + fleet.logisticsDays + " days");
    }

    private static void distantFleetUpkeepFollowsItsAi() {
        reset();
        Fleet fleet = new Fleet(FAR, false, null);
        stepHyperspace(List.of(), List.of(fleet), STEPS_PER_UPDATE * 25 + 1);
        check(fleet.upkeepCalls >= 25 && fleet.upkeepCalls <= 26,
                "distant fleet officers, stats, buffs, hull mods and ship counts update once per update, got "
                        + fleet.upkeepCalls);
        check(Math.abs(fleet.upkeepDays - fleet.logisticsDays) < TOLERANCE
                        && Math.abs(fleet.upkeepDays * 10f - fleet.upkeepAmount) < TOLERANCE,
                "distant fleet upkeep receives the same time as its CR and repairs, in seconds and in days, got "
                        + fleet.upkeepAmount + " seconds and " + fleet.upkeepDays + " days");
        fleet.fleetLocation.x = 0f;
        stepHyperspace(List.of(), List.of(fleet), 1);
        float elapsed = STEP * (STEPS_PER_UPDATE * 25 + 2);
        check(Math.abs(fleet.upkeepAmount - elapsed) < TOLERANCE,
                "distant fleet upkeep gets all its time once the fleet comes near, got " + fleet.upkeepAmount
                        + " of " + elapsed);
    }

    private static void nearFleetsAndThePlayerFleetGetTheirUpkeepEveryStep() {
        reset();
        Fleet player = new Fleet(FAR, true, null);
        Fleet near = new Fleet(NEAR_RANGE - 1f, false, null);
        int steps = STEPS_PER_UPDATE * 3;
        stepHyperspace(List.of(), List.of(player, near), steps);
        check(player.upkeepCalls == steps && near.upkeepCalls == steps
                        && Math.abs(near.upkeepAmount - STEP * steps) < TOLERANCE
                        && Math.abs(near.upkeepDays - STEP * steps / 10f) < TOLERANCE,
                "the player fleet and nearby fleets get their upkeep every step with the step's own time");
    }

    private static void aFleetAdvancedDuringAnotherFleetsUpdateKeepsBothUpkeeps() {
        reset();
        Fleet outer = new Fleet(FAR, false, null);
        Fleet inner = new Fleet(NEAR_RANGE - 1f, false, null);
        outer.duringUpdate = () -> inner.runAiAndLogistics(STEP);
        int steps = STEPS_PER_UPDATE * 5;
        stepHyperspace(List.of(), List.of(outer), steps);
        check(outer.upkeepCalls <= 6 && Math.abs(outer.upkeepDays - outer.logisticsDays) < TOLERANCE,
                "a distant fleet keeps its own upkeep decision when another fleet updates in the middle of its"
                        + " update, got " + outer.upkeepCalls + " updates and " + outer.upkeepAmount + " seconds");
        check(inner.upkeepCalls == steps && Math.abs(inner.upkeepAmount - STEP * steps) < TOLERANCE,
                "the fleet updated in the middle gets its own time, got " + inner.upkeepAmount);
    }

    private static void aFleetAdvancedAgainDuringItsOwnUpdateKeepsItsUpkeep() {
        reset();
        Fleet fleet = new Fleet(FAR, false, null);
        boolean[] nested = {false};
        fleet.duringUpdate = () -> {
            if (!nested[0]) {
                nested[0] = true;
                fleet.runAiAndLogistics(0f);
                nested[0] = false;
            }
        };
        int steps = STEPS_PER_UPDATE * 5;
        stepHyperspace(List.of(), List.of(fleet), steps);
        fleet.fleetLocation.x = 0f;
        stepHyperspace(List.of(), List.of(fleet), 1);
        float elapsed = STEP * (steps + 1);
        check(Math.abs(fleet.upkeepAmount - elapsed) < TOLERANCE && Math.abs(fleet.upkeepDays * 10f - elapsed) < TOLERANCE,
                "a distant fleet that advances itself again during its update still receives each second once, got "
                        + fleet.upkeepAmount + " of " + elapsed);
    }

    private static void upkeepDecisionsEndWithTheFleetsUpdate() {
        float skipped = DistantEntityHook.SKIPPED;
        Object outer = new Object();
        Object inner = new Object();
        FleetUpkeepDecisions decisions = new FleetUpkeepDecisions();
        decisions.remember(outer, 1f, skipped);
        decisions.end(outer);
        check(decisions.shareOf(outer, 1f) == 1f, "a fleet's upkeep decision is dropped when its update ends");
        decisions.remember(outer, 1f, skipped);
        decisions.remember(outer, 0f, 0f);
        decisions.end(outer);
        check(decisions.shareOf(outer, 1f) == skipped,
                "a fleet's own nested update ending leaves the outer update's decision in place");
        decisions.remember(inner, 1f, 1f);
        decisions.end(outer);
        check(decisions.shareOf(outer, 1f) == 1f && decisions.shareOf(inner, 0.5f) == 0.5f,
                "an update that ends drops the decisions of nested updates that never ended, as after an exception");
    }

    private static void fleetsAdvancedOutsideTheLocationLoopGetTheUpkeepTheyAreGiven() {
        reset();
        Fleet fleet = new Fleet(FAR, false, null);
        DistantEntityHook.beginLocationStep(HYPERSPACE, STEP);
        fleet.runAiAndLogistics(0.5f);
        fleet.runAiAndLogistics(0f);
        check(fleet.upkeepCalls == 2 && Math.abs(fleet.upkeepAmount - 0.5f) < TOLERANCE,
                "a fleet advanced outside the hyperspace loop, or by nothing, gets exactly the upkeep it is given");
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
            jumpPoint.step(STEP);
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

    private static void distantStaggeredObjectsSkipTheirBookkeeping() {
        reset();
        DistantEntityHook.beginBookkeepingStep(HYPERSPACE);
        check(DistantEntityHook.skipsBookkeeping(farJumpPoint().token), "distant jump point skips its bookkeeping");
        check(DistantEntityHook.skipsBookkeeping(new Entity(AsteroidAPI.class, FAR, 0f).token),
                "distant asteroid skips its bookkeeping");
        check(!DistantEntityHook.skipsBookkeeping(new Entity(JumpPointAPI.class, NEAR_RANGE - 1f, 0f).token),
                "nearby jump point keeps its bookkeeping");
        check(!DistantEntityHook.skipsBookkeeping(new Entity(CustomCampaignEntityAPI.class, FAR, 0f).token),
                "distant custom entity keeps its bookkeeping");
        check(!DistantEntityHook.skipsBookkeeping(new Entity(CampaignFleetAPI.class, FAR, 0f).token),
                "distant fleet keeps its bookkeeping");
    }

    private static void distantObjectsUpdateTheirMapMarkersOnlyOnTheirTurn() {
        reset();
        Entity far = farJumpPoint();
        Entity near = new Entity(JumpPointAPI.class, NEAR_RANGE - 1f, 0f);
        Entity fleet = new Entity(CampaignFleetAPI.class, FAR, 0f);
        List<Entity> order = List.of(far, near, fleet);
        int steps = STEPS_PER_UPDATE * 3;
        int[] markerUpdates = new int[order.size()];
        for (int step = 0; step < steps; step++) {
            DistantEntityHook.beginBookkeepingStep(HYPERSPACE);
            for (int index = 0; index < order.size(); index++) {
                if (!DistantEntityHook.skipsIndicatorUpdate(order.get(index).token)) {
                    markerUpdates[index]++;
                }
            }
            for (Entity entity : order) {
                DistantEntityHook.skipsBookkeeping(entity.token);
            }
            DistantEntityHook.beginLocationStep(HYPERSPACE, STEP);
            for (Entity entity : order) {
                entity.step(STEP);
            }
        }
        check(markerUpdates[0] >= 2 && markerUpdates[0] <= 4,
                "a distant jump point updates its map marker about once per " + STEPS_PER_UPDATE + " steps, got "
                        + markerUpdates[0] + " over " + steps);
        check(markerUpdates[1] == steps, "a nearby jump point updates its map marker every step");
        check(markerUpdates[2] == steps, "a distant fleet updates its map marker every step");
    }

    private static void theBookkeepingReusesTheMapMarkerDistanceChecks() {
        reset();
        Entity far = farJumpPoint();
        Entity near = new Entity(JumpPointAPI.class, NEAR_RANGE - 1f, 0f);
        List<Entity> order = List.of(far, near);
        int steps = STEPS_PER_UPDATE * 3;
        int farBookkeepingSkips = 0;
        int nearBookkeepingSkips = 0;
        for (int step = 0; step < steps; step++) {
            DistantEntityHook.beginBookkeepingStep(HYPERSPACE);
            for (Entity entity : order) {
                DistantEntityHook.skipsIndicatorUpdate(entity.token);
            }
            farBookkeepingSkips += DistantEntityHook.skipsBookkeeping(far.token) ? 1 : 0;
            nearBookkeepingSkips += DistantEntityHook.skipsBookkeeping(near.token) ? 1 : 0;
            DistantEntityHook.beginLocationStep(HYPERSPACE, STEP);
            for (Entity entity : order) {
                entity.step(STEP);
            }
        }
        check(farBookkeepingSkips == steps, "a distant jump point skips its bookkeeping every step after its marker check");
        check(nearBookkeepingSkips == 0, "a nearby jump point keeps its bookkeeping after its marker check");
        check(far.locationReads <= mostDistanceReads(steps), "the marker, bookkeeping and update loops share one distance"
                + " check, read " + far.locationReads + " times over " + steps + " steps");
        check(far.advanceCalls >= 2 && far.advanceCalls <= 4, "a distant jump point is still staggered, advanced "
                + far.advanceCalls + " times over " + steps + " steps");
        check(near.advanceCalls == steps, "a nearby jump point still advances every step");
    }

    private static void theUpdateLoopReusesTheBookkeepingDistanceChecks() {
        reset();
        Entity far = farJumpPoint();
        Entity near = new Entity(JumpPointAPI.class, NEAR_RANGE - 1f, 0f);
        int steps = STEPS_PER_UPDATE * 3;
        stepHyperspaceWithBookkeeping(List.of(far, near), List.of(far, near), steps);
        check(far.locationReads >= 1 && far.locationReads <= mostDistanceReads(steps),
                "distant jump point's position is read at most once per " + DistanceChecks.RECHECK_EVERY
                        + " steps, got " + far.locationReads + " reads over " + steps + " steps");
        check(far.advanceCalls == 3, "distant jump point is still staggered when the checks are reused");
        check(near.advanceCalls == steps, "nearby jump point still advances every step when the checks are reused");
    }

    private static void distanceChecksStayRightWhenTheUpdateLoopSeesFewerObjects() {
        reset();
        Entity first = farJumpPoint();
        Entity expired = farJumpPoint();
        Entity near = new Entity(JumpPointAPI.class, NEAR_RANGE - 1f, 0f);
        Entity last = farJumpPoint();
        int steps = STEPS_PER_UPDATE * 2;
        stepHyperspaceWithBookkeeping(List.of(first, expired, near, last), List.of(first, near, last), steps);
        check(near.advanceCalls == steps, "nearby jump point after a missing object still advances every step");
        check(first.advanceCalls == 2 && last.advanceCalls == 2,
                "distant jump points around a missing object are still staggered");
        check(last.locationReads <= mostDistanceReads(steps),
                "the reuse picks up again after a missing object, got " + last.locationReads + " reads over "
                        + steps + " steps");
    }

    private static void aDistantObjectIsCheckedAgainAsSoonAsThePlayerMovesTowardIt() {
        reset();
        float start = NEAR_RANGE + DistanceChecks.DRIFT_ALLOWANCE + 2000f;
        Entity jumpPoint = new Entity(JumpPointAPI.class, start, 0f);
        boolean farWhileStill = true;
        for (int step = 0; step < 3; step++) {
            DistantEntityHook.beginBookkeepingStep(HYPERSPACE);
            farWhileStill &= DistantEntityHook.skipsBookkeeping(jumpPoint.token);
        }
        PLAYER_POSITION.set(start - NEAR_RANGE + 100f, 0f);
        DistantEntityHook.beginBookkeepingStep(HYPERSPACE);
        check(farWhileStill && !DistantEntityHook.skipsBookkeeping(jumpPoint.token),
                "a distant jump point counts as near on the step the player comes within range of it");
    }

    private static void aDistantObjectIsCheckedAgainAsSoonAsTheViewZoomsOut() {
        reset();
        Entity jumpPoint = new Entity(JumpPointAPI.class, NEAR_RANGE * 3.5f, 0f);
        boolean farWhileZoomedIn = true;
        for (int step = 0; step < 3; step++) {
            DistantEntityHook.beginBookkeepingStep(HYPERSPACE);
            farWhileZoomedIn &= DistantEntityHook.skipsBookkeeping(jumpPoint.token);
        }
        viewport = viewportOf(NEAR_RANGE * 6f, NEAR_RANGE * 2f);
        DistantEntityHook.beginBookkeepingStep(HYPERSPACE);
        check(farWhileZoomedIn && !DistantEntityHook.skipsBookkeeping(jumpPoint.token),
                "a distant jump point counts as near on the step the view zooms out far enough to show it");
    }

    private static void aDistantObjectThatJumpsCloseIsFoundWithinAFewSteps() {
        reset();
        Entity jumpPoint = farJumpPoint();
        for (int step = 0; step < 3; step++) {
            DistantEntityHook.beginBookkeepingStep(HYPERSPACE);
            DistantEntityHook.skipsBookkeeping(jumpPoint.token);
        }
        jumpPoint.entityLocation.set(0f, 0f);
        int stepsUntilNear = 0;
        boolean far = true;
        while (far && stepsUntilNear < DistanceChecks.RECHECK_EVERY * 2) {
            DistantEntityHook.beginBookkeepingStep(HYPERSPACE);
            far = DistantEntityHook.skipsBookkeeping(jumpPoint.token);
            stepsUntilNear++;
        }
        check(!far && stepsUntilNear <= DistanceChecks.RECHECK_EVERY,
                "a distant jump point moved next to the player counts as near within " + DistanceChecks.RECHECK_EVERY
                        + " steps, took " + stepsUntilNear);
    }

    private static void anotherObjectInTheSameLoopPositionIsCheckedAgain() {
        reset();
        Entity distant = farJumpPoint();
        for (int step = 0; step < 3; step++) {
            DistantEntityHook.beginBookkeepingStep(HYPERSPACE);
            DistantEntityHook.skipsBookkeeping(distant.token);
        }
        Entity near = new Entity(JumpPointAPI.class, NEAR_RANGE - 1f, 0f);
        DistantEntityHook.beginBookkeepingStep(HYPERSPACE);
        check(!DistantEntityHook.skipsBookkeeping(near.token),
                "a nearby jump point taking a distant one's place in the loop counts as near straight away");
    }

    private static void distanceChecksFollowObjectsAddedAndRemovedAheadOfThem() {
        reset();
        Entity distant = farJumpPoint();
        int steps = DistanceChecks.RECHECK_EVERY * 3;
        for (int step = 0; step < steps; step++) {
            List<Entity> order = new ArrayList<>();
            for (int added = 0; added < step % 5; added++) {
                order.add(new Entity(CampaignFleetAPI.class, FAR, 0f));
                order.add(farJumpPoint());
            }
            order.add(distant);
            DistantEntityHook.beginBookkeepingStep(HYPERSPACE);
            for (Entity entity : order) {
                DistantEntityHook.skipsBookkeeping(entity.token);
            }
        }
        check(distant.locationReads <= steps / 3,
                "a distant jump point keeps its distance check while other objects come and go ahead of it, read "
                        + distant.locationReads + " times over " + steps + " steps");
    }

    private static void distanceChecksDontKeepRemovedObjectsAlive() {
        reset();
        java.lang.ref.WeakReference<SectorEntityToken> removed = checkedOnceAndDropped();
        for (int attempt = 0; attempt < 20 && removed.get() != null; attempt++) {
            System.gc();
        }
        check(removed.get() == null, "a jump point removed from hyperspace isn't kept alive by the distance checks");
    }

    private static java.lang.ref.WeakReference<SectorEntityToken> checkedOnceAndDropped() {
        Entity jumpPoint = farJumpPoint();
        DistantEntityHook.beginBookkeepingStep(HYPERSPACE);
        DistantEntityHook.skipsBookkeeping(jumpPoint.token);
        DistantEntityHook.beginLocationStep(HYPERSPACE, STEP);
        jumpPoint.step(STEP);
        return new java.lang.ref.WeakReference<>(jumpPoint.token);
    }

    private static void skippedObjectsDontReadTheirPositionAgain() {
        reset();
        Entity jumpPoint = farJumpPoint();
        int steps = STEPS_PER_UPDATE * 2;
        stepHyperspace(List.of(jumpPoint), List.of(), steps);
        check(jumpPoint.locationReads == steps, "a standing distant jump point reads its position once per step, got "
                + jumpPoint.locationReads);
    }

    private static void objectsOnScreenAreNeverStaggered() {
        reset();
        float screenCorner = (float) Math.hypot(NEAR_RANGE * 2f, NEAR_RANGE);
        viewport = viewportOf(NEAR_RANGE * 4f, NEAR_RANGE * 2f);
        Entity inTheCorner = new Entity(AsteroidAPI.class, screenCorner, 0f);
        Entity pastTheMargin = new Entity(AsteroidAPI.class, screenCorner + DistantEntityHook.VIEW_MARGIN + 1f, 0f);
        int steps = STEPS_PER_UPDATE * 2;
        stepHyperspace(List.of(inTheCorner, pastTheMargin), List.of(), steps);
        check(inTheCorner.advanceCalls == steps, "an asteroid in the corner of a zoomed-out view advances every step");
        check(pastTheMargin.advanceCalls == 2, "an asteroid past the view's margin is still staggered");
        viewport.getCenter().set(NEAR_RANGE * 3f, 0f);
        Entity aheadOfTheView = new Entity(AsteroidAPI.class, NEAR_RANGE * 3f + screenCorner, 0f);
        stepHyperspace(List.of(aheadOfTheView), List.of(), steps);
        check(aheadOfTheView.advanceCalls == steps, "an object at the edge of a view panned away from the fleet"
                + " advances every step");
    }

    private static void newObjectsNearThePlayerGetOneStep() {
        reset();
        stepHyperspace(List.of(), List.of(), STEPS_PER_UPDATE * 2 + 1);
        Entity arrival = new Entity(JumpPointAPI.class, NEAR_RANGE - 1f, 0f);
        Fleet arrivingFleet = new Fleet(NEAR_RANGE - 1f, false, null);
        stepHyperspace(List.of(arrival), List.of(arrivingFleet), 1);
        check(Math.abs(arrival.advancedAmount - STEP) < TOLERANCE,
                "a jump point appearing near the player gets one step, got " + arrival.advancedAmount);
        check(Math.abs(arrivingFleet.aiAmount - STEP) < TOLERANCE
                        && Math.abs(arrivingFleet.logisticsDays - STEP / 10f) < TOLERANCE,
                "a fleet arriving near the player gets one step, got " + arrivingFleet.aiAmount);
    }

    private static void fleetsAdvancedOutsideTheLocationLoopGetTheAmountTheyAreGiven() {
        reset();
        Fleet near = new Fleet(NEAR_RANGE - 1f, false, null);
        Fleet far = new Fleet(FAR, false, null);
        int steps = STEPS_PER_UPDATE * 2;
        for (int step = 0; step < steps; step++) {
            stepHyperspace(List.of(), List.of(near, far), 1);
            near.api.advance(STEP);
            far.api.advance(STEP);
        }
        float elapsedInTheLoop = STEP * steps;
        check(Math.abs(near.aiAmount - elapsedInTheLoop * 2f) < TOLERANCE,
                "a script advancing a nearby fleet after the loop adds its own amount, got " + near.aiAmount);
        check(far.aiCalls == 2 + steps && far.aiAmount <= elapsedInTheLoop * 2f + TOLERANCE,
                "a script advancing a distant fleet after the loop runs its AI every time, got " + far.aiCalls);
    }

    private static void fleetsUpdateOnTheStepAfterTheyStopGoingSlow() {
        reset();
        Fleet fleet = new Fleet(FAR, false, null);
        fleet.slowMoving = true;
        stepHyperspace(List.of(), List.of(fleet), STEPS_PER_UPDATE + 1);
        fleet.slowMoving = false;
        int callsBefore = fleet.aiCalls;
        stepHyperspace(List.of(), List.of(fleet), 1);
        check(fleet.aiCalls == callsBefore + 1, "a distant fleet's AI runs on the step after it stops going slow");
        stepHyperspace(List.of(), List.of(fleet), STEPS_PER_UPDATE - 1);
        check(fleet.aiCalls <= callsBefore + 2, "the fleet is staggered again after that step, got "
                + (fleet.aiCalls - callsBefore) + " updates");
    }

    private static void timeHeldWhenStaggeringStopsIsHandedOverAtTheNextUpdate() {
        reset();
        Entity jumpPoint = farJumpPoint();
        int staggeredSteps = 0;
        int vanillaSteps = 0;
        for (int round = 1; round <= STEPS_PER_UPDATE * 2; round++) {
            stepHyperspace(List.of(jumpPoint), List.of(), round);
            staggeredSteps += round;
            fastAdvance = true;
            stepHyperspace(List.of(jumpPoint), List.of(), 3);
            vanillaSteps += 3;
            fastAdvance = false;
        }
        stepHyperspace(List.of(jumpPoint), List.of(), STEPS_PER_UPDATE + 1);
        staggeredSteps += STEPS_PER_UPDATE + 1;
        fastAdvance = true;
        stepHyperspace(List.of(jumpPoint), List.of(), 1);
        vanillaSteps++;
        float elapsed = STEP * (staggeredSteps + vanillaSteps);
        check(Math.abs(jumpPoint.advancedAmount - elapsed) < TOLERANCE,
                "a distant jump point gets the time it held at its first update after staggering stops, got "
                        + jumpPoint.advancedAmount + " of " + elapsed);
    }

    private static void distantObjectsGetEveryStepFromTheirFirstOne() {
        reset();
        List<Entity> jumpPoints = new ArrayList<>();
        for (int index = 0; index < 40; index++) {
            jumpPoints.add(farJumpPoint());
        }
        int farSteps = STEPS_PER_UPDATE * 2 + 1;
        stepHyperspace(jumpPoints, List.of(), farSteps);
        for (Entity jumpPoint : jumpPoints) {
            jumpPoint.entityLocation.x = 0f;
        }
        stepHyperspace(jumpPoints, List.of(), 1);
        float elapsed = STEP * (farSteps + 1);
        int shortCount = 0;
        for (Entity jumpPoint : jumpPoints) {
            if (Math.abs(jumpPoint.advancedAmount - elapsed) > TOLERANCE) {
                shortCount++;
            }
        }
        check(shortCount == 0, "distant jump points get every step's time from the first step they were seen, "
                + shortCount + " of 40 didn't");
    }

    private static void fleetsLeavingHyperspaceGetTheTimeTheyWereOwed() {
        reset();
        List<Fleet> fleets = new ArrayList<>();
        for (int index = 0; index < 10; index++) {
            fleets.add(new Fleet(FAR, false, null));
        }
        int hyperspaceSteps = STEPS_PER_UPDATE * 2 + 1;
        stepHyperspace(List.of(), fleets, hyperspaceSteps);
        DistantEntityHook.beginLocationStep(STAR_SYSTEM, STEP);
        for (Fleet fleet : fleets) {
            fleet.location = STAR_SYSTEM;
            fleet.advance(STEP);
        }
        float elapsed = STEP * (hyperspaceSteps + 1);
        int shortCount = 0;
        for (Fleet fleet : fleets) {
            if (Math.abs(fleet.aiAmount - elapsed) > TOLERANCE
                    || Math.abs(fleet.logisticsDays * 10f - elapsed) > TOLERANCE) {
                shortCount++;
            }
        }
        check(shortCount == 0, "fleets jumping out of hyperspace get the time they were owed at their next update, "
                + shortCount + " of 10 didn't");
    }

    private static void fleetsWhoseAiIsSwitchedOffGetNoAiTimeForThoseSteps() {
        reset();
        List<Fleet> fleets = new ArrayList<>();
        for (int index = 0; index < 10; index++) {
            fleets.add(new Fleet(FAR, false, null));
        }
        stepHyperspace(List.of(), fleets, 3);
        fleets.forEach(fleet -> fleet.aiSwitchedOff = true);
        stepHyperspace(List.of(), fleets, 3);
        fleets.forEach(fleet -> fleet.aiSwitchedOff = false);
        stepHyperspace(List.of(), fleets, 2);
        fleets.forEach(fleet -> fleet.fleetLocation.x = 0f);
        stepHyperspace(List.of(), fleets, 1);
        int wrong = 0;
        for (Fleet fleet : fleets) {
            if (Math.abs(fleet.aiAmount - STEP * 6) > TOLERANCE
                    || Math.abs(fleet.logisticsDays * 10f - STEP * 9) > TOLERANCE) {
                wrong++;
            }
        }
        check(wrong == 0, "a fleet gets no AI time for steps its AI was switched off, " + wrong + " of 10 did");
    }

    private static void heldTimeFollowsObjectsWhenTheLoopChanges() {
        reset();
        Random random = new Random(7);
        List<Entity> inHyperspace = new ArrayList<>();
        List<Entity> elsewhere = new ArrayList<>();
        Map<Entity, Integer> stepsSeen = new HashMap<>();
        for (int index = 0; index < 40; index++) {
            inHyperspace.add(farJumpPoint());
        }
        List<Entity> everLeft = new ArrayList<>();
        int behindByMoreThanAnUpdate = 0;
        for (int step = 0; step < 200; step++) {
            int change = random.nextInt(7);
            if (change == 0 && !inHyperspace.isEmpty()) {
                Entity leaving = inHyperspace.remove(random.nextInt(inHyperspace.size()));
                elsewhere.add(leaving);
                everLeft.add(leaving);
            } else if (change == 1) {
                inHyperspace.add(random.nextInt(inHyperspace.size() + 1), farJumpPoint());
            } else if (change == 2 && !elsewhere.isEmpty()) {
                inHyperspace.add(random.nextInt(inHyperspace.size() + 1),
                        elsewhere.remove(random.nextInt(elsewhere.size())));
            } else if (change == 3 && inHyperspace.size() >= 2) {
                Collections.swap(inHyperspace, random.nextInt(inHyperspace.size()),
                        random.nextInt(inHyperspace.size()));
            } else if (change == 4 && inHyperspace.size() > 6) {
                int blockStart = random.nextInt(inHyperspace.size() - 6);
                List<Entity> block = new ArrayList<>(inHyperspace.subList(blockStart, blockStart + 6));
                inHyperspace.removeAll(block);
                Collections.reverse(block);
                inHyperspace.addAll(random.nextInt(inHyperspace.size() + 1), block);
            }
            stepHyperspace(inHyperspace, List.of(), 1);
            inHyperspace.forEach(entity -> stepsSeen.merge(entity, 1, Integer::sum));
            for (Entity entity : inHyperspace) {
                if (!everLeft.contains(entity) && STEP * stepsSeen.get(entity) - entity.advancedAmount > STEP * (STEPS_PER_UPDATE - 1) + TOLERANCE) {
                    behindByMoreThanAnUpdate++;
                }
            }
        }
        check(behindByMoreThanAnUpdate == 0, "objects reordered in the loop never fall more than one update behind, "
                + behindByMoreThanAnUpdate + " times one did");
        fastAdvance = true;
        stepHyperspace(inHyperspace, List.of(), 1);
        inHyperspace.forEach(entity -> stepsSeen.merge(entity, 1, Integer::sum));
        DistantEntityHook.beginLocationStep(STAR_SYSTEM, STEP);
        for (Entity entity : elsewhere) {
            entity.step(STEP);
            stepsSeen.merge(entity, 1, Integer::sum);
        }
        int wrong = 0;
        for (Map.Entry<Entity, Integer> seen : stepsSeen.entrySet()) {
            if (Math.abs(seen.getKey().advancedAmount - STEP * seen.getValue()) > TOLERANCE * 10) {
                wrong++;
            }
        }
        check(wrong == 0, "objects added, removed, returned and reordered in the loop each get exactly their own time, "
                + wrong + " of " + stepsSeen.size() + " didn't");
    }

    private static void aReplacedFleetAiGetsNoTimeHeldForTheOldOne() {
        reset();
        List<Fleet> fleets = new ArrayList<>();
        for (int index = 0; index < 10; index++) {
            fleets.add(new Fleet(FAR, false, null));
        }
        stepHyperspace(List.of(), fleets, STEPS_PER_UPDATE * 2 + 1);
        float[] aiTimeBeforeReplacing = new float[fleets.size()];
        for (int index = 0; index < fleets.size(); index++) {
            aiTimeBeforeReplacing[index] = fleets.get(index).aiAmount;
            fleets.get(index).replaceAi();
            fleets.get(index).fleetLocation.x = 0f;
        }
        stepHyperspace(List.of(), fleets, 1);
        int wrong = 0;
        for (int index = 0; index < fleets.size(); index++) {
            if (Math.abs(fleets.get(index).aiAmount - aiTimeBeforeReplacing[index] - STEP) > TOLERANCE) {
                wrong++;
            }
        }
        check(wrong == 0, "a fleet's new AI gets only its own steps, not time held for the AI it replaced, "
                + wrong + " of 10 didn't");
    }

    private static void asteroidsMovedIntoAStarSystemGetTheTimeTheyHeld() {
        reset();
        List<Entity> asteroids = new ArrayList<>();
        for (int index = 0; index < 10; index++) {
            asteroids.add(new Entity(AsteroidAPI.class, FAR, 0f));
        }
        int hyperspaceSteps = STEPS_PER_UPDATE * 2 + 1;
        stepHyperspace(asteroids, List.of(), hyperspaceSteps);
        int starSystemSteps = 3;
        for (int step = 0; step < starSystemSteps; step++) {
            DistantEntityHook.beginLocationStep(STAR_SYSTEM, STEP);
            for (Entity asteroid : asteroids) {
                asteroid.step(STEP);
            }
            stepHyperspace(List.of(), List.of(), 1);
        }
        float elapsed = STEP * (hyperspaceSteps + starSystemSteps);
        int wrong = 0;
        for (Entity asteroid : asteroids) {
            if (Math.abs(asteroid.advancedAmount - elapsed) > TOLERANCE) {
                wrong++;
            }
        }
        check(wrong == 0, "asteroids moved from hyperspace into a star system get the time they held there, "
                + wrong + " of 10 didn't");
    }

    private static void objectsSharingAnIdentityHoldTheirOwnTime() {
        HeldTime heldTime = new HeldTime();
        Object first = new Object();
        Object second = new Object();
        int sharedIdentity = 42;
        heldTime.hold(heldTime.add(first, sharedIdentity), 1f, 0);
        heldTime.hold(heldTime.add(second, sharedIdentity), 2f, 0);
        int firstRecord = heldTime.find(first, sharedIdentity);
        int secondRecord = heldTime.find(second, sharedIdentity);
        check(firstRecord != secondRecord && heldTime.release(firstRecord) == 1f
                        && heldTime.release(secondRecord) == 2f,
                "two objects with the same identity hash each keep their own held time");
    }

    private static void heldTimeSurvivesTheTableGrowing() {
        HeldTime heldTime = new HeldTime();
        List<Object> holders = new ArrayList<>();
        for (int index = 0; index < 5000; index++) {
            Object holder = new Object();
            holders.add(holder);
            heldTime.hold(heldTime.add(holder, System.identityHashCode(holder)), index, 0);
        }
        heldTime.dropUnused(1);
        int wrong = 0;
        for (int index = 0; index < holders.size(); index++) {
            Object holder = holders.get(index);
            int record = heldTime.find(holder, System.identityHashCode(holder));
            if (record == HeldTime.NOT_HELD || heldTime.release(record) != index) {
                wrong++;
            }
        }
        check(wrong == 0, "every held time survives the table growing and dropping unused records, "
                + wrong + " were lost");
    }

    private static void heldTimeOfObjectsThatLeftTheGameIsDropped() {
        HeldTime heldTime = new HeldTime();
        Object gone = new Object();
        Object returning = new Object();
        heldTime.hold(heldTime.add(gone, 1), 1f, 0);
        heldTime.hold(heldTime.add(returning, 2), 1f, 0);
        long lastStep = HeldTime.STEPS_HELD_TIME_WAITS_FOR_ITS_OBJECT;
        for (long step = 8; step < lastStep; step += 8) {
            heldTime.dropUnused(step);
        }
        check(heldTime.find(gone, 1) != HeldTime.NOT_HELD && heldTime.isHoldingTime(),
                "an object away from hyperspace keeps its held time while it may still be advanced elsewhere");
        heldTime.hold(heldTime.find(returning, 2), 1f, lastStep);
        heldTime.dropUnused(lastStep + 8);
        int returningRecord = heldTime.find(returning, 2);
        check(heldTime.find(gone, 1) == HeldTime.NOT_HELD && returningRecord != HeldTime.NOT_HELD
                        && heldTime.release(returningRecord) == 2f && !heldTime.isHoldingTime(),
                "held time of an object unseen for " + lastStep + " steps is dropped, and only that object's");
    }

    private static void anotherSaveStartsWithNoHeldTime() {
        reset();
        Entity oldSaveJumpPoint = farJumpPoint();
        stepHyperspace(List.of(oldSaveJumpPoint), List.of(), STEPS_PER_UPDATE * 3 - 1);
        startAnotherSave();
        Entity jumpPoint = farJumpPoint();
        stepHyperspace(List.of(jumpPoint), List.of(), STEPS_PER_UPDATE * 3);
        check(jumpPoint.advancedAmount <= STEP * STEPS_PER_UPDATE * 3 + TOLERANCE,
                "a jump point in a newly loaded save gets no time held for the old save, got "
                        + jumpPoint.advancedAmount);
    }

    private static void stepsPerUpdateIsCapped() {
        check(DistantEntityHook.parseStepsPerUpdate(Integer.MAX_VALUE) == DistantEntityHook.MAX_STEPS_PER_UPDATE,
                "a huge steps-per-update setting is capped");
        check(DistantEntityHook.parseStepsPerUpdate(-5) == 1, "a negative steps-per-update setting turns it off");
    }

    private static void anInfiniteStepIsNotStaggered() {
        reset();
        Entity jumpPoint = new Entity(JumpPointAPI.class, NEAR_RANGE - 1f, 0f);
        stepHyperspace(List.of(jumpPoint), List.of(), STEPS_PER_UPDATE);
        DistantEntityHook.beginLocationStep(HYPERSPACE, Float.POSITIVE_INFINITY);
        jumpPoint.step(STEP);
        stepHyperspace(List.of(jumpPoint), List.of(), STEPS_PER_UPDATE * 2);
        check(Float.isFinite(jumpPoint.advancedAmount)
                        && Math.abs(jumpPoint.advancedAmount - STEP * (STEPS_PER_UPDATE * 3 + 1)) < TOLERANCE,
                "an infinite step leaves later amounts finite, got " + jumpPoint.advancedAmount);
    }

    private static void bookkeepingRunsWhilePaused() {
        reset();
        paused = true;
        DistantEntityHook.beginBookkeepingStep(HYPERSPACE);
        check(!DistantEntityHook.skipsBookkeeping(farJumpPoint().token),
                "distant jump point keeps its bookkeeping while paused, when its scripts run");
    }

    private static void bookkeepingRunsOutsideHyperspaceAndWhileThePlayerIsElsewhere() {
        reset();
        DistantEntityHook.beginBookkeepingStep(STAR_SYSTEM);
        check(!DistantEntityHook.skipsBookkeeping(farJumpPoint().token), "star system jump point keeps its bookkeeping");
        currentLocation = STAR_SYSTEM;
        playerFleetLocation = STAR_SYSTEM;
        DistantEntityHook.beginBookkeepingStep(HYPERSPACE);
        check(!DistantEntityHook.skipsBookkeeping(farJumpPoint().token),
                "hyperspace jump point keeps its bookkeeping while the player is away");
        reset();
        fastAdvance = true;
        DistantEntityHook.beginBookkeepingStep(HYPERSPACE);
        check(!DistantEntityHook.skipsBookkeeping(farJumpPoint().token),
                "jump point keeps its bookkeeping during fast advance");
    }

    private static void stepHyperspaceWithBookkeeping(List<Entity> bookkeepingOrder, List<Entity> updateOrder,
                                                      int steps) {
        for (int step = 0; step < steps; step++) {
            DistantEntityHook.beginBookkeepingStep(HYPERSPACE);
            for (Entity entity : bookkeepingOrder) {
                DistantEntityHook.skipsBookkeeping(entity.token);
            }
            DistantEntityHook.beginBookkeepingStep(STAR_SYSTEM);
            DistantEntityHook.beginLocationStep(STAR_SYSTEM, STEP);
            DistantEntityHook.beginLocationStep(HYPERSPACE, STEP);
            for (Entity entity : updateOrder) {
                entity.step(STEP);
            }
        }
    }

    private static void stepHyperspace(List<Entity> entities, List<Fleet> fleets, int steps) {
        for (int step = 0; step < steps; step++) {
            DistantEntityHook.beginLocationStep(HYPERSPACE, STEP);
            for (Entity entity : entities) {
                entity.step(STEP);
            }
            for (Fleet fleet : fleets) {
                fleet.advance(STEP);
            }
        }
    }

    private static Entity farJumpPoint() {
        return new Entity(JumpPointAPI.class, FAR, 0f);
    }

    private static int mostDistanceReads(int steps) {
        return 1 + (steps + DistanceChecks.RECHECK_EVERY - 1) / DistanceChecks.RECHECK_EVERY;
    }

    private static void reset() {
        currentLocation = HYPERSPACE;
        playerFleetLocation = HYPERSPACE;
        paused = false;
        fastAdvance = false;
        viewport = null;
        PLAYER_POSITION.set(0f, 0f);
        startAnotherSave();
    }

    private static void startAnotherSave() {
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
                case "isPaused":
                    return paused;
                case "getViewport":
                    return viewport;
                default:
                    return null;
            }
        }));
        LoadedSave.forgetHeldTime();
    }

    private static ViewportAPI viewportOf(float visibleWidth, float visibleHeight) {
        Vector2f viewCentre = new Vector2f(PLAYER_POSITION);
        return stub(ViewportAPI.class, "viewport", (methodName, args) -> {
            switch (methodName) {
                case "getVisibleWidth":
                    return visibleWidth;
                case "getVisibleHeight":
                    return visibleHeight;
                case "getCenter":
                    return viewCentre;
                default:
                    return null;
            }
        });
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
}
