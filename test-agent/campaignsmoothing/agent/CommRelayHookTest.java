package campaignsmoothing.agent;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.comm.IntelManagerAPI;
import java.lang.reflect.Proxy;

public final class CommRelayHookTest {

    private static int failures;
    private static long nowNanos;
    private static LocationAPI playerLocation;
    private static CampaignFleetAPI playerFleet;

    private static final class IntelManager {
        final IntelManagerAPI api = stub(IntelManagerAPI.class, "intel manager", methodName -> null);
        final SectorEntityToken relay = stub(SectorEntityToken.class, "comm relay", methodName -> null);
        boolean relayInRange;
        int searches;

        boolean isPlayerInRangeOfCommRelay() {
            CampaignFleetAPI fleet = CommRelayHook.playerFleetToCheck(api);
            return CommRelayHook.nearestRelay(findNearestCommRelayToReceive(fleet), api) != null;
        }

        private SectorEntityToken findNearestCommRelayToReceive(SectorEntityToken fleet) {
            if (fleet == null) {
                return null;
            }
            searches++;
            return relayInRange ? relay : null;
        }
    }

    private interface Handler {
        Object handle(String methodName);
    }

    public static void main(String[] args) {
        CommRelayHook.nanoClock = () -> nowNanos;
        playerFleet = stub(CampaignFleetAPI.class, "player fleet",
                methodName -> methodName.equals("getContainingLocation") ? playerLocation : null);
        Global.setSector(stub(SectorAPI.class, "sector",
                methodName -> methodName.equals("getPlayerFleet") ? playerFleet : null));

        repeatedChecksReuseTheAnswer();
        aRememberedRelayKeepsThePlayerInRange();
        theAnswerIsRefreshedAfterAQuarterSecond();
        changingLocationRefreshesTheAnswer();
        aNewIntelManagerSearchesAgain();
        noPlayerFleetMeansNoRelay();

        if (failures > 0) {
            System.out.println(failures + " check(s) failed");
            System.exit(1);
        }
        System.out.println("All comm relay hook checks passed");
    }

    private static void repeatedChecksReuseTheAnswer() {
        IntelManager intel = fresh();
        boolean first = intel.isPlayerInRangeOfCommRelay();
        nowNanos += CommRelayHook.REFRESH_NANOS / 4;
        boolean second = intel.isPlayerInRangeOfCommRelay();
        check(!first && !second, "cached out-of-range answer matches the game's");
        check(intel.searches == 1, "the relays were searched once, got " + intel.searches);
    }

    private static void aRememberedRelayKeepsThePlayerInRange() {
        IntelManager intel = fresh();
        intel.relayInRange = true;
        intel.isPlayerInRangeOfCommRelay();
        nowNanos += CommRelayHook.REFRESH_NANOS / 4;
        check(intel.isPlayerInRangeOfCommRelay(), "the remembered relay answers in range");
        check(intel.searches == 1, "the relays were searched once, got " + intel.searches);
    }

    private static void theAnswerIsRefreshedAfterAQuarterSecond() {
        IntelManager intel = fresh();
        intel.relayInRange = true;
        intel.isPlayerInRangeOfCommRelay();
        intel.relayInRange = false;
        nowNanos += CommRelayHook.REFRESH_NANOS;
        check(!intel.isPlayerInRangeOfCommRelay(), "refreshed answer follows the game");
        check(intel.searches == 2, "the relays were searched again after the refresh time");
    }

    private static void changingLocationRefreshesTheAnswer() {
        IntelManager intel = fresh();
        intel.isPlayerInRangeOfCommRelay();
        intel.relayInRange = true;
        playerLocation = stub(LocationAPI.class, "other system", methodName -> null);
        check(intel.isPlayerInRangeOfCommRelay(), "answer refreshed in the new location");
        check(intel.searches == 2, "the relays were searched again after the player moved location");
    }

    private static void aNewIntelManagerSearchesAgain() {
        IntelManager first = fresh();
        first.relayInRange = true;
        first.isPlayerInRangeOfCommRelay();
        IntelManager loaded = new IntelManager();
        check(!loaded.isPlayerInRangeOfCommRelay(), "a loaded save's intel manager isn't answered from the old one");
        check(loaded.searches == 1, "the new intel manager searched");
    }

    private static void noPlayerFleetMeansNoRelay() {
        IntelManager intel = fresh();
        intel.relayInRange = true;
        CampaignFleetAPI savedFleet = playerFleet;
        playerFleet = null;
        check(!intel.isPlayerInRangeOfCommRelay(), "no player fleet is out of range, as in vanilla");
        check(intel.searches == 0, "nothing was searched without a player fleet");
        playerFleet = savedFleet;
        check(intel.isPlayerInRangeOfCommRelay(), "the fleet's return is answered fresh");
    }

    private static IntelManager fresh() {
        nowNanos += CommRelayHook.REFRESH_NANOS * 10;
        playerLocation = stub(LocationAPI.class, "hyperspace", methodName -> null);
        return new IntelManager();
    }

    private static <T> T stub(Class<T> type, String name, Handler handler) {
        return type.cast(Proxy.newProxyInstance(CommRelayHookTest.class.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "toString":
                            return name;
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        default:
                            return handler.handle(method.getName());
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
