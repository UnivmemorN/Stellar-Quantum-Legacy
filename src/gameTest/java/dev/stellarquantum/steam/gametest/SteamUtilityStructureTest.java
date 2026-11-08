package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import dev.stellarquantum.steam.SteamSolarBoilerMachine;
import dev.stellarquantum.steam.SteamWaterPumpMachine;
import dev.stellarquantum.steam.LargeFluidTankMachine;
import dev.stellarquantum.steam.ScalableStorageMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Real pattern checks for the four utility structures: minimum, non-square/intermediate and
 * maximum extents, invalid extents, fixed blueprints, orientation changes and part removal.
 */
@GameTestHolder("stellar_quantum_steam")
@PrefixGameTestTemplate(false)
public class SteamUtilityStructureTest {
    private static final String TEMPLATE = "utility_void_17";

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void solarFormsAtMinimumSize(GameTestHelper helper) {
        helper.startSequence()
                .thenExecute(() -> UtilityTestRig.buildSolar(helper, Direction.NORTH, 3, 3, true))
                .thenIdle(2)
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getDefinition().getId().equals(id("steam_solar_boiler")),
                            "Expected the solar boiler controller");
                    helper.assertTrue(machine.checkPatternWithLock(),
                            "A 3x3 solar platform must match");
                    helper.assertTrue(machine.getLength() == 0 || machine.getLength() == 3,
                            "The controller must not invent a size before formation");
                })
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.solar(helper).isFormed(),
                        "Waiting for the 3x3 solar boiler"))
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getLength() == 3 && machine.getWidth() == 3,
                            "The minimum solar boiler must be 3x3, found " +
                                    machine.getLength() + "x" + machine.getWidth());
                    helper.assertTrue(machine.steamPerTick() == 10,
                            "The minimum solar boiler must rate 10 mB/t, found " + machine.steamPerTick());
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void solarFormsAtNonSquareSize(GameTestHelper helper) {
        helper.startSequence()
                .thenExecute(() -> UtilityTestRig.buildSolar(helper, Direction.NORTH, 5, 4, true))
                .thenIdle(2)
                .thenExecute(() -> helper.assertTrue(UtilityTestRig.solar(helper).checkPatternWithLock(),
                        "A 5x4 solar platform must match"))
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.solar(helper).isFormed(),
                        "Waiting for the 5x4 solar boiler"))
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getLength() == 5 && machine.getWidth() == 4,
                            "Expected a 5x4 solar boiler, found " +
                                    machine.getLength() + "x" + machine.getWidth());
                    helper.assertTrue(machine.steamPerTick() == 60,
                            "A 5x4 solar boiler must rate 60 mB/t, found " + machine.steamPerTick());
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void solarFormsAtMaximumSize(GameTestHelper helper) {
        helper.startSequence()
                .thenExecute(() -> UtilityTestRig.buildSolar(helper, Direction.NORTH, 15, 15, true))
                .thenIdle(2)
                .thenExecute(() -> helper.assertTrue(UtilityTestRig.solar(helper).checkPatternWithLock(),
                        "A 15x15 solar platform must match"))
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.solar(helper).isFormed(),
                        "Waiting for the 15x15 solar boiler"))
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getLength() == 15 && machine.getWidth() == 15,
                            "Expected a 15x15 solar boiler, found " +
                                    machine.getLength() + "x" + machine.getWidth());
                    helper.assertTrue(machine.steamPerTick() == 1690,
                            "A 15x15 solar boiler must rate 1690 mB/t, found " + machine.steamPerTick());
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void solarRejectsEvenLength(GameTestHelper helper) {
        helper.startSequence()
                .thenExecute(() -> {
                    UtilityTestRig.buildSolar(helper, Direction.NORTH, 5, 3, true);
                    // Removing one end of a five-wide platform leaves four contiguous cells, so
                    // the scanned length is even and cannot be centred on the controller.
                    UtilityTestRig.air(helper, UtilityTestRig.base().relative(Direction.WEST, 2));
                })
                .thenIdle(2)
                .thenExecute(() -> helper.assertFalse(UtilityTestRig.solar(helper).checkPatternWithLock(),
                        "An even-length solar platform must not form"))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void solarRejectsMissingFluidHatches(GameTestHelper helper) {
        helper.startSequence()
                .thenExecute(() -> UtilityTestRig.buildSolar(helper, Direction.NORTH, 3, 3, false))
                .thenIdle(2)
                .thenExecute(() -> helper.assertFalse(UtilityTestRig.solar(helper).checkPatternWithLock(),
                        "A solar boiler without fluid hatches must not form"))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void solarFormsWhenFacingEast(GameTestHelper helper) {
        helper.startSequence()
                .thenExecute(() -> UtilityTestRig.buildSolar(helper, Direction.EAST, 5, 5, true))
                .thenIdle(2)
                .thenExecute(() -> helper.assertTrue(UtilityTestRig.solar(helper).checkPatternWithLock(),
                        "A north blueprint rotated to face east must match"))
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.solar(helper).isFormed(),
                        "Waiting for the east-facing solar boiler"))
                .thenExecute(() -> helper.assertTrue(
                        UtilityTestRig.solar(helper).getFrontFacing() == Direction.EAST,
                        "The controller must keep its east facing"))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void tankFormsAtMinimumSize(GameTestHelper helper) {
        helper.startSequence()
                .thenExecute(() -> UtilityTestRig.buildTank(helper, Direction.NORTH, 3, 3, 3, true))
                .thenIdle(2)
                .thenExecute(() -> helper.assertTrue(UtilityTestRig.tank(helper).checkPatternWithLock(),
                        "A 3x3x3 tank must match"))
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.tank(helper).isFormed(),
                        "Waiting for the 3x3x3 tank"))
                .thenExecute(() -> {
                    LargeFluidTankMachine tank = UtilityTestRig.tank(helper);
                    helper.assertTrue(tank.getStorageCapacity() == 16000,
                            "A 3x3x3 tank must hold 16000 mB, found " + tank.getStorageCapacity());
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void tankFormsAtNonSquareSize(GameTestHelper helper) {
        helper.startSequence()
                .thenExecute(() -> UtilityTestRig.buildTank(helper, Direction.NORTH, 5, 4, 3, true))
                .thenIdle(2)
                .thenExecute(() -> helper.assertTrue(UtilityTestRig.tank(helper).checkPatternWithLock(),
                        "A 5x4x3 tank must match"))
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.tank(helper).isFormed(),
                        "Waiting for the 5x4x3 tank"))
                .thenExecute(() -> {
                    LargeFluidTankMachine tank = UtilityTestRig.tank(helper);
                    helper.assertTrue(tank.getLength() == 5 && tank.getWidth() == 4 &&
                                    tank.getHeight() == 3,
                            "Expected a 5x4x3 tank, found " + tank.getLength() + "x" +
                                    tank.getWidth() + "x" + tank.getHeight());
                    helper.assertTrue(tank.getStorageCapacity() == 3 * 2 * 1 * 16000,
                            "Incorrect capacity for the 5x4x3 tank: " + tank.getStorageCapacity());
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500)
    public static void tankFormsAtMaximumSize(GameTestHelper helper) {
        helper.startSequence()
                .thenExecute(() -> UtilityTestRig.buildTank(helper, Direction.NORTH, 15, 15, 15, true))
                .thenIdle(2)
                .thenExecute(() -> helper.assertTrue(UtilityTestRig.tank(helper).checkPatternWithLock(),
                        "A 15x15x15 tank must match"))
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.tank(helper).isFormed(),
                        "Waiting for the 15x15x15 tank"))
                .thenExecute(() -> {
                    LargeFluidTankMachine tank = UtilityTestRig.tank(helper);
                    helper.assertTrue(tank.getLength() == 15 && tank.getWidth() == 15 &&
                                    tank.getHeight() == 15,
                            "Expected a 15x15x15 tank, found " + tank.getLength() + "x" +
                                    tank.getWidth() + "x" + tank.getHeight());
                    helper.assertTrue(tank.getStorageCapacity() == 13 * 13 * 13 * 16000,
                            "Incorrect capacity for the maximum tank: " + tank.getStorageCapacity());
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void tankRejectsEvenLength(GameTestHelper helper) {
        helper.startSequence()
                .thenExecute(() -> {
                    UtilityTestRig.buildTank(helper, Direction.NORTH, 5, 5, 5, true);
                    // Removing one front bottom corner leaves four contiguous lateral cells.
                    UtilityTestRig.air(helper, UtilityTestRig.base().relative(Direction.WEST, 2));
                })
                .thenIdle(2)
                .thenExecute(() -> helper.assertFalse(UtilityTestRig.tank(helper).checkPatternWithLock(),
                        "An even-length tank must not form"))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void tankRejectsMissingFluidHatches(GameTestHelper helper) {
        helper.startSequence()
                .thenExecute(() -> UtilityTestRig.buildTank(helper, Direction.NORTH, 3, 3, 3, false))
                .thenIdle(2)
                .thenExecute(() -> helper.assertFalse(UtilityTestRig.tank(helper).checkPatternWithLock(),
                        "A tank without import and export hatches must not form"))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void tankFormsWhenFacingSouth(GameTestHelper helper) {
        helper.startSequence()
                .thenExecute(() -> UtilityTestRig.buildTank(helper, Direction.SOUTH, 5, 5, 5, true))
                .thenIdle(2)
                .thenExecute(() -> helper.assertTrue(UtilityTestRig.tank(helper).checkPatternWithLock(),
                        "A tank facing south must match"))
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.tank(helper).isFormed(),
                        "Waiting for the south-facing tank"))
                .thenExecute(() -> helper.assertTrue(
                        UtilityTestRig.tank(helper).getFrontFacing() == Direction.SOUTH,
                        "The tank must keep its south facing"))
                .thenSucceed();
    }

    @GameTest(template = "steam_water_pump", timeoutTicks = 400)
    public static void pumpFormsFromBlueprintAndBreaks(GameTestHelper helper) {
        SteamWaterPumpMachine machine = UtilityTestRig.pump(helper);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Waiting for the steam water pump"))
                .thenExecute(() -> helper.assertTrue(machine.getHatchModifier() == 2,
                        "An 8000 mB ULV output hatch must add a factor of 2, found " +
                                machine.getHatchModifier()))
                .thenExecute(() -> helper.setBlock(new BlockPos(0, 4, 0), Blocks.AIR))
                .thenWaitUntil(() -> helper.assertFalse(machine.isFormed(),
                        "Removing a treated wood frame must invalidate the pump"))
                .thenExecute(() -> helper.setBlock(new BlockPos(0, 4, 0),
                        com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper.getBlock(
                                com.gregtechceu.gtceu.api.data.tag.TagPrefix.frameGt,
                                com.gregtechceu.gtceu.common.data.GTMaterials.TreatedWood)))
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Waiting for the pump to reform"))
                .thenExecute(() -> {
                    machine.setFrontFacing(Direction.EAST);
                })
                .thenWaitUntil(() -> helper.assertFalse(machine.isFormed(),
                        "Turning the pump controller without turning the house must invalidate it"))
                .thenExecute(() -> machine.setFrontFacing(Direction.NORTH))
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Turning the pump back must restore the structure"))
                .thenSucceed();
    }

    @GameTest(template = "scalable_storage", timeoutTicks = 400)
    public static void storageFormsFromBlueprintAndBreaks(GameTestHelper helper) {
        ScalableStorageMachine machine = UtilityTestRig.storage(helper);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Waiting for the scalable storage"))
                .thenExecute(() -> helper.assertTrue(machine.getStoredCount() == 0,
                        "A fresh silo must be empty"))
                .thenExecute(() -> helper.setBlock(new BlockPos(0, 1, 0), Blocks.AIR))
                .thenWaitUntil(() -> helper.assertFalse(machine.isFormed(),
                        "Removing a silo casing must invalidate it"))
                .thenExecute(() -> helper.setBlock(new BlockPos(0, 1, 0), GTBlocks.CASING_STEEL_SOLID.get()))
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Waiting for the silo to reform"))
                .thenSucceed();
    }

    @GameTest(template = "steam_solar_boiler", timeoutTicks = 300)
    public static void solarFormsFromNorthBlueprint(GameTestHelper helper) {
        SteamSolarBoilerMachine machine = UtilityTestRig.machine(helper, new BlockPos(2, 1, 0),
                SteamSolarBoilerMachine.class, "solar boiler");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Waiting for the published north-facing solar blueprint"))
                .thenExecute(() -> {
                    helper.assertTrue(machine.getFrontFacing() == Direction.NORTH,
                            "The blueprint controller must face north");
                    helper.assertTrue(machine.getLength() == 5 && machine.getWidth() == 5,
                            "The published solar blueprint must be 5x5, found " +
                                    machine.getLength() + "x" + machine.getWidth());
                })
                .thenSucceed();
    }

    @GameTest(template = "large_fluid_tank", timeoutTicks = 300)
    public static void tankFormsFromNorthBlueprint(GameTestHelper helper) {
        LargeFluidTankMachine machine = UtilityTestRig.machine(helper, new BlockPos(1, 1, 0),
                LargeFluidTankMachine.class, "large fluid tank");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Waiting for the published north-facing tank blueprint"))
                .thenExecute(() -> {
                    helper.assertTrue(machine.getFrontFacing() == Direction.NORTH,
                            "The blueprint controller must face north");
                    helper.assertTrue(machine.getLength() == 3 && machine.getWidth() == 3 &&
                                    machine.getHeight() == 3,
                            "The published tank blueprint must be 3x3x3, found " +
                                    machine.getLength() + "x" + machine.getWidth() + "x" +
                                    machine.getHeight());
                })
                .thenSucceed();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("stellar_quantum_steam", path);
    }
}
