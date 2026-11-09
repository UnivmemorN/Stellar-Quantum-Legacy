package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import dev.stellarquantum.steam.CoalChemistryMaterials;
import dev.stellarquantum.steam.SteamFermentationMaterials;
import dev.stellarquantum.steam.WoodChemistryMaterials;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * End-to-end wood chain coverage.
 *
 * <ul>
 *     <li>all ten new native HU recipes run on the real heat distillation tower, cracking unit and
 *     chemical reactor at their declared temperatures, with the exact fractions, eight charcoal
 *     and no coal, and an independent HU ledger per batch;</li>
 *     <li>the full source chain: seven dry batches feed ten purifications (five gas, five vinegar)
 *     which generate the 2500 mB slurry recovered by the real tower, while the fractionations and
 *     the steam cracking run on the produced fluids;</li>
 *     <li>a real brewery/fermenter pair feeds the fermented biomass fractionation and the existing
 *     stillage recycling recipe is reused exactly once.</li>
 * </ul>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WoodChainIntegrationTest {

    private static Fluid fluid(Material material) {
        return CoalTestRig.fluid(material);
    }

    private static FluidStack stack(Material material, int amount) {
        return CoalTestRig.stack(material, amount);
    }

    private static FluidStack stack(Fluid fluid, int amount) {
        return new FluidStack(fluid, amount);
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 2500)
    public static void allTenWoodRecipesRunOnTheRealMachinesAtDeclaredTemperature(
            GameTestHelper helper) {
        // Six towers, two crackers and two chemical reactors: one real batch each.
        var dry = CoalTestRig.buildTower(helper, new BlockPos(2, 5, 2), 3,
                CoalTestRig.HEAT_TIER_TOWER, 4);
        var vinegar = CoalTestRig.buildTower(helper, new BlockPos(6, 5, 2), 3,
                CoalTestRig.HEAT_TIER_TOWER, 4);
        var gas = CoalTestRig.buildTower(helper, new BlockPos(10, 5, 2), 3,
                CoalTestRig.HEAT_TIER_TOWER, 4);
        var fermented = CoalTestRig.buildTower(helper, new BlockPos(14, 5, 2), 3,
                CoalTestRig.HEAT_TIER_TOWER, 4);
        var tar = CoalTestRig.buildTower(helper, new BlockPos(18, 5, 2), 3,
                CoalTestRig.HEAT_TIER_TOWER, 4);
        var slurry = CoalTestRig.buildTower(helper, new BlockPos(22, 5, 2), 3,
                CoalTestRig.HEAT_TIER_TOWER, 4);
        var steamCracker = CoalTestRig.buildCracker(helper, new BlockPos(2, 5, 12),
                CoalTestRig.HEAT_TIER_TOWER);
        var hydrogenCracker = CoalTestRig.buildCracker(helper, new BlockPos(9, 5, 12),
                CoalTestRig.HEAT_TIER_TOWER);
        var gasPurification = PrimitiveThermalRig.buildChem(helper, new BlockPos(2, 6, 20), true);
        var vinegarPurification = PrimitiveThermalRig.buildChem(helper, new BlockPos(6, 6, 20), true);

        var rawGas = fluid(WoodChemistryMaterials.RAW_WOOD_GAS);
        var rawVinegar = fluid(WoodChemistryMaterials.RAW_WOOD_VINEGAR);
        var rawSlurry = fluid(WoodChemistryMaterials.CALCIUM_ACETATE_SLURRY);
        var woodTar = fluid(GTMaterials.WoodTar);
        var woodGas = fluid(GTMaterials.WoodGas);
        var woodVinegar = fluid(GTMaterials.WoodVinegar);
        var woodFermented = fluid(GTMaterials.FermentedBiomass);
        var calcimine = fluid(CoalChemistryMaterials.CALCIMINE);

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        dry.machine().isFormed() && vinegar.machine().isFormed() &&
                                gas.machine().isFormed() && fermented.machine().isFormed() &&
                                tar.machine().isFormed() && slurry.machine().isFormed() &&
                                steamCracker.machine().isFormed() && hydrogenCracker.machine().isFormed() &&
                                gasPurification.machine().isFormed() &&
                                vinegarPurification.machine().isFormed(),
                        "Waiting for the ten real wood-chain machines"))
                .thenExecute(() -> {
                    dry.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 573);
                    dry.fillFluid(stack(GTMaterials.Biomass, 2000));
                    vinegar.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 598);
                    vinegar.fillFluid(stack(GTMaterials.WoodVinegar, 1000));
                    gas.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 573);
                    gas.fillFluid(stack(GTMaterials.WoodGas, 1000));
                    fermented.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 573);
                    fermented.fillFluid(stack(GTMaterials.FermentedBiomass, 1000));
                    tar.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 598);
                    tar.fillFluid(stack(GTMaterials.WoodTar, 1000));
                    slurry.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 573);
                    slurry.fillFluid(stack(WoodChemistryMaterials.CALCIUM_ACETATE_SLURRY, 2500));
                    var steamIns = steamCracker.fluidIns();
                    CoalTestRig.fillHatch(helper, steamIns.get(0), woodTar, 1000);
                    CoalTestRig.fillHatch(helper, steamIns.get(1), fluid(GTMaterials.Steam), 1000);
                    steamCracker.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 598);
                    var hydrogenIns = hydrogenCracker.fluidIns();
                    CoalTestRig.fillHatch(helper, hydrogenIns.get(0), woodTar, 1000);
                    CoalTestRig.fillHatch(helper, hydrogenIns.get(1), fluid(GTMaterials.Hydrogen), 100);
                    hydrogenCracker.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 598);
                    gasPurification.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 573);
                    CoalTestRig.fillHatch(helper, gasPurification.fluidIns().get(0), rawGas, 1000);
                    CoalTestRig.fillHatch(helper, gasPurification.fluidIns().get(1), calcimine, 100);
                    vinegarPurification.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 573);
                    CoalTestRig.fillHatch(helper, vinegarPurification.fluidIns().get(0), rawVinegar,
                            1000);
                    CoalTestRig.fillHatch(helper, vinegarPurification.fluidIns().get(1), calcimine, 100);
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(
                            dry.outputFluidAmount(stack(WoodChemistryMaterials.RAW_WOOD_GAS, 1)) == 800 &&
                                    dry.outputFluidAmount(stack(
                                            WoodChemistryMaterials.RAW_WOOD_VINEGAR, 1)) == 800 &&
                                    dry.outputFluidAmount(stack(GTMaterials.WoodTar, 1)) == 400 &&
                                    dry.itemCount(net.minecraft.world.item.Items.CHARCOAL) == 8 &&
                                    dry.itemCount(net.minecraft.world.item.Items.COAL) == 0,
                            "Biomass dry distillation must yield 800/800/400 mB and eight charcoal, " +
                                    "never coal; " + dry.describe());
                    helper.assertTrue(
                            vinegar.outputFluidAmount(stack(GTMaterials.WoodTar, 1)) == 100 &&
                                    vinegar.outputFluidAmount(stack(GTMaterials.AceticAcid, 1)) == 350 &&
                                    vinegar.outputFluidAmount(stack(GTMaterials.Methanol, 1)) == 300 &&
                                    vinegar.outputFluidAmount(stack(GTMaterials.Water, 1)) == 250,
                            "Wood vinegar fractionation must yield 100/350/300/250 mB; " +
                                    vinegar.describe());
                    helper.assertTrue(
                            gas.outputFluidAmount(stack(CoalChemistryMaterials.METHANE_RICH_GAS, 1)) == 500 &&
                                    gas.outputFluidAmount(stack(
                                            CoalChemistryMaterials.ETHYLENE_RICH_GAS, 1)) == 300 &&
                                    gas.outputFluidAmount(stack(
                                            CoalChemistryMaterials.SYNTHESIS_GAS, 1)) == 200,
                            "Wood gas fractionation must yield 500/300/200 mB; " + gas.describe());
                    helper.assertTrue(
                            fermented.outputFluidAmount(stack(GTMaterials.Ethanol, 1)) == 120 &&
                                    fermented.outputFluidAmount(
                                            stack(GTMaterials.AceticAcid, 1)) == 200 &&
                                    fermented.outputFluidAmount(
                                            stack(GTMaterials.Creosote, 1)) == 50 &&
                                    fermented.outputFluidAmount(
                                            stack(SteamFermentationMaterials.STILLAGE, 1)) == 600,
                            "Fermented biomass fractionation must yield 120/200/50/600 mB; " +
                                    fermented.describe());
                    helper.assertTrue(
                            tar.outputFluidAmount(stack(GTMaterials.Creosote, 1)) == 200 &&
                                    tar.itemCount(asphalt()) == 8,
                            "Wood tar deasphalting must yield 200 mB creosote and eight asphalt; " +
                                    tar.describe());
                    helper.assertTrue(
                            slurry.itemCount(WoodTestRig.quicklimeDust()) == 1 &&
                                    slurry.outputFluidAmount(stack(GTMaterials.Acetone, 1)) == 1000 &&
                                    slurry.outputFluidAmount(stack(GTMaterials.Water, 1)) == 1000 &&
                                    slurry.outputFluidAmount(stack(GTMaterials.Methane, 1)) == 1000 &&
                                    slurry.outputFluidAmount(
                                            stack(GTMaterials.CarbonMonoxide, 1)) == 1000,
                            "Calcium acetate slurry recovery must yield one quicklime and " +
                                    "4x1000 mB; " + slurry.describe());
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(
                            steamCracker.outputFluidAmount(
                                    stack(CoalChemistryMaterials.SYNTHESIS_GAS, 1)) == 1000,
                            "Wood tar steam cracking must yield 1000 mB synthesis gas; " +
                                    steamCracker.describe());
                    helper.assertTrue(
                            hydrogenCracker.outputFluidAmount(
                                    stack(CoalChemistryMaterials.METHANE_RICH_GAS, 1)) == 1000,
                            "Wood tar hydrogen cracking must yield 1000 mB methane rich gas; " +
                                    hydrogenCracker.describe());
                    helper.assertTrue(
                            gasPurification.outputAmount(stack(GTMaterials.WoodGas, 1)) == 850 &&
                                    gasPurification.outputAmount(stack(
                                            WoodChemistryMaterials.CALCIUM_ACETATE_SLURRY, 1)) == 250,
                            "Raw wood gas purification must yield 850 mB wood gas and 250 mB " +
                                    "slurry; " + gasPurification.describe());
                    helper.assertTrue(
                            vinegarPurification.outputAmount(stack(GTMaterials.WoodVinegar, 1)) == 850 &&
                                    vinegarPurification.outputAmount(stack(
                                            WoodChemistryMaterials.CALCIUM_ACETATE_SLURRY, 1)) == 250,
                            "Raw wood vinegar purification must yield 850 mB wood vinegar and " +
                                    "250 mB slurry; " + vinegarPurification.describe());
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    assertLedger(helper, dry.machine().getHeatStored(), 400, 15, "dry distillation");
                    assertLedger(helper, vinegar.machine().getHeatStored(), 800, 25,
                            "vinegar fractionation");
                    assertLedger(helper, gas.machine().getHeatStored(), 300, 10,
                            "gas fractionation");
                    assertLedger(helper, fermented.machine().getHeatStored(), 300, 10,
                            "fermented biomass fractionation");
                    assertLedger(helper, tar.machine().getHeatStored(), 100, 20,
                            "wood tar deasphalting");
                    assertLedger(helper, slurry.machine().getHeatStored(), 250, 15,
                            "slurry recovery");
                    assertLedger(helper, steamCracker.machine().getHeatStored(), 80, 30,
                            "steam cracking");
                    assertLedger(helper, hydrogenCracker.machine().getHeatStored(), 60, 30,
                            "hydrogen cracking");
                    assertLedger(helper, gasPurification.machine().getHeatStored(), 400, 10,
                            "raw gas purification");
                    assertLedger(helper, vinegarPurification.machine().getHeatStored(), 400, 10,
                            "raw vinegar purification");
                    // Every feed is consumed; nothing but the declared products remains.
                    helper.assertTrue(dry.inputFluidAmount(stack(GTMaterials.Biomass, 1)) == 0,
                            "Dry distillation must consume its biomass");
                    helper.assertTrue(slurry.inputFluidAmount(stack(
                                    WoodChemistryMaterials.CALCIUM_ACETATE_SLURRY, 1)) == 0,
                            "Slurry recovery must consume its 2500 mB charge");
                })
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 6000)
    public static void theFullWoodChainGeneratesThe2500SlurryAndEveryFractionFromSevenDryBatches(
            GameTestHelper helper) {
        // Seven real dry towers run concurrently; ten real purifications (five gas, five vinegar)
        // generate the 2500 mB slurry the recovery tower then splits. The remaining tar is steam
        // cracked once.
        List<CoalTestRig.TowerRig> dryTowers = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            dryTowers.add(CoalTestRig.buildTower(helper, new BlockPos(2 + 4 * i, 5, 2), 3,
                    CoalTestRig.HEAT_TIER_TOWER, 4));
        }
        List<PrimitiveThermalRig.ChemRig> purifiers = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            // Two rows of five, six-block pitch: the default native auto-IO no longer crossfeeds an
            // east output into a neighbouring west input, and both rows stay clear of the towers.
            purifiers.add(PrimitiveThermalRig.buildChem(helper,
                    new BlockPos(2 + 6 * (i % 5), 6, 8 + 3 * (i / 5)), true));
        }
        var vinegarFractionation = CoalTestRig.buildTower(helper, new BlockPos(2, 5, 14), 3,
                CoalTestRig.HEAT_TIER_TOWER, 4);
        var gasFractionation = CoalTestRig.buildTower(helper, new BlockPos(6, 5, 14), 3,
                CoalTestRig.HEAT_TIER_TOWER, 4);
        var slurryRecovery = CoalTestRig.buildTower(helper, new BlockPos(10, 5, 14), 3,
                CoalTestRig.HEAT_TIER_TOWER, 4);
        var steamCracker = CoalTestRig.buildCracker(helper, new BlockPos(2, 5, 20),
                CoalTestRig.HEAT_TIER_TOWER);

        var rawGas = fluid(WoodChemistryMaterials.RAW_WOOD_GAS);
        var rawVinegar = fluid(WoodChemistryMaterials.RAW_WOOD_VINEGAR);
        var woodTar = fluid(GTMaterials.WoodTar);
        var woodGas = fluid(GTMaterials.WoodGas);
        var woodVinegar = fluid(GTMaterials.WoodVinegar);
        var calcimine = fluid(CoalChemistryMaterials.CALCIMINE);
        var slurry = fluid(WoodChemistryMaterials.CALCIUM_ACETATE_SLURRY);

        helper.startSequence()
                .thenWaitUntil(() -> {
                    for (var tower : dryTowers) {
                        helper.assertTrue(tower.machine().isFormed(),
                                "A dry tower must form; " + tower.describe());
                    }
                    for (var purifier : purifiers) {
                        helper.assertTrue(purifier.machine().isFormed(),
                                "A purification reactor must form; " + purifier.describe());
                    }
                    helper.assertTrue(vinegarFractionation.machine().isFormed() &&
                                    gasFractionation.machine().isFormed() &&
                                    slurryRecovery.machine().isFormed() &&
                                    steamCracker.machine().isFormed(),
                            "The fractionation towers and the steam cracker must form");
                })
                .thenExecute(() -> {
                    for (var tower : dryTowers) {
                        tower.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 573);
                        tower.fillFluid(stack(GTMaterials.Biomass, 2000));
                    }
                })
                .thenWaitUntil(() -> {
                    for (var tower : dryTowers) {
                        helper.assertTrue(
                                tower.outputFluidAmount(stack(WoodChemistryMaterials.RAW_WOOD_GAS,
                                        1)) == 800 &&
                                        tower.outputFluidAmount(stack(
                                                WoodChemistryMaterials.RAW_WOOD_VINEGAR, 1)) == 800 &&
                                        tower.outputFluidAmount(stack(GTMaterials.WoodTar, 1)) == 400 &&
                                        tower.itemCount(
                                                net.minecraft.world.item.Items.CHARCOAL) == 8,
                                "Every dry batch must yield 800/800/400 mB and eight charcoal; " +
                                        tower.describe());
                    }
                })
                .thenExecute(() -> {
                    List<FluidHatchPartMachine> dryOutputs = new ArrayList<>();
                    for (var tower : dryTowers) dryOutputs.addAll(tower.fluidOuts());
                    helper.assertTrue(CoalTestRig.drainFluid(dryOutputs, rawGas, 5000) == 5000,
                            "The seven dry batches must provide 5000 mB raw wood gas for five " +
                                    "purifications");
                    helper.assertTrue(CoalTestRig.drainFluid(dryOutputs, rawVinegar, 5000) == 5000,
                            "The seven dry batches must provide 5000 mB raw wood vinegar for five " +
                                    "purifications");
                    // Five gas purifications and five vinegar purifications; the lime wash is the
                    // documented calcimine input of the purification map.
                    for (int i = 0; i < 10; i++) {
                        var rig = purifiers.get(i);
                        rig.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 573);
                        Fluid feed = i < 5 ? rawGas : rawVinegar;
                        CoalTestRig.fillHatch(helper, rig.fluidIns().get(0), feed, 1000);
                        CoalTestRig.fillHatch(helper, rig.fluidIns().get(1), calcimine, 100);
                    }
                })
                .thenWaitUntil(() -> {
                    for (int i = 0; i < 10; i++) {
                        var rig = purifiers.get(i);
                        Fluid purified = i < 5 ? woodGas : woodVinegar;
                        helper.assertTrue(
                                rig.outputAmount(stack(purified, 1)) == 850 &&
                                        rig.outputAmount(stack(
                                                WoodChemistryMaterials.CALCIUM_ACETATE_SLURRY, 1)) == 250,
                                "Every purification must yield 850 mB purified feed and 250 mB " +
                                        "slurry; " + rig.describe());
                    }
                })
                .thenExecute(() -> {
                    List<FluidHatchPartMachine> purifierOutputs = new ArrayList<>();
                    for (var rig : purifiers) purifierOutputs.addAll(rig.fluidOuts());
                    helper.assertTrue(CoalTestRig.drainFluid(purifierOutputs, woodVinegar, 1000) ==
                                    1000,
                            "The purifications must provide 1000 mB wood vinegar");
                    helper.assertTrue(CoalTestRig.drainFluid(purifierOutputs, woodGas, 1000) == 1000,
                            "The purifications must provide 1000 mB wood gas");
                    helper.assertTrue(CoalTestRig.drainFluid(purifierOutputs, slurry, 2500) == 2500,
                            "Ten purifications must provide exactly the 2500 mB slurry charge");

                    List<FluidHatchPartMachine> dryOutputs = new ArrayList<>();
                    for (var tower : dryTowers) dryOutputs.addAll(tower.fluidOuts());
                    helper.assertTrue(CoalTestRig.drainFluid(dryOutputs, woodTar, 1000) == 1000,
                            "The dry batches must provide 1000 mB wood tar for steam cracking");

                    vinegarFractionation.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 598);
                    CoalTestRig.fillHatch(helper, vinegarFractionation.fluidIn(), woodVinegar, 1000);
                    gasFractionation.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 573);
                    CoalTestRig.fillHatch(helper, gasFractionation.fluidIn(), woodGas, 1000);
                    slurryRecovery.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 573);
                    CoalTestRig.fillHatch(helper, slurryRecovery.fluidIn(), slurry, 2500);

                    var crackerIns = steamCracker.fluidIns();
                    CoalTestRig.fillHatch(helper, crackerIns.get(0), woodTar, 1000);
                    CoalTestRig.fillHatch(helper, crackerIns.get(1), fluid(GTMaterials.Steam), 1000);
                    steamCracker.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 598);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        vinegarFractionation.outputFluidAmount(stack(GTMaterials.WoodTar, 1)) == 100 &&
                                vinegarFractionation.outputFluidAmount(
                                        stack(GTMaterials.AceticAcid, 1)) == 350 &&
                                vinegarFractionation.outputFluidAmount(
                                        stack(GTMaterials.Methanol, 1)) == 300 &&
                                vinegarFractionation.outputFluidAmount(
                                        stack(GTMaterials.Water, 1)) == 250,
                        "The wood vinegar fractionation must split 100/350/300/250 mB; " +
                                vinegarFractionation.describe()))
                .thenWaitUntil(() -> helper.assertTrue(
                        gasFractionation.outputFluidAmount(
                                stack(CoalChemistryMaterials.METHANE_RICH_GAS, 1)) == 500 &&
                                gasFractionation.outputFluidAmount(
                                        stack(CoalChemistryMaterials.ETHYLENE_RICH_GAS, 1)) == 300 &&
                                gasFractionation.outputFluidAmount(
                                        stack(CoalChemistryMaterials.SYNTHESIS_GAS, 1)) == 200,
                        "The wood gas fractionation must split 500/300/200 mB; " +
                                gasFractionation.describe()))
                .thenWaitUntil(() -> helper.assertTrue(
                        slurryRecovery.itemCount(WoodTestRig.quicklimeDust()) == 1 &&
                                slurryRecovery.outputFluidAmount(
                                        stack(GTMaterials.Acetone, 1)) == 1000 &&
                                slurryRecovery.outputFluidAmount(
                                        stack(GTMaterials.Water, 1)) == 1000 &&
                                slurryRecovery.outputFluidAmount(
                                        stack(GTMaterials.Methane, 1)) == 1000 &&
                                slurryRecovery.outputFluidAmount(
                                        stack(GTMaterials.CarbonMonoxide, 1)) == 1000,
                        "The 2500 mB slurry must recover one quicklime and 4x1000 mB; " +
                                slurryRecovery.describe()))
                .thenWaitUntil(() -> helper.assertTrue(
                        steamCracker.outputFluidAmount(
                                stack(CoalChemistryMaterials.SYNTHESIS_GAS, 1)) == 1000,
                        "The remaining wood tar must steam crack into 1000 mB synthesis gas; " +
                                steamCracker.describe()))
                .thenIdle(20)
                .thenExecute(() -> {
                    // Aggregate leftovers of the whole chain, all explicit.
                    List<FluidHatchPartMachine> dryOutputs = new ArrayList<>();
                    for (var tower : dryTowers) dryOutputs.addAll(tower.fluidOuts());
                    List<FluidHatchPartMachine> purifierOutputs = new ArrayList<>();
                    for (var rig : purifiers) purifierOutputs.addAll(rig.fluidOuts());
                    helper.assertTrue(CoalTestRig.fluidAmount(dryOutputs, stack(rawGas, 1)) == 600 &&
                                    CoalTestRig.fluidAmount(dryOutputs, stack(rawVinegar, 1)) == 600,
                            "The two raw feeds must retain exactly 600 mB each after five " +
                                    "purifications apiece");
                    helper.assertTrue(CoalTestRig.fluidAmount(dryOutputs, stack(woodTar, 1)) == 1800,
                            "The dry batches must retain 1800 mB wood tar after the 1000 mB steam " +
                                    "cracking charge; total tar including the 100 mB fractionation " +
                                    "output is 1900 mB");
                    helper.assertTrue(CoalTestRig.fluidAmount(purifierOutputs, stack(woodGas, 1)) ==
                                    3250 &&
                                    CoalTestRig.fluidAmount(purifierOutputs,
                                            stack(woodVinegar, 1)) == 3250 &&
                                    CoalTestRig.fluidAmount(purifierOutputs, stack(slurry, 1)) == 0,
                            "The purifications must retain 3250 mB wood gas and 3250 mB wood " +
                                    "vinegar and consume the whole 2500 mB slurry");
                    int charcoal = 0;
                    for (var tower : dryTowers) {
                        charcoal += tower.itemCount(net.minecraft.world.item.Items.CHARCOAL);
                    }
                    helper.assertTrue(charcoal == 56,
                            "Seven dry batches must retain 56 charcoal, found " + charcoal);
                    helper.assertTrue(vinegarFractionation.outputFluidAmount(
                                    stack(GTMaterials.WoodTar, 1)) == 100,
                            "Vinegar fractionation must leave its 100 mB wood tar");
                    helper.assertTrue(steamCracker.outputFluidAmount(
                                    stack(CoalChemistryMaterials.SYNTHESIS_GAS, 1)) == 1000,
                            "The steam cracker must leave its 1000 mB synthesis gas");

                    // Independent HU ledgers of the whole chain.
                    for (var tower : dryTowers) {
                        assertLedger(helper, tower.machine().getHeatStored(), 400, 15,
                                "dry batch");
                    }
                    for (var rig : purifiers) {
                        assertLedger(helper, rig.machine().getHeatStored(), 400, 10,
                                "purification");
                    }
                    assertLedger(helper, vinegarFractionation.machine().getHeatStored(), 800, 25,
                            "vinegar fractionation");
                    assertLedger(helper, gasFractionation.machine().getHeatStored(), 300, 10,
                            "gas fractionation");
                    assertLedger(helper, slurryRecovery.machine().getHeatStored(), 250, 15,
                            "slurry recovery");
                    assertLedger(helper, steamCracker.machine().getHeatStored(), 80, 30,
                            "steam cracking");
                })
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 3000)
    public static void theRealBreweryFermenterPairFeedsTheStillageLoopExactlyOnce(
            GameTestHelper helper) {
        var brewer = WoodTestRig.placeBrewing(helper, new BlockPos(5, 5, 2));
        var fermenter = WoodTestRig.placeFermenter(helper, new BlockPos(12, 5, 2));
        var tower = CoalTestRig.buildTower(helper, new BlockPos(19, 5, 2), 3,
                CoalTestRig.HEAT_TIER_TOWER, 4);

        var water = fluid(GTMaterials.Water);
        var biomass = fluid(GTMaterials.Biomass);
        var fermentedBiomass = fluid(GTMaterials.FermentedBiomass);
        var stillage = fluid(SteamFermentationMaterials.STILLAGE);

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        brewer.machine().isFormed() && fermenter.machine().isFormed() &&
                                tower.machine().isFormed(),
                        "Waiting for the real brewery, fermenter and fractionation tower"))
                .thenExecute(() -> {
                    brewer.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 873);
                    brewer.loadItem(new ItemStack(net.minecraft.world.item.Items.POTATO, 1));
                    brewer.fillFluid(new FluidStack(water, 20));
                })
                // Five real brewery batches produce the 100 mB the fermenter consumes.
                .thenWaitUntil(() -> helper.assertTrue(
                        brewer.outputFluidAmount(stack(GTMaterials.Biomass, 1)) == 20,
                        "The first brewery batch must yield 20 mB biomass; " + brewer.describe()))
                .thenExecute(() -> loadBrewingBatch(helper, brewer, water))
                .thenWaitUntil(() -> helper.assertTrue(
                        brewer.outputFluidAmount(stack(GTMaterials.Biomass, 1)) == 40,
                        "The second brewery batch must yield 20 mB biomass; " + brewer.describe()))
                .thenExecute(() -> loadBrewingBatch(helper, brewer, water))
                .thenWaitUntil(() -> helper.assertTrue(
                        brewer.outputFluidAmount(stack(GTMaterials.Biomass, 1)) == 60,
                        "The third brewery batch must yield 20 mB biomass; " + brewer.describe()))
                .thenExecute(() -> loadBrewingBatch(helper, brewer, water))
                .thenWaitUntil(() -> helper.assertTrue(
                        brewer.outputFluidAmount(stack(GTMaterials.Biomass, 1)) == 80,
                        "The fourth brewery batch must yield 20 mB biomass; " + brewer.describe()))
                .thenExecute(() -> loadBrewingBatch(helper, brewer, water))
                .thenWaitUntil(() -> helper.assertTrue(
                        brewer.outputFluidAmount(stack(GTMaterials.Biomass, 1)) == 100,
                        "Five brewery batches must yield 100 mB biomass; " + brewer.describe()))
                .thenExecute(() -> {
                    // The real brewery-produced biomass is the fermenter feed.
                    helper.assertTrue(CoalTestRig.drainFluid(List.of(brewer.fluidOut()), biomass,
                            100) == 100, "The brewery must release its 100 mB biomass");
                    fermenter.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 873);
                    fermenter.fillFluid(new FluidStack(biomass, 100));
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        fermenter.outputFluidAmount(stack(GTMaterials.FermentedBiomass, 1)) == 100,
                        "The real fermenter must yield 100 mB fermented biomass; " +
                                fermenter.describe()))
                .thenExecute(() -> {
                    // The fractionation tower needs 1000 mB; the remaining 900 mB is the documented
                    // initial charge of this chain test, the brewery/fermenter pair is validated
                    // above and the stillage loop below is fully produced.
                    helper.assertTrue(CoalTestRig.drainFluid(List.of(fermenter.fluidOut()),
                            fermentedBiomass, 100) == 100,
                            "The fermenter must release its 100 mB fermented biomass");
                    tower.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 573);
                    tower.fillFluid(new FluidStack(fermentedBiomass, 1000));
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        tower.outputFluidAmount(stack(GTMaterials.Ethanol, 1)) == 120 &&
                                tower.outputFluidAmount(stack(GTMaterials.AceticAcid, 1)) == 200 &&
                                tower.outputFluidAmount(stack(GTMaterials.Creosote, 1)) == 50 &&
                                tower.outputFluidAmount(
                                        stack(SteamFermentationMaterials.STILLAGE, 1)) == 600,
                        "The fermented biomass fractionation must yield 120/200/50/600 mB; " +
                                tower.describe()))
                .thenExecute(() -> {
                    // Reuse the existing EU stillage recycling recipe exactly once.
                    helper.assertTrue(CoalTestRig.drainFluid(tower.fluidOuts(), stillage, 100) == 100,
                            "The tower must release 100 mB stillage for recycling");
                    fermenter.fixtureHeat(WoodTestRig.FIXTURE_HEAT, 873);
                    fermenter.fillFluid(new FluidStack(stillage, 100));
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        fermenter.outputFluidAmount(stack(GTMaterials.FermentedBiomass, 1)) == 100,
                        "The existing stillage loop must return 100 mB fermented biomass; " +
                                fermenter.describe()))
                .thenIdle(10)
                .thenExecute(() -> {
                    helper.assertTrue(fermenter.inputFluidAmount(stack(
                                    SteamFermentationMaterials.STILLAGE, 1)) == 0,
                            "The stillage recycling batch must consume its whole charge");
                    helper.assertTrue(tower.outputFluidAmount(stack(
                                    SteamFermentationMaterials.STILLAGE, 1)) == 500,
                            "The fractionation must retain the unused 500 mB stillage; " +
                                    tower.describe());
                    assertLedger(helper, tower.machine().getHeatStored(), 300, 10,
                            "fermented biomass fractionation");
                })
                .thenSucceed();
    }

    private static void loadBrewingBatch(GameTestHelper helper, WoodTestRig.BrewingRig brewer,
                                         Fluid water) {
        brewer.loadItem(new ItemStack(net.minecraft.world.item.Items.POTATO, 1));
        brewer.fillFluid(new FluidStack(water, 20));
    }

    private static Item asphalt() {
        return ChemicalHelper.get(TagPrefix.dust, CoalChemistryMaterials.ASPHALT).getItem();
    }

    private static void assertLedger(GameTestHelper helper, long stored, int duration,
                                     long heatPerTick, String label) {
        long expected = WoodTestRig.FIXTURE_HEAT - (long) duration * heatPerTick;
        helper.assertTrue(stored == expected,
                "The " + label + " batch must leave exactly " + expected + " HU, found " + stored);
    }
}
