package campaignsmoothing.agent;

import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.HullModEffect;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.loading.HullModSpecAPI;
import com.fs.starfarer.loading.specs.HullVariantSpec;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public final class HullModUpdateHook {

    public static final String SKIP_EMPTY_UPDATES_PROPERTY = "campaignsmoothing.hullModUpdates.skipEmpty";

    private static final ClassValue<Boolean> UPDATES_IN_CAMPAIGN = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> effectType) {
            try {
                return effectType.getMethod("advanceInCampaign", FleetMemberAPI.class, float.class)
                        .getDeclaringClass() != BaseHullMod.class;
            } catch (NoSuchMethodException | SecurityException | LinkageError unreadable) {
                return true;
            }
        }
    };
    private static final Map<HullVariantSpec, CampaignHullMods> CAMPAIGN_HULL_MODS = new WeakHashMap<>();

    private HullModUpdateHook() {
    }

    public static List<?> modsWithCampaignUpdates(HullVariantSpec variant) {
        Collection<String> hullModIds = variant.getHullMods();
        CampaignHullMods known = CAMPAIGN_HULL_MODS.get(variant);
        if (known != null && known.stillMatches(hullModIds)) {
            return known.updating;
        }
        List<?> allMods = variant.getAllMods();
        CampaignHullMods found = CampaignHullMods.of(hullModIds, allMods);
        if (found == null) {
            CAMPAIGN_HULL_MODS.remove(variant);
            return allMods;
        }
        CAMPAIGN_HULL_MODS.put(variant, found);
        return found.updating;
    }

    static boolean updatesInCampaign(HullModEffect effect) {
        return effect != null && UPDATES_IN_CAMPAIGN.get(effect.getClass());
    }

    static final class CampaignHullMods {

        private final String[] ids;
        private final HullModSpecAPI[] specs;
        private final HullModEffect[] effects;
        final List<Object> updating;

        private CampaignHullMods(String[] ids, HullModSpecAPI[] specs, HullModEffect[] effects,
                                 List<Object> updating) {
            this.ids = ids;
            this.specs = specs;
            this.effects = effects;
            this.updating = updating;
        }

        static CampaignHullMods of(Collection<String> hullModIds, List<?> allMods) {
            if (hullModIds == null || allMods == null || hullModIds.size() != allMods.size()) {
                return null;
            }
            int count = allMods.size();
            String[] ids = hullModIds.toArray(new String[0]);
            HullModSpecAPI[] specs = new HullModSpecAPI[count];
            HullModEffect[] effects = new HullModEffect[count];
            List<Object> updating = new ArrayList<>();
            for (int index = 0; index < count; index++) {
                Object mod = allMods.get(index);
                if (!(mod instanceof HullModSpecAPI) || ids.length != count || ids[index] == null) {
                    return null;
                }
                specs[index] = (HullModSpecAPI) mod;
                effects[index] = specs[index].getEffect();
                if (updatesInCampaign(effects[index])) {
                    updating.add(mod);
                }
            }
            return new CampaignHullMods(ids, specs, effects,
                    updating.isEmpty() ? Collections.emptyList() : Collections.unmodifiableList(updating));
        }

        boolean stillMatches(Collection<String> hullModIds) {
            if (hullModIds == null || hullModIds.size() != ids.length) {
                return false;
            }
            int index = 0;
            for (String id : hullModIds) {
                String knownId = ids[index];
                if ((id != knownId && !knownId.equals(id)) || specs[index].getEffect() != effects[index]) {
                    return false;
                }
                index++;
            }
            return true;
        }
    }
}
