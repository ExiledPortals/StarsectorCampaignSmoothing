package campaignsmoothing.agent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class ProfileTally {

    private static final int METHODS_PER_MOD = 5;
    private static final int MOD_COLUMN_WIDTH = 40;
    private static final String MOD_COLUMN = "%-" + MOD_COLUMN_WIDTH + "s";
    private static final double MIN_SHARE_LISTED = 0.001;
    private static final double BYTES_PER_MEGABYTE = 1024.0 * 1024.0;

    private final Map<String, Long> samplesStartedBy = new HashMap<>();
    private final Map<String, Long> samplesInOwnCode = new HashMap<>();
    private final Map<String, Map<String, Long>> samplesByMethod = new HashMap<>();
    private final Map<String, Long> bytesAllocatedStartedBy = new HashMap<>();
    private long gameThreadSamples;
    private long truncatedSamples;
    private double garbageCollectionPauseSeconds;

    void addSample(StackAttribution.Result attribution, boolean truncated) {
        gameThreadSamples++;
        if (truncated) {
            truncatedSamples++;
        }
        samplesStartedBy.merge(attribution.startedBy(), 1L, Long::sum);
        if (attribution.ownCodeMod() != null) {
            samplesInOwnCode.merge(attribution.ownCodeMod(), 1L, Long::sum);
            samplesByMethod.computeIfAbsent(attribution.ownCodeMod(), mod -> new HashMap<>())
                    .merge(attribution.ownCodeMethod(), 1L, Long::sum);
        }
    }

    void addAllocation(StackAttribution.Result attribution, long bytes) {
        bytesAllocatedStartedBy.merge(attribution.startedBy(), bytes, Long::sum);
    }

    void addGarbageCollectionPause(double seconds) {
        garbageCollectionPauseSeconds += seconds;
    }

    List<String> modsByShare() {
        Set<String> mods = new LinkedHashSet<>(samplesStartedBy.keySet());
        mods.addAll(samplesInOwnCode.keySet());
        List<String> ordered = new ArrayList<>(mods);
        ordered.sort(Comparator.comparingLong((String mod) -> Math.max(samplesStartedBy.getOrDefault(mod, 0L),
                samplesInOwnCode.getOrDefault(mod, 0L))).reversed().thenComparing(mod -> mod));
        return ordered;
    }

    double startedShare(String mod) {
        return share(samplesStartedBy.getOrDefault(mod, 0L));
    }

    String format(double recordedSeconds, int samplePeriodMillis) {
        StringBuilder report = new StringBuilder();
        report.append("Campaign Smoothing frame profile\n\n");
        report.append(String.format(Locale.ROOT, "Recorded %.0f s: %d samples of the game thread, one every %d ms"
                + " while it was busy.\n\n", recordedSeconds, gameThreadSamples, samplePeriodMillis));
        report.append("Started: share of the game thread's busy time spent on work this mod started, including the\n"
                + "game code and other mods it called. Own code: share spent inside this mod's own code, not counting game code it called.\n"
                + "Allocated: memory this mod's work allocated, which the garbage collector later has to clean up.\n\n");
        report.append(String.format(Locale.ROOT, MOD_COLUMN + " %8s %9s %12s\n", "Mod", "Started", "Own code",
                "Allocated"));
        List<String> listed = new ArrayList<>();
        for (String mod : modsByShare()) {
            double started = startedShare(mod);
            double ownCode = share(samplesInOwnCode.getOrDefault(mod, 0L));
            if (Math.max(started, ownCode) < MIN_SHARE_LISTED && !mod.equals(StackAttribution.NO_MOD)) {
                continue;
            }
            listed.add(mod);
            String allocated = String.format(Locale.ROOT, "%.1f MB/s",
                    bytesAllocatedStartedBy.getOrDefault(mod, 0L) / BYTES_PER_MEGABYTE / Math.max(recordedSeconds, 1.0));
            report.append(String.format(Locale.ROOT, MOD_COLUMN + " %7.1f%% %8s %12s\n", clip(mod, MOD_COLUMN_WIDTH),
                    started * 100.0,
                    mod.equals(StackAttribution.NO_MOD) ? "-" : String.format(Locale.ROOT, "%.1f%%", ownCode * 100.0),
                    allocated));
        }
        report.append("\nBusiest methods in each mod's own code:\n");
        for (String mod : listed) {
            Map<String, Long> methods = samplesByMethod.get(mod);
            if (methods == null) {
                continue;
            }
            report.append("\n").append(mod).append('\n');
            methods.entrySet().stream()
                    .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                    .limit(METHODS_PER_MOD)
                    .forEach(method -> report.append(String.format(Locale.ROOT, "  %5.1f%%  %s\n",
                            share(method.getValue()) * 100.0, method.getKey())));
        }
        report.append(String.format(Locale.ROOT, "\nGarbage collection paused the game for %.2f s in total (%.1f%% of"
                + " the recording).\n", garbageCollectionPauseSeconds,
                garbageCollectionPauseSeconds / Math.max(recordedSeconds, 1.0) * 100.0));
        if (truncatedSamples > 0) {
            report.append(String.format(Locale.ROOT, "%.1f%% of samples had call stacks too deep to see their start,"
                    + " so their Started column counts the outermost mod still visible.\n", share(truncatedSamples) * 100.0));
        }
        report.append("\nMods that rewrite the game's own code, such as StarsectorPrepatcher, Fast Rendering and"
                + " Campaign Smoothing's own patches,\ncount their changed game code as Starsector. Work a mod makes the"
                + " game do later, such as updating fleets it spawned,\nalso counts as Starsector.\n");
        return report.toString();
    }

    private double share(long samples) {
        return gameThreadSamples == 0 ? 0.0 : (double) samples / gameThreadSamples;
    }

    private static String clip(String text, int width) {
        return text.length() <= width ? text : text.substring(0, width - 1) + "~";
    }
}
