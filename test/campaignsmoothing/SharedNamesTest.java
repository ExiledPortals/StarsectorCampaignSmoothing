package campaignsmoothing;

import static campaignsmoothing.Checks.check;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

public final class SharedNamesTest {

    private static final String AGENT = "campaignsmoothing.agent.";
    private static final String PATCHER = "campaignsmoothing.patcher.";
    private static final String AGENT_INTERNAL_PREFIX = "campaignsmoothing/agent/";
    private static final String[] PATCHES = {"PlanetMarketPatch", "MarketListPatch", "FastForwardPatch",
        "DistantEntityPatch", "FleetUpdatePatch", "CommRelayPatch", "HoverCheckPatch"};
    private static final int FEWEST_HOOKS_EXPECTED = 20;

    public static void main(String[] args) throws ReflectiveOperationException {
        everyHookAPatchCallsExistsInTheAgent();
        sameName(RuntimePatcher.AGENT_LOADED_PROPERTY, AGENT + "CampaignSmoothingAgent", "AGENT_LOADED_PROPERTY");
        sameName(PlanetMarketHookAccess.TICKS_PER_CYCLE_PROPERTY, AGENT + "PlanetMarketHook",
                "TICKS_PER_CYCLE_PROPERTY");
        sameName(RuntimePatcher.MARKET_LIST_COPY_PROPERTY, AGENT + "MarketListHook", "COPY_PROPERTY");
        sameName(RuntimePatcher.FAST_FORWARD_MAX_STEP_PROPERTY, AGENT + "FastForwardHook", "MAX_STEP_PROPERTY");
        sameName(RuntimePatcher.FAST_FORWARD_MAX_SPEED_LOSS_PROPERTY, AGENT + "FastForwardHook",
                "MAX_SPEED_LOSS_PROPERTY");
        sameName(RuntimePatcher.DISTANT_ENTITY_STEPS_PROPERTY, AGENT + "DistantEntityHook",
                "STEPS_PER_UPDATE_PROPERTY");
        sameName(RuntimePatcher.DISTANT_ENTITY_RANGE_PROPERTY, AGENT + "DistantEntityHook", "NEAR_RANGE_PROPERTY");
        sameName(RuntimePatcher.DISTANT_ENTITY_FLEETS_PROPERTY, AGENT + "DistantEntityHook",
                "INCLUDE_FLEETS_PROPERTY");
        sameName(RuntimePatcher.COMM_RELAY_CACHE_PROPERTY, AGENT + "CommRelayHook", "CACHE_PROPERTY");
        sameName(RuntimePatcher.HOVER_CHECK_NEAR_CURSOR_PROPERTY, AGENT + "HoverCheckHook",
                "NEAR_CURSOR_ONLY_PROPERTY");
        sameName(RuntimePatcher.PLANET_MARKET_PATCH_PROPERTY, PATCHER + "PlanetMarketPatch", "STATUS_PROPERTY");
        sameName(RuntimePatcher.MARKET_LIST_PATCH_PROPERTY, PATCHER + "MarketListPatch", "STATUS_PROPERTY");
        sameName(RuntimePatcher.FAST_FORWARD_PATCH_PROPERTY, PATCHER + "FastForwardPatch", "STATUS_PROPERTY");
        sameName(RuntimePatcher.DISTANT_ENTITY_PATCH_PROPERTY, PATCHER + "DistantEntityPatch", "STATUS_PROPERTY");
        sameName(RuntimePatcher.DISTANT_FLEET_PATCH_PROPERTY, PATCHER + "FleetUpdatePatch", "STATUS_PROPERTY");
        sameName(RuntimePatcher.COMM_RELAY_PATCH_PROPERTY, PATCHER + "CommRelayPatch", "STATUS_PROPERTY");
        sameName(RuntimePatcher.HOVER_CHECK_PATCH_PROPERTY, PATCHER + "HoverCheckPatch", "STATUS_PROPERTY");
        sameName(FeatureSwitchesAccess.PLANET_MARKETS_FEATURE, AGENT + "FeatureSwitches", "PLANET_MARKETS");
        sameName(FeatureSwitchesAccess.FAST_FORWARD_FEATURE, AGENT + "FeatureSwitches", "FAST_FORWARD");
        sameName(FeatureSwitchesAccess.DISTANT_OBJECTS_FEATURE, AGENT + "FeatureSwitches", "DISTANT_OBJECTS");
        sameName(FeatureSwitchesAccess.DISTANT_FLEETS_FEATURE, AGENT + "FeatureSwitches", "DISTANT_FLEETS");
        sameName(FeatureSwitchesAccess.COMM_RELAY_FEATURE, AGENT + "FeatureSwitches", "COMM_RELAY");
        sameName(FeatureSwitchesAccess.HOVER_CHECK_FEATURE, AGENT + "FeatureSwitches", "HOVER_CHECK");
        Checks.finish("shared name");
    }

    private static void everyHookAPatchCallsExistsInTheAgent() throws ReflectiveOperationException {
        Class<?> methodCallClass = Class.forName(PATCHER + "MethodCall");
        Field ownerField = accessible(methodCallClass.getDeclaredField("owner"));
        Field nameField = accessible(methodCallClass.getDeclaredField("name"));
        Field descriptorField = accessible(methodCallClass.getDeclaredField("descriptor"));
        ClassLoader loader = SharedNamesTest.class.getClassLoader();
        int hooksChecked = 0;
        for (String patch : PATCHES) {
            for (Field field : Class.forName(PATCHER + patch).getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) || field.getType() != methodCallClass) {
                    continue;
                }
                Object call = accessible(field).get(null);
                String owner = (String) ownerField.get(call);
                if (!owner.startsWith(AGENT_INTERNAL_PREFIX)) {
                    continue;
                }
                String name = (String) nameField.get(call);
                String descriptor = (String) descriptorField.get(call);
                hooksChecked++;
                try {
                    MethodHandles.publicLookup().findStatic(Class.forName(owner.replace('/', '.'), false, loader), name,
                            MethodType.fromMethodDescriptorString(descriptor, loader));
                } catch (ReflectiveOperationException | LinkageError missingHook) {
                    check(false, patch + " calls " + owner + "." + name + descriptor + ", which the agent lacks: "
                            + missingHook);
                }
            }
        }
        check(hooksChecked >= FEWEST_HOOKS_EXPECTED, "the patches' hook calls are all found, only " + hooksChecked);
    }

    private static Field accessible(Field field) {
        field.setAccessible(true);
        return field;
    }

    private static void sameName(String pluginName, String readerClass, String readerField) {
        String readerName;
        try {
            readerName = (String) Class.forName(readerClass).getField(readerField).get(null);
        } catch (ReflectiveOperationException | LinkageError lookupFailure) {
            check(false, readerClass + "." + readerField + " can't be read: " + lookupFailure);
            return;
        }
        check(pluginName.equals(readerName), "the plugin uses " + pluginName + " but " + readerClass + " expects "
                + readerName);
    }
}
