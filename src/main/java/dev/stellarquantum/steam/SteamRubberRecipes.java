package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.GTSoundEntries;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.FluidStack;

import java.util.Arrays;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static com.gregtechceu.gtceu.api.capability.recipe.IO.IN;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.ingot;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.rod;
import static dev.stellarquantum.steam.SteamRubberMaterials.LATEX;
import static dev.stellarquantum.steam.SteamRubberMaterials.RAW_RUBBER_PRECIPITATE;
import static dev.stellarquantum.steam.SteamRubberMaterials.RAW_RUBBER_WHEY;
import static dev.stellarquantum.steam.SteamRubberMaterials.RESIN;
import static dev.stellarquantum.steam.SteamRubberMaterials.RUBBER_PULP;

/**
 * The non-thermal half of GTSteam's rubber and resin chains. Heat-dependent recipes stay in the
 * second stage. These entries are additive; GTM's own rubber processing stays in place, and the
 * addon only removes the native duplicate-input entries this class replaces plus the two reverse
 * dust-to-fluid recycling pages that would bypass the forward chain.
 */
public final class SteamRubberRecipes {
    public static final GTRecipeType COAGULATION_RECIPES = register(
            new GTRecipeType(id("coagulation"), GTRecipeTypes.MULTIBLOCK))
            .setMaxIOSize(3, 3, 3, 3)
            .setSound(GTSoundEntries.FIRE);
    public static final GTRecipeType SAP_COLLECTOR_RECIPES = register(
            new GTRecipeType(id("sap_collector"), GTRecipeTypes.ELECTRIC))
            .setMaxIOSize(1, 2, 1, 2)
            .setEUIO(IN)
            .setSound(GTSoundEntries.DRILL_TOOL);

    private static final Block[] VANILLA_LOG_BLOCKS = {
            Blocks.OAK_LOG, Blocks.SPRUCE_LOG, Blocks.BIRCH_LOG, Blocks.JUNGLE_LOG
    };
    private static final Block[] VANILLA_LOG_BLOCKS_2 = {
            Blocks.ACACIA_LOG, Blocks.DARK_OAK_LOG
    };

    private SteamRubberRecipes() {}

    public static void init() {
        // Called while the GT recipe type and category registries are open.
    }

    public static void addRecipes(Consumer<FinishedRecipe> provider) {
        addCoagulationRecipes(provider);
        addSapCollectorRecipes(provider);
        addRubberProcessingRecipes(provider);
    }

    private static void addCoagulationRecipes(Consumer<FinishedRecipe> provider) {
        // Sticky resin + trona -> raw rubber pulp.
        COAGULATION_RECIPES.recipeBuilder(id("rubber/sticky_resin_to_pulp")).duration(200)
                .inputItems(GTItems.STICKY_RESIN.asStack())
                .inputItems(dust, GTMaterials.Trona)
                .inputFluids(GTMaterials.Water.getFluid(1000))
                .outputFluids(RUBBER_PULP.getFluid(1000))
                .save(provider);

        // Raw rubber pulp + salt -> whey and precipitate. The iron rod is a catalyst.
        COAGULATION_RECIPES.recipeBuilder(id("rubber/pulp_to_whey")).duration(400)
                .inputFluids(RUBBER_PULP.getFluid(1000))
                .inputItems(dust, GTMaterials.Salt, 2)
                .notConsumable(rod, GTMaterials.Iron)
                .outputFluids(RAW_RUBBER_WHEY.getFluid(1000))
                .outputItems(ingot, RAW_RUBBER_PRECIPITATE)
                .save(provider);

        // Latex -> latex dust, with a non-consumed acid and iron rod.
        COAGULATION_RECIPES.recipeBuilder(id("rubber/latex_to_dust_sulfuric")).duration(100)
                .notConsumable(rod, GTMaterials.Iron)
                .notConsumableFluid(GTMaterials.SulfuricAcid.getFluid(200))
                .inputFluids(LATEX.getFluid(1000))
                .outputItems(dust, LATEX)
                .save(provider);
        COAGULATION_RECIPES.recipeBuilder(id("rubber/latex_to_dust_acetic")).duration(20)
                .notConsumable(rod, GTMaterials.Iron)
                .notConsumableFluid(GTMaterials.AceticAcid.getFluid(200))
                .inputFluids(LATEX.getFluid(1000))
                .outputItems(dust, LATEX)
                .save(provider);

        // Resin -> resin dust, with a non-consumed acid and iron rod.
        COAGULATION_RECIPES.recipeBuilder(id("rubber/resin_to_dust_sulfuric")).duration(100)
                .notConsumable(rod, GTMaterials.Iron)
                .notConsumableFluid(GTMaterials.SulfuricAcid.getFluid(200))
                .inputFluids(RESIN.getFluid(1000))
                .outputItems(dust, RESIN)
                .save(provider);
        COAGULATION_RECIPES.recipeBuilder(id("rubber/resin_to_dust_acetic")).duration(20)
                .notConsumable(rod, GTMaterials.Iron)
                .notConsumableFluid(GTMaterials.AceticAcid.getFluid(200))
                .inputFluids(RESIN.getFluid(1000))
                .outputItems(dust, RESIN)
                .save(provider);
    }

