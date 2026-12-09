package campaignsmoothing;

import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Locale;

final class PrepatcherDetector {

    private static final String PREPATCHER_AGENT_CLASS = "com.starsector.prepatcher.agent.PrepatcherAgent";
    private static final String PREPATCHER_AGENT_JAR_NAME = "starsectorprepatcheragent";

    private PrepatcherDetector() {
    }

    static boolean isPrepatcherRunning() {
        return isAgentClassOnSystemClassPath()
                || hasPrepatcherAgentArgument(ManagementFactory.getRuntimeMXBean().getInputArguments());
    }

    static boolean hasPrepatcherAgentArgument(List<String> jvmArguments) {
        for (String argument : jvmArguments) {
            String lowerCaseArgument = argument.toLowerCase(Locale.ROOT);
            if (lowerCaseArgument.startsWith("-javaagent:") && lowerCaseArgument.contains(PREPATCHER_AGENT_JAR_NAME)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isAgentClassOnSystemClassPath() {
        try {
            Class.forName(PREPATCHER_AGENT_CLASS, false, ClassLoader.getSystemClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }
}
