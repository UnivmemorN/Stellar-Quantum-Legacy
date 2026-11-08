package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.GTSoundEntries;
import com.gregtechceu.gtceu.data.recipe.builder.SmeltingRecipeBuilder;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Consumer;

import static dev.stellarquantum.steam.CoalChemistryMaterials.ASPHALT;
import static dev.stellarquantum.steam.CoalChemistryMaterials.CALCIMINE;
import static dev.stellarquantum.steam.CoalChemistryMaterials.COAL_GAS;
import static dev.stellarquantum.steam.CoalChemistryMaterials.COAL_TAR;
import static dev.stellarquantum.steam.CoalChemistryMaterials.ETHYLENE_RICH_GAS;
import static dev.stellarquantum.steam.CoalChemistryMaterials.METHANE_RICH_GAS;
import static dev.stellarquantum.steam.CoalChemistryMaterials.RAW_COAL_GAS;
import static dev.stellarquantum.steam.CoalChemistryMaterials.RAW_COAL_TAR;
import static dev.stellarquantum.steam.CoalChemistryMaterials.SULFURIC_WASTE_FLUID;
import static dev.stellarquantum.steam.CoalChemistryMaterials.SYNTHESIS_GAS;

/**
 * The native HU recipe maps of the coal chain, ported from GTSteam 1.9 {@code CoalChain.java}.
 *
 * <p>Every one of the twelve heat recipes is a native HU recipe in the sense of
 * {@link NativeHeatRecipes#heat}: a real {@link dev.stellarquantum.steam.heat.HeatRecipeCapability#CAP}
 * tick input carries the declared HU/t, a {@link dev.stellarquantum.steam.heat.TemperatureCondition}
 * carries the declared temperature, and no EU content exists at all. The two chemical entries extend
 * the already registered {@link NativeHeatRecipes#HEAT_CHEMICAL_RECIPES} map; its seven rubber entries
 * are untouched. Item and fluid amounts, durations, temperatures and HU/t are the 1.9 source values
 * verbatim.</p>
 *
 * <p>The two recipe types are registered from {@code GTSteamModern#registerRecipeTypes} (inside GTM's
 * recipe type registration event) and the recipes are added from {@code GTSteamAddon#addRecipes},
 * after {@link NativeHeatRecipes#addRecipes}.</p>
 */
public final class CoalHeatRecipes {

    /**
     * Heat distillation tower map: one item input, one item output, one fluid input and up to twelve
     * fluid outputs (the tower separates a gas mixture into its fractions).
     */
    public static final GTRecipeType HEAT_DISTILLATION_RECIPES = register(
            new GTRecipeType(id("heat_distillation"), GTRecipeTypes.MULTIBLOCK))
            .setMaxIOSize(1, 1, 1, 12)
            .setSound(GTSoundEntries.CHEMICAL);

    /**
     * Heat cracking unit map: one item input, no item output, two fluid inputs and two fluid outputs
     * (tar plus steam or hydrogen crack into one gas mixture each).
     */
    public static final GTRecipeType HEAT_CRACKING_RECIPES = register(
            new GTRecipeType(id("heat_cracking"), GTRecipeTypes.MULTIBLOCK))
            .setMaxIOSize(1, 0, 2, 2)
            .setSound(GTSoundEntries.FIRE);

    private CoalHeatRecipes() {}

    /** Called from the GT recipe type event; static initialization registers both maps once. */
    public static void init() {
        // Static initialization of the two maps registers the types while the registry event is open.
    }

    public static void addRecipes(Consumer<FinishedRecipe> provider) {
        distillation(provider);
        cracking(provider);
        chemical(provider);
        calcimine(provider);
        stoneToCalcite(provider);
    }

