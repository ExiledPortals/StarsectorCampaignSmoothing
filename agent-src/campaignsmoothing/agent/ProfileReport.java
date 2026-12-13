package campaignsmoothing.agent;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordedStackTrace;
import jdk.jfr.consumer.RecordedThread;
import jdk.jfr.consumer.RecordingFile;

final class ProfileReport {

    static final String EXECUTION_SAMPLE = "jdk.ExecutionSample";
    static final String NATIVE_METHOD_SAMPLE = "jdk.NativeMethodSample";
    private static final String ALLOCATION_SAMPLE = "jdk.ObjectAllocationSample";
    private static final String GARBAGE_COLLECTION = "jdk.GarbageCollection";
    private static final String SAMPLED_THREAD_FIELD = "sampledThread";
    private static final String ALLOCATION_WEIGHT_FIELD = "weight";
    private static final String PAUSE_FIELD = "sumOfPauses";
    private static final double NANOS_PER_SECOND = 1_000_000_000.0;

    private ProfileReport() {
    }

    static ProfileTally tally(Path recording, long gameThreadId, StackAttribution attribution) throws IOException {
        ProfileTally tally = new ProfileTally();
        try (RecordingFile events = new RecordingFile(recording)) {
            while (events.hasMoreEvents()) {
                RecordedEvent event = events.readEvent();
                String eventType = event.getEventType().getName();
                if (eventType.equals(EXECUTION_SAMPLE) || eventType.equals(NATIVE_METHOD_SAMPLE)) {
                    if (isThread(event.getThread(SAMPLED_THREAD_FIELD), gameThreadId) && event.getStackTrace() != null) {
                        tally.addSample(attribute(event.getStackTrace(), attribution), event.getStackTrace().isTruncated());
                    }
                } else if (eventType.equals(ALLOCATION_SAMPLE)) {
                    if (isThread(event.getThread(), gameThreadId) && event.getStackTrace() != null) {
                        tally.addAllocation(attribute(event.getStackTrace(), attribution),
                                event.getLong(ALLOCATION_WEIGHT_FIELD));
                    }
                } else if (eventType.equals(GARBAGE_COLLECTION)) {
                    tally.addGarbageCollectionPause(event.getDuration(PAUSE_FIELD).toNanos() / NANOS_PER_SECOND);
                }
            }
        }
        return tally;
    }

    private static boolean isThread(RecordedThread thread, long gameThreadId) {
        return thread != null && thread.getJavaThreadId() == gameThreadId;
    }

    private static StackAttribution.Result attribute(RecordedStackTrace stackTrace, StackAttribution attribution) {
        List<RecordedFrame> frames = stackTrace.getFrames();
        List<String> classNames = new ArrayList<>(frames.size());
        List<String> methodNames = new ArrayList<>(frames.size());
        for (RecordedFrame frame : frames) {
            if (frame.getMethod() == null || frame.getMethod().getType() == null) {
                continue;
            }
            classNames.add(frame.getMethod().getType().getName());
            methodNames.add(frame.getMethod().getName());
        }
        return attribution.attribute(classNames, methodNames);
    }
}
