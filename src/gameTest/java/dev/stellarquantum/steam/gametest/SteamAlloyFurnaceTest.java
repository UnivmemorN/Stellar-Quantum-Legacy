package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamCeramics;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamAlloyFurnaceTest {
    private static final String TEMPLATE = "steam_alloy_furnace";
    private static final BlockPos CONTROLLER = new BlockPos(1, 1, 0);
    private static final BlockPos STEAM = new BlockPos(0, 2, 0);
    private static final BlockPos ITEM_INPUT = new BlockPos(2, 1, 0);
    private static final BlockPos ITEM_OUTPUT = new BlockPos(0, 1, 0);
    private static final ResourceLocation GLASS_BOTTLE = GTCEu.id("alloy_smelter/glass_bottle");
    private static final ResourceLocation ANDESITE = GTCEu.id("alloy_smelter/andesite");
    private static final ResourceLocation BURNED_TILES = id("alloy_smelter/burned_ceramic_tiles");
    private static final ResourceLocation GALVANIZED_TILES = id("alloy_smelter/galvanized_ceramic_tile");

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void formsNorthFacingBlueprint(GameTestHelper helper) {
        var rig = SteamMultiblockRig.alloyFurnace(helper);
        helper.assertTrue(rig.machine.checkPatternWithLock(), "North-facing alloy furnace blueprint must match");
        rig.start(helper).thenSucceed();
    }

    @GameTest(template = TEMPLATE, rotationSteps = 1)
    public static void matchesEast(GameTestHelper helper) {
        assertRotatedBlueprint(helper);
    }

    @GameTest(template = TEMPLATE, rotationSteps = 2)
    public static void matchesSouth(GameTestHelper helper) {
        assertRotatedBlueprint(helper);
    }

    @GameTest(template = TEMPLATE, rotationSteps = 3)
    public static void matchesWest(GameTestHelper helper) {
        assertRotatedBlueprint(helper);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void rejectsSwappedPorts(GameTestHelper helper) {
        var rig = SteamMultiblockRig.alloyFurnace(helper);
        var casing = GTBlocks.CASING_BRONZE_BRICKS.get();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine.isFormed(), "Waiting for alloy furnace to form"))
                // A steam hatch only belongs in the firebox ring.
                .thenExecute(() -> {
                    helper.setBlock(ITEM_OUTPUT, GTMachines.STEAM_HATCH.getBlock());
                    helper.assertFalse(rig.machine.checkPatternWithLock(),
                            "A steam hatch on the bronze brick casing must fail");
                    helper.setBlock(ITEM_OUTPUT, GTMachines.STEAM_EXPORT_BUS.getBlock());
                    helper.assertTrue(rig.machine.checkPatternWithLock(), "Restoring the export bus must reform");
                })
                // Item buses only belong on bronze bricks.
                .thenExecute(() -> {
                    helper.setBlock(STEAM, GTMachines.STEAM_IMPORT_BUS.getBlock());
                    helper.assertFalse(rig.machine.checkPatternWithLock(),
                            "An item bus in the firebox ring must fail");
                    helper.setBlock(STEAM, GTMachines.STEAM_HATCH.getBlock());
                    helper.assertTrue(rig.machine.checkPatternWithLock(), "Restoring the steam hatch must reform");
                })
                // Exactly one steam hatch is required.
                .thenExecute(() -> {
                    helper.setBlock(STEAM, GTBlocks.FIREBOX_BRONZE.get());
                    helper.assertFalse(rig.machine.checkPatternWithLock(), "A missing steam hatch must fail");
                    helper.setBlock(STEAM, GTMachines.STEAM_HATCH.getBlock());
                })
                // The input bus is required on a bronze brick position.
                .thenExecute(() -> {
                    helper.setBlock(ITEM_INPUT, casing);
                    helper.assertFalse(rig.machine.checkPatternWithLock(), "A missing input bus must fail");
                    helper.setBlock(ITEM_INPUT, GTMachines.STEAM_IMPORT_BUS.getBlock());
                    helper.assertTrue(rig.machine.checkPatternWithLock(), "The original ports must match again");
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void smellsGlassBottlesWithRetainedMold(GameTestHelper helper) {
        var rig = SteamMultiblockRig.alloyFurnace(helper);
        var recipe = stockRecipe(rig.machine, GLASS_BOTTLE);
        helper.assertTrue(recipe.duration == 64, "Expected the stock 64 tick glass bottle recipe");
        helper.assertTrue(recipe.getInputEUt().getTotalEU() == 4, "Expected the stock 4 EU/t glass bottle recipe");

        ItemStack glassDust = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Glass);
        ItemStack mold = GTItems.SHAPE_MOLD_BOTTLE.asStack();
        helper.assertFalse(glassDust.isEmpty(), "Glass dust must be a registered material item");
        var logic = rig.machine.getRecipeLogic();
        var start = new long[1];
        rig.start(helper)
                .thenExecute(() -> {
                    rig.load(helper, 0, glassDust.copyWithCount(9));
                    rig.load(helper, 1, mold.copy());
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the glass bottle batch"))
                .thenExecute(() -> {
                    start[0] = rig.batchStarted(helper, GLASS_BOTTLE, 8);
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, glassDust.getItem()) == 1,
                            "The eight-way batch must leave exactly one glass dust");
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, mold.getItem()) == 1,
                            "The bottle mold must be required but not consumed");
                    helper.assertTrue(SteamMultiblockRig.count(rig.output, Items.GLASS_BOTTLE) == 0,
                            "No glass bottles may exist before the batch ends");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        SteamMultiblockRig.count(rig.output, Items.GLASS_BOTTLE) >= 8, "Waiting for eight bottles"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] == 12,
                            "The eight-way glass bottle batch must take 12 server ticks");
                    helper.assertTrue(SteamMultiblockRig.count(rig.output, Items.GLASS_BOTTLE) == 8,
                            "The eight-way batch must yield exactly eight glass bottles");
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, mold.getItem()) == 1,
                            "The mold must survive the first batch");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the tail glass bottle batch"))
                .thenExecute(() -> {
                    start[0] = rig.batchStarted(helper, GLASS_BOTTLE, 1);
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, glassDust.getItem()) == 0,
                            "The tail must consume the last glass dust");
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, mold.getItem()) == 1,
                            "The mold must survive the tail batch");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        SteamMultiblockRig.count(rig.output, Items.GLASS_BOTTLE) >= 9, "Waiting for nine bottles"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] == 12,
                            "The single glass bottle tail must also take 12 server ticks");
                    helper.assertTrue(SteamMultiblockRig.count(rig.output, Items.GLASS_BOTTLE) == 9,
                            "The tail must yield the ninth glass bottle");
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, mold.getItem()) == 1,
                            "The bottle mold must remain in the input bus after both batches");
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void smellsDioriteWithCobblestone(GameTestHelper helper) {
        var rig = SteamMultiblockRig.alloyFurnace(helper);
        var recipe = stockRecipe(rig.machine, ANDESITE);
        helper.assertTrue(recipe.duration == 80, "Expected the stock 80 tick andesite recipe");
        helper.assertTrue(recipe.getInputEUt().getTotalEU() == 4, "Expected the stock 4 EU/t andesite recipe");

        ItemStack diorite = new ItemStack(Items.DIORITE);
        ItemStack cobblestone = new ItemStack(Items.COBBLESTONE);
        var logic = rig.machine.getRecipeLogic();
        var start = new long[1];
        rig.start(helper)
                .thenExecute(() -> {
                    rig.load(helper, 0, diorite.copyWithCount(9));
                    rig.load(helper, 1, cobblestone.copyWithCount(9));
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the diorite batch"))
                .thenExecute(() -> {
                    start[0] = rig.batchStarted(helper, ANDESITE, 8);
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, diorite.getItem()) == 1 &&
                            SteamMultiblockRig.count(rig.input, cobblestone.getItem()) == 1,
                            "Both two-ingredient feeds must keep exactly one item for the tail");
                    helper.assertTrue(SteamMultiblockRig.count(rig.output, Items.ANDESITE) == 0,
                            "No andesite may exist before the batch ends");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        SteamMultiblockRig.count(rig.output, Items.ANDESITE) >= 16, "Waiting for 16 andesite"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] == 15,
                            "The eight-way diorite batch must take 15 server ticks");
                    helper.assertTrue(SteamMultiblockRig.count(rig.output, Items.ANDESITE) == 16,
                            "Each of the eight parallel recipes must yield two andesite");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the diorite tail"))
                .thenExecute(() -> {
                    start[0] = rig.batchStarted(helper, ANDESITE, 1);
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, diorite.getItem()) == 0 &&
                            SteamMultiblockRig.count(rig.input, cobblestone.getItem()) == 0,
                            "The tail must consume both feeds");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        SteamMultiblockRig.count(rig.output, Items.ANDESITE) >= 18, "Waiting for 18 andesite"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] == 15,
                            "The single diorite tail must also take 15 server ticks");
                    helper.assertTrue(SteamMultiblockRig.count(rig.output, Items.ANDESITE) == 18,
                            "The tail must yield the final two andesite");
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 800)
    public static void firesBothCeramicStagesAndCraftsPorcelainTiles(GameTestHelper helper) {
        var rig = SteamMultiblockRig.alloyFurnace(helper);
        var stageOne = stockRecipe(rig.machine, BURNED_TILES);
        var stageTwo = stockRecipe(rig.machine, GALVANIZED_TILES);
        helper.assertTrue(stageOne.duration == 100 && stageOne.getInputEUt().getTotalEU() == 8,
                "Expected the stock 100 tick 8 EU/t ceramic firing recipe");
        helper.assertTrue(stageTwo.duration == 100 && stageTwo.getInputEUt().getTotalEU() == 8,
                "Expected the stock 100 tick 8 EU/t galvanizing recipe");

        ItemStack unburned = new ItemStack(SteamCeramics.UNBURNED_CERAMIC_TILES.get());
        ItemStack burned = new ItemStack(SteamCeramics.BURNED_CERAMIC_TILES.get());
        ItemStack quartzTiny = ChemicalHelper.get(TagPrefix.dustTiny, GTMaterials.QuartzSand);
        ItemStack zincTiny = ChemicalHelper.get(TagPrefix.dustTiny, GTMaterials.Zinc);
        var logic = rig.machine.getRecipeLogic();
        var start = new long[1];
        var burnedCount = new int[1];
        rig.start(helper)
                // First stage: five portions still split into four and one because 8 EU/t only fits four LV parallels.
                .thenExecute(() -> {
                    rig.load(helper, 0, unburned.copyWithCount(5));
                    rig.load(helper, 1, quartzTiny.copyWithCount(5));
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the ceramic firing batch"))
                .thenExecute(() -> {
                    start[0] = rig.batchStarted(helper, BURNED_TILES, 4);
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, unburned.getItem()) == 1 &&
                                    SteamMultiblockRig.count(rig.input, quartzTiny.getItem()) == 1,
                            "The four-way firing must leave one tile and one auxiliary dust");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        SteamMultiblockRig.count(rig.output, burned.getItem()) >= 4, "Waiting for four fired tiles"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] == 18,
                            "The four-way ceramic stage must take 18 server ticks");
                    helper.assertTrue(SteamMultiblockRig.count(rig.output, burned.getItem()) == 4,
                            "The four-way stage must yield four fired tiles");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the ceramic tail"))
                .thenExecute(() -> start[0] = rig.batchStarted(helper, BURNED_TILES, 1))
                .thenWaitUntil(() -> helper.assertTrue(
                        SteamMultiblockRig.count(rig.output, burned.getItem()) >= 5, "Waiting for five fired tiles"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] == 18,
                            "The single ceramic tail must also take 18 server ticks");
                    helper.assertTrue(SteamMultiblockRig.count(rig.output, burned.getItem()) == 5,
                            "The firing stage must yield five fired tiles");
                    burnedCount[0] = SteamMultiblockRig.count(rig.output, burned.getItem());
                })
                // Really move the fired tiles from the output bus back into the input bus.
                .thenExecute(() -> {
                    burnDownOutput(helper, rig, burned.getItem(), 5);
                    rig.load(helper, 0, burned.copyWithCount(5));
                    rig.load(helper, 1, zincTiny.copyWithCount(5));
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the galvanizing batch"))
                .thenExecute(() -> {
                    start[0] = rig.batchStarted(helper, GALVANIZED_TILES, 4);
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, burned.getItem()) == 1 &&
                                    SteamMultiblockRig.count(rig.input, zincTiny.getItem()) == 1,
                            "The four-way galvanizing must leave one tile and one zinc dust");
                })
                .thenWaitUntil(() -> helper.assertTrue(SteamMultiblockRig.count(rig.output,
                        SteamCeramics.GALVANIZED_CERAMIC_TILE.get()) >= 4, "Waiting for four galvanized tiles"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] == 18,
                            "The four-way galvanizing stage must take 18 server ticks");
                    helper.assertTrue(SteamMultiblockRig.count(rig.output,
                            SteamCeramics.GALVANIZED_CERAMIC_TILE.get()) == 4,
                            "The four-way galvanizing stage must yield four tiles");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the galvanizing tail"))
                .thenExecute(() -> start[0] = rig.batchStarted(helper, GALVANIZED_TILES, 1))
                .thenWaitUntil(() -> helper.assertTrue(SteamMultiblockRig.count(rig.output,
                        SteamCeramics.GALVANIZED_CERAMIC_TILE.get()) >= 5, "Waiting for five galvanized tiles"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] == 18,
                            "The single galvanizing tail must also take 18 server ticks");
                    helper.assertTrue(SteamMultiblockRig.count(rig.output,
                            SteamCeramics.GALVANIZED_CERAMIC_TILE.get()) == 5,
                            "Both ceramic stages must yield five galvanized tiles");
                    helper.assertTrue(burnedCount[0] == 5, "The first stage must have produced five fired tiles");
                })
                // The real extraction: take four of the galvanized tiles out of the bus and craft the casing.
                .thenExecute(() -> {
                    var extracted = SteamMultiblockRig.takeFromOutput(rig.output, SteamCeramics.GALVANIZED_CERAMIC_TILE.get(), 4);
                    helper.assertTrue(extracted.getCount() == 4,
                            "Exactly four galvanized tiles must be extractable from the output bus");
                    helper.assertTrue(SteamMultiblockRig.count(rig.output,
                            SteamCeramics.GALVANIZED_CERAMIC_TILE.get()) == 1,
                            "One galvanized tile must remain in the output bus");
                    craftPorcelainTiles(helper, extracted);
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void shortAuxiliaryFeedOnlyFiresTwoPortions(GameTestHelper helper) {
        var rig = SteamMultiblockRig.alloyFurnace(helper);
        ItemStack unburned = new ItemStack(SteamCeramics.UNBURNED_CERAMIC_TILES.get());
        ItemStack burned = new ItemStack(SteamCeramics.BURNED_CERAMIC_TILES.get());
        ItemStack quartzTiny = ChemicalHelper.get(TagPrefix.dustTiny, GTMaterials.QuartzSand);
        var logic = rig.machine.getRecipeLogic();
        var start = new long[1];
        rig.start(helper)
                .thenExecute(() -> {
                    rig.load(helper, 0, unburned.copyWithCount(5));
                    rig.load(helper, 1, quartzTiny.copyWithCount(2));
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the shortage batch"))
                .thenExecute(() -> {
                    start[0] = rig.batchStarted(helper, BURNED_TILES, 2);
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, unburned.getItem()) == 3,
                            "Only two tiles may be consumed while the auxiliary dust is short");
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, quartzTiny.getItem()) == 0,
                            "All auxiliary dust must be consumed by the two parallels");
                    helper.assertTrue(SteamMultiblockRig.count(rig.output, burned.getItem()) == 0,
                            "No fired tile may exist before the batch ends");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        SteamMultiblockRig.count(rig.output, burned.getItem()) >= 2, "Waiting for two fired tiles"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] == 18,
                            "The two-way shortage batch must take 18 server ticks");
                    helper.assertTrue(SteamMultiblockRig.count(rig.output, burned.getItem()) == 2,
                            "Exactly two fired tiles must come out of the shortage batch");
                })
                .thenIdle(30)
                .thenExecute(() -> {
                    helper.assertFalse(logic.isWorking(), "The shortage must leave the machine idle");
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, unburned.getItem()) == 3,
                            "The three leftover unfired tiles must never be swallowed");
                    helper.assertTrue(SteamMultiblockRig.count(rig.output, burned.getItem()) == 2,
                            "The shortage must not conjure extra fired tiles");
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void recoversAfterBlockedItemOutput(GameTestHelper helper) {
        var rig = SteamMultiblockRig.alloyFurnace(helper);
        ItemStack glassDust = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Glass);
        ItemStack mold = GTItems.SHAPE_MOLD_BOTTLE.asStack();
        ItemStack blocker = new ItemStack(Items.COBBLESTONE);
        var logic = rig.machine.getRecipeLogic();
        rig.start(helper)
                .thenExecute(() -> {
                    for (int slot = 0; slot < rig.output.getSlots(); slot++) {
                        SteamMultiblockRig.fillOutputSlot(rig.output, slot, blocker.copyWithCount(64));
                    }
                    rig.load(helper, 0, glassDust.copy());
                    rig.load(helper, 1, mold.copy());
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertFalse(logic.isWorking(), "A blocked output bus must prevent the batch from starting");
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, glassDust.getItem()) == 1,
                            "The blocked machine must not consume the glass dust");
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, mold.getItem()) == 1,
                            "The blocked machine must not consume the mold");
                    helper.assertTrue(SteamMultiblockRig.count(rig.output, Items.COBBLESTONE) ==
                            rig.output.getSlots() * 64, "The blocked machine must not void the output bus");
                })
                .thenExecute(() -> SteamMultiblockRig.clearOutput(rig.output))
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the batch after unblocking"))
                .thenExecute(() -> rig.batchStarted(helper, GLASS_BOTTLE, 1))
                .thenWaitUntil(() -> helper.assertTrue(
                        SteamMultiblockRig.count(rig.output, Items.GLASS_BOTTLE) == 1, "Waiting for one bottle"))
                .thenSucceed();
    }

    private static void assertRotatedBlueprint(GameTestHelper helper) {
        var rig = SteamMultiblockRig.alloyFurnace(helper);
        helper.assertTrue(rig.machine.checkPatternWithLock(), "Rotated alloy furnace blueprint must match");
        helper.succeed();
    }

    private static void burnDownOutput(GameTestHelper helper, SteamMultiblockRig rig, Item item, int count) {
        var extracted = SteamMultiblockRig.takeFromOutput(rig.output, item, count);
        helper.assertTrue(extracted.getCount() == count, "Could not extract " + count + " " + item);
    }

    private static void craftPorcelainTiles(GameTestHelper helper, ItemStack galvanizedTiles) {
        var grid = SteamCraftingTest.grid();
        var screws = ChemicalHelper.get(TagPrefix.screw, GTMaterials.Iron);
        var firebricks = new ItemStack(ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("gtceu:firebricks")));
        SteamCraftingTest.fill(grid,
                screws.copy(), galvanizedTiles.copyWithCount(1), screws.copy(),
                galvanizedTiles.copyWithCount(1), firebricks, galvanizedTiles.copyWithCount(1),
                screws.copy(), galvanizedTiles.copyWithCount(1), screws.copy());
        var recipe = helper.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(recipe.isPresent(), "The extracted galvanized tiles must craft the porcelain casing");
        var found = recipe.orElseThrow();
        helper.assertTrue(found.getId().equals(id("crafting/galvanized_porcelain_tiles_a")),
                "Unexpected porcelain tile recipe " + found.getId());
        var result = found.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(result.is(SteamCeramics.GALVANIZED_PORCELAIN_TILES.asStack().getItem()) &&
                        result.getCount() == 4,
                "Four galvanized ceramic tiles must yield four porcelain tile blocks, found " + result);
    }

    private static com.gregtechceu.gtceu.api.recipe.GTRecipe stockRecipe(SteamParallelMultiblockMachine machine,
            ResourceLocation id) {
        var type = machine.getRecipeType();
        return type.getCategories().stream().flatMap(category -> type.getRecipesInCategory(category).stream())
                .filter(candidate -> candidate.id.equals(id)).findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing recipe " + id));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
