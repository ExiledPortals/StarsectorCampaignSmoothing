package campaignsmoothing.agent;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

public final class PlanetMarketHookTest {

    private static final int TICKS_PER_CYCLE = 8;

    private static int failures;
    private static LocationAPI playerLocation;

    private static final class PlanetMarket {
        final String name;
        final MarketAPI market;
        LocationAPI location;
        int advanceCalls;
        float advancedAmount;

        PlanetMarket(String name, LocationAPI location) {
            this.name = name;
            this.location = location;
            SectorEntityToken planet = stub(SectorEntityToken.class, name + " planet", (methodName, args) ->
                    methodName.equals("getContainingLocation") ? this.location : null);
            this.market = stub(MarketAPI.class, name, (methodName, args) -> {
                if (methodName.equals("advance")) {
                    advanceCalls++;
                    advancedAmount += (Float) args[0];
                } else if (methodName.equals("getPrimaryEntity")) {
                    return planet;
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
        heldTimeIsHandedOverBeforeSaves();
        heldTimeIsForgottenOnGameLoad();

        if (failures > 0) {
            System.out.println(failures + " check(s) failed");
            System.exit(1);
        }
        System.out.println("All planet market hook checks passed");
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

    private static void heldTimeIsHandedOverBeforeSaves() {
        reset();
        LocationAPI remoteSystem = location("remote");
        List<PlanetMarket> planets = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            planets.add(new PlanetMarket("p" + i, remoteSystem));
        }
        for (int tick = 0; tick < 13; tick++) {
            for (PlanetMarket planet : planets) {
                planet.tick(0.5f);
            }
        }
        PlanetMarketHook.advanceHeldTime();
        check(PlanetMarketHook.heldMarketCount() == 0, "nothing held after handing time over");
        for (PlanetMarket planet : planets) {
            check(Math.abs(planet.advancedAmount - 6.5f) < 1e-5, planet.name + " got all 6.5 days before the save, was "
                    + planet.advancedAmount);
        }
    }

    private static void heldTimeIsForgottenOnGameLoad() {
        reset();
        PlanetMarket planet = new PlanetMarket("p", location("remote"));
        planet.tick(0.5f);
        planet.tick(0.5f);
        PlanetMarketHook.forgetHeldTime();
        int callsBefore = planet.advanceCalls;
        PlanetMarketHook.advanceHeldTime();
        check(planet.advanceCalls == callsBefore, "forgotten planet not advanced by a later save");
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

    private static void check(boolean condition, String description) {
        if (!condition) {
            failures++;
            System.out.println("FAIL: " + description);
        }
    }
}
