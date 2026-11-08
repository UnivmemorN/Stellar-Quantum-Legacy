package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeCondition;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.content.ContentModifier;
import com.gregtechceu.gtceu.api.recipe.content.SerializerLong;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.api.recipe.modifier.ParallelLogic;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;

import dev.stellarquantum.steam.heat.HeatRecipeCapability;
import dev.stellarquantum.steam.heat.IHeatConsumer;
import dev.stellarquantum.steam.heat.TemperatureCondition;

import java.util.List;

/**
 * Recipe modifier of the native HU recipe maps (the {@code heat_chemical} controller).
 *
 * <p>Unlike {@link ThermalProcessing}, this modifier never looks at EU and never overclocks: a
 * native HU recipe declares its own HU/t and its own required temperature, and both are used
 * verbatim. The only transformations are:</p>
 * <ol>
 *     <li>parallelism capped by the real item/fluid inputs and outputs and by the machine limit
 *     ({@link ParallelLogic#getParallelAmount(MetaMachine, GTRecipe, int)});</li>
 *     <li>HU/t, item and fluid amounts scaled by the actual parallel count;</li>
 *     <li>the declared required temperature kept constant, only checked against the current
 *     bank temperature;</li>
 *     <li>the existing 200 K speed bonus
 *     ({@link ThermalOverclock#temperatureBonus(int, int)} and
 *     {@link ThermalOverclock#acceleratedDuration(int, int)}), clamped to one tick.</li>
 * </ol>
 *
 * <p>A recipe without a positive declared HU/t or without a positive declared
 * {@link TemperatureCondition} is not a native heat recipe and is rejected here instead of being
 * run for free or being rewritten as an electrical one. Configuration-facing electrical recipes
 * are untouched: {@link ThermalProcessing} keeps its own converter and overclock path.</p>
 *
 * <p>The recipe instance owned by the recipe manager is never mutated; the modifier copies it,
 * copies its {@code data} tag and only then scales the copy.</p>
 */
public final class NativeHeatProcessing {

    private NativeHeatProcessing() {}

    /** Value returned when a recipe does not declare a usable native HU/t. */
    private static final long NO_DECLARED_HEAT = -1L;
    /** Value returned when a recipe does not declare a usable native temperature. */
    private static final int NO_DECLARED_TEMPERATURE = -1;

    /**
     * Builds the modifier of a native HU machine. Package users pass their nominal parallel
     * limit; the actual parallel count is capped again by the real inputs/outputs.
     */
    public static RecipeModifier recipeModifier(int parallelLimit) {
        return (machine, recipe) -> modify(machine, recipe, parallelLimit);
    }

    private static ModifierFunction modify(MetaMachine machine, GTRecipe recipe, int parallelLimit) {
        if (!(machine instanceof IHeatConsumer consumer) || parallelLimit <= 0) {
            return ModifierFunction.NULL;
        }
        long declaredHeatPerTick = declaredHeatPerTick(recipe);
        int requiredTemperature = declaredTemperature(recipe);
        if (declaredHeatPerTick <= 0L || requiredTemperature <= 0) {
            // Not a native HU recipe: never process it without a declared HU/t and temperature.
            return ModifierFunction.NULL;
        }

        int parallels = ParallelLogic.getParallelAmount(machine, recipe, parallelLimit);
        if (parallels <= 0) return ModifierFunction.NULL;

        int temperature = consumer.getHeatBank().getTemperature();
        if (temperature < requiredTemperature) {
            return ModifierFunction.cancel(new TemperatureCondition(requiredTemperature).getFailureReason());
        }
        int bonus = ThermalOverclock.temperatureBonus(temperature, requiredTemperature);
        int duration = ThermalOverclock.acceleratedDuration(recipe.duration, bonus);
        int batchParallels = parallels;

        return original -> {
            GTRecipe batch = original.copy(ContentModifier.multiplier(batchParallels), false);
            // copy() shares the data tag with the manager's recipe; keep the original immutable.
            batch.data = original.data.copy();
            batch.parallels *= batchParallels;
            batch.duration = duration;
            // The declared temperature condition is copied as-is: required T stays constant.
            return batch;
        };
    }

    /**
     * Sum of the declared HU/t of {@code recipe}, or a non-positive value when the recipe does not
     * declare a valid positive native HU tick input. A malformed entry (a negative number, a
     * non-numeric string, or an unsupported type) invalidates the whole recipe instead of being
     * silently skipped.
     *
     * <p>{@link SerializerLong#of(Object)} itself never throws, but it rewrites a non-numeric
     * string to {@code 1}; {@link HeatRecipeCapability#declaredAmount(Object)} parses strings
     * strictly, so a typo can never become a one-HU/t recipe and no malformed content can crash
     * the modifier. The sum saturates at {@link Long#MAX_VALUE}.</p>
     */
    static long declaredHeatPerTick(GTRecipe recipe) {
        if (recipe == null) return NO_DECLARED_HEAT;
        List<Content> contents = recipe.getTickInputContents(HeatRecipeCapability.CAP);
        if (contents == null || contents.isEmpty()) return NO_DECLARED_HEAT;
        long total = 0L;
        for (Content content : contents) {
            if (content == null || content.getContent() == null) return NO_DECLARED_HEAT;
            Long amount = HeatRecipeCapability.declaredAmount(content.getContent());
            if (amount == null || amount <= 0L) return NO_DECLARED_HEAT;
            total = total > Long.MAX_VALUE - amount ? Long.MAX_VALUE : total + amount;
        }
        return total > 0L ? total : NO_DECLARED_HEAT;
    }

    /**
     * The highest declared {@link TemperatureCondition} of {@code recipe}, or a non-positive value
     * when no positive declared temperature exists. More than one such condition is resolved to
     * the strictest one so the working check can never be weaker than a declared requirement.
     */
    static int declaredTemperature(GTRecipe recipe) {
        if (recipe == null) return NO_DECLARED_TEMPERATURE;
        int required = NO_DECLARED_TEMPERATURE;
        for (RecipeCondition<?> condition : recipe.conditions) {
            if (condition instanceof TemperatureCondition temperatureCondition) {
                int kelvin = temperatureCondition.getMinKelvin();
                if (kelvin > required) required = kelvin;
            }
        }
        return required;
    }
}
