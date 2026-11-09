package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.GTSoundEntries;
import com.gregtechceu.gtceu.data.recipe.VanillaRecipeHelper;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust;

/**
 * The three recipe maps of the lava and evaporation chain, ported from GTSteam 1.9
 * {@code GTSRecipeMaps.LAVA_FURNACE_RECIPES}, {@code EVAPORATION_RECIPES} and the shared
 * {@code LAVA_FURNACE_RECIPES} of the steam lava furnace.
 *
 * <p>{@link #HEAT_LAVA_RECIPES} and {@link #HEAT_EVAPORATION_RECIPES} are native HU maps: their
 * recipes declare HU/t through {@link NativeHeatRecipes#heat} and are driven by
 * {@link NativeHeatProcessing}. They never contain EU, not even the legacy 1 EU/t placeholder.</p>
 *
 * <p>{@link #STEAM_LAVA_RECIPES} is deliberately a separate electrical map. In GTSteam 1.9 the
 * steam lava furnace ran the very same {@code lava_furnace} recipes, whose
 * {@code RawHeatRecipeBuilder} forced 1 EU/t and whose declared HU/t and temperature were ignored
 * by the old steam logic. Reproducing that behaviour with modern GTM requires an EU-bearing recipe:
 * 1 EU/t, no HU content, no temperature condition. The shared {@code SteamProcessing} modifier
 * then turns one parallel of 1000/1200 ticks into 1500/1800 ticks at 2 EU/t, i.e. 4 mB steam/t.
 * The native HU map is never used by the steam machine.</p>
 */
public final class EvaporationLavaRecipes {

    /**
     * Heat lava furnace map: one item input, no item output, no fluid input and one fluid output.
     * The three entries are the source stone dust / cobblestone / stone to lava recipes.
     */
    public static final GTRecipeType HEAT_LAVA_RECIPES = register(
            new GTRecipeType(id("heat_lava_furnace"), GTRecipeTypes.MULTIBLOCK))
            .setMaxIOSize(1, 0, 0, 1)
            .setSound(GTSoundEntries.FIRE);

    /**
     * Heat evaporation map: at most two item inputs, four chanced item outputs, one fluid input
     * and one fluid output, matching the 1.9 {@code evaporation_pool} map.
     */
    public static final GTRecipeType HEAT_EVAPORATION_RECIPES = register(
            new GTRecipeType(id("heat_evaporation"), GTRecipeTypes.MULTIBLOCK))
            .setMaxIOSize(2, 4, 1, 1)
            .setSound(GTSoundEntries.CHEMICAL);

    /**
     * Electrical steam lava map: one item input, no item output, no fluid input and one fluid
     * output. It carries the forced 1 EU/t of the source builder and no HU/t and no temperature.
     */
    public static final GTRecipeType STEAM_LAVA_RECIPES = register(
            new GTRecipeType(id("steam_lava_furnace"), GTRecipeTypes.MULTIBLOCK))
            .setMaxIOSize(1, 0, 0, 1)
            .setSound(GTSoundEntries.FIRE);

    private EvaporationLavaRecipes() {}

    /** Called from the GT recipe type event; static initialization registers the three maps once. */
    public static void init() {
        // Static initialization of the three maps registers the types while the registry event is
        // open.
    }

    public static void addRecipes(Consumer<FinishedRecipe> provider) {
        addHeatLavaRecipes(provider);
        addEvaporationRecipes(provider);
        addSteamLavaRecipes(provider);
        addBedRecipes(provider);
    }

    /**
     * The two source evaporation-bed recipes. The shaped recipe is {@code " S " / "IDI" / " S "}
     * with one dirt in the centre, two stone dust above and below and two silicon dioxide dust on
     * the sides. The mixer recipe is one dirt plus two stone dust plus two silicon dioxide dust
     * with circuit 5, 7 EU/t for 200 ticks.
     */
    private static void addBedRecipes(Consumer<FinishedRecipe> provider) {
        VanillaRecipeHelper.addShapedRecipe(provider, id("evaporation_bed_dirt"),
                EvaporationBlocks.DIRT_EVAPORATION_BED.asStack(),
                " S ", "IDI", " S ",
                'D', new ItemStack(Items.DIRT),
                'I', material(TagPrefix.dust, GTMaterials.SiliconDioxide),
                'S', material(TagPrefix.dust, GTMaterials.Stone));

        GTRecipeTypes.MIXER_RECIPES.recipeBuilder(id("evaporation_bed_dirt_mixer"))
                .inputItems(Items.DIRT)
                .inputItems(dust, GTMaterials.Stone, 2)
                .inputItems(dust, GTMaterials.SiliconDioxide, 2)
                .circuitMeta(5)
                .outputItems(EvaporationBlocks.DIRT_EVAPORATION_BED.asStack())
                .duration(200).EUt(7)
                .save(provider);
    }

