package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Consumer;

/**
 * The five non-thermal LigniteChain pyrolyse recipes ported from GTSteam 1.9.
 *
 * <p>Upstream's coke oven and primitive blast furnace entries are intentionally absent: this mod already
 * has equivalent recipes in {@link PrimitiveFuels}. Only the PYROLYSE_RECIPES entries are ported, with
 * upstream's exact item/fluid amounts, durations, EU/t and programmed-circuit selectors. The circuit
 * separates the plain (1), nitrogen-assisted (2) and steam-assisted coal gas (22) variants.
 */
public final class LigniteChainRecipes {
    private LigniteChainRecipes() {}

    static void addRecipes(Consumer<FinishedRecipe> provider) {
        // Creosote, circuit 1: 16 lignite gems -> 16 coke gems + 6400 mB creosote.
        GTRecipeTypes.PYROLYSE_RECIPES.recipeBuilder(id("lignite_to_coke_creosote")).circuitMeta(1)
                .inputItems(TagPrefix.gem, PrimitiveLignite.LIGNITE, 16)
                .outputItems(TagPrefix.gem, GTMaterials.Coke, 16)
                .outputFluids(GTMaterials.Creosote.getFluid(6400))
                .duration(640).EUt(64).save(provider);

        // Creosote, circuit 2: nitrogen sweep halves the duration and costs more EU/t.
        GTRecipeTypes.PYROLYSE_RECIPES.recipeBuilder(id("lignite_to_coke_creosote_nitrogen")).circuitMeta(2)
                .inputItems(TagPrefix.gem, PrimitiveLignite.LIGNITE, 16)
                .inputFluids(GTMaterials.Nitrogen.getFluid(1000))
                .outputItems(TagPrefix.gem, GTMaterials.Coke, 16)
                .outputFluids(GTMaterials.Creosote.getFluid(6400))
                .duration(320).EUt(96).save(provider);

        // Creosote, circuit 1, block form: same 400 mB of creosote per lignite.
        GTRecipeTypes.PYROLYSE_RECIPES.recipeBuilder(id("lignite_block_to_coke_creosote")).circuitMeta(1)
                .inputItems(TagPrefix.block, PrimitiveLignite.LIGNITE, 8)
                .outputItems(TagPrefix.block, GTMaterials.Coke, 8)
                .outputFluids(GTMaterials.Creosote.getFluid(25600))
                .duration(2560).EUt(64).save(provider);

        // Coal gas, circuit 22, gem form.
        GTRecipeTypes.PYROLYSE_RECIPES.recipeBuilder(id("lignite_to_coal_gas")).circuitMeta(22)
                .inputItems(TagPrefix.gem, PrimitiveLignite.LIGNITE, 16)
                .inputFluids(GTMaterials.Steam.getFluid(1000))
                .outputItems(TagPrefix.gem, GTMaterials.Coke, 16)
                .outputFluids(GTMaterials.CoalGas.getFluid(4000))
                .duration(320).EUt(96).save(provider);

        // Coal gas, circuit 22, block form.
        GTRecipeTypes.PYROLYSE_RECIPES.recipeBuilder(id("lignite_block_to_coal_gas")).circuitMeta(22)
                .inputItems(TagPrefix.block, PrimitiveLignite.LIGNITE, 8)
                .inputFluids(GTMaterials.Steam.getFluid(4000))
                .outputItems(TagPrefix.block, GTMaterials.Coke, 8)
                .outputFluids(GTMaterials.CoalGas.getFluid(16000))
                .duration(1280).EUt(96).save(provider);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
