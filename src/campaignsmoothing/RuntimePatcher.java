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
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.apache.log4j.Logger;

public final class RuntimePatcher {

    public static final String AGENT_LOADED_PROPERTY = "campaignsmoothing.agent.loaded";
    public static final String PLANET_MARKET_PATCH_PROPERTY = "campaignsmoothing.agent.planetMarkets";
    public static final String FAST_FORWARD_PATCH_PROPERTY = "campaignsmoothing.agent.fastForward";
    public static final String FAST_FORWARD_MAX_STEP_PROPERTY = "campaignsmoothing.fastForward.maxStepSeconds";
    public static final String FAST_FORWARD_MAX_SPEED_LOSS_PROPERTY = "campaignsmoothing.fastForward.maxSpeedLoss";
    public static final String DISTANT_ENTITY_PATCH_PROPERTY = "campaignsmoothing.agent.distantEntities";
    public static final String DISTANT_ENTITY_STEPS_PROPERTY = "campaignsmoothing.distantEntities.stepsPerUpdate";
    public static final String DISTANT_ENTITY_RANGE_PROPERTY = "campaignsmoothing.distantEntities.nearRange";
    public static final String DISTANT_ENTITY_FLEETS_PROPERTY = "campaignsmoothing.distantEntities.includeFleets";
    public static final String DISTANT_FLEET_PATCH_PROPERTY = "campaignsmoothing.agent.distantFleets";
    public static final String HULL_MOD_UPDATE_PATCH_PROPERTY = "campaignsmoothing.agent.hullModUpdates";
    public static final String HULL_MOD_UPDATE_SKIP_EMPTY_PROPERTY = "campaignsmoothing.hullModUpdates.skipEmpty";
    public static final String COMM_RELAY_PATCH_PROPERTY = "campaignsmoothing.agent.commRelay";
    public static final String COMM_RELAY_CACHE_PROPERTY = "campaignsmoothing.commRelay.cache";
    public static final String HOVER_CHECK_PATCH_PROPERTY = "campaignsmoothing.agent.hoverCheck";
    public static final String HOVER_CHECK_NEAR_CURSOR_PROPERTY = "campaignsmoothing.hoverCheck.nearCursorOnly";

    private static final Logger LOG = Logger.getLogger(RuntimePatcher.class);
    private static final String AGENT_FOLDER_NAME = "agent";
    private static final String AGENT_JAR_NAME = "CampaignSmoothingAgent.jar";
    private static final String ATTACH_HELPER_CLASS = "campaignsmoothing.agent.AttachHelper";
    private static final long ATTACH_HELPER_TIMEOUT_SECONDS = 30;

    private RuntimePatcher() {
    }

    public static String attach(String modFolder) {
        if (System.getProperty(AGENT_LOADED_PROPERTY) != null) {
            return status();
        }
        String separator = System.getProperty("file.separator");
        String agentFolder = modFolder + separator + AGENT_FOLDER_NAME;
        String agentJar = agentFolder + separator + AGENT_JAR_NAME;
        String gamePid = Long.toString(ProcessHandle.current().pid());

        VirtualMachine gameProcess;
        try {
            gameProcess = VirtualMachine.attach(gamePid);
        } catch (AttachNotSupportedException | IOException | RuntimeException selfAttachFailure) {
            LOG.info("Campaign Smoothing can't attach to its own game process (" + selfAttachFailure.getMessage()
                    + "), so it attaches through a helper process");
            return attachThroughHelper(gamePid, agentJar, agentFolder, separator);
        }
        try {
            gameProcess.loadAgent(agentJar, agentFolder);
        } catch (AgentLoadException | AgentInitializationException | IOException | RuntimeException loadFailure) {
            return "agent failed to load: " + loadFailure;
        } finally {
            detachQuietly(gameProcess);
        }
        return status();
    }

    private static String status() {
        return System.getProperty(AGENT_LOADED_PROPERTY, "agent didn't report back") + "; planet markets: "
                + System.getProperty(PLANET_MARKET_PATCH_PROPERTY, "off") + "; fast-forward: "
                + System.getProperty(FAST_FORWARD_PATCH_PROPERTY, "off") + "; distant hyperspace objects: "
                + System.getProperty(DISTANT_ENTITY_PATCH_PROPERTY, "off") + "; distant hyperspace fleets: "
                + System.getProperty(DISTANT_FLEET_PATCH_PROPERTY, "off") + "; hull mod updates: "
                + System.getProperty(HULL_MOD_UPDATE_PATCH_PROPERTY, "off") + "; comm relay range: "
                + System.getProperty(COMM_RELAY_PATCH_PROPERTY, "off") + "; hover tooltip check: "
                + System.getProperty(HOVER_CHECK_PATCH_PROPERTY, "off");
    }

    private static String attachThroughHelper(String gamePid, String agentJar, String agentFolder, String separator) {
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
        try {
            if (!helper.waitFor(ATTACH_HELPER_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                helper.destroyForcibly();
                return "attach helper timed out after " + ATTACH_HELPER_TIMEOUT_SECONDS + " s";
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            helper.destroyForcibly();
            return "interrupted while waiting for the attach helper";
        }
        for (String helperLine : readOutput(helper)) {
            LOG.info("Campaign Smoothing attach helper: " + helperLine);
        }
        if (helper.exitValue() != 0) {
            return "attach helper failed with exit code " + helper.exitValue();
        }
        return status();
    }

    private static List<String> readOutput(Process finishedProcess) {
        List<String> lines = new ArrayList<>();
        try (BufferedReader output = new BufferedReader(
                new InputStreamReader(finishedProcess.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = output.readLine()) != null) {
                lines.add(line);
            }
        } catch (IOException e) {
            lines.add("couldn't read helper output: " + e.getMessage());
        }
        return lines;
    }

    private static void detachQuietly(VirtualMachine gameProcess) {
        try {
            gameProcess.detach();
        } catch (IOException e) {
            LOG.debug("Campaign Smoothing couldn't detach from its own game process", e);
        }
    }
}
