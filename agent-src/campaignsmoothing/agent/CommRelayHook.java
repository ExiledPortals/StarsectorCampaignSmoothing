package campaignsmoothing.agent;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.comm.IntelManagerAPI;
import java.lang.ref.WeakReference;
import java.util.function.LongSupplier;

public final class CommRelayHook {

    public static final String CACHE_PROPERTY = "campaignsmoothing.commRelay.cache";

    static final long REFRESH_NANOS = 250_000_000L;

    static LongSupplier nanoClock = System::nanoTime;

    private static WeakReference<IntelManagerAPI> answeredFor = new WeakReference<>(null);
    private static WeakReference<LocationAPI> answeredInLocation = new WeakReference<>(null);
    private static WeakReference<SectorEntityToken> nearestRelay = new WeakReference<>(null);
    private static boolean foundRelay;
    private static long answeredAtNanos;
    private static boolean skippedSearch;

    private CommRelayHook() {
    }

    public static CampaignFleetAPI playerFleetToCheck(IntelManagerAPI intelManager) {
        CampaignFleetAPI playerFleet = playerFleet();
        skippedSearch = FeatureSwitches.commRelay && playerFleet != null && answerIsFresh(intelManager, playerFleet.getContainingLocation());
        return skippedSearch ? null : playerFleet;
    }

    public static SectorEntityToken nearestRelay(SectorEntityToken searchedRelay, IntelManagerAPI intelManager) {
        if (skippedSearch) {
            skippedSearch = false;
            return nearestRelay.get();
        }
        CampaignFleetAPI playerFleet = playerFleet();
        answeredFor = new WeakReference<>(intelManager);
        answeredInLocation = new WeakReference<>(playerFleet == null ? null : playerFleet.getContainingLocation());
        nearestRelay = new WeakReference<>(searchedRelay);
        foundRelay = searchedRelay != null;
        answeredAtNanos = nanoClock.getAsLong();
        return searchedRelay;
    }

    private static boolean answerIsFresh(IntelManagerAPI intelManager, LocationAPI playerLocation) {
        return playerLocation != null && intelManager == answeredFor.get()
                && playerLocation == answeredInLocation.get()
                && nanoClock.getAsLong() - answeredAtNanos < REFRESH_NANOS
                && (!foundRelay || nearestRelay.get() != null);
    }

    private static CampaignFleetAPI playerFleet() {
        SectorAPI sector = Global.getSector();
        return sector == null ? null : sector.getPlayerFleet();
    }
}
