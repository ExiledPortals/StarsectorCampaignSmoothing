package campaignsmoothing;

import com.sun.tools.attach.AgentInitializationException;
import com.sun.tools.attach.AgentLoadException;
import com.sun.tools.attach.AttachNotSupportedException;
import com.sun.tools.attach.VirtualMachine;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.apache.log4j.Logger;

final class AttachModuleLoader {

    private static final Logger LOG = Logger.getLogger(AttachModuleLoader.class);
    private static final String ATTACH_HELPER_CLASS = "campaignsmoothing.agent.AttachHelper";
    private static final long ATTACH_HELPER_TIMEOUT_SECONDS = 30;
    private static final long OUTPUT_READER_WAIT_MILLIS = 1000;

    private AttachModuleLoader() {
    }

    static String load(String agentJar, String agentFolder) {
        String gamePid = Long.toString(ProcessHandle.current().pid());
        VirtualMachine gameProcess;
        try {
            gameProcess = VirtualMachine.attach(gamePid);
        } catch (AttachNotSupportedException | IOException | RuntimeException selfAttachFailure) {
            LOG.info("Campaign Smoothing can't attach to its own game process (" + selfAttachFailure.getMessage()
                    + "), so it attaches through a helper process");
            return attachThroughHelper(gamePid, agentJar, agentFolder);
        }
        try {
            gameProcess.loadAgent(agentJar, agentFolder);
        } catch (AgentLoadException | AgentInitializationException | IOException | RuntimeException loadFailure) {
            return "agent failed to load: " + loadFailure;
        } finally {
            detachQuietly(gameProcess);
        }
        return null;
    }

    private static String attachThroughHelper(String gamePid, String agentJar, String agentFolder) {
        String separator = System.getProperty("file.separator");
        String javaExecutable = System.getProperty("java.home") + separator + "bin" + separator
                + (System.getProperty("os.name", "").startsWith("Windows") ? "java.exe" : "java");
        Process helper;
        try {
            helper = new ProcessBuilder(javaExecutable, "-cp", agentJar, ATTACH_HELPER_CLASS,
                    gamePid, agentJar, agentFolder)
                    .redirectErrorStream(true)
                    .start();
        } catch (IOException | RuntimeException startFailure) {
            return "attach helper failed to start: " + startFailure;
        }
        List<String> helperLines = Collections.synchronizedList(new ArrayList<>());
        Thread outputReader = new Thread(() -> readOutput(helper, helperLines),
                "Campaign Smoothing attach helper output");
        outputReader.setDaemon(true);
        outputReader.start();
        try {
            if (!helper.waitFor(ATTACH_HELPER_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                helper.destroyForcibly();
                logOutput(outputReader, helperLines);
                return "attach helper timed out after " + ATTACH_HELPER_TIMEOUT_SECONDS + " s";
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            helper.destroyForcibly();
            logOutput(outputReader, helperLines);
            return "interrupted while waiting for the attach helper";
        }
        logOutput(outputReader, helperLines);
        if (helper.exitValue() != 0) {
            return "attach helper failed with exit code " + helper.exitValue();
        }
        return null;
    }

    private static void readOutput(Process helper, List<String> helperLines) {
        try (BufferedReader output = new BufferedReader(
                new InputStreamReader(helper.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = output.readLine()) != null) {
                helperLines.add(line);
            }
        } catch (IOException e) {
            helperLines.add("couldn't read helper output: " + e.getMessage());
        }
    }

    private static void logOutput(Thread outputReader, List<String> helperLines) {
        try {
            outputReader.join(OUTPUT_READER_WAIT_MILLIS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        synchronized (helperLines) {
            for (String helperLine : helperLines) {
                LOG.info("Campaign Smoothing attach helper: " + helperLine);
            }
        }
    }

    private static void detachQuietly(VirtualMachine gameProcess) {
        try {
            gameProcess.detach();
        } catch (IOException e) {
            LOG.debug("Campaign Smoothing couldn't detach from its own game process", e);
        }
    }
}
