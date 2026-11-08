package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.ContentModifier;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.api.recipe.modifier.ParallelLogic;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;
import com.gregtechceu.gtceu.utils.GTUtil;
import dev.stellarquantum.steam.heat.HeatRecipeCapability;
import dev.stellarquantum.steam.heat.IHeatConsumer;
import dev.stellarquantum.steam.heat.TemperatureCondition;

/**
 * Converts stock electrical furnace recipes into the first LV thermal machine's HU recipes.
 *
 * <p>The legacy virtual-voltage budget limits the batch before its temperature is inferred from
 * total batch EU/t. Required temperature is then used consistently for startup, working checks
 * and the 200 K / 0.9 duration bonus. This intentionally retains parallel/temperature coupling.
 * The LV hardware in this batch cannot reach the higher tiers that invoke legacy electrical
 * overclocking; higher-tier OC and native thermal recipe maps belong to subsequent batches.</p>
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
        // Source calculateBousCount(): 473..672 K => ULV; 673..872 K => LV.
        int tier = temperature < 473 ? GTValues.ULV : (temperature - 273) / 200 - 1;
        tier = Math.max(GTValues.ULV, Math.min(tier, GTValues.V.length - 1));
        long budget = GTValues.V[tier];
        long baseEUt = recipe.getInputEUt().getTotalEU();
        // This converter is for native electrical furnace recipes. Explicit thermal recipes
        // will use their own recipe map; never reinterpret a zero-EU recipe as free heat work.
        if (baseEUt <= 0 || baseEUt > budget) return ModifierFunction.NULL;
        int limit = (int) Math.min(parallelLimit, budget / baseEUt);
        int parallels = ParallelLogic.getParallelAmount(machine, recipe, limit);
        if (parallels <= 0) return ModifierFunction.NULL;

        long batchEUt = baseEUt * parallels; // <= budget, so multiplication cannot overflow.
        int requiredTemperature = Math.max(473 + 200 * GTUtil.getTierByVoltage(batchEUt), 373);
        if (temperature < requiredTemperature) {
            return ModifierFunction.cancel(new TemperatureCondition(requiredTemperature).getFailureReason());
        }
        long heatPerTick = Math.max(7L, batchEUt);
        int bonus = (temperature - requiredTemperature) / 200;
        int duration = Math.max(1, (int) (recipe.duration * Math.pow(0.9D, bonus)));
        return original -> {
            GTRecipe batch = original.copy(ContentModifier.multiplier(parallels), false);
            // copy() shares data with its origin. Keep the manager's native recipe immutable.
            batch.data = original.data.copy();
            batch.parallels *= parallels;
            batch.duration = duration;
            // Remove EU before any getter can initialize the copied recipe's lazy EU cache.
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
