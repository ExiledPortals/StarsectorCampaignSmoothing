package campaignsmoothing;

import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

final class PrepatcherDetector {

    private static final String PREPATCHER_AGENT_CLASS = "com.starsector.prepatcher.agent.PrepatcherAgent";
    private static final String PREPATCHER_AGENT_JAR_NAME = "starsectorprepatcheragent";
    private static final String STATUS_PROPERTY = "starsector.prepatcher.status";
    private static final String TRANSFORMER_INSTALLED_STATUS = "transformer-installed";
    private static final String PATCH_STATUS_PREFIX = "starsector.prepatcher.patchStatus.";
    private static final String MARKET_SCHEDULER_PATCH_SUFFIX = ".marketScheduler";
    private static final String APPLIED_STATUS = "APPLIED";

    private PrepatcherDetector() {
    }

    static boolean isPrepatcherRunning() {
        return isAgentClassOnSystemClassPath()
                || hasPrepatcherAgentArgument(ManagementFactory.getRuntimeMXBean().getInputArguments());
    }

    static boolean isPrepatcherSchedulingMarkets() {
        return isPrepatcherRunning() && schedulesMarkets(System.getProperties());
    }

    static boolean schedulesMarkets(Properties prepatcherProperties) {
        boolean reportsPatchStatus = false;
        for (String propertyName : prepatcherProperties.stringPropertyNames()) {
            if (propertyName.startsWith(PATCH_STATUS_PREFIX)) {
                reportsPatchStatus = true;
                if (propertyName.endsWith(MARKET_SCHEDULER_PATCH_SUFFIX)
                        && APPLIED_STATUS.equals(prepatcherProperties.getProperty(propertyName))) {
                    return true;
                }
            }
        }
        String prepatcherStatus = prepatcherProperties.getProperty(STATUS_PROPERTY);
        return !reportsPatchStatus && (prepatcherStatus == null || TRANSFORMER_INSTALLED_STATUS.equals(prepatcherStatus));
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
