package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The phenolic contract and the active-recipe-manager audit.
 *
 * <p>The first test pins every exact id and law of the five new routes, the one superseded native
 * route and the adjacent valid higher-tier routes. The second test proves from the live recipe
 * manager that the ladder cannot be bypassed: raw coal tar is only a dry-distillation-tower
 * output, resin only comes from the 623 K heat route, the only board routes are the heat cure and
 * the MV-circuit-token shortcut, every MV empty-board substitute consumes a phenolic board, and
 * every MV circuit output consumes an MV empty board.</p>
 */
@GameTestHolder("stellar_quantum_phenolic_lab")
@PrefixGameTestTemplate(false)
public final class PhenolicRecipeGameTest {

    private PhenolicRecipeGameTest() {}

    @GameTest(template = PhenolicTestRig.TEMPLATE, batch = "phenolic_contract", timeoutTicks = 2_000)
    public static void thePhenolicRoutesCarryTheirExactContract(GameTestHelper h) {
        PhenolicContract.assertMaterialRegistered(h);

        var formaldehyde = PhenolicContract.requiredHeat(h, PhenolicContract.FORMALDEHYDE_RECIPE);
        PhenolicContract.assertHeatLaw(h, formaldehyde, "heat_chemical/phenolic/formaldehyde",
                100, 20L, 573);
        h.assertTrue(PhenolicContract.fluidInput(formaldehyde, PhenolicContract.methanol()) == 1_000,
                "formaldehyde must consume 1000 mB methanol, found " +
                        PhenolicContract.fluidInput(formaldehyde, PhenolicContract.methanol()));
        h.assertTrue(PhenolicContract.fluidOutput(formaldehyde, PhenolicContract.formaldehyde()) == 100,
                "formaldehyde must output 100 mB formaldehyde, found " +
                        PhenolicContract.fluidOutput(formaldehyde, PhenolicContract.formaldehyde()));
        h.assertTrue(PhenolicContract.fluidOutput(formaldehyde, PhenolicContract.hydrogen()) == 200,
                "formaldehyde must output 200 mB hydrogen, found " +
                        PhenolicContract.fluidOutput(formaldehyde, PhenolicContract.hydrogen()));
        h.assertTrue(PhenolicContract.itemInputAmount(formaldehyde,
                        stack -> stack.is(PhenolicContract.silverDust().getItem())) == 16,
                "formaldehyde must require exactly 16 silver dust");
        h.assertTrue(PhenolicContract.hasNonConsumed(formaldehyde,
                        stack -> stack.is(PhenolicContract.silverDust().getItem())),
                "the 16 silver dust must be a non-consumed catalyst");

        var resin = PhenolicContract.requiredHeat(h, PhenolicContract.RESIN_RECIPE);
        PhenolicContract.assertHeatLaw(h, resin, "heat_chemical/phenolic/resin", 300, 25L, 623);
        h.assertTrue(PhenolicContract.fluidInput(resin, PhenolicContract.rawCoalTar()) == 1_000,
                "resin must consume 1000 mB raw coal tar");
        h.assertTrue(PhenolicContract.fluidInput(resin, PhenolicContract.formaldehyde()) == 100,
                "resin must consume 100 mB formaldehyde");
        h.assertTrue(PhenolicContract.fluidOutput(resin, PhenolicContract.phenolicResin()) == 250,
                "resin must output 250 mB PhenolicTrial.PHENOLIC_RESIN");

        var board = PhenolicContract.requiredHeat(h, PhenolicContract.BOARD_RECIPE);
        PhenolicContract.assertHeatLaw(h, board, "heat_chemical/phenolic/board", 200, 30L, 648);
        h.assertTrue(PhenolicContract.itemInputAmount(board,
                        stack -> stack.is(PhenolicContract.substrate().getItem())) == 1,
                "the board cure must consume exactly one SteamItems.IMPREGNATED_SUBSTRATE");
        h.assertTrue(PhenolicContract.fluidInput(board, PhenolicContract.phenolicResin()) == 250,
                "the board cure must consume 250 mB phenolic resin");
        h.assertTrue(PhenolicContract.itemOutput(board, GTItems.PHENOLIC_BOARD.get()) == 1,
                "the board cure must output exactly one GTItems.PHENOLIC_BOARD");

        var substrate = PhenolicContract.requiredAssembler(h, PhenolicContract.SUBSTRATE_RECIPE);
        PhenolicContract.assertEuLaw(h, substrate, "assembler/phenolic/impregnated_substrate", 100, 30L);
        h.assertTrue(PhenolicContract.itemInputAmount(substrate,
                        stack -> stack.is(PhenolicContract.coatedBoard().getItem())) == 1,
                "the substrate route must consume one coated board");
        h.assertTrue(PhenolicContract.itemInputAmount(substrate,
                        stack -> stack.is(PhenolicContract.copperFoil().getItem())) == 8,
                "the substrate route must consume 8 copper foil");
        h.assertTrue(PhenolicContract.itemInputAmount(substrate,
                        stack -> stack.is(PhenolicContract.redAlloyIngot().getItem())) == 4,
                "the substrate route must consume 4 red-alloy ingots");
        h.assertTrue(PhenolicContract.itemInputAmount(substrate,
                        stack -> stack.is(PhenolicContract.tinIngot().getItem())) == 4,
                "the substrate route must consume 4 tin ingots");
        h.assertTrue(PhenolicContract.itemOutput(substrate,
                        PhenolicContract.substrate().getItem()) == 2,
                "the substrate route must output exactly two impregnated substrates");

        var boardFromWood = PhenolicContract.requiredAssembler(h, PhenolicContract.BOARD_FROM_WOOD_RECIPE);
        PhenolicContract.assertEuLaw(h, boardFromWood,
                "assembler/phenolic/board_from_wood", 60, 30L);
        h.assertTrue(PhenolicContract.itemInputAmount(boardFromWood,
                        stack -> stack.is(PhenolicContract.woodDust().getItem())) == 1,
                "the wood board route must consume exactly one wood dust");
        h.assertTrue(PhenolicContract.fluidInput(boardFromWood, PhenolicContract.glue()) == 50,
                "the wood board route must consume 50 mB glue");
        h.assertTrue(PhenolicContract.itemOutput(boardFromWood, GTItems.PHENOLIC_BOARD.get()) == 1,
                "the wood board route must output exactly one phenolic board");
        h.assertTrue(PhenolicContract.hasNonConsumedTag(boardFromWood, CustomTags.MV_CIRCUITS),
                "the wood board route must carry a non-consumed MV circuit tag input");
        h.assertTrue(PhenolicContract.hasNonConsumed(boardFromWood,
                        stack -> stack.is(CustomTags.MV_CIRCUITS)),
                "the MV circuit tag input must be non-consumed, not a consumed ingredient");

        h.assertTrue(PhenolicContract.absent(h, PhenolicContract.NATIVE_WOOD_BOARD_RECIPE),
                "the superseded gtceu:assembler/phenolic_board must be removed in the phenolic epoch");

        // No broad closure: the surrounding valid higher-tier epoch must stay loaded.
        PhenolicContract.required(h, PhenolicContract.BASIC_BOARD, GTRecipeTypes.ASSEMBLER_RECIPES);
        h.assertFalse(PhenolicContract.shapedProducers(h,
                        stack -> stack.is(GTItems.GOOD_CIRCUIT_BOARD.get())).isEmpty(),
                "The shaped MV empty-board route must stay a loaded shaped recipe");
        PhenolicContract.required(h, PhenolicContract.GOOD_BOARD_PERSULFATE,
                GTRecipeTypes.CHEMICAL_RECIPES);
        PhenolicContract.required(h, PhenolicContract.GOOD_BOARD_IRON3, GTRecipeTypes.CHEMICAL_RECIPES);
        PhenolicContract.required(h, PhenolicContract.LARGE_GOOD_BOARD_PERSULFATE,
                GTRecipeTypes.LARGE_CHEMICAL_RECIPES);
        PhenolicContract.required(h, PhenolicContract.LARGE_GOOD_BOARD_IRON3,
                GTRecipeTypes.LARGE_CHEMICAL_RECIPES);
        PhenolicContract.required(h, PhenolicContract.MV_CIRCUIT_ASSEMBLER,
                GTRecipeTypes.CIRCUIT_ASSEMBLER_RECIPES);
        PhenolicContract.required(h, PhenolicContract.MV_INTEGRATED_ASSEMBLER,
                GTRecipeTypes.CIRCUIT_ASSEMBLER_RECIPES);
        PhenolicContract.required(h, PhenolicContract.HV_INTEGRATED_ASSEMBLER,
                GTRecipeTypes.CIRCUIT_ASSEMBLER_RECIPES);
        PhenolicContract.required(h, PhenolicContract.MV_PROCESSOR_ASSEMBLER,
                GTRecipeTypes.CIRCUIT_ASSEMBLER_RECIPES);
        PhenolicContract.required(h, PhenolicContract.MV_PROCESSOR_SOC_ASSEMBLER,
                GTRecipeTypes.CIRCUIT_ASSEMBLER_RECIPES);
        PhenolicContract.required(h, PhenolicContract.HEAT_MV_RECIPE,
                dev.stellarquantum.steam.ElectronicHeatRecipes.ELECTRONIC_PROCESSOR_RECIPES);

        PhenolicContract.assertTowerCraftNeedsTheCircuitEpoch(h);
        h.succeed();
    }