    /** Material-form ingredient or its item when the form has no tag. */
    private static Ingredient material(TagPrefix prefix, Material material) {
        TagKey<Item> tag = ChemicalHelper.getTag(prefix, material);
        return tag != null ? Ingredient.of(tag) : Ingredient.of(ChemicalHelper.get(prefix, material));
    }

    /** The three native HU lava recipes, 10 HU/t at 473 K, source durations verbatim. */
    private static void addHeatLavaRecipes(Consumer<FinishedRecipe> provider) {
        // 1 stone dust -> 1000 mB lava, 1000 ticks.
        NativeHeatRecipes.heat(HEAT_LAVA_RECIPES.recipeBuilder(id("stone_dust_to_lava")), 1000, 10L, 473)
                .inputItems(dust, GTMaterials.Stone)
                .outputFluids(GTMaterials.Lava.getFluid(1000))
                .save(provider);

        // 1 cobblestone -> 1000 mB lava, 1200 ticks. The 1.9 ore dictionary name stoneCobble has no
        // unambiguous modern material tag, so the vanilla item is the accepted adapter.
        NativeHeatRecipes.heat(HEAT_LAVA_RECIPES.recipeBuilder(id("cobblestone_to_lava")), 1200, 10L, 473)
                .inputItems(Items.COBBLESTONE)
                .outputFluids(GTMaterials.Lava.getFluid(1000))
                .save(provider);

        // 1 stone -> 1000 mB lava, 1200 ticks. Same adapter for the source stoneSmooth name.
        NativeHeatRecipes.heat(HEAT_LAVA_RECIPES.recipeBuilder(id("stone_to_lava")), 1200, 10L, 473)
                .inputItems(Items.STONE)
                .outputFluids(GTMaterials.Lava.getFluid(1000))
                .save(provider);
    }

    /**
     * The single evaporation entry: 2000 mB salt water -> four independent chanced salt dust,
     * each 5000/10000 plus 500/10000 tier boost, 200 ticks, 30 HU/t at 573 K. The source ran this
     * on the heat builder's forced 1 EU/t placeholder; no EU is written here.
     */
    private static void addEvaporationRecipes(Consumer<FinishedRecipe> provider) {
        NativeHeatRecipes.heat(HEAT_EVAPORATION_RECIPES.recipeBuilder(id("salt_water_to_salt")),
                200, 30L, 573)
                .inputFluids(GTMaterials.SaltWater.getFluid(2000))
                .chancedOutput(dust, GTMaterials.Salt, 5000, 500)
                .chancedOutput(dust, GTMaterials.Salt, 5000, 500)
                .chancedOutput(dust, GTMaterials.Salt, 5000, 500)
                .chancedOutput(dust, GTMaterials.Salt, 5000, 500)
                .save(provider);
    }

    /**
     * The electrical mirror of the three lava recipes. Each carries the forced 1 EU/t of the 1.9
     * builder, no HU and no temperature; the shared steam modifier makes them 1500/1800 ticks at
     * 2 EU/t. IDs are prefixed so they cannot collide with the native heat map.
     */
    private static void addSteamLavaRecipes(Consumer<FinishedRecipe> provider) {
        STEAM_LAVA_RECIPES.recipeBuilder(id("steam_stone_dust_to_lava"))
                .duration(1000).EUt(1)
                .inputItems(dust, GTMaterials.Stone)
                .outputFluids(GTMaterials.Lava.getFluid(1000))
                .save(provider);

        STEAM_LAVA_RECIPES.recipeBuilder(id("steam_cobblestone_to_lava"))
                .duration(1200).EUt(1)
                .inputItems(Items.COBBLESTONE)
                .outputFluids(GTMaterials.Lava.getFluid(1000))
                .save(provider);

        STEAM_LAVA_RECIPES.recipeBuilder(id("steam_stone_to_lava"))
                .duration(1200).EUt(1)
                .inputItems(Items.STONE)
                .outputFluids(GTMaterials.Lava.getFluid(1000))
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
