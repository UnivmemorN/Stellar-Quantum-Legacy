package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.config.ConfigHolder;
import dev.stellarquantum.steam.SteamSolarBoilerMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Real-world acceptance of the 1.9 solar steam boiler cycle.
 *
 * <p>Each test owns a dedicated batch because the boiler cycle reads the level-global daylight and
 * weather: vanilla {@code GameTestBatchRunner} runs one batch at a time and all tests of a batch
 * concurrently, so a single-test batch is the only way a forced global weather window cannot leak
 * into another static-weather test. Every weather-forcing test also registers an {@code @AfterBatch}
 * release: the vanilla runner executes the after-batch function for a failed batch too, so a broken
 * assertion cannot leave the forced sky behind. The explicit success-tail restore remains.</p>
 *
 * <p>Covered: the latched throttle and weather of a paid cycle, a full output that still consumes
 * process water and vents its steam, the same-tick next-cycle restart with the new throttle and
 * without idle cooling, a genuine night/rain boundary at progress 0, the separate startup mB that
 * only waits when missing, the original single-controller GTM dry explosion of a paid running cycle,
 * and the unscaled persisted carry across an invalidation.</p>
 */
@GameTestHolder("stellar_quantum_steam")
@PrefixGameTestTemplate(false)
public class SolarBoilerTest {
    private static final String TEMPLATE = "utility_void_17";
    private static final Direction FRONT = Direction.NORTH;
    private static final BlockPos INPUT_HATCH = new BlockPos(9, 1, 1);
    private static final BlockPos OUTPUT_HATCH = new BlockPos(7, 1, 1);
    private static final int WATER_FIXTURE = 8000;
    /** A 5x5 solar field: (5-2)*(5-2)*10 = 90 mB/t at full throttle. */
    private static final int FIELD_RATE = 90;
    /** A 15x15 solar field: (15-2)*(15-2)*10 = 1690 mB/t, so water is due soon after first steam. */
    private static final int DRY_FIELD_RATE = 1690;

    // ------------------------------------------------------------------ full output

