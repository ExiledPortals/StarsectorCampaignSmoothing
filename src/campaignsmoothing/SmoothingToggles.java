package campaignsmoothing;

import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

record SmoothingToggles(Set<SmoothingFeature> switchedOffFeatures, boolean profilerHotkey, int profilerKey) {

    static final String PROFILER_HOTKEY_FIELD = "campaignSmoothing_profilerHotkey";
    static final String PROFILER_KEY_FIELD = "campaignSmoothing_profilerKey";

    static SmoothingToggles read(LunaLibSettings lunaLib, boolean profilerHotkeyFallback, int profilerKeyFallback) {
        Set<SmoothingFeature> switchedOff = EnumSet.noneOf(SmoothingFeature.class);
        if (lunaLib == null) {
            return new SmoothingToggles(switchedOff, profilerHotkeyFallback, profilerKeyFallback);
        }
        for (SmoothingFeature feature : SmoothingFeature.values()) {
            if (!lunaLib.booleanOr(feature.lunaLibField(), true)) {
                switchedOff.add(feature);
            }
        }
        if (switchedOff.contains(SmoothingFeature.DISTANT_OBJECTS)) {
            switchedOff.add(SmoothingFeature.DISTANT_FLEETS);
        }
        return new SmoothingToggles(Collections.unmodifiableSet(switchedOff),
                lunaLib.booleanOr(PROFILER_HOTKEY_FIELD, profilerHotkeyFallback),
                lunaLib.intOr(PROFILER_KEY_FIELD, profilerKeyFallback));
    }

    boolean isOn(SmoothingFeature feature) {
        return !switchedOffFeatures.contains(feature);
    }

    String switchedOffLabels() {
        return switchedOffFeatures.stream().map(SmoothingFeature::logLabel).collect(Collectors.joining(", "));
    }

    Set<String> switchedOffAgentSwitches() {
        Set<String> agentSwitches = new HashSet<>();
        for (SmoothingFeature feature : switchedOffFeatures) {
            if (feature.isSwitchedInTheAgent()) {
                agentSwitches.add(feature.agentSwitch());
            }
        }
        return agentSwitches;
    }
}
