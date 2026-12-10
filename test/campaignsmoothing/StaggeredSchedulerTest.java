package campaignsmoothing;

import static campaignsmoothing.Checks.check;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

public final class StaggeredSchedulerTest {

    private static final class Market {
        final String name;

        Market(String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    private static final class Recorder implements StaggeredScheduler.Advancer<Market> {
        final Map<Market, Float> advancedAmount = new HashMap<>();
        final Map<Market, Integer> advanceCalls = new HashMap<>();
        final List<Market> calledThisTick = new ArrayList<>();

        @Override
        public void advance(Market market, float amount) {
            advancedAmount.merge(market, amount, Float::sum);
            advanceCalls.merge(market, 1, Integer::sum);
            calledThisTick.add(market);
        }
    }

    public static void main(String[] args) {
        everyMarketGetsAllElapsedTime();
        eachMarketAdvancesOncePerCycle();
        marketsSpreadEvenlyOverTicks();
        oneTickPerCycleMatchesVanilla();
        removedMarketsAreForgottenAndNewOnesPickedUp();
        marketsInPlayerLocationAdvanceEveryTick();
        enteringPlayerLocationHandsOverHeldTime();
        leavingPlayerLocationResumesStagger();
        handingOverHeldTimeGivesEveryMarketItsTimeOnce();
        Checks.finish("scheduler");
    }

    private static List<Market> markets(int count) {
        List<Market> markets = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            markets.add(new Market("m" + i));
        }
        return markets;
    }

    private static void everyMarketGetsAllElapsedTime() {
        List<Market> markets = markets(37);
        Recorder recorder = new Recorder();
        StaggeredScheduler<Market> scheduler = new StaggeredScheduler<>(8, recorder);
        Random random = new Random(1);
        double totalElapsed = 0;
        for (int tick = 0; tick < 803; tick++) {
            float amount = 0.005f + random.nextFloat() * 0.03f;
            totalElapsed += amount;
            scheduler.advance(markets, amount);
        }
        for (Market market : markets) {
            double received = recorder.advancedAmount.getOrDefault(market, 0f) + scheduler.pendingAmountFor(market);
            check(Math.abs(received - totalElapsed) < 1e-3,
                    "elapsed time conserved for " + market + ": " + received + " vs " + totalElapsed);
        }
    }

    private static void eachMarketAdvancesOncePerCycle() {
        List<Market> markets = markets(20);
        Recorder recorder = new Recorder();
        StaggeredScheduler<Market> scheduler = new StaggeredScheduler<>(8, recorder);
        for (int tick = 0; tick < 8 * 10; tick++) {
            scheduler.advance(markets, 0.016f);
        }
        for (Market market : markets) {
            check(recorder.advanceCalls.get(market) == 10, market + " advanced 10 times in 10 cycles, was "
                    + recorder.advanceCalls.get(market));
            float advancedPlusPending = recorder.advancedAmount.get(market) + scheduler.pendingAmountFor(market);
            check(Math.abs(advancedPlusPending - 0.016f * 80) < 1e-4,
                    market + " got or still holds the whole 10 cycles of time");
            check(scheduler.pendingAmountFor(market) < 0.016f * 8,
                    market + " never holds more than one cycle of time");
        }
    }

    private static void marketsSpreadEvenlyOverTicks() {
        List<Market> markets = markets(16);
        Recorder recorder = new Recorder();
        StaggeredScheduler<Market> scheduler = new StaggeredScheduler<>(8, recorder);
        for (int tick = 0; tick < 8; tick++) {
            recorder.calledThisTick.clear();
            scheduler.advance(markets, 0.016f);
            check(recorder.calledThisTick.size() == 2,
                    "tick " + tick + " advances 2 of 16 markets, was " + recorder.calledThisTick.size());
        }
    }

    private static void oneTickPerCycleMatchesVanilla() {
        List<Market> markets = markets(5);
        Recorder recorder = new Recorder();
        StaggeredScheduler<Market> scheduler = new StaggeredScheduler<>(1, recorder);
        for (int tick = 0; tick < 3; tick++) {
            recorder.calledThisTick.clear();
            scheduler.advance(markets, 0.02f);
            check(recorder.calledThisTick.equals(markets), "one tick per cycle advances every market in order");
        }
        check(Math.abs(recorder.advancedAmount.get(markets.get(0)) - 0.06f) < 1e-6, "full amount each tick");
    }

    private static void removedMarketsAreForgottenAndNewOnesPickedUp() {
        List<Market> markets = markets(10);
        Recorder recorder = new Recorder();
        StaggeredScheduler<Market> scheduler = new StaggeredScheduler<>(8, recorder);
        for (int tick = 0; tick < 8; tick++) {
            scheduler.advance(markets, 0.016f);
        }
        check(scheduler.trackedItemCount() == 10, "tracks 10 markets");
        Market removed = markets.remove(3);
        Market added = new Market("new");
        markets.add(added);
        for (int tick = 0; tick < 8; tick++) {
            scheduler.advance(markets, 0.016f);
        }
        check(scheduler.trackedItemCount() == 10, "removed market dropped after a cycle, was "
                + scheduler.trackedItemCount());
        check(scheduler.pendingAmountFor(removed) == 0f, "removed market no longer tracked");
        check(recorder.advanceCalls.getOrDefault(added, 0) == 1, "new market advanced within its first cycle");
    }

