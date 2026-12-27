package campaignsmoothing.agent;

import static campaignsmoothing.agent.Checks.check;

import fixturemod.BusyWork;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.jar.JarOutputStream;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;

public final class FrameProfilerTest {

    private static final String FIXTURE_MOD = "Fixture Mod";
    private static final String SCRIPT_MOD = "Script Mod";
    private static final long BUSY_NANOS = 3_000_000_000L;
    private static final long REPORT_TIMEOUT_NANOS = 60_000_000_000L;

    public static void main(String[] args) throws Exception {
        Path workFolder = Files.createTempDirectory("cs-profiler-test");
        try {
            String enabledMods = writeMods(workFolder);
            theIndexFindsJarAndScriptClasses(enabledMods);
            sharedLibrariesNeverCountAsMods();
            theOutermostModStartedTheWork();
            dispatchingModsPassTheWorkOn();
            aRecordingOfBusyModCodeBlamesThatMod(workFolder.resolve("profiles"), enabledMods);
            aRecordingStopsAndReportsByItselfAtItsLongestLength(workFolder.resolve("short profiles"), enabledMods);
            recordingsStartedInTheSameSecondGetTheirOwnFiles(Files.createDirectories(workFolder.resolve("names")));
        } finally {
            deleteQuietly(workFolder);
        }
        Checks.finish("frame profiler");
    }

