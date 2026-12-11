package campaignsmoothing;

import static campaignsmoothing.Checks.check;

import java.util.List;
import java.util.Properties;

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
        check(PrepatcherDetector.schedulesMarkets(properties(
                        "starsector.prepatcher.status", "transformer-installed",
                        "starsector.prepatcher.patchStatus.com.fs.starfarer.campaign.BaseLocation.campaignSnapshotReuse", "APPLIED",
                        "starsector.prepatcher.patchStatus.com.fs.starfarer.campaign.CampaignState.marketScheduler", "APPLIED")),
                "sees Prepatcher's market scheduler when it reports the patch applied");
        check(!PrepatcherDetector.schedulesMarkets(properties(
                        "starsector.prepatcher.status", "transformer-installed",
                        "starsector.prepatcher.patchStatus.com.fs.starfarer.campaign.BaseLocation.campaignSnapshotReuse", "APPLIED",
                        "starsector.prepatcher.patchStatus.com.fs.starfarer.campaign.econ.Economy.economyAdvancePlan", "APPLIED")),
                "leaves market updates to Campaign Smoothing when Prepatcher's market scheduler is switched off");
        check(!PrepatcherDetector.schedulesMarkets(properties(
                        "starsector.prepatcher.status", "transformer-installed",
                        "starsector.prepatcher.patchStatus.com.fs.starfarer.campaign.CampaignState.marketScheduler", "FAILED")),
                "doesn't count a market scheduler patch that failed");
        check(!PrepatcherDetector.schedulesMarkets(properties("starsector.prepatcher.status", "disabled-by-config")),
                "leaves market updates to Campaign Smoothing when Prepatcher is disabled in its config");
        check(!PrepatcherDetector.schedulesMarkets(properties("starsector.prepatcher.status", "runtime-unavailable")),
                "leaves market updates to Campaign Smoothing when Prepatcher couldn't install its patches");
        check(PrepatcherDetector.schedulesMarkets(properties("starsector.prepatcher.version", "0.10.0")),
                "assumes a Prepatcher that reports no patch status schedules markets");
        Checks.finish("Prepatcher detection");
    }

    private static Properties properties(String... namesAndValues) {
        Properties properties = new Properties();
        for (int index = 0; index + 1 < namesAndValues.length; index += 2) {
            properties.setProperty(namesAndValues[index], namesAndValues[index + 1]);
        }
        return properties;
    }
}
