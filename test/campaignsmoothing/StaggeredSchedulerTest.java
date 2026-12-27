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
        final Map<Market, Integer> skipCalls = new HashMap<>();

        @Override
        public void advance(Market market, float amount) {
            advancedAmount.merge(market, amount, Float::sum);
            advanceCalls.merge(market, 1, Integer::sum);
            calledThisTick.add(market);
        }

        @Override
        public void skip(Market market) {
            skipCalls.merge(market, 1, Integer::sum);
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
        everyTickWithoutAnAdvanceIsASkip();
        heldTimeSurvivesASaveAndLoadOnce();
        aStepCutShortByAPauseIsHeldForTheNextTurn();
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

    private static void everyTickWithoutAnAdvanceIsASkip() {
        List<Market> markets = markets(8);
        Market inPlayerLocation = markets.get(5);
        Recorder recorder = new Recorder();
        StaggeredScheduler<Market> scheduler = new StaggeredScheduler<>(8, recorder);
        for (int tick = 0; tick < 24; tick++) {
            scheduler.advance(markets, 0.01f, market -> market == inPlayerLocation);
        }
        for (Market market : markets) {
            int advances = recorder.advanceCalls.getOrDefault(market, 0);
            int skips = recorder.skipCalls.getOrDefault(market, 0);
            check(advances + skips == 24, market + " is advanced or skipped on every tick, was " + advances + " and "
                    + skips);
        }
        check(recorder.skipCalls.getOrDefault(markets.get(0), 0) == 21, "a staggered market is skipped 7 ticks in 8");
        check(!recorder.skipCalls.containsKey(inPlayerLocation), "a market in the player's location is never skipped");
    }

    private static void heldTimeSurvivesASaveAndLoadOnce() {
        List<Market> marketsBeforeSave = markets(8);
        Recorder recorderBeforeSave = new Recorder();
        StaggeredScheduler<Market> schedulerBeforeSave = new StaggeredScheduler<>(8, recorderBeforeSave);
        for (int tick = 0; tick < 13; tick++) {
            schedulerBeforeSave.advance(marketsBeforeSave, 0.01f);
        }
        Map<String, Float> savedHeldTime = new HashMap<>();
        schedulerBeforeSave.forEachHeld((market, heldAmount) -> savedHeldTime.put(market.name, heldAmount));
        check(savedHeldTime.size() == 7, "7 of 8 markets hold time at the save, was " + savedHeldTime.size());

        List<Market> marketsAfterLoad = markets(8);
        Recorder recorderAfterLoad = new Recorder();
        StaggeredScheduler<Market> schedulerAfterLoad = new StaggeredScheduler<>(8, recorderAfterLoad);
        for (Market market : marketsAfterLoad) {
            Float heldAmount = savedHeldTime.get(market.name);
            if (heldAmount != null) {
                schedulerAfterLoad.hold(market, heldAmount);
            }
        }
        for (int tick = 0; tick < 19; tick++) {
            schedulerAfterLoad.advance(marketsAfterLoad, 0.01f);
        }
        for (int index = 0; index < 8; index++) {
            Market beforeSave = marketsBeforeSave.get(index);
            Market afterLoad = marketsAfterLoad.get(index);
            float received = recorderBeforeSave.advancedAmount.getOrDefault(beforeSave, 0f)
                    + recorderAfterLoad.advancedAmount.getOrDefault(afterLoad, 0f)
                    + schedulerAfterLoad.pendingAmountFor(afterLoad);
            check(Math.abs(received - 0.32f) < 1e-5, afterLoad + " gets every tick once across the load, was "
                    + received);
        }
    }

    private static void aStepCutShortByAPauseIsHeldForTheNextTurn() {
        List<Market> markets = markets(8);
        Market inPlayerLocation = markets.get(2);
        Recorder recorder = new Recorder();
        StaggeredScheduler<Market> scheduler = new StaggeredScheduler<>(8, recorder);
        for (int tick = 0; tick < 5; tick++) {
            scheduler.advance(markets, 0.01f, market -> market == inPlayerLocation);
        }
        Map<Market, Integer> advancesBeforePause = new HashMap<>(recorder.advanceCalls);
        Map<Market, Integer> skipsBeforePause = new HashMap<>(recorder.skipCalls);
        scheduler.holdAll(markets, 0.01f);
        check(recorder.advanceCalls.equals(advancesBeforePause), "no market advances on the step the pause cut short");
        for (Market market : markets) {
            int newSkips = recorder.skipCalls.getOrDefault(market, 0) - skipsBeforePause.getOrDefault(market, 0);
            check(newSkips == 1, market + " has its people marked as advanced on the step the pause cut short, was "
                    + newSkips);
        }
        for (int tick = 0; tick < 10; tick++) {
            scheduler.advance(markets, 0.01f, market -> market == inPlayerLocation);
        }
        for (Market market : markets) {
            float received = recorder.advancedAmount.getOrDefault(market, 0f) + scheduler.pendingAmountFor(market);
            check(Math.abs(received - 0.16f) < 1e-5, market + " keeps the time of the step the pause cut short, was "
                    + received);
        }
        check(Math.abs(scheduler.pendingAmountFor(inPlayerLocation)) < 1e-6,
                "a market in the player's location gets it on the next unpaused tick");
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
