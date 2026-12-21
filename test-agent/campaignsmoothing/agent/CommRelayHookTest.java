package campaignsmoothing.agent;

import static campaignsmoothing.agent.Checks.check;

import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class CommRelayHookTest {

    private static final String RELAY_TAG = "comm_relay";

    private static long nowNanos;

    private static final class Relay {
        final Set<String> tags = new HashSet<>(Set.of(RELAY_TAG));
        final SectorEntityToken token = stub(SectorEntityToken.class, "comm relay",
                (methodName, args) -> methodName.equals("hasTag") ? tags.contains((String) args[0]) : null);
    }

    private static final class Location {
        final List<Relay> relays = new ArrayList<>();
        int scans;
        final LocationAPI api = stub(LocationAPI.class, "location", (methodName, args) -> {
            if (!methodName.equals("getEntitiesWithTag")) {
                return null;
            }
            scans++;
            List<SectorEntityToken> tagged = new ArrayList<>();
            for (Relay relay : relays) {
                if (relay.tags.contains((String) args[0])) {
                    tagged.add(relay.token);
                }
            }
            return tagged;
        });

        Relay addRelay() {
            Relay relay = new Relay();
            relays.add(relay);
            return relay;
        }

        List<SectorEntityToken> lookUpRelays() {
            return CommRelayHook.relaysIn(api, RELAY_TAG);
        }
    }

    private interface Handler {
        Object handle(String methodName, Object[] args);
    }

    public static void main(String[] args) {
        CommRelayHook.nanoClock = () -> nowNanos;

        repeatedLookupsReuseTheScan();
        aLocationWithoutRelaysIsScannedOnce();
        aRelayThatLosesItsTagIsDroppedAtOnce();
        aNewRelayIsFoundAfterAQuarterSecond();
        eachLocationKeepsItsOwnScan();
        anotherTagIsNotAnsweredFromTheRelayScan();

        Checks.finish("comm relay hook");
    }

    private static void repeatedLookupsReuseTheScan() {
        Location location = new Location();
        Relay relay = location.addRelay();
        List<SectorEntityToken> first = location.lookUpRelays();
        nowNanos += CommRelayHook.RESCAN_NANOS / 4;
        List<SectorEntityToken> second = location.lookUpRelays();
        check(first.equals(List.of(relay.token)) && second.equals(List.of(relay.token)),
                "both lookups find the relay");
        check(location.scans == 1, "the location was scanned once, got " + location.scans);
    }

    private static void aLocationWithoutRelaysIsScannedOnce() {
        Location location = new Location();
        location.lookUpRelays();
        nowNanos += CommRelayHook.RESCAN_NANOS / 4;
        check(location.lookUpRelays().isEmpty(), "a location without relays has none");
        check(location.scans == 1, "the empty location was scanned once, got " + location.scans);
    }

    private static void aRelayThatLosesItsTagIsDroppedAtOnce() {
        Location location = new Location();
        Relay relay = location.addRelay();
        location.lookUpRelays();
        relay.tags.clear();
        check(location.lookUpRelays().isEmpty(), "the untagged relay is gone on the next lookup");
        check(location.scans == 2, "losing the tag made the location scan again");
    }

    private static void aNewRelayIsFoundAfterAQuarterSecond() {
        Location location = new Location();
        location.lookUpRelays();
        Relay built = location.addRelay();
        nowNanos += CommRelayHook.RESCAN_NANOS / 2;
        check(location.lookUpRelays().isEmpty(), "a relay built since the scan waits for the next one");
        nowNanos += CommRelayHook.RESCAN_NANOS / 2;
        check(location.lookUpRelays().equals(List.of(built.token)), "the next scan finds the new relay");
        check(location.scans == 2, "the location was scanned again after a quarter second");
    }

    private static void eachLocationKeepsItsOwnScan() {
        Location system = new Location();
        Location hyperspace = new Location();
        Relay systemRelay = system.addRelay();
        system.lookUpRelays();
        hyperspace.lookUpRelays();
        check(system.lookUpRelays().equals(List.of(systemRelay.token)) && hyperspace.lookUpRelays().isEmpty(),
                "each location answers with its own relays");
        check(system.scans == 1 && hyperspace.scans == 1, "each location was scanned once");
    }

    private static void anotherTagIsNotAnsweredFromTheRelayScan() {
        Location location = new Location();
        Relay relay = location.addRelay();
        relay.tags.add("other_tag");
        location.lookUpRelays();
        check(CommRelayHook.relaysIn(location.api, "other_tag").equals(List.of(relay.token)),
                "a lookup of another tag is answered");
        check(location.scans == 2, "a lookup of another tag scans for that tag");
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
                            return handler.handle(method.getName(), args);
                    }
                }));
    }
}
