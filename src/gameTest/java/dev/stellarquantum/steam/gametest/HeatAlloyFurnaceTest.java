package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.HeatAlloyFurnaceMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.HeatSourceMachine;
import dev.stellarquantum.steam.LavaCombustorMachine;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.TemperatureCondition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * GameTests of the 1.9 heat alloy furnace.
 *
 * <p>The 3x4x3 structure is built programmatically with the same modern
 * {@code FactoryBlockPattern.start()} basis as the production pattern: the first string of each
 * aisle is the bottom row, the first aisle is the back slice and the third aisle is the front slice
 * containing the bottom-centre controller. No production NBT layout is assumed.</p>
 *
 * <p>The only native alloy-smelter recipe used here is the known loaded
 * {@code gtceu:alloy_smelter/glass_bottle} recipe (one glass dust + non-consumed bottle mold -> one
 * glass bottle, 4 EU/t, 64 ticks), already validated by {@code SteamAlloyFurnaceTest}. The copper
 * ingot-to-block recipe (nine ingots + ingot mold, 28 EU/t = native 4 EU/t * Copper's generated
 * voltage multiplier 7, 5 ticks) exercises the one-tick stock overclock floor.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeatAlloyFurnaceTest {

    // 3 wide (x), 4 tall (y), 3 deep (z); controller bottom-centre of the front slice.
    private static final BlockPos CONTROLLER = new BlockPos(6, 2, 6);
    private static final BlockPos HEAT_HATCH = new BlockPos(6, 2, 7);
    private static final BlockPos INPUT_BUS = new BlockPos(6, 5, 6);
    private static final BlockPos OUTPUT_BUS = new BlockPos(6, 5, 8);
    private static final BlockPos WRONG_FIREBOX = new BlockPos(5, 3, 6);
    private static final BlockPos BREAKABLE_CASING = new BlockPos(5, 5, 6);
    private static final BlockPos SOURCE_BELOW = new BlockPos(6, 1, 7);
    private static final ResourceLocation GLASS_BOTTLE = GTCEu.id("alloy_smelter/glass_bottle");

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 300)
    public static void formsBreaksAndRejectsAWrongFirebox(GameTestHelper helper) {
        buildAlloy(helper, 1);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(alloy(helper).isFormed(),
                        "Waiting for the programmatic 3x4x3 heat alloy furnace; " + describe(helper)))
                .thenExecute(() -> {
                    var machine = alloy(helper);
                    helper.assertTrue(machine.getDefinition().getId().getPath().equals("heat_alloy_furnace"),
                            "Expected the heat alloy furnace definition, found " +
                                    machine.getDefinition().getId());
                    helper.assertTrue(HeatAlloyFurnaceMachine.PARALLEL_LIMIT == 8,
                            "The source parallel limit must be eight");
                    helper.assertTrue(machine.getHeatBank().getHeatStored() == 0L &&
                                    machine.getHeatBank().getTemperature() == HeatTestRig.ROOM_TEMPERATURE,
                            "A cold heat alloy furnace must start with no heat and 293 K; " +
                                    describe(helper));
                })
                // A casing instead of the firebox must invalidate the structure.
                .thenExecute(() -> helper.setBlock(WRONG_FIREBOX, GTBlocks.CASING_STEEL_SOLID.get()))
                .thenExecute(() -> helper.assertFalse(alloy(helper).checkPatternWithLock(),
                        "A casing in a firebox position must fail the pattern"))
                .thenWaitUntil(() -> helper.assertFalse(alloy(helper).isFormed(),
                        "The wrong-firebox structure must become invalid; " + describe(helper)))
                .thenExecute(() -> helper.setBlock(WRONG_FIREBOX, GTBlocks.FIREBOX_STEEL.get()))
                .thenWaitUntil(() -> helper.assertTrue(alloy(helper).isFormed(),
                        "Restoring the firebox must reform the alloy furnace; " + describe(helper)))
                // Breaking a casing must also invalidate and restore.
                .thenExecute(() -> helper.setBlock(BREAKABLE_CASING, Blocks.AIR))
                .thenWaitUntil(() -> helper.assertFalse(alloy(helper).isFormed(),
                        "Removing a steel casing must break the alloy furnace; " + describe(helper)))
                .thenExecute(() -> helper.setBlock(BREAKABLE_CASING, GTBlocks.CASING_STEEL_SOLID.get()))
                .thenWaitUntil(() -> helper.assertTrue(alloy(helper).isFormed(),
                        "Restoring the casing must reform the alloy furnace; " + describe(helper)))
                .thenSucceed();
    }

    /**
     * Eight actual parallels of the native glass-bottle alloy-smelter recipe at 673 K: the 32 EU/t
     * batch needs 673 K, costs 32 HU/t and keeps the raw 64-tick duration. All eight bottles must be
     * emitted and the non-consumed bottle mold must survive.
     */
    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 600)
    public static void eightParallelGlassBottleBatchProducesEveryNativeOutput(GameTestHelper helper) {
        buildAlloy(helper, 2);
        var rig = new Rig[1];
        var sequence = helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(alloy(helper).isFormed(),
                        "Waiting for the alloy furnace; " + describe(helper)));
        sequence.thenExecute(() -> {
            rig[0] = resolve(helper);
            setFixture(rig[0].hatch(), 673);
            assertInserted(helper, rig[0], 0, glassDust(8));
            assertInserted(helper, rig[0], 1, bottleMold());
        });
        int[] appliedDuration = { -1 };
        long[] startEpoch = { -1L };
        sequence
                .thenWaitUntil(() -> helper.assertTrue(rig[0].logic().isWorking(),
                        "Waiting for the eight-parallel glass bottle batch; " + rig[0].describe(helper)))
                .thenExecute(() -> {
                    var recipe = rig[0].logic().getLastRecipe();
                    var origin = rig[0].logic().getLastOriginRecipe();
                    helper.assertTrue(origin != null && origin.id.equals(GLASS_BOTTLE),
                            "The batch must use the native glass bottle recipe, got " +
                                    (origin == null ? "none" : origin.id));
                    helper.assertTrue(origin.duration == 64,
                            "The native glass bottle recipe must stay 64 ticks, got " + origin.duration);
                    helper.assertTrue(origin.getInputEUt().getTotalEU() == 4L,
                            "The native glass bottle recipe must stay 4 EU/t, got " +
                                    origin.getInputEUt().getTotalEU());
                    helper.assertTrue(itemOutputCount(origin, Items.GLASS_BOTTLE) == 1,
                            "The native glass bottle recipe must produce exactly one bottle");
                    helper.assertTrue(recipe.parallels == 8,
                            "Eight provided glass dust must run eight actual parallels, got " +
                                    recipe.parallels);
                    helper.assertTrue(heatInputOf(recipe) == 32L,
                            "Eight 4 EU/t parallels must cost the literal 32 HU/t, got " +
                                    heatInputOf(recipe));
                    var condition = temperatureCondition(recipe);
                    helper.assertTrue(condition != null && condition.getMinKelvin() == 673,
                            "The 32 EU/t batch must require 673 K, condition " + condition);
                    appliedDuration[0] = rig[0].logic().getDuration();
                    helper.assertTrue(appliedDuration[0] == 64,
                            "The 32 EU/t batch must keep the raw 64-tick duration, got " +
                                    appliedDuration[0]);
                    helper.assertTrue(itemOutputCount(recipe, Items.GLASS_BOTTLE) == 8,
                            "Eight parallels must keep all eight native bottles, found " +
                                    itemOutputCount(recipe, Items.GLASS_BOTTLE));
                    startEpoch[0] = helper.getLevel().getGameTime() - rig[0].logic().getProgress();
                })
                .thenWaitUntil(() -> helper.assertTrue(rig[0].count(Items.GLASS_BOTTLE) == 8,
                        "Waiting for all eight glass bottles; " + rig[0].describe(helper)))
                .thenExecute(() -> {
                    long elapsed = helper.getLevel().getGameTime() - startEpoch[0];
                    helper.assertTrue(elapsed == appliedDuration[0],
                            "The glass bottle batch must really finish in its applied " +
                                    appliedDuration[0] + " ticks, took " + elapsed + "; " +
                                    rig[0].describe(helper));
                    helper.assertTrue(rig[0].count(glassDustItem()) == 0,
                            "All eight glass dust must be consumed; " + rig[0].describe(helper));
                    helper.assertTrue(rig[0].count(bottleMold().getItem()) == 1,
                            "The bottle mold must be required but not consumed; " +
                                    rig[0].describe(helper));
                    helper.assertTrue(rig[0].outputTotal() == 8,
                            "The output bus must contain exactly eight bottles; " +
                                    rig[0].describe(helper));
                    var origin = rig[0].logic().getLastOriginRecipe();
                    helper.assertTrue(origin.duration == 64 &&
                                    origin.getInputEUt().getTotalEU() == 4L,
                            "The native glass bottle recipe must stay immutable; " +
                                    rig[0].describe(helper));
                })
                .thenSucceed();
    }

    /**
     * A saturated output bus must reject the whole batch before any input or heat is consumed, and
     * keep its old contents intact. At 873 K the same recipe overclocks once and costs 7 HU/t for
     * the truncated 32 ticks, accelerated by two 200 K bonuses to 25 ticks.
     */
    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 500)
    public static void blockedOutputProtectsInputsAndHeat(GameTestHelper helper) {
        buildAlloy(helper, 3);
        var rig = new Rig[1];
        var sequence = helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(alloy(helper).isFormed(),
                        "Waiting for the alloy furnace; " + describe(helper)));
        long[] heatBefore = { -1L };
        int[] temperatureBefore = { -1 };
        long[] outputBefore = { -1L };
        sequence.thenExecute(() -> {
            rig[0] = resolve(helper);
            setFixture(rig[0].hatch(), 873);
            heatBefore[0] = rig[0].bankHeat();
            temperatureBefore[0] = rig[0].bankTemperature();
            for (int slot = 0; slot < rig[0].output().getSlots(); slot++) {
                rig[0].output().setStackInSlot(slot, new ItemStack(Items.DIRT, 64));
            }
            outputBefore[0] = rig[0].outputTotal();
            assertInserted(helper, rig[0], 0, glassDust(1));
            assertInserted(helper, rig[0], 1, bottleMold());
        })
                .thenIdle(30)
                .thenExecute(() -> {
                    helper.assertFalse(rig[0].logic().isWorking(),
                            "A saturated output bus must prevent the glass bottle batch; " +
                                    rig[0].describe(helper));
                    helper.assertTrue(rig[0].count(glassDustItem()) == 1,
                            "A blocked batch must keep the glass dust; " + rig[0].describe(helper));
                    helper.assertTrue(rig[0].count(bottleMold().getItem()) == 1,
                            "A blocked batch must keep the bottle mold; " + rig[0].describe(helper));
                    helper.assertTrue(rig[0].outputTotal() == outputBefore[0],
                            "A blocked batch must not void the output bus, was " + outputBefore[0] +
                                    " now " + rig[0].outputTotal() + "; " + rig[0].describe(helper));
                    helper.assertTrue(rig[0].bankHeat() == heatBefore[0],
                            "A blocked batch must not consume fixture HU, was " + heatBefore[0] +
                                    " now " + rig[0].bankHeat() + "; " + rig[0].describe(helper));
                    helper.assertTrue(rig[0].bankTemperature() == temperatureBefore[0],
                            "A blocked batch must not change the bank temperature; " +
                                    rig[0].describe(helper));
                })
                .thenExecute(() -> HeatTestRig.clearOutput(rig[0].output()))
                .thenWaitUntil(() -> helper.assertTrue(rig[0].logic().isWorking(),
                        "Clearing the output must let the batch start; " + rig[0].describe(helper)))
                .thenExecute(() -> {
                    var recipe = rig[0].logic().getLastRecipe();
                    helper.assertTrue(recipe != null, "The recovered batch must expose an applied recipe");
                    helper.assertTrue(recipe.parallels == 1,
                            "One glass dust must run one parallel, got " + recipe.parallels);
                    helper.assertTrue(heatInputOf(recipe) == 7L,
                            "The overclocked one-parallel batch must cost the literal 7 HU/t, got " +
                                    heatInputOf(recipe));
                    var condition = temperatureCondition(recipe);
                    helper.assertTrue(condition != null && condition.getMinKelvin() == 473,
                            "The overclocked one-parallel batch must require 473 K, condition " +
                                    condition);
                    helper.assertTrue(rig[0].logic().getDuration() == 25,
                            "At 873 K the 64-tick recipe must overclock to 32 then accelerate to 25 " +
                                    "ticks, got " + rig[0].logic().getDuration());
                })
                .thenWaitUntil(() -> helper.assertTrue(rig[0].count(Items.GLASS_BOTTLE) == 1,
                        "The recovered batch must produce one bottle; " + rig[0].describe(helper)))
                .thenSucceed();
    }

    /**
     * Real short native recipe (nine copper ingots + ingot mold -> one copper block, duration 5,
     * 28 EU/t = native 4 EU/t * Copper's generated voltage multiplier 7). At 1673 K the stock
     * overclock loop would need a sub-tick duration and stops at the
     * one-tick floor; the temperature bonus is clamped to the same one tick.
     */
    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 400)
    public static void oneTickOverclockFloorStopsAtOneTick(GameTestHelper helper) {
        buildAlloy(helper, 6);
        var rig = new Rig[1];
        var sequence = helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(alloy(helper).isFormed(),
                        "Waiting for the alloy furnace; " + describe(helper)));
        long[] loadedAt = { -1L };
        long[] heatBefore = { -1L };
        sequence.thenExecute(() -> {
            rig[0] = resolve(helper);
            setFixture(rig[0].hatch(), 1673);
            heatBefore[0] = rig[0].bankHeat();
            assertInserted(helper, rig[0], 0,
                    ChemicalHelper.get(TagPrefix.ingot, GTMaterials.Copper, 9));
            assertInserted(helper, rig[0], 1, GTItems.SHAPE_MOLD_BLOCK.asStack());
            loadedAt[0] = helper.getLevel().getGameTime();
        })
                .thenWaitUntil(() -> helper.assertTrue(rig[0].count(copperBlock()) == 1,
                        "Waiting for the one-tick copper block recipe; " + rig[0].describe(helper)))
                .thenExecute(() -> {
                    long elapsed = helper.getLevel().getGameTime() - loadedAt[0];
                    var recipe = rig[0].logic().getLastRecipe();
                    var origin = rig[0].logic().getLastOriginRecipe();
                    helper.assertTrue(origin != null, "The copper block recipe must expose its origin");
                    helper.assertTrue(origin.duration == 5,
                            "The native ingot-to-block recipe must stay five ticks, got " + origin.duration);
                    helper.assertTrue(origin.getInputEUt().getTotalEU() == 28L,
                            "The native ingot-to-block recipe must stay 28 EU/t (native 4 EU/t * " +
                                    "Copper's generated voltage multiplier 7), got " +
                                    origin.getInputEUt().getTotalEU());
                    helper.assertTrue(recipe.parallels == 1,
                            "Nine ingots are one native parallel, got " + recipe.parallels);
                    helper.assertTrue(heatInputOf(recipe) == 16L,
                            "The stopped stock loop must leave 16 HU/t, got " + heatInputOf(recipe));
                    var condition = temperatureCondition(recipe);
                    helper.assertTrue(condition != null && condition.getMinKelvin() == 673,
                            "The post-overclock 16 EU/t recipe must require 673 K, condition " + condition);
                    helper.assertTrue(recipe.duration == 1,
                            "The one-tick floor must keep the applied duration at one tick, got " +
                                    recipe.duration);
                    // The fixture temperature is fixed; a one-tick working step must draw exactly
                    // 16 HU. Recipe-search latency must not be confused with work ticks.
                    helper.assertTrue(rig[0].bankHeat() == heatBefore[0] - 16L,
                            "The one-tick recipe must consume exactly 16 HU, bank went " +
                                    heatBefore[0] + " -> " + rig[0].bankHeat() + "; " +
                                    rig[0].describe(helper));
                    helper.assertTrue(elapsed <= 20,
                            "A one-tick recipe must complete within a bounded latency window, took " +
                                    elapsed + "; " + rig[0].describe(helper));
                    helper.assertTrue(rig[0].count(copperIngot()) == 0,
                            "All nine copper ingots must be consumed; " + rig[0].describe(helper));
                    helper.assertTrue(rig[0].count(GTItems.SHAPE_MOLD_BLOCK.asStack().getItem()) == 1,
                            "The ingot mold must be required but not consumed; " + rig[0].describe(helper));
                })
                .thenSucceed();
    }

    /**
     * Real continuous heat alloy chain: a dense lead lava source below the bottom-centre hatch
     * preheats in isolation, a fresh LV hatch is installed, the structure forms, and three native
     * glass-bottle batches run with the bottle mold retained. No fixture HU/T is written.
     */
    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 2500)
    public static void denseLavaSourceSustainsThreeContinuousAlloyCycles(GameTestHelper helper) {
        var rig = new Rig[1];
        var sequence = helper.startSequence()
                .thenExecute(() -> {
                    // Build the shell, then isolate the source from the missing heat hatch.
                    buildAlloy(helper, 1);
                    helper.setBlock(HEAT_HATCH, Blocks.AIR);
                    var source = HeatSourceTestSupport.placeSource(helper, SOURCE_BELOW,
                            ThermalMachines.DENSE_LAVA_COMBUSTOR[0], Direction.NORTH);
                    var lava = (LavaCombustorMachine) source;
                    int accepted = lava.fuelTank.fillInternal(
                            new FluidStack(GTMaterials.Lava.getFluid(), 3000), FluidAction.EXECUTE);
                    helper.assertTrue(accepted == 3000,
                            "The continuous alloy source must accept 3000 mB of lava, accepted " + accepted);
                })
                .thenWaitUntil(() -> {
                    var source = sourceBelow(helper);
                    helper.assertTrue(source.getHeatContainer().getTemperature() >= 473,
                            "Waiting for the isolated dense lava preheat to reach 473 K; " +
                                    HeatTestRig.describe(source));
                    helper.assertTrue(source.isBurning(),
                            "The continuous alloy preheat must come from a real burn; " +
                                    HeatTestRig.describe(source));
                })
                .thenExecute(() -> {
                    helper.assertFalse(alloy(helper).isFormed(),
                            "The alloy furnace must not form without its heat input hatch; " +
                                    describe(helper));
                    helper.setBlock(HEAT_HATCH, HeatSourceTestSupport.facingState(
                            ThermalMachines.LV_HEAT_INPUT_HATCH.getBlock(), Direction.UP));
                });
        sequence.thenWaitUntil(() -> {
            if (rig[0] == null) rig[0] = resolve(helper);
            helper.assertTrue(rig[0].machine().isFormed(),
                    "Waiting for the alloy furnace to form with the fresh hatch; " +
                            rig[0].describe(helper));
        });
        for (int cycle = 0; cycle < 3; cycle++) {
            thenAlloyCycle(sequence, helper, rig, cycle);
        }
        sequence.thenExecute(() -> {
            helper.assertTrue(rig[0].count(Items.GLASS_BOTTLE) == 3,
                    "Exactly three glass bottles must be produced; " + rig[0].describe(helper));
            helper.assertTrue(rig[0].count(bottleMold().getItem()) == 1,
                    "The bottle mold must survive all three cycles; " + rig[0].describe(helper));
            helper.assertTrue(rig[0].source() instanceof LavaCombustorMachine,
                    "The continuous alloy source must stay the real dense lava machine; " +
                            rig[0].describe(helper));
            var lava = (LavaCombustorMachine) rig[0].source();
            helper.assertTrue(lava.isBurning(), "The real lava source must still burn; " +
                    HeatTestRig.describe(lava));
            helper.assertTrue(lava.fuelTank.getFluidInTank(0).getAmount() > 0,
                    "The real lava source must still hold fuel; " + HeatTestRig.describe(lava));
            helper.assertTrue(rig[0].bankHeat() > 0,
                    "The continuous alloy bank must never be emptied; " + rig[0].describe(helper));
        }).thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // Structure and probe helpers
    // ---------------------------------------------------------------------------------------------

    /**
     * Builds the source blueprint around {@link #CONTROLLER}. The modern pattern basis is
     * {@code FactoryBlockPattern.start()} (LEFT/UP/FRONT): first row = bottom, first aisle = back.
     */
    private static void buildAlloy(GameTestHelper helper, int hatchTier) {
        String[][] slices = { { "CCC", "XXX", "XXX", "CCC" }, { "CCC", "X#X", "X#X", "CCC" },
                { "CSC", "XXX", "XXX", "CCC" } };
        for (int aisle = 0; aisle < 3; aisle++) {
            int z = CONTROLLER.getZ() + (2 - aisle);
            for (int row = 0; row < 4; row++) {
                int y = CONTROLLER.getY() + row;
                String line = slices[aisle][row];
                for (int column = 0; column < 3; column++) {
                    int x = CONTROLLER.getX() - 1 + column;
                    BlockPos pos = new BlockPos(x, y, z);
                    switch (line.charAt(column)) {
                        case 'C' -> helper.setBlock(pos, GTBlocks.CASING_STEEL_SOLID.get());
                        case 'X' -> helper.setBlock(pos, GTBlocks.FIREBOX_STEEL.get());
                        case '#' -> helper.setBlock(pos, Blocks.AIR);
                        default -> {
                            // The controller is placed last so the pattern check sees a full shell.
                        }
                    }
                }
            }
        }
        helper.setBlock(HEAT_HATCH, HeatSourceTestSupport.facingState(
                ThermalMachines.HEAT_INPUT_HATCH[hatchTier].getBlock(), Direction.UP));
        helper.setBlock(INPUT_BUS, HeatSourceTestSupport.facingState(
                GTMachines.ITEM_IMPORT_BUS[1].getBlock(), Direction.UP));
        helper.setBlock(OUTPUT_BUS, HeatSourceTestSupport.facingState(
                GTMachines.ITEM_EXPORT_BUS[1].getBlock(), Direction.UP));
        helper.setBlock(CONTROLLER, HeatSourceTestSupport.facingState(
                ThermalMachines.HEAT_ALLOY_FURNACE.getBlock(), Direction.NORTH));
    }

    private record Rig(HeatAlloyFurnaceMachine machine, HeatHatchMachine hatch,
            ItemBusPartMachine inputBus, ItemBusPartMachine outputBus, HeatSourceMachine source) {

        com.gregtechceu.gtceu.api.machine.trait.RecipeLogic logic() {
            return machine.getRecipeLogic();
        }

        net.minecraftforge.items.IItemHandlerModifiable input() {
            return inputBus.getInventory();
        }

        net.minecraftforge.items.IItemHandlerModifiable output() {
            return outputBus.getInventory();
        }

        long bankHeat() {
            return machine.getHeatBank().getHeatStored();
        }

        int bankTemperature() {
            return machine.getHeatBank().getTemperature();
        }

        int count(Item item) {
            return HeatTestRig.count(input(), item) + HeatTestRig.count(output(), item);
        }

        int outputTotal() {
            return HeatTestRig.totalCount(output());
        }

        String describe(GameTestHelper helper) {
            var recipe = logic().getLastRecipe();
            return "formed=" + machine.isFormed() + " bankHU=" + bankHeat() + "/" +
                    machine.getHeatBank().getHeatCapacity() + " bankT=" + bankTemperature() + "K" +
                    " hatchHU=" + hatch.getHeatContainer().getHeatStored() + " logic=" +
                    logic().getStatus() + " progress=" + logic().getProgress() + "/" + logic().getDuration() +
                    " recipe=" + (recipe == null ? "none" : recipe.id) +
                    " input=" + HeatTestRig.summary(input()) + " output=" + HeatTestRig.summary(output()) +
                    (source == null ? "" : " " + HeatTestRig.describe(source)) +
                    " gameTime=" + helper.getLevel().getGameTime();
        }
    }

    private static Rig resolve(GameTestHelper helper) {
        var controller = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(CONTROLLER));
        helper.assertTrue(controller instanceof HeatAlloyFurnaceMachine,
                "Expected the heat alloy furnace at " + CONTROLLER + " but found " + controller);
        var hatch = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(HEAT_HATCH));
        helper.assertTrue(hatch instanceof HeatHatchMachine,
                "Expected the heat input hatch at " + HEAT_HATCH + " but found " + hatch);
        var input = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(INPUT_BUS));
        var output = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(OUTPUT_BUS));
        helper.assertTrue(input instanceof ItemBusPartMachine,
                "Expected the item input bus at " + INPUT_BUS + " but found " + input);
        helper.assertTrue(output instanceof ItemBusPartMachine,
                "Expected the item output bus at " + OUTPUT_BUS + " but found " + output);
        HeatSourceMachine source = null;
        var below = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(SOURCE_BELOW));
        if (below instanceof HeatSourceMachine heatSource) source = heatSource;
        return new Rig((HeatAlloyFurnaceMachine) controller, (HeatHatchMachine) hatch,
                (ItemBusPartMachine) input, (ItemBusPartMachine) output, source);
    }

    private static HeatSourceMachine sourceBelow(GameTestHelper helper) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(SOURCE_BELOW));
        helper.assertTrue(machine instanceof HeatSourceMachine,
                "Expected the continuous lava source below the hatch but found " + machine);
        return (HeatSourceMachine) machine;
    }

    private static HeatAlloyFurnaceMachine alloy(GameTestHelper helper) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(CONTROLLER));
        helper.assertTrue(machine instanceof HeatAlloyFurnaceMachine,
                "Expected the heat alloy furnace at " + CONTROLLER + " but found " + machine);
        return (HeatAlloyFurnaceMachine) machine;
    }

    private static String describe(GameTestHelper helper) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(CONTROLLER));
        if (!(machine instanceof HeatAlloyFurnaceMachine alloy)) {
            return "controller=" + machine;
        }
        return "formed=" + alloy.isFormed() + " patternError=" + alloy.getMultiblockState().error +
                " bankHU=" + alloy.getHeatBank().getHeatStored() + " bankT=" +
                alloy.getHeatBank().getTemperature() + "K gameTime=" +
                helper.getLevel().getGameTime();
    }

    private static void thenAlloyCycle(GameTestSequence sequence, GameTestHelper helper, Rig[] rig, int done) {
        int[] appliedDuration = { -1 };
        long[] startEpoch = { -1L };
        sequence
                .thenExecute(() -> {
                    assertInserted(helper, rig[0], 0, glassDust(1));
                    if (HeatTestRig.count(rig[0].input(), bottleMold().getItem()) == 0) {
                        assertInserted(helper, rig[0], 1, bottleMold());
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(rig[0].logic().isWorking(),
                        "Waiting for continuous alloy cycle " + (done + 1) + "; " +
                                rig[0].describe(helper)))
                .thenExecute(() -> {
                    var recipe = rig[0].logic().getLastRecipe();
                    var origin = rig[0].logic().getLastOriginRecipe();
                    helper.assertTrue(origin != null && origin.id.equals(GLASS_BOTTLE),
                            "Cycle " + (done + 1) + " must use the native glass bottle recipe");
                    helper.assertTrue(origin.duration == 64 &&
                                    origin.getInputEUt().getTotalEU() == 4L,
                            "The native glass bottle recipe must stay 64 ticks / 4 EU/t");
                    helper.assertTrue(recipe.parallels == 1,
                            "One fed glass dust must run one alloy parallel, got " + recipe.parallels);
                    helper.assertTrue(heatInputOf(recipe) == 7L,
                            "One alloy parallel must cost the literal 7 HU/t floor, got " +
                                    heatInputOf(recipe));
                    var condition = temperatureCondition(recipe);
                    helper.assertTrue(condition != null && condition.getMinKelvin() == 473,
                            "One alloy parallel must require 473 K, condition " + condition);
                    appliedDuration[0] = rig[0].logic().getDuration();
                    helper.assertTrue(recipe.duration == appliedDuration[0],
                            "Cycle " + (done + 1) + " applied recipe duration must match the logic");
                    helper.assertTrue(rig[0].count(Items.GLASS_BOTTLE) == done,
                            "Cycle " + (done + 1) + " must not produce before it ends; " +
                                    rig[0].describe(helper));
                    startEpoch[0] = helper.getLevel().getGameTime() - rig[0].logic().getProgress();
                })
                .thenWaitUntil(() -> helper.assertTrue(rig[0].count(Items.GLASS_BOTTLE) == done + 1,
                        "Waiting for bottle " + (done + 1) + "; " + rig[0].describe(helper)))
                .thenExecute(() -> {
                    long elapsed = helper.getLevel().getGameTime() - startEpoch[0];
                    helper.assertTrue(elapsed == appliedDuration[0],
                            "Continuous alloy cycle " + (done + 1) + " must finish in its applied " +
                                    appliedDuration[0] + " ticks, took " + elapsed + "; " +
                                    rig[0].describe(helper));
                    helper.assertTrue(rig[0].count(glassDustItem()) == 0,
                            "Cycle " + (done + 1) + " must consume its glass dust; " +
                                    rig[0].describe(helper));
                    helper.assertTrue(rig[0].count(bottleMold().getItem()) == 1,
                            "The bottle mold must survive cycle " + (done + 1) + "; " +
                                    rig[0].describe(helper));
                    helper.assertTrue(rig[0].source().isBurning(),
                            "The real source must keep burning through alloy cycle " + (done + 1) +
                                    "; " + rig[0].describe(helper));
                });
    }

    private static void setFixture(HeatHatchMachine hatch, int kelvin) {
        var heat = hatch.getHeatContainer();
        heat.changeHeat(heat.getHeatCapacity() - heat.getHeatStored());
        heat.setTemperature(kelvin);
    }

    private static void assertInserted(GameTestHelper helper, Rig rig, int slot, ItemStack stack) {
        var remainder = rig.input().insertItem(slot, stack, false);
        helper.assertTrue(remainder.isEmpty(),
                "The alloy input bus must accept " + stack + ", remainder " + remainder + "; " +
                        rig.describe(helper));
    }

    private static ItemStack glassDust(int count) {
        return ChemicalHelper.get(TagPrefix.dust, GTMaterials.Glass, count);
    }

    private static Item glassDustItem() {
        return ChemicalHelper.get(TagPrefix.dust, GTMaterials.Glass).getItem();
    }

    private static ItemStack bottleMold() {
        return GTItems.SHAPE_MOLD_BOTTLE.asStack();
    }

    private static Item copperBlock() {
        return ChemicalHelper.get(TagPrefix.block, GTMaterials.Copper).getItem();
    }

    private static Item copperIngot() {
        return ChemicalHelper.get(TagPrefix.ingot, GTMaterials.Copper).getItem();
    }

    private static long heatInputOf(GTRecipe recipe) {
        long total = 0L;
        for (Content content : recipe.getTickInputContents(
                dev.stellarquantum.steam.heat.HeatRecipeCapability.CAP)) {
            total += dev.stellarquantum.steam.heat.HeatRecipeCapability.CAP.of(content.content);
        }
        return total;
    }

    private static TemperatureCondition temperatureCondition(GTRecipe recipe) {
        for (var condition : recipe.conditions) {
            if (condition instanceof TemperatureCondition heat) return heat;
        }
        return null;
    }

    private static long itemOutputCount(GTRecipe recipe, Item item) {
        long total = 0L;
        for (Content content : recipe.getOutputContents(
                com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP)) {
            var ingredient = com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP
                    .of(content.content);
            ItemStack[] stacks = ingredient.getItems();
            if (stacks.length != 1 || !stacks[0].is(item)) continue;
            total += ingredient instanceof SizedIngredient sized ? sized.getAmount() : stacks[0].getCount();
        }
        return total;
    }
}
