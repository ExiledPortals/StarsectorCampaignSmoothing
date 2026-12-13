package fixturemod;

public final class BusyWork {

    private BusyWork() {
    }

    public static long spinFor(long nanos) {
        long until = System.nanoTime() + nanos;
        long mixed = 17;
        while (System.nanoTime() < until) {
            for (int round = 0; round < 10_000; round++) {
                mixed = mixed * 31 + (mixed >>> 7) + round;
            }
        }
        return mixed;
    }
}
