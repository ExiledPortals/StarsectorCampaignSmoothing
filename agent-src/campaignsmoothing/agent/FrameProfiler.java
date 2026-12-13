package campaignsmoothing.agent;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.ParseException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.management.JMException;
import javax.management.ObjectName;
import jdk.jfr.Configuration;
import jdk.jfr.Recording;

public final class FrameProfiler {

    static final int SAMPLE_PERIOD_MILLIS = 10;

    private static final String RECORDING_SETTINGS = "profile";
    private static final String STACK_DEPTH_OPTION = "stackdepth=1024";
    private static final String DIAGNOSTIC_COMMAND_BEAN = "com.sun.management:type=DiagnosticCommand";
    private static final String CONFIGURE_OPERATION = "jfrConfigure";
    private static final String FILE_PREFIX = "campaign-profile-";
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
    private static final int MODS_IN_MESSAGE = 3;
    private static final double NANOS_PER_SECOND = 1_000_000_000.0;

    private static Recording recording;
    private static Path recordingFile;
    private static long gameThreadId;
    private static long startedAtNanos;
    private static boolean stackDepthConfigured;
    private static volatile String finishedMessage;

    private FrameProfiler() {
    }

    public static synchronized String start(String outputFolder) {
        if (recording != null) {
            return "a profile is already recording";
        }
        try {
            Path folder = Path.of(outputFolder);
            Files.createDirectories(folder);
            configureStackDepthOnce();
            Recording newRecording = new Recording(Configuration.getConfiguration(RECORDING_SETTINGS));
            newRecording.setName("Campaign Smoothing frame profile");
            newRecording.enable(ProfileReport.EXECUTION_SAMPLE).withPeriod(Duration.ofMillis(SAMPLE_PERIOD_MILLIS));
            newRecording.enable(ProfileReport.NATIVE_METHOD_SAMPLE).withPeriod(Duration.ofMillis(SAMPLE_PERIOD_MILLIS));
            newRecording.setToDisk(true);
            recordingFile = folder.resolve(FILE_PREFIX + LocalDateTime.now().format(FILE_TIME) + ".jfr");
            newRecording.setDestination(recordingFile);
            newRecording.start();
            recording = newRecording;
            gameThreadId = Thread.currentThread().getId();
            startedAtNanos = System.nanoTime();
            return null;
        } catch (IOException | ParseException | RuntimeException startFailure) {
            recording = null;
            return "the profile couldn't start: " + startFailure;
        }
    }

    public static synchronized String stop(String enabledMods) {
        if (recording == null) {
            return "no profile is recording";
        }
        Recording finished = recording;
        Path finishedFile = recordingFile;
        long threadId = gameThreadId;
        double recordedSeconds = recordedSeconds();
        recording = null;
        try {
            finished.stop();
        } catch (RuntimeException stopFailure) {
            finished.close();
            return "the profile couldn't be saved: " + stopFailure;
        }
        finished.close();
        Thread reportWriter = new Thread(() -> writeReport(finishedFile, threadId, recordedSeconds, enabledMods),
                "Campaign Smoothing profile report");
        reportWriter.setDaemon(true);
        reportWriter.setPriority(Thread.MIN_PRIORITY);
        reportWriter.start();
        return null;
    }

    public static synchronized boolean isRecording() {
        return recording != null;
    }

    public static synchronized double recordedSeconds() {
        return recording == null ? 0.0 : (System.nanoTime() - startedAtNanos) / NANOS_PER_SECOND;
    }

    public static String takeFinishedMessage() {
        String message = finishedMessage;
        finishedMessage = null;
        return message;
    }

    static String writeReport(Path recordingPath, long threadId, double recordedSeconds, String enabledMods) {
        Path reportPath = recordingPath.resolveSibling(recordingPath.getFileName().toString().replace(".jfr", ".txt"));
        String message;
        try {
            StackAttribution attribution = new StackAttribution(ModClassIndex.fromEnabledMods(enabledMods));
            ProfileTally tally = ProfileReport.tally(recordingPath, threadId, attribution);
            Files.writeString(reportPath, tally.format(recordedSeconds, SAMPLE_PERIOD_MILLIS), StandardCharsets.UTF_8);
            message = "Campaign Smoothing profile saved to " + reportPath + topModsSummary(tally);
        } catch (IOException | RuntimeException reportFailure) {
            message = "Campaign Smoothing saved the recording to " + recordingPath
                    + " but couldn't write its report: " + reportFailure;
        }
        finishedMessage = message;
        return message;
    }

    private static String topModsSummary(ProfileTally tally) {
        List<String> parts = new ArrayList<>();
        for (String mod : tally.modsByShare()) {
            if (mod.equals(StackAttribution.NO_MOD) || tally.startedShare(mod) <= 0.0) {
                continue;
            }
            parts.add(String.format(Locale.ROOT, "%s %.1f%%", mod, tally.startedShare(mod) * 100.0));
            if (parts.size() == MODS_IN_MESSAGE) {
                break;
            }
        }
        return parts.isEmpty() ? "" : ". Busiest mods: " + String.join(", ", parts);
    }

    private static void configureStackDepthOnce() {
        if (stackDepthConfigured) {
            return;
        }
        stackDepthConfigured = true;
        try {
            ManagementFactory.getPlatformMBeanServer().invoke(new ObjectName(DIAGNOSTIC_COMMAND_BEAN),
                    CONFIGURE_OPERATION, new Object[]{new String[]{STACK_DEPTH_OPTION}},
                    new String[]{String[].class.getName()});
        } catch (JMException | RuntimeException ignoredDefaultDepthStays) {
            return;
        }
    }
}
