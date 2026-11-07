package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.ContentModifier;
import com.gregtechceu.gtceu.api.recipe.ingredient.EnergyStack;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.api.recipe.modifier.ParallelLogic;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;

final class SteamProcessing {
    private SteamProcessing() {}

    static RecipeModifier recipeModifier(int maxParallels) {
        return (machine, recipe) -> modify(machine, recipe, maxParallels);
    }

    private static ModifierFunction modify(MetaMachine machine, GTRecipe recipe, int maxParallels) {
        long lvBudget = GTValues.V[GTValues.LV];
        EnergyStack power = recipe.getInputEUt();
        if (power.voltage() > 0 && power.amperage() > lvBudget / power.voltage()) {
            return ModifierFunction.NULL;
        }

        long baseEUt = power.getTotalEU();
        int limit = baseEUt == 0 ? maxParallels : (int) Math.min(maxParallels, lvBudget / baseEUt);
        int parallel = ParallelLogic.getParallelAmount(machine, recipe, limit);
        if (parallel == 0) {
            return ModifierFunction.NULL;
        }

        long workingEUt = Math.min(lvBudget, (long) Math.ceil(baseEUt * parallel * 1.33));
        return original -> {
            GTRecipe batch = original.copy(ContentModifier.multiplier(parallel), false);
            batch.parallels *= parallel;
            // GTSteam 1.9 divides by the machine limit before applying the duration factor.
            batch.duration = Math.max(1, (original.duration / maxParallels) * 3 / 2);
            if (workingEUt > 0) {
                EURecipeCapability.putEUContent(batch.tickInputs, new EnergyStack(workingEUt));
            }
            return batch;
        };
    }
}
