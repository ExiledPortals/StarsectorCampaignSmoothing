package campaignsmoothing.agent;

import static campaignsmoothing.agent.Checks.check;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PlanetMarketHookTest {

    private static final int TICKS_PER_CYCLE = 8;

    private static LocationAPI playerLocation;

    private static final class PlanetMarket {
        final String name;
        final MarketAPI market;
        LocationAPI location;
        boolean conditionMarketOnly = true;
        int advanceCalls;
        float advancedAmount;

        PlanetMarket(String name, LocationAPI location) {
            this.name = name;
            this.location = location;
            SectorEntityToken planet = stub(SectorEntityToken.class, name + " planet", (methodName, args) -> {
                if (methodName.equals("getContainingLocation")) {
                    return this.location;
                }
                return methodName.equals("getId") ? name + " planet" : null;
            });
            this.market = stub(MarketAPI.class, name, (methodName, args) -> {
                if (methodName.equals("advance")) {
                    advanceCalls++;
                    advancedAmount += (Float) args[0];
                } else if (methodName.equals("getPrimaryEntity")) {
                    return planet;
                } else if (methodName.equals("isPlanetConditionMarketOnly")) {
                    return conditionMarketOnly;
                }
                return null;
            });
        }

        void tick(float amount) {
            PlanetMarketHook.advance(market, amount);
        }

        float receivedOrHeld() {
            return advancedAmount + PlanetMarketHook.pendingAmountFor(market);
        }
    }

    private interface Handler {
        Object handle(String methodName, Object[] args);
    }

    public static void main(String[] args) {
        if (Integer.getInteger(PlanetMarketHook.TICKS_PER_CYCLE_PROPERTY, 0) != TICKS_PER_CYCLE) {
            System.out.println("Run with -D" + PlanetMarketHook.TICKS_PER_CYCLE_PROPERTY + "=" + TICKS_PER_CYCLE);
            System.exit(1);
        }
        Global.setSector(stub(SectorAPI.class, "sector", (methodName, methodArgs) ->
                methodName.equals("getCurrentLocation") ? playerLocation : null));

        remotePlanetsAdvanceOncePerCycleWithAllTheirTime();
        remotePlanetsSpreadEvenlyOverTicks();
        planetsInPlayerLocationAdvanceEveryTick();
        arrivingInPlayerLocationHandsOverHeldTime();
        heldTimeIsKeptThroughASaveAndLoad();
        heldTimeIsForgottenOnGameLoad();
        marketsThatJoinedTheEconomyAreNotSaved();
        unclaimedRestoredTimeIsDroppedAfterASweep();

        Checks.finish("planet market hook");
    }

    private static void remotePlanetsAdvanceOncePerCycleWithAllTheirTime() {
        reset();
        LocationAPI remoteSystem = location("remote");
        PlanetMarket planet = new PlanetMarket("p", remoteSystem);
        for (int tick = 0; tick < TICKS_PER_CYCLE * 10; tick++) {
            planet.tick(0.5f);
        }
        check(planet.advanceCalls == 10, "remote planet advanced 10 times in 10 cycles, was " + planet.advanceCalls);
        check(Math.abs(planet.receivedOrHeld() - 40f) < 1e-4, "remote planet got or holds all 40 days, was "
                + planet.receivedOrHeld());
    }

    private static void remotePlanetsSpreadEvenlyOverTicks() {
        reset();
        LocationAPI remoteSystem = location("remote");
        List<PlanetMarket> planets = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            planets.add(new PlanetMarket("p" + i, remoteSystem));
        }
        for (int tick = 0; tick < TICKS_PER_CYCLE; tick++) {
            int callsBefore = totalCalls(planets);
            for (PlanetMarket planet : planets) {
                planet.tick(0.5f);
            }
            check(totalCalls(planets) - callsBefore == 2, "tick " + tick + " advances 2 of 16 remote planets, was "
                    + (totalCalls(planets) - callsBefore));
        }
    }

    private static void planetsInPlayerLocationAdvanceEveryTick() {
        reset();
        playerLocation = location("current");
        PlanetMarket planet = new PlanetMarket("p", playerLocation);
        for (int tick = 0; tick < TICKS_PER_CYCLE; tick++) {
            planet.tick(0.25f);
        }
        check(planet.advanceCalls == TICKS_PER_CYCLE, "planet in player location advanced every tick, was "
                + planet.advanceCalls);
        check(Math.abs(planet.advancedAmount - 2f) < 1e-6, "planet in player location got every tick's time");
        check(PlanetMarketHook.heldMarketCount() == 0, "no time held for planets in player location");
    }

    private static void arrivingInPlayerLocationHandsOverHeldTime() {
        reset();
        LocationAPI system = location("system");
        PlanetMarket planet = new PlanetMarket("p", system);
        int ticks = 0;
        while (planet.advanceCalls == 0 && ticks < TICKS_PER_CYCLE) {
            planet.tick(0.5f);
            ticks++;
        }
        check(planet.advanceCalls == 1, "planet advanced within its first cycle");
        planet.tick(0.5f);
        ticks++;
        check(PlanetMarketHook.pendingAmountFor(planet.market) == 0.5f, "planet holds half a day");
        playerLocation = system;
        planet.tick(0.5f);
        ticks++;
        check(planet.advanceCalls == 2, "arriving planet advances at once");
        check(Math.abs(planet.advancedAmount - ticks * 0.5f) < 1e-6,
                "arriving planet gets held time plus this tick, was " + planet.advancedAmount);
        check(PlanetMarketHook.pendingAmountFor(planet.market) == 0f, "arriving planet holds no time");
        playerLocation = location("elsewhere");
        for (int tick = 0; tick < TICKS_PER_CYCLE * 2; tick++) {
            planet.tick(0.5f);
            ticks++;
        }
        check(planet.advanceCalls == 4, "leaving planet goes back to once per cycle, was " + planet.advanceCalls);
        check(Math.abs(planet.receivedOrHeld() - ticks * 0.5f) < 1e-5, "leaving planet keeps all its time, was "
                + planet.receivedOrHeld());
    }

    private static void heldTimeIsKeptThroughASaveAndLoad() {
        reset();
        LocationAPI remoteSystem = location("remote");
        List<PlanetMarket> planetsBeforeSave = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            planetsBeforeSave.add(new PlanetMarket("p" + i, remoteSystem));
        }
        for (int tick = 0; tick < 13; tick++) {
            for (PlanetMarket planet : planetsBeforeSave) {
                planet.tick(0.5f);
            }
        }
        Map<String, Float> savedHeldTime = PlanetMarketHook.heldTimeByPlanetId();
        int callsAtSave = totalCalls(planetsBeforeSave);
        check(savedHeldTime.size() == 4, "4 of 5 planets hold time at the save, was " + savedHeldTime.size());
        check(totalCalls(planetsBeforeSave) == callsAtSave, "reading the held time advances no planet");

        LocationAPI remoteSystemAfterLoad = location("remote after load");
        List<PlanetMarket> planetsAfterLoad = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            planetsAfterLoad.add(new PlanetMarket("p" + i, remoteSystemAfterLoad));
        }
        LoadedSave.start(Set.of(), savedHeldTime);
        check(PlanetMarketHook.heldTimeByPlanetId().equals(savedHeldTime),
                "a save right after the load keeps the time no planet has claimed yet");
        playerLocation = remoteSystemAfterLoad;
        PlanetMarket inPlayerLocation = planetsAfterLoad.get(4);
        inPlayerLocation.tick(0.5f);
        playerLocation = location("player system after load");
        for (int tick = 0; tick < 19; tick++) {
            for (PlanetMarket planet : planetsAfterLoad) {
                if (tick > 0 || planet != inPlayerLocation) {
                    planet.tick(0.5f);
                }
            }
        }
        for (int i = 0; i < 5; i++) {
            float received = planetsBeforeSave.get(i).advancedAmount + planetsAfterLoad.get(i).receivedOrHeld();
            check(Math.abs(received - 16f) < 1e-4, "p" + i + " gets all 16 days once across the load, was " + received);
        }
    }

    private static void marketsThatJoinedTheEconomyAreNotSaved() {
        reset();
        PlanetMarket planet = new PlanetMarket("p", location("remote"));
        planet.tick(0.5f);
        planet.tick(0.5f);
        check(PlanetMarketHook.heldTimeByPlanetId().containsKey("p planet"), "a held planet market is saved");
        planet.conditionMarketOnly = false;
        check(PlanetMarketHook.heldTimeByPlanetId().isEmpty(),
                "a planet market that became a colony isn't saved, as the hook would never hand it the time");
    }

    private static void unclaimedRestoredTimeIsDroppedAfterASweep() {
        reset();
        PlanetMarketHook.restoreHeldTime(Map.of("removed planet", 3f));
        PlanetMarket planet = new PlanetMarket("p", location("remote"));
        for (int call = 0; call < 200_001; call++) {
            planet.tick(0.001f);
        }
        check(!PlanetMarketHook.heldTimeByPlanetId().containsKey("removed planet"),
                "time restored for a planet that no longer calls the hook is dropped instead of saved forever");
    }

    private static void heldTimeIsForgottenOnGameLoad() {
        reset();
        PlanetMarket planet = new PlanetMarket("p", location("remote"));
        planet.tick(0.5f);
        planet.tick(0.5f);
        PlanetMarketHook.forgetHeldTime();
        check(PlanetMarketHook.heldTimeByPlanetId().isEmpty(), "forgotten planet time isn't kept in a later save");
    }

    private static void reset() {
        PlanetMarketHook.forgetHeldTime();
        playerLocation = location("player system");
    }

    private static int totalCalls(List<PlanetMarket> planets) {
        int calls = 0;
        for (PlanetMarket planet : planets) {
            calls += planet.advanceCalls;
        }
        return calls;
    }

    private static LocationAPI location(String name) {
        return stub(LocationAPI.class, name, (methodName, args) -> null);
    }

    private static <T> T stub(Class<T> type, String name, Handler handler) {
        return type.cast(Proxy.newProxyInstance(PlanetMarketHookTest.class.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "toString":
                            return name;
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        default:
                            return handler.handle(method.getName(), args);
                    }
                }));
    }
}
