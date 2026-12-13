package campaignsmoothing.agent;

import java.util.List;

final class StackAttribution {

    static final String NO_MOD = "Starsector (no mod code)";

    private static final String[] PLAIN_LIBRARY_PREFIXES = {"java.", "javax.", "jdk.", "sun.", "com.sun.",
            "kotlin.", "kotlinx.", "org.jetbrains.", "org.intellij.", "org.lwjgl.", "org.json.", "org.apache.",
            "org.objectweb.asm.", "org.codehaus.janino.", "org.codehaus.commons."};
    private static final String GAME_PREFIX = "com.fs.";
    private static final String[] DISPATCHING_MOD_PREFIXES = {"campaignsmoothing.", "com.starsector.prepatcher."};

    private final ModClassIndex modClassIndex;

    StackAttribution(ModClassIndex modClassIndex) {
        this.modClassIndex = modClassIndex;
    }

    record Result(String startedBy, String ownCodeMod, String ownCodeMethod) {
    }

    Result attribute(List<String> classNamesInnermostFirst, List<String> methodNamesInnermostFirst) {
        String ownCodeMod = null;
        String ownCodeMethod = null;
        int innermostNonLibraryFrame = firstNonLibraryFrame(classNamesInnermostFirst);
        if (innermostNonLibraryFrame >= 0) {
            String className = classNamesInnermostFirst.get(innermostNonLibraryFrame);
            ownCodeMod = modOf(className);
            if (ownCodeMod != null) {
                ownCodeMethod = ModClassIndex.topLevelClassName(className) + "."
                        + methodNamesInnermostFirst.get(innermostNonLibraryFrame);
            }
        }
        String startedBy = NO_MOD;
        for (String className : classNamesInnermostFirst) {
            String mod = modOf(className);
            if (mod != null && !startsWithAny(className, DISPATCHING_MOD_PREFIXES)) {
                startedBy = mod;
            }
        }
        return new Result(startedBy, ownCodeMod, ownCodeMethod);
    }

    private static int firstNonLibraryFrame(List<String> classNamesInnermostFirst) {
        for (int frame = 0; frame < classNamesInnermostFirst.size(); frame++) {
            if (!startsWithAny(classNamesInnermostFirst.get(frame), PLAIN_LIBRARY_PREFIXES)) {
                return frame;
            }
        }
        return -1;
    }

    private String modOf(String className) {
        if (className.startsWith(GAME_PREFIX) || startsWithAny(className, PLAIN_LIBRARY_PREFIXES)) {
            return null;
        }
        return modClassIndex.modOf(className);
    }

    private static boolean startsWithAny(String className, String[] prefixes) {
        for (String prefix : prefixes) {
            if (className.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
}
