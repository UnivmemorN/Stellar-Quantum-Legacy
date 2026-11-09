package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import dev.stellarquantum.steam.LargeFluidTankMachine;
import dev.stellarquantum.steam.UtilityBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import com.gregtechceu.gtceu.api.transfer.fluid.IFluidHandlerModifiable;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * The 1.9 large fluid tank transfers through its two hatches without gain or loss, exposes a real
 * bidirectional fluid handler on the controller, and keeps its contents across a broken shell and
 * an NBT reload.
 */
@GameTestHolder("stellar_quantum_steam")
@PrefixGameTestTemplate(false)
public class LargeFluidTankTest {
    private static final BlockPos CONTROLLER = new BlockPos(1, 1, 0);
    private static final BlockPos IMPORT_HATCH = new BlockPos(1, 2, 0);
    private static final BlockPos EXPORT_HATCH = new BlockPos(1, 3, 1);
    private static final BlockPos SIDE_WALL = new BlockPos(0, 2, 1);

    @GameTest(template = "large_fluid_tank", timeoutTicks = 400)
    public static void transfersThroughHatchesWithoutLoss(GameTestHelper helper) {
        LargeFluidTankMachine machine = controller(helper);
        FluidHatchPartMachine input = UtilityTestRig.fluidHatch(helper, IMPORT_HATCH);
        FluidHatchPartMachine output = UtilityTestRig.fluidHatch(helper, EXPORT_HATCH);
        FluidStack taggedWater = new FluidStack(Fluids.WATER, 8000);
        CompoundTag fluidData = new CompoundTag();
        fluidData.putString("batch", "tank-transfer-regression");
        taggedWater.setTag(fluidData);
        FluidStack fullOutput = taggedWater.copy();
        fullOutput.setAmount(output.tank.getTankCapacity(0));

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Waiting for the large fluid tank"))
                .thenExecute(() -> {
                    helper.assertTrue(machine.getStorageCapacity() == 16000,
                            "The 3x3x3 tank must hold 16000 mB, found " + machine.getStorageCapacity());
                    helper.assertTrue(output.tank.fillInternal(
                                    fullOutput,
                                    FluidAction.EXECUTE) == output.tank.getTankCapacity(0),
                            "The export hatch must accept a full water buffer");
                    helper.assertTrue(input.tank.fillInternal(taggedWater.copy(),
                                    FluidAction.EXECUTE) == 8000,
                            "The import hatch must accept 8000 mB");
                })
                .thenWaitUntil(() -> helper.assertTrue(machine.getStoredAmount() == 8000,
                        "Waiting for the import hatch to drain into the store"))
                .thenExecute(() -> {
                    helper.assertTrue(input.tank.getFluidInTank(0).getAmount() == 0,
                            "The import hatch must be empty after the transfer");
                    helper.assertTrue(machine.getStoredFluid().getFluid() == Fluids.WATER,
                            "The store must contain water");
                    helper.assertTrue(machine.getStoredFluid().isFluidEqual(taggedWater),
                            "Importing a tagged fluid must preserve its data");
                    helper.assertTrue(output.tank.getFluidInTank(0).getAmount() ==
                                    output.tank.getTankCapacity(0),
                            "A full export hatch must not be overfilled");
                })
                .thenExecute(() -> {
                    FluidStack drained = output.tank.drainInternal(
                            fullOutput.copy(),
                            FluidAction.EXECUTE);
                    helper.assertTrue(drained.getAmount() == output.tank.getTankCapacity(0),
                            "The export hatch must be drainable");
                })
                .thenWaitUntil(() -> helper.assertTrue(machine.getStoredAmount() == 0,
                        "Waiting for the store to fill the export hatch"))
                .thenExecute(() -> {
                    helper.assertTrue(output.tank.getFluidInTank(0).getAmount() == 8000,
                            "The drained water must reappear in the export hatch, found " +
                                    output.tank.getFluidInTank(0).getAmount());
                    helper.assertTrue(input.tank.getFluidInTank(0).getAmount() == 0,
                            "No water may be created by the transfer");
                    helper.assertTrue(output.tank.getFluidInTank(0).isFluidEqual(taggedWater),
                            "Exporting a tagged fluid must preserve its data");
                })
                .thenSucceed();
    }

    private static LargeFluidTankMachine controller(GameTestHelper helper) {
        return UtilityTestRig.tank(helper, CONTROLLER);
    }

