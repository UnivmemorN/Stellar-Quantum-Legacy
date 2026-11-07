package dev.stellarquantum.steam;

import com.google.common.collect.Iterators;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeCapabilityHolder;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.GTSoundEntries;
import com.gregtechceu.gtceu.utils.GTUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fluids.FluidStack;

import java.util.Iterator;
import java.util.function.Consumer;
import java.util.function.Predicate;

public final class KilnRecipes {
    public static final GTRecipeType ALLOY_KILN = register(new AlloyKilnRecipeType())
            .setMaxIOSize(2, 2, 1, 0).setSound(GTSoundEntries.FIRE);
    public static final GTRecipeType BRICK_KILN = register(new GTRecipeType(id("brick_kiln"), GTRecipeTypes.MULTIBLOCK))
            .setMaxIOSize(2, 2, 0, 0).setSound(GTSoundEntries.FIRE);

    private KilnRecipes() {}

    public static void init() {
        // Called while the GT recipe type and category registries are open.
    }

    private static GTRecipeType register(GTRecipeType type) {
        GTRegistries.register(BuiltInRegistries.RECIPE_TYPE, type.registryName, type);
        GTRegistries.register(BuiltInRegistries.RECIPE_SERIALIZER, type.registryName, new GTRecipeSerializer());
        GTRegistries.RECIPE_TYPES.register(type.registryName, type);
        return type;
    }

    public static void addRecipes(Consumer<FinishedRecipe> provider) {
        fireBricks(provider, "bricks", Items.CLAY_BALL, Items.BRICK);
        fireBricks(provider, "coke_oven_bricks", GTItems.COMPRESSED_COKE_CLAY.get(), GTItems.COKE_OVEN_BRICK.get());
        fireBricks(provider, "firebricks", GTItems.COMPRESSED_FIRECLAY.get(), GTItems.FIRECLAY_BRICK.get());
    }

    private static void fireBricks(Consumer<FinishedRecipe> provider, String path, ItemLike raw, ItemLike fired) {
        BRICK_KILN.recipeBuilder(id(path + "_from_charcoal"))
                .inputItems(TagPrefix.gem, GTMaterials.Charcoal).inputItems(raw.asItem(), 16)
                .outputItems(fired.asItem(), 16).duration(100).save(provider);
        BRICK_KILN.recipeBuilder(id(path + "_from_coal"))
                .inputItems(TagPrefix.gem, GTMaterials.Coal).inputItems(raw.asItem(), 16)
                .outputItems(fired.asItem(), 16).duration(150).save(provider);
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, name);
    }

    static ResourceLocation sourceId(GTRecipe recipe) {
        return recipe.data.contains("alloy_smelter_source") ?
                ResourceLocation.parse(recipe.data.getString("alloy_smelter_source")) : recipe.getId();
    }

    private static final class AlloyKilnRecipeType extends GTRecipeType {
        AlloyKilnRecipeType() {
            super(id("alloy_kiln"), GTRecipeTypes.MULTIBLOCK);
        }

        // Search the reloaded alloy smelter index, including recipes supplied by other packs and addons.
        @Override
        public Iterator<GTRecipe> searchRecipe(IRecipeCapabilityHolder holder, Predicate<GTRecipe> canHandle) {
            var sources = GTRecipeTypes.ALLOY_SMELTER_RECIPES.searchRecipe(holder, this::canConvert);
            return Iterators.concat(super.searchRecipe(holder, canHandle),
                    Iterators.filter(Iterators.transform(sources, this::fromAlloySmelter), canHandle::test));
        }

        @Override
        @OnlyIn(Dist.CLIENT)
        public void buildRepresentativeRecipes() {
            super.buildRepresentativeRecipes();
            var displays = getCategoryMap().get(getCategory());
            if (displays != null) displays.removeIf(recipe -> recipe.data.contains("alloy_smelter_source"));
            var connection = Minecraft.getInstance().getConnection();
            if (connection == null) return;
            for (var recipe : connection.getRecipeManager().getAllRecipesFor(GTRecipeTypes.ALLOY_SMELTER_RECIPES)) {
                if (canConvert(recipe)) addToMainCategory(fromAlloySmelter(recipe));
            }
        }

        private boolean canConvert(GTRecipe recipe) {
            return recipe.getInputEUt().getTotalEU() <= 128 && recipe.inputs.size() == 1 &&
                    recipe.inputs.containsKey(ItemRecipeCapability.CAP) && recipe.outputs.size() == 1 &&
                    recipe.outputs.containsKey(ItemRecipeCapability.CAP);
        }

        private GTRecipe fromAlloySmelter(GTRecipe source) {
            var sourceId = source.getId();
            int tier = GTUtil.getTierByVoltage(source.getInputEUt().getTotalEU()) + 1;
            int lava = (int) Math.max(1, (long) tier * source.duration / 80);
            var kiln = recipeBuilder(sourceId).inputFluids(new FluidStack(Fluids.LAVA, lava))
                    .duration(Math.max(1, source.duration / 20)).buildRawRecipe();
            // Synthetic EMI recipes have a leading slash and retain the source namespace.
            kiln.id = id("/alloy_kiln/" + sourceId.getNamespace() + "/" + sourceId.getPath());
            kiln.data.putString("alloy_smelter_source", sourceId.toString());
            kiln.inputs.putAll(source.inputs);
            kiln.outputs.putAll(source.outputs);
            kiln.inputChanceLogics.putAll(source.inputChanceLogics);
            kiln.outputChanceLogics.putAll(source.outputChanceLogics);
            kiln.conditions.addAll(source.conditions);
            return kiln;
        }
    }
}
