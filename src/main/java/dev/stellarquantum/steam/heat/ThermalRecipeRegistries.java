package dev.stellarquantum.steam.heat;

import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.recipe.condition.RecipeConditionType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;

/**
 * Registry wiring for the addon's heat recipe capability and temperature condition.
 *
 * <p>The addon entrypoint must call {@link #registerCapabilities()} from
 * {@code IGTAddon.registerRecipeCapabilities()} and wire {@link #registerConditions} with
 * {@code bus.addGenericListener(RecipeConditionType.class, ThermalRecipeRegistries::registerConditions)}.
 * Neither method is called from a static initializer: GTM unfreezes its registries only for the
 * duration of those events, so eager registration from class loading would fail.</p>
 *
 * <p>The registry keys are namespaced strings in this mod's own namespace; GTM's capability and
 * condition names are untouched.</p>
 */
public final class ThermalRecipeRegistries {

    /** Unique capability key, required by the shared contract. */
    public static final String HEAT_CAPABILITY_KEY = "stellar_quantum_steam_heat";

    /** Unique condition key, required by the shared contract. */
    public static final String TEMPERATURE_CONDITION_KEY = "stellar_quantum_steam_temperature";

    private static boolean capabilitiesRegistered;
    private static RecipeConditionType<TemperatureCondition> temperatureCondition;

    private ThermalRecipeRegistries() {}

    /**
     * Registers {@link HeatRecipeCapability#CAP}. Called after GTM unfreezes the recipe
     * capability registry and before it freezes it again.
     */
    public static void registerCapabilities() {
        if (capabilitiesRegistered) return;
        GTRegistries.RECIPE_CAPABILITIES.register(HeatRecipeCapability.CAP.name, HeatRecipeCapability.CAP);
        capabilitiesRegistered = true;
    }

    /**
     * Registers the temperature condition inside GTM's condition registration event.
     *
     * <p>The event generic is intentionally left open: GTM's {@code RECIPE_CONDITIONS} registry
     * keys are strings and this method only needs the event as a phase signal. The event instance
     * itself is not mutated, which keeps this signature stable across the
     * {@code RecipeConditionType<?>} / raw-type spelling in the GTM generics.</p>
     */
    public static void registerConditions(GTCEuAPI.RegisterEvent<String, ?> event) {
        if (temperatureCondition != null) return;
        @SuppressWarnings("unchecked")
        RecipeConditionType<TemperatureCondition> registered =
                (RecipeConditionType<TemperatureCondition>) GTRegistries.RECIPE_CONDITIONS.register(
                        TEMPERATURE_CONDITION_KEY,
                        new RecipeConditionType<>(TemperatureCondition::new, TemperatureCondition.CODEC));
        temperatureCondition = registered;
    }

    /**
     * The registered condition type.
     *
     * @throws IllegalStateException when accessed before
     *                               {@link #registerConditions} ran, which means the addon
     *                               entrypoint was wired incorrectly
     */
    public static RecipeConditionType<TemperatureCondition> temperatureCondition() {
        RecipeConditionType<TemperatureCondition> type = temperatureCondition;
        if (type == null) {
            throw new IllegalStateException(
                    "TemperatureCondition accessed before ThermalRecipeRegistries.registerConditions ran");
        }
        return type;
    }
}
