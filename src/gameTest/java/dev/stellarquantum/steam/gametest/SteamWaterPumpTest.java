package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.SteamHatchPartMachine;
import dev.stellarquantum.steam.SteamWaterPumpMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Real-world acceptance of the 1.9 steam water pump batch law.
 *
 * <p>The pump owns a dedicated batch because it forces the level-global weather: vanilla
 * {@code GameTestBatchRunner} runs one batch at a time, so a single-test batch cannot leak its
 * clear-weather window into another static-weather test. The exact day time, weather flags,
 * rain/thunder levels and remaining weather timers are saved and restored, and the after-batch hook
 * releases the pending snapshot even when the test fails before its success-tail restore.</p>
 *
 * <p>Covered on the shipped {@code steam_water_pump} blueprint: a full-room batch, a partial-room
 * batch that still spends the whole steam batch, a full hatch that spends the whole batch without
 * storing anything, the real 20-tick batch period, a short batch that spends and pumps nothing, and
 * the exact-batch recovery.</p>
 */
@GameTestHolder("stellar_quantum_steam")
@PrefixGameTestTemplate(false)
public class SteamWaterPumpTest {
    private static final BlockPos STEAM = new BlockPos(1, 4, 3);
    private static final BlockPos OUTPUT = new BlockPos(3, 4, 3);

