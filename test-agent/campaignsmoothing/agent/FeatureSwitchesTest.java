package campaignsmoothing.agent;

import static campaignsmoothing.agent.Checks.check;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.ai.CampaignFleetAIAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.lwjgl.util.vector.Vector2f;

public final class FeatureSwitchesTest {

    private static final LocationAPI PLAYER_LOCATION = stub(LocationAPI.class, Map.of());
    private static final LocationAPI OTHER_LOCATION = stub(LocationAPI.class, Map.of());
    private static CampaignFleetAPI playerFleet;

    public static void main(String[] args) {
        playerFleet = stub(CampaignFleetAPI.class, Map.of("getContainingLocation", call -> PLAYER_LOCATION));
        Global.setSector(stub(SectorAPI.class, Map.of(
                "getCurrentLocation", call -> PLAYER_LOCATION,
                "getPlayerFleet", call -> playerFleet,
                "isPaused", call -> false)));

        planetMarketsHoldTimeOnlyWhileOn();
        fastForwardRunsTheGamesStepsWhenOff();
        commRelayChecksEveryFrameWhenOff();
        hoverCheckLooksAtEveryObjectWhenOff();
        distantObjectsStepEveryFrameWhenOff();
        distantFleetsNeedDistantObjects();
        marketListsAreCopiedOnlyWhileMarketsAreStaggered();

        allOn();
        Checks.finish("feature switch");
    }

    private static void marketListsAreCopiedOnlyWhileMarketsAreStaggered() {
        List<MarketAPI> liveMarkets = new ArrayList<>(List.of(stub(MarketAPI.class, Map.of())));
        FeatureSwitches.copyMarketListsWhileMarketsAreStaggered(true);
        List<MarketAPI> whileStaggered = MarketListHook.copyOf(liveMarkets);
        check(whileStaggered != liveMarkets && whileStaggered.equals(liveMarkets),
                "while markets are staggered every caller gets its own copy of the list");
        FeatureSwitches.copyMarketListsWhileMarketsAreStaggered(false);
        check(MarketListHook.copyOf(liveMarkets) == liveMarkets,
                "with markets not staggered callers get the game's own list, as in vanilla");
        FeatureSwitches.copyMarketListsWhileMarketsAreStaggered(true);
    }

    private static void planetMarketsHoldTimeOnlyWhileOn() {
        List<Float> advanced = new ArrayList<>();
        SectorEntityToken planet = stub(SectorEntityToken.class, Map.of("getContainingLocation", call -> OTHER_LOCATION));
        MarketAPI market = stub(MarketAPI.class, Map.of(
                "getPrimaryEntity", call -> planet,
                "advance", call -> advanced.add((Float) call[0])));
        allOn();
        PlanetMarketHook.advance(market, 0.1f);
        PlanetMarketHook.advance(market, 0.1f);
        check(PlanetMarketHook.pendingAmountFor(market) > 0f, "a distant planet holds time while planet markets are on");

        FeatureSwitches.applyForLoadedSave(Set.of(FeatureSwitches.PLANET_MARKETS));
        PlanetMarketHook.restoreHeldTime(Map.of());
        check(PlanetMarketHook.heldMarketCount() == 0, "loading a save with planet markets off holds no time");
        advanced.clear();
        PlanetMarketHook.advance(market, 0.1f);
        PlanetMarketHook.advance(market, 0.2f);
        check(advanced.equals(List.of(0.1f, 0.2f)), "with planet markets off every tick advances the planet: " + advanced);
        check(PlanetMarketHook.heldMarketCount() == 0, "with planet markets off no time is held");
    }

    private static void fastForwardRunsTheGamesStepsWhenOff() {
        FeatureSwitches.applyForLoadedSave(Set.of(FeatureSwitches.FAST_FORWARD));
        for (int frame = 0; frame < 50; frame++) {
            check(FastForwardHook.stepsThisFrame(4, 0.05f) == 4, "with fast-forward off the game's step count stays");
            for (int step = 0; step < 4; step++) {
                check(FastForwardHook.scaleStepAmount(0.0125f) == 0.0125f, "with fast-forward off steps keep their length");
                FastForwardHook.stepFinished();
            }
        }
    }

