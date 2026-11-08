package dev.stellarquantum.steam.gametest;

import dev.stellarquantum.steam.LeadCoalCombustorMachine;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Source-side coal combustor behaviour. The assertions deliberately measure the real tick law
 * instead of the "80 HU/t" tooltip figure, and they never depend on a global RNG roll for ash.
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeatCombustorTest {

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 200)
    public static void rejectsNonFuelAndNeverBurnsAFuelContainer(GameTestHelper helper) {
        var combustor = HeatTestRig.placeCombustor(helper, HeatTestRig.STANDALONE_C);
        var heat = combustor.getHeatContainer();
        helper.startSequence().thenIdle(1).thenExecute(() -> {
            var dirt = new ItemStack(Items.DIRT);
            var dirtRemainder = combustor.importItems.insertItem(0, dirt.copy(), false);
            helper.assertTrue(dirtRemainder.is(Items.DIRT) && dirtRemainder.getCount() == 1,
                    "A non-fuel item must be rejected with the unchanged stack, got " + dirtRemainder +
                            "; " + HeatTestRig.describe(combustor));
            helper.assertTrue(combustor.importItems.getStackInSlot(0).isEmpty(),
                    "A rejected non-fuel item must leave the fuel slot empty; " +
                            HeatTestRig.describe(combustor));

            // Lava buckets are burnable in vanilla but the source filter rejects any fluid
            // container. The rejection has to be unambiguous: unchanged bucket, empty slot.
            var lavaBucket = new ItemStack(Items.LAVA_BUCKET);
            var remainder = combustor.importItems.insertItem(0, lavaBucket, false);
            helper.assertTrue(remainder.is(Items.LAVA_BUCKET) && remainder.getCount() == 1,
                    "A lava bucket must be rejected with the unchanged bucket, got " + remainder + "; " +
                            HeatTestRig.describe(combustor));
            helper.assertTrue(combustor.importItems.getStackInSlot(0).isEmpty(),
                    "A rejected lava bucket must leave the fuel slot empty; " +
                            HeatTestRig.describe(combustor));
        }).thenIdle(20).thenExecute(() -> {
            helper.assertTrue(combustor.importItems.getStackInSlot(0).isEmpty(),
                    "A rejected fuel container must never appear in the fuel slot after ticking; " +
                            HeatTestRig.describe(combustor));
            helper.assertTrue(combustor.exportItems.getStackInSlot(0).isEmpty(),
                    "A rejected lava bucket must not leave a burned-out bucket in the ash slot; " +
                            HeatTestRig.describe(combustor));
            helper.assertTrue(combustor.getFuelMaxBurnTime() == 0 && combustor.getFuelBurnTimeLeft() == 0,
                    "A lava bucket must never become combustor fuel; " + HeatTestRig.describe(combustor));
            helper.assertFalse(combustor.isBurning(),
                    "A rejected fluid container must not activate the combustor; " +
                            HeatTestRig.describe(combustor));
            helper.assertTrue(heat.getHeatStored() == 0 && heat.getTemperature() == HeatTestRig.ROOM_TEMPERATURE,
                    "A rejected fuel must not create heat; " + HeatTestRig.describe(combustor));
        }).thenSucceed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 300)
    public static void coalHeatsInFiveKelvinStepsOnTwelveTickBoundaries(GameTestHelper helper) {
        var combustor = HeatTestRig.placeCombustor(helper, HeatTestRig.STANDALONE_C);
        var heat = combustor.getHeatContainer();
        int[] lastTemperature = { heat.getTemperature() };
        long[] firstChangeOffset = { -1 };
        long[] lastChangeOffset = { -1 };
        int[] changes = { 0 };
        var sequence = helper.startSequence()
                .thenExecute(() -> helper.assertTrue(
                        combustor.importItems.insertItem(0, new ItemStack(Items.COAL), false).isEmpty(),
                        "The combustor must accept the one test coal; " + HeatTestRig.describe(combustor)))
                .thenWaitUntil(() -> helper.assertTrue(combustor.getFuelMaxBurnTime() > 0 && combustor.isBurning(),
                        "Waiting for one coal to start burning; " + HeatTestRig.describe(combustor)));
        for (int tick = 0; tick < 26; tick++) {
            sequence.thenIdle(1).thenExecute(() -> {
                int now = heat.getTemperature();
                int delta = now - lastTemperature[0];
                helper.assertTrue(delta == 0 || delta == 5,
                        "Coal must heat in 5 K source steps, saw a " + delta + " K jump; " +
                                "offset=" + combustor.getOffsetTimer() + "; " + HeatTestRig.describe(combustor));
                if (delta == 5) {
                    long offset = combustor.getOffsetTimer();
                    if (firstChangeOffset[0] < 0) firstChangeOffset[0] = offset;
                    if (lastChangeOffset[0] >= 0) {
                        long spacing = offset - lastChangeOffset[0];
                        helper.assertTrue(Math.floorMod(spacing, 12) == 0,
                                "Consecutive coal heat steps must be 12 offset ticks apart, got " + spacing +
                                        " (offsets " + lastChangeOffset[0] + " -> " + offset + "); " +
                                        HeatTestRig.describe(combustor));
                    }
                    helper.assertTrue(Math.floorMod(offset, 12) == Math.floorMod(firstChangeOffset[0], 12),
                            "Every coal heat step must keep the same 12-tick phase; " +
                                    HeatTestRig.describe(combustor));
                    lastChangeOffset[0] = offset;
                    changes[0]++;
                }
                lastTemperature[0] = now;
            });
        }
        sequence.thenExecute(() -> {
            helper.assertTrue(changes[0] >= 1,
                    "One coal must have produced at least one 12-tick heat step; " +
                            "offset=" + combustor.getOffsetTimer() + "; " + HeatTestRig.describe(combustor));
            helper.assertTrue(heat.getTemperature() > HeatTestRig.ROOM_TEMPERATURE &&
                            heat.getTemperature() < 373,
                    "A cold coal run must warm naturally but stay below the 373 K generation threshold; " +
                            HeatTestRig.describe(combustor));
            long consumed = HeatTestRig.COAL_BURN_TIME - combustor.getFuelBurnTimeLeft();
            helper.assertTrue(consumed >= 1 && consumed <= 3,
                    "26 ticks of coal must consume 1-3 of the 1600 burn ticks, consumed " + consumed + "; " +
                            HeatTestRig.describe(combustor));
            // The source produces no heat per tick below 373 K. Treating the 80 HU/t tooltip as HU/t
            // would already exceed 640 HU in 26 ticks; the real law stays at a few 96 HU steps.
            helper.assertTrue(heat.getHeatStored() <= 3L * 96L,
                    "Cold coal must not produce tooltip-average heat, got " + heat.getHeatStored() + " HU; " +
                            HeatTestRig.describe(combustor));
        }).thenSucceed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 300)
    public static void fullAshSlotDoesNotStopBurningAndKeepsItsContents(GameTestHelper helper) {
        var combustor = HeatTestRig.placeCombustor(helper, HeatTestRig.STANDALONE_C);
        var heat = combustor.getHeatContainer();
        var ash = new ItemStack(Items.IRON_NUGGET, 64);
        combustor.exportItems.setStackInSlot(0, ash.copy());
        helper.startSequence()
                .thenExecute(() -> helper.assertTrue(
                        combustor.importItems.insertItem(0, new ItemStack(Items.COAL), false).isEmpty(),
                        "The combustor must accept coal; " + HeatTestRig.describe(combustor)))
                .thenWaitUntil(() -> helper.assertTrue(combustor.getFuelMaxBurnTime() > 0 && combustor.isBurning(),
                        "Waiting for coal to burn with a full ash slot; " + HeatTestRig.describe(combustor)))
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(combustor.isBurning(),
                            "A full ash slot must not stop combustion; " + HeatTestRig.describe(combustor));
                    helper.assertTrue(heat.getTemperature() > HeatTestRig.ROOM_TEMPERATURE &&
                                    heat.getHeatStored() > 0,
                            "A full ash slot must not stop heat production; " + HeatTestRig.describe(combustor));
                    var stored = combustor.exportItems.getStackInSlot(0);
                    helper.assertTrue(stored.is(Items.IRON_NUGGET) && stored.getCount() == 64,
                            "The existing ash-slot contents must be preserved when an ash insertion fails, got " +
                                    stored + "; " + HeatTestRig.describe(combustor));
                })
                .thenSucceed();
        // The source rolls ash by chance; asserting an exact ash drop here would be flaky. The
        // important source rule covered above is that a full ash slot never blocks burning.
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 300)
    public static void residualHeatGeneratesEveryTenTicksWhileCoolingEveryFortySixTicks(GameTestHelper helper) {
        var combustor = HeatTestRig.placeCombustor(helper, HeatTestRig.STANDALONE_C);
        var heat = combustor.getHeatContainer();
        int[] lastTemperature = { 400 };
        long[] lastHu = { 0 };
        long[] firstHeatOffset = { -1 };
        long[] lastHeatOffset = { -1 };
        long[] lastCoolOffset = { -1 };
        int[] heatSteps = { 0 };
        int[] coolSteps = { 0 };
        long[] generatedHu = { 0 };
        var sequence = helper.startSequence()
                .thenIdle(1)
                .thenExecute(() -> {
                    heat.changeHeat(-heat.getHeatStored());
                    heat.setTemperature(400);
                    lastTemperature[0] = heat.getTemperature();
                    lastHu[0] = heat.getHeatStored();
                });
        for (int tick = 0; tick < 55; tick++) {
            sequence.thenIdle(1).thenExecute(() -> {
                int temperature = heat.getTemperature();
                long hu = heat.getHeatStored();
                long offset = combustor.getOffsetTimer();
                if (temperature != lastTemperature[0]) {
                    int delta = temperature - lastTemperature[0];
                    helper.assertTrue(delta == -5,
                            "Cooling must drop exactly 5 K per cooling step, saw " + delta + " K; " +
                                    HeatTestRig.describe(combustor));
                    if (lastCoolOffset[0] >= 0) {
                        long spacing = offset - lastCoolOffset[0];
                        // The source sets cooldown to 45, decrements it on the following 45 ticks
                        // and cools on the next one, so the real event spacing is 46 world ticks.
                        helper.assertTrue(spacing == 46,
                                "Cooling events must be 46 world ticks apart (45 stored plus the " +
                                        "decrementing tick), got spacing " + spacing + " (offsets " +
                                        lastCoolOffset[0] + " -> " + offset + "); " +
                                        HeatTestRig.describe(combustor));
                    }
                    lastCoolOffset[0] = offset;
                    coolSteps[0]++;
                }
                long deltaHu = hu - lastHu[0];
                if (deltaHu > 0) {
                    // Source law: floor(80 * T / Tmax / 2) HU per generation event, using the
                    // temperature after this tick's cooling step.
                    int expected = (int) (LeadCoalCombustorMachine.BASE_HEAT_OUTPUT *
                            (temperature / (heat.getMaxTemperature() * 1.0)) / 2);
                    helper.assertTrue(deltaHu == expected,
                            "Each residual-heat generation tick must add floor(80 * T / Tmax / 2) HU; " +
                                    "expected " + expected + " HU at " + temperature + " K, got " + deltaHu +
                                    " HU; offset=" + offset + "; " + HeatTestRig.describe(combustor));
                    helper.assertTrue(temperature >= LeadCoalCombustorMachine.MIN_OUTPUT_TEMPERATURE,
                            "Residual heat must only be generated at or above 373 K, got " + temperature +
                                    " K; offset=" + offset + "; " + HeatTestRig.describe(combustor));
                    if (firstHeatOffset[0] < 0) firstHeatOffset[0] = offset;
                    if (lastHeatOffset[0] >= 0) {
                        long spacing = offset - lastHeatOffset[0];
                        helper.assertTrue(spacing == 10,
                                "Residual heat must be generated on consecutive 10-tick boundaries, " +
                                        "got spacing " + spacing + " (offsets " + lastHeatOffset[0] +
                                        " -> " + offset + "); " + HeatTestRig.describe(combustor));
                    }
                    helper.assertTrue(Math.floorMod(offset, 10) == Math.floorMod(firstHeatOffset[0], 10),
                            "Every residual-heat generation must keep the same 10-tick phase; offset=" +
                                    offset + ", first=" + firstHeatOffset[0] + "; " +
                                    HeatTestRig.describe(combustor));
                    lastHeatOffset[0] = offset;
                    generatedHu[0] += deltaHu;
                    heatSteps[0]++;
                } else {
                    helper.assertTrue(deltaHu == 0,
                            "Residual heat must not drain without a receiver, HU dropped by " +
                                    (-deltaHu) + "; offset=" + offset + "; " +
                                    HeatTestRig.describe(combustor));
                }
                lastTemperature[0] = temperature;
                lastHu[0] = hu;
            });
        }
        sequence.thenExecute(() -> {
            helper.assertTrue(heatSteps[0] >= 1,
                    "Residual heat above 373 K must keep producing HU; " + HeatTestRig.describe(combustor));
            helper.assertTrue(coolSteps[0] >= 2,
                    "55 ticks without fuel must cool at least twice at 46-tick intervals; " +
                            HeatTestRig.describe(combustor));
            helper.assertTrue(combustor.getFuelMaxBurnTime() == 0 && !combustor.isBurning(),
                    "This residual-heat case must not have fuel; " + HeatTestRig.describe(combustor));
            helper.assertTrue(lastHu[0] == generatedHu[0],
                    "Every generated HU must stay stored at the last observed tick: generated " +
                            generatedHu[0] + " HU but " + lastHu[0] + " HU was stored; " +
                            HeatTestRig.describe(combustor));
            helper.assertTrue(lastHu[0] > 0,
                    "Residual heat must remain stored; " + HeatTestRig.describe(combustor));
        }).thenSucceed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 100)
    public static void sourceExportsOnlyUpAndNeverReceives(GameTestHelper helper) {
        var combustor = HeatTestRig.placeCombustor(helper, HeatTestRig.STANDALONE_C);
        var heat = combustor.getHeatContainer();
        helper.startSequence().thenIdle(1).thenExecute(() -> {
            heat.changeHeat(600 - heat.getHeatStored());
            heat.setTemperature(450);
            var be = helper.getLevel().getBlockEntity(helper.absolutePos(HeatTestRig.STANDALONE_C));
            helper.assertTrue(be != null, "Missing combustor block entity");
            for (Direction side : Direction.values()) {
                var view = be.getCapability(dev.stellarquantum.steam.heat.HeatCapability.HEAT, side).orElse(null);
                helper.assertTrue(view != null,
                        "The coal combustor must expose a heat view on " + side + " (inert unless UP); " +
                                HeatTestRig.describe(combustor));
                if (side == Direction.UP) {
                    helper.assertTrue(view.getMaxOutputHeatFlow() == HeatTestRig.LV_HEAT_FLOW,
                            "The coal combustor must allow 640 HU/t on UP; " +
                                    HeatTestRig.describe(combustor));
                    helper.assertTrue(view.extractHeat(100, true) == 100,
                            "The UP side must export up to its output limit; " + HeatTestRig.describe(combustor));
                } else {
                    helper.assertTrue(view.getMaxOutputHeatFlow() == 0,
                            "The coal combustor must not allow output on " + side + "; " +
                                    HeatTestRig.describe(combustor));
                    helper.assertTrue(view.extractHeat(100, false) == 0,
                            "The coal combustor must not export heat on " + side + "; " +
                                    HeatTestRig.describe(combustor));
                }
                helper.assertTrue(view.receiveHeat(100, 500, false) == 0,
                        "The coal combustor must never receive heat on " + side + "; " +
                                HeatTestRig.describe(combustor));
            }
            var unsided = be.getCapability(dev.stellarquantum.steam.heat.HeatCapability.HEAT, null).orElse(null);
            helper.assertTrue(unsided != null && unsided.getMaxOutputHeatFlow() == 0 &&
                            unsided.extractHeat(100, false) == 0,
                    "The coal combustor must reject a directionless output; " +
                            HeatTestRig.describe(combustor));
            helper.assertFalse(combustor.canInputHeat(Direction.UP),
                    "The coal combustor must never receive heat; " + HeatTestRig.describe(combustor));
            helper.assertFalse(combustor.canOutputHeat(null),
                    "The coal combustor must reject a directionless output; " +
                            HeatTestRig.describe(combustor));
        }).thenSucceed();
    }
}
