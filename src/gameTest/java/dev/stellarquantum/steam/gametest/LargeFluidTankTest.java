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
        CompoundTag[] saved = new CompoundTag[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Waiting for the large fluid tank"))
                .thenExecute(() -> {
                    IFluidHandlerModifiable capability = machine.getFluidHandlerCap(null, false);
                    helper.assertTrue(capability.fill(new FluidStack(Fluids.WATER, 5000),
                            FluidAction.EXECUTE) == 5000, "The store must accept 5000 mB");
                    helper.setBlock(SIDE_WALL, Blocks.AIR);
                })
                .thenWaitUntil(() -> helper.assertFalse(machine.isFormed(),
                        "Breaking a tank wall must invalidate the tank"))
                .thenExecute(() -> {
                    helper.assertTrue(machine.getStoredAmount() == 5000,
                            "Breaking the shell must keep the stored fluid");
                    helper.setBlock(SIDE_WALL, UtilityBlocks.TANK_WALL.get());
                })
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Waiting for the tank to reform"))
                .thenExecute(() -> {
                    saved[0] = new CompoundTag();
                    machine.saveToItem(saved[0]);
                    helper.assertFalse(saved[0].isEmpty(), "Saving the tank must write its contents");
                    IFluidHandlerModifiable capability = machine.getFluidHandlerCap(null, false);
                    helper.assertTrue(capability.drain(5000, FluidAction.EXECUTE).getAmount() == 5000,
                            "The test must be able to empty the store before reloading");
                })
                .thenExecute(() -> {
                    machine.loadFromItem(saved[0]);
                    helper.assertTrue(machine.getStoredAmount() == 5000,
                            "Loading the saved NBT must restore the stored amount, found " +
                                    machine.getStoredAmount());
                    helper.assertTrue(machine.getStoredFluid().getFluid() == Fluids.WATER,
                            "Loading the saved NBT must restore the stored fluid");
                })
                .thenSucceed();
    }
}
