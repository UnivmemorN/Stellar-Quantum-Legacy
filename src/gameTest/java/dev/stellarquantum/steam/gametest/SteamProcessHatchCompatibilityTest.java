package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamProcessHatches;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Structural compatibility of {@link SteamProcessHatches} with the shipped steam blueprints.
 *
 * <p>These are real pattern tests only: they drive the shipped template, swap the stock LV
 * process hatches for the production process hatches, and observe the controller's own
 * {@code checkPatternWithLock()} and real attached parts. The recipe behaviour of the process
 * hatches is covered by the dedicated recipe tests and is intentionally not repeated here.</p>
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SteamProcessHatchCompatibilityTest {

    private static final int PORT_TANK_CAPACITY_MB = 16000;
    private static final int FIXTURE_WATER_MB = 353;

    private SteamProcessHatchCompatibilityTest() {}

    @GameTest(template = "steam_mixer", timeoutTicks = 300)
    public static void shippedMixerAcceptsSteamProcessHatchesAtStockLvFluidPorts(GameTestHelper helper) {
        assertStockLvPortsTakeProcessHatches(helper, "steam_mixer", new BlockPos(2, 2, 0),
                new BlockPos(1, 1, 0), new BlockPos(3, 1, 0));
    }

    @GameTest(template = "steam_ore_washer", timeoutTicks = 300)
    public static void shippedOreWasherAcceptsSteamProcessHatchesAtStockLvFluidPorts(GameTestHelper helper) {
        assertStockLvPortsTakeProcessHatches(helper, "steam_ore_washer", new BlockPos(7, 2, 1),
                new BlockPos(8, 1, 1), new BlockPos(6, 1, 1));
    }

    /**
     * The shipped lava furnace admits the generic GTM {@code EXPORT_FLUIDS} ability at its one
     * fluid output. The process hatches must not masquerade as that generic ability, so their
     * export *and* import variants must both be rejected there. Restoring the stock LV hatch
     * proves the rejection is specific to the process hatches.
     */
    @GameTest(template = "steam_lava_furnace", timeoutTicks = 300)
    public static void shippedLavaFurnaceRejectsSteamProcessHatchesAtItsStockLvFluidOutput(GameTestHelper helper) {
        BlockPos outlet = new BlockPos(2, 2, 2);
        var machine = controller(helper, new BlockPos(1, 2, 0), "steam_lava_furnace");
        var stockExport = GTMachines.FLUID_EXPORT_HATCH[GTValues.LV];
        BlockState stockState = helper.getBlockState(outlet);

        helper.assertTrue(machine.checkPatternWithLock(),
                "The shipped steam_lava_furnace must match with its stock LV fluid output hatch");
        helper.assertTrue(stockState.is(stockExport.getBlock()),
                "The lava furnace fluid outlet must start as the stock LV output hatch, found " + stockState);

        helper.setBlock(outlet, SteamProcessHatches.EXPORT_HATCH.getBlock().defaultBlockState());
        helper.assertFalse(machine.checkPatternWithLock(),
                "A steam process output hatch must not satisfy the lava furnace's generic EXPORT_FLUIDS slot");

        helper.setBlock(outlet, SteamProcessHatches.IMPORT_HATCH.getBlock().defaultBlockState());
        helper.assertFalse(machine.checkPatternWithLock(),
                "A steam process input hatch must also be rejected by the lava furnace's fluid output slot");

        helper.setBlock(outlet, stockState);
        helper.assertTrue(machine.checkPatternWithLock(),
                "Restoring the stock LV fluid output hatch must make the lava furnace match again");
        helper.succeed();
    }

    /**
     * GTM's screwdriver can reverse its ordinary LV fluid hatches. The two steam process ports
     * retain their crafted direction, block entity and stored fluid when that action is attempted.
     */
    @GameTest(template = "steam_mixer")
    public static void installedProcessPortsRefuseSwapIoAndKeepTheirBlockEntityAndTank(GameTestHelper helper) {
        BlockPos importPos = new BlockPos(1, 1, 0);
        BlockPos exportPos = new BlockPos(3, 1, 0);
        helper.assertTrue(helper.getBlockState(importPos).is(GTMachines.FLUID_IMPORT_HATCH[GTValues.LV].getBlock()),
                "The steam_mixer must ship its stock LV fluid input at " + importPos + ", found "
                        + helper.getBlockState(importPos));
        helper.assertTrue(helper.getBlockState(exportPos).is(GTMachines.FLUID_EXPORT_HATCH[GTValues.LV].getBlock()),
                "The steam_mixer must ship its stock LV fluid output at " + exportPos + ", found "
                        + helper.getBlockState(exportPos));

        helper.setBlock(importPos, SteamProcessHatches.IMPORT_HATCH.getBlock().defaultBlockState());
        helper.setBlock(exportPos, SteamProcessHatches.EXPORT_HATCH.getBlock().defaultBlockState());
        var input = processHatch(helper, importPos, SteamProcessHatches.IMPORT_HATCH, "input");
        var output = processHatch(helper, exportPos, SteamProcessHatches.EXPORT_HATCH, "output");
        loadInternalTank(helper, input, "input");
        loadInternalTank(helper, output, "output");

        helper.assertFalse(input.swapIO(),
                "swapIO() on the installed steam process input must not upgrade it into a stock GTM hatch");
        helper.assertFalse(output.swapIO(),
                "swapIO() on the installed steam process output must not upgrade it into a stock GTM hatch");
        assertSwapIoLeftPortUntouched(helper, importPos, input, SteamProcessHatches.IMPORT_HATCH, "input");
        assertSwapIoLeftPortUntouched(helper, exportPos, output, SteamProcessHatches.EXPORT_HATCH, "output");
        helper.succeed();
    }

    private static FluidHatchPartMachine processHatch(GameTestHelper helper, BlockPos relative,
                                                      MachineDefinition expected, String label) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(relative));
        helper.assertTrue(machine instanceof FluidHatchPartMachine hatch && hatch.getDefinition() == expected,
                "Expected the installed steam process " + label + " " + expected + " at " + relative
                        + ", found " + machine);
        return (FluidHatchPartMachine) machine;
    }

    /** Test fixture: write the charge straight into the internal tank, past capability gating. */
    private static void loadInternalTank(GameTestHelper helper, FluidHatchPartMachine hatch, String label) {
        int accepted = hatch.tank.fillInternal(new FluidStack(Fluids.WATER, FIXTURE_WATER_MB),
                FluidAction.EXECUTE);
        helper.assertTrue(accepted == FIXTURE_WATER_MB,
                "The installed steam process " + label + " must take exactly " + FIXTURE_WATER_MB
                        + " mB water into its internal tank, accepted " + accepted);
    }

    private static void assertSwapIoLeftPortUntouched(GameTestHelper helper, BlockPos relative,
                                                      FluidHatchPartMachine hatch,
                                                      MachineDefinition expected, String label) {
        BlockState state = helper.getBlockState(relative);
        helper.assertTrue(state.is(expected.getBlock()),
                "swapIO() must keep the registered " + expected + " block at " + relative + ", found " + state);
        helper.assertTrue(processHatch(helper, relative, expected, label) == hatch,
                "swapIO() must keep the installed " + label + " block entity instead of creating a new machine");
        int capacity = hatch.tank.getTankCapacity(0);
        helper.assertTrue(capacity == PORT_TANK_CAPACITY_MB,
                "swapIO() must keep the " + label + " internal capacity at " + PORT_TANK_CAPACITY_MB
                        + " mB, found " + capacity);
        FluidStack stored = hatch.tank.getFluidInTank(0);
        helper.assertTrue(stored.getFluid() == Fluids.WATER && stored.getAmount() == FIXTURE_WATER_MB,
                "swapIO() must keep exactly " + FIXTURE_WATER_MB + " mB water in the " + label
                        + " internal tank, found " + stored);
    }

    private static void assertStockLvPortsTakeProcessHatches(GameTestHelper helper, String blueprint,
                                                             BlockPos controllerPos, BlockPos stockImportPos,
                                                             BlockPos stockExportPos) {
        var machine = controller(helper, controllerPos, blueprint);
        var stockImport = GTMachines.FLUID_IMPORT_HATCH[GTValues.LV];
        var stockExport = GTMachines.FLUID_EXPORT_HATCH[GTValues.LV];
        var processImport = SteamProcessHatches.IMPORT_HATCH;
        var processExport = SteamProcessHatches.EXPORT_HATCH;

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Waiting for the shipped " + blueprint + " blueprint to form with its stock LV fluid hatches"))
                .thenExecute(() -> {
                    helper.assertTrue(machine.checkPatternWithLock() &&
                                    hasPart(helper, machine, stockImportPos, stockImport) &&
                                    hasPart(helper, machine, stockExportPos, stockExport),
                            "The shipped " + blueprint + " must attach its stock LV fluid input and output");

                    helper.setBlock(stockImportPos, processImport.getBlock().defaultBlockState());
                    helper.setBlock(stockExportPos, processExport.getBlock().defaultBlockState());
                    helper.assertTrue(machine.checkPatternWithLock(),
                            "The steam process import/export hatches must be accepted at the stock LV positions of " +
                                    blueprint);
                })
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed() &&
                                hasPart(helper, machine, stockImportPos, processImport) &&
                                hasPart(helper, machine, stockExportPos, processExport),
                        "Waiting for both real steam process hatch parts to attach in " + blueprint))
                .thenSucceed();
    }

    private static MultiblockControllerMachine controller(GameTestHelper helper, BlockPos pos, String label) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(machine instanceof MultiblockControllerMachine,
                "Expected the " + label + " controller at " + pos + " but found " + machine);
        return (MultiblockControllerMachine) machine;
    }

    private static boolean hasPart(GameTestHelper helper, MultiblockControllerMachine machine,
                                   BlockPos relative, MachineDefinition definition) {
        BlockPos absolute = helper.absolutePos(relative);
        return machine.getParts().stream().anyMatch(part ->
                part.self().getPos().equals(absolute) && part.self().getDefinition() == definition);
    }
}
