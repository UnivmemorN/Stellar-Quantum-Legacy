package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.ContentModifier;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.api.recipe.modifier.ParallelLogic;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;

import dev.stellarquantum.steam.heat.HeatRecipeCapability;
import dev.stellarquantum.steam.heat.IHeatConsumer;
import dev.stellarquantum.steam.heat.TemperatureCondition;

/**
 * Recipe policy of the heat coke oven.
 *
 * <p>GTM's coke oven recipes are normally zero-EU source recipes. The legacy heat coke oven ran
 * them as native thermal batches: up to four real parallels, no virtual voltage budget and no EU
 * division. The heat overclock law still applies because the virtual machine tier comes from the
 * bank temperature; the resulting post-overclock EU/t exists only inside the duration and HU/t
 * calculation and is never written into the recipe. With no virtual overclock the recipe keeps
 * the 373 K floor and a flat 7 HU/t per batch. Once the temperature tier allows an overclock, the
 * post-overclock EU/t derives a higher requirement and HU/t per batch (for example 16 HU/t at
 * 1073 K and 64 HU/t at 1273 K) while still remaining per batch, not multiplied by the real
 * parallels. That is why the item/fluid contents are scaled by the real parallel count but the
 * HU/t is not.</p>
 *
 * <p>Recipes that do carry EU are ordinary electrical recipes and stay on the shared
 * {@link ThermalProcessing} converter, including its voltage budget and parallel policy. A
 * malformed negative EU recipe is rejected rather than being treated as a free thermal recipe.</p>
 */
public final class CokeOvenThermalProcessing {

    private CokeOvenThermalProcessing() {}

    /** Legacy nominal parallel limit of the heat coke oven. */
    private static final int PARALLEL_LIMIT = 4;

    public static RecipeModifier recipeModifier(int parallelLimit) {
        return (machine, recipe) -> modify(machine, recipe, parallelLimit);
    }

    private static ModifierFunction modify(MetaMachine machine, GTRecipe recipe, int parallelLimit) {
        if (!(machine instanceof HeatCokeOvenMachine) || !(machine instanceof IHeatConsumer consumer) ||
                recipe.recipeType != GTRecipeTypes.COKE_OVEN_RECIPES || parallelLimit <= 0) {
            return ModifierFunction.NULL;
        }

        long rawEU = recipe.getInputEUt().getTotalEU();
        if (rawEU < 0L) {
            return ModifierFunction.NULL;
        }
        if (rawEU > 0L) {
            // Electrical coke-oven recipes are not native thermal batches.
            return ThermalProcessing.recipeModifier(parallelLimit).getModifier(machine, recipe);
        }

        // Zero-EU path: derive the requirement before any check, matching the shared converter's
        // source order. The virtual tier is still the temperature tier; only the EU budget is not
        // coupled to the recipe because the recipe has no EU input.
        if (recipe.duration <= 0) {
            return ModifierFunction.NULL;
        }
        int temperature = consumer.getHeatBank().getTemperature();
        int virtualTier = ThermalOverclock.virtualTier(temperature);
        long budget = ThermalOverclock.budget(virtualTier);
        int overclockCount = ThermalOverclock.overclockCount(virtualTier, 0L);
        ThermalOverclock.Result overclocked = ThermalOverclock.standardOverclock(
                overclockCount, budget, 0L, recipe.duration);
        long postEU = overclocked.eu();
        int requiredTemperature = postEU == 0L
                ? ThermalOverclock.MINIMUM_REQUIRED_TEMPERATURE
                : ThermalOverclock.requiredTemperature(postEU);
        long heatPerTick = postEU == 0L
                ? ThermalOverclock.MINIMUM_HEAT_PER_TICK
                : ThermalOverclock.heatPerTick(postEU);

        if (temperature < requiredTemperature) {
            return ModifierFunction.cancel(new TemperatureCondition(requiredTemperature).getFailureReason());
        }

        int parallels = ParallelLogic.getParallelAmount(machine, recipe, Math.min(parallelLimit, PARALLEL_LIMIT));
        if (parallels <= 0) {
            return ModifierFunction.NULL;
        }

        int bonus = ThermalOverclock.temperatureBonus(temperature, requiredTemperature);
        int duration = ThermalOverclock.acceleratedDuration(overclocked.duration(), bonus);

        return original -> {
            GTRecipe batch = original.copy(ContentModifier.multiplier(parallels), false);
            // copy() shares the data tag and the lazy EU cache is per-instance; copy the tag and
            // remove every EU map before any EU getter can initialize the copied cache.
            batch.data = original.data.copy();
            batch.parallels *= parallels;
            batch.duration = duration;
            batch.inputs.remove(EURecipeCapability.CAP);
            batch.tickInputs.remove(EURecipeCapability.CAP);
            batch.inputChanceLogics.remove(EURecipeCapability.CAP);
            batch.tickInputChanceLogics.remove(EURecipeCapability.CAP);
            HeatRecipeCapability.putHeat(batch.tickInputs, heatPerTick);
            batch.conditions.add(new TemperatureCondition(requiredTemperature));
            return batch;
        };
    }
}
