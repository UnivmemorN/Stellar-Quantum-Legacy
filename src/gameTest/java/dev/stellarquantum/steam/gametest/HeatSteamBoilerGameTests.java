package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IExplosionMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.config.ConfigHolder;
import dev.stellarquantum.steam.HeatSteamBoilerMachine;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.UtilityBlocks;
import dev.stellarquantum.steam.gametest.HeatSteamBoilerTestRig.BoilerLedger;
import dev.stellarquantum.steam.gametest.HeatSteamBoilerTestRig.BoilerRig;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.SteamBoilerMath;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;

import static dev.stellarquantum.steam.gametest.HeatSteamBoilerTestRig.DEFAULT_CONTROLLER;
import static dev.stellarquantum.steam.gametest.HeatSteamBoilerTestRig.DEFAULT_EDGE;
import static dev.stellarquantum.steam.gametest.HeatSteamBoilerTestRig.DEFAULT_EDGE_FOR_HATCH;
import static dev.stellarquantum.steam.gametest.HeatSteamBoilerTestRig.DEFAULT_INTERIOR;
import static dev.stellarquantum.steam.gametest.HeatSteamBoilerTestRig.DEFAULT_SECOND_HEAT;
import static dev.stellarquantum.steam.gametest.HeatSteamBoilerTestRig.DEFAULT_SIZE;
import static dev.stellarquantum.steam.gametest.HeatSteamBoilerTestRig.RECTANGULAR_EDGE;
import static dev.stellarquantum.steam.gametest.HeatSteamBoilerTestRig.RECTANGULAR_INTERIOR;
import static dev.stellarquantum.steam.gametest.HeatSteamBoilerTestRig.RECTANGULAR_SIZE;

/**
 * Gameplay-level tests of the final thermal utility: the 1.9 heat steam boiler.
 *
 * <p>Every positive shell is one of the two shipped production blueprints placed through the real
 * structure manager. The controlled constant cases use a real EV heat input hatch (131072 HU,
 * enough for every audited cycle) and write the private persisted internal-temperature field only
 * through a test-side reflection fixture; no production setter is added. The natural chain case
 * never writes HU or temperature: it preheats the real high-pressure solid combustor and lets its
 * MV side output warm a fresh boiler.</p>
 *
 * <p>The exact constants are independently audited from {@link SteamBoilerMath} for interior
 * volume 1: 573 K gives 92 mB/t, ratio 3 HU/mB, 100 working ticks = 9200 steam / 27600 HU /
 * 58 processed water / credit 80; 873 K gives 123 mB/t, ratio 1.5 HU/mB, 100 ticks = 12300 steam /
 * 18450 HU / 77 water / credit 20, with the fractional 185/184 HU carry; 473 K gives 81 mB/t,
 * ratio 3.5 HU/mB, split 40 exhaust / 41 steam per tick and 28350 HU over a cycle.</p>
 *
 * <p>User policy exercised here: the 1 mB startup water per cycle stays outside the 160:1 ledger;
 * a full output never pauses the boiler and instead vents the unaccepted steam (HU and water are
 * still consumed); water credit persists in plain steam units (never {@code * 1000}); the fractional
 * HU credit is kept in 1/200 HU units; multiple heat ports are debited exactly across the shared
 * bank; and the 1.9 dry failure starts a 40 game-tick warning on the controller and every
 * registered part before each one explodes, with no read-immunity flag after an NBT reload.</p>
 */
@net.minecraftforge.gametest.GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@net.minecraftforge.gametest.PrefixGameTestTemplate(false)
public final class HeatSteamBoilerGameTests {

    private HeatSteamBoilerGameTests() {}

