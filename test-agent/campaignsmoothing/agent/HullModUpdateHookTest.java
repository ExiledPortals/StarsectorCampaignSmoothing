package campaignsmoothing.agent;

import static campaignsmoothing.agent.Checks.check;

import campaignsmoothing.agent.HullModUpdateHook.CampaignHullMods;
import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.HullModEffect;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.loading.HullModSpecAPI;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

public final class HullModUpdateHookTest {

    public static class EmptyCampaignUpdate extends BaseHullMod {
    }

    public static class CampaignUpdate extends BaseHullMod {
        @Override
        public void advanceInCampaign(FleetMemberAPI member, float amount) {
        }
    }

    public static class InheritedCampaignUpdate extends CampaignUpdate {
    }

    private static final class Spec {
        HullModEffect effect;
        final HullModSpecAPI api;

        Spec(HullModEffect effect) {
            this.effect = effect;
            api = (HullModSpecAPI) Proxy.newProxyInstance(HullModUpdateHookTest.class.getClassLoader(),
                    new Class<?>[]{HullModSpecAPI.class}, (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "getEffect":
                                return this.effect;
                            case "hashCode":
                                return System.identityHashCode(proxy);
                            case "equals":
                                return proxy == args[0];
                            default:
                                return null;
                        }
                    });
        }
    }

    public static void main(String[] args) {
        onlyEffectsThatOverrideTheCampaignUpdateCount();
        keepsOnlyHullModsWithACampaignUpdateInOrder();
        aChangedHullModListIsNoLongerUsed();
        aChangedEffectIsNoLongerUsed();
        mismatchedListsAreNotCached();
        Checks.finish("hull mod update hook");
    }

    private static void onlyEffectsThatOverrideTheCampaignUpdateCount() {
        check(!HullModUpdateHook.updatesInCampaign(new EmptyCampaignUpdate()),
                "a hull mod with vanilla's empty campaign update is skipped");
        check(HullModUpdateHook.updatesInCampaign(new CampaignUpdate())
                        && HullModUpdateHook.updatesInCampaign(new InheritedCampaignUpdate()),
                "a hull mod that overrides the campaign update, itself or through a parent, is kept");
        check(!HullModUpdateHook.updatesInCampaign(null), "a hull mod without an effect is skipped");
    }

    private static void keepsOnlyHullModsWithACampaignUpdateInOrder() {
        Spec first = new Spec(new CampaignUpdate());
        Spec empty = new Spec(new EmptyCampaignUpdate());
        Spec none = new Spec(null);
        Spec last = new Spec(new InheritedCampaignUpdate());
        CampaignHullMods mods = CampaignHullMods.of(ids("a", "b", "c", "d"),
                List.of(first.api, empty.api, none.api, last.api));
        check(mods != null && mods.updating.equals(List.of(first.api, last.api)),
                "only the hull mods with a campaign update are kept, in the ship's order");
        check(mods != null && mods.stillMatches(ids("a", "b", "c", "d")),
                "an unchanged ship keeps using its list");
        CampaignHullMods noUpdates = CampaignHullMods.of(ids("b"), List.of(empty.api));
        check(noUpdates != null && noUpdates.updating.isEmpty(), "a ship with no campaign updates gets an empty list");
    }

    private static void aChangedHullModListIsNoLongerUsed() {
        Spec first = new Spec(new CampaignUpdate());
        Spec second = new Spec(new EmptyCampaignUpdate());
        CampaignHullMods mods = CampaignHullMods.of(ids("a", "b"), List.of(first.api, second.api));
        check(mods != null && !mods.stillMatches(ids("a")) && !mods.stillMatches(ids("a", "b", "c"))
                        && !mods.stillMatches(ids("a", "x")) && !mods.stillMatches(ids("b", "a")),
                "a ship whose hull mods were added, removed, swapped or reordered gets a new list");
        check(mods != null && mods.stillMatches(ids(new String("a"), new String("b"))),
                "the same hull mod ids held in other strings still match");
    }

    private static void aChangedEffectIsNoLongerUsed() {
        Spec spec = new Spec(new EmptyCampaignUpdate());
        CampaignHullMods mods = CampaignHullMods.of(ids("a"), List.of(spec.api));
        spec.effect = new CampaignUpdate();
        check(mods != null && !mods.stillMatches(ids("a")),
                "a hull mod whose effect was replaced gets a new list");
    }

    private static void mismatchedListsAreNotCached() {
        Spec spec = new Spec(new CampaignUpdate());
        check(CampaignHullMods.of(ids("a", "b"), List.of(spec.api)) == null,
                "a hull mod list that doesn't match the ship's ids isn't cached");
        List<Object> notSpecs = new ArrayList<>();
        notSpecs.add("not a spec");
        check(CampaignHullMods.of(ids("a"), notSpecs) == null, "a list of something other than hull mods isn't cached");
    }

    private static LinkedHashSet<String> ids(String... ids) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (String id : ids) {
            set.add(id);
        }
        return set;
    }
}
