package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.ContentModifier;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.api.recipe.modifier.ParallelLogic;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;
import dev.stellarquantum.steam.heat.HeatRecipeCapability;
import dev.stellarquantum.steam.heat.IHeatConsumer;
import dev.stellarquantum.steam.heat.TemperatureCondition;

/**
 * Converts stock electrical furnace/alloy-smelter recipes into the heat multiblocks' HU recipes.
 *
 * <p>The 1.9 source runs every heat multiblock through one {@code HeatMultiblockRecipeLogic}, so
 * this converter is shared by the heat furnace and the heat alloy furnace. The chain is:</p>
 * <ol>
 *     <li>the virtual voltage tier and budget come from the current bank temperature
 *     ({@link ThermalOverclock#virtualTier(int)});</li>
 *     <li>parallelism is capped by the budget divided by the raw recipe EU/t and by the real
 *     inputs/outputs available in the structure;</li>
 *     <li>the <em>parallel-scaled</em> EU/t decides the stock overclock count and therefore the
 *     final working EU/t and duration ({@link ThermalOverclock#standardOverclock});</li>
 *     <li>required temperature and HU/t are derived from the post-overclock EU/t, and the
 *     required temperature is used consistently for startup, the working check and the 200 K
 *     speed bonus. This deliberately derives the requirement <em>before</em> any check instead
 *     of the legacy default-0 K order;</li>
 *     <li>the 0.9-per-200-K temperature bonus is applied after the stock loop's integer cast,
 *     matching the source order.</li>
 * </ol>
 *
 * <p>The parallel/temperature coupling is intentional and must not be replaced by an
 * equal-batch model: a full batch and a tail batch can have different durations and HU/t. The
 * converter only handles native electrical recipes; explicit zero-EU thermal recipe maps are a
 * later batch.</p>
 */
final class ThermalProcessing {
    private ThermalProcessing() {}

    static RecipeModifier recipeModifier(int parallelLimit) {
        return (machine, recipe) -> modify(machine, recipe, parallelLimit);
    }

    private static ModifierFunction modify(MetaMachine machine, GTRecipe recipe, int parallelLimit) {
        if (!(machine instanceof IHeatConsumer consumer) || parallelLimit <= 0) {
            return ModifierFunction.NULL;
        }
        int temperature = consumer.getHeatBank().getTemperature();
        int virtualTier = ThermalOverclock.virtualTier(temperature);
        long budget = ThermalOverclock.budget(virtualTier);

        long baseEUt = recipe.getInputEUt().getTotalEU();
        if (baseEUt <= 0L || baseEUt > budget) {
            // A zero-EU recipe is a real thermal recipe, whose own map is not part of this batch.
            return ModifierFunction.NULL;
        }
        int limit = (int) Math.min(parallelLimit, budget / baseEUt);
        int parallels = ParallelLogic.getParallelAmount(machine, recipe, limit);
        if (parallels <= 0) return ModifierFunction.NULL;

        // The source applies parallelism first: the parallel-scaled EU/t is the one that decides
        // overclocking and the virtual budget coupling.
        long batchEUt = baseEUt * parallels; // <= budget, so the multiplication cannot overflow.
        int overclockCount = ThermalOverclock.overclockCount(virtualTier, batchEUt);
        ThermalOverclock.Result overclocked = ThermalOverclock.standardOverclock(
                overclockCount, budget, batchEUt, recipe.duration);
        long postEUt = overclocked.eu();
        int requiredTemperature = ThermalOverclock.requiredTemperature(postEUt);
        if (temperature < requiredTemperature) {
            return ModifierFunction.cancel(new TemperatureCondition(requiredTemperature).getFailureReason());
        }
        int bonus = ThermalOverclock.temperatureBonus(temperature, requiredTemperature);
        int duration = ThermalOverclock.acceleratedDuration(overclocked.duration(), bonus);
        long heatPerTick = ThermalOverclock.heatPerTick(postEUt);

        return original -> {
            GTRecipe batch = original.copy(ContentModifier.multiplier(parallels), false);
            // copy() shares content maps with its origin. Keep the manager's native recipe
            // immutable, including the lazy EU cache that a getter would materialize.
            batch.data = original.data.copy();
            batch.parallels *= parallels;
            batch.duration = duration;
            // Strip EU before any getter can initialize the copied recipe's lazy EU cache.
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
