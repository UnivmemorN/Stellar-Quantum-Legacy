package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.chance.boost.ChanceBoostFunction;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.content.ContentModifier;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;

import dev.stellarquantum.steam.heat.IHeatConsumer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Recipe policy of the heat evaporation pond.
 *
 * <p>The native HU conversion (parallelism, HU/t scaling, the constant declared temperature and
 * the 0.9-per-200 K speed bonus) is delegated verbatim to
 * {@link NativeHeatProcessing#recipeModifier(int)} with the tier parallel limit
 * {@code 1 << (tier - 1)}. There is no EU content in these recipes and this class never writes
 * one: raw and runtime EU stay zero, and the source 1 EU placeholder is used only as the basis of
 * the chance formula below.</p>
 *
 * <p>The source pond recipe declares four chanced Salt entries (chance 5000 of 10000, tier boost
 * 500). GT 1.9 built these recipes through {@code HeatRecipeBuilder}, which forced 1 EU per raw
 * recipe, and the native map's chance boost was the {@code OVERCLOCK} function. GTM's modern
 * default is {@code NONE}, so the legacy law is preserved locally: the recipe tier is the fixed
 * 1 EU chance basis, {@code tierByVoltage(1L)} (always ULV), the machine tier is the
 * virtual bank tier of the current temperature, and the boosted chance is baked into a copied
 * content with {@code tierChanceBoost = 0}. At 573 K and 673 K this leaves the four entries at
 * 50%, at 873 K at 55% and at 1073 K at 60%. The global recipe map's chance function is never
 * touched and the manager's recipe instance is never mutated.</p>
 *
 * <p>Contents promoted to guaranteed by the baked chance are scaled by the actual parallel
 * count, matching {@link ThermalCentrifugeProcessing}; contents that were already guaranteed
 * were already scaled by the native converter and are not multiplied again. This is what makes
 * P = 16 at 673 K produce exactly 32 Salt from four 50% entries (16 * 0.5 each, no residual).</p>
 */
public final class EvaporationProcessing {

    private EvaporationProcessing() {}

    public static RecipeModifier recipeModifier() {
        return EvaporationProcessing::modify;
    }

    private static ModifierFunction modify(MetaMachine machine, GTRecipe recipe) {
        if (!(machine instanceof HeatEvaporationPondMachine pond) || !(machine instanceof IHeatConsumer) ||
                recipe.recipeType != EvaporationLavaRecipes.HEAT_EVAPORATION_RECIPES) {
            return ModifierFunction.NULL;
        }
        int tier = pond.getPondTier();
        if (tier < HeatEvaporationPondMachine.MIN_TIER || tier > HeatEvaporationPondMachine.MAX_TIER) {
            return ModifierFunction.NULL;
        }
        int parallelLimit = 1 << (tier - 1);
        ModifierFunction nativeHeat = NativeHeatProcessing.recipeModifier(parallelLimit)
                .getModifier(machine, recipe);
        if (nativeHeat == ModifierFunction.NULL) {
            return ModifierFunction.NULL;
        }

        return original -> {
            GTRecipe batch = nativeHeat.apply(original);
            if (batch == null) {
                return null;
            }
            int originalParallels = original.parallels;
            int actualParallel = originalParallels > 0
                    ? batch.parallels / originalParallels
                    : batch.parallels;
            if (actualParallel <= 0) {
                actualParallel = 1;
            }
            // GT 1.9's HeatRecipeBuilder forced exactly 1 EU per recipe regardless of the parallel
            // builder, so the legacy chance basis is a fixed 1 EU (ULV), never scaled by parallelism.
            int recipeTier = ThermalOverclock.tierByVoltage(1L);
            int machineTier = ThermalOverclock.virtualTier(
                    ((IHeatConsumer) machine).getHeatBank().getTemperature());
            ChanceBoostFunction function = ChanceBoostFunction.OVERCLOCK;
            boostChances(batch.outputs, function, recipeTier, machineTier, actualParallel);
            boostChances(batch.tickOutputs, function, recipeTier, machineTier, actualParallel);
            return batch;
        };
    }

    private static void boostChances(Map<RecipeCapability<?>, List<Content>> contents,
                                     ChanceBoostFunction function, int recipeTier, int machineTier,
                                     int actualParallel) {
        for (Map.Entry<RecipeCapability<?>, List<Content>> entry : contents.entrySet()) {
            List<Content> original = entry.getValue();
            if (original == null || original.isEmpty()) {
                continue;
            }
            List<Content> boosted = new ArrayList<>(original.size());
            for (Content content : original) {
                if (content.chance >= content.maxChance) {
                    boosted.add(content);
                    continue;
                }
                int chance = function.getBoostedChance(content, recipeTier, machineTier);
                chance = Math.max(0, Math.min(chance, content.maxChance));
                Content copy;
                if (chance >= content.maxChance) {
                    copy = new Content(entry.getKey().copyContent(content.content,
                            ContentModifier.multiplier(actualParallel)), chance,
                            content.maxChance, 0);
                } else {
                    copy = new Content(entry.getKey().copyContent(content.content), chance,
                            content.maxChance, 0);
                }
                boosted.add(copy);
            }
            entry.setValue(boosted);
        }
    }
}
