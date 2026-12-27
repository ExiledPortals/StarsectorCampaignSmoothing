package campaignsmoothing;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import java.util.HashMap;
import java.util.Map;

final class HeldMarketTimeDelivery implements EveryFrameScript {

    private final Map<String, Float> heldTimeByMarketId;

    HeldMarketTimeDelivery(Map<String, Float> heldTimeByMarketId) {
        this.heldTimeByMarketId = new HashMap<>(heldTimeByMarketId);
    }

    @Override
    public boolean isDone() {
        return heldTimeByMarketId.isEmpty();
    }

    @Override
    public boolean runWhilePaused() {
        return false;
    }

    @Override
    public void advance(float amount) {
        if (Global.getSector().isPaused()) {
            return;
        }
        for (MarketAPI market : Global.getSector().getEconomy().getMarketsCopy()) {
            Float heldAmount = heldTimeByMarketId.get(market.getId());
            if (heldAmount != null) {
                market.advance(heldAmount);
            }
        }
        heldTimeByMarketId.clear();
    }

    Map<String, Float> heldTimeByMarketId() {
        return heldTimeByMarketId;
    }
}
