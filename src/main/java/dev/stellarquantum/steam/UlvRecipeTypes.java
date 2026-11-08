package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.GTSoundEntries;
import com.lowdragmc.lowdraglib.gui.texture.ProgressTexture.FillDirection;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;

import java.util.function.Consumer;

/**
 * The fuel recipe types and fuel values of the GTSteam 1.9 primitive generators.
 *
 * <p>GTM 7.5.3 only ships LV fuel values (32 EU/t), which a tier-0 generator cannot run:
 * {@code SimpleGeneratorMachine.recipeModifier} limits its parallels by {@code 8 / EUt}.
 * The 1.9 primitive fuel maps therefore become four addon-owned generator recipe types.
 * Adding the same fluids to GTM's own fuel types instead is impossible because GTM's
 * recipe lookup rejects a second recipe keyed on an already indexed fuel fluid.</p>
 */
public final class UlvRecipeTypes {
    public static final GTRecipeType STEAM_TURBINE_FUELS = register(generator("ulv_steam_turbine_fuels"))
            .setMaxIOSize(0, 0, 1, 1)
            .setSlotOverlay(false, true, true, GuiTextures.CENTRIFUGE_OVERLAY)
            .setProgressBar(GuiTextures.PROGRESS_BAR_GAS_COLLECTOR, FillDirection.LEFT_TO_RIGHT)
            .setSound(GTSoundEntries.TURBINE);
    public static final GTRecipeType GAS_TURBINE_FUELS = register(generator("ulv_gas_turbine_fuels"))
            .setMaxIOSize(0, 0, 1, 0)
            .setSlotOverlay(false, true, true, GuiTextures.DARK_CANISTER_OVERLAY)
            .setProgressBar(GuiTextures.PROGRESS_BAR_GAS_COLLECTOR, FillDirection.LEFT_TO_RIGHT)
            .setSound(GTSoundEntries.TURBINE);
    public static final GTRecipeType COMBUSTION_GENERATOR_FUELS =
            register(generator("ulv_combustion_generator_fuels"))
                    .setMaxIOSize(0, 0, 1, 0)
                    .setSlotOverlay(false, true, true, GuiTextures.FURNACE_OVERLAY_2)
                    .setProgressBar(GuiTextures.PROGRESS_BAR_ARROW_MULTIPLE, FillDirection.LEFT_TO_RIGHT)
                    .setSound(GTSoundEntries.COMBUSTION);
    public static final GTRecipeType SEMI_FLUID_GENERATOR_FUELS =
            register(generator("ulv_semi_fluid_generator_fuels"))
                    .setMaxIOSize(0, 0, 1, 0)
                    .setSlotOverlay(false, true, true, GuiTextures.FURNACE_OVERLAY_2)
                    .setProgressBar(GuiTextures.PROGRESS_BAR_ARROW_MULTIPLE, FillDirection.LEFT_TO_RIGHT)
                    .setSound(GTSoundEntries.COMBUSTION);

    private UlvRecipeTypes() {}

    /**
     * Called from the recipe type registry event so these types are registered while GTM
     * still allows new recipe types.
     */
    public static void init() {
        // Static initialisation registers the four fuel types.
    }

    public static void addRecipes(Consumer<FinishedRecipe> provider) {
        long ulv = GTValues.V[GTValues.ULV];

        // Steam turbine: 160 mB steam -> 1 mB distilled water, 8 EU/t for 10 ticks.
        STEAM_TURBINE_FUELS.recipeBuilder(id("steam"))
                .inputFluids(GTMaterials.Steam.getFluid(160))
                .outputFluids(GTMaterials.DistilledWater.getFluid(1))
                .duration(10).EUt(-ulv).save(provider);

        // Combustion generator: 16 mB raw oil, 8 EU/t for 15 ticks.
        COMBUSTION_GENERATOR_FUELS.recipeBuilder(id("raw_oil"))
                .inputFluids(GTMaterials.RawOil.getFluid(16))
                .duration(15).EUt(-ulv).save(provider);

        // Gas turbine: natural gas, methane and LPG at the 1.9 flow rates.
        GAS_TURBINE_FUELS.recipeBuilder(id("natural_gas"))
                .inputFluids(GTMaterials.NaturalGas.getFluid(8))
                .duration(20).EUt(-ulv).save(provider);
        GAS_TURBINE_FUELS.recipeBuilder(id("methane"))
                .inputFluids(GTMaterials.Methane.getFluid(2))
                .duration(28).EUt(-ulv).save(provider);
        GAS_TURBINE_FUELS.recipeBuilder(id("lpg"))
                .inputFluids(GTMaterials.LPG.getFluid(1))
                .duration(40).EUt(-ulv).save(provider);
        GAS_TURBINE_FUELS.recipeBuilder(id("methane_rich_gas"))
                .inputFluids(UlvMaterials.METHANE_RICH_GAS.getFluid(8))
                .duration(20).EUt(-ulv).save(provider);
        GAS_TURBINE_FUELS.recipeBuilder(id("ethylene_rich_gas"))
                .inputFluids(UlvMaterials.ETHYLENE_RICH_GAS.getFluid(6))
                .duration(20).EUt(-ulv).save(provider);
        GAS_TURBINE_FUELS.recipeBuilder(id("synthesis_gas"))
                .inputFluids(UlvMaterials.SYNTHESIS_GAS.getFluid(16))
                .duration(20).EUt(-ulv).save(provider);

        // The three 1.9 GenerateRecipes entries that feed GTM's ordinary LV gas turbine.
        long lv = GTValues.V[GTValues.LV];
        GTRecipeTypes.GAS_TURBINE_FUELS.recipeBuilder(id("methane_rich_gas"))
                .inputFluids(UlvMaterials.METHANE_RICH_GAS.getFluid(8))
                .duration(5).EUt(-lv).save(provider);
        GTRecipeTypes.GAS_TURBINE_FUELS.recipeBuilder(id("ethylene_rich_gas"))
                .inputFluids(UlvMaterials.ETHYLENE_RICH_GAS.getFluid(6))
                .duration(5).EUt(-lv).save(provider);
        GTRecipeTypes.GAS_TURBINE_FUELS.recipeBuilder(id("synthesis_gas"))
                .inputFluids(UlvMaterials.SYNTHESIS_GAS.getFluid(16))
                .duration(5).EUt(-lv).save(provider);

        // Semi-fluid generator: biomass, creosote and lava at the 1.9 flow rates.
        SEMI_FLUID_GENERATOR_FUELS.recipeBuilder(id("biomass"))
                .inputFluids(GTMaterials.Biomass.getFluid(4))
                .duration(4).EUt(-ulv).save(provider);
        SEMI_FLUID_GENERATOR_FUELS.recipeBuilder(id("creosote"))
                .inputFluids(GTMaterials.Creosote.getFluid(16))
                .duration(4).EUt(-ulv).save(provider);
        SEMI_FLUID_GENERATOR_FUELS.recipeBuilder(id("lava"))
                .inputFluids(new FluidStack(Fluids.LAVA, 5))
                .duration(4).EUt(-ulv).save(provider);
    }

    private static GTRecipeType generator(String name) {
        return new GTRecipeType(id(name), GTRecipeTypes.GENERATOR).setEUIO(IO.OUT);
    }

    private static GTRecipeType register(GTRecipeType type) {
        GTRegistries.register(BuiltInRegistries.RECIPE_TYPE, type.registryName, type);
        GTRegistries.register(BuiltInRegistries.RECIPE_SERIALIZER, type.registryName, new GTRecipeSerializer());
        GTRegistries.RECIPE_TYPES.register(type.registryName, type);
        return type;
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
