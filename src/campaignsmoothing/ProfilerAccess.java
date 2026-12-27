package campaignsmoothing;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.apache.log4j.Logger;

final class ProfilerAccess {

    private static final Logger LOG = Logger.getLogger(ProfilerAccess.class);
    private static final String PROFILER_CLASS = "campaignsmoothing.agent.FrameProfiler";
    private static final String FLIGHT_RECORDER_MODULE = "jdk.jfr";

    private final MethodHandle start;
    private final MethodHandle stop;
    private final MethodHandle isRecording;
    private final MethodHandle takeFinishedMessage;

    private ProfilerAccess(MethodHandles.Lookup lookup, Class<?> profilerClass) throws ReflectiveOperationException {
        start = lookup.findStatic(profilerClass, "start",
                MethodType.methodType(String.class, String.class, String.class));
        stop = lookup.findStatic(profilerClass, "stop", MethodType.methodType(String.class));
        isRecording = lookup.findStatic(profilerClass, "isRecording", MethodType.methodType(boolean.class));
        takeFinishedMessage = lookup.findStatic(profilerClass, "takeFinishedMessage",
                MethodType.methodType(String.class));
    }

    static ProfilerAccess find() {
        if (System.getProperty(RuntimePatcher.AGENT_LOADED_PROPERTY) == null) {
            return null;
        }
        if (ModuleLayer.boot().findModule(FLIGHT_RECORDER_MODULE).isEmpty()) {
            LOG.info("Campaign Smoothing's profiler hotkey is off: this game's Java runtime has no Flight Recorder");
            return null;
        }
        try {
            Class<?> profilerClass = Class.forName(PROFILER_CLASS, true, ClassLoader.getSystemClassLoader());
            return new ProfilerAccess(MethodHandles.publicLookup(), profilerClass);
        } catch (ReflectiveOperationException | LinkageError e) {
            LOG.warn("Campaign Smoothing can't reach its frame profiler", e);
            return null;
        }
    }

    String start(String outputFolder, String enabledMods) {
        try {
            return (String) start.invokeExact(outputFolder, enabledMods);
        } catch (Throwable e) {
            return "the profile couldn't start: " + e;
        }
    }

    String stop() {
        try {
            return (String) stop.invokeExact();
        } catch (Throwable e) {
            return "the profile couldn't be saved: " + e;
        }
    }

    boolean isRecording() {
        try {
            return (boolean) isRecording.invokeExact();
        } catch (Throwable e) {
            return false;
        }
    }

    String takeFinishedMessage() {
        try {
            return (String) takeFinishedMessage.invokeExact();
        } catch (Throwable e) {
            return null;
        }
    }
}
