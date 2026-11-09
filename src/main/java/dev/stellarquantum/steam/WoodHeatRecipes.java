package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTMaterials;

import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;

import java.util.function.Consumer;

import static dev.stellarquantum.steam.CoalChemistryMaterials.ASPHALT;
import static dev.stellarquantum.steam.CoalChemistryMaterials.CALCIMINE;
import static dev.stellarquantum.steam.CoalChemistryMaterials.ETHYLENE_RICH_GAS;
import static dev.stellarquantum.steam.CoalChemistryMaterials.METHANE_RICH_GAS;
import static dev.stellarquantum.steam.CoalChemistryMaterials.SYNTHESIS_GAS;
import static dev.stellarquantum.steam.SteamFermentationMaterials.STILLAGE;
import static dev.stellarquantum.steam.WoodChemistryMaterials.CALCIUM_ACETATE_SLURRY;
import static dev.stellarquantum.steam.WoodChemistryMaterials.RAW_WOOD_GAS;
import static dev.stellarquantum.steam.WoodChemistryMaterials.RAW_WOOD_VINEGAR;

/**
 * The native HU recipe maps of the wood chain, ported from GTSteam 1.9 {@code WoodChain.java}.
 *
 * <p>Every one of the ten heat recipes is a native HU recipe in the sense of
 * {@link NativeHeatRecipes#heat}: a real {@link dev.stellarquantum.steam.heat.HeatRecipeCapability#CAP}
 * tick input carries the declared HU/t, a {@link dev.stellarquantum.steam.heat.TemperatureCondition}
 * carries the declared temperature, and no EU content exists at all. The entries extend the three
 * existing maps ({@link CoalHeatRecipes#HEAT_DISTILLATION_RECIPES},
 * {@link CoalHeatRecipes#HEAT_CRACKING_RECIPES} and
 * {@link NativeHeatRecipes#HEAT_CHEMICAL_RECIPES}) instead of creating new recipe types. Item and
 * fluid amounts, durations, temperatures and HU/t are the 1.9 source values verbatim.</p>
 *
 * <p>The stillage recycling loop of the same upstream chain is already registered as an EU recipe
 * by {@link WoodChainRecipes} and is deliberately not duplicated here.</p>
 *
 * <p>The recipes are added from {@code GTSteamAddon#addRecipes} after
 * {@link CoalHeatRecipes#addRecipes}, so the coal-chain entries stay untouched and every builder id
 * is the bare recipe path; GTM's {@code GTRecipeBuilder} prepends the recipe type path when it saves
 * the recipe, which yields paths such as {@code heat_distillation/biomass_dry_distillation}.</p>
 */
public final class WoodHeatRecipes {

    private WoodHeatRecipes() {}

    public static void addRecipes(Consumer<FinishedRecipe> provider) {
        distillation(provider);
        cracking(provider);
        chemical(provider);
    }

