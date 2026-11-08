package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import dev.stellarquantum.steam.CoalChemistryMaterials;
import dev.stellarquantum.steam.HeatChemicalReactorMachine;
import dev.stellarquantum.steam.HeatCrackingUnitMachine;
import dev.stellarquantum.steam.HeatDistillationTowerMachine;
import dev.stellarquantum.steam.PrimitiveCombustorProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.stellarquantum.steam.gametest.CoalTestRig.fluid;

/**
 * End-to-end coal chain coverage.
 *
 * <ul>
 *     <li>the two new chemical entries run on the real heat chemical reactor with exact HU;</li>
 *     <li>a real high pressure solid source preheats to 873 K before the fresh tower is
 *     connected, then runs the waste recovery route without any HU/T fixture;</li>
 *     <li>the full minimal 1.9 chain from eight coal: dry distillation, two desulfurization and
 *     two purification batches, steam cracking and both fractionations, with every product and
 *     every leftover checked. Quicklime and water are mixed into the calcimine wash on the real
 *     steam mixer inside the same chain (2 quicklime + 1000 water -> 1000 calcimine); steam is
 *     the only other initial raw input.</li>
 * </ul>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CoalChainIntegrationTest {

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 1400)
    public static void theTwoNewChemicalEntriesRunOnTheRealHeatChemicalReactor(GameTestHelper helper) {
        var desulfurization = PrimitiveThermalRig.buildChem(helper, new BlockPos(6, 6, 4), true);
        var purification = PrimitiveThermalRig.buildChem(helper, new BlockPos(20, 6, 4), true);
        var rawGas = fluid(CoalChemistryMaterials.RAW_COAL_GAS);
        var rawTar = fluid(CoalChemistryMaterials.RAW_COAL_TAR);
        var calcimine = fluid(CoalChemistryMaterials.CALCIMINE);
        final GTRecipe[] appliedDesulfurization = new GTRecipe[1];
        final GTRecipe[] appliedPurification = new GTRecipe[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(desulfurization.machine().isFormed() &&
                                purification.machine().isFormed(),
                        "Both real heat chemical reactors must form"))
                .thenExecute(() -> {
                    desulfurization.fixtureHeat(CoalTestRig.TOWER_FIXTURE_HEAT, 573);
                    CoalTestRig.fillHatch(helper, desulfurization.fluidIns().get(0), rawGas, 1000);
                    CoalTestRig.fillHatch(helper, desulfurization.fluidIns().get(1), calcimine, 100);
                    purification.fixtureHeat(CoalTestRig.TOWER_FIXTURE_HEAT, 573);
                    CoalTestRig.fillHatch(helper, purification.fluidIns().get(0), rawTar, 1000);
                    CoalTestRig.fillHatch(helper, purification.fluidIns().get(1), calcimine, 250);
                })
                .thenWaitUntil(() -> {
                    if (desulfurization.logic().getLastRecipe() != null) {
                        appliedDesulfurization[0] = desulfurization.logic().getLastRecipe();
                    }
                    if (purification.logic().getLastRecipe() != null) {
                        appliedPurification[0] = purification.logic().getLastRecipe();
                    }
                    helper.assertTrue(
                            desulfurization.outputAmount(new FluidStack(
                                    fluid(CoalChemistryMaterials.COAL_GAS), 1)) == 850 &&
                                    desulfurization.outputAmount(new FluidStack(
                                            fluid(CoalChemistryMaterials.SULFURIC_WASTE_FLUID), 1)) == 150,
                            "Raw coal gas desulfurization must yield 850 mB coal gas and 150 mB waste; " +
                                    desulfurization.describe());
                    helper.assertTrue(
                            purification.outputAmount(new FluidStack(
                                    fluid(CoalChemistryMaterials.COAL_TAR), 1)) == 800 &&
                                    purification.outputAmount(new FluidStack(
                                            fluid(CoalChemistryMaterials.SULFURIC_WASTE_FLUID), 1)) == 50 &&
                                    purification.itemCount(CoalTestRig.item(TagPrefix.dust,
                                            CoalChemistryMaterials.ASPHALT, 4).item()) == 4,
                            "Raw coal tar purification must yield 800 mB coal tar, 50 mB waste and " +
                                    "four asphalt dust; " + purification.describe());
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    assertChemicalCycle(helper, desulfurization, appliedDesulfurization[0],
                            "heat_chemical/raw_coal_gas_desulfurization", 400, 10L, 573);
                    assertChemicalCycle(helper, purification, appliedPurification[0],
                            "heat_chemical/raw_coal_tar_purification", 500, 10L, 573);
                })
                .thenSucceed();
    }

    private static void assertChemicalCycle(GameTestHelper helper, PrimitiveThermalRig.ChemRig rig,
                                            GTRecipe applied, String path, int duration, long heatPerTick,
                                            int kelvin) {
        helper.assertTrue(applied != null, path + " must be captured while it works; " + rig.describe());
        helper.assertTrue(applied.duration == duration,
                path + " must run " + duration + " ticks, got " + applied.duration);
        helper.assertTrue(CoalTestRig.heatInputOf(applied) == heatPerTick,
                path + " must consume " + heatPerTick + " HU/t");
        helper.assertTrue(CoalTestRig.temperatureCondition(applied) != null &&
                        CoalTestRig.temperatureCondition(applied).getMinKelvin() == kelvin,
                path + " must require " + kelvin + " K");
        helper.assertTrue(rig.machine().getHeatStored() ==
                        CoalTestRig.TOWER_FIXTURE_HEAT - (long) duration * heatPerTick,
                path + " must consume exactly " + (long) duration * heatPerTick + " HU, stored " +
                        rig.machine().getHeatStored() + "; " + rig.describe());
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 4000)
    public static void theRealHighPressureSourcePreheatsBeforeTheFreshTowerRunsTheWasteRoute(
            GameTestHelper helper) {
        var producer = CoalTestRig.buildHighPressureProducer(helper, new BlockPos(2, 1, 2));
        final CoalTestRig.TowerRig[] towerRef = new CoalTestRig.TowerRig[1];
        var waste = fluid(CoalChemistryMaterials.SULFURIC_WASTE_FLUID);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(producer.machine().isFormed(),
                        "The real high pressure producer must form first; " + producer.describe()))
                .thenExecute(() -> producer.loadCoal(8))
                .thenWaitUntil(() -> helper.assertTrue(producer.machine().getTemperature() >= 873,
                        "The producer must preheat to 873 K before any consumer exists; " +
                                producer.describe()))
                .thenExecute(() -> {
                    var hatch = producer.heatHatchMachine();
                    helper.assertTrue(hatch.getHeatContainer().getTemperature() == 873 &&
                                    hatch.getHeatContainer().getHeatStored() > 0,
                            "The preheated MV output hatch must hold 873 K heat; " + producer.describe());
                    helper.assertTrue(producer.machine().isBurning(),
                            "The producer must be burning real coal during the preheat; " +
                                    producer.describe());
                    // Only now install the fresh tower: the work order preheat rule.
                    towerRef[0] = CoalTestRig.buildTower(helper, new BlockPos(2, 5, 2), 3,
                            CoalTestRig.HEAT_TIER_TOWER, 4);
                })
                .thenWaitUntil(() -> helper.assertTrue(towerRef[0].machine().isFormed(),
                        "The fresh tower must form after the preheat; " + towerRef[0].describe()))
                .thenWaitUntil(() -> helper.assertTrue(
                        towerRef[0].machine().getTemperature() >= 623 &&
                                towerRef[0].machine().getHeatStored() > 0,
                        "The fresh tower must receive the preheated 873 K HU; " +
                                towerRef[0].describe()))
                .thenExecute(() -> towerRef[0].fillFluid(new FluidStack(waste, 4000)))
                .thenWaitUntil(() -> {
                    var tower = towerRef[0];
                    helper.assertTrue(tower.itemCount(CoalTestRig.item(TagPrefix.dust,
                            GTMaterials.Sulfur, 4).item()) == 4 &&
                                    tower.outputFluidAmount(new FluidStack(
                                            fluid(GTMaterials.HydrogenSulfide), 1)) == 2000 &&
                                    tower.outputFluidAmount(new FluidStack(
                                            fluid(CoalChemistryMaterials.CALCIMINE), 1)) == 1000 &&
                                    tower.outputFluidAmount(new FluidStack(
                                            fluid(GTMaterials.Water), 1)) == 1000,
                            "The real-source waste recovery route must deliver every product; " +
                                    tower.describe() + " " + producer.describe());
                })
                .thenExecute(() -> {
                    var tower = towerRef[0];
                    helper.assertTrue(tower.inputFluidAmount(new FluidStack(waste, 1)) == 0,
                            "The real-source route must consume the whole waste charge; " +
                                    tower.describe());
                    helper.assertTrue(tower.machine().getTemperature() >= 623,
                            "The source must keep the tower at or above the 623 K requirement; " +
                                    tower.describe());
                    helper.assertTrue(tower.machine().getHeatStored() > 0 &&
                                    tower.machine().getHeatStored() <= tower.machine().getHeatCapacity(),
                            "The tower bank must stay within the real HV hatch capacity; " +
                                    tower.describe());
                    helper.assertTrue(producer.machine().isBurning() ||
                                    HeatTestRig.count(producer.itemInput().getInventory(),
                                            net.minecraft.world.item.Items.COAL) > 0,
                            "The source must still burn or keep coal after the route; " +
                                    producer.describe());
                })
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 6000)
    public static void theFullMinimalCoalChainProducesEveryProductAndRetainsLeftovers(GameTestHelper helper) {
        var towerA = CoalTestRig.buildTower(helper, new BlockPos(2, 5, 2), 3,
                CoalTestRig.HEAT_TIER_TOWER, 4);
        var desulfurization = PrimitiveThermalRig.buildChem(helper, new BlockPos(12, 6, 7), true);
        var purification = PrimitiveThermalRig.buildChem(helper, new BlockPos(12, 6, 14), true);
        var cracker = CoalTestRig.buildCracker(helper, new BlockPos(15, 5, 2),
                CoalTestRig.HEAT_TIER_TOWER);
        var towerB = CoalTestRig.buildTower(helper, new BlockPos(22, 5, 2), 3,
                CoalTestRig.HEAT_TIER_TOWER, 4);
        var towerC = CoalTestRig.buildTower(helper, new BlockPos(26, 5, 2), 3,
                CoalTestRig.HEAT_TIER_TOWER, 4);
        // The lime wash is produced by the shipped 5x3x5 steam mixer, well inside the workshop.
        var mixer = CoalTestRig.placeSteamMixer(helper, new BlockPos(24, 5, 20));

        var rawGas = fluid(CoalChemistryMaterials.RAW_COAL_GAS);
        var rawTar = fluid(CoalChemistryMaterials.RAW_COAL_TAR);
        var creosote = fluid(GTMaterials.Creosote);
        var coalGas = fluid(CoalChemistryMaterials.COAL_GAS);
        var coalTar = fluid(CoalChemistryMaterials.COAL_TAR);
        var waste = fluid(CoalChemistryMaterials.SULFURIC_WASTE_FLUID);
        var calcimine = fluid(CoalChemistryMaterials.CALCIMINE);
        var steam = fluid(GTMaterials.Steam);
        var water = fluid(GTMaterials.Water);
        var synthesis = fluid(CoalChemistryMaterials.SYNTHESIS_GAS);
        var methaneRich = fluid(CoalChemistryMaterials.METHANE_RICH_GAS);
        var ethyleneRich = fluid(CoalChemistryMaterials.ETHYLENE_RICH_GAS);
        var asphalt = CoalTestRig.item(TagPrefix.dust, CoalChemistryMaterials.ASPHALT, 4).item();
        var quicklime = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Quicklime).getItem();
        var coke = CoalTestRig.item(TagPrefix.gem, GTMaterials.Coke, 2).item();

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        towerA.machine().isFormed() && desulfurization.machine().isFormed() &&
                                purification.machine().isFormed() && cracker.machine().isFormed() &&
                                towerB.machine().isFormed() && towerC.machine().isFormed() &&
                                mixer.machine().isFormed(),
                        "Waiting for the six real coal chain machines and the real steam mixer"))
                .thenExecute(() -> {
                    towerA.fixtureHeat(CoalTestRig.TOWER_FIXTURE_HEAT, 573);
                    towerA.loadItem(new ItemStack(
                            ChemicalHelper.get(TagPrefix.gem, GTMaterials.Coal).getItem(), 8));
                    // The mixer runs its own declared wash concurrently with the dry distillation.
                    mixer.fillSteam(16000);
                    mixer.fillWater(1000);
                    mixer.loadItem(new ItemStack(quicklime, 2));
                })
                // 1. Dry distillation of eight coal.
                .thenWaitUntil(() -> helper.assertTrue(
                        towerA.outputFluidAmount(new FluidStack(rawGas, 1)) == 4000 &&
                                towerA.outputFluidAmount(new FluidStack(rawTar, 1)) == 4000 &&
                                towerA.outputFluidAmount(new FluidStack(creosote, 1)) == 4000 &&
                                towerA.itemCount(coke) == 2,
                        "Dry distillation must deliver 4000/4000/4000 mB and two coke; " +
                                towerA.describe()))
                // The real mixer must have produced exactly its declared 1000 mB of calcimine.
                .thenWaitUntil(() -> helper.assertTrue(mixer.outputAmount(calcimine) == 1000,
                        "The real steam mixer must yield exactly 1000 mB calcimine; " + mixer.describe()))
                .thenExecute(() -> {
                    // 2. Two desulfurization batches and two purification batches; the calcimine
                    // wash is drained from the real mixer, not filled as a fixture.
                    helper.assertTrue(CoalTestRig.drainFluid(towerA.fluidOuts(), rawGas, 2000) == 2000,
                            "The tower must release 2000 mB raw coal gas");
                    CoalTestRig.fillHatch(helper, desulfurization.fluidIns().get(0), rawGas, 2000);
                    helper.assertTrue(CoalTestRig.drainFluid(towerA.fluidOuts(), rawTar, 2000) == 2000,
                            "The tower must release 2000 mB raw coal tar");
                    CoalTestRig.fillHatch(helper, purification.fluidIns().get(0), rawTar, 2000);

                    FluidStack produced = CoalTestRig.drain(mixer.fluidOut(), calcimine, 700);
                    helper.assertTrue(produced.getAmount() == 700 && produced.getFluid() == calcimine,
                            "The real mixer must release 700 mB calcimine for both reactors, got " +
                                    produced);
                    CoalTestRig.fillHatch(helper, desulfurization.fluidIns().get(1),
                            new FluidStack(produced.getFluid(), 200));
                    CoalTestRig.fillHatch(helper, purification.fluidIns().get(1),
                            new FluidStack(produced.getFluid(), 500));
                    desulfurization.fixtureHeat(CoalTestRig.TOWER_FIXTURE_HEAT, 573);
                    purification.fixtureHeat(CoalTestRig.TOWER_FIXTURE_HEAT, 573);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        desulfurization.outputAmount(new FluidStack(coalGas, 1)) == 1700 &&
                                desulfurization.outputAmount(new FluidStack(waste, 1)) == 300,
                        "Two desulfurization batches must yield 1700 mB coal gas and 300 mB waste; " +
                                desulfurization.describe()))
                .thenWaitUntil(() -> helper.assertTrue(
                        purification.outputAmount(new FluidStack(coalTar, 1)) == 1600 &&
                                purification.outputAmount(new FluidStack(waste, 1)) == 100 &&
                                purification.itemCount(asphalt) == 8,
                        "Two purification batches must yield 1600 mB coal tar, 100 mB waste and " +
                                "eight asphalt; " + purification.describe()))
                .thenExecute(() -> {
                    // 3. Gas fractionation and steam cracking.
                    helper.assertTrue(CoalTestRig.drainFluid(desulfurization.fluidOuts(), coalGas, 1000) == 1000,
                            "The reactor must release 1000 mB purified coal gas");
                    towerB.fixtureHeat(CoalTestRig.TOWER_FIXTURE_HEAT, 573);
                    towerB.fillFluid(new FluidStack(coalGas, 1000));

                    helper.assertTrue(CoalTestRig.drainFluid(purification.fluidOuts(), coalTar, 1000) == 1000,
                            "The reactor must release 1000 mB purified coal tar");
                    var crackerIns = cracker.fluidIns();
                    CoalTestRig.fillHatch(helper, crackerIns.get(0), coalTar, 1000);
                    CoalTestRig.fillHatch(helper, crackerIns.get(1), steam, 1000);
                    cracker.fixtureHeat(CoalTestRig.TOWER_FIXTURE_HEAT, 598);
                })
                // 4. Steam cracking into synthesis gas.
                .thenWaitUntil(() -> helper.assertTrue(
                        cracker.outputFluidAmount(new FluidStack(synthesis, 1)) == 1000,
                        "Steam cracking must deliver 1000 mB synthesis gas; " + cracker.describe()))
                .thenExecute(() -> {
                    // 5. The last fractionation consumes the freshly cracked synthesis gas.
                    helper.assertTrue(CoalTestRig.drainFluid(List.of(cracker.fluidOut()), synthesis,
                            1000) == 1000, "The cracker must release 1000 mB synthesis gas");
                    towerC.fixtureHeat(CoalTestRig.TOWER_FIXTURE_HEAT, 573);
                    towerC.fillFluid(new FluidStack(synthesis, 1000));
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        towerB.outputFluidAmount(new FluidStack(methaneRich, 1)) == 500 &&
                                towerB.outputFluidAmount(new FluidStack(ethyleneRich, 1)) == 300 &&
                                towerB.outputFluidAmount(new FluidStack(synthesis, 1)) == 200,
                        "Coal gas fractionation must separate 500/300/200 mB; " + towerB.describe()))
                .thenWaitUntil(() -> helper.assertTrue(
                        towerC.outputFluidAmount(new FluidStack(fluid(GTMaterials.Hydrogen), 1)) == 600 &&
                                towerC.outputFluidAmount(new FluidStack(
                                        fluid(GTMaterials.CarbonMonoxide), 1)) == 300 &&
                                towerC.outputFluidAmount(new FluidStack(
                                        fluid(GTMaterials.Methane), 1)) == 100,
                        "Synthesis gas fractionation must separate 600/300/100 mB; " + towerC.describe()))
                .thenIdle(20)
                .thenExecute(() -> {
                    // Every product is exact and every unconsumed fraction stays in its own tank.
                    helper.assertTrue(towerA.outputFluidAmount(new FluidStack(rawGas, 1)) == 2000 &&
                                    towerA.outputFluidAmount(new FluidStack(rawTar, 1)) == 2000 &&
                                    towerA.outputFluidAmount(new FluidStack(creosote, 1)) == 4000 &&
                                    towerA.itemCount(coke) == 2,
                            "Dry distillation leftovers must stay untouched; " + towerA.describe());
                    helper.assertTrue(desulfurization.outputAmount(new FluidStack(coalGas, 1)) == 700 &&
                                    desulfurization.outputAmount(new FluidStack(waste, 1)) == 300,
                            "Desulfurization leftovers must stay untouched; " + desulfurization.describe());
                    helper.assertTrue(purification.outputAmount(new FluidStack(coalTar, 1)) == 600 &&
                                    purification.outputAmount(new FluidStack(waste, 1)) == 100 &&
                                    purification.itemCount(asphalt) == 8,
                            "Purification leftovers must stay untouched; " + purification.describe());
                    helper.assertTrue(cracker.inputFluidAmount(new FluidStack(coalTar, 1)) == 0 &&
                                    cracker.inputFluidAmount(new FluidStack(steam, 1)) == 0 &&
                                    cracker.outputFluidAmount(new FluidStack(synthesis, 1)) == 0,
                            "The cracking batch must consume both inputs and release its whole output; " +
                                    cracker.describe());
                    helper.assertTrue(towerB.inputFluidAmount(new FluidStack(coalGas, 1)) == 0 &&
                                    towerC.inputFluidAmount(new FluidStack(synthesis, 1)) == 0,
                            "Both fractionations must consume their feeds");
                    // Independent HU ledgers of every fixtured batch.
                    helper.assertTrue(towerA.machine().getHeatStored() ==
                                    CoalTestRig.TOWER_FIXTURE_HEAT - 1000L * 15L,
                            "Dry distillation must consume exactly 15000 HU; " + towerA.describe());
                    helper.assertTrue(desulfurization.machine().getHeatStored() ==
                                    CoalTestRig.TOWER_FIXTURE_HEAT - 2L * 400L * 10L,
                            "Two desulfurization batches must consume exactly 8000 HU; " +
                                    desulfurization.describe());
                    helper.assertTrue(purification.machine().getHeatStored() ==
                                    CoalTestRig.TOWER_FIXTURE_HEAT - 2L * 500L * 10L,
                            "Two purification batches must consume exactly 10000 HU; " +
                                    purification.describe());
                    helper.assertTrue(cracker.machine().getHeatStored() ==
                                    CoalTestRig.TOWER_FIXTURE_HEAT - 80L * 30L,
                            "Steam cracking must consume exactly 2400 HU; " + cracker.describe());
                    helper.assertTrue(towerB.machine().getHeatStored() ==
                                    CoalTestRig.TOWER_FIXTURE_HEAT - 300L * 10L,
                            "Coal gas fractionation must consume exactly 3000 HU; " + towerB.describe());
                    helper.assertTrue(towerC.machine().getHeatStored() ==
                                    CoalTestRig.TOWER_FIXTURE_HEAT - 60L * 20L,
                            "Synthesis gas fractionation must consume exactly 1200 HU; " + towerC.describe());
                    // The mixer ledger: 1000 calcimine produced, 700 delivered to the reactors and
                    // the unused 300 retained; its 2 quicklime and 1000 water are fully consumed.
                    helper.assertTrue(mixer.outputAmount(calcimine) == 300,
                            "The mixer must retain the unused 300 mB calcimine; " + mixer.describe());
                    helper.assertTrue(mixer.inputAmount(water) == 0 &&
                                    mixer.itemAmount(quicklime) == 0,
                            "The mixer must consume its declared quicklime and water; " + mixer.describe());
                    helper.assertTrue(mixer.steamAmount() ==
                                    16000 - CoalTestRig.SteamMixerRig.CALCIMINE_STEAM,
                            "One calcimine batch must consume exactly " +
                                    CoalTestRig.SteamMixerRig.CALCIMINE_STEAM + " mB steam; " +
                                    mixer.describe());
                })
                .thenSucceed();
    }
}
