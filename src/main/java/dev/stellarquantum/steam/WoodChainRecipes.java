package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Consumer;

/**
 * The non-thermal WoodChain recipes ported from GTSteam 1.9.
 *
 * <p>Only the stillage recycling loop lives here. The heat distillation, cracking and chemical
 * entries of the upstream chain are native HU recipes and are registered by
 * {@link WoodHeatRecipes}.
 */
public final class WoodChainRecipes {
    private WoodChainRecipes() {}

    static void addRecipes(Consumer<FinishedRecipe> provider) {
        // Upstream FERMENTING_RECIPES: 100 mB stillage back to 100 mB fermented biomass, 40 ticks at 2 EU/t.
        GTRecipeTypes.FERMENTING_RECIPES.recipeBuilder(id("stillage_to_fermented_biomass"))
                .inputFluids(SteamFermentationMaterials.STILLAGE.getFluid(100))
                .outputFluids(GTMaterials.FermentedBiomass.getFluid(100))
                .duration(40).EUt(2).save(provider);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
