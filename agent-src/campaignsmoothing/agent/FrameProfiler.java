package campaignsmoothing.agent;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import javax.management.JMException;
import javax.management.ObjectName;
import jdk.jfr.Configuration;
import jdk.jfr.FlightRecorder;
import jdk.jfr.FlightRecorderListener;
import jdk.jfr.Recording;
import jdk.jfr.RecordingState;

public final class FrameProfiler {

    static final int SAMPLE_PERIOD_MILLIS = 10;

    private static final String RECORDING_SETTINGS = "profile";
    private static final String STACK_DEPTH_OPTION = "stackdepth=1024";
    private static final String DIAGNOSTIC_COMMAND_BEAN = "com.sun.management:type=DiagnosticCommand";
    private static final String CONFIGURE_OPERATION = "jfrConfigure";
    private static final String FILE_PREFIX = "campaign-profile-";
    private static final String RECORDING_EXTENSION = ".jfr";
    private static final String REPORT_EXTENSION = ".txt";
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
    private static final int MODS_IN_MESSAGE = 3;
    private static final double NANOS_PER_SECOND = 1_000_000_000.0;
    private static final Duration LONGEST_RECORDING = Duration.ofMinutes(5);
    private static final Duration LONGEST_SAVE = Duration.ofSeconds(30);

    private static volatile Recording recording;
    private static RecordingJob recordingJob;
    private static boolean stackDepthConfigured;
    private static boolean stopListenerAdded;
    private static final AtomicReference<String> FINISHED_MESSAGE = new AtomicReference<>();

    private record RecordingJob(Path file, long gameThreadId, long startedAtNanos, Duration longestRecording,
                                String enabledMods) {
        double recordedSeconds() {
            double elapsedSeconds = (System.nanoTime() - startedAtNanos) / NANOS_PER_SECOND;
            return Math.min(elapsedSeconds, longestRecording.toNanos() / NANOS_PER_SECOND);
        }
    }

    private FrameProfiler() {
    }

    public static String start(String outputFolder, String enabledMods) {
        return start(outputFolder, enabledMods, LONGEST_RECORDING);
    }

    static synchronized String start(String outputFolder, String enabledMods, Duration longestRecording) {
        if (recording != null) {
            return "a profile is already recording";
        }
        Recording newRecording = null;
        try {
            Path folder = Path.of(outputFolder);
            Files.createDirectories(folder);
            configureStackDepthOnce();
            addStopListenerOnce();
            newRecording = new Recording(Configuration.getConfiguration(RECORDING_SETTINGS));
            newRecording.setName("Campaign Smoothing frame profile");
            newRecording.enable(ProfileReport.EXECUTION_SAMPLE).withPeriod(Duration.ofMillis(SAMPLE_PERIOD_MILLIS));
            newRecording.enable(ProfileReport.NATIVE_METHOD_SAMPLE).withPeriod(Duration.ofMillis(SAMPLE_PERIOD_MILLIS));
            newRecording.setToDisk(true);
            newRecording.setDuration(longestRecording);
            Path file = unusedRecordingFile(folder, FILE_PREFIX + LocalDateTime.now().format(FILE_TIME));
            newRecording.setDestination(file);
            recordingJob = new RecordingJob(file, Thread.currentThread().getId(), System.nanoTime(), longestRecording,
                    enabledMods);
            recording = newRecording;
            newRecording.start();
            return null;
        } catch (IOException | ParseException | RuntimeException startFailure) {
            recording = null;
            recordingJob = null;
            if (newRecording != null) {
                newRecording.close();
            }
            return "the profile couldn't start: " + startFailure;
        }
    }

    static Path unusedRecordingFile(Path folder, String baseName) {
        Path file = folder.resolve(baseName + RECORDING_EXTENSION);
        for (int copy = 2; Files.exists(file) || Files.exists(reportPathFor(file)); copy++) {
            file = folder.resolve(baseName + "-" + copy + RECORDING_EXTENSION);
        }
        return file;
    }

    public static String stop() {
        Recording running;
        synchronized (FrameProfiler.class) {
            if (recording == null) {
                return "no profile is recording";
            }
            running = recording;
        }
        return running.getState() == RecordingState.RUNNING ? stopRunning(running) : finishStopped(running);
    }

    private static String stopRunning(Recording running) {
        try {
            running.stop();
        } catch (RuntimeException stopFailure) {
            if (running.getState() == RecordingState.RUNNING) {
                forget(running);
                running.close();
                return "the profile couldn't be saved: " + stopFailure;
            }
            return finishStopped(running);
        }
        writeReportOnce(running);
        return null;
    }

    private static String finishStopped(Recording stopped) {
        if (stopped.getState() == RecordingState.STOPPED && !savingGaveUp(stopped)) {
            return "the profile is still being saved";
        }
        writeReportOnce(stopped);
        return null;
    }

    private static boolean savingGaveUp(Recording stopped) {
        Instant stopTime = stopped.getStopTime();
        return stopTime != null && Duration.between(stopTime, Instant.now()).compareTo(LONGEST_SAVE) > 0;
    }

    public static synchronized boolean isRecording() {
        return recording != null;
    }

    public static synchronized double recordedSeconds() {
        return recordingJob == null ? 0.0 : recordingJob.recordedSeconds();
    }

    public static String takeFinishedMessage() {
        return FINISHED_MESSAGE.getAndSet(null);
    }

    private static void writeReportOnce(Recording stopped) {
        RecordingJob job = forget(stopped);
        if (job == null) {
            return;
        }
        double recordedSeconds = recordedSeconds(stopped, job);
        Thread reportWriter = new Thread(() -> {
            stopped.close();
            writeReport(job.file(), job.gameThreadId(), recordedSeconds, job.enabledMods());
        }, "Campaign Smoothing profile report");
        reportWriter.setDaemon(true);
        reportWriter.setPriority(Thread.MIN_PRIORITY);
        reportWriter.start();
    }

    private static double recordedSeconds(Recording stopped, RecordingJob job) {
        Instant startTime = stopped.getStartTime();
        Instant stopTime = stopped.getStopTime();
        if (startTime == null || stopTime == null) {
            return job.recordedSeconds();
        }
        return Duration.between(startTime, stopTime).toNanos() / NANOS_PER_SECOND;
    }

    private static synchronized RecordingJob forget(Recording finished) {
        if (recording != finished) {
            return null;
        }
        RecordingJob job = recordingJob;
        recording = null;
        recordingJob = null;
        return job;
    }

    private static synchronized void addStopListenerOnce() {
        if (stopListenerAdded) {
            return;
        }
        FlightRecorder.addListener(new FlightRecorderListener() {
            @Override
            public void recordingStateChanged(Recording changed) {
                if (changed == recording && changed.getState() == RecordingState.CLOSED) {
                    writeReportOnce(changed);
                }
            }
        });
        stopListenerAdded = true;
    }

    private static Path reportPathFor(Path recordingPath) {
        return recordingPath.resolveSibling(
                recordingPath.getFileName().toString().replace(RECORDING_EXTENSION, REPORT_EXTENSION));
    }

    static String writeReport(Path recordingPath, long threadId, double recordedSeconds, String enabledMods) {
        Path reportPath = reportPathFor(recordingPath);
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
        FINISHED_MESSAGE.set(message);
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