    private static void distillation(Consumer<FinishedRecipe> provider) {
        // 1. Biomass dry distillation: raw wood gas, raw wood vinegar, wood tar and charcoal.
        // The 1.9 source wrote .output(Items.COAL, 8, 1), i.e. eight charcoal (item metadata 1).
        // 15 HU/t at 573 K, 400 ticks.
        NativeHeatRecipes.heat(CoalHeatRecipes.HEAT_DISTILLATION_RECIPES.recipeBuilder(
                id("biomass_dry_distillation")), 400, 15L, 573)
                .inputFluids(GTMaterials.Biomass.getFluid(2000))
                .outputFluids(RAW_WOOD_GAS.getFluid(800))
                .outputFluids(RAW_WOOD_VINEGAR.getFluid(800))
                .outputFluids(GTMaterials.WoodTar.getFluid(400))
                .outputItems(Items.CHARCOAL, 8)
                .save(provider);

        // 2. Wood vinegar fractionation: wood tar, acetic acid, methanol and water.
        // 25 HU/t at 598 K, 800 ticks.
        NativeHeatRecipes.heat(CoalHeatRecipes.HEAT_DISTILLATION_RECIPES.recipeBuilder(
                id("wood_vinegar_fractionation")), 800, 25L, 598)
                .inputFluids(GTMaterials.WoodVinegar.getFluid(1000))
                .outputFluids(GTMaterials.WoodTar.getFluid(100))
                .outputFluids(GTMaterials.AceticAcid.getFluid(350))
                .outputFluids(GTMaterials.Methanol.getFluid(300))
                .outputFluids(GTMaterials.Water.getFluid(250))
                .save(provider);

        // 3. Wood gas fractionation into the three rich gas mixtures.
        // 10 HU/t at 573 K, 300 ticks.
        NativeHeatRecipes.heat(CoalHeatRecipes.HEAT_DISTILLATION_RECIPES.recipeBuilder(
                id("wood_gas_fractionation")), 300, 10L, 573)
                .inputFluids(GTMaterials.WoodGas.getFluid(1000))
                .outputFluids(METHANE_RICH_GAS.getFluid(500))
                .outputFluids(ETHYLENE_RICH_GAS.getFluid(300))
                .outputFluids(SYNTHESIS_GAS.getFluid(200))
                .save(provider);

        // 4. Fermented biomass fractionation: ethanol, acetic acid, creosote and stillage.
        // 10 HU/t at 573 K, 300 ticks.
        NativeHeatRecipes.heat(CoalHeatRecipes.HEAT_DISTILLATION_RECIPES.recipeBuilder(
                id("fermented_biomass_fractionation")), 300, 10L, 573)
                .inputFluids(GTMaterials.FermentedBiomass.getFluid(1000))
                .outputFluids(GTMaterials.Ethanol.getFluid(120))
                .outputFluids(GTMaterials.AceticAcid.getFluid(200))
                .outputFluids(GTMaterials.Creosote.getFluid(50))
                .outputFluids(STILLAGE.getFluid(600))
                .save(provider);

        // 5. Wood tar deasphalting: creosote plus asphalt dust.
        // 20 HU/t at 598 K, 100 ticks.
        NativeHeatRecipes.heat(CoalHeatRecipes.HEAT_DISTILLATION_RECIPES.recipeBuilder(
                id("wood_tar_to_creosote")), 100, 20L, 598)
                .inputFluids(GTMaterials.WoodTar.getFluid(1000))
                .outputFluids(GTMaterials.Creosote.getFluid(200))
                .outputItems(TagPrefix.dust, ASPHALT, 8)
                .save(provider);

        // 6. Calcium acetate slurry recovery: quicklime, acetone, water, methane and carbon
        // monoxide. 15 HU/t at 573 K, 250 ticks.
        NativeHeatRecipes.heat(CoalHeatRecipes.HEAT_DISTILLATION_RECIPES.recipeBuilder(
                id("calcium_acetate_slurry_recovery")), 250, 15L, 573)
                .inputFluids(CALCIUM_ACETATE_SLURRY.getFluid(2500))
                .outputItems(TagPrefix.dust, GTMaterials.Quicklime, 1)
                .outputFluids(GTMaterials.Acetone.getFluid(1000))
                .outputFluids(GTMaterials.Water.getFluid(1000))
                .outputFluids(GTMaterials.Methane.getFluid(1000))
                .outputFluids(GTMaterials.CarbonMonoxide.getFluid(1000))
                .save(provider);
    }

    private static void cracking(Consumer<FinishedRecipe> provider) {
        // 1. Wood tar steam cracking into synthesis gas. 30 HU/t at 598 K, 80 ticks.
        NativeHeatRecipes.heat(CoalHeatRecipes.HEAT_CRACKING_RECIPES.recipeBuilder(
                id("wood_tar_steam_cracking")), 80, 30L, 598)
                .inputFluids(GTMaterials.WoodTar.getFluid(1000))
                .inputFluids(GTMaterials.Steam.getFluid(1000))
                .outputFluids(SYNTHESIS_GAS.getFluid(1000))
                .save(provider);

        // 2. Wood tar hydrogen cracking into methane rich gas. 30 HU/t at 598 K, 60 ticks.
        NativeHeatRecipes.heat(CoalHeatRecipes.HEAT_CRACKING_RECIPES.recipeBuilder(
                id("wood_tar_hydrogen_cracking")), 60, 30L, 598)
                .inputFluids(GTMaterials.WoodTar.getFluid(1000))
                .inputFluids(GTMaterials.Hydrogen.getFluid(100))
                .outputFluids(METHANE_RICH_GAS.getFluid(1000))
                .save(provider);
    }

    private static void chemical(Consumer<FinishedRecipe> provider) {
        // 1. Raw wood vinegar deacidification with 100 mB of lime wash.
        // 10 HU/t at 573 K, 400 ticks.
        NativeHeatRecipes.heat(NativeHeatRecipes.HEAT_CHEMICAL_RECIPES.recipeBuilder(
                id("raw_wood_vinegar_purification")), 400, 10L, 573)
                .inputFluids(RAW_WOOD_VINEGAR.getFluid(1000))
                .inputFluids(CALCIMINE.getFluid(100))
                .outputFluids(GTMaterials.WoodVinegar.getFluid(850))
                .outputFluids(CALCIUM_ACETATE_SLURRY.getFluid(250))
                .save(provider);

        // 2. Raw wood gas deacidification with 100 mB of lime wash.
        // 10 HU/t at 573 K, 400 ticks.
        NativeHeatRecipes.heat(NativeHeatRecipes.HEAT_CHEMICAL_RECIPES.recipeBuilder(
                id("raw_wood_gas_purification")), 400, 10L, 573)
                .inputFluids(RAW_WOOD_GAS.getFluid(1000))
                .inputFluids(CALCIMINE.getFluid(100))
                .outputFluids(GTMaterials.WoodGas.getFluid(850))
                .outputFluids(CALCIUM_ACETATE_SLURRY.getFluid(250))
                .save(provider);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