    private static String writeMods(Path workFolder) throws IOException {
        Path fixtureMod = Files.createDirectories(workFolder.resolve("Fixture Mod").resolve("jars"));
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(fixtureMod.resolve("fixture.jar")))) {
            for (String entry : List.of("fixturemod/BusyWork.class", "fixturemod/BusyWork$Inner.class",
                    "kotlin/collections/CollectionsKt.class", "module-info.class")) {
                jar.putNextEntry(new ZipEntry(entry));
                jar.closeEntry();
            }
        }
        Path scriptMod = workFolder.resolve("Script Mod");
        Files.createDirectories(scriptMod.resolve("data/scripts"));
        Files.writeString(scriptMod.resolve("data/scripts/ScriptPlugin.java"), "", StandardCharsets.UTF_8);
        Files.createDirectories(scriptMod.resolve("graphics"));
        Files.writeString(scriptMod.resolve("graphics/Ignored.java"), "", StandardCharsets.UTF_8);
        return " " + FIXTURE_MOD + " \t" + workFolder.resolve("Fixture Mod") + "\n"
                + SCRIPT_MOD + "\t" + scriptMod + "\n"
                + "Missing Mod\t" + workFolder.resolve("not there") + "\n";
    }

    private static void theIndexFindsJarAndScriptClasses(String enabledMods) {
        ModClassIndex index = ModClassIndex.fromEnabledMods(enabledMods);
        check(FIXTURE_MOD.equals(index.modOf("fixturemod.BusyWork")), "a class in a mod's jar belongs to that mod");
        check(FIXTURE_MOD.equals(index.modOf("fixturemod.BusyWork$Inner")), "a nested class belongs to its outer class's mod");
        check(FIXTURE_MOD.equals(index.modOf("fixturemod.BusyWork$$Lambda$12/0x0000000800c0b000")),
                "a lambda class belongs to the mod of the class that made it");
        check(SCRIPT_MOD.equals(index.modOf("data.scripts.ScriptPlugin")),
                "a script the game compiles from a mod's source belongs to that mod");
        check(index.modOf("graphics.Ignored") == null, "art folders aren't searched for classes");
        check(index.modOf("module-info") == null, "module-info isn't a class of the mod");
    }

    private static void sharedLibrariesNeverCountAsMods() {
        StackAttribution attribution = new StackAttribution(new ModClassIndex(Map.of(
                "kotlin.collections.CollectionsKt", FIXTURE_MOD, "fixturemod.BusyWork", FIXTURE_MOD)));
        StackAttribution.Result result = attribution.attribute(
                List.of("kotlin.collections.CollectionsKt", "com.fs.starfarer.campaign.CampaignEngine"),
                List.of("map", "advance"));
        check(result.startedBy().equals(StackAttribution.NO_MOD), "a bundled Kotlin library on its own isn't a mod");
        check(result.ownCodeMod() == null, "a bundled Kotlin library isn't any mod's own code");
    }

    private static void theOutermostModStartedTheWork() {
        StackAttribution attribution = new StackAttribution(new ModClassIndex(Map.of(
                "org.magiclib.util.MagicSettings", "MagicLib", "exerelin.campaign.SectorManager", "Nexerelin")));
        StackAttribution.Result result = attribution.attribute(
                List.of("java.util.HashMap", "org.magiclib.util.MagicSettings", "com.fs.starfarer.campaign.Hidden",
                        "exerelin.campaign.SectorManager", "com.fs.starfarer.campaign.CampaignEngine"),
                List.of("get", "getList", "lookup", "advance", "advance"));
        check(result.startedBy().equals("Nexerelin"), "the outermost mod on the stack started the work");
        check(result.ownCodeMod().equals("MagicLib"), "a mod calling a plain Java library is still running its own code");
        check(result.ownCodeMethod().equals("org.magiclib.util.MagicSettings.getList"),
                "the running method is named by class and method");
    }

    private static void dispatchingModsPassTheWorkOn() {
        StackAttribution attribution = new StackAttribution(new ModClassIndex(Map.of(
                "campaignsmoothing.agent.FastForwardHook", "Campaign Smoothing",
                "com.starsector.prepatcher.agent.economy.Scheduler", "Prepatcher",
                "exerelin.campaign.SectorManager", "Nexerelin")));
        StackAttribution.Result nexerelinUnderSmoothing = attribution.attribute(
                List.of("exerelin.campaign.SectorManager", "com.starsector.prepatcher.agent.economy.Scheduler",
                        "campaignsmoothing.agent.FastForwardHook"),
                List.of("advance", "run", "stepsThisFrame"));
        check(nexerelinUnderSmoothing.startedBy().equals("Nexerelin"),
                "work Campaign Smoothing or Prepatcher only hands on counts for the mod that does it");
        StackAttribution.Result smoothingAlone = attribution.attribute(
                List.of("campaignsmoothing.agent.FastForwardHook", "com.fs.starfarer.campaign.CampaignState"),
                List.of("stepsThisFrame", "advance"));
        check(smoothingAlone.startedBy().equals(StackAttribution.NO_MOD),
                "the game's own update isn't blamed on Campaign Smoothing for wrapping it");
        check("Campaign Smoothing".equals(smoothingAlone.ownCodeMod()), "Campaign Smoothing's own code still counts as its own");
        StackAttribution.Result gameCodeUnderSmoothing = attribution.attribute(
                List.of("java.util.ArrayList", "com.fs.starfarer.campaign.JumpPoint", "campaignsmoothing.agent.DistantEntityHook"),
                List.of("get", "advance", "advanceEntity"));
        check(gameCodeUnderSmoothing.ownCodeMod() == null,
                "game code a mod calls isn't that mod's own code: " + gameCodeUnderSmoothing.ownCodeMod());
    }

    private static void aRecordingOfBusyModCodeBlamesThatMod(Path profilesFolder, String enabledMods) throws Exception {
        FrameProfiler.takeFinishedMessage();
        check(!FrameProfiler.isRecording(), "nothing records before the hotkey");
        check(FrameProfiler.stop() != null, "stopping without a recording reports that");
        String startFailure = FrameProfiler.start(profilesFolder.toString(), enabledMods);
        check(startFailure == null, "the recording starts: " + startFailure);
        check(FrameProfiler.isRecording(), "the profiler says it is recording");
        check(FrameProfiler.start(profilesFolder.toString(), enabledMods) != null, "a second start is refused");
        BusyWork.spinFor(BUSY_NANOS);
        check(FrameProfiler.recordedSeconds() >= 2.5, "the recorded time counts up");
        check(FrameProfiler.stop() == null, "the recording stops");
        check(!FrameProfiler.isRecording(), "the profiler stops recording");
        String message = waitForReport();
        check(message != null && message.contains("Busiest mods: " + FIXTURE_MOD),
                "the finished message names the busy mod first: " + message);
        Path report;
        try (Stream<Path> files = Files.list(profilesFolder)) {
            report = files.filter(file -> file.toString().endsWith(".txt")).findFirst().orElse(null);
        }
        check(report != null, "the report is written next to the recording");
        if (report == null) {
            return;
        }
        String reportText = Files.readString(report, StandardCharsets.UTF_8);
        String fixtureLine = reportText.lines().filter(line -> line.startsWith(FIXTURE_MOD)).findFirst().orElse("");
        double startedShare = Double.parseDouble(fixtureLine.substring(40).trim().split("%")[0]);
        check(startedShare > 50.0, "the busy mod started most of the game thread's work: " + fixtureLine);
        check(reportText.contains("fixturemod.BusyWork.spinFor"), "the report names the busy method");
        check(Files.exists(report.resolveSibling(report.getFileName().toString().replace(".txt", ".jfr"))),
                "the raw recording is kept for Mission Control");
    }

    private static void aRecordingStopsAndReportsByItselfAtItsLongestLength(Path profilesFolder, String enabledMods)
            throws Exception {
        FrameProfiler.takeFinishedMessage();
        String startFailure = FrameProfiler.start(profilesFolder.toString(), enabledMods, Duration.ofSeconds(2));
        check(startFailure == null, "the short recording starts: " + startFailure);
        BusyWork.spinFor(BUSY_NANOS);
        String message = waitForReport();
        check(message != null && message.contains("profile saved to"),
                "a recording that reaches its longest length writes its report without being stopped: " + message);
        check(!FrameProfiler.isRecording(), "and the profiler stops recording");
        check(FrameProfiler.stop() != null, "a later stop finds nothing to stop");
    }

    private static void recordingsStartedInTheSameSecondGetTheirOwnFiles(Path profilesFolder) throws IOException {
        String baseName = "campaign-profile-2026-12-27_10-00-00";
        Path first = FrameProfiler.unusedRecordingFile(profilesFolder, baseName);
        check(first.getFileName().toString().equals(baseName + ".jfr"), "the first recording gets the plain name");
        Files.writeString(first, "");
        Path second = FrameProfiler.unusedRecordingFile(profilesFolder, baseName);
        check(second.getFileName().toString().equals(baseName + "-2.jfr"),
                "a second recording in the same second gets its own name: " + second.getFileName());
        Files.writeString(profilesFolder.resolve(baseName + "-2.txt"), "");
        Path third = FrameProfiler.unusedRecordingFile(profilesFolder, baseName);
        check(third.getFileName().toString().equals(baseName + "-3.jfr"),
                "a name whose report already exists isn't reused either: " + third.getFileName());
    }

    private static String waitForReport() throws InterruptedException {
        long giveUpAt = System.nanoTime() + REPORT_TIMEOUT_NANOS;
        while (System.nanoTime() < giveUpAt) {
            String message = FrameProfiler.takeFinishedMessage();
            if (message != null) {
                return message;
            }
            Thread.sleep(50);
        }
        return null;
    }

    private static void deleteQuietly(Path folder) {
        try (Stream<Path> files = Files.walk(folder)) {
            files.sorted(Comparator.reverseOrder()).forEach(file -> file.toFile().delete());
        } catch (IOException ignored) {
            return;
        }
    }
}
