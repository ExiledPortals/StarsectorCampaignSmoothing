package campaignsmoothing;

import static campaignsmoothing.Checks.check;

import java.util.List;

public final class PrepatcherDetectorTest {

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
        Checks.finish("Prepatcher detection");
    }
}
