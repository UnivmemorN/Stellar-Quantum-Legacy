package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.GTSoundEntries;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;

import dev.stellarquantum.steam.heat.HeatRecipeCapability;
import dev.stellarquantum.steam.heat.TemperatureCondition;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.ingot;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.rod;
import static dev.stellarquantum.steam.SteamRubberMaterials.LATEX;
import static dev.stellarquantum.steam.SteamRubberMaterials.RAW_RUBBER_PRECIPITATE;
import static dev.stellarquantum.steam.SteamRubberMaterials.RAW_RUBBER_WHEY;
import static dev.stellarquantum.steam.SteamRubberMaterials.RESIN;
import static dev.stellarquantum.steam.SteamRubberMaterials.RUBBER_PULP;

/**
 * The native HU recipe map of the heat chemical reactor.
 *
 * <p>These are the seven GTSteam 1.9 {@code HEAT_CHEMICAL_RECIPES} entries of the rubber and resin
 * chains, translated to the modern capability model instead of GTM's legacy EU placeholder:
 * every recipe declares its HU as a real tick input of {@link HeatRecipeCapability#CAP} and its
 * temperature as a {@link TemperatureCondition}. There is no EU content at all, not even one EU,
 * so no electrical overclock/parallel coupling can apply to these recipes.</p>
 *
 * <p>The recipe type is registered from {@code GTSteamModern#registerRecipeTypes} (inside GTM's
 * recipe type registration event), and the recipes are added later from
 * {@code GTSteamAddon#addRecipes}; nothing here eagerly freezes a registry from a static
 * initializer of the mod entrypoint.</p>
 */
public final class NativeHeatRecipes {

    /**
     * The addon-owned heat chemical recipe type.
     *
     * <p>The IO sizes match the 1.9 map: at most two item inputs, two item outputs, three fluid
     * inputs (water plus a non-consumed acid) and two fluid outputs. The structure allows one to
     * three item and fluid hatches per side.</p>
     */
    public static final GTRecipeType HEAT_CHEMICAL_RECIPES = register(
            new GTRecipeType(id("heat_chemical"), GTRecipeTypes.MULTIBLOCK))
            .setMaxIOSize(2, 2, 3, 2)
            .setSound(GTSoundEntries.CHEMICAL);

    private NativeHeatRecipes() {}

    /** Called from the GT recipe type event; static initialization registers the map once. */
    public static void init() {
        // Static initialization of HEAT_CHEMICAL_RECIPES registers the type while the registry
        // event is open.
    }

    public static void addRecipes(Consumer<FinishedRecipe> provider) {
        // 1. Sticky resin + trona + water -> rubber pulp. 14 HU/t at 573 K for 100 ticks.
        heat(HEAT_CHEMICAL_RECIPES.recipeBuilder(id("sticky_resin_to_pulp")), 100, 14L, 573)
                .inputItems(GTItems.STICKY_RESIN.asStack(3))
                .inputItems(dust, GTMaterials.Trona)
                .inputFluids(GTMaterials.Water.getFluid(3000))
                .outputFluids(RUBBER_PULP.getFluid(3000))
                .save(provider);

        // 2. Rubber pulp + salt with an iron rod catalyst -> whey + precipitate. 14 HU/t, 573 K.
        heat(HEAT_CHEMICAL_RECIPES.recipeBuilder(id("pulp_to_whey")), 200, 14L, 573)
                .inputFluids(RUBBER_PULP.getFluid(1000))
                .inputItems(dust, GTMaterials.Salt, 2)
                .notConsumable(rod, GTMaterials.Iron)
                .outputFluids(RAW_RUBBER_WHEY.getFluid(1000))
                .outputItems(ingot, RAW_RUBBER_PRECIPITATE, 2)
                .save(provider);

        // 3. Acid route: sticky resin + salt + water with 2002 mB non-consumed acetic acid.
        // The 2002 is the source value, not a typo for 200. 30 HU/t at 673 K for 400 ticks.
        heat(HEAT_CHEMICAL_RECIPES.recipeBuilder(id("sticky_resin_acid_to_whey")),
                400, 30L, 673)
                .inputItems(GTItems.STICKY_RESIN.asStack(3))
                .inputItems(dust, GTMaterials.Salt, 2)
                .inputFluids(GTMaterials.Water.getFluid(1000))
                .notConsumableFluid(GTMaterials.AceticAcid.getFluid(2002))
                .outputFluids(RAW_RUBBER_WHEY.getFluid(1000))
                .outputItems(ingot, RAW_RUBBER_PRECIPITATE, 2)
                .save(provider);

        // 4. Latex + non-consumed sulfuric acid -> latex dust. 30 HU/t at 673 K for 20 ticks.
        heat(HEAT_CHEMICAL_RECIPES.recipeBuilder(id("latex_to_dust_sulfuric")),
                20, 30L, 673)
                .notConsumableFluid(GTMaterials.SulfuricAcid.getFluid(200))
                .inputFluids(LATEX.getFluid(1000))
                .outputItems(dust, LATEX)
                .save(provider);

        // 5. Latex + non-consumed acetic acid -> latex dust. 30 HU/t at 673 K for 5 ticks.
        heat(HEAT_CHEMICAL_RECIPES.recipeBuilder(id("latex_to_dust_acetic")),
                5, 30L, 673)
                .notConsumableFluid(GTMaterials.AceticAcid.getFluid(200))
                .inputFluids(LATEX.getFluid(1000))
                .outputItems(dust, LATEX)
                .save(provider);

        // 6. Resin + non-consumed sulfuric acid -> resin dust. 30 HU/t at 673 K for 20 ticks.
        heat(HEAT_CHEMICAL_RECIPES.recipeBuilder(id("resin_to_dust_sulfuric")),
                20, 30L, 673)
                .notConsumableFluid(GTMaterials.SulfuricAcid.getFluid(200))
                .inputFluids(RESIN.getFluid(1000))
                .outputItems(dust, RESIN)
                .save(provider);

        // 7. Resin + non-consumed acetic acid -> resin dust. 30 HU/t at 673 K for 5 ticks.
        heat(HEAT_CHEMICAL_RECIPES.recipeBuilder(id("resin_to_dust_acetic")),
                5, 30L, 673)
                .notConsumableFluid(GTMaterials.AceticAcid.getFluid(200))
                .inputFluids(RESIN.getFluid(1000))
                .outputItems(dust, RESIN)
                .save(provider);
    }

    /**
     * Marks a builder as a native HU recipe: the HU/t tick input (a real
     * {@link HeatRecipeCapability#CAP} content) and the declared temperature condition. No EU is
     * written here, deliberately.
     *
     * <p>Package-visible so that {@link CoalHeatRecipes} can declare its own native HU maps with
     * exactly the same HU/t and temperature semantics.</p>
     */
    static GTRecipeBuilder heat(GTRecipeBuilder builder, int duration, long heatPerTick, int kelvin) {
        builder.duration(duration);
        builder.tickInput.put(HeatRecipeCapability.CAP, HeatRecipeCapability.makeHeatContent(heatPerTick));
        builder.addCondition(new TemperatureCondition(kelvin));
        return builder;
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
