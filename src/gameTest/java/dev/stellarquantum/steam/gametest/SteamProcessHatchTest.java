package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamWoodBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Real acceptance tests for the steam process hatches (the 16000 mB steam import/export hatches).
 *
 * <p><b>Measured:</b> only real machine state - the shipped blueprints, the actual
 * {@code gtceu:centrifuge/butane_separation} batch and its exact 1280 mB butane / 378 mB steam /
 * 1480 mB LPG debit/credit, the real part tanks and their capacities, and the live
 * {@code checkPatternWithLock()} result of the shipped multiblock patterns. <b>Test-only:</b> the
 * block swaps at documented blueprint coordinates. The hatch blocks are looked up by their
 * registered ids so no in-progress production registration field is referenced.</p>
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SteamProcessHatchTest {
    private static final String CENTRIFUGE_TEMPLATE = "steam_centrifuge";
    private static final String HAMMER_TEMPLATE = "steam_hammer";
    private static final String BREWING_TEMPLATE = "steam_brewing";

    private static final String IMPORT_HATCH = "steam_import_hatch";
    private static final String EXPORT_HATCH = "steam_export_hatch";
    private static final int TANK_CAPACITY = 16000;
    private static final int BUTANE_MB = 1280;
    private static final int STEAM_MB = 378;
    private static final int LPG_MB = 1480;

    // Test-body coordinates of the shipped steam_centrifuge blueprint.
    private static final BlockPos CENTRIFUGE_CONTROLLER = new BlockPos(2, 2, 0);
    private static final BlockPos CENTRIFUGE_STEAM = new BlockPos(2, 1, 0);
    private static final BlockPos CENTRIFUGE_INPUT = new BlockPos(1, 1, 0);
    private static final BlockPos CENTRIFUGE_OUTPUT = new BlockPos(3, 1, 0);
    private static final BlockPos CENTRIFUGE_FIFTH = new BlockPos(4, 1, 1);
    private static final BlockPos CENTRIFUGE_OTHER_INPUT = new BlockPos(1, 1, 1);
    private static final BlockPos CENTRIFUGE_OTHER_OUTPUT = new BlockPos(3, 1, 1);
    private static final BlockPos[] CENTRIFUGE_INPUT_PORTS = {
            new BlockPos(0, 1, 1), new BlockPos(1, 1, 1),
            new BlockPos(2, 1, 1), new BlockPos(3, 1, 1)};
    private static final BlockPos[] CENTRIFUGE_OUTPUT_PORTS = {
            new BlockPos(1, 1, 0), new BlockPos(3, 1, 0),
            new BlockPos(1, 2, 0), new BlockPos(3, 2, 0)};

    // Test-body coordinates of the shipped steam_hammer blueprint.
    private static final BlockPos HAMMER_CONTROLLER = new BlockPos(2, 1, 0);
    private static final BlockPos HAMMER_BRONZE_CASING = new BlockPos(0, 3, 2);

    // Test-body coordinates of the shipped steam_brewing blueprint.
    private static final BlockPos BREWING_CONTROLLER = new BlockPos(1, 3, 0);
    private static final BlockPos BREWING_INPUT = new BlockPos(0, 5, 0);
    private static final BlockPos BREWING_OUTPUT = new BlockPos(1, 2, 1);
    private static final BlockPos BREWING_C_PROBE = new BlockPos(1, 5, 0);
    private static final BlockPos BREWING_FIFTH = new BlockPos(2, 5, 1);
    private static final BlockPos[] BREWING_INPUT_PORTS = {
            new BlockPos(0, 5, 0), new BlockPos(1, 5, 0),
            new BlockPos(0, 5, 1), new BlockPos(1, 5, 1)};

    private SteamProcessHatchTest() {}

    /**
     * Replaces both stock LV process hatches of the shipped centrifuge with the new steam process
     * hatches, adds a second steam process inlet beside the original feed, and runs the real native
     * butane separation through them while the separate GTM steam energy hatch pays the energy steam.
     *
     * <p>The unpowered hold proves process/energy isolation: the exact steam charge parked in the
     * second process inlet cannot pay the fuel cost, so no LPG may appear and the GTM energy hatch
     * must stay empty until it is filled explicitly. Butane is deliberately not required to stay
     * unconsumed there, because GTM may reserve batch inputs while waiting for real energy; only the
     * process/energy separation is measured.</p>
     */
    @GameTest(template = CENTRIFUGE_TEMPLATE, timeoutTicks = 600)
    public static void runsNativeButaneSeparationThroughSteamProcessHatches(GameTestHelper helper) {
        Block importHatch = processHatchBlock(helper, IMPORT_HATCH);
        Block exportHatch = processHatchBlock(helper, EXPORT_HATCH);
        helper.setBlock(CENTRIFUGE_INPUT, importHatch);
        helper.setBlock(CENTRIFUGE_OUTPUT, exportHatch);
        helper.setBlock(CENTRIFUGE_OTHER_INPUT, importHatch);

        var rig = SteamOutputRetryRig.single(helper);
        final NotifiableFluidTank processSteam = hatch(helper, CENTRIFUGE_OTHER_INPUT,
                "second steam process import hatch").tank;
        helper.assertTrue(rig.machine().checkPatternWithLock(),
                "The shipped steam_centrifuge blueprint must match with both stock LV process hatches replaced "
                        + "and a second steam process inlet beside the original feed; " + rig.describe());

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the steam centrifuge to form with the new steam process hatches; "
                                + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getBlockState(CENTRIFUGE_INPUT).is(importHatch),
                            "The stock LV input hatch must really be replaced by the steam import hatch; "
                                    + rig.describe());
                    helper.assertTrue(helper.getBlockState(CENTRIFUGE_OUTPUT).is(exportHatch),
                            "The stock LV output hatch must really be replaced by the steam export hatch; "
                                    + rig.describe());
                    helper.assertTrue(helper.getBlockState(CENTRIFUGE_OTHER_INPUT).is(importHatch),
                            "The second process inlet beside the original feed must be a real steam import hatch; "
                                    + rig.describe());
                    helper.assertTrue(helper.getBlockState(CENTRIFUGE_STEAM).is(GTMachines.STEAM_HATCH.getBlock()),
                            "The steam centrifuge must keep its separate GTM steam energy hatch; "
                                    + rig.describe());
                    int importTanks = rig.fluidInput().getTanks();
                    int exportTanks = rig.fluidOutput().getTanks();
                    int importCapacity = rig.fluidInput().getTankCapacity(0);
                    int exportCapacity = rig.fluidOutput().getTankCapacity(0);
                    helper.assertTrue(importTanks == 1 && importCapacity == TANK_CAPACITY,
                            "The steam process import hatch must expose one " + TANK_CAPACITY + " mB tank, found "
                                    + importTanks + " tank(s) of " + importCapacity + " mB; " + rig.describe());
                    helper.assertTrue(exportTanks == 1 && exportCapacity == TANK_CAPACITY,
                            "The steam process export hatch must expose one " + TANK_CAPACITY + " mB tank, found "
                                    + exportTanks + " tank(s) of " + exportCapacity + " mB; " + rig.describe());
                    helper.assertTrue(processSteam.getTanks() == 1
                                    && processSteam.getTankCapacity(0) == TANK_CAPACITY,
                            "The second steam process inlet must expose one " + TANK_CAPACITY + " mB tank, found "
                                    + processSteam.getTanks() + " tank(s) of "
                                    + processSteam.getTankCapacity(0) + " mB; " + rig.describe());
                    helper.assertTrue(processSteam.getFluidInTank(0).isEmpty(),
                            "The second steam process inlet must start empty; " + rig.describe());
                    helper.assertTrue(rig.steam().fill(GTMaterials.Butane.getFluid(1), FluidAction.SIMULATE) == 0,
                            "The GTM energy steam tank must reject butane in a simulated fill; " + rig.describe());
                    helper.assertTrue(rig.steamAmount() == 0,
                            "The one separate real GTM steam energy hatch must start empty; " + rig.describe());
                    rig.fillButane(helper, BUTANE_MB);
                    helper.assertTrue(processSteam.fill(GTMaterials.Steam.getFluid(STEAM_MB), FluidAction.EXECUTE)
                                    == STEAM_MB,
                            "The second steam process inlet must accept the exact " + STEAM_MB
                                    + " mB process steam charge; " + rig.describe());
                })
                .thenIdle(30)
                .thenExecute(() -> {
                    var processNow = processSteam.getFluidInTank(0);
                    helper.assertTrue(!processNow.isEmpty()
                                    && processNow.getFluid() == GTMaterials.Steam.getFluid()
                                    && processNow.getAmount() == STEAM_MB,
                            "After the unpowered 30-tick hold the second process inlet must retain its exact "
                                    + STEAM_MB + " mB steam, found "
                                    + SteamOutputRetryRig.fluidText(processNow) + "; " + rig.describe());
                    helper.assertTrue(rig.lpg() == 0,
                            "Process steam must not pay the fuel: no LPG may appear during the unpowered hold, found "
                                    + rig.lpg() + " mB; " + rig.describe());
                    helper.assertTrue(rig.steamAmount() == 0,
                            "Process steam must not pay the fuel: the GTM energy hatch must stay empty, found "
                                    + rig.steamAmount() + " mB; " + rig.describe());
                })
                .thenExecute(() -> rig.fillSteam(helper, STEAM_MB))
                .thenWaitUntil(() -> helper.assertTrue(rig.logic().isWorking(),
                        "Waiting for the native centrifuge/butane_separation batch to start; " + rig.describe()))
                .thenExecute(() -> {
                    var recipe = rig.logic().getLastRecipe();
                    String found = recipe == null ? "none"
                            : recipe.id + " at " + recipe.parallels + " parallels, " + recipe.duration
                                    + " ticks and " + recipe.getInputEUt().getTotalEU() + " EU/t";
                    helper.assertTrue(recipe != null && GTCEu.id("centrifuge/butane_separation").equals(recipe.id)
                                    && recipe.parallels == 4 && recipe.duration == 7
                                    && recipe.getInputEUt().getTotalEU() == 27,
                            "Expected the native centrifuge/butane_separation batch at 4 parallels, 7 ticks and "
                                    + "27 EU/t, found " + found + "; " + rig.describe());
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.lpg() == LPG_MB,
                        "Waiting for exactly " + LPG_MB + " mB LPG in the new steam process outlet; "
                                + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.fluidInput().getFluidInTank(0).isEmpty(),
                            "The native batch must debit exactly the " + BUTANE_MB + " mB butane charge; "
                                    + rig.describe());
                    helper.assertTrue(rig.steamAmount() == 0,
                            "The native batch must debit exactly the " + STEAM_MB + " mB energy steam charge; "
                                    + rig.describe());
                    helper.assertTrue(rig.lpg() == LPG_MB,
                            "The new steam process outlet must hold exactly " + LPG_MB + " mB LPG; "
                                    + rig.describe());
                    var processNow = processSteam.getFluidInTank(0);
                    helper.assertTrue(!processNow.isEmpty()
                                    && processNow.getFluid() == GTMaterials.Steam.getFluid()
                                    && processNow.getAmount() == STEAM_MB,
                            "The process steam STILL must hold its exact " + STEAM_MB
                                    + " mB after the real batch, found "
                                    + SteamOutputRetryRig.fluidText(processNow) + "; " + rig.describe());
                })
                .thenIdle(15)
                .thenExecute(() -> {
                    helper.assertTrue(rig.lpg() == LPG_MB,
                            "No second paid output may land during the 15-tick hold; " + rig.describe());
                    helper.assertFalse(rig.logic().isWorking(),
                            "No second batch may start without another butane charge; " + rig.describe());
                    var processNow = processSteam.getFluidInTank(0);
                    helper.assertTrue(!processNow.isEmpty()
                                    && processNow.getFluid() == GTMaterials.Steam.getFluid()
                                    && processNow.getAmount() == STEAM_MB,
                            "The process steam STILL must hold its exact " + STEAM_MB + " mB at the end, found "
                                    + SteamOutputRetryRig.fluidText(processNow) + "; " + rig.describe());
                })
                .thenSucceed();
    }

    /**
     * Pattern rules of the new steam process hatches on the shipped centrifuge: a separate GTM
     * energy hatch is mandatory, a process hatch cannot replace it or be a second energy hatch, and
     * stock LV plus new process hatches share the four-input / four-output limits per direction.
     */
    @GameTest(template = CENTRIFUGE_TEMPLATE)
    public static void enforcesSteamProcessHatchLimits(GameTestHelper helper) {
        var machine = controller(helper, CENTRIFUGE_CONTROLLER, "steam centrifuge");
        var casing = GTBlocks.CASING_BRONZE_BRICKS.get();
        Block importHatch = processHatchBlock(helper, IMPORT_HATCH);
        Block exportHatch = processHatchBlock(helper, EXPORT_HATCH);
        Block oldImport = GTMachines.FLUID_IMPORT_HATCH[GTValues.LV].getBlock();
        Block oldExport = GTMachines.FLUID_EXPORT_HATCH[GTValues.LV].getBlock();
        Block energy = GTMachines.STEAM_HATCH.getBlock();

        helper.assertTrue(machine.checkPatternWithLock(),
                "The shipped steam_centrifuge blueprint must match before the swap");

        helper.setBlock(CENTRIFUGE_INPUT, importHatch);
        helper.setBlock(CENTRIFUGE_OUTPUT, exportHatch);
        helper.assertTrue(machine.checkPatternWithLock(),
                "Both new steam process hatches must be accepted at the stock LV process positions");
        helper.setBlock(CENTRIFUGE_INPUT, casing);
        helper.setBlock(CENTRIFUGE_OUTPUT, casing);
        helper.assertTrue(machine.checkPatternWithLock(),
                "The centrifuge must still match with no process fluid hatches");

        // The GTM energy hatch is separate: two steam-filled process hatches cannot replace it.
        helper.setBlock(CENTRIFUGE_OTHER_INPUT, importHatch);
        helper.setBlock(CENTRIFUGE_OTHER_OUTPUT, exportHatch);
        helper.setBlock(CENTRIFUGE_STEAM, casing);
        var processInput = hatch(helper, CENTRIFUGE_OTHER_INPUT, "steam process import hatch").tank;
        helper.assertTrue(processInput.fill(GTMaterials.Steam.getFluid(TANK_CAPACITY),
                        FluidAction.EXECUTE) == TANK_CAPACITY,
                "The steam process import hatch must accept a full 16000 mB steam charge");
        helper.assertFalse(machine.checkPatternWithLock(),
                "A steam-filled process inlet must not replace the removed GTM energy hatch");
        helper.setBlock(CENTRIFUGE_STEAM, energy);
        helper.assertTrue(machine.checkPatternWithLock(), "Restoring the GTM energy hatch must match");

        helper.setBlock(CENTRIFUGE_OTHER_OUTPUT, energy);
        helper.assertFalse(machine.checkPatternWithLock(),
                "A second GTM energy hatch in a process position must be rejected");
        helper.setBlock(CENTRIFUGE_OTHER_OUTPUT, exportHatch);
        helper.assertTrue(machine.checkPatternWithLock(), "Restoring the steam process outlet must match");

        helper.setBlock(CENTRIFUGE_OTHER_INPUT, casing);
        helper.setBlock(CENTRIFUGE_OTHER_OUTPUT, casing);
        helper.assertTrue(machine.checkPatternWithLock(),
                "Clearing the alternate process positions must match again");

        // Two stock LV and two new process inlets share the four-input limit.
        for (int i = 0; i < CENTRIFUGE_INPUT_PORTS.length; i++) {
            helper.setBlock(CENTRIFUGE_INPUT_PORTS[i], i < 2 ? oldImport : importHatch);
        }
        helper.assertTrue(machine.checkPatternWithLock(),
                "Two stock LV and two steam process inlets must fit as four input hatches");
        helper.setBlock(CENTRIFUGE_FIFTH, importHatch);
        helper.assertFalse(machine.checkPatternWithLock(), "A fifth steam process inlet must fail");
        helper.setBlock(CENTRIFUGE_FIFTH, oldImport);
        helper.assertFalse(machine.checkPatternWithLock(), "A fifth stock LV inlet must fail too");
        helper.setBlock(CENTRIFUGE_FIFTH, casing);
        helper.assertTrue(machine.checkPatternWithLock(),
                "Removing the fifth inlet must restore the four-inlet layout");

        // Two stock LV and two new process outlets share the four-output limit, simultaneously.
        helper.setBlock(CENTRIFUGE_OUTPUT_PORTS[0], oldExport);
        helper.setBlock(CENTRIFUGE_OUTPUT_PORTS[1], exportHatch);
        helper.setBlock(CENTRIFUGE_OUTPUT_PORTS[2], oldExport);
        helper.setBlock(CENTRIFUGE_OUTPUT_PORTS[3], exportHatch);
        helper.assertTrue(machine.checkPatternWithLock(),
                "Two stock LV and two steam process outlets beside the mixed inlets must match simultaneously");
        helper.setBlock(CENTRIFUGE_FIFTH, exportHatch);
        helper.assertFalse(machine.checkPatternWithLock(),
                "A fifth steam process outlet must fail independently");
        helper.setBlock(CENTRIFUGE_FIFTH, oldExport);
        helper.assertFalse(machine.checkPatternWithLock(), "A fifth stock LV outlet must fail independently");
        helper.setBlock(CENTRIFUGE_FIFTH, casing);
        helper.assertTrue(machine.checkPatternWithLock(),
                "Removing the fifth outlet must restore the four-outlet layout");
        helper.setBlock(CENTRIFUGE_FIFTH, oldImport);
        helper.assertFalse(machine.checkPatternWithLock(),
                "A fifth inlet beside the four outlets must still fail");
        helper.setBlock(CENTRIFUGE_FIFTH, casing);
        helper.assertTrue(machine.checkPatternWithLock(),
                "Removing the fifth inlet must restore the simultaneous layout");
        helper.succeed();
    }

    /**
     * Forbidden-family probe: the shipped steam_hammer allows no fluid ports at all, so neither new
     * steam process hatch may replace one of its real bronze casing blocks.
     */
    @GameTest(template = HAMMER_TEMPLATE)
    public static void rejectsSteamProcessHatchesOnShippedHammer(GameTestHelper helper) {
        var machine = controller(helper, HAMMER_CONTROLLER, "steam hammer");
        var casing = GTBlocks.CASING_BRONZE_BRICKS.get();
        Block importHatch = processHatchBlock(helper, IMPORT_HATCH);
        Block exportHatch = processHatchBlock(helper, EXPORT_HATCH);

        helper.assertTrue(machine.checkPatternWithLock(), "The shipped steam_hammer blueprint must match");
        helper.assertTrue(helper.getBlockState(HAMMER_BRONZE_CASING).is(casing),
                "The forbidden-family probe must be a real bronze casing in the shipped steam_hammer");

        helper.setBlock(HAMMER_BRONZE_CASING, importHatch);
        helper.assertFalse(machine.checkPatternWithLock(),
                "A steam process import hatch must be forbidden in the fluid-free steam_hammer");
        helper.setBlock(HAMMER_BRONZE_CASING, casing);
        helper.assertTrue(machine.checkPatternWithLock(), "Restoring the bronze casing must match");

        helper.setBlock(HAMMER_BRONZE_CASING, exportHatch);
        helper.assertFalse(machine.checkPatternWithLock(),
                "A steam process export hatch must be forbidden in the fluid-free steam_hammer");
        helper.setBlock(HAMMER_BRONZE_CASING, casing);
        helper.assertTrue(machine.checkPatternWithLock(), "Restoring the bronze casing must match again");
        helper.succeed();
    }

    /**
     * The shipped steam_brewing keeps its specialised roles: the central drain O accepts a process
     * outlet only, general vat walls C accept process inlets only, and regular plus steam process
     * inlets share the four-slot input limit.
     */
    @GameTest(template = BREWING_TEMPLATE)
    public static void respectsBrewingProcessFluidRoles(GameTestHelper helper) {
        var machine = controller(helper, BREWING_CONTROLLER, "steam brewing vat");
        var wall = SteamWoodBlocks.SEALED_WOOD_WALL.get();
        Block importHatch = processHatchBlock(helper, IMPORT_HATCH);
        Block exportHatch = processHatchBlock(helper, EXPORT_HATCH);
        Block oldImport = GTMachines.FLUID_IMPORT_HATCH[GTValues.LV].getBlock();
        Block oldExport = GTMachines.FLUID_EXPORT_HATCH[GTValues.LV].getBlock();

        helper.assertTrue(machine.checkPatternWithLock(), "The shipped steam_brewing blueprint must match");
        helper.assertTrue(helper.getBlockState(BREWING_OUTPUT).is(oldExport),
                "The central drain must be the shipped LV process fluid outlet");

        // O (the central drain) accepts a process outlet only, never a process inlet.
        helper.setBlock(BREWING_OUTPUT, exportHatch);
        helper.assertTrue(machine.checkPatternWithLock(),
                "The central drain must accept a steam process outlet");
        helper.setBlock(BREWING_OUTPUT, importHatch);
        helper.assertFalse(machine.checkPatternWithLock(),
                "The central drain must reject a steam process inlet");
        helper.setBlock(BREWING_OUTPUT, oldExport);
        helper.assertTrue(machine.checkPatternWithLock(), "Restoring the central drain outlet must match");

        // A general C wall accepts a process inlet only, never a process outlet.
        helper.setBlock(BREWING_C_PROBE, exportHatch);
        helper.assertFalse(machine.checkPatternWithLock(),
                "A general vat wall must reject a steam process outlet");
        helper.setBlock(BREWING_C_PROBE, wall);
        helper.assertTrue(machine.checkPatternWithLock(), "Restoring the sealed wood wall must match");
        helper.setBlock(BREWING_INPUT, importHatch);
        helper.assertTrue(machine.checkPatternWithLock(),
                "A general vat wall must accept a steam process inlet");
        helper.setBlock(BREWING_INPUT, oldImport);

        // The four C slots accept a mix of stock LV and steam process inputs.
        for (int i = 0; i < BREWING_INPUT_PORTS.length; i++) {
            helper.setBlock(BREWING_INPUT_PORTS[i], i < 2 ? oldImport : importHatch);
        }
        helper.assertTrue(machine.checkPatternWithLock(),
                "Two stock LV and two steam process inlets must fit as four vat wall inputs");
        helper.setBlock(BREWING_FIFTH, importHatch);
        helper.assertFalse(machine.checkPatternWithLock(), "A fifth steam process inlet must fail");
        helper.setBlock(BREWING_FIFTH, oldImport);
        helper.assertFalse(machine.checkPatternWithLock(), "A fifth stock LV inlet must fail too");
        helper.setBlock(BREWING_FIFTH, wall);
        helper.assertTrue(machine.checkPatternWithLock(),
                "Removing the fifth inlet must restore the four-inlet layout");
        helper.succeed();
    }

    private static Block processHatchBlock(GameTestHelper helper, String path) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
        Block block = BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
        helper.assertTrue(block != null, "Missing registered steam process hatch block " + id);
        return block;
    }

    private static SteamParallelMultiblockMachine controller(GameTestHelper helper, BlockPos pos, String label) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(machine instanceof SteamParallelMultiblockMachine,
                "Expected the " + label + " controller at " + pos + " but found " + machine);
        return (SteamParallelMultiblockMachine) machine;
    }

    private static FluidHatchPartMachine hatch(GameTestHelper helper, BlockPos pos, String label) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(machine instanceof FluidHatchPartMachine,
                "Expected the " + label + " at " + pos + " but found " + machine);
        return (FluidHatchPartMachine) machine;
    }
}