    // ---------------------------------------------------------------------------------------------
    // 1. Both shipped blueprints, exact volumes and wrong-shell rejection
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 400)
    public static void shippedBlueprintsFormWithExactVolumesAndRejectWrongShellCells(
            GameTestHelper helper) {
        BoilerRig cube = HeatSteamBoilerTestRig.placeDefault(helper, new BlockPos(2, 2, 2));
        BoilerRig rectangle = HeatSteamBoilerTestRig.placeRectangular(helper,
                new BlockPos(10, 2, 2), GTValues.LV);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        cube.machine().isFormed() && rectangle.machine().isFormed(),
                        "Waiting for both shipped boiler blueprints; " + cube.describe() + "; " +
                                rectangle.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(HeatSteamBoilerTestRig.templateSize(helper,
                                    HeatSteamBoilerTestRig.BLUEPRINT).equals(DEFAULT_SIZE),
                            "The default boiler blueprint must stay 3x3x3");
                    helper.assertTrue(HeatSteamBoilerTestRig.templateSize(helper,
                                    HeatSteamBoilerTestRig.RECTANGULAR_BLUEPRINT).equals(RECTANGULAR_SIZE),
                            "The rectangular boiler blueprint must stay NBT size [5,3,4]");

                    HeatSteamBoilerMachine cubeMachine = cube.machine();
                    HeatSteamBoilerMachine rectangleMachine = rectangle.machine();
                    var cubeDimensions = cubeMachine.getDimensions();
                    var rectangleDimensions = rectangleMachine.getDimensions();
                    helper.assertTrue(cubeDimensions != null &&
                                    cubeDimensions.length() == 3 && cubeDimensions.width() == 3 &&
                                    cubeDimensions.height() == 3,
                            "The default boiler must detect 3x3x3, found " + cubeDimensions);
                    helper.assertTrue(rectangleDimensions != null &&
                                    rectangleDimensions.length() == 5 &&
                                    rectangleDimensions.width() == 4 &&
                                    rectangleDimensions.height() == 3,
                            "The rectangular boiler must detect length 5 / width 4 / height 3, found " +
                                    rectangleDimensions);
                    helper.assertTrue(cubeMachine.getInteriorVolume() == 1,
                            "The default 3x3x3 boiler interior volume must be 1, found " +
                                    cubeMachine.getInteriorVolume());
                    helper.assertTrue(rectangleMachine.getInteriorVolume() == 6,
                            "The 5x4x3 boiler interior volume must be 3*2*1 = 6, found " +
                                    rectangleMachine.getInteriorVolume());
                    // A freshly formed controller starts at the source 0 K internal temperature and
                    // has no cycle: the heat hatch is still empty, so nothing may have started.
                    helper.assertTrue(cubeMachine.getBoilerTemperature() == 0 &&
                                    rectangleMachine.getBoilerTemperature() == 0,
                            "A fresh boiler must start at 0 K internal temperature, found " +
                                    cubeMachine.getBoilerTemperature() + " / " +
                                    rectangleMachine.getBoilerTemperature() + " K");
                    helper.assertTrue(cubeMachine.getProgressTime() == 0 &&
                                    rectangleMachine.getProgressTime() == 0 &&
                                    cubeMachine.getStartedCycles() == 0 &&
                                    rectangleMachine.getStartedCycles() == 0,
                            "A fresh boiler must not have started a cycle, found progress " +
                                    cubeMachine.getProgressTime() + "/" +
                                    rectangleMachine.getProgressTime() + " cycles " +
                                    cubeMachine.getStartedCycles() + "/" +
                                    rectangleMachine.getStartedCycles());
                    helper.assertTrue(cubeMachine.getMaxProgress() == 100 &&
                                    rectangleMachine.getMaxProgress() == 100,
                            "Both boilers must keep the source 100-tick cycle");
                    helper.assertTrue(cube.containers().size() == 1 &&
                                    cube.inputHatches().size() == 1 &&
                                    cube.outputHatches().size() == 2,
                            "The default blueprint must pool one heat input, one water input and two " +
                                    "fluid outputs, found " + cube.containers().size() + "/" +
                                    cube.inputHatches().size() + "/" + cube.outputHatches().size());
                    helper.assertTrue(rectangle.containers().size() == 1 &&
                                    rectangle.inputHatches().size() == 1 &&
                                    rectangle.outputHatches().size() == 2,
                            "The rectangular blueprint must pool one heat input, one water input and " +
                                    "two fluid outputs, found " + rectangle.containers().size() + "/" +
                                    rectangle.inputHatches().size() + "/" +
                                    rectangle.outputHatches().size());
                    helper.assertTrue(cube.countHeatPorts() == 1 && rectangle.countHeatPorts() == 1,
                            "Both blueprints must expose exactly one heat input hatch");
                    helper.assertTrue(cube.heatHatchMachine().getTier() == GTValues.LV &&
                                    rectangle.heatHatchMachine().getTier() == GTValues.LV,
                            "The shipped blueprints must keep their real LV heat input hatches");
                    helper.assertTrue(cube.countEnergyPorts() == 0 &&
                                    rectangle.countEnergyPorts() == 0,
                            "The source boiler accepts no energy hatch");

                    // Default cube: glass on a real edge cell, a filled interior and a hatch on an
                    // edge cell are all rejected; each repair must make the pattern valid again.
                    helper.setBlock(cube.origin().offset(DEFAULT_EDGE),
                            Blocks.GLASS.defaultBlockState());
                    helper.assertFalse(cube.patternValid(),
                            "Glass on a boiler edge must be rejected; " + cube.describe());
                    helper.setBlock(cube.origin().offset(DEFAULT_EDGE),
                            UtilityBlocks.TANK_WALL.get().defaultBlockState());
                    helper.assertTrue(cube.patternValid(),
                            "Restoring the edge tank wall must repair the boiler; " + cube.describe());

                    // The source shell face may be vanilla glass (edges may not).
                    helper.setBlock(cube.origin().offset(DEFAULT_SECOND_HEAT),
                            Blocks.GLASS.defaultBlockState());
                    helper.assertTrue(cube.patternValid(),
                            "A face cell must accept vanilla glass; " + cube.describe());
                    helper.setBlock(cube.origin().offset(DEFAULT_SECOND_HEAT),
                            UtilityBlocks.TANK_WALL.get().defaultBlockState());
                    helper.assertTrue(cube.patternValid(),
                            "Restoring the face tank wall must keep the boiler valid; " +
                                    cube.describe());

                    helper.setBlock(cube.origin().offset(DEFAULT_SECOND_HEAT),
                            HeatSteamBoilerTestRig.facing(
                                    GTMachines.ITEM_IMPORT_BUS[GTValues.LV].getBlock(),
                                    Direction.NORTH));
                    helper.assertFalse(cube.patternValid(),
                            "The source boiler accepts no item bus on a face; " + cube.describe());
                    helper.setBlock(cube.origin().offset(DEFAULT_SECOND_HEAT),
                            HeatSteamBoilerTestRig.facing(
                                    GTMachines.ENERGY_INPUT_HATCH[GTValues.LV].getBlock(),
                                    Direction.NORTH));
                    helper.assertFalse(cube.patternValid(),
                            "The source boiler accepts no energy hatch on a face; " + cube.describe());
                    helper.setBlock(cube.origin().offset(DEFAULT_SECOND_HEAT),
                            UtilityBlocks.TANK_WALL.get().defaultBlockState());
                    helper.assertTrue(cube.patternValid(),
                            "Restoring the face tank wall must repair the boiler; " + cube.describe());

                    helper.setBlock(cube.origin().offset(DEFAULT_INTERIOR),
                            Blocks.STONE.defaultBlockState());
                    helper.assertFalse(cube.patternValid(),
                            "The boiler interior accepts air only, found stone valid; " + cube.describe());
                    helper.setBlock(cube.origin().offset(DEFAULT_INTERIOR),
                            Blocks.AIR.defaultBlockState());
                    helper.assertTrue(cube.patternValid(),
                            "Restoring the interior air must repair the boiler; " + cube.describe());

                    helper.setBlock(cube.origin().offset(DEFAULT_EDGE_FOR_HATCH),
                            HeatSteamBoilerTestRig.facing(
                                    ThermalMachines.HEAT_INPUT_HATCH[GTValues.LV].getBlock(),
                                    Direction.NORTH));
                    helper.assertFalse(cube.patternValid(),
                            "A heat hatch on a boiler edge must be rejected; " + cube.describe());
                    helper.setBlock(cube.origin().offset(DEFAULT_EDGE_FOR_HATCH),
                            UtilityBlocks.TANK_WALL.get().defaultBlockState());
                    helper.assertTrue(cube.patternValid(),
                            "Restoring the edge tank wall must repair the boiler; " + cube.describe());

                    // Rectangular even-width blueprint: same edge/interior laws.
                    helper.setBlock(rectangle.origin().offset(RECTANGULAR_EDGE),
                            Blocks.GLASS.defaultBlockState());
                    helper.assertFalse(rectangle.patternValid(),
                            "Glass on a rectangular boiler edge must be rejected; " +
                                    rectangle.describe());
                    helper.setBlock(rectangle.origin().offset(RECTANGULAR_EDGE),
                            UtilityBlocks.TANK_WALL.get().defaultBlockState());
                    helper.assertTrue(rectangle.patternValid(),
                            "Restoring the rectangular edge must repair the boiler; " +
                                    rectangle.describe());
                    helper.setBlock(rectangle.origin().offset(RECTANGULAR_INTERIOR),
                            Blocks.STONE.defaultBlockState());
                    helper.assertFalse(rectangle.patternValid(),
                            "The rectangular boiler interior accepts air only; " +
                                    rectangle.describe());
                    helper.setBlock(rectangle.origin().offset(RECTANGULAR_INTERIOR),
                            Blocks.AIR.defaultBlockState());
                    helper.assertTrue(rectangle.patternValid(),
                            "Restoring the rectangular interior air must repair the boiler; " +
                                    rectangle.describe());
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 2. Constant 573 K: startup water, exact cycle and independent mass ledger
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 900)
    public static void constant573StartsForOneWaterThenRunsExact9200Steam27600HuCycle(
            GameTestHelper helper) {
        BoilerRig rig = HeatSteamBoilerTestRig.placeDefault(helper, new BlockPos(6, 2, 6),
                GTValues.EV);
        BoilerLedger ledger = new BoilerLedger();
        GameTestSequence sequence = helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the EV boiler fixture; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.heat().getHeatCapacity() ==
                                    HeatSteamBoilerTestRig.FIXTURE_CAPACITY,
                            "The constant-law fixture must use the real EV 131072 HU hatch, found " +
                                    rig.heat().getHeatCapacity());
                    rig.fixtureHeat(0L, 573);
                    rig.fillWater(59);
                    helper.assertTrue(rig.waterAmount() == 59 &&
                                    rig.machine().getProgressTime() == 0,
                            "The 573 fixture must start at 59 mB water and no cycle; " + rig.describe());
                })
                // The first mB is the separate startup drain, not part of the 160:1 ledger.
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().getStartedCycles() == 1,
                        "Waiting for the startup water drain; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.machine().getProgressTime() == 1,
                            "Startup must leave the cycle at progress 1, found " +
                                    rig.machine().getProgressTime());
                    helper.assertTrue(rig.waterAmount() == 58,
                            "Startup must drain exactly one mB, water left " + rig.waterAmount());
                    helper.assertTrue(rig.machine().getTotalStartupWater() == 1 &&
                                    rig.machine().getTotalProcessWater() == 0,
                            "The startup mB must be tracked separately from the process water");
                    helper.assertTrue(rig.machine().getRatedSteam() == 92,
                            "The 573 K startup must latch the audited 92 mB/t rate, found " +
                                    rig.machine().getRatedSteam());
                    // Source order: the cycle starts while the internal boiler is still cold and
                    // the bank has no HU; the rate is latched from the 573 K bank temperature.
                    helper.assertTrue(rig.machine().getBoilerTemperature() == 0,
                            "The startup cycle must begin at the fresh 0 K internal temperature, found " +
                                    rig.machine().getBoilerTemperature() + " K");
                    helper.assertTrue(rig.machine().getHeatStored() == 0 &&
                                    rig.machine().getTotalSteamGenerated() == 0 &&
                                    rig.machine().getLastTickSteamOutput() == 0,
                            "A started cycle without heat must produce nothing; " + rig.describe());
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(rig.machine().getProgressTime() == 1,
                            "A started cycle without heat must wait at progress 1; " +
                                    rig.describe());
                    helper.assertTrue(rig.waterAmount() == 58 &&
                                    rig.machine().getTotalSteamGenerated() == 0 &&
                                    rig.machine().getHeatStored() == 0,
                            "Five no-heat ticks must not advance, warm or consume anything; " +
                                    rig.describe());
                })
                .thenExecute(() -> {
                    // Set the audited internal temperature after startup so the first paid work
                    // tick really sees 573 K, then supply the full EV budget.
                    rig.setInternalTemperature(573);
                    rig.fixtureHeat(131072L, 573);
                    ledger.sample(rig);
                });
        recordTicks(sequence, 20, () -> ledger.sample(rig));
        sequence.thenExecute(() -> {
            HeatSteamBoilerMachine machine = rig.machine();
            helper.assertTrue(ledger.samples() == 21,
                    "The 573 ledger must hold the baseline plus twenty work ticks, found " +
                            ledger.samples());
            helper.assertTrue(ledger.totalGenerated.get(20) == 1840L &&
                            machine.getTotalProcessWater() == 12L &&
                            machine.getWaterCredit() == 80 &&
                            rig.waterAmount() == 46,
                    "Twenty 573 work ticks must be 1840 steam / 12 process water / credit 80 / " +
                            "46 mB left, found " + ledger.totalGenerated.get(20) + " / " +
                            machine.getTotalProcessWater() + " / " + machine.getWaterCredit() +
                            " / " + rig.waterAmount());
            helper.assertTrue(machine.getTotalHeatConsumed() == 5520L &&
                            machine.getHeatStored() == 125552L,
                    "Twenty 573 work ticks must consume 5520 HU and leave 125552, found " +
                            machine.getTotalHeatConsumed() + " / " + machine.getHeatStored());
            // Independent real-bank/real-tank oracle: 131072 - 125552 must be the same 5520 HU,
            // and 59 - 46 must be exactly one startup plus twelve process mB.
            helper.assertTrue(ledger.bank.get(0) - ledger.bank.get(20) == 5520L,
                    "The real heat bank must drop exactly 5520 HU over twenty 573 ticks, " +
                            "found " + (ledger.bank.get(0) - ledger.bank.get(20)));
            helper.assertTrue(59 - rig.waterAmount() == 13,
                    "The real water tank must lose exactly 1 startup + 12 process mB over twenty " +
                            "573 ticks, found " + (59 - rig.waterAmount()) + " mB");
            helper.assertTrue(machine.getProgressTime() == 21,
                    "Twenty paid work ticks plus the startup point must be progress 21, found " +
                            machine.getProgressTime());
        })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.machine().getTotalSteamGenerated() == 9200L &&
                                rig.machine().getProgressTime() == 0,
                        "Waiting for the exact 100-tick 573 K cycle; " + rig.describe()))
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = rig.machine();
                    helper.assertTrue(rig.outputAmount(HeatSteamBoilerTestRig.steamFluid()) == 9200,
                            "The 573 cycle must store exactly 9200 mB steam, found " +
                                    rig.outputAmount(HeatSteamBoilerTestRig.steamFluid()) + "; " +
                                    rig.describe());
                    helper.assertTrue(rig.outputAmount(HeatSteamBoilerTestRig.exhaustFluid()) == 0,
                            "At 573 K there must be no steam exhaust, found " +
                                    rig.outputAmount(HeatSteamBoilerTestRig.exhaustFluid()));
                    helper.assertTrue(machine.getTotalSteamGenerated() == 9200L &&
                                    machine.getTotalSteamStored() == 9200L &&
                                    machine.getTotalSteamVented() == 0L,
                            "The full-output ledger must be 9200 generated = stored, vented 0; " +
                                    rig.describe());
                    helper.assertTrue(machine.getHeatStored() == 103472L,
                            "131072 - 27600 must leave exactly 103472 HU, found " +
                                    machine.getHeatStored());
                    helper.assertTrue(machine.getTotalHeatConsumed() == 27600L &&
                                    machine.getHeatCredit() == 0,
                            "The 573 cycle must consume exactly 27600 HU with no fractional carry, " +
                                    "consumed " + machine.getTotalHeatConsumed() + " credit " +
                                    machine.getHeatCredit());
                    helper.assertTrue(rig.waterAmount() == 0 &&
                                    machine.getTotalStartupWater() == 1L &&
                                    machine.getTotalProcessWater() == 58L,
                            "59 initial water = 1 startup + 58 processed and must end empty, found " +
                                    rig.waterAmount() + " mB with " + machine.getTotalStartupWater() +
                                    " + " + machine.getTotalProcessWater());
                    helper.assertTrue(machine.getWaterCredit() == 80,
                            "9200 steam must carry exactly 80 water credit, found " +
                                    machine.getWaterCredit());
                    helper.assertTrue(machine.getStartedCycles() == 1,
                            "Leftover zero water must not start a duplicate cycle, started " +
                                    machine.getStartedCycles());
                    helper.assertTrue(machine.getProgressTime() == 0,
                            "The completed cycle must report progress 0");
                })
                // 40 idle ticks: zero water means no startup, so every ledger stays frozen.
                .thenIdle(40)
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = rig.machine();
                    helper.assertTrue(machine.getTotalSteamGenerated() == 9200L &&
                                    machine.getTotalSteamStored() == 9200L &&
                                    machine.getTotalSteamVented() == 0L,
                            "Forty idle ticks must not generate or vent anything; " + rig.describe());
                    helper.assertTrue(machine.getStartedCycles() == 1 &&
                                    machine.getTotalStartupWater() == 1L &&
                                    machine.getTotalProcessWater() == 58L,
                            "Forty idle ticks must not start a duplicate cycle or re-debit water; " +
                                    rig.describe());
                    helper.assertTrue(machine.getHeatStored() == 103472L &&
                                    machine.getTotalHeatConsumed() == 27600L,
                            "Forty idle ticks must not debit HU; " + rig.describe());
                    helper.assertTrue(rig.waterAmount() == 0 &&
                                    rig.outputAmount(HeatSteamBoilerTestRig.steamFluid()) == 9200 &&
                                    rig.outputAmount(HeatSteamBoilerTestRig.exhaustFluid()) == 0,
                            "The real water/output stocks must stay at 0 / 9200 / 0; " +
                                    rig.describe());
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 3. Constant 873 K: fractional 1/200 HU carry, 185 then 184
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 900)
    public static void constant873CarriesFractionalHeatAndRunsExact12300SteamCycle(
            GameTestHelper helper) {
        BoilerRig rig = HeatSteamBoilerTestRig.placeDefault(helper, new BlockPos(6, 2, 6),
                GTValues.EV);
        BoilerLedger ledger = new BoilerLedger();
        GameTestSequence sequence = helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the 873 boiler fixture; " + rig.describe()))
                .thenExecute(() -> {
                    rig.fixtureHeat(0L, 873);
                    rig.fillWater(78);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().getStartedCycles() == 1,
                        "Waiting for the 873 startup drain; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.machine().getRatedSteam() == 123,
                            "The 873 cycle must latch exactly 123 mB/t, found " +
                                    rig.machine().getRatedSteam());
                    helper.assertTrue(rig.waterAmount() == 77,
                            "Startup must leave 77 of the 78 mB, found " + rig.waterAmount());
                    rig.setInternalTemperature(873);
                    rig.fixtureHeat(131072L, 873);
                    ledger.sample(rig);
                });
        recordTicks(sequence, 10, () -> ledger.sample(rig));
        sequence.thenExecute(() -> {
            int first = -1;
            int second = -1;
            for (int sample = 1; sample < ledger.samples(); sample++) {
                helper.assertTrue(ledger.progress.get(sample) ==
                                ledger.progress.get(sample - 1) + 1,
                        "Every 873 working tick must advance exactly one progress point, samples " +
                                (sample - 1) + "/" + sample + " were " +
                                ledger.progress.get(sample - 1) + "/" +
                                ledger.progress.get(sample));
                if (ledger.generatedDelta(sample) > 0L) {
                    if (first < 0) {
                        first = sample;
                    } else if (second < 0) {
                        second = sample;
                    }
                }
            }
            helper.assertTrue(first > 0 && second > first,
                    "The 873 ledger must observe at least two paid work ticks, found " +
                            ledger.productiveTicks() + "; " + rig.describe());
            helper.assertTrue(ledger.generatedDelta(first) == 123L &&
                            ledger.lastSteam.get(first) == 123,
                    "The first 873 work tick must generate 123 mB, found " +
                            ledger.generatedDelta(first));
            helper.assertTrue(ledger.bankDrop(first) == 185L &&
                            ledger.heatCredit.get(first) == 100,
                    "The first 873 work tick must debit 185 HU and carry 100/200 HU, drop " +
                            ledger.bankDrop(first) + " credit " + ledger.heatCredit.get(first));
            helper.assertTrue(ledger.generatedDelta(second) == 123L &&
                            ledger.lastSteam.get(second) == 123,
                    "The second 873 work tick must generate 123 mB, found " +
                            ledger.generatedDelta(second));
            helper.assertTrue(ledger.bankDrop(second) == 184L &&
                            ledger.heatCredit.get(second) == 0,
                    "The second 873 work tick must debit 184 HU and clear the fraction, drop " +
                            ledger.bankDrop(second) + " credit " + ledger.heatCredit.get(second));
        });
        sequence.thenWaitUntil(() -> helper.assertTrue(
                        rig.machine().getTotalSteamGenerated() == 12300L &&
                                rig.machine().getProgressTime() == 0,
                        "Waiting for the exact 100-tick 873 K cycle; " + rig.describe()))
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = rig.machine();
                    helper.assertTrue(rig.outputAmount(HeatSteamBoilerTestRig.steamFluid()) == 12300,
                            "The 873 cycle must store exactly 12300 mB steam, found " +
                                    rig.outputAmount(HeatSteamBoilerTestRig.steamFluid()));
                    helper.assertTrue(rig.outputAmount(HeatSteamBoilerTestRig.exhaustFluid()) == 0,
                            "At 873 K there must be no steam exhaust, found " +
                                    rig.outputAmount(HeatSteamBoilerTestRig.exhaustFluid()));
                    helper.assertTrue(machine.getHeatStored() == 112622L,
                            "131072 - 18450 must leave exactly 112622 HU, found " +
                                    machine.getHeatStored());
                    helper.assertTrue(machine.getTotalHeatConsumed() == 18450L &&
                                    machine.getHeatCredit() == 0,
                            "The 873 cycle must consume exactly 18450 HU and end with no fraction, " +
                                    "consumed " + machine.getTotalHeatConsumed() + " credit " +
                                    machine.getHeatCredit());
                    helper.assertTrue(rig.waterAmount() == 0 &&
                                    machine.getTotalStartupWater() == 1L &&
                                    machine.getTotalProcessWater() == 77L,
                            "78 initial water = 1 startup + 77 processed and must end empty, found " +
                                    rig.waterAmount() + " mB with " + machine.getTotalStartupWater() +
                                    " + " + machine.getTotalProcessWater());
                    helper.assertTrue(machine.getWaterCredit() == 20,
                            "12300 steam must carry exactly 20 water credit, found " +
                                    machine.getWaterCredit());
                    helper.assertTrue(machine.getTotalSteamGenerated() == 12300L &&
                                    machine.getTotalSteamStored() == 12300L &&
                                    machine.getTotalSteamVented() == 0L,
                            "The 873 cycle must store all 12300 mB, vented 0; " + rig.describe());
                    helper.assertTrue(machine.getStartedCycles() == 1,
                            "Zero leftover water must not start a duplicate cycle");
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 4. Constant 473 K: exhaust/steam split, one-output venting and full-output venting
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 900)
    public static void constant473SplitsFortyExhaustAndFortyOneSteamPerTick(GameTestHelper helper) {
        BoilerRig rig = HeatSteamBoilerTestRig.placeDefault(helper, new BlockPos(6, 2, 6),
                GTValues.EV);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the 473 boiler fixture; " + rig.describe()))
                .thenExecute(() -> {
                    rig.fixtureHeat(0L, 473);
                    rig.fillWater(52);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().getStartedCycles() == 1,
                        "Waiting for the 473 startup drain; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.machine().getRatedSteam() == 81,
                            "The 473 cycle must latch exactly 81 mB/t, found " +
                                    rig.machine().getRatedSteam());
                    helper.assertTrue(rig.waterAmount() == 51,
                            "Startup must leave 51 of the 52 mB, found " + rig.waterAmount());
                    rig.setInternalTemperature(473);
                    rig.fixtureHeat(131072L, 473);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.machine().getTotalSteamGenerated() == 8100L &&
                                rig.machine().getProgressTime() == 0,
                        "Waiting for the exact 100-tick 473 K cycle; " + rig.describe()))
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = rig.machine();
                    helper.assertTrue(rig.outputAmount(HeatSteamBoilerTestRig.exhaustFluid()) == 4000,
                            "The 473 cycle must store exactly 4000 mB steam exhaust, found " +
                                    rig.outputAmount(HeatSteamBoilerTestRig.exhaustFluid()));
                    helper.assertTrue(rig.outputAmount(HeatSteamBoilerTestRig.steamFluid()) == 4100,
                            "The 473 cycle must store exactly 4100 mB steam, found " +
                                    rig.outputAmount(HeatSteamBoilerTestRig.steamFluid()));
                    helper.assertTrue(machine.getTotalSteamGenerated() == 8100L &&
                                    machine.getTotalSteamStored() == 8100L &&
                                    machine.getTotalSteamVented() == 0L,
                            "The two real outputs must store all 8100 mB, vented 0; " +
                                    rig.describe());
                    helper.assertTrue(machine.getHeatStored() == 102722L,
                            "131072 - 28350 must leave exactly 102722 HU, found " +
                                    machine.getHeatStored());
                    helper.assertTrue(machine.getTotalHeatConsumed() == 28350L &&
                                    machine.getHeatCredit() == 0,
                            "The 473 cycle must consume exactly 28350 HU, consumed " +
                                    machine.getTotalHeatConsumed());
                    helper.assertTrue(rig.waterAmount() == 0 &&
                                    machine.getTotalStartupWater() == 1L &&
                                    machine.getTotalProcessWater() == 51L,
                            "52 initial water = 1 startup + 51 processed and must end empty, found " +
                                    rig.waterAmount() + " mB with " + machine.getTotalStartupWater() +
                                    " + " + machine.getTotalProcessWater());
                    helper.assertTrue(machine.getWaterCredit() == 60,
                            "8100 steam must carry exactly 60 water credit, found " +
                                    machine.getWaterCredit());
                })
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 900)
    public static void oneOutput473FillsExhaustFirstAndVentsTheSteam(GameTestHelper helper) {
        BoilerRig rig = HeatSteamBoilerTestRig.placeOneOutput(helper, new BlockPos(6, 2, 6),
                GTValues.EV);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the one-output boiler fixture; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.outputHatches().size() == 1,
                            "The one-output variant must expose exactly one real fluid output, found " +
                                    rig.outputHatches().size());
                    rig.fixtureHeat(0L, 473);
                    rig.fillWater(52);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().getStartedCycles() == 1,
                        "Waiting for the one-output 473 startup; " + rig.describe()))
                .thenExecute(() -> {
                    rig.setInternalTemperature(473);
                    rig.fixtureHeat(131072L, 473);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.machine().getTotalSteamGenerated() == 8100L &&
                                rig.machine().getProgressTime() == 0,
                        "Waiting for the one-output 473 cycle; " + rig.describe()))
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = rig.machine();
                    helper.assertTrue(rig.outputAmount(HeatSteamBoilerTestRig.exhaustFluid()) == 4000,
                            "The real output must be filled with the 4000 mB exhaust first, found " +
                                    rig.outputAmount(HeatSteamBoilerTestRig.exhaustFluid()));
                    helper.assertTrue(rig.outputAmount(HeatSteamBoilerTestRig.steamFluid()) == 0 &&
                                    rig.outputStockTotal() == 4000,
                            "The 4100 mB steam cannot fit beside the exhaust and must be vented, " +
                                    "stored steam " +
                                    rig.outputAmount(HeatSteamBoilerTestRig.steamFluid()) + "; " +
                                    rig.describe());
                    helper.assertTrue(machine.getTotalSteamGenerated() == 8100L &&
                                    machine.getTotalSteamStored() == 4000L &&
                                    machine.getTotalSteamVented() == 4100L,
                            "One-output ledger must be 8100 = 4000 stored + 4100 vented, got " +
                                    machine.getTotalSteamStored() + " + " +
                                    machine.getTotalSteamVented());
                    helper.assertTrue(machine.getHeatStored() == 102722L &&
                                    machine.getTotalHeatConsumed() == 28350L,
                            "A full/one-output boiler must still consume the whole 28350 HU; " +
                                    rig.describe());
                    helper.assertTrue(rig.waterAmount() == 0 &&
                                    machine.getTotalProcessWater() == 51L &&
                                    machine.getWaterCredit() == 60,
                            "The one-output vent must still consume the complete water ledger; " +
                                    rig.describe());
                })
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 900)
    public static void fullSteamOutput573NeverPausesAndVentsAllConsumedSteam(GameTestHelper helper) {
        BoilerRig rig = HeatSteamBoilerTestRig.placeDefault(helper, new BlockPos(6, 2, 6),
                GTValues.EV);
        int[] fullStock = { -1 };
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the full-output boiler fixture; " + rig.describe()))
                .thenExecute(() -> {
                    rig.fillOutputsToCapacity(HeatSteamBoilerTestRig.steamFluid());
                    fullStock[0] = rig.outputStockTotal();
                    helper.assertTrue(fullStock[0] == rig.outputCapacityTotal() && fullStock[0] > 0,
                            "All real output tanks must be saturated, stock/capacity " +
                                    fullStock[0] + "/" + rig.outputCapacityTotal());
                    rig.fixtureHeat(0L, 573);
                    rig.fillWater(59);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().getStartedCycles() == 1,
                        "Waiting for the full-output startup; " + rig.describe()))
                .thenExecute(() -> {
                    rig.setInternalTemperature(573);
                    rig.fixtureHeat(131072L, 573);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.machine().getTotalSteamGenerated() > 0L,
                        "Waiting for the first full-output work tick; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.machine().getLastTickSteamOutput() == 92 &&
                                    rig.machine().getLastTickVentedSteam() == 92,
                            "A full output must report the whole 92 mB as generated and vented on " +
                                    "each tick, got output/vented " +
                                    rig.machine().getLastTickSteamOutput() + "/" +
                                    rig.machine().getLastTickVentedSteam());
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.machine().getTotalSteamGenerated() == 9200L &&
                                rig.machine().getProgressTime() == 0,
                        "Waiting for the full-output 573 cycle; " + rig.describe()))
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = rig.machine();
                    helper.assertTrue(rig.outputStockTotal() == fullStock[0],
                            "A full output must stay exactly at its pre-cycle stock, was " +
                                    fullStock[0] + " now " + rig.outputStockTotal());
                    helper.assertTrue(machine.getTotalSteamGenerated() == 9200L &&
                                    machine.getTotalSteamStored() == 0L &&
                                    machine.getTotalSteamVented() == 9200L,
                            "A full output must vent all generated steam: 9200 = 0 stored + " +
                                    machine.getTotalSteamVented() + " vented; " + rig.describe());
                    helper.assertTrue(machine.getHeatStored() == 103472L &&
                                    machine.getTotalHeatConsumed() == 27600L,
                            "Full-output venting must still consume the whole 27600 HU, found " +
                                    machine.getHeatStored() + " HU left");
                    helper.assertTrue(rig.waterAmount() == 0 &&
                                    machine.getTotalStartupWater() == 1L &&
                                    machine.getTotalProcessWater() == 58L,
                            "Full-output venting must still consume the complete water ledger, water " +
                                    rig.waterAmount());
                    helper.assertTrue(machine.getProgressTime() == 0,
                            "A full output must never pause the boiler; progress must complete at 0");
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 5. Low HU remainder and multiple exact heat ports
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 600)
    public static void fiveHuProducesExactlyOneSteamLeavesTwoAndStillAdvancesProgress(
            GameTestHelper helper) {
        BoilerRig rig = HeatSteamBoilerTestRig.placeDefault(helper, new BlockPos(6, 2, 6),
                GTValues.EV);
        int[] progressAtProduction = { -1 };
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the low-HU boiler fixture; " + rig.describe()))
                .thenExecute(() -> {
                    rig.fixtureHeat(0L, 573);
                    rig.fillWater(2);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().getStartedCycles() == 1,
                        "Waiting for the low-HU startup; " + rig.describe()))
                .thenExecute(() -> {
                    rig.setInternalTemperature(573);
                    rig.fixtureHeat(5L, 573);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.machine().getTotalSteamGenerated() >= 1L,
                        "Waiting for the one affordable steam mB; " + rig.describe()))
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = rig.machine();
                    helper.assertTrue(machine.getTotalSteamGenerated() == 1L,
                            "Five HU may afford exactly one steam mB, generated " +
                                    machine.getTotalSteamGenerated());
                    helper.assertTrue(machine.getHeatStored() == 2L,
                            "Three HU must be spent for the one mB and two HU must remain, found " +
                                    machine.getHeatStored());
                    helper.assertTrue(machine.getTotalHeatConsumed() == 3L &&
                                    machine.getHeatCredit() == 0,
                            "The one affordable mB must cost exactly 3 HU, consumed " +
                                    machine.getTotalHeatConsumed() + " credit " +
                                    machine.getHeatCredit());
                    helper.assertTrue(rig.waterAmount() == 0 &&
                                    machine.getTotalStartupWater() == 1L &&
                                    machine.getTotalProcessWater() == 1L,
                            "Two initial water = 1 startup + 1 processed and must end empty, found " +
                                    rig.waterAmount() + " mB");
                    helper.assertTrue(machine.getWaterCredit() == 159,
                            "One steam mB must carry 159 plain water units, found " +
                                    machine.getWaterCredit());
                    helper.assertTrue(rig.outputAmount(HeatSteamBoilerTestRig.steamFluid()) == 1,
                            "The one affordable steam mB must reach the real output, found " +
                                    rig.outputAmount(HeatSteamBoilerTestRig.steamFluid()));
                    helper.assertTrue(machine.getProgressTime() >= 2,
                            "The paid tick must have advanced the cycle, progress " +
                                    machine.getProgressTime());
                    progressAtProduction[0] = machine.getProgressTime();
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = rig.machine();
                    helper.assertTrue(machine.getTotalSteamGenerated() == 1L &&
                                    machine.getHeatStored() == 2L,
                            "Unused 2 HU must never be cleared and must never afford another mB; " +
                                    rig.describe());
                    helper.assertTrue(machine.getProgressTime() > progressAtProduction[0],
                            "Positive HU must keep advancing cycle progress even when no further " +
                                    "whole steam mB is affordable; progress was " +
                                    progressAtProduction[0] + " now " +
                                    machine.getProgressTime());
                    helper.assertTrue(rig.waterAmount() == 0 &&
                                    rig.outputAmount(HeatSteamBoilerTestRig.steamFluid()) == 1,
                            "The low-HU cycle must not consume water or produce extra steam; " +
                                    rig.describe());
                })
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 600)
    public static void twoHeatPortsDebitExactlyThirtyThreeSteamAcrossFirstEmptyAndSecondFull(
            GameTestHelper helper) {
        BlockPos origin = new BlockPos(6, 2, 6);
        BoilerRig rig = HeatSteamBoilerTestRig.placeDefault(helper, origin, GTValues.EV);
        helper.setBlock(origin.offset(DEFAULT_SECOND_HEAT), HeatSteamBoilerTestRig.facing(
                ThermalMachines.HEAT_INPUT_HATCH[GTValues.EV].getBlock(), Direction.NORTH));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the two-port boiler fixture; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.containers().size() == 2 && rig.countHeatPorts() == 2,
                            "The source allows two heat ports on the default cube, found " +
                                    rig.containers().size() + " containers / " +
                                    rig.countHeatPorts() + " parts");
                    List<HeatContainer> containers = rig.containers();
                    HeatSteamBoilerTestRig.setContainer(containers.get(0), 0L, 573);
                    HeatSteamBoilerTestRig.setContainer(containers.get(1), 0L, 573);
                    rig.fillWater(2);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().getStartedCycles() == 1,
                        "Waiting for the two-port startup; " + rig.describe()))
                .thenExecute(() -> {
                    rig.setInternalTemperature(573);
                    List<HeatContainer> containers = rig.containers();
                    HeatSteamBoilerTestRig.setContainer(containers.get(0), 0L, 573);
                    HeatSteamBoilerTestRig.setContainer(containers.get(1), 100L, 573);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.machine().getTotalSteamGenerated() >= 33L,
                        "Waiting for the whole-bank 33 steam mB; " + rig.describe()))
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = rig.machine();
                    List<HeatContainer> containers = rig.containers();
                    helper.assertTrue(machine.getTotalSteamGenerated() == 33L,
                            "100 HU at 573 K may afford exactly 33 steam mB, generated " +
                                    machine.getTotalSteamGenerated());
                    helper.assertTrue(machine.getTotalHeatConsumed() == 99L,
                            "33 steam at 3 HU/mB must debit exactly 99 HU, consumed " +
                                    machine.getTotalHeatConsumed());
                    helper.assertTrue(machine.getHeatStored() == 1L,
                            "The shared bank must retain exactly one HU, found " +
                                    machine.getHeatStored());
                    helper.assertTrue(containers.get(0).getHeatStored() == 0L &&
                                    containers.get(1).getHeatStored() == 1L,
                            "The exact debit must leave the empty first port at 0 and the second " +
                                    "port at 1, found " + containers.get(0).getHeatStored() + "/" +
                                    containers.get(1).getHeatStored());
                    helper.assertTrue(rig.waterAmount() == 0 &&
                                    machine.getTotalStartupWater() == 1L &&
                                    machine.getTotalProcessWater() == 1L &&
                                    machine.getWaterCredit() == 127,
                            "Two initial water must be 1 startup + 1 processed with credit 127, " +
                                    "found water " + rig.waterAmount() + " credit " +
                                    machine.getWaterCredit());
                    helper.assertTrue(rig.outputAmount(HeatSteamBoilerTestRig.steamFluid()) == 33,
                            "The whole-bank 33 mB must reach the real output, found " +
                                    rig.outputAmount(HeatSteamBoilerTestRig.steamFluid()));
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = rig.machine();
                    helper.assertTrue(machine.getTotalSteamGenerated() == 33L &&
                                    machine.getHeatStored() == 1L &&
                                    rig.waterAmount() == 0,
                            "One leftover HU must not afford another whole mB; " + rig.describe());
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 6. Throttle clamp and latched paid cycle
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 900)
    public static void throttleClampsLatchPaysWholeCycleAndNextCycleUsesNewRate(
            GameTestHelper helper) {
        BoilerRig rig = HeatSteamBoilerTestRig.placeDefault(helper, new BlockPos(6, 2, 6),
                GTValues.EV);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the throttle boiler fixture; " + rig.describe()))
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = rig.machine();
                    machine.setThrottle(0);
                    helper.assertTrue(machine.getThrottle() == 20,
                            "The throttle must clamp up to 20, found " + machine.getThrottle());
                    machine.setThrottle(500);
                    helper.assertTrue(machine.getThrottle() == 100,
                            "The throttle must clamp down to 100, found " + machine.getThrottle());
                    machine.setThrottle(20);
                    helper.assertTrue(machine.getThrottle() == 20,
                            "The throttle fixture must be 20 percent");
                    rig.fixtureHeat(0L, 873);
                    rig.fillWater(16);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().getStartedCycles() == 1,
                        "Waiting for the 20 percent startup; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.machine().getRatedSteam() == 24,
                            "123 * 20/100 must latch exactly 24 mB/t, found " +
                                    rig.machine().getRatedSteam());
                    helper.assertTrue(rig.waterAmount() == 15,
                            "Startup must leave 15 of the 16 mB, found " + rig.waterAmount());
                    rig.setInternalTemperature(873);
                    rig.fixtureHeat(131072L, 873);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().getProgressTime() >= 5,
                        "Waiting for the 20 percent cycle to advance; " + rig.describe()))
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = rig.machine();
                    helper.assertTrue(machine.getRatedSteam() == 24,
                            "The paid cycle must still be latched at 24 before the throttle change");
                    machine.setThrottle(100);
                    helper.assertTrue(machine.getThrottle() == 100 &&
                                    machine.getRatedSteam() == 24,
                            "Changing the throttle mid-cycle must not change the paid rated steam, " +
                                    "throttle " + machine.getThrottle() + " rated " +
                                    machine.getRatedSteam());
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = rig.machine();
                    helper.assertTrue(machine.getRatedSteam() == 24 &&
                                    machine.getLastTickSteamOutput() == 24,
                            "The paid 20 percent cycle must keep producing 24 mB/t after the " +
                                    "throttle changes to 100, rated/output " +
                                    machine.getRatedSteam() + "/" +
                                    machine.getLastTickSteamOutput());
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.machine().getTotalSteamGenerated() == 2400L &&
                                rig.machine().getProgressTime() == 0,
                        "Waiting for the 20 percent 100-tick cycle; " + rig.describe()))
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = rig.machine();
                    helper.assertTrue(rig.outputAmount(HeatSteamBoilerTestRig.steamFluid()) == 2400,
                            "Twenty percent at 873 K must produce 2400 mB, found " +
                                    rig.outputAmount(HeatSteamBoilerTestRig.steamFluid()));
                    helper.assertTrue(machine.getHeatStored() == 127472L &&
                                    machine.getTotalHeatConsumed() == 3600L,
                            "2400 steam at 1.5 HU/mB must cost 3600 HU, found consumed " +
                                    machine.getTotalHeatConsumed() + " left " +
                                    machine.getHeatStored());
                    helper.assertTrue(rig.waterAmount() == 0 &&
                                    machine.getTotalStartupWater() == 1L &&
                                    machine.getTotalProcessWater() == 15L &&
                                    machine.getWaterCredit() == 0,
                            "16 water = 1 startup + 15 processed with zero credit, found water " +
                                    rig.waterAmount() + " credit " + machine.getWaterCredit());
                    helper.assertTrue(machine.getStartedCycles() == 1,
                            "The finished 20 percent cycle must not auto-start without water");
                })
                .thenExecute(() -> {
                    // The next cycle may only start after the player replenishes water.
                    rig.fillWater(200);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().getStartedCycles() == 2,
                        "Waiting for the replenished next cycle; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.machine().getRatedSteam() == 123,
                            "The next cycle must re-latch at the 100 percent rate 123, found " +
                                    rig.machine().getRatedSteam());
                    rig.setInternalTemperature(873);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.machine().getLastTickSteamOutput() == 123 &&
                                rig.machine().getProgressTime() >= 2,
                        "Waiting for the next-cycle 123 mB work tick; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.machine().getRatedSteam() == 123 &&
                                    rig.machine().getLastTickSteamOutput() == 123,
                            "The new cycle must produce the full 123 mB, got rated/output " +
                                    rig.machine().getRatedSteam() + "/" +
                                    rig.machine().getLastTickSteamOutput());
                    helper.assertTrue(rig.machine().getThrottle() == 100,
                            "The throttle must remain 100 after the replenish");
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 7. 1.9 dry warning on the controller and every registered part, plus reload behavior
    // ---------------------------------------------------------------------------------------------

    /**
     * Two global side effects are installed for each fatal dry batch: the object-based Forge
     * explosion listener and {@code doesExplosionDamagesTerrain}. A per-test cleanup would be
     * skipped on an assertion failure, so both are installed in {@code @BeforeBatch} and released
     * in {@code @AfterBatch}. The vanilla batch runner calls the after-batch function for a failed
     * batch as well as a passed one, so the next test can never inherit a leaked listener or the
     * wrong terrain-damage setting.
     */
    private static TestExplosionProbe dryWarningProbe;
    private static boolean dryWarningOldTerrainDamage = true;

    @BeforeBatch(batch = "heat_steam_boiler_dry_warning")
    public static void installDryWarningBatchIsolation(ServerLevel level) {
        dryWarningOldTerrainDamage = ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain;
        ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain = false;
        dryWarningProbe = new TestExplosionProbe(level);
        dryWarningProbe.install();
    }

    @AfterBatch(batch = "heat_steam_boiler_dry_warning")
    public static void releaseDryWarningBatchIsolation(ServerLevel level) {
        if (dryWarningProbe != null) {
            dryWarningProbe.uninstall();
            dryWarningProbe = null;
        }
        ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain = dryWarningOldTerrainDamage;
    }

    private static TestExplosionProbe dryReloadProbe;
    private static boolean dryReloadOldTerrainDamage = true;

    @BeforeBatch(batch = "heat_steam_boiler_dry_reload")
    public static void installDryReloadBatchIsolation(ServerLevel level) {
        dryReloadOldTerrainDamage = ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain;
        ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain = false;
        dryReloadProbe = new TestExplosionProbe(level);
        dryReloadProbe.install();
    }

    @AfterBatch(batch = "heat_steam_boiler_dry_reload")
    public static void releaseDryReloadBatchIsolation(ServerLevel level) {
        if (dryReloadProbe != null) {
            dryReloadProbe.uninstall();
            dryReloadProbe = null;
        }
        ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain = dryReloadOldTerrainDamage;
    }

    /**
     * A cycle cannot start without the separate 1 mB startup water. The source then simply waits:
     * there is no warning, no HU/water debit and no explosion even with a hot bank.
     */
    @GameTest(template = CoalTestRig.WORKSHOP, batch = "heat_steam_boiler_dry_startup",
            timeoutTicks = 400)
    public static void startupWithoutWaterWaitsWithoutWarningOrExplosion(GameTestHelper helper) {
        BlockPos origin = new BlockPos(6, 2, 6);
        BoilerRig rig = HeatSteamBoilerTestRig.placeDefault(helper, origin, GTValues.EV);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the startup-dry boiler fixture; " + rig.describe()))
                .thenExecute(() -> {
                    rig.setInternalTemperature(873);
                    rig.fixtureHeat(4096L, 873);
                    helper.assertTrue(rig.waterAmount() == 0,
                            "The startup-dry fixture must really have no water, found " +
                                    rig.waterAmount() + " mB");
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = rig.machine();
                    helper.assertTrue(machine.getProgressTime() == 0 &&
                                    machine.getStartedCycles() == 0 &&
                                    machine.getTotalStartupWater() == 0L &&
                                    machine.getTotalProcessWater() == 0L,
                            "A dry startup must wait without starting or paying a cycle; " +
                                    rig.describe());
                    helper.assertFalse(machine.isDryWarningActive(),
                            "A dry startup must not start the fatal process-water warning; " +
                                    rig.describe());
                    helper.assertTrue(machine.getDryWarningTicksRemaining() == 0 &&
                                    machine.getActivePartDryWarnings() == 0,
                            "A dry startup must leave every warning countdown at zero; " +
                                    rig.describe());
                    helper.assertTrue(helper.getBlockState(origin.offset(DEFAULT_CONTROLLER))
                                    .is(ThermalMachines.HEAT_STEAM_BOILER.getBlock()),
                            "The waiting controller must still exist after 60 ticks");
                    helper.assertTrue(rig.waterAmount() == 0 &&
                                    machine.getHeatStored() == 4096L,
                            "A dry startup must not invent water or debit HU; " + rig.describe());
                })
                .thenSucceed();
    }

    /**
     * 1.9 dry process water after a started cycle: the controller and every part registered at
     * that moment each get an independent 40 game-tick warning, then each explodes at
     * {@code (873 / 873) * 8 = 8}. The dedicated batch disables terrain damage so the blast cannot
     * destroy neighbouring fixtures; the machine blocks are still removed and the real
     * {@code ExplosionEvent} centers are asserted for the controller and all four parts.
     */
    @GameTest(template = CoalTestRig.WORKSHOP, batch = "heat_steam_boiler_dry_warning",
            timeoutTicks = 600)
    public static void dry873BoilerWarnsFortyTicksThenExplodesControllerAndEveryRegisteredPart(
            GameTestHelper helper) {
        BlockPos origin = new BlockPos(12, 3, 12);
        BoilerRig rig = HeatSteamBoilerTestRig.placeDefault(helper, origin, GTValues.EV);
        TestExplosionProbe probe = dryWarningProbe;
        helper.assertTrue(probe != null,
                "The dry-warning batch must install the explosion probe before the test");
        BlockPos controllerPos = helper.absolutePos(origin.offset(DEFAULT_CONTROLLER));
        BlockPos witnessPos = origin.offset(-1, 1, 1);
        List<BlockPos> partPositions = new ArrayList<>();
        List<MetaMachine> partMachines = new ArrayList<>();
        long[] warningStart = { -1L };
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the dry-warning boiler fixture; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertFalse(ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain,
                            "The dry-warning batch must really run with terrain damage disabled");
                    helper.setBlock(witnessPos, Blocks.DIRT);
                    helper.assertTrue(rig.machine() instanceof IExplosionMachine,
                            "The boiler controller must keep GTM's native explosion interface " +
                                    "even though the 1.9 warning countdown runs first");
                    rig.fixtureHeat(0L, 873);
                    rig.fillWater(1);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().getStartedCycles() == 1,
                        "Waiting for the one-mB startup that leaves the boiler dry; " +
                                rig.describe()))
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = rig.machine();
                    helper.assertTrue(machine.getProgressTime() == 1 &&
                                    machine.getWaterCredit() == 0 &&
                                    machine.getRatedSteam() == 123,
                            "The dry fixture must be at progress 1 / rated 123, found " +
                                    machine.getProgressTime() + "/" + machine.getRatedSteam());
                    helper.assertTrue(rig.waterAmount() == 0,
                            "The one startup mB must leave zero water, found " + rig.waterAmount());
                    partPositions.clear();
                    partMachines.clear();
                    for (IMultiPart part : machine.getParts()) {
                        MetaMachine partMachine = part.self();
                        partMachines.add(partMachine);
                        partPositions.add(partMachine.getPos());
                    }
                    helper.assertTrue(partPositions.size() == 4,
                            "The default blueprint must register four parts (heat, water and two " +
                                    "fluid outputs), found " + partPositions.size());
                    rig.setInternalTemperature(873);
                    rig.fixtureHeat(4096L, 873);
                    helper.assertTrue(machine.getHeatStored() == 4096L,
                            "The dry fixture must hold a real 4096 HU budget, found " +
                                    machine.getHeatStored());
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isDryWarningActive(),
                        "Waiting for the first real dry process-water tick to start the warning; " +
                                "gameTime=" + helper.getLevel().getGameTime() + " probe=" +
                                probe.total()))
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = rig.machine();
                    warningStart[0] = machine.getDryWarningStartedGameTime();
                    helper.assertTrue(warningStart[0] > 0L,
                            "The dry warning must record its start time; " + rig.describe());
                    helper.assertTrue(machine.getDryWarningTicksRemaining() >= 39 &&
                                    machine.getDryWarningTicksRemaining() <= 40,
                            "The controller warning must start at 40 ticks (39 if the audit " +
                                    "observes one tick late), found " +
                                    machine.getDryWarningTicksRemaining() + "; " + rig.describe());
                    helper.assertTrue(machine.getDryWarningPower() == 8.0F,
                            "873 K internal / 873 K bank must produce the source strength 8, found " +
                                    machine.getDryWarningPower() + "; " + rig.describe());
                    helper.assertTrue(machine.getActivePartDryWarnings() == 4,
                            "Every one of the four registered parts must get its own warning, " +
                                    "found " + machine.getActivePartDryWarnings() + " active; " +
                                    rig.describe());
                    for (MetaMachine partMachine : partMachines) {
                        helper.assertTrue(
                                machine.getPartDryWarningTicksRemaining(partMachine) >= 39 &&
                                        machine.getPartDryWarningTicksRemaining(partMachine) <= 40,
                                "Each part warning must start at 40 ticks, found " +
                                        machine.getPartDryWarningTicksRemaining(partMachine) +
                                        " for " + partMachine.getPos() + "; " + rig.describe());
                        helper.assertTrue(MetaMachine.getMachine(helper.getLevel(),
                                        partMachine.getPos()) == partMachine,
                                "The warned part must still be attached at " +
                                        partMachine.getPos() + "; " + rig.describe());
                    }
                    helper.assertTrue(helper.getBlockState(origin.offset(DEFAULT_CONTROLLER))
                                    .is(ThermalMachines.HEAT_STEAM_BOILER.getBlock()),
                            "The controller must still exist when the warning starts; " +
                                    rig.describe());
                    helper.assertTrue(probe.total() == 0,
                            "No machine may explode at the warning start; probe recorded " +
                                    probe.total());
                })
                .thenWaitUntil(() -> helper.assertTrue(
                                helper.getLevel().getGameTime() >= warningStart[0] + 39L,
                        "Waiting for the 39th game tick of the boiler dry warning; gameTime=" +
                                helper.getLevel().getGameTime() + " probe=" + probe.total()))
                .thenExecute(() -> {
                    helper.assertTrue(probe.total() == 0,
                            "No machine may explode before the 40th game tick; " + probe.summary());
                    HeatSteamBoilerMachine machine = rig.machine();
                    helper.assertTrue(machine.getDryWarningTicksRemaining() == 1,
                            "After 39 game ticks one controller countdown tick must remain, found " +
                                    machine.getDryWarningTicksRemaining() + "; gameTime=" +
                                    helper.getLevel().getGameTime());
                    for (MetaMachine partMachine : partMachines) {
                        helper.assertTrue(
                                machine.getPartDryWarningTicksRemaining(partMachine) == 1,
                                "After 39 game ticks each part must have one countdown tick " +
                                        "remaining, found " +
                                        machine.getPartDryWarningTicksRemaining(partMachine) +
                                        " for " + partMachine.getPos());
                        helper.assertTrue(MetaMachine.getMachine(helper.getLevel(),
                                        partMachine.getPos()) == partMachine,
                                "At 39 ticks the part must still be attached at " +
                                        partMachine.getPos());
                    }
                    helper.assertTrue(helper.getBlockState(origin.offset(DEFAULT_CONTROLLER))
                                    .is(ThermalMachines.HEAT_STEAM_BOILER.getBlock()),
                            "The controller must still exist 39 ticks after the warning; gameTime=" +
                                    helper.getLevel().getGameTime());
                })
                // The GameTest observation order inside one tick is not fixed: at t+40 the
                // sequence may look before or after the block-entity ticks that explode the
                // machines. Waiting for the probe to collect the real Detonate events and then
                // asserting their recorded game time is exactly start+40 proves both "all five
                // explode" and "none may explode early" without depending on that order.
                .thenWaitUntil(() -> helper.assertTrue(
                        probe.total() >= 5 ||
                                helper.getLevel().getGameTime() >= warningStart[0] + 60L,
                        "Waiting for the five real explosion events (controller plus four parts); " +
                                "gameTime=" + helper.getLevel().getGameTime() + " " +
                                probe.summary()))
                .thenExecute(() -> {
                    helper.assertTrue(probe.total() == 5,
                            "The warning must produce exactly five explosions; " + probe.summary());
                    helper.assertTrue(probe.distinctCenters(0.75D) == 5,
                            "All five real blast points must be distinct; " + probe.summary());
                    for (TestExplosionProbe.Blast blast : probe.blasts()) {
                        helper.assertTrue(blast.gameTime() - warningStart[0] == 40L,
                                "Every real explosion must happen exactly 40 game ticks after the " +
                                        "warning start, start " + warningStart[0] + "; " +
                                        probe.summary());
                        if (blast.hasStrength()) {
                            helper.assertTrue(blast.strength() == 8.0F,
                                    "A real 873 K internal / 873 K bank dry explosion must use " +
                                            "the source strength 8, found " + blast.strength() +
                                            "; " + probe.summary());
                        }
                    }
                    helper.assertTrue(probe.countNear(controllerPos, 0.75D) == 1,
                            "Exactly one explosion must be centered on the controller at " +
                                    controllerPos + "; " + probe.summary());
                    for (BlockPos partPos : partPositions) {
                        helper.assertTrue(probe.countNear(partPos, 0.75D) == 1,
                                "Exactly one explosion must be centered on the registered part at " +
                                        partPos + "; " + probe.summary());
                        helper.assertTrue(helper.getLevel().getBlockState(partPos).isAir(),
                                "The exploded part block must be removed at " + partPos);
                        helper.assertTrue(MetaMachine.getMachine(helper.getLevel(), partPos) == null,
                                "The exploded part machine must be gone at " + partPos);
                    }
                    helper.assertTrue(helper.getLevel().getBlockState(controllerPos).isAir() &&
                                    MetaMachine.getMachine(helper.getLevel(), controllerPos) == null,
                            "The exploded controller block and machine must be gone at " +
                                    controllerPos);
                    helper.assertTrue(helper.getBlockState(witnessPos).is(Blocks.DIRT),
                            "With terrain damage disabled the adjacent witness must survive; " +
                                    "witness state " + helper.getBlockState(witnessPos) + " at " +
                                    witnessPos);
                })
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, batch = "heat_steam_boiler_dry_reload",
            timeoutTicks = 600)
    public static void fullNbtReloadWarnsFortyTicksOnFirstDryTickAndExplodesTheController(
            GameTestHelper helper) {
        BlockPos origin = new BlockPos(12, 3, 12);
        BoilerRig rig = HeatSteamBoilerTestRig.placeDefault(helper, origin, GTValues.EV);
        TestExplosionProbe probe = dryReloadProbe;
        helper.assertTrue(probe != null,
                "The dry-reload batch must install the explosion probe before the test");
        int[] saved = { -1, -1, -1 };
        long[] warningStart = { -1L };
        HeatContainer[] expectedHeat = { null };
        float[] expectedPower = { Float.NaN };
        BlockPos controllerPos = helper.absolutePos(origin.offset(DEFAULT_CONTROLLER));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the reload-warning boiler fixture; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertFalse(ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain,
                            "The dry-reload batch must really run with terrain damage disabled");
                    helper.assertTrue(rig.machine() instanceof IExplosionMachine,
                            "The reloaded dry failure must still use the native explosion " +
                                    "interface behind the 1.9 40-tick warning");
                    rig.fixtureHeat(0L, 873);
                    rig.fillWater(1);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().getStartedCycles() == 1,
                        "Waiting for the reload fixture startup; " + rig.describe()))
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = rig.machine();
                    saved[0] = machine.getProgressTime();
                    saved[1] = machine.getRatedSteam();
                    helper.assertTrue(saved[0] == 1 && saved[1] == 123,
                            "The reload fixture must persist progress 1 / rated 123, found " +
                                    saved[0] + "/" + saved[1]);
                    // The startup is genuinely cold (0 K) and the heat hatch is still empty. Pause
                    // before the controlled dry fixture so the save captures the paid state intact,
                    // then give the reloaded boiler the real HU budget and an internal temperature
                    // that can actually generate steam. The native 40-tick dry failure must remain.
                    helper.assertTrue(machine.getBoilerTemperature() == 0,
                            "The reload fixture startup must be cold at 0 K, found " +
                                    machine.getBoilerTemperature() + " K");
                    machine.setWorkingEnabled(false);
                    rig.setInternalTemperature(873);
                    rig.fixtureHeat(4096L, 873);
                    saved[2] = machine.getBoilerTemperature();
                    CompoundTag tag = rig.saveFullNbt();
                    HeatSteamBoilerMachine restored = rig.reloadFromFullNbt(tag);
                    helper.assertTrue(restored != machine,
                            "The NBT reload must create a fresh boiler controller instance");
                    // The native controller only persists isFormed/partPositions; the restored heat
                    // bank starts as HeatBank.empty() until the finite async structure scan
                    // reattaches the real part-owned containers. The physical hatch survives the
                    // controller reload untouched, so it must still hold the real budget before the
                    // controller is allowed to report it.
                    expectedHeat[0] = rig.heat();
                    helper.assertTrue(expectedHeat[0].getHeatStored() == 4096L,
                            "The reloaded physical heat hatch must still hold the real 4096 HU " +
                                    "budget, found " + expectedHeat[0].getHeatStored());
                    helper.assertTrue(restored.getProgressTime() == saved[0] &&
                                    restored.getRatedSteam() == saved[1] &&
                                    restored.getBoilerTemperature() == saved[2],
                            "Full block-entity NBT must restore progress/rated/internal temperature " +
                                    "before any tick, got " + restored.getProgressTime() + "/" +
                                    restored.getRatedSteam() + "/" +
                                    restored.getBoilerTemperature() + " expected " + saved[0] + "/" +
                                    saved[1] + "/" + saved[2]);
                    helper.assertTrue(restored.getWaterCredit() == 0 &&
                                    restored.getHeatCredit() == 0 &&
                                    !restored.isWorkingEnabled(),
                            "Full block-entity NBT must restore zero credits and the paused state, " +
                                    "credits " + restored.getWaterCredit() + "/" +
                                    restored.getHeatCredit() + " enabled " +
                                    restored.isWorkingEnabled());
                    helper.assertTrue(rig.waterAmount() == 0,
                            "The reloaded boiler must still be dry, found " + rig.waterAmount());
                })
                .thenWaitUntil(() -> {
                    HeatSteamBoilerMachine reloaded = rig.machine();
                    // isFormed() is persisted, so it starts true from NBT while the new heat bank
                    // is still empty. Wait for the native async scan to reattach the real,
                    // already-inspected part-owned heat container before reading pooled HU.
                    helper.assertTrue(reloaded.isFormed() &&
                                    reloaded.getHeatBank().getContainers().size() == 1 &&
                                    reloaded.getHeatBank().getContainers().get(0) == expectedHeat[0],
                            "Waiting for the reloaded boiler's native structure scan to reattach " +
                                    "the real heat container; " + rig.describe());
                })
                .thenExecute(() -> {
                    HeatSteamBoilerMachine restored = rig.machine();
                    helper.assertFalse(restored.isWorkingEnabled(),
                            "The re-formed reloaded boiler must stay paused until enabled");
                    int internalTemperature = restored.getBoilerTemperature();
                    int bankTemperature = restored.getHeatBank().getTemperature();
                    helper.assertTrue(internalTemperature > 373,
                            "The reloaded internal temperature must still support dry steam " +
                                    "generation, found " + internalTemperature + " K");
                    helper.assertTrue(bankTemperature > 0,
                            "The reloaded heat bank must expose its real temperature, found " +
                                    bankTemperature + " K");
                    // The paused reload is naturally cooled while the native async scan
                    // reattaches the parts, so the source strength is not a constant 8: it must
                    // be exactly internal / bank * 8 from these independent reads, taken before
                    // the boiler is enabled and can trigger its first dry tick. The normal
                    // 873 K / 873 K case still asserts the exact source strength 8.
                    expectedPower[0] = (internalTemperature / (float) bankTemperature) * 8.0F;
                    helper.assertTrue(expectedPower[0] > 0.0F && expectedPower[0] <= 8.0F,
                            "The reloaded dry strength must follow the source internal/bank*8 law, " +
                                    "computed " + expectedPower[0] + " from " +
                                    internalTemperature + " K / " + bankTemperature + " K");
                    helper.assertTrue(restored.getHeatStored() == 4096L,
                            "The reloaded boiler must still hold the real 4096 HU dry budget, " +
                                    "found " + restored.getHeatStored());
                    helper.assertTrue(restored.getRatedSteam() == 123,
                            "The reloaded cycle must keep the 123 mB rated steam, found " +
                                    restored.getRatedSteam());
                    helper.assertFalse(restored.isDryWarningActive(),
                            "A paused reloaded boiler must not start the dry warning before its " +
                                    "first real working tick");
                    helper.assertTrue(probe.total() == 0,
                            "A paused reloaded boiler must not explode before it is enabled; " +
                                    probe.summary());
                    restored.setWorkingEnabled(true);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isDryWarningActive(),
                        "Waiting for the reloaded boiler's first real dry tick to start the " +
                                "warning; gameTime=" + helper.getLevel().getGameTime() +
                                " probe=" + probe.total()))
                .thenExecute(() -> {
                    HeatSteamBoilerMachine restored = rig.machine();
                    warningStart[0] = restored.getDryWarningStartedGameTime();
                    helper.assertTrue(warningStart[0] > 0L &&
                                    restored.getDryWarningTicksRemaining() >= 39 &&
                                    restored.getDryWarningTicksRemaining() <= 40,
                            "A reload must still start the exact 40-tick controller warning, " +
                                    "found " + restored.getDryWarningTicksRemaining() + " ticks at " +
                                    "gameTime " + helper.getLevel().getGameTime());
                    helper.assertTrue(restored.getDryWarningPower() == expectedPower[0],
                            "The reloaded dry warning must use the recorded internal/bank*8 " +
                                    "strength " + expectedPower[0] + ", found " +
                                    restored.getDryWarningPower());
                    helper.assertTrue(helper.getBlockState(origin.offset(DEFAULT_CONTROLLER))
                                    .is(ThermalMachines.HEAT_STEAM_BOILER.getBlock()),
                            "A reloaded boiler must not explode on the first dry tick");
                    helper.assertTrue(probe.total() == 0,
                            "No explosion may happen when the reloaded warning starts; probe " +
                                    "recorded " + probe.total());
                })
                .thenWaitUntil(() -> helper.assertTrue(
                                helper.getLevel().getGameTime() >= warningStart[0] + 39L,
                        "Waiting for the 39th game tick of the reloaded dry warning; gameTime=" +
                                helper.getLevel().getGameTime() + " probe=" + probe.total()))
                .thenExecute(() -> {
                    helper.assertTrue(probe.total() == 0,
                            "A reloaded boiler must not explode before the 40th tick; " +
                                    probe.summary());
                    helper.assertTrue(helper.getBlockState(origin.offset(DEFAULT_CONTROLLER))
                                    .is(ThermalMachines.HEAT_STEAM_BOILER.getBlock()),
                            "The reloaded controller must survive 39 warning ticks; gameTime=" +
                                    helper.getLevel().getGameTime());
                })
                // Same observation-order rule as the fresh dry case: wait for the real Detonate
                // event, then prove its recorded game time is exactly warning start + 40.
                .thenWaitUntil(() -> helper.assertTrue(
                        probe.countNear(controllerPos, 0.75D) == 1 ||
                                helper.getLevel().getGameTime() >= warningStart[0] + 60L,
                        "Waiting for the reloaded controller's real explosion event; gameTime=" +
                                helper.getLevel().getGameTime() + " " + probe.summary()))
                .thenExecute(() -> {
                    helper.assertTrue(probe.countNear(controllerPos, 0.75D) == 1,
                            "The reloaded controller explosion must be centered at " +
                                    controllerPos + "; " + probe.summary());
                    helper.assertTrue(probe.distinctCenters(0.75D) == probe.total(),
                            "Every reloaded blast point must be distinct; " + probe.summary());
                    for (TestExplosionProbe.Blast blast : probe.blasts()) {
                        helper.assertTrue(blast.gameTime() - warningStart[0] == 40L,
                                "Every reloaded explosion must happen exactly 40 game ticks " +
                                        "after the warning start, start " + warningStart[0] +
                                        "; " + probe.summary());
                        if (blast.hasStrength()) {
                            helper.assertTrue(blast.strength() == expectedPower[0],
                                    "A reloaded dry explosion must use the recorded internal/bank*8 " +
                                            "strength " + expectedPower[0] + ", found " +
                                            blast.strength() + "; " + probe.summary());
                        }
                    }
                    helper.assertTrue(MetaMachine.getMachine(helper.getLevel(), controllerPos) == null &&
                                    helper.getLevel().getBlockState(controllerPos).isAir(),
                            "A reloaded boiler must not get a free dry warning; the controller " +
                                    "must be gone at " + controllerPos);
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 8. Natural high-pressure source preheat
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 4000)
    public static void naturalHighPressureSourceWarmsBoilerFromZeroAndTwoCyclesStayContinuous(
            GameTestHelper helper) {
        WoodTestRig.SideProducerRig source = WoodTestRig.buildSideProducer(helper,
                new BlockPos(3, 2, 6));
        source.loadCoal(8);
        BoilerRig[] consumer = { null };
        BoilerLedger ledger = new BoilerLedger();
        long[] before = { 0L, 0L };
        GameTestSequence sequence = helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        source.machine().isFormed() && source.machine().getTemperature() == 873,
                        "Waiting for the real high-pressure source to preheat to 873 K; " +
                                source.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(source.machine().isBurning(),
                            "The real source must be burning before the fresh boiler is installed; " +
                                    source.describe());
                    consumer[0] = HeatSteamBoilerTestRig.placeDefault(helper, new BlockPos(6, 2, 6),
                            GTValues.MV);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        source.machine().isFormed() && consumer[0].machine().isFormed(),
                        "Waiting for the source/MV boiler pair; " + consumer[0].describe()))
                .thenExecute(() -> {
                    helper.assertTrue(consumer[0].heat().getMaxTemperature() >= 873,
                            "The fresh consumer must use the real MV heat hatch for 873 K, max " +
                                    consumer[0].heat().getMaxTemperature() + " K");
                    // The natural case deliberately never injects HU or an internal temperature:
                    // the fresh boiler is cold at 0 K and has no cycle before the real source warms it.
                    helper.assertTrue(consumer[0].machine().getBoilerTemperature() == 0 &&
                                    consumer[0].machine().getProgressTime() == 0,
                            "The natural boiler must start cold at 0 K with no cycle, found " +
                                    consumer[0].machine().getBoilerTemperature() + " K / progress " +
                                    consumer[0].machine().getProgressTime());
                    consumer[0].fillWater(1000);
                })
                // No HU, temperature or internal-temperature injection: the real source warms the
                // boiler from its fresh 0 K start. The warm-up is asymptotic (about 600+ ticks),
                // so it is split into bounded stages instead of one long wait.
                .thenWaitUntil(() -> helper.assertTrue(
                        consumer[0].machine().getTemperature() == 873,
                        "Waiting for the natural source temperature to reach 873 K; " +
                                consumer[0].describe()))
                .thenWaitUntil(() -> helper.assertTrue(
                        consumer[0].machine().getBoilerTemperature() >= 600,
                        "Waiting for the natural boiler warm-up past 600 K; " +
                                consumer[0].describe()))
                .thenWaitUntil(() -> helper.assertTrue(
                        consumer[0].machine().getBoilerTemperature() >= 750,
                        "Waiting for the natural boiler warm-up past 750 K; " +
                                consumer[0].describe()))
                .thenWaitUntil(() -> helper.assertTrue(
                        consumer[0].machine().getBoilerTemperature() >= 830,
                        "Waiting for the natural boiler warm-up past 830 K; " +
                                consumer[0].describe()))
                .thenWaitUntil(() -> helper.assertTrue(
                        consumer[0].machine().getBoilerTemperature() >= 870,
                        "Waiting for the natural boiler warm-up past 870 K; " +
                                consumer[0].describe()))
                .thenWaitUntil(() -> helper.assertTrue(
                        consumer[0].machine().getBoilerTemperature() >= 873 &&
                                consumer[0].machine().getTemperature() == 873,
                        "Waiting for the last natural boiler warm-up step to 873 K; " +
                                consumer[0].describe()))
                .thenWaitUntil(() -> helper.assertTrue(
                        consumer[0].machine().getRatedSteam() == 123 &&
                                consumer[0].machine().getBoilerTemperature() == 873 &&
                                consumer[0].machine().getTemperature() == 873 &&
                                consumer[0].machine().getProgressTime() >= 20 &&
                                consumer[0].machine().getProgressTime() <= 60,
                        "Waiting for an active full-rate 873 K cycle window; " +
                                consumer[0].describe()))
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = consumer[0].machine();
                    before[0] = machine.getTotalSteamGenerated();
                    before[1] = machine.getStartedCycles();
                    ledger.sample(consumer[0]);
                    helper.assertTrue(machine.getHeatBank().getHeatStored() > 0L,
                            "The natural boiler bank must hold real source HU, found " +
                                    machine.getHeatStored());
                });
        recordTicks(sequence, 20, () -> ledger.sample(consumer[0]));
        sequence.thenExecute(() -> {
            HeatSteamBoilerMachine machine = consumer[0].machine();
            helper.assertTrue(ledger.samples() == 21,
                    "The natural ledger must hold one baseline plus twenty ticks, found " +
                            ledger.samples());
            long heatSum = 0L;
            for (int sample = 1; sample < ledger.samples(); sample++) {
                helper.assertTrue(ledger.generatedDelta(sample) == 123L &&
                                ledger.lastSteam.get(sample) == 123,
                        "Each full-rate natural work tick must generate 123 mB, sample " + sample +
                                " generated " + ledger.generatedDelta(sample));
                long heat = ledger.heatDelta(sample);
                helper.assertTrue(heat == 184L || heat == 185L,
                        "Each full-rate natural work tick must debit 184 or 185 HU, sample " +
                                sample + " debited " + heat);
                heatSum += heat;
            }
            helper.assertTrue(heatSum == 3690L,
                    "Twenty full-rate natural ticks must debit exactly 20 * 184.5 = 3690 HU, " +
                            "found " + heatSum);
            helper.assertTrue(machine.getRatedSteam() == 123 &&
                            machine.getBoilerTemperature() == 873,
                    "The natural cycle must stay at rated 123 / internal 873 during the window; " +
                            consumer[0].describe());
        });
        sequence.thenWaitUntil(() -> helper.assertTrue(
                        consumer[0].machine().getStartedCycles() >= before[1] + 2L &&
                                consumer[0].machine().getTotalSteamGenerated() >=
                                        before[0] + 2L * 12300L,
                        "Waiting for two continuous full natural cycles; " + consumer[0].describe()))
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = consumer[0].machine();
                    long generated = machine.getTotalSteamGenerated();
                    long process = machine.getTotalProcessWater();
                    long startup = machine.getTotalStartupWater();
                    int waterLeft = consumer[0].waterAmount();
                    helper.assertTrue(generated > 0L && generated ==
                                    machine.getTotalSteamStored() + machine.getTotalSteamVented(),
                            "The natural ledger must balance generated = stored + vented, got " +
                                    generated + " vs " + machine.getTotalSteamStored() + " + " +
                                    machine.getTotalSteamVented());
                    helper.assertTrue(consumer[0].outputStockTotal() ==
                                    machine.getTotalSteamStored(),
                            "The real output stock must equal the accepted total, stock " +
                                    consumer[0].outputStockTotal() + " accepted " +
                                    machine.getTotalSteamStored());
                    helper.assertTrue(1000 - waterLeft == startup + process,
                            "The fresh 1000 mB water must be exactly startup + processed, left " +
                                    waterLeft + " mB with " + startup + " + " + process);
                    helper.assertTrue(process * 160L == generated + machine.getWaterCredit(),
                            "The natural water ledger must satisfy process*160 = steam + credit, " +
                                    "got " + process * 160L + " vs " + generated + " + " +
                                    machine.getWaterCredit());
                    helper.assertTrue(machine.getTotalHeatConsumed() > 0L &&
                                    machine.getHeatBank().getHeatStored() >= 0L,
                            "The natural source must really supply consumed HU");
                    helper.assertTrue(machine.getTemperature() == 873,
                            "The consumer bank must stay at the natural 873 K source temperature, " +
                                    "found " + machine.getTemperature() + " K");
                    helper.assertTrue(HeatTestRig.count(source.itemInput().getInventory(),
                                    Items.COAL) < 8 && source.machine().isBurning(),
                            "The real source must consume its coal while feeding the boiler; " +
                                    source.describe());
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 9. Full block-entity NBT round trip of credits, progress, rated steam and throttle
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 600)
    public static void fullNbtKeepsPlainWaterCreditHalfHuCreditProgressRatedAndThrottle(
            GameTestHelper helper) {
        BoilerRig rig = HeatSteamBoilerTestRig.placeDefault(helper, new BlockPos(6, 2, 6),
                GTValues.EV);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the NBT boiler fixture; " + rig.describe()))
                .thenExecute(() -> {
                    rig.fixtureHeat(0L, 873);
                    rig.fillWater(78);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().getStartedCycles() == 1,
                        "Waiting for the NBT fixture startup; " + rig.describe()))
                .thenExecute(() -> {
                    rig.setInternalTemperature(873);
                    rig.fixtureHeat(131072L, 873);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.machine().getProgressTime() >= 3 &&
                                rig.machine().getHeatCredit() > 0,
                        "Waiting for a nonzero fractional HU credit; " + rig.describe()))
                .thenExecute(() -> {
                    HeatSteamBoilerMachine machine = rig.machine();
                    machine.setWorkingEnabled(false);
                    machine.setThrottle(55);
                    int progress = machine.getProgressTime();
                    int rated = machine.getRatedSteam();
                    int waterCredit = machine.getWaterCredit();
                    int heatCredit = machine.getHeatCredit();
                    int boilerTemperature = machine.getBoilerTemperature();
                    int throttle = machine.getThrottle();
                    helper.assertTrue(progress > 1 && rated == 123,
                            "The NBT fixture must have a real cycle, progress/rated " + progress +
                                    "/" + rated);
                    helper.assertTrue(waterCredit > 0 && waterCredit < 160,
                            "The water credit must be a plain 0..159 steam carry, found " +
                                    waterCredit + " (the removed *1000 bug would be " +
                                    waterCredit * 1000 + ")");
                    helper.assertTrue(heatCredit > 0 && heatCredit < 200,
                            "The fractional HU credit must be 1/200 units in 0..199, found " +
                                    heatCredit);
                    helper.assertTrue(throttle == 55,
                            "The throttle fixture must be 55, found " + throttle);

                    CompoundTag tag = rig.saveFullNbt();
                    HeatSteamBoilerMachine restored = rig.reloadFromFullNbt(tag);
                    // Strict first read: no tick may run between the load and these getters.
                    helper.assertTrue(restored.getProgressTime() == progress,
                            "Full block-entity NBT must keep the cycle progress " + progress +
                                    ", found " + restored.getProgressTime());
                    helper.assertTrue(restored.getRatedSteam() == rated,
                            "Full block-entity NBT must keep the latched rated steam " + rated +
                                    ", found " + restored.getRatedSteam());
                    helper.assertTrue(restored.getWaterCredit() == waterCredit,
                            "Full block-entity NBT must keep the plain water credit " + waterCredit +
                                    ", found " + restored.getWaterCredit());
                    helper.assertTrue(restored.getHeatCredit() == heatCredit,
                            "Full block-entity NBT must keep the 1/200 HU credit " + heatCredit +
                                    ", found " + restored.getHeatCredit());
                    helper.assertTrue(restored.getBoilerTemperature() == boilerTemperature,
                            "Full block-entity NBT must keep the internal temperature " +
                                    boilerTemperature + " K, found " +
                                    restored.getBoilerTemperature());
                    helper.assertTrue(restored.getThrottle() == throttle,
                            "Full block-entity NBT must keep the throttle " + throttle + ", found " +
                                    restored.getThrottle());
                    helper.assertFalse(restored.isWorkingEnabled(),
                            "Full block-entity NBT must keep the paused state");
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // Shared helpers
    // ---------------------------------------------------------------------------------------------

    private static void recordTicks(GameTestSequence sequence, int ticks, Runnable recorder) {
        for (int tick = 0; tick < ticks; tick++) {
            sequence.thenIdle(1).thenExecute(recorder);
        }
    }
}