    /**
     * A boiler whose output hatch is full from the very first working tick still spends process
     * water for every generated mB and vents all of it; the 160:1 ledger stays exact.
     */
    @GameTest(template = TEMPLATE, batch = "solar_boiler_full_output", timeoutTicks = 900)
    public static void keepsSpendingWaterAndVentingWithAFullOutput(GameTestHelper helper) {
        ClimateTestRig.Snapshot[] climate = new ClimateTestRig.Snapshot[1];
        long[] waterBefore = new long[1];
        long[] producedBefore = new long[1];
        long[] ventedBefore = new long[1];

        helper.startSequence()
                .thenExecute(() -> climate[0] = ClimateTestRig.forceNoonAndClear(helper))
                .thenExecute(() -> UtilityTestRig.buildSolar(helper, FRONT, 5, 5, true))
                .thenIdle(2)
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.checkPatternWithLock(), "The 5x5 solar platform must match");
                    FluidHatchPartMachine input = UtilityTestRig.fluidHatch(helper, INPUT_HATCH);
                    helper.assertTrue(input.tank.fillInternal(
                                    new FluidStack(Fluids.WATER, WATER_FIXTURE), FluidAction.EXECUTE) == WATER_FIXTURE,
                            "The input hatch must accept " + WATER_FIXTURE + " mB of water");
                    FluidHatchPartMachine output = UtilityTestRig.fluidHatch(helper, OUTPUT_HATCH);
                    int capacity = output.tank.getTankCapacity(0);
                    helper.assertTrue(output.tank.fillInternal(
                                    new FluidStack(GTMaterials.Steam.getFluid(), capacity), FluidAction.EXECUTE) == capacity,
                            "The output hatch must be filled to its " + capacity + " mB capacity");
                })
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.solar(helper).isFormed(),
                        "Waiting for the 5x5 solar boiler"))
                .thenWaitUntil(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getProgress() > 0 && machine.getLastTickSteam() >= 5,
                            "Waiting for a warmed working tick with at least 5 mB/t");
                })
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    int heat = machine.getHeat();
                    int rated = machine.getRatedSteam();
                    int previousHeat = heat - SteamSolarBoilerMachine.HEAT_INCREMENT;
                    helper.assertTrue(rated == FIELD_RATE,
                            "A 5x5 field must latch " + FIELD_RATE + " mB/t at full throttle, found " + rated);
                    helper.assertTrue(machine.getLastTickSteam() == rated * previousHeat /
                                    SteamSolarBoilerMachine.HEAT_MAXIMUM,
                            "Steam must scale with the pre-increment heat: " + machine.getLastTickSteam() +
                                    " mB/t at heat " + heat + " with rated " + rated);
                    waterBefore[0] = machine.getWaterConsumed();
                    producedBefore[0] = machine.getSteamProduced();
                    ventedBefore[0] = machine.getSteamVented();
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    FluidHatchPartMachine output = UtilityTestRig.fluidHatch(helper, OUTPUT_HATCH);
                    int capacity = output.tank.getTankCapacity(0);
                    helper.assertTrue(output.tank.getFluidInTank(0).getAmount() == capacity,
                            "A full output hatch must stay exactly full, found " +
                                    output.tank.getFluidInTank(0).getAmount() + '/' + capacity);
                    helper.assertTrue(machine.getSteamVented() == machine.getSteamProduced(),
                            "With a full output every generated mB must be vented, generated " +
                                    machine.getSteamProduced() + " vented " + machine.getSteamVented());
                    helper.assertTrue(machine.getSteamProduced() - producedBefore[0] >= 250,
                            "A working 5x5 boiler must generate continuously, only " +
                                    (machine.getSteamProduced() - producedBefore[0]) + " mB in 60 ticks");
                    helper.assertTrue(machine.getSteamVented() > ventedBefore[0],
                            "A full output must keep venting, vented " + ventedBefore[0] + " -> " +
                                    machine.getSteamVented());
                    helper.assertTrue(machine.getWaterConsumed() > waterBefore[0],
                            "A full output must keep consuming process water, water " + waterBefore[0] +
                                    " -> " + machine.getWaterConsumed());
                    assertLedger(helper, machine);
                })
                .thenExecute(() -> ClimateTestRig.restore(helper, climate[0]))
                .thenSucceed();
    }

    // ------------------------------------------------------------------ latched weather

    /**
     * Rain that starts inside a paid cycle does not interrupt it, does not re-rate it and does not
     * lose its steam; once the cycle ends, the start gate stays closed until the sky is clear
     * again, and then the next cycle starts.
     */
    @GameTest(template = TEMPLATE, batch = "solar_boiler_weather", timeoutTicks = 900)
    public static void keepsThePaidCycleThroughRainAndWaitsForAWetSkyToClear(GameTestHelper helper) {
        ClimateTestRig.Snapshot[] climate = new ClimateTestRig.Snapshot[1];
        int[] cycles = new int[1];
        long[] produced = new long[1];

        helper.startSequence()
                .thenExecute(() -> climate[0] = ClimateTestRig.forceNoonAndClear(helper))
                .thenExecute(() -> UtilityTestRig.buildSolar(helper, FRONT, 5, 5, true))
                .thenIdle(2)
                .thenExecute(() -> {
                    FluidHatchPartMachine input = UtilityTestRig.fluidHatch(helper, INPUT_HATCH);
                    helper.assertTrue(input.tank.fillInternal(
                                    new FluidStack(Fluids.WATER, WATER_FIXTURE), FluidAction.EXECUTE) == WATER_FIXTURE,
                            "The input hatch must accept " + WATER_FIXTURE + " mB of water");
                })
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.solar(helper).isFormed(),
                        "Waiting for the 5x5 solar boiler"))
                .thenWaitUntil(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getProgress() > 0 && machine.getProgress() <= 10 &&
                                    machine.getHeat() >= 200,
                            "Waiting for a freshly started warmed cycle, progress " +
                                    machine.getProgress() + " heat " + machine.getHeat());
                })
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    cycles[0] = machine.getCyclesStarted();
                    produced[0] = machine.getSteamProduced();
                    helper.assertTrue(machine.getRatedSteam() == FIELD_RATE,
                            "The warmed cycle must have latched " + FIELD_RATE + " mB/t, found " +
                                    machine.getRatedSteam());
                    ClimateTestRig.forceRain(helper);
                    helper.assertTrue(helper.getLevel().isRaining(), "The forced rain must be active");
                })
                .thenIdle(30)
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getSteamProduced() > produced[0],
                            "Rain inside a paid cycle must not interrupt its production, produced " +
                                    produced[0] + " -> " + machine.getSteamProduced());
                    helper.assertTrue(machine.getCyclesStarted() == cycles[0],
                            "Rain must not restart the paid cycle, cycles " + cycles[0] + " -> " +
                                    machine.getCyclesStarted());
                    helper.assertTrue(machine.getRatedSteam() == FIELD_RATE,
                            "Rain must not re-rate the paid cycle, rated " + machine.getRatedSteam());
                })
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.solar(helper).getProgress() == 0,
                        "Waiting for the paid cycle to finish under rain"))
                .thenIdle(20)
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getCyclesStarted() == cycles[0],
                            "Rain must block the next cycle start, cycles " + cycles[0] + " -> " +
                                    machine.getCyclesStarted());
                    helper.assertTrue(machine.getProgress() == 0,
                            "No new cycle may start while it rains, progress " + machine.getProgress());
                    helper.assertTrue(machine.getRatedSteam() == 0,
                            "A finished cycle must clear its latched rate, found " + machine.getRatedSteam());
                })
                .thenExecute(() -> {
                    ClimateTestRig.clear(helper);
                    helper.assertFalse(helper.getLevel().isRaining(), "The forced clear must stop the rain");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        UtilityTestRig.solar(helper).getCyclesStarted() > cycles[0],
                        "Clear weather must allow the next cycle to start"))
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getProgress() > 0,
                            "The restarted cycle must be running, progress " + machine.getProgress());
                    helper.assertTrue(machine.getRatedSteam() == FIELD_RATE,
                            "The restarted cycle must re-read the current full throttle, found " +
                                    machine.getRatedSteam());
                    // The 160:1 ledger also proves the restart spent exactly one startup mB.
                    assertLedger(helper, machine);
                })
                .thenExecute(() -> ClimateTestRig.restore(helper, climate[0]))
                .thenSucceed();
    }

    // ------------------------------------------------------------------ latched throttle

    /** A throttle change inside a paid cycle is ignored; the next cycle latches the new value. */
    @GameTest(template = TEMPLATE, batch = "solar_boiler_throttle", timeoutTicks = 700)
    public static void latchesTheThrottleUntilTheNextCycle(GameTestHelper helper) {
        ClimateTestRig.Snapshot[] climate = new ClimateTestRig.Snapshot[1];
        int[] cycles = new int[1];

        helper.startSequence()
                .thenExecute(() -> climate[0] = ClimateTestRig.forceNoonAndClear(helper))
                .thenExecute(() -> UtilityTestRig.buildSolar(helper, FRONT, 5, 5, true))
                .thenIdle(2)
                .thenExecute(() -> {
                    FluidHatchPartMachine input = UtilityTestRig.fluidHatch(helper, INPUT_HATCH);
                    helper.assertTrue(input.tank.fillInternal(
                                    new FluidStack(Fluids.WATER, WATER_FIXTURE), FluidAction.EXECUTE) == WATER_FIXTURE,
                            "The input hatch must accept " + WATER_FIXTURE + " mB of water");
                })
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.solar(helper).isFormed(),
                        "Waiting for the 5x5 solar boiler"))
                .thenWaitUntil(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getProgress() > 0 && machine.getLastTickSteam() >= 1,
                            "Waiting for the first generating working tick");
                })
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    cycles[0] = machine.getCyclesStarted();
                    helper.assertTrue(machine.getThrottle() == SteamSolarBoilerMachine.MAX_THROTTLE,
                            "The fixture must start at full throttle, found " + machine.getThrottle());
                    helper.assertTrue(machine.getRatedSteam() == FIELD_RATE,
                            "The paid cycle must have latched " + FIELD_RATE + " mB/t, found " +
                                    machine.getRatedSteam());
                    machine.setThrottle(SteamSolarBoilerMachine.MIN_THROTTLE);
                    helper.assertTrue(machine.getThrottle() == SteamSolarBoilerMachine.MIN_THROTTLE,
                            "The throttle setter must apply, found " + machine.getThrottle());
                    helper.assertTrue(machine.getRatedSteam() == FIELD_RATE,
                            "Changing the throttle must not re-rate the paid cycle, rated " +
                                    machine.getRatedSteam());
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    int expected = machine.getRatedSteam() * (machine.getHeat() -
                            SteamSolarBoilerMachine.HEAT_INCREMENT) / SteamSolarBoilerMachine.HEAT_MAXIMUM;
                    helper.assertTrue(machine.getRatedSteam() == FIELD_RATE,
                            "The paid cycle must keep its latched rate, rated " + machine.getRatedSteam());
                    helper.assertTrue(machine.getLastTickSteam() == expected,
                            "The paid cycle must use its latched rate, expected " + expected +
                                    " mB/t but the last working tick produced " + machine.getLastTickSteam());
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        UtilityTestRig.solar(helper).getCyclesStarted() > cycles[0],
                        "Waiting for the next cycle to start"))
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    int expectedRated = FIELD_RATE * SteamSolarBoilerMachine.MIN_THROTTLE / 100;
                    helper.assertTrue(machine.getProgress() > 0, "The next cycle must be running");
                    helper.assertTrue(machine.getRatedSteam() == expectedRated,
                            "The next cycle must latch the new throttle: expected " + expectedRated +
                                    " mB/t, found " + machine.getRatedSteam());
                    helper.assertTrue(machine.getCyclesStarted() == cycles[0] + 1,
                            "Exactly one new cycle must have started, cycles " + cycles[0] + " -> " +
                                    machine.getCyclesStarted());
                    // The 160:1 ledger also proves the new cycle spent exactly one startup mB.
                    assertLedger(helper, machine);
                })
                .thenExecute(() -> ClimateTestRig.restore(helper, climate[0]))
                .thenSucceed();
    }

    // ------------------------------------------------------------------ water shortage

    /**
     * The separate 1 mB startup water is the only entry into a paid cycle. With a completely dry
     * input hatch the boiler never starts, never warms and keeps waiting; no tick may reach the
     * native dry failure before the cycle has actually been paid.
     */
    @GameTest(template = TEMPLATE, batch = "solar_boiler_water_startup", timeoutTicks = 300)
    public static void waitsWithoutTheStartupWaterInsteadOfExploding(GameTestHelper helper) {
        ClimateTestRig.Snapshot[] climate = new ClimateTestRig.Snapshot[1];

        helper.startSequence()
                .thenExecute(() -> climate[0] = ClimateTestRig.forceNoonAndClear(helper))
                .thenExecute(() -> UtilityTestRig.buildSolar(helper, FRONT, 5, 5, true))
                .thenIdle(2)
                .thenExecute(() -> {
                    FluidHatchPartMachine input = UtilityTestRig.fluidHatch(helper, INPUT_HATCH);
                    helper.assertTrue(input.tank.getFluidInTank(0).isEmpty(),
                            "The startup-wait fixture must not contain any water");
                })
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.solar(helper).isFormed(),
                        "Waiting for the 5x5 solar boiler"))
                .thenIdle(60)
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.isFormed(),
                            "A boiler that cannot pay its startup mB must keep its structure");
                    helper.assertTrue(machine.getCyclesStarted() == 0 && machine.getProgress() == 0,
                            "Without the 1 mB startup water no paid cycle may start, cycles " +
                                    machine.getCyclesStarted() + " progress " + machine.getProgress());
                    helper.assertTrue(machine.getHeat() == 0,
                            "An unpaid boiler must not warm, heat " + machine.getHeat());
                    helper.assertTrue(machine.getWaterConsumed() == 0L &&
                                    machine.getSteamProduced() == 0L &&
                                    machine.getSteamVented() == 0L,
                            "An unpaid boiler must not spend or generate anything, water " +
                                    machine.getWaterConsumed() + " steam " + machine.getSteamProduced());
                    helper.assertTrue(startupProbe.total() == 0,
                            "A missing startup mB must wait instead of exploding; probe recorded " +
                                    startupProbe.total() + " explosions");
                    assertLedger(helper, machine);
                })
                .thenExecute(() -> ClimateTestRig.restore(helper, climate[0]))
                .thenSucceed();
    }

    /**
     * Once the 1 mB startup water is really paid and the cycle has warmed up and produced steam, a
     * missing amount for the next planned process water must not pause the cycle: the original
     * single-controller GTM {@code doExplosion} removes the solar boiler. The dedicated batch keeps
     * terrain damage off and triggers the blast at low heat, so only the controller block is
     * removed; the local Forge probe asserts the one exact blast center and the surviving hatches.
     */
    @GameTest(template = TEMPLATE, batch = "solar_boiler_water_dry", timeoutTicks = 600)
    public static void explodesThePaidCycleWhenTheNextProcessWaterIsMissing(GameTestHelper helper) {
        ClimateTestRig.Snapshot[] climate = new ClimateTestRig.Snapshot[1];
        long[] consumed = new long[1];
        long[] produced = new long[1];
        int[] progress = new int[1];
        int[] heat = new int[1];

        helper.startSequence()
                .thenExecute(() -> climate[0] = ClimateTestRig.forceNoonAndClear(helper))
                // A 15x15 field rates 1690 mB/t, so the first real steam tick is followed quickly
                // by another process-water plan; the low-heat blast therefore stays weak.
                .thenExecute(() -> UtilityTestRig.buildSolar(helper, FRONT, 15, 15, true))
                .thenIdle(2)
                .thenExecute(() -> {
                    FluidHatchPartMachine input = UtilityTestRig.fluidHatch(helper, INPUT_HATCH);
                    helper.assertTrue(input.tank.fillInternal(
                                    new FluidStack(Fluids.WATER, WATER_FIXTURE), FluidAction.EXECUTE) == WATER_FIXTURE,
                            "The input hatch must accept " + WATER_FIXTURE + " mB of water");
                })
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.solar(helper).isFormed(),
                        "Waiting for the 15x15 solar boiler"))
                .thenWaitUntil(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getCyclesStarted() == 1 && machine.getProgress() > 0 &&
                                    machine.getLastTickSteam() > 0,
                            "Waiting for a paid cycle that already warmed and produced steam, cycles " +
                                    machine.getCyclesStarted() + " progress " + machine.getProgress() +
                                    " steam " + machine.getLastTickSteam());
                })
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getRatedSteam() == DRY_FIELD_RATE,
                            "The 15x15 paid cycle must latch " + DRY_FIELD_RATE + " mB/t, found " +
                                    machine.getRatedSteam());
                    helper.assertTrue(machine.getWaterConsumed() > machine.getCyclesStarted(),
                            "The startup mB alone is not enough: the cycle must already have paid " +
                                    "process water, consumed " + machine.getWaterConsumed() +
                                    " for " + machine.getCyclesStarted() + " cycles");
                    consumed[0] = machine.getWaterConsumed();
                    produced[0] = machine.getSteamProduced();
                    progress[0] = machine.getProgress();
                    heat[0] = machine.getHeat();
                })
                .thenWaitUntil(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    long planned = (long) machine.getRatedSteam() * machine.getHeat() /
                            SteamSolarBoilerMachine.HEAT_MAXIMUM;
                    helper.assertTrue(machine.getProgress() > 0 && machine.getCyclesStarted() >= 1,
                            "Waiting for the same paid cycle to still be running, progress " +
                                    machine.getProgress() + " cycles " + machine.getCyclesStarted());
                    helper.assertTrue(planned > 0,
                            "Waiting for the warmed cycle to plan a real process-water amount");
                    helper.assertTrue(machine.getWaterCarry() < planned,
                            "Waiting for a work tick whose planned process water exceeds the paid " +
                                    "carry, carry " + machine.getWaterCarry() + " planned " + planned);
                })
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    FluidHatchPartMachine input = UtilityTestRig.fluidHatch(helper, INPUT_HATCH);
                    int drained = input.tank.drainInternal(
                            new FluidStack(Fluids.WATER, input.tank.getFluidInTank(0).getAmount()),
                            FluidAction.EXECUTE).getAmount();
                    helper.assertTrue(drained > 0, "The test must drain the whole water fixture");
                    helper.assertTrue(input.tank.getFluidInTank(0).isEmpty(),
                            "The input hatch must be dry before the next planned process water");
                    helper.assertTrue(machine.getProgress() > 0 &&
                                    machine.getWaterConsumed() >= consumed[0] &&
                                    machine.getSteamProduced() >= produced[0],
                            "The dry failure must happen inside the already paid and running cycle");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        dryProbe.countNear(helper.absolutePos(UtilityTestRig.base()), 0.75D) == 1,
                        "Waiting for the missing process water to explode the controller through " +
                                "the single-controller GTM path; probe recorded " + dryProbe.total()))
                .thenExecute(() -> {
                    BlockPos controller = helper.absolutePos(UtilityTestRig.base());
                    helper.assertTrue(dryProbe.total() == 1,
                            "Exactly one controller-centered GTM explosion is expected, probe " +
                                    "recorded " + dryProbe.total());
                    helper.assertTrue(helper.getBlockState(UtilityTestRig.base()).isAir(),
                            "The exploded controller block must be removed at " + controller);
                    helper.assertTrue(MetaMachine.getMachine(helper.getLevel(), controller) == null,
                            "The exploded controller machine must be gone at " + controller);
                    helper.assertBlockPresent(GTMachines.FLUID_IMPORT_HATCH[0].getBlock(), INPUT_HATCH);
                    helper.assertBlockPresent(GTMachines.FLUID_EXPORT_HATCH[0].getBlock(), OUTPUT_HATCH);
                    helper.assertTrue(!ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain,
                            "The isolated dry batch must still run with terrain damage disabled");
                    helper.assertTrue(heat[0] > 0 && progress[0] > 0,
                            "The explosion must follow a warmed paid cycle, heat " + heat[0] +
                                    " progress " + progress[0]);
                })
                .thenExecute(() -> ClimateTestRig.restore(helper, climate[0]))
                .thenSucceed();
    }

    // ------------------------------------------------------------------ consecutive cycles

    /**
     * A clear day with water and a throttle changed during the paid cycle must not insert an idle
     * tick between two cycles: GTQT 1.9 {@code AbstractRecipeLogic.update} completes the cycle and
     * starts the qualified next one in the same game tick. The per-game-tick samples reject both a
     * visible {@code progress == 0} gap and the 2-point idle cooling of a fake gap tick, while the
     * exact 100-tick distances reject a silently skipped tick.
     */
    @GameTest(template = TEMPLATE, batch = "solar_boiler_consecutive", timeoutTicks = 700)
    public static void restartsTheNextClearCycleInTheSameTick(GameTestHelper helper) {
        ClimateTestRig.Snapshot[] climate = new ClimateTestRig.Snapshot[1];
        List<CycleSample> samples = new ArrayList<>();
        long[] firstStart = new long[1];
        int[] firstHeat = new int[1];
        long[] secondStart = new long[1];
        int[] secondHeat = new int[1];
        int[] cycles = new int[1];

        helper.onEachTick(() -> {
            MetaMachine machine = MetaMachine.getMachine(
                    helper.getLevel(), helper.absolutePos(UtilityTestRig.base()));
            if (machine instanceof SteamSolarBoilerMachine boiler) {
                samples.add(new CycleSample(helper.getLevel().getGameTime(),
                        boiler.getProgress(), boiler.getCyclesStarted(), boiler.getHeat()));
            }
        });

        helper.startSequence()
                .thenExecute(() -> climate[0] = ClimateTestRig.forceNoonAndClear(helper))
                .thenExecute(() -> UtilityTestRig.buildSolar(helper, FRONT, 5, 5, true))
                .thenIdle(2)
                .thenExecute(() -> {
                    FluidHatchPartMachine input = UtilityTestRig.fluidHatch(helper, INPUT_HATCH);
                    helper.assertTrue(input.tank.fillInternal(
                                    new FluidStack(Fluids.WATER, WATER_FIXTURE), FluidAction.EXECUTE) == WATER_FIXTURE,
                            "The input hatch must accept " + WATER_FIXTURE + " mB of water");
                })
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.solar(helper).isFormed(),
                        "Waiting for the 5x5 solar boiler"))
                .thenWaitUntil(() -> helper.assertTrue(
                                UtilityTestRig.solar(helper).getCyclesStarted() == 1,
                        "Waiting for the first paid cycle"))
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getProgress() > 0 && machine.getRatedSteam() == FIELD_RATE,
                            "The first cycle must be running at the latched rate, progress " +
                                    machine.getProgress() + " rated " + machine.getRatedSteam());
                    firstStart[0] = helper.getLevel().getGameTime();
                    firstHeat[0] = machine.getHeat();
                    cycles[0] = machine.getCyclesStarted();
                })
                .thenWaitUntil(() -> helper.assertTrue(
                                UtilityTestRig.solar(helper).getCyclesStarted() == cycles[0] + 1,
                        "Waiting for the second cycle to start"))
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    long elapsed = helper.getLevel().getGameTime() - firstStart[0];
                    helper.assertTrue(elapsed == SteamSolarBoilerMachine.CYCLE_TICKS,
                            "The next clear cycle must start in the same game tick the previous one " +
                                    "finishes, expected " + SteamSolarBoilerMachine.CYCLE_TICKS +
                                    " ticks but measured " + elapsed);
                    helper.assertTrue(machine.getProgress() > 0,
                            "No progress==0 sample may separate two eligible clear cycles, found " +
                                    machine.getProgress());
                    helper.assertTrue(machine.getHeat() - firstHeat[0] ==
                                    SteamSolarBoilerMachine.HEAT_INCREMENT * elapsed,
                            "Every working tick must warm by " +
                                    SteamSolarBoilerMachine.HEAT_INCREMENT + "; a fake gap tick " +
                                    "would cool by " + SteamSolarBoilerMachine.HEAT_REDUCTION +
                                    ", heat " + firstHeat[0] + " -> " + machine.getHeat() +
                                    " in " + elapsed + " ticks");
                    helper.assertTrue(machine.getRatedSteam() == FIELD_RATE,
                            "The same-tick restart must latch the unchanged throttle at " +
                                    FIELD_RATE + " mB/t, found " + machine.getRatedSteam());
                    secondStart[0] = helper.getLevel().getGameTime();
                    secondHeat[0] = machine.getHeat();
                    machine.setThrottle(SteamSolarBoilerMachine.MIN_THROTTLE);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                                UtilityTestRig.solar(helper).getCyclesStarted() == cycles[0] + 2,
                        "Waiting for the third cycle to start with the new throttle"))
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    long elapsed = helper.getLevel().getGameTime() - secondStart[0];
                    int expectedRated = FIELD_RATE * SteamSolarBoilerMachine.MIN_THROTTLE / 100;
                    helper.assertTrue(elapsed == SteamSolarBoilerMachine.CYCLE_TICKS,
                            "The new-throttle cycle must also start in the same tick as the " +
                                    "previous completion, measured " + elapsed + " ticks");
                    helper.assertTrue(machine.getProgress() > 0,
                            "The restarted cycle must already be running, progress " +
                                    machine.getProgress());
                    helper.assertTrue(machine.getHeat() - secondHeat[0] ==
                                    SteamSolarBoilerMachine.HEAT_INCREMENT * elapsed,
                            "The restarted cycle must not lose an idle cooling tick, heat " +
                                    secondHeat[0] + " -> " + machine.getHeat() + " in " + elapsed +
                                    " ticks");
                    helper.assertTrue(machine.getRatedSteam() == expectedRated,
                            "The same-tick restart must read the throttle set during the previous " +
                                    "cycle: expected " + expectedRated + " mB/t, found " +
                                    machine.getRatedSteam());
                    helper.assertTrue(machine.getCyclesStarted() == cycles[0] + 2,
                            "Exactly two same-tick restarts are expected, cycles " + cycles[0] +
                                    " -> " + machine.getCyclesStarted());
                    assertNoProgressGap(helper, samples, firstStart[0],
                            helper.getLevel().getGameTime());
                    assertLedger(helper, machine);
                })
                .thenExecute(() -> ClimateTestRig.restore(helper, climate[0]))
                .thenSucceed();
    }

    // ------------------------------------------------------------------ blocked boundary

    /**
     * A genuine night or rain boundary is the only place where the observed progress may be 0: the
     * already paid cycle still completes, the next start gate stays closed and the idle tick loses
     * exactly {@link SteamSolarBoilerMachine#HEAT_REDUCTION}. Clearing the sky starts the next
     * cycle again.
     */
    @GameTest(template = TEMPLATE, batch = "solar_boiler_blocked", timeoutTicks = 900)
    public static void keepsARealNightAndRainBoundaryAtProgressZero(GameTestHelper helper) {
        ClimateTestRig.Snapshot[] climate = new ClimateTestRig.Snapshot[1];
        int[] cycles = new int[1];
        int[] idleHeat = new int[1];

        helper.startSequence()
                .thenExecute(() -> climate[0] = ClimateTestRig.forceNoonAndClear(helper))
                .thenExecute(() -> UtilityTestRig.buildSolar(helper, FRONT, 5, 5, true))
                .thenIdle(2)
                .thenExecute(() -> {
                    FluidHatchPartMachine input = UtilityTestRig.fluidHatch(helper, INPUT_HATCH);
                    helper.assertTrue(input.tank.fillInternal(
                                    new FluidStack(Fluids.WATER, WATER_FIXTURE), FluidAction.EXECUTE) == WATER_FIXTURE,
                            "The input hatch must accept " + WATER_FIXTURE + " mB of water");
                })
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.solar(helper).isFormed(),
                        "Waiting for the 5x5 solar boiler"))
                .thenWaitUntil(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getProgress() >= 5 && machine.getCyclesStarted() == 1,
                            "Waiting for a running paid cycle before forcing real night, progress " +
                                    machine.getProgress());
                })
                .thenExecute(() -> {
                    cycles[0] = UtilityTestRig.solar(helper).getCyclesStarted();
                    helper.getLevel().setDayTime(18_000L);
                    helper.getLevel().updateSkyBrightness();
                    helper.assertFalse(helper.getLevel().isDay(),
                            "18:00 game time must be a real night for the start gate");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                                UtilityTestRig.solar(helper).getProgress() == 0,
                        "Waiting for the paid cycle to finish under the real night"))
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getCyclesStarted() == cycles[0],
                            "A real night must block the next cycle, cycles " + cycles[0] + " -> " +
                                    machine.getCyclesStarted());
                    helper.assertTrue(machine.getProgress() == 0 && machine.getRatedSteam() == 0,
                            "A blocked night boundary must stay at progress 0 with no latched rate, " +
                                    "progress " + machine.getProgress() + " rated " +
                                    machine.getRatedSteam());
                    idleHeat[0] = machine.getHeat();
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getProgress() == 0 &&
                                    machine.getCyclesStarted() == cycles[0],
                            "A real night must keep observing progress 0, progress " +
                                    machine.getProgress() + " cycles " + machine.getCyclesStarted());
                    helper.assertTrue(machine.getHeat() == idleHeat[0] -
                                    SteamSolarBoilerMachine.HEAT_REDUCTION * 20,
                            "A genuinely blocked boundary must idle with exactly " +
                                    SteamSolarBoilerMachine.HEAT_REDUCTION + " heat per tick, heat " +
                                    idleHeat[0] + " -> " + machine.getHeat());
                })
                .thenExecute(() -> {
                    ClimateTestRig.noonAndClear(helper);
                    helper.assertTrue(helper.getLevel().isDay() && !helper.getLevel().isRaining(),
                            "The restored noon must reopen the start gate");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                                UtilityTestRig.solar(helper).getCyclesStarted() > cycles[0],
                        "Clear noon must start the next cycle"))
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getProgress() > 0,
                            "The next clear cycle must be running, progress " + machine.getProgress());
                    cycles[0] = machine.getCyclesStarted();
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(UtilityTestRig.solar(helper).getProgress() > 0,
                            "The second paid cycle must still be running before the rain");
                    ClimateTestRig.forceRain(helper);
                    helper.assertTrue(helper.getLevel().isRaining(),
                            "The forced rain must be active");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                                UtilityTestRig.solar(helper).getProgress() == 0,
                        "Waiting for the paid cycle to finish under rain"))
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getCyclesStarted() == cycles[0],
                            "Rain must block the next cycle, cycles " + cycles[0] + " -> " +
                                    machine.getCyclesStarted());
                    helper.assertTrue(machine.getProgress() == 0 && machine.getRatedSteam() == 0,
                            "A blocked rainy boundary must stay at progress 0 with no latched rate, " +
                                    "progress " + machine.getProgress() + " rated " +
                                    machine.getRatedSteam());
                    idleHeat[0] = machine.getHeat();
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getProgress() == 0 &&
                                    machine.getCyclesStarted() == cycles[0],
                            "Rain must keep observing progress 0, progress " + machine.getProgress() +
                                    " cycles " + machine.getCyclesStarted());
                    helper.assertTrue(machine.getHeat() == idleHeat[0] -
                                    SteamSolarBoilerMachine.HEAT_REDUCTION * 20,
                            "A genuinely blocked rainy boundary must idle with exactly " +
                                    SteamSolarBoilerMachine.HEAT_REDUCTION + " heat per tick, heat " +
                                    idleHeat[0] + " -> " + machine.getHeat());
                })
                .thenExecute(() -> {
                    ClimateTestRig.clear(helper);
                    helper.assertFalse(helper.getLevel().isRaining(),
                            "The forced clear must stop the rain");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                                UtilityTestRig.solar(helper).getCyclesStarted() > cycles[0],
                        "Clear weather must start the next cycle"))
                .thenExecute(() -> ClimateTestRig.restore(helper, climate[0]))
                .thenSucceed();
    }

    // ------------------------------------------------------------------ persistence

    /**
     * The paid cycle, its latched rate and the 0..159 water credit are persisted player-paid state:
     * breaking and rebuilding the shell must not refund, reset or double-charge them, and the
     * persisted carry is stored unscaled (the 1.9 {@code * 1000} defect is not reproduced).
     */
    @GameTest(template = TEMPLATE, batch = "solar_boiler_persistence", timeoutTicks = 700)
    public static void keepsThePaidCycleAndCarryAcrossInvalidation(GameTestHelper helper) {
        ClimateTestRig.Snapshot[] climate = new ClimateTestRig.Snapshot[1];
        BlockPos[] broken = new BlockPos[1];
        int[] progress = new int[1];
        int[] rated = new int[1];
        int[] cycles = new int[1];

        helper.startSequence()
                .thenExecute(() -> climate[0] = ClimateTestRig.forceNoonAndClear(helper))
                .thenExecute(() -> UtilityTestRig.buildSolar(helper, FRONT, 5, 5, true))
                .thenIdle(2)
                .thenExecute(() -> {
                    FluidHatchPartMachine input = UtilityTestRig.fluidHatch(helper, INPUT_HATCH);
                    helper.assertTrue(input.tank.fillInternal(
                                    new FluidStack(Fluids.WATER, WATER_FIXTURE), FluidAction.EXECUTE) == WATER_FIXTURE,
                            "The input hatch must accept " + WATER_FIXTURE + " mB of water");
                })
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.solar(helper).isFormed(),
                        "Waiting for the 5x5 solar boiler"))
                .thenWaitUntil(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getProgress() >= 10 && machine.getProgress() <= 30 &&
                                    machine.getWaterCarry() > 0,
                            "Waiting for a running cycle with a non-zero carry, progress " +
                                    machine.getProgress() + " carry " + machine.getWaterCarry());
                })
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    // The persisted block-entity tag is the real save payload.
                    BlockEntity entity = helper.getLevel().getBlockEntity(helper.absolutePos(UtilityTestRig.base()));
                    helper.assertTrue(entity != null, "The controller block entity must exist");
                    CompoundTag tag = entity.saveWithoutMetadata();
                    Integer savedCarry = persistedInt(tag, "waterCredit");
                    Integer savedProgress = persistedInt(tag, "progress");
                    Integer savedRated = persistedInt(tag, "ratedSteam");
                    helper.assertTrue(savedCarry != null,
                            "The water carry must be persisted so a paid cycle survives a reload: " + tag);
                    helper.assertTrue(savedCarry == machine.getWaterCarry(),
                            "The persisted carry must equal the live carry, saved " + savedCarry +
                                    " live " + machine.getWaterCarry());
                    helper.assertTrue(savedCarry >= 0 && savedCarry < SteamSolarBoilerMachine.STEAM_PER_WATER,
                            "The persisted carry must be a plain 0..159 steam unit, found " + savedCarry);
                    helper.assertTrue(savedProgress != null && savedProgress == machine.getProgress(),
                            "The cycle progress must be persisted, found " + savedProgress);
                    helper.assertTrue(savedRated != null && savedRated == machine.getRatedSteam(),
                            "The latched rate must be persisted, found " + savedRated);

                    progress[0] = machine.getProgress();
                    rated[0] = machine.getRatedSteam();
                    cycles[0] = machine.getCyclesStarted();
                    broken[0] = UtilityTestRig.base().relative(Direction.SOUTH, 4);
                    helper.setBlock(broken[0], Blocks.AIR);
                })
                .thenWaitUntil(() -> helper.assertFalse(UtilityTestRig.solar(helper).isFormed(),
                        "Breaking the back frame must invalidate the solar boiler"))
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    progress[0] = machine.getProgress();
                    rated[0] = machine.getRatedSteam();
                    cycles[0] = machine.getCyclesStarted();
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertFalse(machine.isFormed(), "The broken shell must stay unformed");
                    helper.assertTrue(machine.getProgress() == progress[0],
                            "An unformed boiler must keep its paid cycle, progress " + progress[0] + " -> " +
                                    machine.getProgress());
                    helper.assertTrue(machine.getRatedSteam() == rated[0],
                            "An unformed boiler must keep its latched rate, rated " + rated[0] + " -> " +
                                    machine.getRatedSteam());
                    helper.assertTrue(machine.getCyclesStarted() == cycles[0],
                            "An unformed boiler must not start a cycle");
                    helper.setBlock(broken[0], GTBlocks.MACHINE_CASING_ULV.get());
                })
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.solar(helper).isFormed(),
                        "Replacing the back frame must reform the solar boiler"))
                .thenWaitUntil(() -> helper.assertTrue(
                        UtilityTestRig.solar(helper).getLastTickSteam() > 0,
                        "Waiting for the reformed boiler to resume its paid cycle"))
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getCyclesStarted() == cycles[0],
                            "Reforming must not spend another startup mB, cycles " + cycles[0] + " -> " +
                                    machine.getCyclesStarted());
                    helper.assertTrue(machine.getRatedSteam() == rated[0],
                            "Reforming must keep the latched rate, rated " + rated[0] + " -> " +
                                    machine.getRatedSteam());
                    helper.assertTrue(machine.getProgress() > progress[0],
                            "Reforming must continue the paid cycle, progress " + progress[0] + " -> " +
                                    machine.getProgress());
                    assertLedger(helper, machine);
                })
                .thenExecute(() -> ClimateTestRig.restore(helper, climate[0]))
                .thenSucceed();
    }

    // ------------------------------------------------------------------ batch isolation

    /*
     * The forced daylight/weather is level-global. Each weather test owns a single-test batch, so
     * the batch runner runs one forced sky at a time; these after-batch hooks release the pending
     * climate snapshot even when an assertion failed before the success-tail restore. The vanilla
     * runner calls the after-batch function for both a passed and a failed batch.
     */
    private static TestExplosionProbe startupProbe;
    private static TestExplosionProbe dryProbe;
    private static boolean dryOldTerrainDamage = true;

    @BeforeBatch(batch = "solar_boiler_water_startup")
    public static void installStartupWaterBatch(ServerLevel level) {
        startupProbe = new TestExplosionProbe(level);
        startupProbe.install();
    }

    @AfterBatch(batch = "solar_boiler_water_startup")
    public static void releaseStartupWaterBatch(ServerLevel level) {
        if (startupProbe != null) {
            startupProbe.uninstall();
            startupProbe = null;
        }
        ClimateTestRig.restorePending(level);
    }

    @BeforeBatch(batch = "solar_boiler_water_dry")
    public static void installDryWaterBatch(ServerLevel level) {
        dryOldTerrainDamage = ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain;
        ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain = false;
        dryProbe = new TestExplosionProbe(level);
        dryProbe.install();
    }

    @AfterBatch(batch = "solar_boiler_water_dry")
    public static void releaseDryWaterBatch(ServerLevel level) {
        if (dryProbe != null) {
            dryProbe.uninstall();
            dryProbe = null;
        }
        ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain = dryOldTerrainDamage;
        ClimateTestRig.restorePending(level);
    }

    @AfterBatch(batch = "solar_boiler_full_output")
    public static void releaseFullOutputClimate(ServerLevel level) {
        ClimateTestRig.restorePending(level);
    }

    @AfterBatch(batch = "solar_boiler_weather")
    public static void releaseWeatherClimate(ServerLevel level) {
        ClimateTestRig.restorePending(level);
    }

    @AfterBatch(batch = "solar_boiler_throttle")
    public static void releaseThrottleClimate(ServerLevel level) {
        ClimateTestRig.restorePending(level);
    }

    @AfterBatch(batch = "solar_boiler_consecutive")
    public static void releaseConsecutiveClimate(ServerLevel level) {
        ClimateTestRig.restorePending(level);
    }

    @AfterBatch(batch = "solar_boiler_blocked")
    public static void releaseBlockedClimate(ServerLevel level) {
        ClimateTestRig.restorePending(level);
    }

    @AfterBatch(batch = "solar_boiler_persistence")
    public static void releasePersistenceClimate(ServerLevel level) {
        ClimateTestRig.restorePending(level);
    }

    // ------------------------------------------------------------------ helpers

    /**
     * One game-tick sample of the paid-cycle state, used to reject an inserted idle tick and the
     * 2-point idle cooling between two eligible clear cycles.
     */
    private record CycleSample(long gameTime, int progress, int cyclesStarted, int heat) {}

    /** Asserts that every sampled tick between two same-tick restarts still carries a paid cycle. */
    private static void assertNoProgressGap(GameTestHelper helper, List<CycleSample> samples,
                                            long fromGameTime, long toGameTime) {
        int checked = 0;
        for (CycleSample sample : samples) {
            if (sample.gameTime() < fromGameTime || sample.gameTime() > toGameTime) continue;
            if (sample.cyclesStarted() < 1) continue;
            checked++;
            helper.assertTrue(sample.progress() > 0,
                    "A clear, watered, same-tick restart must never expose progress 0 between " +
                            "cycles, sample " + sample);
        }
        int expected = (int) (toGameTime - fromGameTime) + 1;
        helper.assertTrue(checked == expected,
                "The per-tick sampler must observe the whole same-tick restart window, checked " +
                        checked + " of " + expected + " ticks");
    }

    /** Asserts the exact 160 steam : 1 water ledger, startup water excluded. */
    private static void assertLedger(GameTestHelper helper, SteamSolarBoilerMachine machine) {
        long processWater = machine.getWaterConsumed() - machine.getCyclesStarted();
        helper.assertTrue(processWater * SteamSolarBoilerMachine.STEAM_PER_WATER ==
                        machine.getSteamProduced() + machine.getWaterCarry(),
                "160:1 water ledger broken: process water " + processWater + " for " +
                        machine.getSteamProduced() + " steam with carry " + machine.getWaterCarry());
        helper.assertTrue(machine.getWaterCarry() >= 0 &&
                        machine.getWaterCarry() < SteamSolarBoilerMachine.STEAM_PER_WATER,
                "The live carry must stay a plain 0..159 steam unit, found " + machine.getWaterCarry());
        helper.assertTrue(machine.getSteamVented() <= machine.getSteamProduced(),
                "Vented steam cannot exceed generated steam");
    }

    /** Finds a persisted int anywhere in the block-entity tag, like the dedicated NBT readers. */
    private static Integer persistedInt(CompoundTag tag, String key) {
        if (tag.contains(key, Tag.TAG_INT)) return tag.getInt(key);
        for (String child : tag.getAllKeys()) {
            Tag value = tag.get(child);
            if (value instanceof CompoundTag compound) {
                Integer found = persistedInt(compound, key);
                if (found != null) return found;
            } else if (value instanceof ListTag list) {
                for (Tag element : list) {
                    if (element instanceof CompoundTag compound) {
                        Integer found = persistedInt(compound, key);
                        if (found != null) return found;
                    }
                }
            }
        }
        return null;
    }
}
