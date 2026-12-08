package marketstagger.agent;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import org.apache.log4j.Logger;

public final class PlanetMarketHook {

    private static final Logger LOG = Logger.getLogger(PlanetMarketHook.class);
    private static final long REPORT_INTERVAL_NANOS = 60_000_000_000L;

    private static long updatesSinceReport;
    private static long lastReportNanos;

    private PlanetMarketHook() {
    }

    public static void advance(MarketAPI planetMarket, float amount) {
        planetMarket.advance(amount);
        countUpdate();
    }

    private static void countUpdate() {
        long now = System.nanoTime();
        if (lastReportNanos == 0) {
            lastReportNanos = now;
            LOG.info("Market Stagger: first planet market update went through the runtime patch");
        }
        updatesSinceReport++;
        if (now - lastReportNanos >= REPORT_INTERVAL_NANOS) {
            LOG.info("Market Stagger: " + updatesSinceReport + " planet market updates in the last minute");
            updatesSinceReport = 0;
            lastReportNanos = now;
        }
    }
}
