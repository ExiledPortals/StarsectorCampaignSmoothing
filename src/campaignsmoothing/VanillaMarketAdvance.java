package campaignsmoothing;

import com.fs.starfarer.api.campaign.econ.EconomyAPI;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;

final class VanillaMarketAdvance {

    private static final String SKIP_FIELD_NAME = "skipMarketAdvance";
    private static final String[] METHODS_READING_SKIP_FIELD = {"advance", "advanceMarketConditionsWhenPaused"};

    private final Class<?> economyClass;
    private final VarHandle skipMarketAdvanceField;

    private VanillaMarketAdvance(Class<?> economyClass, VarHandle skipMarketAdvanceField) {
        this.economyClass = economyClass;
        this.skipMarketAdvanceField = skipMarketAdvanceField;
    }

    static VanillaMarketAdvance find(EconomyAPI economy) throws ReflectiveOperationException {
        return find(economy.getClass());
    }

    static VanillaMarketAdvance find(Class<?> economyClass) throws ReflectiveOperationException {
        ReflectiveOperationException lastFailure = null;
        for (Class<?> candidate = economyClass; candidate != null; candidate = candidate.getSuperclass()) {
            try {
                MethodHandles.Lookup candidateLookup = MethodHandles.privateLookupIn(candidate, MethodHandles.lookup());
                VarHandle field = candidateLookup.findVarHandle(candidate, SKIP_FIELD_NAME, boolean.class);
                requireMethodsNotOverridden(economyClass, candidate);
                return new VanillaMarketAdvance(economyClass, field);
            } catch (NoSuchFieldException | IllegalAccessException e) {
                lastFailure = e;
            }
        }
        throw lastFailure != null ? lastFailure : new NoSuchFieldException(SKIP_FIELD_NAME);
    }

    private static void requireMethodsNotOverridden(Class<?> economyClass, Class<?> fieldOwner)
            throws ReflectiveOperationException {
        MethodHandles.Lookup economyLookup = MethodHandles.privateLookupIn(economyClass, MethodHandles.lookup());
        for (String methodName : METHODS_READING_SKIP_FIELD) {
            MethodHandle method = economyLookup.findVirtual(economyClass, methodName,
                    MethodType.methodType(void.class, float.class));
            Class<?> declaringClass = economyLookup.revealDirect(method).getDeclaringClass();
            if (declaringClass != fieldOwner) {
                throw new UnsupportedOperationException(declaringClass.getName() + " overrides " + methodName
                        + ", so " + SKIP_FIELD_NAME + " may not stop its market updates");
            }
        }
    }

    boolean controls(EconomyAPI economy) {
        return economy != null && economy.getClass() == economyClass;
    }

    void setSkipped(EconomyAPI economy, boolean skipped) {
        if (controls(economy)) {
            skipMarketAdvanceField.set((Object) economy, skipped);
        }
    }
}
