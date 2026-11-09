package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.GTRecipes;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamRubberMaterials;
import dev.stellarquantum.steam.UlvMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Pins the server-side recipe-list contract of the rubber recycling suppression.
 *
 * <p>GTM's generated extractor recycling page turns
 * {@code stellar_quantum_steam:latex_dust} into latex fluid and
 * {@code stellar_quantum_steam:resin_dust} into resin fluid. Those two pages bypass the
 * forward steam chain, so {@code GTSteamAddon} removes exactly those ids through GTM's own
 * addon removal hook. The checks below run against the actually loaded {@code RecipeManager}
 * (the result of GTM's data-pack removal pass, which a full reload re-reads) and assert the
 * removal set was populated for this load, while the intended forward production recipe and
 * neighbouring unmodified GTM extractor pages remain usable. The client-side full reload list
 * is pinned by {@code EmiClientTest}.</p>
 */
@GameTestHolder("stellar_quantum_steam")
@PrefixGameTestTemplate(false)
public final class RubberRecyclingSuppressionTest {
    private static final ResourceLocation EXTRACT_LATEX_DUST =
            GTCEu.id("extractor/extract_latex_dust");
    private static final ResourceLocation EXTRACT_RESIN_DUST =
            GTCEu.id("extractor/extract_resin_dust");
    private static final ResourceLocation FORWARD_LATEX =
            ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "extractor/rubber/sticky_resin_to_latex");
    private static final ResourceLocation ANALOGOUS_DUST_RECYCLING =
            GTCEu.id("extractor/extract_polyethylene_dust");
    private static final ResourceLocation ANALOGOUS_GT_EXTRACTION =
            GTCEu.id("extractor/extract_coke_oven_bricks");

    private RubberRecyclingSuppressionTest() {}

    @GameTest(template = "empty")
    public static void suppressesBothDustToFluidRecyclingRecipes(GameTestHelper helper) {
        var manager = helper.getLevel().getRecipeManager();
        for (ResourceLocation suppressed : List.of(EXTRACT_LATEX_DUST, EXTRACT_RESIN_DUST)) {
            helper.assertTrue(GTRecipes.RECIPE_FILTERS.contains(suppressed),
                    "GTM's removal set must contain " + suppressed
                            + "; the addon removal hook did not run for this load");
            helper.assertTrue(manager.byKey(suppressed).isEmpty(),
                    "The suppressed recipe is still in the actual RecipeManager: " + suppressed);
            for (GTRecipe recipe : manager.getAllRecipesFor(GTRecipeTypes.EXTRACTOR_RECIPES)) {
                helper.assertFalse(suppressed.equals(recipe.getId()),
                        "The suppressed recipe is still registered in the extractor map: " + suppressed);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void keepsForwardProductionAndNearbyAnalogueRecipes(GameTestHelper helper) {
        var manager = helper.getLevel().getRecipeManager();

        GTRecipe forward = (GTRecipe) manager.byKey(FORWARD_LATEX)
                .orElseThrow(() -> new AssertionError("Missing forward production recipe " + FORWARD_LATEX));
        helper.assertTrue(forward.getType() == GTRecipeTypes.EXTRACTOR_RECIPES,
                FORWARD_LATEX + " must stay in GTM's extractor type, found " + forward.getType());
        List<Content> forwardInputs = forward.getInputContents(ItemRecipeCapability.CAP);
        helper.assertTrue(forwardInputs.size() == 1 &&
                        ItemRecipeCapability.CAP.of(forwardInputs.get(0).getContent())
                                .test(new ItemStack(GTItems.STICKY_RESIN.get())),
                "The forward recipe must still consume sticky resin, found " + forwardInputs);
        helper.assertTrue(forward.getOutputContents(ItemRecipeCapability.CAP).isEmpty(),
                "The forward recipe must stay a pure latex-fluid extraction, found item outputs");

        GTRecipe analogous = (GTRecipe) manager.byKey(ANALOGOUS_DUST_RECYCLING)
                .orElseThrow(() -> new AssertionError(
                        "The analogous GTM dust recycling page disappeared: " + ANALOGOUS_DUST_RECYCLING));
        helper.assertTrue(analogous.getType() == GTRecipeTypes.EXTRACTOR_RECIPES,
                ANALOGOUS_DUST_RECYCLING + " must stay in GTM's extractor type");
        ItemStack polyethyleneDust = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Polyethylene);
        helper.assertFalse(polyethyleneDust.isEmpty(),
                "The analogous recycling page needs its polyethylene dust input to exist");
        List<Content> analogousInputs = analogous.getInputContents(ItemRecipeCapability.CAP);
        helper.assertTrue(analogousInputs.size() == 1 &&
                        ItemRecipeCapability.CAP.of(analogousInputs.get(0).getContent()).test(polyethyleneDust),
                "The neighbouring auto-generated recycling page must be untouched, found " + analogousInputs);

        helper.assertTrue(manager.byKey(ANALOGOUS_GT_EXTRACTION).isPresent(),
                "The nearby GTM extractor page " + ANALOGOUS_GT_EXTRACTION + " must remain loaded");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void forwardRubberProcessingStillRunsInTheUlvExtractor(GameTestHelper helper) {
        MachineDefinition definition = UlvMachines.DEFINITIONS.stream()
                .filter(candidate -> candidate.getId().getPath().equals("ulv_extractor"))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing ulv_extractor"));
        helper.assertTrue(definition.getRecipeOutputLimits().isEmpty(),
                "The ULV extractor must keep GTM's untrimmed output behavior, found "
                        + definition.getRecipeOutputLimits());

        helper.setBlock(new BlockPos(0, 1, 0), definition.getBlock());
        MetaMachine placed = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(new BlockPos(0, 1, 0)));
        helper.assertTrue(placed instanceof SimpleTieredMachine,
                "Expected a real ULV extractor, found " + placed);
        SimpleTieredMachine machine = (SimpleTieredMachine) placed;
        machine.energyContainer.setEnergyStored(512);

        Item stickyResin = GTItems.STICKY_RESIN.get();
        helper.startSequence()
                .thenExecute(() -> helper.assertTrue(machine.importItems.insertItem(0,
                                new ItemStack(stickyResin), false).isEmpty(),
                        "The real ULV extractor must accept sticky resin"))
                .thenWaitUntil(() -> helper.assertTrue(machine.getRecipeLogic().isWorking(),
                        "Waiting for the real ULV extractor to start " + FORWARD_LATEX))
                .thenExecute(() -> {
                    GTRecipe working = machine.getRecipeLogic().getLastRecipe();
                    helper.assertTrue(working != null && FORWARD_LATEX.equals(working.getId()),
                            "The ULV extractor must run the forward latex recipe, found "
                                    + (working == null ? "none" : working.getId()));
                    helper.assertTrue(working.duration == 150,
                            "The forward latex recipe must keep its 150-tick duration, found "
                                    + working.duration);
                })
                .thenWaitUntil(() -> helper.assertTrue(!machine.getRecipeLogic().isWorking(),
                        "Waiting for the real ULV extractor to finish " + FORWARD_LATEX))
                .thenExecute(() -> {
                    FluidStack latex = machine.exportFluids.getFluidInTank(0);
                    helper.assertTrue(latex.getAmount() == 600 && latex.isFluidEqual(
                                    SteamRubberMaterials.LATEX.getFluid(1)),
                            "The forward chain must still make 600 mB latex, found " + latex);
                    helper.assertTrue(machine.importItems.getStackInSlot(0).isEmpty(),
                            "The forward batch must consume the sticky resin, found "
                                    + machine.importItems.getStackInSlot(0));
                    helper.assertTrue(machine.energyContainer.getEnergyStored() == 512 - 2L * 150,
                            "The ULV extractor must spend exactly 300 EU, found "
                                    + (512 - machine.energyContainer.getEnergyStored()));
                })
                .thenSucceed();
    }
}
