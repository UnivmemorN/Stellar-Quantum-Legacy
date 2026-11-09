package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.chance.boost.ChanceBoostFunction;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.content.ContentModifier;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;

import dev.stellarquantum.steam.heat.IHeatConsumer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Recipe policy of the heat thermal centrifuge.
 *
 * <p>The converter itself is the shared {@link ThermalProcessing} modifier, so parallelism,
 * voltage budget, overclocking and the HU/t conversion stay identical to every other heat
 * machine. The only addition is the legacy chance boost of the thermal centrifuge: it uses the
 * fixed legacy {@code OVERCLOCK} formula (GT 1.9's thermal centrifuge RecipeMap never overrode
 * {@code DEFAULT_CHANCE_FUNCTION}, and the modern {@code GTRecipeType} default is
 * {@code NONE}) evaluated with the <em>parallel-scaled</em> raw EU/t as the recipe tier and
 * the virtual bank tier as the machine tier. Because the shared converter removes EU before the
 * recipe reaches GTM's runtime chance roll, that boost has to be baked into the modified copy's
 * output contents here.</p>
 *
 * <p>Each chanced output is replaced by a new {@link Content} whose chance is the precomputed
 * value and whose {@code tierChanceBoost} is zero, so the runtime roll can never boost the same
 * chance a second time using the stripped recipe. Contents are replaced, not mutated, and the
 * manager's recipe is never touched. Native ore outputs with a zero tier boost therefore keep
 * their base one-third chance.</p>
 *
 * <p>{@link ThermalProcessing} copies chanced contents without applying its parallel multiplier
 * (GTM {@link Content#copy} deliberately skips the modifier for chanced content), and the runtime
 * treats a content that is guaranteed after this boost as a single guaranteed entry instead of
 * multiplying it by the batch parallelism. A content that is promoted from chanced to guaranteed
 * here must therefore be scaled by the actual parallel count while it is copied, or a boosted
 * 100% output would yield one item per batch instead of one per parallel. Contents that were
 * already guaranteed were scaled by the converter and must not be multiplied a second time.</p>
 */
public final class ThermalCentrifugeProcessing {

    private ThermalCentrifugeProcessing() {}

    public static RecipeModifier recipeModifier(int parallelLimit) {
        return (machine, recipe) -> modify(machine, recipe, parallelLimit);
    }

    private static ModifierFunction modify(MetaMachine machine, GTRecipe recipe, int parallelLimit) {
        if (!(machine instanceof HeatThermalCentrifugeMachine) || !(machine instanceof IHeatConsumer consumer) ||
                recipe.recipeType != GTRecipeTypes.THERMAL_CENTRIFUGE_RECIPES || parallelLimit <= 0) {
            return ModifierFunction.NULL;
        }

        long rawEU = recipe.getInputEUt().getTotalEU();
        if (rawEU <= 0L) {
            // ThermalProcessing rejects non-positive EU recipes; do not wrap a modifier that can
            // never apply, and never divide by a zero EU tier.
            return ModifierFunction.NULL;
        }

        ModifierFunction converter = ThermalProcessing.recipeModifier(parallelLimit).getModifier(machine, recipe);
        if (converter == ModifierFunction.NULL) {
            return ModifierFunction.NULL;
        }

        return original -> {
            GTRecipe batch = converter.apply(original);
            if (batch == null) {
                return null;
            }
            // ThermalProcessing multiplies the copy's parallel count. The runtime recipe tier uses
            // the parallel-scaled raw EU/t, matching the legacy chance law.
            int originalParallels = original.parallels;
            int actualParallel = originalParallels > 0
                    ? batch.parallels / originalParallels
                    : batch.parallels;
            if (actualParallel <= 0) {
                actualParallel = 1;
            }
            int recipeTier = ThermalOverclock.tierByVoltage(rawEU * (long) actualParallel);
            int machineTier = ThermalOverclock.virtualTier(consumer.getHeatBank().getTemperature());
            // GT 1.9's thermal centrifuge RecipeMap used DEFAULT_CHANCE_FUNCTION = OVERCLOCK and
            // never overrode it; the modern GTRecipeType default is ChanceBoostFunction.NONE. Pin
            // the legacy formula locally instead of mutating the native global recipe map.
            ChanceBoostFunction function = ChanceBoostFunction.OVERCLOCK;
            boostChances(batch.outputs, function, recipeTier, machineTier, actualParallel);
            boostChances(batch.tickOutputs, function, recipeTier, machineTier, actualParallel);
            return batch;
        };
    }

    /**
     * Replaces every chanced content of one output map with its precomputed chance. Guaranteed
     * contents (chance at maximum) are left untouched because the converter already scaled them
     * by the batch parallelism. A chanced content that the boost promotes to guaranteed is copied
     * with the same parallel multiplier, since the runtime will no longer apply the batch size to
     * it. New {@link Content} instances are built so no shared content object is mutated, and the
     * tier boost is zeroed on the copy to prevent the runtime's own chance roll from boosting it
     * again.
     */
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
                    // Already guaranteed: ThermalProcessing's copy applied the parallel multiplier.
                    boosted.add(content);
                    continue;
                }
                int chance = function.getBoostedChance(content, recipeTier, machineTier);
                chance = Math.max(0, Math.min(chance, content.maxChance));
                Content copy;
                if (chance >= content.maxChance) {
                    // Promoted to guaranteed by this boost: the runtime counts it once, so the
                    // parallel factor skipped by the converter's chanced copy must be applied here.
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