    private static void addSapCollectorRecipes(Consumer<FinishedRecipe> provider) {
        // Water + rubber log -> latex.
        targets(SAP_COLLECTOR_RECIPES.recipeBuilder(id("latex_collector/latex")).duration(400).EUt(30),
                GTBlocks.RUBBER_LOG.get())
                .inputFluids(GTMaterials.Water.getFluid(10))
                .outputFluids(LATEX.getFluid(100))
                .save(provider);

        // Distilled water + overworld logs -> resin.
        targets(SAP_COLLECTOR_RECIPES.recipeBuilder(id("latex_collector/resin_water")).duration(400).EUt(30),
                VANILLA_LOG_BLOCKS)
                .inputFluids(GTMaterials.DistilledWater.getFluid(10))
                .outputFluids(RESIN.getFluid(100))
                .save(provider);
        // Lubricant + acacia/dark oak logs -> resin.
        targets(SAP_COLLECTOR_RECIPES.recipeBuilder(id("latex_collector/resin_lubricant")).duration(400).EUt(30),
                VANILLA_LOG_BLOCKS_2)
                .inputFluids(GTMaterials.Lubricant.getFluid(10))
                .outputFluids(RESIN.getFluid(100))
                .save(provider);
    }

    private static void addRubberProcessingRecipes(Consumer<FinishedRecipe> provider) {
        GTRecipeTypes.CENTRIFUGE_RECIPES.recipeBuilder(id("rubber/whey_centrifugation"))
                .duration(200).EUt(30)
                .inputFluids(RAW_RUBBER_WHEY.getFluid(1000))
                .outputFluids(GTMaterials.Glue.getFluid(200))
                .outputFluids(GTMaterials.SaltWater.getFluid(1000))
                .save(provider);

        GTRecipeTypes.MACERATOR_RECIPES.recipeBuilder(id("rubber/precipitate_maceration"))
                .duration(10).EUt(5)
                .inputItems(ingot, RAW_RUBBER_PRECIPITATE)
                .outputItems(dust, GTMaterials.RawRubber, 3)
                .save(provider);

        GTRecipeTypes.CENTRIFUGE_RECIPES.recipeBuilder(id("rubber/sticky_resin_centrifugation"))
                .duration(400).EUt(30)
                .inputItems(GTItems.STICKY_RESIN.asStack())
                .outputItems(dust, GTMaterials.RawRubber, 3)
                .chancedOutput(GTItems.PLANT_BALL.asStack(), 1000, 850)
                .outputFluids(GTMaterials.Glue.getFluid(100))
                .save(provider);

        GTRecipeTypes.CENTRIFUGE_RECIPES.recipeBuilder(id("rubber/rubber_log_centrifugation"))
                .duration(200).EUt(30)
                .inputItems(GTBlocks.RUBBER_LOG.asStack())
                .chancedOutput(GTItems.PLANT_BALL.asStack(), 3750, 900)
                .chancedOutput(dust, GTMaterials.Carbon, 2500, 600)
                .chancedOutput(dust, GTMaterials.Wood, 2500, 700)
                .chancedOutput(LATEX.getFluid(200), 5000, 1200)
                .save(provider);

        GTRecipeTypes.CENTRIFUGE_RECIPES.recipeBuilder(id("rubber/rubber_leaves_centrifugation"))
                .duration(200).EUt(30)
                .inputItems(GTBlocks.RUBBER_LEAVES.asStack())
                .chancedOutput(GTItems.PLANT_BALL.asStack(), 7500, 500)
                .chancedOutput(dust, GTMaterials.Carbon, 5000, 500)
                .chancedOutput(dust, GTMaterials.Wood, 5000, 500)
                .outputFluids(GTMaterials.Methane.getFluid(120))
                .save(provider);

        GTRecipeTypes.EXTRACTOR_RECIPES.recipeBuilder(id("rubber/sticky_resin_to_latex"))
                .duration(150).EUt(2)
                .inputItems(GTItems.STICKY_RESIN.asStack())
                .outputFluids(LATEX.getFluid(600))
                .save(provider);
        GTRecipeTypes.EXTRACTOR_RECIPES.recipeBuilder(id("rubber/rubber_leaves_to_latex"))
                .duration(300).EUt(2)
                .inputItems(GTBlocks.RUBBER_LEAVES.asStack(16))
                .outputFluids(LATEX.getFluid(200))
                .save(provider);
        GTRecipeTypes.EXTRACTOR_RECIPES.recipeBuilder(id("rubber/rubber_log_to_latex"))
                .duration(300).EUt(2)
                .inputItems(GTBlocks.RUBBER_LOG.asStack())
                .outputFluids(LATEX.getFluid(200))
                .save(provider);
        GTRecipeTypes.EXTRACTOR_RECIPES.recipeBuilder(id("rubber/rubber_sapling_to_latex"))
                .duration(300).EUt(2)
                .inputItems(GTBlocks.RUBBER_SAPLING.asStack())
                .outputFluids(LATEX.getFluid(200))
                .save(provider);
        GTRecipeTypes.EXTRACTOR_RECIPES.recipeBuilder(id("rubber/slime_ball_to_latex"))
                .duration(150).EUt(2)
                .inputItems(new ItemStack(Items.SLIME_BALL))
                .outputFluids(LATEX.getFluid(400))
                .save(provider);
    }

    private static GTRecipeBuilder targets(GTRecipeBuilder builder, Block... blocks) {
        builder.data.putString(LatexCollectorMachine.TARGET_BLOCKS, Arrays.stream(blocks)
                .map(block -> BuiltInRegistries.BLOCK.getKey(block).toString())
                .collect(Collectors.joining(",")));
        return builder;
    }

    private static GTRecipeType register(GTRecipeType type) {
        GTRegistries.register(BuiltInRegistries.RECIPE_TYPE, type.registryName, type);
        GTRegistries.register(BuiltInRegistries.RECIPE_SERIALIZER, type.registryName,
                new GTRecipeSerializer());
        GTRegistries.RECIPE_TYPES.register(type.registryName, type);
        return type;
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
