package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.CoalChemistryMaterials;
import dev.stellarquantum.steam.HeatCrackingUnitMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.ThermalMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * The heat cracking unit: the shipped production blueprint, the exact two single-tank fluid
 * inputs plus one heat input, both 1.9 cracking laws and the blocked input/temperature/output laws.
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeatCrackingUnitTest {

    // Test-body positions of the shipped 5x3x3 production blueprint (stored NBT cell y + 1).
    private static final BlockPos CONTROLLER = new BlockPos(2, 2, 0);
    private static final BlockPos HEAT = new BlockPos(2, 1, 1);
    private static final List<BlockPos> FLUID_INS = List.of(new BlockPos(4, 2, 1), new BlockPos(2, 3, 1));
    private static final BlockPos FLUID_OUT = new BlockPos(0, 2, 1);

    @GameTest(template = "heat_cracking_unit", timeoutTicks = 300)
    public static void theProductionBlueprintFormsWithExactlyTwoFluidInputsAndOneHeatInput(
            GameTestHelper helper) {
        final HeatCrackingUnitMachine[] found = new HeatCrackingUnitMachine[1];
        helper.startSequence()
                .thenWaitUntil(() -> {
                    found[0] = CoalTestRig.findMachine(helper, HeatCrackingUnitMachine.class,
                            CoalTestRig.templateSize(helper, "heat_cracking_unit"));
                    helper.assertTrue(found[0] != null && found[0].isFormed(),
                            "The shipped heat_cracking_unit blueprint must form; found " + found[0]);
                })
                .thenExecute(() -> {
                    var cracker = found[0];
                    helper.assertTrue(CoalTestRig.templateSize(helper, "heat_cracking_unit")
                                    .equals(new BlockPos(5, 3, 3)),
                            "The shipped cracking blueprint must be 5x3x3, found " +
                                    CoalTestRig.templateSize(helper, "heat_cracking_unit"));
                    helper.assertTrue(cracker.getDefinition() == ThermalMachines.HEAT_CRACKING_UNIT,
                            "The controller must be the heat cracking unit definition");
                    helper.assertTrue(HeatCrackingUnitMachine.PARALLEL_LIMIT == 1,
                            "The cracking parallel limit must be one");
                    helper.assertTrue(cracker.getHeatBank().getContainers().size() == 1,
                            "The cracker must pool exactly one real heat input hatch, found " +
                                    cracker.getHeatBank().getContainers().size());
                    helper.assertTrue(cracker.getHeatCapacity() ==
                                    HeatHatchMachine.capacityForTier(GTValues.LV),
                            "The cracker bank capacity must be the blueprint LV hatch capacity, found " +
                                    cracker.getHeatCapacity());
                    helper.assertTrue(cracker.getHeatStored() == 0 && cracker.getTemperature() == 293,
                            "The shipped cracker blueprint must contain no HU/T fixture, found " +
                                    cracker.getHeatStored() + " HU / " + cracker.getTemperature() + " K");

                    helper.assertTrue(CoalTestRig.partCount(cracker, HeatHatchMachine.class) == 1,
                            "The blueprint must hold exactly one heat input hatch");
                    helper.assertTrue(CoalTestRig.partCount(cracker, FluidHatchPartMachine.class) == 3,
                            "The blueprint must hold exactly two fluid inputs and one output");
                    helper.assertTrue(CoalTestRig.partCount(cracker, ItemBusPartMachine.class) == 0,
                            "The source cracking structure declares no item ports");
                    helper.assertTrue(blockPath(helper, HEAT).equals("lv_heat_input_hatch"),
                            "The bottom-centre heat input must be at " + HEAT);
                    for (BlockPos pos : FLUID_INS) {
                        helper.assertTrue(blockPath(helper, pos).equals("lv_input_hatch"),
                                "Both single-tank fluid inputs must sit at " + pos);
                        helper.assertTrue(CoalTestRig.fluidHatch(helper, pos).tank.getTanks() == 1,
                                "A real input hatch has exactly one tank at " + pos);
                    }
                    helper.assertTrue(blockPath(helper, FLUID_OUT).equals("lv_output_hatch"),
                            "The single fluid output must be at " + FLUID_OUT);
                })
                // Exactly two fluid inputs: casing instead of one hatch must fail the pattern.
                .thenExecute(() -> helper.setBlock(template(4, 1, 1), GTBlocks.CASING_STEEL_SOLID.get()))
                .thenWaitUntil(() -> helper.assertFalse(found[0].isFormed(),
                        "A cracker with only one fluid input hatch must not form"))
                .thenExecute(() -> helper.setBlock(template(4, 1, 1),
                        CoalTestRig.facing(GTMachines.FLUID_IMPORT_HATCH[GTValues.LV].getBlock(),
                                Direction.EAST)))
                .thenWaitUntil(() -> helper.assertTrue(found[0].isFormed(),
                        "Restoring the second fluid input must reform the cracker"))
                // Exactly one heat input is mandatory.
                .thenExecute(() -> helper.setBlock(template(2, 0, 1), GTBlocks.CASING_STEEL_SOLID.get()))
                .thenWaitUntil(() -> helper.assertFalse(found[0].isFormed(),
                        "A cracker without a heat input hatch must not form"))
                .thenExecute(() -> helper.setBlock(template(2, 0, 1),
                        CoalTestRig.facing(ThermalMachines.HEAT_INPUT_HATCH[GTValues.LV].getBlock(),
                                Direction.UP)))
                .thenWaitUntil(() -> helper.assertTrue(found[0].isFormed(),
                        "Restoring the bottom heat input must reform the cracker"))
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 900)
    public static void bothCrackingLawsRunWithExactHuTemperatureAndProducts(GameTestHelper helper) {
        var steam = CoalTestRig.buildCracker(helper, new BlockPos(2, 5, 2), CoalTestRig.HEAT_TIER_TOWER);
        var hydrogen = CoalTestRig.buildCracker(helper, new BlockPos(12, 5, 2), CoalTestRig.HEAT_TIER_TOWER);
        var tar = CoalTestRig.fluid(CoalChemistryMaterials.COAL_TAR);
        var synthesis = CoalTestRig.fluid(CoalChemistryMaterials.SYNTHESIS_GAS);
        var methaneRich = CoalTestRig.fluid(CoalChemistryMaterials.METHANE_RICH_GAS);
        final GTRecipe[] appliedSteam = new GTRecipe[1];
        final GTRecipe[] appliedHydrogen = new GTRecipe[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(steam.machine().isFormed() &&
                                hydrogen.machine().isFormed(),
                        "Both cracking units must form; " + steam.describe() + " " + hydrogen.describe()))
                .thenExecute(() -> {
                    steam.fixtureHeat(CoalTestRig.TOWER_FIXTURE_HEAT, 598);
                    steam.fillFluids(new FluidStack(tar, 1000), new FluidStack(
                            CoalTestRig.fluid(GTMaterials.Steam), 1000));
                    hydrogen.fixtureHeat(CoalTestRig.TOWER_FIXTURE_HEAT, 598);
                    hydrogen.fillFluids(new FluidStack(tar, 1000), new FluidStack(
                            CoalTestRig.fluid(GTMaterials.Hydrogen), 100));
                })
                .thenWaitUntil(() -> {
                    var steamLast = steam.logic().getLastRecipe();
                    var hydrogenLast = hydrogen.logic().getLastRecipe();
                    if (steamLast != null) appliedSteam[0] = steamLast;
                    if (hydrogenLast != null) appliedHydrogen[0] = hydrogenLast;
                    helper.assertTrue(steam.outputFluidAmount(new FluidStack(synthesis, 1)) == 1000,
                            "The steam route must crack 1000 mB synthesis gas; " + steam.describe());
                    helper.assertTrue(hydrogen.outputFluidAmount(new FluidStack(methaneRich, 1)) == 1000,
                            "The hydrogen route must crack 1000 mB methane rich gas; " +
                                    hydrogen.describe());
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    assertCrackingCycle(helper, steam, appliedSteam[0], 80, 30L,
                            CoalTestRig.TOWER_FIXTURE_HEAT, tar, GTMaterials.Steam);
                    assertCrackingCycle(helper, hydrogen, appliedHydrogen[0], 60, 30L,
                            CoalTestRig.TOWER_FIXTURE_HEAT, tar, GTMaterials.Hydrogen);
                })
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 900)
    public static void missingFluidTooColdHeatOrSaturatedOutputBlocksAndResumes(GameTestHelper helper) {
        var missing = CoalTestRig.buildCracker(helper, new BlockPos(2, 5, 2), CoalTestRig.HEAT_TIER_TOWER);
        var cold = CoalTestRig.buildCracker(helper, new BlockPos(12, 5, 2), CoalTestRig.HEAT_TIER_TOWER);
        var saturated = CoalTestRig.buildCracker(helper, new BlockPos(22, 5, 2), CoalTestRig.HEAT_TIER_TOWER);
        var tar = CoalTestRig.fluid(CoalChemistryMaterials.COAL_TAR);
        var steam = CoalTestRig.fluid(GTMaterials.Steam);
        var synthesis = CoalTestRig.fluid(CoalChemistryMaterials.SYNTHESIS_GAS);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(missing.machine().isFormed() &&
                                cold.machine().isFormed() && saturated.machine().isFormed(),
                        "Waiting for the three law crackers"))
                .thenExecute(() -> {
                    // Only the tar port has a fluid: the second input is missing.
                    missing.fixtureHeat(CoalTestRig.TOWER_FIXTURE_HEAT, 598);
                    missing.fillFluids(new FluidStack(tar, 1000), new FluidStack(steam, 1000));
                    var ins = missing.fluidIns();
                    helper.assertTrue(ins.get(1).tank.drainInternal(new FluidStack(steam, 1000),
                                    FluidAction.EXECUTE).getAmount() == 1000,
                            "The second input must be emptied for the missing-fluid case");
                    // Below the 598 K condition.
                    cold.fixtureHeat(CoalTestRig.TOWER_FIXTURE_HEAT, 597);
                    cold.fillFluids(new FluidStack(tar, 1000), new FluidStack(steam, 1000));
                    // Output tank saturated with water.
                    saturated.fixtureHeat(CoalTestRig.TOWER_FIXTURE_HEAT, 598);
                    int capacity = saturated.fluidOut().tank.getTankCapacity(0);
                    helper.assertTrue(saturated.fluidOut().tank.fillInternal(
                                    new FluidStack(CoalTestRig.fluid(GTMaterials.Water), capacity),
                                    FluidAction.EXECUTE) == capacity,
                            "The cracking output must be saturated for the blocked case");
                    saturated.fillFluids(new FluidStack(tar, 1000), new FluidStack(steam, 1000));
                })
                .thenIdle(80)
                .thenExecute(() -> {
                    helper.assertFalse(missing.logic().isActive(),
                            "A cracker missing one fluid must not start; " + missing.describe());
                    helper.assertTrue(missing.inputFluidAmount(new FluidStack(tar, 1)) == 1000,
                            "The blocked cracker must not consume the tar; " + missing.describe());
                    helper.assertFalse(cold.logic().isActive(),
                            "597 K must not run the 598 K cracking; " + cold.describe());
                    helper.assertTrue(cold.inputFluidAmount(new FluidStack(tar, 1)) == 1000,
                            "The too-cold cracker must not consume the tar; " + cold.describe());
                    helper.assertFalse(saturated.logic().isActive(),
                            "A cracker with a saturated output must not start; " + saturated.describe());
                    helper.assertTrue(saturated.inputFluidAmount(new FluidStack(tar, 1)) == 1000 &&
                                    saturated.inputFluidAmount(new FluidStack(steam, 1)) == 1000,
                            "A saturated cracker must not consume either input; " + saturated.describe());
                    helper.assertTrue(saturated.machine().getHeatStored() ==
                                    CoalTestRig.TOWER_FIXTURE_HEAT,
                            "A saturated cracker must not consume HU; " + saturated.describe());
                    helper.assertTrue(saturated.outputFluidAmount(new FluidStack(synthesis, 1)) == 0,
                            "A saturated cracker must not void the cracked gas; " + saturated.describe());
                    CoalTestRig.drain(saturated.fluidOut());
                    cold.fixtureHeat(CoalTestRig.TOWER_FIXTURE_HEAT, 598);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        cold.outputFluidAmount(new FluidStack(synthesis, 1)) == 1000 &&
                                saturated.outputFluidAmount(new FluidStack(synthesis, 1)) == 1000,
                        "The warmed and drained crackers must both crack their tar; " +
                                cold.describe() + " " + saturated.describe()))
                .thenSucceed();
    }

    private static void assertCrackingCycle(GameTestHelper helper, CoalTestRig.CrackerRig rig,
                                            GTRecipe applied, int duration, long heatPerTick,
                                            long fixtureHu, net.minecraft.world.level.material.Fluid tar,
                                            com.gregtechceu.gtceu.api.data.chemical.material.Material
                                                    secondInput) {
        helper.assertTrue(applied != null,
                "The cracking recipe must be captured while it works; " + rig.describe());
        helper.assertTrue(applied.duration == duration,
                "The cracking recipe must run " + duration + " ticks, got " + applied.duration);
        helper.assertTrue(CoalTestRig.heatInputOf(applied) == heatPerTick,
                "The cracking recipe must consume " + heatPerTick + " HU/t");
        helper.assertTrue(applied.parallels == 1,
                "The cracking parallel limit must be one, got " + applied.parallels);
        helper.assertTrue(rig.inputFluidAmount(new FluidStack(tar, 1)) == 0 &&
                        rig.inputFluidAmount(new FluidStack(CoalTestRig.fluid(secondInput), 1)) == 0,
                "The cracking route must consume both fluid inputs; " + rig.describe());
        helper.assertTrue(rig.machine().getHeatStored() == fixtureHu - (long) duration * heatPerTick,
                "The cracking route must consume exactly " + (long) duration * heatPerTick +
                        " HU, stored " + rig.machine().getHeatStored() + "; " + rig.describe());
    }

    private static String blockPath(GameTestHelper helper, BlockPos relative) {
        var block = helper.getLevel().getBlockState(helper.absolutePos(relative)).getBlock();
        var key = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(block);
        return key == null ? "unknown" : key.getPath();
    }

    private static BlockPos template(int x, int y, int z) {
        return new BlockPos(x, y + 1, z);
    }
}