    @GameTest(template = PhenolicTestRig.TEMPLATE, batch = "phenolic_audit", timeoutTicks = 2_000)
    public static void theRecipeManagerAuditProvesNoTowerNoBoardAndNoMvToken(GameTestHelper h) {
        PhenolicContract.assertMaterialRegistered(h);
        PhenolicContract.assertTowerCraftNeedsTheCircuitEpoch(h);

        // 1. Raw coal tar: only the dry-distillation tower may produce it.
        List<PhenolicContract.Route> tar = PhenolicContract.producers(h,
                recipe -> PhenolicContract.outputsFluid(recipe, PhenolicContract.rawCoalTar()));
        h.assertFalse(tar.isEmpty(), "The active recipe manager must contain the real raw-tar routes");
        for (PhenolicContract.Route route : tar) {
            h.assertTrue(PhenolicContract.isTowerType(route.type()),
                    "Raw coal tar may only come from the heat distillation tower, found " + route.id() +
                            " in " + route.type().registryName);
            h.assertFalse(PhenolicContract.earlyElectricTypes().contains(route.type()),
                    "An early electric recipe type must never produce raw coal tar: " + route.id());
        }
        List<String> tarIds = PhenolicContract.ids(tar);
        h.assertTrue(tarIds.contains(PhenolicContract.COAL_DRY_DISTILLATION_RECIPE.toString()) &&
                        tarIds.contains(PhenolicContract.LIGNITE_DRY_DISTILLATION_RECIPE.toString()),
                "The tower's coal and lignite dry-distillation routes must both stay loaded, found " +
                        tarIds);

        // 2. Phenolic resin: exactly the 623 K heat route.
        List<PhenolicContract.Route> resin = PhenolicContract.producers(h,
                recipe -> PhenolicContract.outputsFluid(recipe, PhenolicContract.phenolicResin()));
        h.assertTrue(resin.size() == 1 && resin.get(0).id().equals(PhenolicContract.RESIN_RECIPE),
                "Phenolic resin must have exactly one route, " + PhenolicContract.RESIN_RECIPE +
                        ", found " + PhenolicContract.describe(resin));

        // 3. Phenolic boards: the 648 K cure and the token-gated wood shortcut only.
        List<PhenolicContract.Route> boards = PhenolicContract.producers(h,
                recipe -> PhenolicContract.outputsItem(recipe, GTItems.PHENOLIC_BOARD.get()));
        h.assertTrue(new HashSet<>(PhenolicContract.ids(boards)).equals(Set.of(
                        PhenolicContract.BOARD_RECIPE.toString(),
                        PhenolicContract.BOARD_FROM_WOOD_RECIPE.toString())),
                "The only phenolic-board routes must be the heat cure and the MV-token wood route, found " +
                        PhenolicContract.describe(boards));
        h.assertTrue(PhenolicContract.absent(h, PhenolicContract.NATIVE_WOOD_BOARD_RECIPE),
                "The ungated gtceu:assembler/phenolic_board shortcut must not remain loaded");

        // 4. The empty-board substitutes for MV: the shaped silver-wire craft plus the four
        // chemical/large-chemical etches.
        List<ShapedRecipe> shapedGoodBoards = PhenolicContract.shapedProducers(
                h, stack -> stack.is(GTItems.GOOD_CIRCUIT_BOARD.get()));
        h.assertFalse(shapedGoodBoards.isEmpty(),
                "The recipe manager must contain the shaped MV empty-board substitute");
        for (ShapedRecipe shaped : shapedGoodBoards) {
            int shapedPhenolicBoards = 0;
            for (Ingredient ingredient : shaped.getIngredients()) {
                for (ItemStack stack : ingredient.getItems()) {
                    if (stack.is(GTItems.PHENOLIC_BOARD.get())) shapedPhenolicBoards++;
                }
            }
            h.assertTrue(shapedPhenolicBoards >= 1,
                    "The shaped MV empty-board substitute " + shaped.getId() +
                            " must consume a phenolic board, found " + shapedPhenolicBoards);
        }
        List<PhenolicContract.Route> goodBoards = PhenolicContract.producers(h,
                recipe -> PhenolicContract.outputsItem(recipe, GTItems.GOOD_CIRCUIT_BOARD.get()));
        h.assertFalse(goodBoards.isEmpty(), "The recipe manager must contain the chemical MV board routes");
        for (PhenolicContract.Route route : goodBoards) {
            var recipe = PhenolicContract.required(h, route.id(), route.type());
            h.assertTrue(PhenolicContract.hasConsumed(recipe,
                            stack -> stack.is(GTItems.PHENOLIC_BOARD.get())),
                    "Every MV empty-board substitute must consume a phenolic board, but " + route.id() +
                            " does not");
        }
        Set<String> goodIds = new HashSet<>(PhenolicContract.ids(goodBoards));
        h.assertTrue(goodIds.containsAll(Set.of(
                        PhenolicContract.GOOD_BOARD_PERSULFATE.toString(),
                        PhenolicContract.GOOD_BOARD_IRON3.toString(),
                        PhenolicContract.LARGE_GOOD_BOARD_PERSULFATE.toString(),
                        PhenolicContract.LARGE_GOOD_BOARD_IRON3.toString())),
                "All four printed-phenolic-PCB etch routes must stay loaded, found " + goodIds);

        // 5. Every MV circuit-tag output consumes a real MV circuit board. The first-MV
        // electronic/integrated/heat routes use the printed phenolic board; the two processor
        // routes use the higher-tier plastic board, which the audit logs separately.
        List<PhenolicContract.Route> mvCircuits = PhenolicContract.producers(h,
                recipe -> PhenolicContract.outputsTag(recipe, CustomTags.MV_CIRCUITS));
        h.assertFalse(mvCircuits.isEmpty(), "The recipe manager must contain the real MV circuit routes");
        List<String> goodBoardMv = new java.util.ArrayList<>();
        List<String> plasticBoardMv = new java.util.ArrayList<>();
        for (PhenolicContract.Route route : mvCircuits) {
            var recipe = PhenolicContract.required(h, route.id(), route.type());
            boolean goodBoard = PhenolicContract.hasConsumed(recipe,
                    stack -> stack.is(GTItems.GOOD_CIRCUIT_BOARD.get()));
            boolean plasticBoard = PhenolicContract.hasConsumed(recipe,
                    stack -> stack.is(GTItems.PLASTIC_CIRCUIT_BOARD.get()));
            h.assertTrue(goodBoard || plasticBoard,
                    "Every MV circuit-tag output must consume a real MV circuit board (printed " +
                            "phenolic or plastic), but " + route.id() + " does not");
            h.assertFalse(PhenolicContract.hasConsumed(recipe,
                            stack -> stack.is(PhenolicContract.woodDust().getItem())),
                    "An MV circuit route must not consume raw wood dust as a board substitute: " +
                            route.id());
            if (goodBoard) goodBoardMv.add(route.id().toString());
            else plasticBoardMv.add(route.id().toString());
        }
        Set<String> mvIds = new HashSet<>(PhenolicContract.ids(mvCircuits));
        h.assertTrue(mvIds.containsAll(Set.of(
                        PhenolicContract.MV_CIRCUIT_ASSEMBLER.toString(),
                        PhenolicContract.MV_INTEGRATED_ASSEMBLER.toString(),
                        PhenolicContract.MV_PROCESSOR_ASSEMBLER.toString(),
                        PhenolicContract.MV_PROCESSOR_SOC_ASSEMBLER.toString(),
                        PhenolicContract.HEAT_MV_RECIPE.toString())),
                "The electronic, integrated, processor and heat MV routes must stay loaded, found " +
                        mvIds);
        h.assertTrue(goodBoardMv.containsAll(Set.of(
                        PhenolicContract.MV_CIRCUIT_ASSEMBLER.toString(),
                        PhenolicContract.MV_INTEGRATED_ASSEMBLER.toString(),
                        PhenolicContract.HEAT_MV_RECIPE.toString())),
                "The first-MV electronic/integrated/heat routes must consume the printed phenolic " +
                        "board, found good-board MV routes " + goodBoardMv);
        h.assertTrue(plasticBoardMv.containsAll(Set.of(
                        PhenolicContract.MV_PROCESSOR_ASSEMBLER.toString(),
                        PhenolicContract.MV_PROCESSOR_SOC_ASSEMBLER.toString())),
                "The MV processor routes must consume the higher-tier plastic board, found " +
                        plasticBoardMv);

        // The first MV token cannot come from the circuit-assembler map: its minimum machine craft
        // itself needs two MV circuits. The heat processor is the first-MV path and consumes the
        // printed phenolic board (proven above), so no tower means no first MV token.
        PhenolicContract.assertCircuitAssemblerCraftNeedsTwoMvTokens(h);

        // Any remaining workbench MV producer must still consume the printed phenolic board; the
        // permanent circuit epoch is expected to have removed the native handcraft, but the audit
        // never accepts a boardless shaped shortcut.
        List<ShapedRecipe> shapedMv = PhenolicContract.shapedProducers(
                h, stack -> stack.is(CustomTags.MV_CIRCUITS));
        for (ShapedRecipe shaped : shapedMv) {
            int shapedBoards = 0;
            for (Ingredient ingredient : shaped.getIngredients()) {
                for (ItemStack stack : ingredient.getItems()) {
                    if (stack.is(GTItems.GOOD_CIRCUIT_BOARD.get())) shapedBoards++;
                }
            }
            h.assertTrue(shapedBoards >= 1,
                    "A shaped MV circuit route must consume the printed phenolic " +
                            "board, but " + shaped.getId() + " does not");
        }

        // 6. The only MV token gate is the wood board route; it is not obtainable before the board.
        var woodBoard = PhenolicContract.requiredAssembler(h, PhenolicContract.BOARD_FROM_WOOD_RECIPE);
        h.assertTrue(PhenolicContract.hasNonConsumedTag(woodBoard, CustomTags.MV_CIRCUITS),
                "The wood board route must carry the non-consumed MV mint token");

        GTCEu.LOGGER.info("Phenolic audit: raw tar={} resin={} boards={} " +
                        "emptyBoardSubstitutes={} mvCircuitOutputs={} goodBoardMv={} " +
                        "plasticBoardMv={} tokenGate={}", PhenolicContract.describe(tar),
                PhenolicContract.describe(resin), PhenolicContract.describe(boards),
                PhenolicContract.describe(goodBoards), PhenolicContract.describe(mvCircuits),
                goodBoardMv, plasticBoardMv, PhenolicContract.BOARD_FROM_WOOD_RECIPE);
        h.succeed();
    }
}
