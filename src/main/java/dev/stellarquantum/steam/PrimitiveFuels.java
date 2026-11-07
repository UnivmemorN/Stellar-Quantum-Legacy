package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.tterrag.registrate.util.entry.ItemEntry;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ItemLike;

import java.util.function.Consumer;

public final class PrimitiveFuels {
    public static final ItemEntry<Item> CACTUS_CHARCOAL = fuel("cactus_charcoal", 1800);
    public static final ItemEntry<Item> CACTUS_COAL = fuel("cactus_coal", 2400);
    public static final ItemEntry<Item> SUGAR_CHARCOAL = fuel("sugar_charcoal", 1600);
    public static final ItemEntry<Item> SUGAR_COAL = fuel("sugar_coal", 2000);

    private PrimitiveFuels() {}

    static void init() {}

    private static ItemEntry<Item> fuel(String name, int burnTime) {
        return GTSteamModern.REGISTRATE.<Item>item(name, properties -> new Item(properties) {
            @Override
            public int getBurnTime(ItemStack stack, RecipeType<?> recipeType) {
                return burnTime;
            }
        }).register();
    }

    static void addRecipes(Consumer<FinishedRecipe> provider) {
        plantCoke(provider, Items.CACTUS, CACTUS_CHARCOAL, 500);
        plantCoke(provider, CACTUS_CHARCOAL.get(), CACTUS_COAL, 500);
        plantCoke(provider, Items.SUGAR_CANE, SUGAR_CHARCOAL, 600);
        plantCoke(provider, SUGAR_CHARCOAL.get(), SUGAR_COAL, 600);
        GTRecipeTypes.COKE_OVEN_RECIPES.recipeBuilder(id("calcite_to_quicklime"))
                .inputItems(TagPrefix.dust, GTMaterials.Calcite, 5)
                .outputItems(TagPrefix.dust, GTMaterials.Quicklime, 2)
                .outputFluids(GTMaterials.CarbonDioxide.getFluid(1000)).duration(200).save(provider);
        for (var form : new TagPrefix[]{TagPrefix.gem, TagPrefix.block}) {
            boolean block = form == TagPrefix.block;
            GTRecipeTypes.COKE_OVEN_RECIPES.recipeBuilder(id(block ? "lignite_block_to_coke" : "lignite_to_coke"))
                    .inputItems(form, PrimitiveLignite.LIGNITE).outputItems(form, GTMaterials.Coke)
                    .outputFluids(GTMaterials.Creosote.getFluid(block ? 3600 : 400))
                    .duration(block ? 8100 : 900).save(provider);
        }
        plantSteel(provider, CACTUS_CHARCOAL, 2.25);
        plantSteel(provider, CACTUS_COAL, 1.25);
        plantSteel(provider, SUGAR_CHARCOAL, 2.25);
        plantSteel(provider, SUGAR_COAL, 1.25);
        for (var form : new TagPrefix[]{TagPrefix.dust, TagPrefix.gem, TagPrefix.block}) {
            boolean block = form == TagPrefix.block;
            var steel = block ? TagPrefix.block : TagPrefix.ingot;
            GTRecipeTypes.PRIMITIVE_BLAST_FURNACE_RECIPES.recipeBuilder(id("steel_from_lignite_" + form.name))
                    .inputItems(steel, GTMaterials.WroughtIron)
                    .inputItems(form, PrimitiveLignite.LIGNITE, block ? 1 : 2)
                    .outputItems(steel, GTMaterials.Steel)
                    .outputItems(block ? TagPrefix.dust : TagPrefix.dustTiny, GTMaterials.Ash, block ? 1 : 2)
                    .duration(block ? 36000 : 4500).save(provider);
        }
    }

    private static void plantCoke(Consumer<FinishedRecipe> provider, ItemLike input, ItemEntry<Item> product, int ticks) {
        GTRecipeTypes.COKE_OVEN_RECIPES.recipeBuilder(product.getId())
                .inputItems(input).outputItems(product.get())
                .outputFluids(GTMaterials.Creosote.getFluid(30)).duration(ticks).save(provider);
    }

    private static void plantSteel(Consumer<FinishedRecipe> provider, ItemEntry<Item> fuel, double timeFactor) {
        for (var form : new TagPrefix[]{TagPrefix.ingot, TagPrefix.block}) {
            boolean block = form == TagPrefix.block;
            GTRecipeTypes.PRIMITIVE_BLAST_FURNACE_RECIPES.recipeBuilder(
                            id("steel_" + form.name + "_from_" + fuel.getId().getPath()))
                    .inputItems(form, GTMaterials.WroughtIron).inputItems(fuel.get(), block ? 18 : 2)
                    .outputItems(form, GTMaterials.Steel)
                    .outputItems(block ? TagPrefix.dust : TagPrefix.dustTiny, GTMaterials.Ash, block ? 1 : 2)
                    .duration((int) ((block ? 14400 : 1800) * timeFactor)).save(provider);
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
