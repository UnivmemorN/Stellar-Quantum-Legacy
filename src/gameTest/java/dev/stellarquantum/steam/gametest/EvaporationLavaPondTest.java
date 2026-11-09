package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTMachines;
import dev.stellarquantum.steam.ThermalMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Formation and processing coverage of the five evaporation pond tiers.
 *
 * <p>All positive fixtures are shipped production blueprints inside the shared void. The five
 * pure-blueprint formation cases keep both shipped LV hatches; fixture cases replace only the
 * documented adapters (EV heat input, HV fluid input) so the exact 96000 HU / 32000 mB cases fit.
 * The natural tier-5 case keeps its LV heat hatch, upgrades only the fluid input and is preheated
 * by a real high pressure solid producer whose LV output naturally clips the declared 873 K
 * profile to 673 K before the pond is placed.</p>
 *
 * <p>GTM 7.5.3 clears {@code lastRecipe} in {@code findAndHandleRecipe} once a machine is idle, so
 * every runtime recipe observation is copied into a value snapshot while the observed batch is
 * actually working; no recipe is read back from an idle pond.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EvaporationLavaPondTest {

    private EvaporationLavaPondTest() {}

    @GameTest(template = EvaporationLavaTestRig.WORKSHOP, timeoutTicks = 400)
    public static void allFiveShippedPondTiersForm(GameTestHelper helper) {
        var tier1 = EvaporationLavaTestRig.placePond(helper, new BlockPos(2, 6, 2), 1, false);
        var tier2 = EvaporationLavaTestRig.placePond(helper, new BlockPos(10, 6, 2), 2, false);
        var tier3 = EvaporationLavaTestRig.placePond(helper, new BlockPos(18, 6, 2), 3, false);
        var tier4 = EvaporationLavaTestRig.placePond(helper, new BlockPos(2, 6, 18), 4, false);
        var tier5 = EvaporationLavaTestRig.placePond(helper, new BlockPos(16, 6, 18), 5, false);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(tier1.machine().isFormed() &&
                                tier2.machine().isFormed() && tier3.machine().isFormed() &&
                                tier4.machine().isFormed() && tier5.machine().isFormed(),
                        "Every shipped pond tier must form; " + tier1.describe() + " | " +
                                tier2.describe() + " | " + tier3.describe() + " | " +
                                tier4.describe() + " | " + tier5.describe()))
                .thenExecute(() -> {
                    for (var rig : List.of(tier1, tier2, tier3, tier4, tier5)) {
                        helper.assertTrue(rig.placed().size().getX() == rig.size() &&
                                        rig.placed().size().getZ() == rig.size() &&
                                        rig.size() == 2 * rig.tier() + 3,
                                "Tier " + rig.tier() + " blueprint must be " + (2 * rig.tier() + 3) +
                                        " wide in x/z, found " + rig.placed().size());
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = EvaporationLavaTestRig.WORKSHOP, timeoutTicks = 500)
    public static void sixteenParallelsAt673ConsumeTheExactChargeAndYieldThirtyTwoSalt(GameTestHelper helper) {
        var pond = EvaporationLavaTestRig.placePond(helper, new BlockPos(2, 6, 2), 5, true);
        final AppliedBatch[] applied = new AppliedBatch[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(pond.machine().isFormed(),
                        "The tier-5 pond fixture must form; " + pond.describe()))
                .thenExecute(() -> {
                    pond.setFixtureHeat(96000L, 673);
                    pond.fillSaltWater(32000);
                })
                .thenWaitUntil(() -> {
                    captureWhileWorking(pond, 16, applied);
                    helper.assertTrue(applied[0] != null,
                            "Waiting for the running sixteen-parallel 673 K pond batch; " +
                                    pond.describe());
                })
                .thenWaitUntil(() -> helper.assertTrue(pond.salt() == 32 && pond.saltWater() == 0 &&
                                !pond.logic().isWorking(),
                        "The P16 673 K batch must consume 32000 mB, yield exactly 32 salt and " +
                                "finish; " + pond.describe()))
                .thenExecute(() -> {
                    AppliedBatch batch = applied[0];
                    helper.assertTrue(batch != null, "The pond batch must expose its working recipe");
                    helper.assertTrue(batch.parallels() == 16,
                            "The tier-5 32000 mB charge must run exactly 16 parallels, found " +
                                    batch.parallels());
                    helper.assertTrue(batch.duration() == 200,
                            "P16 at 673 K must still run 200 ticks, found " + batch.duration());
                    helper.assertTrue(batch.runtimeDuration() == 200,
                            "P16 at 673 K must actually work 200 ticks, runtime duration " +
                                    batch.runtimeDuration());
                    helper.assertTrue(batch.heatPerTick() == 480L,
                            "P16 must consume 480 HU/t, found " + batch.heatPerTick());
                    helper.assertTrue(batch.requiredKelvin() == 573,
                            "The pond batch must keep the 573 K requirement");
                    var entries = batch.saltEntries();
                    helper.assertTrue(entries.size() == 4,
                            "The four identical salt entries must survive the batch, found " +
                                    entries.size());
                    for (var content : entries) {
                        helper.assertTrue(content.chance() == 5000 && content.maxChance() == 10000,
                                "At 673 K each salt entry must stay 50%: " + describeSalt(content));
                        // The native chance-only law keeps every entry at one salt unit. The
                        // ContentModifier deliberately does not scale chanced content amounts;
                        // the runtime repeats the roll once per actual parallel, so 16 parallels
                        // of four 50% single-unit entries yield the observed 32 salt.
                        helper.assertTrue(content.count() == 1,
                                "Each salt entry must stay one unit at P16 (chance-only law)");
                    }
                    helper.assertTrue(pond.bank().getHeatStored() == 0L,
                            "The P16 batch must consume the whole 96000 HU fixture, stored " +
                                    pond.bank().getHeatStored());
                })
                .thenSucceed();
    }

    @GameTest(template = EvaporationLavaTestRig.WORKSHOP, timeoutTicks = 500)
    public static void higherTemperatureRaisesChanceAndShortensThePondBatch(GameTestHelper helper) {
        var pond = EvaporationLavaTestRig.placePond(helper, new BlockPos(2, 6, 2), 5, true);
        final AppliedBatch[] applied = new AppliedBatch[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(pond.machine().isFormed(),
                        "The tier-5 873 K pond must form; " + pond.describe()))
                .thenExecute(() -> {
                    pond.setFixtureHeat(131072L, 873);
                    pond.fillSaltWater(32000);
                })
                .thenWaitUntil(() -> {
                    captureWhileWorking(pond, 16, applied);
                    helper.assertTrue(applied[0] != null,
                            "Waiting for the running sixteen-parallel 873 K pond batch; " +
                                    pond.describe());
                })
                .thenWaitUntil(() -> helper.assertTrue(!pond.logic().isWorking() &&
                                pond.saltWater() == 0 &&
                                pond.bank().getHeatStored() == 131072L - 480L * 180L,
                        "The P16 873 K batch must consume its charge, finish and spend exactly " +
                                "86400 HU; " + pond.describe()))
                .thenExecute(() -> {
                    AppliedBatch batch = applied[0];
                    helper.assertTrue(batch != null, "The 873 K batch must expose its working recipe");
                    helper.assertTrue(batch.parallels() == 16,
                            "P16 at 873 K must keep 16 parallels, found " + batch.parallels());
                    helper.assertTrue(batch.duration() == 180,
                            "P16 at 873 K must accelerate to 180 ticks, found " + batch.duration());
                    helper.assertTrue(batch.runtimeDuration() == 180,
                            "P16 at 873 K must actually work 180 ticks, runtime duration " +
                                    batch.runtimeDuration());
                    helper.assertTrue(batch.heatPerTick() == 480L,
                            "P16 must still consume 480 HU/t at 873 K");
                    helper.assertTrue(batch.requiredKelvin() == 573,
                            "The pond batch must keep the 573 K requirement");
                    helper.assertTrue(batch.saltEntries().size() == 4,
                            "The four identical salt entries must survive the 873 K batch, found " +
                                    batch.saltEntries().size());
                    for (var content : batch.saltEntries()) {
                        helper.assertTrue(content.chance() == 5500 && content.maxChance() == 10000,
                                "At 873 K each salt roll must be 55% (source basis, chance only): " +
                                        describeSalt(content));
                    }
                    helper.assertTrue(pond.bank().getHeatStored() == 44672L,
                            "131072 - 480 * 180 = 44672 HU must remain, stored " +
                                    pond.bank().getHeatStored());
                    // Sixteen parallel rolls of four 55% single-unit entries give eight
                    // guaranteed plus one possible salt per entry: 32..36.
                    int salt = pond.salt();
                    helper.assertTrue(salt >= 32 && salt <= 36,
                            "P16 at 873 K must yield 32 to 36 salt, found " + salt);
                })
                .thenSucceed();
    }

    @GameTest(template = EvaporationLavaTestRig.WORKSHOP, timeoutTicks = 500)
    public static void oneParallelAt873KeepsTheChanceRangeSmall(GameTestHelper helper) {
        var pond = EvaporationLavaTestRig.placePond(helper, new BlockPos(2, 6, 2), 1, true);
        final AppliedBatch[] applied = new AppliedBatch[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(pond.machine().isFormed(),
                        "The tier-1 873 K pond must form; " + pond.describe()))
                .thenExecute(() -> {
                    // 8192 HU covers the real 180 t * 30 HU/t = 5400 HU batch and leaves room to
                    // observe the applied recipe while it is actually running.
                    pond.setFixtureHeat(8192L, 873);
                    pond.fillSaltWater(2000);
                })
                .thenWaitUntil(() -> {
                    captureWhileWorking(pond, 1, applied);
                    helper.assertTrue(applied[0] != null,
                            "Waiting for the running P1 873 K pond batch; " + pond.describe());
                })
                .thenExecute(() -> {
                    AppliedBatch batch = applied[0];
                    helper.assertTrue(batch.parallels() == 1,
                            "Tier 1 must run one actual parallel, found " + batch.parallels());
                    helper.assertTrue(batch.duration() == 180,
                            "P1 at 873 K must run 180 ticks, found " + batch.duration());
                    helper.assertTrue(batch.runtimeDuration() == 180,
                            "P1 at 873 K must actually work 180 ticks, runtime duration " +
                                    batch.runtimeDuration());
                    helper.assertTrue(batch.heatPerTick() == 30L,
                            "P1 must consume 30 HU/t");
                    for (var content : batch.saltEntries()) {
                        helper.assertTrue(content.chance() == 5500,
                                "P1 salt entries must be 55% at 873 K: " + describeSalt(content));
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(pond.bank().getHeatStored() == 2792L &&
                                pond.saltWater() == 0 && !pond.logic().isWorking(),
                        "The P1 batch must finish after exactly 5400 HU; " + pond.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(pond.bank().getHeatStored() == 2792L,
                            "8192 - 5400 = 2792 HU must remain, stored " +
                                    pond.bank().getHeatStored());
                    int salt = pond.salt();
                    helper.assertTrue(salt >= 0 && salt <= 4,
                            "A P1 batch may yield between zero and four salt, found " + salt);
                })
                .thenSucceed();
    }

    @GameTest(template = EvaporationLavaTestRig.WORKSHOP, timeoutTicks = 400)
    public static void aShortageRunsOnlyTheActualParallelsAndKeepsTheRemainder(GameTestHelper helper) {
        var pond = EvaporationLavaTestRig.placePond(helper, new BlockPos(2, 6, 2), 5, true);
        final AppliedBatch[] applied = new AppliedBatch[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(pond.machine().isFormed(),
                        "The tier-5 shortage pond must form; " + pond.describe()))
                .thenExecute(() -> {
                    pond.setFixtureHeat(96000L, 673);
                    pond.fillSaltWater(5999);
                })
                .thenWaitUntil(() -> {
                    captureWhileWorking(pond, 2, applied);
                    helper.assertTrue(applied[0] != null,
                            "Waiting for the running two-parallel shortage batch; " + pond.describe());
                })
                .thenWaitUntil(() -> helper.assertTrue(!pond.logic().isWorking() &&
                                pond.saltWater() == 1999 &&
                                pond.bank().getHeatStored() == 84000L,
                        "5999 mB must run 4000 mB as two parallels, keep 1999 mB and consume " +
                                "exactly 12000 HU; " + pond.describe()))
                .thenExecute(() -> {
                    AppliedBatch batch = applied[0];
                    helper.assertTrue(batch != null, "The shortage batch must expose its working recipe");
                    helper.assertTrue(batch.parallels() == 2,
                            "A 5999 mB charge must run two actual parallels, found " +
                                    batch.parallels());
                    helper.assertTrue(batch.duration() == 200,
                            "The two-parallel shortage batch must keep 200 ticks, found " +
                                    batch.duration());
                    helper.assertTrue(batch.runtimeDuration() == 200,
                            "The two-parallel shortage batch must actually work 200 ticks, runtime " +
                                    "duration " + batch.runtimeDuration());
                    helper.assertTrue(batch.heatPerTick() == 60L,
                            "Two actual parallels must consume 60 HU/t, found " +
                                    batch.heatPerTick());
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertFalse(pond.logic().isWorking(),
                            "No batch may start while only 1999 mB remain; " + pond.describe());
                    helper.assertTrue(pond.saltWater() == 1999,
                            "The remaining 1999 mB must never be swallowed, found " + pond.saltWater());
                    helper.assertTrue(pond.bank().getHeatStored() == 84000L,
                            "The idle remainder must consume no extra HU, stored " +
                                    pond.bank().getHeatStored());
                    int salt = pond.salt();
                    helper.assertTrue(salt >= 0 && salt <= 8,
                            "Two parallels may yield zero to eight salt, found " + salt);
                })
                .thenSucceed();
    }

    @GameTest(template = EvaporationLavaTestRig.WORKSHOP, timeoutTicks = 600)
    public static void fullAndTailBatchesShareTheDurationAndScaleHeatByActualParallels(GameTestHelper helper) {
        var pond = EvaporationLavaTestRig.placePond(helper, new BlockPos(2, 6, 2), 2, true);
        final AppliedBatch[] full = new AppliedBatch[1];
        final AppliedBatch[] tail = new AppliedBatch[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(pond.machine().isFormed(),
                        "The tier-2 full/tail pond must form; " + pond.describe()))
                .thenExecute(() -> {
                    pond.setFixtureHeat(131072L, 873);
                    pond.fillSaltWater(6000);
                })
                .thenWaitUntil(() -> {
                    captureWhileWorking(pond, 2, full);
                    helper.assertTrue(full[0] != null,
                            "Waiting for the running tier-2 two-parallel full batch; " +
                                    pond.describe());
                })
                .thenExecute(() -> {
                    helper.assertTrue(full[0].parallels() == 2,
                            "6000 mB must start with two parallels, found " + full[0].parallels());
                    helper.assertTrue(full[0].duration() == 180,
                            "The full batch must run 180 ticks at 873 K, found " +
                                    full[0].duration());
                    helper.assertTrue(full[0].heatPerTick() == 60L,
                            "The full two-parallel batch must consume 60 HU/t, found " +
                                    full[0].heatPerTick());
                })
                .thenWaitUntil(() -> {
                    captureWhileWorking(pond, 1, tail);
                    helper.assertTrue(tail[0] != null && pond.saltWater() == 0,
                            "Waiting for the running one-parallel tail after the full batch " +
                                    "consumed its charge; " + pond.describe());
                })
                .thenExecute(() -> {
                    helper.assertTrue(full[0].parallels() == 2 && tail[0].parallels() == 1,
                            "The tail batch must be a separate one-parallel application, found " +
                                    full[0].parallels() + "/" + tail[0].parallels());
                    helper.assertTrue(tail[0].duration() == full[0].duration(),
                            "The tail must keep the same 180 tick duration, full=" +
                                    full[0].duration() + " tail=" + tail[0].duration());
                    helper.assertTrue(tail[0].runtimeDuration() == 180,
                            "The tail must actually work 180 ticks, runtime duration " +
                                    tail[0].runtimeDuration());
                    helper.assertTrue(full[0].heatPerTick() == 60L && tail[0].heatPerTick() == 30L,
                            "The full and tail batches must consume 60 and 30 HU/t, found " +
                                    full[0].heatPerTick() + "/" + tail[0].heatPerTick());
                })
                .thenWaitUntil(() -> helper.assertTrue(!pond.logic().isWorking() &&
                                pond.bank().getHeatStored() == 131072L - (60L + 30L) * 180L,
                        "Two and one actual parallels must consume exactly 16200 HU over 180 " +
                                "ticks; " + pond.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(pond.bank().getHeatStored() == 131072L - 16200L,
                            "Two and one actual parallels must consume exactly 16200 HU, stored " +
                                    pond.bank().getHeatStored());
                    helper.assertTrue(full[0].duration() + tail[0].duration() == 360,
                            "The full and tail batches must actually work 360 ticks, found " +
                                    (full[0].duration() + tail[0].duration()));
                    helper.assertTrue(pond.saltWater() == 0,
                            "The full and tail batches must consume the whole charge");
                    int salt = pond.salt();
                    helper.assertTrue(salt >= 0 && salt <= 12,
                            "Three actual parallels may yield zero to twelve salt, found " + salt);
                })
                .thenSucceed();
    }

    @GameTest(template = EvaporationLavaTestRig.WORKSHOP, timeoutTicks = 400)
    public static void coldNoHeatFullOutputAndNoInputNeverSwallow(GameTestHelper helper) {
        var noHeat = EvaporationLavaTestRig.placePond(helper, new BlockPos(2, 6, 2), 1, true);
        var lowTemperature = EvaporationLavaTestRig.placePond(helper, new BlockPos(10, 6, 2), 1, true);
        var fullOutput = EvaporationLavaTestRig.placePond(helper, new BlockPos(18, 6, 2), 1, true);
        var noInput = EvaporationLavaTestRig.placePond(helper, new BlockPos(26, 6, 2), 1, true);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(noHeat.machine().isFormed() &&
                                lowTemperature.machine().isFormed() && fullOutput.machine().isFormed() &&
                                noInput.machine().isFormed(),
                        "All four pond guard fixtures must form; " + noHeat.describe() + " | " +
                                lowTemperature.describe()))
                .thenExecute(() -> {
                    noHeat.fillSaltWater(2000);
                    lowTemperature.setFixtureHeat(2048L, 293);
                    lowTemperature.fillSaltWater(2000);
                    fullOutput.setFixtureHeat(2048L, 673);
                    // Saturate the real item output path: every bus slot is a full salt stack.
                    fullOutput.fillOutput();
                    helper.assertTrue(fullOutput.salt() > 0,
                            "The full-output fixture must have a saturated salt output path; " +
                                    fullOutput.describe());
                    fullOutput.machine().setVoidingMode(
                            com.gregtechceu.gtceu.api.machine.feature.IVoidable.VoidingMode.VOID_ITEMS);
                    helper.assertFalse(fullOutput.machine().canVoidRecipeOutputs(
                                    com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP),
                            "The pond must never void its four salt outputs through VOID_ITEMS");
                    fullOutput.fillSaltWater(2000);
                    noInput.setFixtureHeat(2048L, 673);
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(noHeat.saltWater() == 2000 && noHeat.salt() == 0,
                            "A pond with no heat must not swallow salt water; " + noHeat.describe());
                    helper.assertTrue(lowTemperature.saltWater() == 2000,
                            "A 293 K pond must not run the 573 K recipe; " +
                                    lowTemperature.describe());
                    helper.assertTrue(fullOutput.saltWater() == 2000,
                            "A pond with a full salt output under VOID_ITEMS must not consume " +
                                    "salt water; " + fullOutput.describe());
                    // The guard is capability based, not mode based: restoring the cover's normal
                    // VOID_NONE must keep refusing to void the four chanced salt products.
                    fullOutput.machine().setVoidingMode(
                            com.gregtechceu.gtceu.api.machine.feature.IVoidable.VoidingMode.VOID_NONE);
                    helper.assertFalse(fullOutput.machine().canVoidRecipeOutputs(
                                    com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP),
                            "The pond must still refuse to void its salt output after VOID_NONE");
                    helper.assertTrue(noInput.saltWater() == 0 && noInput.salt() == 0 &&
                                    noInput.bank().getHeatStored() == 2048L,
                            "A pond with no fluid input must not consume heat; " + noInput.describe());
                })
                .thenSucceed();
    }

    @GameTest(template = EvaporationLavaTestRig.WORKSHOP, timeoutTicks = 400)
    public static void anyCellsAcceptAirAndSolidButWrongBedFireboxEnergyAndExtraHeatAreRejected(
            GameTestHelper helper) {
        // Positive control: the shipped blueprint's ANY cells are empty air, and filling the
        // documented ANY ring with solid blocks must still form.
        var anySolid = EvaporationLavaTestRig.placePond(helper, new BlockPos(2, 6, 2), 1, false);
        int size = anySolid.size();
        for (int i = 0; i < size; i++) {
            helper.setBlock(anySolid.placed().pos(i, 1, 0), Blocks.DIRT.defaultBlockState());
            helper.setBlock(anySolid.placed().pos(i, 1, size - 1), Blocks.DIRT.defaultBlockState());
            helper.setBlock(anySolid.placed().pos(0, 1, i), Blocks.DIRT.defaultBlockState());
            helper.setBlock(anySolid.placed().pos(size - 1, 1, i), Blocks.DIRT.defaultBlockState());
        }
        helper.setBlock(anySolid.placed().pos(2, 1, 2), Blocks.STONE.defaultBlockState());

        var wrongBed = EvaporationLavaTestRig.placePond(helper, new BlockPos(10, 6, 2), 1, false);
        var wrongFirebox = EvaporationLavaTestRig.placePond(helper, new BlockPos(18, 6, 2), 1, false);
        var energy = EvaporationLavaTestRig.placePond(helper, new BlockPos(2, 6, 18), 1, false);
        var extraHeat = EvaporationLavaTestRig.placePond(helper, new BlockPos(10, 6, 18), 1, false);

        helper.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(anySolid.machine().isFormed(),
                            "ANY pond cells must accept both air and filled solid blocks; " +
                                    anySolid.describe());

                    BlockPos bed = EvaporationLavaTestRig.findBlock(helper, wrongBed.placed(),
                            EvaporationLavaTestRig.block("evaporation_bed_dirt"));
                    helper.assertTrue(bed != null, "The shipped pond blueprint must contain evaporation bed cells");
                    helper.setBlock(bed, Blocks.DIRT.defaultBlockState());

                    BlockPos firebox = EvaporationLavaTestRig.findBlock(helper, wrongFirebox.placed(),
                            EvaporationLavaTestRig.firebox());
                    helper.assertTrue(firebox != null, "The shipped pond blueprint must contain firebox cells");
                    helper.setBlock(firebox, EvaporationLavaTestRig.casing().defaultBlockState());

                    BlockPos casing = EvaporationLavaTestRig.findBlock(helper, energy.placed(),
                            EvaporationLavaTestRig.casing());
                    helper.assertTrue(casing != null, "The shipped pond blueprint must contain casing cells");
                    helper.setBlock(casing, CoalTestRig.facing(
                            GTMachines.ENERGY_INPUT_HATCH[GTValues.LV].getBlock(), Direction.NORTH));

                    BlockPos secondCasing = EvaporationLavaTestRig.findBlock(helper, extraHeat.placed(),
                            EvaporationLavaTestRig.casing());
                    helper.assertTrue(secondCasing != null, "The shipped pond blueprint must contain casing cells");
                    helper.setBlock(secondCasing, CoalTestRig.facing(
                            ThermalMachines.HEAT_INPUT_HATCH[GTValues.LV].getBlock(), Direction.NORTH));
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertFalse(wrongBed.machine().isFormed(),
                            "A wrong bed block must break the pond structure");
                    helper.assertFalse(wrongFirebox.machine().isFormed(),
                            "A wrong firebox block must break the pond structure");
                    helper.assertFalse(energy.machine().isFormed(),
                            "An energy hatch must never be accepted by the pond");
                    helper.assertFalse(extraHeat.machine().isFormed(),
                            "A second heat input hatch must be rejected");
                })
                .thenSucceed();
    }

    @GameTest(template = EvaporationLavaTestRig.WORKSHOP, timeoutTicks = 6000)
    public static void theRealHighPressureLvLimitedSourcePreheatsBeforeTheFreshPondRunsAtSixteenParallels(
            GameTestHelper helper) {
        var producer = EvaporationLavaTestRig.buildPondProducer(helper, new BlockPos(6, 2, 6));
        final EvaporationLavaTestRig.PondRig[] pondRef = new EvaporationLavaTestRig.PondRig[1];
        final AppliedBatch[] applied = new AppliedBatch[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(producer.machine().isFormed(),
                        "The real high pressure solid producer must form first; " + producer.describe()))
                .thenExecute(() -> producer.load(new net.minecraft.world.item.ItemStack(Items.COAL, 8)))
                .thenWaitUntil(() -> helper.assertTrue(producer.machine().getTemperature() >= 673,
                        "The real high pressure producer's LV output must reach 673 K before the pond " +
                                "exists; " + producer.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(producer.outputHeat(0).getTemperature() == 673 &&
                                    producer.outputHeat(0).getHeatStored() > 0,
                            "The preheated LV output hatch must hold 673 K heat; " + producer.describe());
                    // Natural tier-5 P16 case: the shipped LV heat hatch is kept while the fluid
                    // input is only enlarged to hold the 32000 mB charge. The producer runs the
                    // HIGH_PRESSURE_SOLID profile, but its LV output hatch clips the declared
                    // 873 K ceiling to 673 K. The heat corner is at the same local cell for every
                    // tier.
                    pondRef[0] = EvaporationLavaTestRig.placePond(helper, new BlockPos(6, 6, 6), 5,
                            false, true);
                })
                .thenWaitUntil(() -> helper.assertTrue(pondRef[0].machine().isFormed(),
                        "The fresh pond must form above the preheated producer; " + pondRef[0].describe()))
                .thenWaitUntil(() -> helper.assertTrue(pondRef[0].bank().getTemperature() >= 573 &&
                                pondRef[0].bank().getHeatStored() > 0,
                        "The fresh pond must receive the real 673 K HU; " + pondRef[0].describe()))
                .thenExecute(() -> pondRef[0].fillSaltWater(32000))
                .thenWaitUntil(() -> {
                    captureWhileWorking(pondRef[0], 16, applied);
                    helper.assertTrue(applied[0] != null,
                            "Waiting for the running natural sixteen-parallel pond batch; " +
                                    pondRef[0].describe());
                })
                .thenWaitUntil(() -> helper.assertTrue(pondRef[0].salt() == 32 &&
                                pondRef[0].saltWater() == 0,
                        "The natural P16 pond batch must yield exactly 32 salt; " +
                                pondRef[0].describe()))
                .thenExecute(() -> {
                    AppliedBatch batch = applied[0];
                    helper.assertTrue(batch != null && batch.parallels() == 16,
                            "The natural pond must run sixteen actual parallels");
                    helper.assertTrue(batch.duration() == 200 &&
                                    batch.runtimeDuration() == 200 &&
                                    batch.heatPerTick() == 480L &&
                                    batch.requiredKelvin() == 573,
                            "The natural pond batch must be 200 t at 480 HU/t and 573 K, found " +
                                    batch.duration() + "t " + batch.heatPerTick() + "HU/t");
                    helper.assertTrue(producer.machine().isFormed(),
                            "The real producer must stay formed as the only heat source; " +
                                    producer.describe());
                    helper.assertTrue(producer.outputHeat(0).getTemperature() == 673,
                            "The real LV output must stay at its 673 K maximum; " +
                                    producer.describe());
                    int remainingCoal = HeatTestRig.count(producer.itemInput().getInventory(),
                            Items.COAL);
                    helper.assertTrue(remainingCoal < 8,
                            "The real producer must have consumed at least one of its eight coal, " +
                                    "remaining " + remainingCoal + "; " + producer.describe());
                })
                .thenSucceed();
    }

    /**
     * A value copy of one runtime pond recipe application. GTM reuses the recipe instance and
     * mutates per-application fields such as {@code parallels}/{@code duration}, and it nulls
     * {@code lastRecipe} when a machine goes idle, so every observed scalar (including the four
     * salt entries) is copied while the batch is actually working.
     */
    private record SaltEntry(int chance, int maxChance, int count) {}

    private record AppliedBatch(int parallels, int duration, int runtimeDuration, long heatPerTick,
            int requiredKelvin, List<SaltEntry> saltEntries) {}

    /** Captures the first working application that runs the requested number of actual parallels. */
    private static void captureWhileWorking(EvaporationLavaTestRig.PondRig pond, int parallels,
            AppliedBatch[] target) {
        if (target[0] != null) return;
        var logic = pond.logic();
        if (!logic.isWorking()) return;
        GTRecipe recipe = logic.getLastRecipe();
        if (recipe == null || recipe.parallels != parallels) return;
        List<SaltEntry> saltEntries = new ArrayList<>();
        for (var content : EvaporationLavaTestRig.contents(recipe, EvaporationLavaTestRig.SALT)) {
            var ingredient = com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP
                    .of(content.content);
            saltEntries.add(new SaltEntry(content.chance, content.maxChance,
                    ingredient.getItems()[0].getCount()));
        }
        target[0] = new AppliedBatch(recipe.parallels, recipe.duration, logic.getDuration(),
                EvaporationLavaTestRig.heatInput(recipe),
                EvaporationLavaTestRig.temperature(recipe), List.copyOf(saltEntries));
    }

    private static String describeSalt(SaltEntry entry) {
        return entry.chance() + "/" + entry.maxChance() + " count " + entry.count();
    }
}