    @GameTest(template = "large_fluid_tank", timeoutTicks = 300)
    public static void controllerExposesBidirectionalFluidCapability(GameTestHelper helper) {
        LargeFluidTankMachine machine = controller(helper);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Waiting for the large fluid tank"))
                .thenExecute(() -> {
                    IFluidHandlerModifiable capability = machine.getFluidHandlerCap(null, false);
                    helper.assertTrue(capability != null, "The controller must expose a fluid handler");
                    helper.assertTrue(capability.fill(new FluidStack(Fluids.WATER, 4000),
                            FluidAction.EXECUTE) == 4000, "The capability must accept water");
                    helper.assertTrue(machine.getStoredAmount() == 4000,
                            "The capability fill must reach the store");
                    FluidStack drained = capability.drain(new FluidStack(Fluids.WATER, 1500),
                            FluidAction.EXECUTE);
                    helper.assertTrue(drained.getAmount() == 1500,
                            "The capability must drain water");
                    helper.assertTrue(machine.getStoredAmount() == 2500,
                            "The capability drain must reduce the store");
                    helper.assertTrue(capability.drain(new FluidStack(Fluids.LAVA, 1),
                            FluidAction.EXECUTE).isEmpty(),
                            "A mismatched fluid must not be drained from the store");
                })
                .thenSucceed();
    }

    @GameTest(template = "large_fluid_tank", timeoutTicks = 400)
    public static void keepsStoredFluidAcrossShellBreakAndReload(GameTestHelper helper) {
        LargeFluidTankMachine machine = controller(helper);
        FluidHatchPartMachine output = UtilityTestRig.fluidHatch(helper, EXPORT_HATCH);
        CompoundTag[] saved = new CompoundTag[1];
        FluidStack taggedWater = new FluidStack(Fluids.WATER, 5000);
        CompoundTag waterData = new CompoundTag();
        waterData.putString("batch", "tank-reload-regression");
        taggedWater.setTag(waterData);
        int[] outputCapacity = new int[1];

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Waiting for the large fluid tank"))
                .thenExecute(() -> {
                    outputCapacity[0] = output.tank.getTankCapacity(0);
                    FluidStack lava = new FluidStack(Fluids.LAVA, outputCapacity[0]);
                    helper.assertTrue(output.tank.fillInternal(lava, FluidAction.EXECUTE) ==
                                    outputCapacity[0],
                            "The export hatch must accept a full incompatible lava lock");
                    IFluidHandlerModifiable capability = machine.getFluidHandlerCap(null, false);
                    helper.assertTrue(capability.fill(taggedWater.copy(), FluidAction.EXECUTE) == 5000,
                            "The store must accept 5000 mB of tagged water");
                    assertStoredWater(helper, machine, taggedWater, "after the initial fill");
                    assertOutputLava(helper, output, outputCapacity[0], "after the initial fill");
                    helper.setBlock(SIDE_WALL, Blocks.AIR);
                })
                .thenWaitUntil(() -> helper.assertFalse(machine.isFormed(),
                        "Breaking a tank wall must invalidate the tank"))
                .thenExecute(() -> {
                    assertStoredWater(helper, machine, taggedWater, "while the shell is broken");
                    assertOutputLava(helper, output, outputCapacity[0], "while the shell is broken");
                    helper.setBlock(SIDE_WALL, UtilityBlocks.TANK_WALL.get());
                })
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Waiting for the tank to reform"))
                .thenExecute(() -> {
                    assertStoredWater(helper, machine, taggedWater, "after the shell is repaired");
                    assertOutputLava(helper, output, outputCapacity[0], "after the shell is repaired");
                    saved[0] = new CompoundTag();
                    machine.saveToItem(saved[0]);
                    helper.assertFalse(saved[0].isEmpty(), "Saving the tank must write its contents");
                    helper.assertTrue(saved[0].contains("StoredAmount") &&
                                    saved[0].contains("StoredFluid"),
                            "The saved NBT must contain the tank ledger keys");
                    helper.assertTrue(saved[0].getLong("StoredAmount") == 5000,
                            "The saved NBT must record the complete 5000 mB volume, found " +
                                    saved[0].getLong("StoredAmount"));
                    FluidStack savedFluid = FluidStack.loadFluidStackFromNBT(
                            saved[0].getCompound("StoredFluid"));
                    helper.assertTrue(savedFluid != null && savedFluid.isFluidEqual(taggedWater),
                            "The saved NBT must record the tagged water identity, found " +
                                    savedFluid);
                    IFluidHandlerModifiable capability = machine.getFluidHandlerCap(null, false);
                    FluidStack drained = capability.drain(5000, FluidAction.EXECUTE);
                    helper.assertTrue(drained.getAmount() == 5000 &&
                                    drained.isFluidEqual(taggedWater),
                            "The test must empty the complete tagged water store, found " +
                                    drained.getAmount() + " mB");
                    helper.assertTrue(machine.getStoredAmount() == 0,
                            "Draining the store must leave it empty, found " +
                                    machine.getStoredAmount());
                    assertOutputLava(helper, output, outputCapacity[0],
                            "after draining the controller");
                })
                .thenExecute(() -> {
                    machine.loadFromItem(saved[0]);
                    assertStoredWater(helper, machine, taggedWater, "after loading the saved NBT");
                    assertOutputLava(helper, output, outputCapacity[0],
                            "after loading the saved NBT");
                })
                .thenSucceed();
    }

