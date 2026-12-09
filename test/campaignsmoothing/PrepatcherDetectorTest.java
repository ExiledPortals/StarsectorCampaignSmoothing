package campaignsmoothing;

import java.util.List;

public final class PrepatcherDetectorTest {

    private static int failures;

    public static void main(String[] args) {
        boolean prepatcherClassOnClassPath = Boolean.parseBoolean(args[0]);
        check(PrepatcherDetector.isPrepatcherRunning() == prepatcherClassOnClassPath,
                "detects the Prepatcher agent class on the system class path: expected " + prepatcherClassOnClassPath);
        check(PrepatcherDetector.hasPrepatcherAgentArgument(List.of(
                        "-Xmx8g", "-javaagent:../mods/StarsectorPrepatcher/agent/StarsectorPrepatcherAgent.jar")),
                "finds the Prepatcher agent argument");
        check(PrepatcherDetector.hasPrepatcherAgentArgument(List.of(
                        "-javaagent:C:\\Games\\Starsector\\mods\\StarsectorPrepatcher\\agent\\StarsectorPrepatcherAgent.jar=debug")),
                "finds the agent argument with a Windows path and options");
        check(!PrepatcherDetector.hasPrepatcherAgentArgument(List.of("-javaagent:fr.jar", "-Xmx8g")),
                "ignores other agents");
        if (failures > 0) {
            System.out.println(failures + " Prepatcher detection checks failed");
            System.exit(1);
        }
        System.out.println("All Prepatcher detection checks passed");
    }

    private static void check(boolean passed, String description) {
        if (!passed) {
            failures++;
            System.out.println("FAILED: " + description);
        }
    }
}
