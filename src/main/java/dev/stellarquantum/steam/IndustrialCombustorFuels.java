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
 * The addon-owned 1.9 semi-fluid fuel map of the four industrial large combustors and the
 * low/high-pressure fluid primitive combustors ({@code low_pressure_fluid_combustor},
 * {@code high_pressure_fluid_combustor}).
 *
 * <p>The 1.9 {@code SEMI_FLUID_GENERATOR_FUELS} map has eight 32 EU/t rows (creosote, biomass,
 * oil, heavy oil, sulfuric heavy fuel, heavy fuel, fish oil and vanilla lava). GTM 7.5.3 ships no
 * such map: its native semi-fluid values are LV fuels of the ordinary combustion generator type.
 * Registering the 1.9 rows on GTM's own type is impossible because GTM's recipe lookup rejects a
 * second recipe keyed on an already indexed fuel fluid, so the four large combustors and the two
 * low/high-pressure fluid primitive combustors burn this separate addon type instead.</p>
 *
 * <p>The rows keep the source {@code amount}/{@code duration}/{@code EU/t} values exactly and use
 * the generator convention of a negative recipe EUt, so the controller can derive its burn time
 * from the recipe output energy. The low/high-pressure solid primitive combustors never read this
 * map, and the two fluid-only combustion engines keep the native
 * {@code GTRecipeTypes.COMBUSTION_GENERATOR_FUELS} instead.</p>
 */
public final class IndustrialCombustorFuels {

    /**
     * The eight 1.9 semi-fluid rows, 32 EU/t, shared by the four large combustors and the two
     * low/high-pressure fluid primitive combustors.
     */
    public static final GTRecipeType SEMI_FLUID_FUELS =
            register(generator("industrial_semi_fluid_generator_fuels"))
                    .setMaxIOSize(0, 0, 1, 0)
                    .setSlotOverlay(false, true, true, GuiTextures.FURNACE_OVERLAY_2)
                    .setProgressBar(GuiTextures.PROGRESS_BAR_ARROW_MULTIPLE, FillDirection.LEFT_TO_RIGHT)
                    .setSound(GTSoundEntries.COMBUSTION);

    private IndustrialCombustorFuels() {}

    /** Called from the recipe type registry event, like {@link UlvRecipeTypes#init()}. */
    public static void init() {
        // Static initialisation registers the addon-owned fuel type.
    }

    public static void addRecipes(Consumer<FinishedRecipe> provider) {
        // 1.9 UpstreamFuelRecipes.SEMI_FLUID_GENERATOR_FUELS, pinned rows 268-314.
        semiFluid(provider, "creosote", GTMaterials.Creosote.getFluid(16), 1);
        semiFluid(provider, "biomass", GTMaterials.Biomass.getFluid(4), 1);
        semiFluid(provider, "oil", GTMaterials.Oil.getFluid(2), 1);
        semiFluid(provider, "oil_heavy", GTMaterials.OilHeavy.getFluid(16), 5);
        semiFluid(provider, "sulfuric_heavy_fuel", GTMaterials.SulfuricHeavyFuel.getFluid(16), 5);
        semiFluid(provider, "heavy_fuel", GTMaterials.HeavyFuel.getFluid(8), 15);
        semiFluid(provider, "fish_oil", GTMaterials.FishOil.getFluid(16), 1);
        semiFluid(provider, "lava", new FluidStack(Fluids.LAVA, 5), 1);
    }

    private static void semiFluid(Consumer<FinishedRecipe> provider, String name, FluidStack input,
                                  int duration) {
        SEMI_FLUID_FUELS.recipeBuilder(id("industrial_semi_fluid/" + name))
                .inputFluids(input)
                .duration(duration)
                // Negative EUt is the GTM generator convention: the recipe emits 32 EU/t.
                .EUt(-GTValues.V[GTValues.LV])
                .save(provider);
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