    @GameTest(template = "steam_water_pump", batch = "steam_water_pump_capacity", timeoutTicks = 700)
    public static void spendsTheWholeRatedBatchWhateverTheOutputHolds(GameTestHelper helper) {
        SteamWaterPumpMachine machine = UtilityTestRig.pump(helper);
        SteamHatchPartMachine steam = UtilityTestRig.steamHatch(helper, STEAM);
        FluidHatchPartMachine water = UtilityTestRig.fluidHatch(helper, OUTPUT);
        ClimateTestRig.Snapshot[] climate = new ClimateTestRig.Snapshot[1];
        int[] batch = new int[1];
        int[] steamBefore = new int[1];
        int[] waterBefore = new int[1];
        long[] firstBatchTime = new long[1];

        helper.startSequence()
                .thenExecute(() -> climate[0] = ClimateTestRig.forceNoonAndClear(helper))
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for the steam water pump"))
                .thenWaitUntil(() -> helper.assertTrue(machine.getBiomeModifier() != 0,
                        "Waiting for the first 20-tick biome rating"))
                .thenExecute(() -> {
                    // 1.9 rating: plains/forest 250 * 4 = 1000 and an 8000 mB ULV 1x export hatch
                    // gives x2, so one clear 20-tick batch is 8000 mB of steam and water.
                    helper.assertTrue(machine.getBiomeModifier() == 1000,
                            "The plain test biome must rate the 1.9 250 * 4 = 1000, found " +
                                    machine.getBiomeModifier());
                    helper.assertTrue(machine.getHatchModifier() == 2,
                            "The shipped 8000 mB export hatch must rate x2, found " +
                                    machine.getHatchModifier());
                    batch[0] = machine.fluidProduction();
                    helper.assertTrue(batch[0] == 8000,
                            "One clear batch must rate 8000 mB, found " + batch[0]);
                    // Reset both hatches so nothing a pre-test interval may have done can leak
                    // into the measured batches.
                    int heldWater = amount(water);
                    if (heldWater > 0) {
                        helper.assertTrue(water.tank.drainInternal(
                                        new FluidStack(Fluids.WATER, heldWater), FluidAction.EXECUTE).getAmount()
                                        == heldWater,
                                "The test must be able to reset the export hatch");
                    }
                    int heldSteam = amount(steam);
                    if (heldSteam > 0) {
                        helper.assertTrue(steam.tank.drainInternal(
                                        new FluidStack(GTMaterials.Steam.getFluid(), heldSteam),
                                        FluidAction.EXECUTE).getAmount() == heldSteam,
                                "The test must be able to reset the steam hatch");
                    }
                    helper.assertTrue(steam.tank.fillInternal(
                                    new FluidStack(GTMaterials.Steam.getFluid(), 2 * batch[0]),
                                    FluidAction.EXECUTE) == 2 * batch[0],
                            "The steam hatch must accept two full batches");
                    helper.assertTrue(water.tank.getFluidInTank(0).isEmpty(),
                            "The export hatch must start empty, found " + amount(water));
                })
                // Case 1: the export hatch has full room, so the whole batch is delivered.
                .thenExecute(() -> {
                    steamBefore[0] = amount(steam);
                    waterBefore[0] = amount(water);
                })
                .thenWaitUntil(() -> helper.assertTrue(amount(steam) < steamBefore[0],
                        "Waiting for the full-room batch"))
                .thenExecute(() -> {
                    helper.assertTrue(steamBefore[0] - amount(steam) == batch[0],
                            "One batch must spend exactly " + batch[0] + " mB of steam, spent " +
                                    (steamBefore[0] - amount(steam)));
                    helper.assertTrue(amount(water) == batch[0],
                            "A full-room batch must store exactly " + batch[0] + " mB, found " + amount(water));
                    helper.assertTrue(machine.getLastProduction() == batch[0],
                            "The full-room batch must report " + batch[0] + " mB, found " +
                                    machine.getLastProduction());
                })
                // Case 2: 3000 mB of room, so the whole batch is still spent.
                .thenExecute(() -> {
                    int drained = water.tank.drainInternal(
                            new FluidStack(Fluids.WATER, 3000), FluidAction.EXECUTE).getAmount();
                    helper.assertTrue(drained == 3000, "The test must drain 3000 mB, drained " + drained);
                    steamBefore[0] = amount(steam);
                    waterBefore[0] = amount(water);
                    helper.assertTrue(waterBefore[0] == 5000,
                            "The partial fixture must leave 3000 mB of room, found " + waterBefore[0]);
                })
                .thenWaitUntil(() -> helper.assertTrue(amount(steam) < steamBefore[0],
                        "Waiting for the partial-room batch"))
                .thenExecute(() -> {
                    helper.assertTrue(steamBefore[0] - amount(steam) == batch[0],
                            "A partial room must still spend the whole " + batch[0] + " mB batch, spent " +
                                    (steamBefore[0] - amount(steam)));
                    helper.assertTrue(amount(water) == water.tank.getTankCapacity(0),
                            "A partial room must be filled to the hatch capacity, found " + amount(water) +
                                    '/' + water.tank.getTankCapacity(0));
                    helper.assertTrue(amount(water) == waterBefore[0] + 3000,
                            "Only the real 3000 mB of room may be stored, found " +
                                    (amount(water) - waterBefore[0]));
                    helper.assertTrue(machine.getLastProduction() == 3000,
                            "The partial batch must report the 3000 mB actually stored, found " +
                                    machine.getLastProduction());
                })
                // Case 3: a full export hatch still spends the whole batch, once every 20 ticks.
                .thenExecute(() -> {
                    helper.assertTrue(amount(water) == water.tank.getTankCapacity(0),
                            "The export hatch must be full before the no-room case, found " + amount(water));
                    helper.assertTrue(steam.tank.fillInternal(
                                    new FluidStack(GTMaterials.Steam.getFluid(), 2 * batch[0]),
                                    FluidAction.EXECUTE) == 2 * batch[0],
                            "The steam hatch must accept two more batches");
                    steamBefore[0] = amount(steam);
                    waterBefore[0] = amount(water);
                })
                .thenWaitUntil(() -> helper.assertTrue(amount(steam) < steamBefore[0],
                        "Waiting for the first no-room batch"))
                .thenExecute(() -> {
                    helper.assertTrue(steamBefore[0] - amount(steam) == batch[0],
                            "A full hatch must still spend the whole " + batch[0] + " mB batch, spent " +
                                    (steamBefore[0] - amount(steam)));
                    helper.assertTrue(amount(water) == waterBefore[0],
                            "A full hatch must accept no water, amount " + waterBefore[0] + " -> " +
                                    amount(water));
                    helper.assertTrue(machine.getLastProduction() == 0,
                            "A full hatch must store nothing, reported " + machine.getLastProduction());
                    firstBatchTime[0] = helper.getLevel().getGameTime();
                })
                .thenWaitUntil(() -> helper.assertTrue(amount(steam) < steamBefore[0] - batch[0],
                        "Waiting for the second no-room batch"))
                .thenExecute(() -> {
                    long elapsed = helper.getLevel().getGameTime() - firstBatchTime[0];
                    helper.assertTrue(elapsed == 20,
                            "The pump must run one batch every 20 ticks, measured " + elapsed);
                    helper.assertTrue(amount(steam) == steamBefore[0] - 2 * batch[0],
                            "Two batches must spend " + 2 * batch[0] + " mB, steam left " + amount(steam));
                    helper.assertTrue(amount(water) == waterBefore[0],
                            "A full hatch must still accept no water");
                    helper.assertTrue(machine.getLastProduction() == 0,
                            "A full hatch must keep storing nothing");
                })
                // Case 4: less than a whole batch does nothing.
                .thenExecute(() -> {
                    helper.assertTrue(amount(steam) == 0,
                            "The two no-room batches must have spent the fixture, found " + amount(steam));
                    helper.assertTrue(steam.tank.fillInternal(
                                    new FluidStack(GTMaterials.Steam.getFluid(), batch[0] - 1),
                                    FluidAction.EXECUTE) == batch[0] - 1,
                            "The steam hatch must accept a short batch");
                    steamBefore[0] = amount(steam);
                    waterBefore[0] = amount(water);
                    helper.assertTrue(steamBefore[0] == batch[0] - 1,
                            "The short fixture must be one mB below the batch, found " + steamBefore[0]);
                })
                .thenIdle(45)
                .thenExecute(() -> {
                    helper.assertTrue(amount(steam) == steamBefore[0],
                            "A short batch must spend no steam, " + steamBefore[0] + " -> " + amount(steam));
                    helper.assertTrue(amount(water) == waterBefore[0],
                            "A short batch must pump no water, " + waterBefore[0] + " -> " + amount(water));
                    helper.assertTrue(machine.getLastProduction() == 0,
                            "A short batch must report no output, found " + machine.getLastProduction());
                })
                // Case 5: topping up to exactly one batch works and fills only the real room.
                .thenExecute(() -> {
                    helper.assertTrue(steam.tank.fillInternal(
                                    new FluidStack(GTMaterials.Steam.getFluid(), 1),
                                    FluidAction.EXECUTE) == 1,
                            "The steam hatch must accept the one-mB top-up");
                    helper.assertTrue(amount(steam) == batch[0],
                            "The topped-up fixture must be exactly one batch, found " + amount(steam));
                    int drained = water.tank.drainInternal(
                            new FluidStack(Fluids.WATER, 4000), FluidAction.EXECUTE).getAmount();
                    helper.assertTrue(drained == 4000, "The test must drain 4000 mB, drained " + drained);
                    steamBefore[0] = amount(steam);
                    waterBefore[0] = amount(water);
                    helper.assertTrue(waterBefore[0] == 4000,
                            "The refill fixture must leave 4000 mB of room, found " + waterBefore[0]);
                })
                .thenWaitUntil(() -> helper.assertTrue(amount(steam) < steamBefore[0],
                        "Waiting for the topped-up batch"))
                .thenExecute(() -> {
                    helper.assertTrue(steamBefore[0] - amount(steam) == batch[0],
                            "The topped-up batch must spend exactly " + batch[0] + " mB");
                    helper.assertTrue(amount(water) == water.tank.getTankCapacity(0),
                            "The topped-up batch must fill the remaining room");
                    helper.assertTrue(machine.getLastProduction() == 4000,
                            "The topped-up partial batch must report the 4000 mB stored, found " +
                                    machine.getLastProduction());
                })
                .thenExecute(() -> ClimateTestRig.restore(helper, climate[0]))
                .thenSucceed();
    }

    /** Releases the forced sky even if an assertion failed before the success-tail restore. */
    @AfterBatch(batch = "steam_water_pump_capacity")
    public static void releaseForcedClimate(ServerLevel level) {
        ClimateTestRig.restorePending(level);
    }

    private static int amount(SteamHatchPartMachine hatch) {
        return hatch.tank.getFluidInTank(0).getAmount();
    }

    private static int amount(FluidHatchPartMachine hatch) {
        return hatch.tank.getFluidInTank(0).getAmount();
    }
}
