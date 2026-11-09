package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Behaviour of the two new heat bioprocessing controllers.
 *
 * <p>Everything is checked on the shipped production blueprints: form/break/restore of the real
 * casing, frame and firebox blocks, the electrical parallel and temperature coupling anchors of the
 * shared converter (including the legacy EU reset quirk), missing-heat/low-temperature/blocked-port
 * refusal without consumption and its resumption, and the immutability of the manager's recipes.
 * The natural coverage uses the real high pressure solid source beside the consumer with its MV
 * output on the east wall, preheated to 873 K before the fresh consumer is installed.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ThermalBioprocessingTest {

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 600)
    public static void theProductionBlueprintsFormBreakAndRestore(GameTestHelper helper) {
        // The shipped blueprints carry their real LV heat input hatch: no fixture upgrade.
        var brewer = WoodTestRig.placeBrewing(helper, new BlockPos(5, 5, 2), GTValues.LV);
        var fermenter = WoodTestRig.placeFermenter(helper, new BlockPos(12, 5, 2), GTValues.LV);
        final BlockState[] frameState = new BlockState[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        brewer.machine().isFormed() && fermenter.machine().isFormed(),
                        "Both production blueprints must form; " + brewer.describe() + " / " +
                                fermenter.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(CoalTestRig.partCount(brewer.machine(), HeatHatchMachine.class) == 1,
                            "The brewing vat must have exactly one heat part");
                    helper.assertTrue(CoalTestRig.partCount(brewer.machine(), ItemBusPartMachine.class) == 2,
                            "The brewing vat must have its item input and output buses");
                    helper.assertTrue(CoalTestRig.partCount(brewer.machine(),
                                    FluidHatchPartMachine.class) == 2,
                            "The brewing vat must have its fluid input and output hatches");
                    helper.assertFalse(brewer.heatHatchMachine().isExport,
                            "The brewing heat part must be an input hatch");
                    helper.assertTrue(CoalTestRig.partCount(fermenter.machine(),
                                    HeatHatchMachine.class) == 1,
                            "The fermenter must have exactly one heat part");
                    helper.assertTrue(CoalTestRig.partCount(fermenter.machine(),
                                    ItemBusPartMachine.class) == 2,
                            "The fermenter must have its item input and output buses");
                    helper.assertFalse(fermenter.heatHatchMachine().isExport,
                            "The fermenter heat part must be an input hatch");
                    // Remember the real steel frame of the brewing vat before anything is broken.
                    frameState[0] = helper.getLevel().getBlockState(
                            helper.absolutePos(new BlockPos(5, 5, 2).offset(1, 0, 1)));
                    // Break one real ULV casing of the brewing vat and one real steel firebox of
                    // the fermenter; the structure must invalidate and restore.
                    helper.setBlock(new BlockPos(5, 5, 2).offset(2, 2, 4),
                            Blocks.AIR.defaultBlockState());
                    helper.setBlock(new BlockPos(12, 5, 2).offset(1, 1, 0),
                            Blocks.AIR.defaultBlockState());
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        !brewer.machine().isFormed() && !fermenter.machine().isFormed(),
                        "A missing casing/firebox must invalidate both structures; " +
                                brewer.describe() + " / " + fermenter.describe()))
                .thenExecute(() -> {
                    helper.setBlock(new BlockPos(5, 5, 2).offset(2, 2, 4),
                            GTBlocks.MACHINE_CASING_ULV.get().defaultBlockState());
                    helper.setBlock(new BlockPos(12, 5, 2).offset(1, 1, 0),
                            GTBlocks.FIREBOX_STEEL.get().defaultBlockState());
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        brewer.machine().isFormed() && fermenter.machine().isFormed(),
                        "Both restored structures must form again; " + brewer.describe() + " / " +
                                fermenter.describe()))
                .thenExecute(() -> helper.setBlock(new BlockPos(5, 5, 2).offset(1, 0, 1),
                        Blocks.AIR.defaultBlockState()))
                .thenWaitUntil(() -> helper.assertTrue(!brewer.machine().isFormed(),
                        "A missing real steel frame must invalidate the brewing vat; " +
                                brewer.describe()))
                .thenExecute(() -> helper.setBlock(new BlockPos(5, 5, 2).offset(1, 0, 1),
                        frameState[0]))
                .thenWaitUntil(() -> helper.assertTrue(brewer.machine().isFormed(),
                        "The brewing vat must form again once its steel frame is restored; " +
                                brewer.describe()))
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 1200)
    public static void theBrewingParallelAndTemperatureAnchorsAreExact(GameTestHelper helper) {
        var p1 = WoodTestRig.placeBrewing(helper, new BlockPos(5, 5, 2));
        var p4 = WoodTestRig.placeBrewing(helper, new BlockPos(11, 5, 2));
        var p16 = WoodTestRig.placeBrewing(helper, new BlockPos(17, 5, 2));
        var p1At673 = WoodTestRig.placeBrewing(helper, new BlockPos(23, 5, 2));
        var offered16At673 = WoodTestRig.placeBrewing(helper, new BlockPos(5, 5, 10));
        final GTRecipe[] a1 = new GTRecipe[1];
        final GTRecipe[] a4 = new GTRecipe[1];
        final GTRecipe[] a16 = new GTRecipe[1];
        final GTRecipe[] a1At673 = new GTRecipe[1];
        final GTRecipe[] aOffered16At673 = new GTRecipe[1];

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        p1.machine().isFormed() && p4.machine().isFormed() &&
                                p16.machine().isFormed() && p1At673.machine().isFormed() &&
                                offered16At673.machine().isFormed(),
                        "Waiting for the five real brewing vats"))
                .thenExecute(() -> {
                    loadPotatoes(helper, p1, 1, 20);
                    p1.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 873);
                    loadPotatoes(helper, p4, 4, 80);
                    p4.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 873);
                    loadPotatoes(helper, p16, 16, 320);
                    p16.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 873);
                    loadPotatoes(helper, p1At673, 1, 20);
                    p1At673.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 673);
                })
                .thenWaitUntil(() -> {
                    // Capture every first working snapshot before any assertion can abort a tick.
                    capture(a1, p1);
                    capture(a4, p4);
                    capture(a16, p16);
                    capture(a1At673, p1At673);
                    helper.assertTrue(p1.outputFluidAmount(biomass(1)) == 20 &&
                                    p4.outputFluidAmount(biomass(1)) == 80 &&
                                    p16.outputFluidAmount(biomass(1)) == 320 &&
                                    p1At673.outputFluidAmount(biomass(1)) == 20,
                            "Every bounded brewing batch must complete; " + p1.describe() + " / " +
                                    p4.describe() + " / " + p16.describe() + " / " +
                                    p1At673.describe());
                })
                .thenExecute(() -> {
                    assertAnchor(helper, a1[0], 1, 64, 7, 473, "brew P1 at 873 K");
                    assertAnchor(helper, a4[0], 4, 64, 7, 473, "brew P4 at 873 K");
                    assertAnchor(helper, a16[0], 16, 160, 48, 873, "brew P16 at 873 K");
                    assertAnchor(helper, a1At673[0], 1, 144, 7, 473, "brew P1 at 673 K");
                    // The parallel/temperature coupling is not an equal-tail-duration steam rule:
                    // P1 and P16 at the same 873 K fixture have different durations and HU/t.
                    helper.assertFalse(a1[0].duration == a16[0].duration,
                            "Brewing parallel batches must keep the converter's own duration " +
                                    "coupling, not the steam equal-tail rule");
                })
                // Offer sixteen parallels at 673 K on one real brewer: the voltage budget caps the
                // applied batch at ten, independently of the loaded inputs.
                .thenExecute(() -> {
                    loadPotatoes(helper, offered16At673, 16, 320);
                    offered16At673.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 673);
                })
                .thenWaitUntil(() -> {
                    capture(aOffered16At673, offered16At673);
                    helper.assertTrue(aOffered16At673[0] != null,
                            "The offered-16 batch must start; " + offered16At673.describe());
                    helper.assertTrue(offered16At673.inputItemCount(Items.POTATO) == 6 &&
                                    offered16At673.inputFluidAmount(water(1)) == 120,
                            "The actual batch must consume ten of the sixteen offered potatoes " +
                                    "and 200 of the 320 mB water, leaving 6/120; " +
                                    offered16At673.describe());
                    helper.assertTrue(offered16At673.outputFluidAmount(biomass(1)) == 0,
                            "The capped first batch must not have completed at its start; " +
                                    offered16At673.describe());
                })
                .thenExecute(() -> {
                    assertAnchor(helper, aOffered16At673[0], 10, 160, 30, 673,
                            "brew offered P16 at 673 K, capped at P10");
                    helper.assertTrue(offered16At673.logic().getLastRecipe() != null &&
                                    offered16At673.logic().getLastRecipe().parallels == 10,
                            "The 673 K voltage budget must cap the offered sixteen parallels at " +
                                    "ten, found " + offered16At673.logic().getLastRecipe());
                })
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 1200)
    public static void theFermenterParallelAndTemperatureAnchorsAreExact(GameTestHelper helper) {
        var p1 = WoodTestRig.placeFermenter(helper, new BlockPos(5, 5, 2));
        var p16 = WoodTestRig.placeFermenter(helper, new BlockPos(11, 5, 2));
        var p1At673 = WoodTestRig.placeFermenter(helper, new BlockPos(17, 5, 2));
        var p16At673 = WoodTestRig.placeFermenter(helper, new BlockPos(23, 5, 2));
        final GTRecipe[] a1 = new GTRecipe[1];
        final GTRecipe[] a16 = new GTRecipe[1];
        final GTRecipe[] a1At673 = new GTRecipe[1];
        final GTRecipe[] a16At673 = new GTRecipe[1];

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        p1.machine().isFormed() && p16.machine().isFormed() &&
                                p1At673.machine().isFormed() && p16At673.machine().isFormed(),
                        "Waiting for the four real fermenters"))
                .thenExecute(() -> {
                    p1.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 873);
                    p1.fillFluid(biomass(100));
                    p16.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 873);
                    p16.fillFluid(biomass(1600));
                    p1At673.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 673);
                    p1At673.fillFluid(biomass(100));
                    p16At673.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 673);
                    p16At673.fillFluid(biomass(1600));
                })
                .thenWaitUntil(() -> {
                    captureFermenter(a1, p1);
                    captureFermenter(a16, p16);
                    captureFermenter(a1At673, p1At673);
                    captureFermenter(a16At673, p16At673);
                    helper.assertTrue(p1.outputFluidAmount(fermented(1)) == 100 &&
                                    p16.outputFluidAmount(fermented(1)) == 1600 &&
                                    p1At673.outputFluidAmount(fermented(1)) == 100 &&
                                    p16At673.outputFluidAmount(fermented(1)) == 1600,
                            "Every fermenter batch must complete; " + p1.describe() + " / " +
                                    p16.describe() + " / " + p1At673.describe() + " / " +
                                    p16At673.describe());
                })
                .thenExecute(() -> {
                    assertAnchor(helper, a1[0], 1, 60, 7, 473, "ferment P1 at 873 K");
                    assertAnchor(helper, a16[0], 16, 60, 7, 473, "ferment P16 at 873 K");
                    assertAnchor(helper, a1At673[0], 1, 135, 7, 473, "ferment P1 at 673 K");
                    assertAnchor(helper, a16At673[0], 16, 150, 32, 673, "ferment P16 at 673 K");
                })
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 1000)
    public static void missingHeatLowTemperatureAndBlockedPortsNeitherConsumeNorAdvance(
            GameTestHelper helper) {
        var rig = WoodTestRig.placeBrewing(helper, new BlockPos(5, 5, 2));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "The brewing vat must form; " + rig.describe()))
                // 1. No stored HU at all: the recipe must not consume its inputs.
                .thenExecute(() -> {
                    rig.fixtureHeat(0, 873);
                    loadPotatoes(helper, rig, 1, 20);
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    helper.assertTrue(rig.inputItemCount(Items.POTATO) == 1 &&
                                    rig.inputFluidAmount(water(1)) == 20 &&
                                    rig.outputFluidAmount(biomass(1)) == 0,
                            "A missing-HU startup must not consume inputs or produce output; " +
                                    rig.describe());
                    rig.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 873);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.outputFluidAmount(biomass(1)) == 20,
                        "The same inputs must run once the HU bank is filled; " + rig.describe()))
                .thenExecute(() -> rig.drainOutput())
                // 2. Temperature below the required 473 K: refuse, then resume.
                .thenExecute(() -> {
                    loadPotatoes(helper, rig, 1, 20);
                    rig.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 400);
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    helper.assertTrue(rig.inputItemCount(Items.POTATO) == 1 &&
                                    rig.inputFluidAmount(water(1)) == 20 &&
                                    rig.outputFluidAmount(biomass(1)) == 0,
                            "A low-temperature start must not consume inputs; " + rig.describe());
                    rig.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 673);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.outputFluidAmount(biomass(1)) == 20,
                        "The same inputs must run once the temperature is sufficient; " +
                                rig.describe()))
                .thenExecute(() -> rig.drainOutput())
                // 3. Missing fluid input: refuse until the water is supplied.
                .thenExecute(() -> {
                    rig.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 673);
                    rig.loadItem(new ItemStack(Items.POTATO, 1));
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    helper.assertTrue(rig.inputItemCount(Items.POTATO) == 1 &&
                                    rig.outputFluidAmount(biomass(1)) == 0,
                            "A missing fluid input must block the batch; " + rig.describe());
                    rig.fillFluid(water(20));
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.outputFluidAmount(biomass(1)) == 20,
                        "The batch must run when the missing fluid arrives; " + rig.describe()))
                .thenExecute(() -> rig.drainOutput())
                // 4. Blocked fluid output: the generic logic simulates the output and refuses.
                .thenExecute(() -> {
                    rig.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 673);
                    WoodTestRig.fillToCapacity(helper, rig.fluidOut(), water(1));
                    loadPotatoes(helper, rig, 1, 20);
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(rig.inputItemCount(Items.POTATO) == 1 &&
                                    rig.inputFluidAmount(water(1)) == 20,
                            "A blocked output must not consume the inputs; " + rig.describe());
                    rig.drainOutput();
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.outputFluidAmount(biomass(1)) == 20,
                        "The blocked batch must resume after the output is drained; " +
                                rig.describe()))
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 800)
    public static void theSharedRecipeManagerStaysImmutable(GameTestHelper helper) {
        var brewer = WoodTestRig.placeBrewing(helper, new BlockPos(5, 5, 2));
        var fermenter = WoodTestRig.placeFermenter(helper, new BlockPos(12, 5, 2));
        GTRecipe brewing = WoodTestRig.brewingPotato(helper);
        GTRecipe fermenting = WoodTestRig.fermentingBiomass(helper);
        int brewingDuration = brewing.duration;
        int fermentingDuration = fermenting.duration;
        long brewingEu = brewing.getInputEUt().getTotalEU();
        long fermentingEu = fermenting.getInputEUt().getTotalEU();
        int brewingFluidOutputs = brewing.getOutputContents(
                com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability.CAP).size();
        int fermentingFluidOutputs = fermenting.getOutputContents(
                com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability.CAP).size();

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        brewer.machine().isFormed() && fermenter.machine().isFormed(),
                        "Both bioprocessing machines must form"))
                .thenExecute(() -> {
                    brewer.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 873);
                    loadPotatoes(helper, brewer, 1, 20);
                    fermenter.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 873);
                    fermenter.fillFluid(biomass(100));
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        brewer.outputFluidAmount(biomass(1)) == 20 &&
                                fermenter.outputFluidAmount(fermented(1)) == 100,
                        "Both real batches must complete"))
                .thenExecute(() -> {
                    helper.assertTrue(brewing.duration == brewingDuration &&
                                    fermenting.duration == fermentingDuration,
                            "The manager's recipes must keep their durations");
                    helper.assertTrue(brewing.getInputEUt().getTotalEU() == brewingEu &&
                                    fermenting.getInputEUt().getTotalEU() == fermentingEu,
                            "The manager's recipes must keep their EU/t");
                    helper.assertTrue(brewing.getOutputContents(
                                    com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability.CAP)
                                    .size() == brewingFluidOutputs &&
                                    fermenting.getOutputContents(
                                            com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability
                                                    .CAP).size() == fermentingFluidOutputs,
                            "The manager's recipes must keep their output contents");
                })
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 5000)
    public static void theNaturalSideProducerPreheatsThenFeedsThreeRealBrewingBatches(
            GameTestHelper helper) {
        BlockPos consumerOrigin = new BlockPos(5, 5, 2);
        var producer = WoodTestRig.buildSideProducer(helper,
                WoodTestRig.brewingProducerOrigin(consumerOrigin));
        final WoodTestRig.BrewingRig[] brewerRef = new WoodTestRig.BrewingRig[1];
        final GTRecipe[] naturalBrew = new GTRecipe[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(producer.machine().isFormed(),
                        "The side high pressure producer must form first; " + producer.describe()))
                .thenExecute(() -> producer.loadCoal(16))
                .thenWaitUntil(() -> helper.assertTrue(
                        producer.machine().getTemperature() >= 873 &&
                                producer.heatHatchMachine().getHeatContainer().getHeatStored() > 0,
                        "The producer must preheat to 873 K before the fresh consumer exists; " +
                                producer.describe()))
                .thenExecute(() -> {
                    // Only now install the fresh brewing vat beside the preheated source; the MV
                    // heat input is the real natural-fixture hatch.
                    brewerRef[0] = WoodTestRig.placeBrewing(helper, consumerOrigin, GTValues.MV);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        brewerRef[0].machine().isFormed() &&
                                brewerRef[0].machine().getTemperature() == 873 &&
                                brewerRef[0].machine().getHeatStored() > 0,
                        "The fresh vat must actually reach 873 K from the preheated HU; " +
                                brewerRef[0].describe()))
                // Three real sapling batches at P1; the first working snapshot is pinned exactly.
                .thenExecute(() -> loadSaplingBatch(helper, brewerRef[0]))
                .thenWaitUntil(() -> {
                    capture(naturalBrew, brewerRef[0]);
                    helper.assertTrue(naturalBrew[0] != null &&
                                    brewerRef[0].logic().getProgress() > 0,
                            "The first natural sapling batch must be captured while working; " +
                                    brewerRef[0].describe());
                })
                .thenExecute(() -> assertAnchor(helper, naturalBrew[0], 1, 324, 7, 473,
                        "natural sapling brew P1 at 873 K"))
                .thenWaitUntil(() -> helper.assertTrue(
                        brewerRef[0].outputFluidAmount(biomass(1)) == 100,
                        "The first natural batch must yield 100 mB biomass; " +
                                brewerRef[0].describe()))
                .thenExecute(() -> loadSaplingBatch(helper, brewerRef[0]))
                .thenWaitUntil(() -> helper.assertTrue(
                        brewerRef[0].outputFluidAmount(biomass(1)) == 200,
                        "The second natural batch must yield 100 mB biomass; " +
                                brewerRef[0].describe()))
                .thenExecute(() -> loadSaplingBatch(helper, brewerRef[0]))
                .thenWaitUntil(() -> helper.assertTrue(
                        brewerRef[0].outputFluidAmount(biomass(1)) == 300,
                        "The third natural batch must yield 100 mB biomass; " +
                                brewerRef[0].describe()))
                .thenExecute(() -> {
                    helper.assertTrue(brewerRef[0].machine().getTemperature() >= 473,
                            "The real source must keep the vat at or above the 473 K " +
                                    "requirement; " + brewerRef[0].describe());
                    helper.assertTrue(producer.machine().isBurning() ||
                                    HeatTestRig.count(producer.itemInput().getInventory(),
                                            Items.COAL) > 0,
                            "The source must still burn or keep coal; " + producer.describe());
                })
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 4000)
    public static void theNaturalSideProducerPreheatsThenFeedsThreeRealFermenterBatches(
            GameTestHelper helper) {
        BlockPos consumerOrigin = new BlockPos(5, 5, 2);
        var producer = WoodTestRig.buildSideProducer(helper,
                WoodTestRig.fermenterProducerOrigin(consumerOrigin));
        final WoodTestRig.FermenterRig[] fermenterRef = new WoodTestRig.FermenterRig[1];
        final GTRecipe[] naturalFerment = new GTRecipe[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(producer.machine().isFormed(),
                        "The side high pressure producer must form first; " + producer.describe()))
                .thenExecute(() -> producer.loadCoal(16))
                .thenWaitUntil(() -> helper.assertTrue(
                        producer.machine().getTemperature() >= 873 &&
                                producer.heatHatchMachine().getHeatContainer().getHeatStored() > 0,
                        "The producer must preheat to 873 K before the fresh consumer exists; " +
                                producer.describe()))
                .thenExecute(() -> fermenterRef[0] = WoodTestRig.placeFermenter(helper, consumerOrigin,
                        GTValues.MV))
                .thenWaitUntil(() -> helper.assertTrue(
                        fermenterRef[0].machine().isFormed() &&
                                fermenterRef[0].machine().getTemperature() == 873 &&
                                fermenterRef[0].machine().getHeatStored() > 0,
                        "The fresh fermenter must actually reach 873 K from the preheated HU; " +
                                fermenterRef[0].describe()))
                .thenExecute(() -> fermenterRef[0].fillFluid(biomass(100)))
                .thenWaitUntil(() -> {
                    captureFermenter(naturalFerment, fermenterRef[0]);
                    helper.assertTrue(naturalFerment[0] != null &&
                                    fermenterRef[0].logic().getProgress() > 0,
                            "The first natural fermenter batch must be captured while working; " +
                                    fermenterRef[0].describe());
                })
                .thenExecute(() -> assertAnchor(helper, naturalFerment[0], 1, 60, 7, 473,
                        "natural ferment P1 at 873 K"))
                .thenWaitUntil(() -> helper.assertTrue(
                        fermenterRef[0].outputFluidAmount(fermented(1)) == 100,
                        "The first natural fermenter batch must yield 100 mB; " +
                                fermenterRef[0].describe()))
                .thenExecute(() -> fermenterRef[0].fillFluid(biomass(100)))
                .thenWaitUntil(() -> helper.assertTrue(
                        fermenterRef[0].outputFluidAmount(fermented(1)) == 200,
                        "The second natural fermenter batch must yield 100 mB; " +
                                fermenterRef[0].describe()))
                .thenExecute(() -> fermenterRef[0].fillFluid(biomass(100)))
                .thenWaitUntil(() -> helper.assertTrue(
                        fermenterRef[0].outputFluidAmount(fermented(1)) == 300,
                        "The third natural fermenter batch must yield 100 mB; " +
                                fermenterRef[0].describe()))
                .thenExecute(() -> helper.assertTrue(fermenterRef[0].machine().getTemperature() >= 473,
                        "The real source must keep the fermenter at or above 473 K; " +
                                fermenterRef[0].describe()))
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // Shared assertions and inputs
    // ---------------------------------------------------------------------------------------------

    private static void capture(GTRecipe[] slot, WoodTestRig.BrewingRig rig) {
        if (slot[0] == null && rig.logic().getLastRecipe() != null) {
            slot[0] = rig.logic().getLastRecipe();
        }
    }

    private static void captureFermenter(GTRecipe[] slot, WoodTestRig.FermenterRig rig) {
        if (slot[0] == null && rig.logic().getLastRecipe() != null) {
            slot[0] = rig.logic().getLastRecipe();
        }
    }

    private static void assertAnchor(GameTestHelper helper, GTRecipe applied, int parallels,
                                     int duration, long heatPerTick, int kelvin, String label) {
        helper.assertTrue(applied != null,
                label + " must be captured while the machine works; GTM clears the last recipe " +
                        "during idle");
        helper.assertTrue(applied.parallels == parallels,
                label + " must apply " + parallels + " parallels, found " + applied.parallels);
        helper.assertTrue(applied.duration == duration,
                label + " must run " + duration + " ticks, found " + applied.duration);
        helper.assertTrue(CoalTestRig.heatInputOf(applied) == heatPerTick,
                label + " must consume " + heatPerTick + " HU/t, found " +
                        CoalTestRig.heatInputOf(applied));
        var condition = CoalTestRig.temperatureCondition(applied);
        helper.assertTrue(condition != null && condition.getMinKelvin() == kelvin,
                label + " must require " + kelvin + " K, found " + condition);
        helper.assertTrue(applied.getInputEUt().isEmpty(),
                label + " must be an HU-only working recipe, found EU " +
                        applied.getInputEUt().getTotalEU());
    }

    private static void loadPotatoes(GameTestHelper helper, WoodTestRig.BrewingRig rig,
                                     int potatoes, int water) {
        rig.loadItem(new ItemStack(Items.POTATO, potatoes));
        rig.fillFluid(new FluidStack(water(1), water));
    }

    private static void loadSaplingBatch(GameTestHelper helper, WoodTestRig.BrewingRig rig) {
        rig.loadItem(new ItemStack(Items.OAK_SAPLING, 1));
        rig.fillFluid(new FluidStack(water(1), 100));
    }

    private static FluidStack biomass(int amount) {
        return new FluidStack(GTMaterials.Biomass.getFluid(1).getFluid(), amount);
    }

    private static FluidStack fermented(int amount) {
        return new FluidStack(GTMaterials.FermentedBiomass.getFluid(1).getFluid(), amount);
    }

    private static FluidStack water(int amount) {
        return new FluidStack(GTMaterials.Water.getFluid(1).getFluid(), amount);
    }
}