    private static void distillation(Consumer<FinishedRecipe> provider) {
        // 1. 8 coal -> raw coal gas, raw coal tar, creosote, 2 coke. 15 HU/t at 573 K, 1000 ticks.
        NativeHeatRecipes.heat(HEAT_DISTILLATION_RECIPES.recipeBuilder(
                id("coal_dry_distillation")), 1000, 15L, 573)
                .inputItems(TagPrefix.gem, GTMaterials.Coal, 8)
                .outputItems(TagPrefix.gem, GTMaterials.Coke, 2)
                .outputFluids(RAW_COAL_GAS.getFluid(4000))
                .outputFluids(RAW_COAL_TAR.getFluid(4000))
                .outputFluids(GTMaterials.Creosote.getFluid(4000))
                .save(provider);

        // 2. 8 lignite -> the same products with the source's lignite ratios. 15 HU/t, 1200 ticks.
        NativeHeatRecipes.heat(HEAT_DISTILLATION_RECIPES.recipeBuilder(
                id("lignite_dry_distillation")), 1200, 15L, 573)
                .inputItems(TagPrefix.gem, PrimitiveLignite.LIGNITE, 8)
                .outputItems(TagPrefix.gem, GTMaterials.Coke, 2)
                .outputFluids(RAW_COAL_GAS.getFluid(6000))
                .outputFluids(RAW_COAL_TAR.getFluid(6000))
                .outputFluids(GTMaterials.Creosote.getFluid(3200))
                .save(provider);

        // 3. Sulfuric waste liquid recovery: sulfur dust, hydrogen sulfide, lime wash and water.
        NativeHeatRecipes.heat(HEAT_DISTILLATION_RECIPES.recipeBuilder(
                id("sulfuric_waste_recovery")), 800, 20L, 623)
                .inputFluids(SULFURIC_WASTE_FLUID.getFluid(4000))
                .outputItems(TagPrefix.dust, GTMaterials.Sulfur, 4)
                .outputFluids(GTMaterials.HydrogenSulfide.getFluid(2000))
                .outputFluids(CALCIMINE.getFluid(1000))
                .outputFluids(GTMaterials.Water.getFluid(1000))
                .save(provider);

        // 4. Coal tar deasphalting: creosote plus asphalt dust.
        NativeHeatRecipes.heat(HEAT_DISTILLATION_RECIPES.recipeBuilder(
                id("coal_tar_to_creosote")), 100, 20L, 598)
                .inputFluids(COAL_TAR.getFluid(1000))
                .outputItems(TagPrefix.dust, ASPHALT, 8)
                .outputFluids(GTMaterials.Creosote.getFluid(200))
                .save(provider);

        // 5. Coal gas fractionation.
        NativeHeatRecipes.heat(HEAT_DISTILLATION_RECIPES.recipeBuilder(
                id("coal_gas_fractionation")), 300, 10L, 573)
                .inputFluids(COAL_GAS.getFluid(1000))
                .outputFluids(METHANE_RICH_GAS.getFluid(500))
                .outputFluids(ETHYLENE_RICH_GAS.getFluid(300))
                .outputFluids(SYNTHESIS_GAS.getFluid(200))
                .save(provider);

        // 6. Synthesis gas fractionation.
        NativeHeatRecipes.heat(HEAT_DISTILLATION_RECIPES.recipeBuilder(
                id("synthesis_gas_fractionation")), 60, 20L, 573)
                .inputFluids(SYNTHESIS_GAS.getFluid(1000))
                .outputFluids(GTMaterials.Hydrogen.getFluid(600))
                .outputFluids(GTMaterials.CarbonMonoxide.getFluid(300))
                .outputFluids(GTMaterials.Methane.getFluid(100))
                .save(provider);

        // 7. Methane rich gas fractionation.
        NativeHeatRecipes.heat(HEAT_DISTILLATION_RECIPES.recipeBuilder(
                id("methane_rich_gas_fractionation")), 40, 25L, 598)
                .inputFluids(METHANE_RICH_GAS.getFluid(1000))
                .outputFluids(GTMaterials.Methane.getFluid(700))
                .outputFluids(GTMaterials.LPG.getFluid(300))
                .save(provider);

        // 8. Ethylene rich gas fractionation.
        NativeHeatRecipes.heat(HEAT_DISTILLATION_RECIPES.recipeBuilder(
                id("ethylene_rich_gas_fractionation")), 800, 25L, 598)
                .inputFluids(ETHYLENE_RICH_GAS.getFluid(4000))
                .outputFluids(GTMaterials.Ethylene.getFluid(2000))
                .outputFluids(GTMaterials.Methane.getFluid(800))
                .outputFluids(GTMaterials.Hydrogen.getFluid(800))
                .outputFluids(GTMaterials.CarbonMonoxide.getFluid(400))
                .save(provider);
    }

