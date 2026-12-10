package campaignsmoothing.agent;

final class Checks {

    private static int failures;

    private Checks() {
    }

    static void check(boolean passed, String description) {
        if (!passed) {
            failures++;
            System.out.println("FAILED: " + description);
        }
    }

    static void finish(String suite) {
        if (failures > 0) {
            System.out.println(failures + " " + suite + " checks failed");
            System.exit(1);
        }
        System.out.println("All " + suite + " checks passed");
    }
}