    @GameTest(template = "large_fluid_tank", timeoutTicks = 400)
    public static void openExportHatchReceivesStoredVolumeAndKeepsLedger(GameTestHelper helper) {
        LargeFluidTankMachine machine = controller(helper);
        FluidHatchPartMachine output = UtilityTestRig.fluidHatch(helper, EXPORT_HATCH);
        CompoundTag[] saved = new CompoundTag[1];
        FluidStack taggedWater = new FluidStack(Fluids.WATER, 5000);
        CompoundTag waterData = new CompoundTag();
        waterData.putString("batch", "tank-open-export-regression");
        taggedWater.setTag(waterData);

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Waiting for the large fluid tank"))
                .thenExecute(() -> {
                    IFluidHandlerModifiable capability = machine.getFluidHandlerCap(null, false);
                    helper.assertTrue(capability.fill(taggedWater.copy(), FluidAction.EXECUTE) == 5000,
                            "The store must accept 5000 mB of tagged water");
                    helper.assertTrue(machine.getStoredAmount() == 5000,
                            "The controller must hold the complete volume before the transfer");
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(machine.isFormed(),
                            "The tank must remain formed while waiting for the export transfer");
                    helper.assertTrue(machine.getStoredAmount() == 0,
                            "Waiting for the store to empty into the export hatch, found " +
                                    machine.getStoredAmount());
                    helper.assertTrue(output.tank.getFluidInTank(0).getAmount() == 5000,
                            "Waiting for the export hatch to receive 5000 mB, found " +
                                    output.tank.getFluidInTank(0).getAmount());
                })
                .thenExecute(() -> {
                    helper.assertTrue(output.tank.getFluidInTank(0).isFluidEqual(taggedWater),
                            "The open export hatch must receive the tagged water identity");
                    helper.assertTrue(machine.getStoredAmount() +
                                    output.tank.getFluidInTank(0).getAmount() == 5000,
                            "The controller and export hatch together must hold exactly 5000 mB");
                    saved[0] = new CompoundTag();
                    machine.saveToItem(saved[0]);
                    helper.assertFalse(saved[0].isEmpty(), "Saving the empty controller must write NBT");
                    helper.assertTrue(saved[0].contains("StoredAmount") &&
                                    saved[0].contains("StoredFluid"),
                            "The saved NBT must contain the controller ledger keys");
                    helper.assertTrue(saved[0].getLong("StoredAmount") == 0,
                            "After the transfer the saved controller volume must be 0, found " +
                                    saved[0].getLong("StoredAmount"));
                    FluidStack savedFluid = FluidStack.loadFluidStackFromNBT(
                            saved[0].getCompound("StoredFluid"));
                    helper.assertTrue(savedFluid == null || savedFluid.isEmpty(),
                            "After the transfer the saved controller identity must be empty");
                    machine.loadFromItem(saved[0]);
                    helper.assertTrue(machine.getStoredAmount() == 0,
                            "Loading the saved NBT must keep the controller at 0 mB, found " +
                                    machine.getStoredAmount());
                    helper.assertTrue(output.tank.getFluidInTank(0).getAmount() == 5000 &&
                                    output.tank.getFluidInTank(0).isFluidEqual(taggedWater),
                            "The export hatch must keep the complete tagged volume after the reload");
                })
                .thenSucceed();
    }

    private static void assertStoredWater(GameTestHelper helper, LargeFluidTankMachine machine,
            FluidStack expected, String context) {
        helper.assertTrue(machine.getStoredAmount() == expected.getAmount(),
                context + ": expected " + expected.getAmount() + " mB in the store, found " +
                        machine.getStoredAmount());
        helper.assertTrue(machine.getStoredFluid().isFluidEqual(expected),
                context + ": the store must keep the tagged water identity, found " +
                        machine.getStoredFluid().getAmount() + " mB with tag " +
                        machine.getStoredFluid().getTag());
    }

    private static void assertOutputLava(GameTestHelper helper, FluidHatchPartMachine output,
            int capacity, String context) {
        FluidStack actual = output.tank.getFluidInTank(0);
        helper.assertTrue(actual.getFluid() == Fluids.LAVA && actual.getAmount() == capacity,
                context + ": the export hatch must stay blocked by " + capacity +
                        " mB of lava, found " + actual.getAmount() + " mB of " +
                        actual.getFluid());
    }
}
