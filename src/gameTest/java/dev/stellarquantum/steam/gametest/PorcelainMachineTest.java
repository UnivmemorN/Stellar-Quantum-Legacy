package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.primitive.PrimitiveWorkableMachine;
import dev.stellarquantum.steam.FuelledPrimitiveFurnace;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.PrimitiveFuels;
import dev.stellarquantum.steam.IndustrialPrimitiveMachine;
import dev.stellarquantum.steam.SteamCeramics;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class PorcelainMachineTest {
    private static final BlockPos KILN_CONTROLLER = new BlockPos(1, 2, 0);
    private static final BlockPos KILN_CORNER = new BlockPos(0, 1, 0);

    @GameTest(template = "alloy_kiln", timeoutTicks = 500)
    public static void firesCeramicTilesOnlyAfterLavaIsSupplied(GameTestHelper helper) {
        var kiln = (PrimitiveWorkableMachine) machineAt(helper, KILN_CONTROLLER);
        repairStructure(helper, kiln, KILN_CORNER)
                .thenExecute(() -> {
                    insert(helper, kiln.importItems, 0, SteamCeramics.UNBURNED_CERAMIC_TILES.asStack());
                    insert(helper, kiln.importItems, 1, ChemicalHelper.get(TagPrefix.dustTiny, GTMaterials.QuartzSand));
                }).thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(!kiln.getRecipeLogic().isWorking() && kiln.exportItems.getStackInSlot(0).isEmpty(),
                            "The alloy kiln must wait for lava");
                    helper.assertTrue(kiln.importFluids.fill(new FluidStack(Fluids.LAVA, 1), FluidAction.EXECUTE) == 1,
                            "Kiln must accept the recipe's single mB of lava");
                })
                .thenWaitUntil(() -> assertBatch(helper, kiln, 5))
                .thenWaitUntil(() -> assertCount(helper, kiln.exportItems, SteamCeramics.BURNED_CERAMIC_TILES.asStack(), 1))
                .thenExecute(() -> {
                    assertEmpty(helper, kiln.importItems);
                    helper.assertTrue(kiln.importFluids.getFluidInTank(0).isEmpty(), "Exactly one mB must be consumed");
                }).thenSucceed();
    }

    @GameTest(template = "brick_kiln", timeoutTicks = 700)
    public static void firesTwoClayBatchesWithTheirOwnFuelDurations(GameTestHelper helper) {
        var kiln = (PrimitiveWorkableMachine) machineAt(helper, KILN_CONTROLLER);
        repairStructure(helper, kiln, KILN_CORNER)
                .thenExecute(() -> {
                    insert(helper, kiln.importItems, 0, new ItemStack(Items.CLAY_BALL, 16));
                    insert(helper, kiln.importItems, 1, new ItemStack(Items.CHARCOAL));
                })
                .thenWaitUntil(() -> assertBatch(helper, kiln, 100))
                .thenWaitUntil(() -> assertCount(helper, kiln.exportItems, new ItemStack(Items.BRICK), 16))
                .thenExecute(() -> {
                    assertEmpty(helper, kiln.importItems);
                    insert(helper, kiln.importItems, 0, new ItemStack(Items.CLAY_BALL, 16));
                    insert(helper, kiln.importItems, 1, new ItemStack(Items.COAL));
                })
                .thenWaitUntil(() -> assertBatch(helper, kiln, 150))
                .thenWaitUntil(() -> assertCount(helper, kiln.exportItems, new ItemStack(Items.BRICK), 32))
                .thenExecute(() -> assertEmpty(helper, kiln.importItems)).thenSucceed();
    }

    @GameTest(template = "primitive_furnace", timeoutTicks = 800)
    public static void smeltsWithFuelInItsSeparateSlot(GameTestHelper helper) {
        var furnace = (FuelledPrimitiveFurnace) machineAt(helper, KILN_CONTROLLER);
        repairStructure(helper, furnace, KILN_CORNER)
                .thenExecute(() -> insert(helper, furnace.importItems, 0, new ItemStack(Items.COBBLESTONE, 7)))
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(furnace.getRecipeLogic().getProgress() == 0 && furnace.exportItems.getStackInSlot(0).isEmpty(),
                            "The unfueled furnace must not progress");
                    // One stick burns for 100 vanilla ticks, or 400 working ticks in the GTSteam furnace.
                    insert(helper, furnace.fuel, 0, new ItemStack(Items.STICK));
                })
                .thenWaitUntil(() -> assertBatch(helper, furnace, 64))
                .thenWaitUntil(() -> helper.assertTrue(furnace.getRecipeLogic().isWaiting() &&
                        furnace.getRecipeLogic().getProgress() == 16, "One stick must supply 6 × 64 + 16 work ticks"))
                .thenExecute(() -> {
                    assertCount(helper, furnace.exportItems, new ItemStack(Items.STONE), 6);
                    assertEmpty(helper, furnace.importItems);
                    assertEmpty(helper, furnace.fuel);
                    insert(helper, furnace.fuel, 0, new ItemStack(Items.STICK));
                })
                .thenWaitUntil(() -> assertCount(helper, furnace.exportItems, new ItemStack(Items.STONE), 7))
                .thenSucceed();
    }

    @GameTest(template = "industrial_coke_oven", timeoutTicks = 1300)
    public static void cokesCoalAndDischargesCreosoteIntoAHatch(GameTestHelper helper) {
        var oven = (IndustrialPrimitiveMachine) machineAt(helper, new BlockPos(2, 2, 0));
        var input = bus(helper, 1, 2, 0);
        var output = bus(helper, 3, 2, 0);
        var tank = ((FluidHatchPartMachine) machineAt(helper, new BlockPos(2, 1, 0))).tank;
        repairStructure(helper, oven, KILN_CORNER)
                .thenExecute(() -> {
                    assertCold(helper, oven, 1);
                    insert(helper, input, 0, new ItemStack(Items.COAL));
                })
                .thenWaitUntil(() -> assertBatch(helper, oven, 900))
                .thenWaitUntil(() -> assertCount(helper, output, ChemicalHelper.get(TagPrefix.gem, GTMaterials.Coke), 1))
                .thenExecute(() -> {
                    assertEmpty(helper, input);
                    helper.assertTrue(tank.getFluidInTank(0).isFluidStackIdentical(GTMaterials.Creosote.getFluid(500)),
                            "One coal must deliver 500 mB creosote into the fluid outlet");
                    helper.assertTrue(oven.getTemperature() > 300, "Coking must heat the oven");
                }).thenSucceed();
    }

    @GameTest(template = "industrial_coke_oven", timeoutTicks = 1300)
    public static void cokesCactusTwiceAndCollectsBothFluidOutputs(GameTestHelper helper) {
        var oven = (IndustrialPrimitiveMachine) machineAt(helper, new BlockPos(2, 2, 0));
        var input = bus(helper, 1, 2, 0);
        var output = bus(helper, 3, 2, 0);
        var tank = ((FluidHatchPartMachine) machineAt(helper, new BlockPos(2, 1, 0))).tank;
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(oven.isFormed(), "Waiting for coke oven"))
                .thenExecute(() -> insert(helper, input, 0, new ItemStack(Items.CACTUS)))
                .thenWaitUntil(() -> assertBatch(helper, oven, 500))
                .thenWaitUntil(() -> assertCount(helper, output, PrimitiveFuels.CACTUS_CHARCOAL.asStack(), 1))
                .thenExecute(() -> {
                    helper.assertTrue(tank.getFluidInTank(0).isFluidStackIdentical(GTMaterials.Creosote.getFluid(30)),
                            "Cactus must produce 30 mB creosote");
                    insert(helper, input, 0, output.extractItem(0, 1, false));
                })
                .thenWaitUntil(() -> assertBatch(helper, oven, 500))
                .thenWaitUntil(() -> assertCount(helper, output, PrimitiveFuels.CACTUS_COAL.asStack(), 1))
                .thenExecute(() -> {
                    assertEmpty(helper, input);
                    helper.assertTrue(tank.getFluidInTank(0).isFluidStackIdentical(GTMaterials.Creosote.getFluid(60)),
                            "Second coking must yield a further 30 mB creosote");
                }).thenSucceed();
    }

    @GameTest(template = "industrial_primitive_blast_furnace", timeoutTicks = 2600)
    public static void producesSteelWithTwoSugarCoke(GameTestHelper helper) {
        var furnace = (IndustrialPrimitiveMachine) machineAt(helper, new BlockPos(6, 2, 1));
        var input = bus(helper, 5, 2, 1);
        var output = bus(helper, 7, 2, 1);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(furnace.isFormed(), "Waiting for blast furnace"))
                .thenExecute(() -> {
                    insert(helper, input, 0, ChemicalHelper.get(TagPrefix.ingot, GTMaterials.WroughtIron));
                    insert(helper, input, 1, PrimitiveFuels.SUGAR_COAL.asStack(2));
                })
                .thenWaitUntil(() -> assertBatch(helper, furnace, 2250))
                .thenWaitUntil(() -> assertCount(helper, output, ChemicalHelper.get(TagPrefix.ingot, GTMaterials.Steel), 1))
                .thenExecute(() -> {
                    assertEmpty(helper, input);
                    assertCount(helper, output, ChemicalHelper.get(TagPrefix.dustTiny, GTMaterials.Ash), 2);
                }).thenSucceed();
    }

    @GameTest(template = "industrial_primitive_blast_furnace", timeoutTicks = 2800)
    public static void makesSteelAndAshUsingItsAuxiliaryFurnaces(GameTestHelper helper) {
        var furnace = (IndustrialPrimitiveMachine) machineAt(helper, new BlockPos(6, 2, 1));
        var input = bus(helper, 5, 2, 1);
        var output = bus(helper, 7, 2, 1);
        var steel = ChemicalHelper.get(TagPrefix.ingot, GTMaterials.Steel);
        var ash = ChemicalHelper.get(TagPrefix.dustTiny, GTMaterials.DarkAsh);
        long[] hotStartTick = { 0L };
        int[] finalTemperature = { 0 };
        repairStructure(helper, furnace, new BlockPos(6, 1, 0))
                .thenExecute(() -> {
                    assertCold(helper, furnace, 2);
                    insert(helper, input, 0, ChemicalHelper.get(TagPrefix.ingot,
                            GTMaterials.WroughtIron, 3));
                    insert(helper, input, 1, new ItemStack(Items.COAL, 6));
                })
                .thenWaitUntil(() -> assertBatch(helper, furnace, 800))
                .thenWaitUntil(() -> {
                    var logic = furnace.getRecipeLogic();
                    assertBatch(helper, furnace, 800);
                    helper.assertTrue(logic.isWorking(), "The second charge must be running");
                    helper.assertTrue(logic.getProgress() == 0,
                            "The second charge must not have advanced past its start");
                    assertCount(helper, output, steel, 1);
                    helper.assertTrue(furnace.getTemperature() >= 419,
                            "Second charge must start at 419K or above (300K plus the nominal 120K heat gain), got "
                                    + furnace.getTemperature());
                    helper.assertTrue(furnace.getTemperature() < 500,
                            "Second charge must start below 500K, got " + furnace.getTemperature());
                })
                .thenWaitUntil(() -> {
                    var logic = furnace.getRecipeLogic();
                    assertBatch(helper, furnace, 800);
                    helper.assertTrue(logic.isWorking(),
                            "The second charge must still be running when the furnace crosses 500K");
                    helper.assertTrue(furnace.getTemperature() >= 500,
                            "The second charge must heat the furnace past 500K before it finishes");
                    assertCount(helper, output, steel, 1);
                })
                .thenWaitUntil(() -> {
                    var logic = furnace.getRecipeLogic();
                    assertBatch(helper, furnace, 640);
                    helper.assertTrue(logic.isWorking(), "The third charge must be running");
                    helper.assertTrue(logic.getProgress() == 0,
                            "The third charge must not have advanced past its start");
                    assertCount(helper, output, steel, 2);
                    helper.assertTrue(furnace.getTemperature() >= 500 && furnace.getTemperature() < 700,
                            "Third charge must start between 500K and 700K, got " + furnace.getTemperature());
                    hotStartTick[0] = helper.getLevel().getGameTime();
                })
                .thenWaitUntil(() -> {
                    assertCount(helper, output, steel, 3);
                    assertCount(helper, output, ash, 6);
                    assertEmpty(helper, input);
                })
                .thenExecute(() -> {
                    long elapsed = helper.getLevel().getGameTime() - hotStartTick[0];
                    helper.assertTrue(elapsed == 640,
                            "Final output must arrive 640 game ticks after the third charge starts, got " + elapsed);
                    finalTemperature[0] = furnace.getTemperature();
                    assertEmpty(helper, input);
                    assertCount(helper, output, steel, 3);
                    assertCount(helper, output, ash, 6);
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertFalse(furnace.getRecipeLogic().isWorking(),
                            "Furnace must stay idle after consuming every charge");
                    helper.assertTrue(furnace.getTemperature() < finalTemperature[0],
                            "Idle furnace must cool over 20 ticks, was " + finalTemperature[0]
                                    + " now " + furnace.getTemperature());
                }).thenSucceed();
    }

    private static GameTestSequence repairStructure(GameTestHelper helper, WorkableMultiblockMachine machine,
                                                     BlockPos requiredBrick) {
        var porcelain = SteamCeramics.GALVANIZED_PORCELAIN_TILES.get();
        helper.assertBlockPresent(porcelain, requiredBrick);
        return helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Complete production blueprint must form"))
                .thenExecute(() -> helper.setBlock(requiredBrick, Blocks.AIR))
                .thenWaitUntil(() -> helper.assertFalse(machine.isFormed(), "Missing porcelain must break the structure"))
                .thenExecute(() -> helper.setBlock(requiredBrick, porcelain))
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Replacing the porcelain must restore formation"));
    }

    private static MetaMachine machineAt(GameTestHelper helper, BlockPos position) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(position));
        helper.assertTrue(machine != null, "Missing machine at " + position);
        return machine;
    }

    private static IItemHandler bus(GameTestHelper helper, int x, int y, int z) {
        return ((ItemBusPartMachine) machineAt(helper, new BlockPos(x, y, z))).getInventory();
    }

    private static void insert(GameTestHelper helper, IItemHandler input, int slot, ItemStack stack) {
        helper.assertTrue(!stack.isEmpty() && input.insertItem(slot, stack, false).isEmpty(),
                "Could not load " + stack + " into slot " + slot);
    }

    private static void assertBatch(GameTestHelper helper, WorkableMultiblockMachine machine, int duration) {
        var logic = machine.getRecipeLogic();
        helper.assertTrue(logic.isWorking() && logic.getDuration() == duration && logic.getLastRecipe().parallels == 1,
                "Expected one active operation of " + duration + " ticks, got " + logic.getStatus() + "/" + logic.getDuration());
    }

    private static void assertCold(GameTestHelper helper, IndustrialPrimitiveMachine machine, int auxiliaries) {
        helper.assertTrue(machine.getTemperature() == 300 && machine.getAuxiliaryCount() == auxiliaries,
                "Expected cold machine with " + auxiliaries + " auxiliaries");
    }

    private static void assertCount(GameTestHelper helper, IItemHandler inventory, ItemStack expected, int count) {
        int total = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            var stack = inventory.getStackInSlot(slot);
            if (stack.is(expected.getItem())) total += stack.getCount();
        }
        helper.assertTrue(total == count, "Expected " + count + " " + expected.getItem() + ", found " + total);
    }

    private static void assertEmpty(GameTestHelper helper, IItemHandler inventory) {
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            helper.assertTrue(inventory.getStackInSlot(slot).isEmpty(),
                    "All inputs must be consumed, remaining " + inventory.getStackInSlot(slot));
        }
    }
}