    private static void commRelayChecksEveryFrameWhenOff() {
        int[] scans = {0};
        SectorEntityToken relay = stub(SectorEntityToken.class, Map.of("hasTag", call -> true));
        LocationAPI system = stub(LocationAPI.class, Map.of("getEntitiesWithTag", call -> {
            scans[0]++;
            return List.of(relay);
        }));
        allOn();
        CommRelayHook.relaysIn(system, "comm_relay");
        CommRelayHook.relaysIn(system, "comm_relay");
        check(scans[0] == 1, "with the comm relay switch on a fresh scan is reused");
        FeatureSwitches.applyForLoadedSave(Set.of(FeatureSwitches.COMM_RELAY));
        for (int frame = 0; frame < 3; frame++) {
            check(CommRelayHook.relaysIn(system, "comm_relay").equals(List.of(relay)),
                    "with the comm relay switch off the relays are found");
        }
        check(scans[0] == 4, "with the comm relay switch off every frame scans, got " + scans[0]);
    }

    private static void hoverCheckLooksAtEveryObjectWhenOff() {
        SectorEntityToken farAway = stub(SectorEntityToken.class, Map.of("getLocation", call -> new Vector2f(90000f, 0f)));
        List<SectorEntityToken> entities = List.of(farAway);
        allOn();
        check(HoverCheckHook.entitiesNearCursor(entities, new Vector2f(), 1f).isEmpty(),
                "with the hover switch on far objects are left out");
        FeatureSwitches.applyForLoadedSave(Set.of(FeatureSwitches.HOVER_CHECK));
        check(HoverCheckHook.entitiesNearCursor(entities, new Vector2f(), 1f) == entities,
                "with the hover switch off the game's own list is used");
    }

    private static void distantObjectsStepEveryFrameWhenOff() {
        List<Float> advanced = new ArrayList<>();
        SectorEntityToken jumpPoint = stub(SectorEntityToken.class, Map.of("advance", call -> advanced.add((Float) call[0])));
        FeatureSwitches.applyForLoadedSave(Set.of(FeatureSwitches.DISTANT_OBJECTS));
        for (int step = 0; step < 6; step++) {
            DistantEntityHook.beginLocationStep(PLAYER_LOCATION, 0.1f);
            check(!DistantEntityHook.skipsEntityStep(jumpPoint, 0.1f), "with distant objects off no step is skipped");
            DistantEntityHook.advanceEntity(jumpPoint, 0.1f);
        }
        check(advanced.size() == 6 && advanced.stream().allMatch(amount -> amount == 0.1f),
                "with distant objects off every step advances by the game's amount: " + advanced);
        DistantEntityHook.beginBookkeepingStep(PLAYER_LOCATION);
        check(!DistantEntityHook.skipsBookkeeping(jumpPoint), "with distant objects off bookkeeping always runs");
    }

    private static void distantFleetsNeedDistantObjects() {
        List<Float> aiAmounts = new ArrayList<>();
        CampaignFleetAIAPI ai = stub(CampaignFleetAIAPI.class, Map.of("advance", call -> aiAmounts.add((Float) call[0])));
        CampaignFleetAPI fleet = stub(CampaignFleetAPI.class, Map.of());
        FeatureSwitches.applyForLoadedSave(Set.of(FeatureSwitches.DISTANT_OBJECTS));
        check(!FeatureSwitches.distantFleets, "distant fleets stay off while distant objects are off");
        DistantFleetHook.advanceFleetAi(ai, 0.25f, fleet);
        check(aiAmounts.equals(List.of(0.25f)), "a fleet's AI advances by the game's amount with the switches off");
    }

    private static void allOn() {
        FeatureSwitches.applyForLoadedSave(Set.of());
    }

    // Proxy.newProxyInstance returns Object, and the proxy implements exactly the requested type
    @SuppressWarnings("unchecked")
    private static <T> T stub(Class<T> type, Map<String, Function<Object[], Object>> answers) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, arguments) -> {
            Function<Object[], Object> answer = answers.get(method.getName());
            if (answer != null) {
                Object result = answer.apply(arguments);
                return method.getReturnType() == void.class ? null : result;
            }
            if (method.getName().equals("equals")) {
                return proxy == arguments[0];
            }
            if (method.getName().equals("hashCode")) {
                return System.identityHashCode(proxy);
            }
            if (method.getName().equals("toString")) {
                return type.getSimpleName();
            }
            Class<?> returnType = method.getReturnType();
            if (returnType == boolean.class) {
                return false;
            }
            if (returnType == float.class) {
                return 0f;
            }
            if (returnType == int.class) {
                return 0;
            }
            return null;
        });
    }
}
