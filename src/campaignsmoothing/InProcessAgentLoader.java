package campaignsmoothing;

import java.lang.management.ManagementFactory;
import javax.management.JMException;
import javax.management.ObjectName;

final class InProcessAgentLoader {

    private static final String DIAGNOSTIC_COMMAND_BEAN = "com.sun.management:type=DiagnosticCommand";
    private static final String AGENT_LOAD_OPERATION = "jvmtiAgentLoad";
    private static final String SUCCESS_RESULT = "return code: 0";
    private static final String QUOTE = "\"";

    private InProcessAgentLoader() {
    }

    static String load(String agentJar, String agentFolder) {
        if (agentJar.contains(QUOTE) || agentFolder.contains(QUOTE)) {
            return "agent not loaded: the mod folder's path contains a quote mark";
        }
        Object[] commandArguments = {new String[]{quoted(agentJar), quoted(agentFolder)}};
        String[] argumentTypes = {String[].class.getName()};
        Object result;
        try {
            result = ManagementFactory.getPlatformMBeanServer().invoke(new ObjectName(DIAGNOSTIC_COMMAND_BEAN),
                    AGENT_LOAD_OPERATION, commandArguments, argumentTypes);
        } catch (JMException | RuntimeException loadFailure) {
            return "agent failed to load in-process: " + loadFailure;
        }
        String output = String.valueOf(result).trim();
        return output.startsWith(SUCCESS_RESULT) ? null : "agent failed to load in-process: " + output;
    }

    private static String quoted(String path) {
        return QUOTE + path + QUOTE;
    }
}
