package campaignsmoothing.agent;

import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.LongSupplier;

public final class CommRelayHook {

    public static final String CACHE_PROPERTY = "campaignsmoothing.commRelay.cache";

    static final long RESCAN_NANOS = 250_000_000L;

    static LongSupplier nanoClock = System::nanoTime;

    private static final Map<LocationAPI, ScannedRelays> scannedRelaysByLocation = new WeakHashMap<>();

    private CommRelayHook() {
    }

    public static List<SectorEntityToken> relaysIn(LocationAPI location, String tag) {
        if (!FeatureSwitches.commRelay) {
            return location.getEntitiesWithTag(tag);
        }
        long nowNanos = nanoClock.getAsLong();
        ScannedRelays scannedRelays = scannedRelaysByLocation.get(location);
        List<SectorEntityToken> relays = scannedRelays == null ? null : scannedRelays.stillTagged(tag, nowNanos);
        if (relays == null) {
            relays = location.getEntitiesWithTag(tag);
            scannedRelaysByLocation.put(location, new ScannedRelays(tag, relays, nowNanos));
        }
        return relays;
    }

    private static final class ScannedRelays {
        private final String tag;
        private final List<WeakReference<SectorEntityToken>> relays = new ArrayList<>();
        private final long scannedAtNanos;

        ScannedRelays(String tag, List<SectorEntityToken> relays, long scannedAtNanos) {
            this.tag = tag;
            this.scannedAtNanos = scannedAtNanos;
            for (SectorEntityToken relay : relays) {
                this.relays.add(new WeakReference<>(relay));
            }
        }

        List<SectorEntityToken> stillTagged(String wantedTag, long nowNanos) {
            if (!tag.equals(wantedTag) || nowNanos - scannedAtNanos >= RESCAN_NANOS) {
                return null;
            }
            List<SectorEntityToken> taggedRelays = new ArrayList<>(relays.size());
            for (WeakReference<SectorEntityToken> relayReference : relays) {
                SectorEntityToken relay = relayReference.get();
                if (relay == null || !relay.hasTag(tag)) {
                    return null;
                }
                taggedRelays.add(relay);
            }
            return taggedRelays;
        }
    }
}
