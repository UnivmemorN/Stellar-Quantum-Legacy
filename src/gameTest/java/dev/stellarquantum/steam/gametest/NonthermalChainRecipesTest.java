package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.machines.GTMultiMachines;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.PrimitiveLignite;
import dev.stellarquantum.steam.SteamFermentationMaterials;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;

/**
 * Checks the non-thermal phase 1 port through the loaded recipe manager.
 *
 * <p>The real GTM pyrolyse oven needs a heated multiblock and the fermentation machine arrives in a
 * later work order, so this test verifies the registered native recipes, their circuit selectors and
 * complete item/fluid products instead of running either machine.
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NonthermalChainRecipesTest {

    @GameTest(template = "empty")
    public static void lignitePyrolyseRecipesKeepUpstreamValues(GameTestHelper helper) {
        helper.assertTrue(Arrays.asList(GTMultiMachines.PYROLYSE_OVEN.getRecipeTypes())
                        .contains(GTRecipeTypes.PYROLYSE_RECIPES),
                "GTM's pyrolyse oven must remain the native consumer of gtceu:pyrolyse_oven recipes");

        assertPyrolyse(helper, new PyrolyseCase("lignite_to_coke_creosote", TagPrefix.gem, 16, TagPrefix.gem, 16,
                1, null, GTMaterials.Creosote, 6400, 640, 64));
        assertPyrolyse(helper, new PyrolyseCase("lignite_to_coke_creosote_nitrogen", TagPrefix.gem, 16,
                TagPrefix.gem, 16, 2, GTMaterials.Nitrogen.getFluid(1000), GTMaterials.Creosote, 6400, 320, 96));
        assertPyrolyse(helper, new PyrolyseCase("lignite_block_to_coke_creosote", TagPrefix.block, 8,
                TagPrefix.block, 8, 1, null, GTMaterials.Creosote, 25600, 2560, 64));
        assertPyrolyse(helper, new PyrolyseCase("lignite_to_coal_gas", TagPrefix.gem, 16, TagPrefix.gem, 16,
                22, GTMaterials.Steam.getFluid(1000), GTMaterials.CoalGas, 4000, 320, 96));
        assertPyrolyse(helper, new PyrolyseCase("lignite_block_to_coal_gas", TagPrefix.block, 8,
                TagPrefix.block, 8, 22, GTMaterials.Steam.getFluid(4000), GTMaterials.CoalGas, 16000, 1280, 96));

        // The port must add its own IDs without disabling or rebalancing GTM's stock coal recipes.
        assertStockCoalPyrolyse(helper);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void stillageFermentsBackIntoBiomass(GameTestHelper helper) {
        helper.assertTrue(SteamFermentationMaterials.STILLAGE != null &&
                        SteamFermentationMaterials.STILLAGE.getResourceLocation()
                                .equals(id("stillage")),
                "Stillage must be registered under the mod namespace");
        helper.assertTrue(!SteamFermentationMaterials.STILLAGE.getFluid(1).isEmpty(),
                "Stillage must expose a fluid");

        var id = id("fermenter/stillage_to_fermented_biomass");
        var loaded = helper.getLevel().getRecipeManager().byKey(id).orElse(null);
        helper.assertTrue(loaded instanceof GTRecipe r && r.getType() == GTRecipeTypes.FERMENTING_RECIPES,
                "Missing native fermenting recipe " + id);
        var recipe = (GTRecipe) loaded;
        helper.assertTrue(recipe.duration == 40 && recipe.getInputEUt().getTotalEU() == 2,
                id + " must take 40 ticks at 2 EU/t, got " + recipe.duration + " ticks at "
                        + recipe.getInputEUt().getTotalEU() + " EU/t");

        var fluidInputs = RecipeHelper.getInputContents(recipe, FluidRecipeCapability.CAP);
        helper.assertTrue(fluidInputs.size() == 1 &&
                        fluidInputs.get(0).test(SteamFermentationMaterials.STILLAGE.getFluid(100)) &&
                        fluidInputs.get(0).getAmount() == 100,
                id + " must consume exactly 100 mB stillage");
        var fluidOutputs = RecipeHelper.getOutputContents(recipe, FluidRecipeCapability.CAP);
        helper.assertTrue(fluidOutputs.size() == 1 &&
                        fluidOutputs.get(0).test(GTMaterials.FermentedBiomass.getFluid(100)) &&
                        fluidOutputs.get(0).getAmount() == 100,
                id + " must produce exactly 100 mB fermented biomass");
        helper.assertTrue(RecipeHelper.getInputContents(recipe, ItemRecipeCapability.CAP).isEmpty() &&
                        RecipeHelper.getOutputContents(recipe, ItemRecipeCapability.CAP).isEmpty(),
                id + " must stay a fluid-only fermentation");
        helper.succeed();
    }

    private static void assertPyrolyse(GameTestHelper helper, PyrolyseCase testCase) {
        var id = id("pyrolyse_oven/" + testCase.path());
        var loaded = helper.getLevel().getRecipeManager().byKey(id).orElse(null);
        helper.assertTrue(loaded instanceof GTRecipe r && r.getType() == GTRecipeTypes.PYROLYSE_RECIPES,
                "Missing native pyrolyse recipe " + id);
        var recipe = (GTRecipe) loaded;

        helper.assertTrue(recipe.duration == testCase.duration() &&
                        recipe.getInputEUt().getTotalEU() == testCase.eut(),
                id + " must run " + testCase.duration() + " ticks at " + testCase.eut() + " EU/t, got "
                        + recipe.duration + " ticks at " + recipe.getInputEUt().getTotalEU() + " EU/t");

        var itemInputs = RecipeHelper.getInputContents(recipe, ItemRecipeCapability.CAP);
        var feed = itemInputs.stream().filter(ingredient -> !isCircuit(ingredient)).toList();
        var circuits = itemInputs.stream().filter(NonthermalChainRecipesTest::isCircuit).toList();
        helper.assertTrue(feed.size() == 1 && circuits.size() == 1,
                id + " must have one lignite feed and one programmed circuit, got "
                        + itemInputs.size() + " item inputs");
        var feedStack = feed.get(0).getItems()[0];
        helper.assertTrue(feedStack.is(ChemicalHelper.get(testCase.feed(), PrimitiveLignite.LIGNITE).getItem()) &&
                        feedStack.getCount() == testCase.feedCount(),
                id + " must consume " + testCase.feedCount() + " " + testCase.feed().name + " lignite");
        helper.assertTrue(IntCircuitBehaviour.getCircuitConfiguration(circuits.get(0).getItems()[0]) ==
                        testCase.circuit(),
                id + " must select circuit " + testCase.circuit());

        var fluidInputs = RecipeHelper.getInputContents(recipe, FluidRecipeCapability.CAP);
        if (testCase.sweep() == null) {
            helper.assertTrue(fluidInputs.isEmpty(), id + " must not require a sweep gas");
        } else {
            helper.assertTrue(fluidInputs.size() == 1 && fluidInputs.get(0).test(testCase.sweep()) &&
                            fluidInputs.get(0).getAmount() == testCase.sweep().getAmount(),
                    id + " must consume " + testCase.sweep().getAmount() + " mB of its sweep gas");
        }

        var itemOutputs = RecipeHelper.getOutputContents(recipe, ItemRecipeCapability.CAP);
        helper.assertTrue(itemOutputs.size() == 1,
                id + " must have exactly one item product, got " + itemOutputs.size());
        var productStack = itemOutputs.get(0).getItems()[0];
        helper.assertTrue(productStack.is(ChemicalHelper.get(testCase.product(), GTMaterials.Coke).getItem()) &&
                        productStack.getCount() == testCase.productCount(),
                id + " must produce " + testCase.productCount() + " " + testCase.product().name + " coke");

        var fluidOutputs = RecipeHelper.getOutputContents(recipe, FluidRecipeCapability.CAP);
        helper.assertTrue(fluidOutputs.size() == 1 &&
                        fluidOutputs.get(0).test(testCase.fluidProduct().getFluid(testCase.fluidAmount())) &&
                        fluidOutputs.get(0).getAmount() == testCase.fluidAmount(),
                id + " must produce " + testCase.fluidAmount() + " mB "
                        + testCase.fluidProduct().getResourceLocation().getPath());
    }

    private static void assertStockCoalPyrolyse(GameTestHelper helper) {
        var id = ResourceLocation.fromNamespaceAndPath("gtceu", "pyrolyse_oven/coal_to_coke_creosote");
        var loaded = helper.getLevel().getRecipeManager().byKey(id).orElse(null);
        helper.assertTrue(loaded instanceof GTRecipe recipe && recipe.getType() == GTRecipeTypes.PYROLYSE_RECIPES &&
                        recipe.duration == 640 && recipe.getInputEUt().getTotalEU() == 64,
                "GTM's stock coal pyrolyse recipe must stay at 640 ticks and 64 EU/t");
        var creosote = RecipeHelper.getOutputContents((GTRecipe) loaded, FluidRecipeCapability.CAP);
        helper.assertTrue(creosote.size() == 1 &&
                        creosote.get(0).test(GTMaterials.Creosote.getFluid(8000)) &&
                        creosote.get(0).getAmount() == 8000,
                "GTM's stock coal pyrolyse recipe must keep its 8000 mB creosote output");
    }

    private static boolean isCircuit(Ingredient ingredient) {
        var stacks = ingredient.getItems();
        return stacks.length == 1 && IntCircuitBehaviour.isIntegratedCircuit(stacks[0]);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }

    private record PyrolyseCase(String path, TagPrefix feed, int feedCount, TagPrefix product, int productCount,
                                int circuit, FluidStack sweep, Material fluidProduct, int fluidAmount,
                                int duration, int eut) {}
}