    private static void marketsInPlayerLocationAdvanceEveryTick() {
        List<Market> markets = markets(16);
        Set<Market> playerLocationMarkets = Set.of(markets.get(2), markets.get(9));
        Recorder recorder = new Recorder();
        StaggeredScheduler<Market> scheduler = new StaggeredScheduler<>(8, recorder);
        for (int tick = 0; tick < 8; tick++) {
            recorder.calledThisTick.clear();
            scheduler.advance(markets, 0.016f, playerLocationMarkets::contains);
            check(recorder.calledThisTick.containsAll(playerLocationMarkets),
                    "player location markets advance on tick " + tick);
        }
        for (Market market : playerLocationMarkets) {
            check(recorder.advanceCalls.get(market) == 8, market + " advanced every tick, was "
                    + recorder.advanceCalls.get(market));
            check(scheduler.pendingAmountFor(market) == 0f, market + " holds no time");
        }
        check(recorder.advanceCalls.get(markets.get(0)) == 1, "other markets stay staggered");
    }

    private static void enteringPlayerLocationHandsOverHeldTime() {
        List<Market> markets = markets(8);
        Market arriving = markets.get(7);
        Recorder recorder = new Recorder();
        StaggeredScheduler<Market> scheduler = new StaggeredScheduler<>(8, recorder);
        for (int tick = 0; tick < 5; tick++) {
            scheduler.advance(markets, 0.01f);
        }
        check(recorder.advanceCalls.getOrDefault(arriving, 0) == 0, "arriving market not yet due");
        recorder.calledThisTick.clear();
        scheduler.advance(markets, 0.01f, market -> market == arriving);
        check(recorder.calledThisTick.contains(arriving), "arriving market advances at once");
        check(Math.abs(recorder.advancedAmount.get(arriving) - 0.06f) < 1e-6,
                "arriving market gets the held time plus this tick, was " + recorder.advancedAmount.get(arriving));
        check(scheduler.pendingAmountFor(arriving) == 0f, "arriving market holds no time");
    }

    private static void handingOverHeldTimeGivesEveryMarketItsTimeOnce() {
        List<Market> markets = markets(8);
        Recorder recorder = new Recorder();
        StaggeredScheduler<Market> scheduler = new StaggeredScheduler<>(8, recorder);
        for (int tick = 0; tick < 13; tick++) {
            scheduler.advance(markets, 0.01f);
        }
        check(scheduler.isHoldingTime(), "the scheduler knows it holds time");
        recorder.calledThisTick.clear();
        scheduler.handOverHeldTime(markets);
        check(!scheduler.isHoldingTime(), "and holds none after the hand-over");
        for (Market market : markets) {
            check(Math.abs(recorder.advancedAmount.get(market) - 0.13f) < 1e-5,
                    market + " has all 13 ticks after the hand-over, was " + recorder.advancedAmount.get(market));
            check(scheduler.pendingAmountFor(market) == 0f, market + " holds no time after the hand-over");
        }
        check(recorder.calledThisTick.size() == 7, "only markets holding time advance, was "
                + recorder.calledThisTick.size());
        for (int tick = 0; tick < 19; tick++) {
            scheduler.advance(markets, 0.01f);
        }
        check(scheduler.isHoldingTime(), "ticks after the hand-over hold time again");
        for (Market market : markets) {
            float received = recorder.advancedAmount.get(market) + scheduler.pendingAmountFor(market);
            check(Math.abs(received - 0.32f) < 1e-5, market + " keeps receiving each tick once, was " + received);
        }
    }

    private static void leavingPlayerLocationResumesStagger() {
        List<Market> markets = markets(8);
        Market leaving = markets.get(3);
        Recorder recorder = new Recorder();
        StaggeredScheduler<Market> scheduler = new StaggeredScheduler<>(8, recorder);
        for (int tick = 0; tick < 13; tick++) {
            scheduler.advance(markets, 0.01f, market -> market == leaving);
        }
        int callsWhileInLocation = recorder.advanceCalls.get(leaving);
        for (int tick = 0; tick < 16; tick++) {
            scheduler.advance(markets, 0.01f);
        }
        check(recorder.advanceCalls.get(leaving) - callsWhileInLocation == 2,
                "leaving market advances once per cycle again");
        float received = recorder.advancedAmount.get(leaving) + scheduler.pendingAmountFor(leaving);
        check(Math.abs(received - 0.29f) < 1e-5, "leaving market keeps all elapsed time, was " + received);
    }
}
