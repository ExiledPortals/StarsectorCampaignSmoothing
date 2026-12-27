package campaignsmoothing.agent;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import java.util.ArrayList;
import java.util.List;

public final class MarketListHook {

    public static final String COPY_PROPERTY = "campaignsmoothing.marketLists.copy";

    private MarketListHook() {
    }

    public static List<MarketAPI> copyOf(List<MarketAPI> marketsInLocation) {
        return FeatureSwitches.marketListsCopied ? new ArrayList<>(marketsInLocation) : marketsInLocation;
    }
}
