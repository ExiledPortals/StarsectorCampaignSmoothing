package campaignsmoothing.patcher;

import static campaignsmoothing.patcher.PatchTestKit.check;

import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.econ.EconomyAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.campaign.econ.reach.ReachEconomy;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.Map;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class MarketListEditTest {

    private static final LocationAPI COLONY_SYSTEM = fake(LocationAPI.class, Map.of("getId", "colony_system"));
    private static final SectorEntityToken COLONY_PLANET =
            fake(SectorEntityToken.class, Map.of("getContainingLocation", COLONY_SYSTEM));
    private static final MarketAPI RELAY_COLONY = market("relay_colony", false);
    private static final MarketAPI BASE_COLONY = market("base_colony", false);
    private static final MarketAPI HIDDEN_MARKET = market("hidden_market", true);
    private static final List<MarketAPI> ALL_MARKETS = List.of(RELAY_COLONY, BASE_COLONY, HIDDEN_MARKET);

    public static void main(String[] args) throws Exception {
        byte[] vanillaEconomy = gameClass(MarketListPatch.TARGET_CLASS);
        check(crashesWhenAnotherModDropsHiddenMarkets(economyFrom(vanillaEconomy)),
                "the vanilla economy crashes when a mod drops hidden markets while another loops over the list");

        EconomyAPI patchedEconomy = economyFrom(MarketListPatch.patch(vanillaEconomy));
        check(!crashesWhenAnotherModDropsHiddenMarkets(patchedEconomy),
                "the patched economy doesn't crash when a mod drops hidden markets during another mod's loop");
        check(ALL_MARKETS.equals(patchedEconomy.getMarkets(COLONY_SYSTEM)),
                "another mod's edit leaves the economy's list complete and in order");
        LocationAPI emptySystem = fake(LocationAPI.class, Map.of("getId", "empty_system"));
        check(patchedEconomy.getMarkets(emptySystem).isEmpty(), "a system without markets has an empty list");
        check(patchedEconomy.getMarkets(null).isEmpty(), "no location has an empty list");
        PatchTestKit.finish("market list edit");
    }

    private static boolean crashesWhenAnotherModDropsHiddenMarkets(EconomyAPI economy) {
        try {
            for (MarketAPI ignored : economy.getMarkets(COLONY_SYSTEM)) {
                economy.getMarkets(COLONY_SYSTEM).removeIf(MarketAPI::isHidden);
            }
            return false;
        } catch (ConcurrentModificationException crash) {
            return true;
        }
    }

    private static EconomyAPI economyFrom(byte[] economyClass) throws ReflectiveOperationException {
        Class<?> economyType = new EconomyLoader().define(withEmptyConstructor(economyClass));
        EconomyAPI economy = (EconomyAPI) economyType.getConstructor().newInstance();
        ReachEconomy markets = new ReachEconomy();
        economyType.getMethod("setEcon", ReachEconomy.class).invoke(economy, markets);
        ALL_MARKETS.forEach(markets::addMarket);
        return economy;
    }

    private static byte[] withEmptyConstructor(byte[] economyClass) {
        ClassWriter writer = new ClassWriter(0);
        new ClassReader(economyClass).accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                return name.startsWith("<") ? null
                        : super.visitMethod(access, name, descriptor, signature, exceptions);
            }
        }, 0);
        MethodVisitor constructor = writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.visitCode();
        constructor.visitVarInsn(Opcodes.ALOAD, 0);
        constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        constructor.visitInsn(Opcodes.RETURN);
        constructor.visitMaxs(1, 1);
        constructor.visitEnd();
        return writer.toByteArray();
    }

    private static byte[] gameClass(String internalName) throws IOException {
        try (InputStream classStream = ClassLoader.getSystemResourceAsStream(internalName + ".class")) {
            return classStream.readAllBytes();
        }
    }

    private static MarketAPI market(String id, boolean hidden) {
        return fake(MarketAPI.class, Map.of("getId", id, "isHidden", hidden, "getContainingLocation", COLONY_SYSTEM,
                "getPrimaryEntity", COLONY_PLANET));
    }

    private static <T> T fake(Class<T> type, Map<String, Object> answers) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "equals" -> proxy == arguments[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> type.getSimpleName() + answers;
                    default -> answers.get(method.getName());
                }));
    }

    private static final class EconomyLoader extends ClassLoader {

        EconomyLoader() {
            super(ClassLoader.getSystemClassLoader());
        }

        Class<?> define(byte[] classBytes) {
            return defineClass(MarketListPatch.TARGET_CLASS.replace('/', '.'), classBytes, 0, classBytes.length);
        }
    }
}