    private static void cracking(Consumer<FinishedRecipe> provider) {
        // 1. Coal tar steam cracking into synthesis gas. 30 HU/t at 598 K, 80 ticks.
        NativeHeatRecipes.heat(HEAT_CRACKING_RECIPES.recipeBuilder(
                id("coal_tar_steam_cracking")), 80, 30L, 598)
                .inputFluids(COAL_TAR.getFluid(1000))
                .inputFluids(GTMaterials.Steam.getFluid(1000))
                .outputFluids(SYNTHESIS_GAS.getFluid(1000))
                .save(provider);

        // 2. Coal tar hydrogen cracking into methane rich gas. 30 HU/t at 598 K, 60 ticks.
        NativeHeatRecipes.heat(HEAT_CRACKING_RECIPES.recipeBuilder(
                id("coal_tar_hydrogen_cracking")), 60, 30L, 598)
                .inputFluids(COAL_TAR.getFluid(1000))
                .inputFluids(GTMaterials.Hydrogen.getFluid(100))
                .outputFluids(METHANE_RICH_GAS.getFluid(1000))
                .save(provider);
    }

    private static void chemical(Consumer<FinishedRecipe> provider) {
        // 1. Raw coal gas desulfurization with 100 mB of lime wash. 10 HU/t at 573 K, 400 ticks.
        NativeHeatRecipes.heat(NativeHeatRecipes.HEAT_CHEMICAL_RECIPES.recipeBuilder(
                id("raw_coal_gas_desulfurization")), 400, 10L, 573)
                .inputFluids(RAW_COAL_GAS.getFluid(1000))
                .inputFluids(CALCIMINE.getFluid(100))
                .outputFluids(COAL_GAS.getFluid(850))
                .outputFluids(SULFURIC_WASTE_FLUID.getFluid(150))
                .save(provider);

        // 2. Raw coal tar purification with 250 mB of lime wash. 10 HU/t at 573 K, 500 ticks.
        NativeHeatRecipes.heat(NativeHeatRecipes.HEAT_CHEMICAL_RECIPES.recipeBuilder(
                id("raw_coal_tar_purification")), 500, 10L, 573)
                .inputFluids(RAW_COAL_TAR.getFluid(1000))
                .inputFluids(CALCIMINE.getFluid(250))
                .outputFluids(COAL_TAR.getFluid(800))
                .outputFluids(SULFURIC_WASTE_FLUID.getFluid(50))
                .outputItems(TagPrefix.dust, ASPHALT, 4)
                .save(provider);
    }

    // The quicklime wash itself: 2 quicklime dust plus 1000 mB water -> 1000 mB calcimine.
    private static void calcimine(Consumer<FinishedRecipe> provider) {
        GTRecipeTypes.MIXER_RECIPES.recipeBuilder(id("calcimine"))
                .inputItems(TagPrefix.dust, GTMaterials.Quicklime, 2)
                .inputFluids(GTMaterials.Water.getFluid(1000))
                .outputFluids(CALCIMINE.getFluid(1000))
                .duration(100).EUt(7).save(provider);
    }

    // The lime source: stone dust smelts to calcite dust (0.15 xp, source vanilla 200 ticks).
    // GTM 7.5.3 registers no such smelting recipe, so nothing has to be removed.
    private static void stoneToCalcite(Consumer<FinishedRecipe> provider) {
        new SmeltingRecipeBuilder(id("stone_dust_to_calcite"))
                .input(ChemicalHelper.get(TagPrefix.dust, GTMaterials.Stone))
                .output(ChemicalHelper.get(TagPrefix.dust, GTMaterials.Calcite))
                .experience(0.15F)
                .cookingTime(200)
                .save(provider);
    }

    private static GTRecipeType register(GTRecipeType type) {
        GTRegistries.register(BuiltInRegistries.RECIPE_TYPE, type.registryName, type);
        GTRegistries.register(BuiltInRegistries.RECIPE_SERIALIZER, type.registryName, new GTRecipeSerializer());
        GTRegistries.RECIPE_TYPES.register(type.registryName, type);
        return type;
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
