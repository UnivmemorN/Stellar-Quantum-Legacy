package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.CoalChemistryMaterials;
import dev.stellarquantum.steam.HeatDistillationTowerMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.UtilityBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static dev.stellarquantum.steam.gametest.CoalTestRig.fluid;
import static dev.stellarquantum.steam.gametest.CoalTestRig.id;

/**
 * The heat distillation tower: the shipped production blueprint, the 1..8 body range, the
 * per-layer single-tank fraction limit, the exact processing of all eight 1.9 distillation laws
 * and the blocked/missing input and output laws.
 *
 * <p>HU is always a fixture on an HV heat input hatch (32768 HU, 1073 K) set to the recipe's exact
 * required temperature, so no 200 K speed bonus can shorten a route; the real producer chain is
 * covered by {@link CoalChainIntegrationTest}.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeatDistillationTowerTest {

    // Test-body positions of the shipped 3x6x3 production blueprint (stored NBT cell y + 1).
    private static final BlockPos BIG_CONTROLLER = new BlockPos(1, 2, 0);
    private static final BlockPos BIG_HEAT = new BlockPos(1, 1, 1);
    private static final BlockPos BIG_FLUID_IN = new BlockPos(0, 2, 1);
    private static final BlockPos BIG_ITEM_IN = new BlockPos(0, 2, 0);
    private static final BlockPos BIG_ITEM_OUT = new BlockPos(2, 2, 0);
    private static final List<BlockPos> BIG_FLUID_OUTS = List.of(
            new BlockPos(0, 3, 1), new BlockPos(0, 4, 1), new BlockPos(0, 5, 1), new BlockPos(0, 6, 1));

    @GameTest(template = "heat_distillation_tower", timeoutTicks = 300)
    public static void theProductionBlueprintFormsWithItsRealHeatBankAndPorts(GameTestHelper helper) {
        final HeatDistillationTowerMachine[] found = new HeatDistillationTowerMachine[1];
        helper.startSequence()
                .thenWaitUntil(() -> {
                    found[0] = CoalTestRig.findMachine(helper, HeatDistillationTowerMachine.class,
                            CoalTestRig.templateSize(helper, "heat_distillation_tower"));
                    helper.assertTrue(found[0] != null && found[0].isFormed(),
                            "The shipped heat_distillation_tower blueprint must form; found " + found[0]);
                })
                .thenExecute(() -> {
                    var tower = found[0];
                    helper.assertTrue(CoalTestRig.templateSize(helper, "heat_distillation_tower")
                                    .equals(new BlockPos(3, 6, 3)),
                            "The shipped tower blueprint must be 3x6x3, found " +
                                    CoalTestRig.templateSize(helper, "heat_distillation_tower"));
                    helper.assertTrue(tower.getDefinition() == ThermalMachines.HEAT_DISTILLATION_TOWER,
                            "The controller must be the heat distillation tower definition");
                    helper.assertTrue(HeatDistillationTowerMachine.PARALLEL_LIMIT == 1,
                            "The tower parallel limit must be one");
                    helper.assertTrue(tower.getHeatBank().getContainers().size() == 1,
                            "The tower must pool exactly one real heat input hatch, found " +
                                    tower.getHeatBank().getContainers().size());
                    helper.assertTrue(tower.getHeatCapacity() ==
                                    HeatHatchMachine.capacityForTier(GTValues.LV),
                            "The tower bank capacity must be the blueprint LV hatch capacity, found " +
                                    tower.getHeatCapacity());
                    helper.assertTrue(tower.getHeatStored() == 0 && tower.getTemperature() == 293,
                            "The shipped blueprint must contain no HU/T fixture, found " +
                                    tower.getHeatStored() + " HU / " + tower.getTemperature() + " K");

                    // The documented production port layout, by real block id and part class.
                    helper.assertTrue(blockPath(helper, BIG_CONTROLLER).equals("heat_distillation_tower"),
                            "The production controller must be at " + BIG_CONTROLLER);
                    helper.assertTrue(blockPath(helper, BIG_HEAT).equals("lv_heat_input_hatch"),
                            "The bottom-centre heat input must be at " + BIG_HEAT);
                    helper.assertTrue(MetaMachine.getMachine(helper.getLevel(),
                                    helper.absolutePos(BIG_HEAT)) instanceof HeatHatchMachine heat && !heat.isExport,
                            "The tower heat part must be a real input hatch");
                    helper.assertTrue(blockPath(helper, BIG_FLUID_IN).equals("lv_input_hatch"),
                            "The single fluid input hatch must be at " + BIG_FLUID_IN);
                    helper.assertTrue(blockPath(helper, BIG_ITEM_IN).equals("lv_input_bus") &&
                                    blockPath(helper, BIG_ITEM_OUT).equals("lv_output_bus"),
                            "The production item buses must sit on the front wall");
                    for (BlockPos pos : BIG_FLUID_OUTS) {
                        helper.assertTrue(blockPath(helper, pos).equals("lv_output_hatch"),
                                "Every body/roof fraction hatch must be an output hatch at " + pos);
                        var hatch = CoalTestRig.fluidHatch(helper, pos);
                        helper.assertTrue(hatch.tank.getTanks() == 1,
                                "A real output hatch is a single tank even here, found " +
                                        hatch.tank.getTanks() + " tanks at " + pos);
                    }
                    helper.assertTrue(CoalTestRig.partCount(tower, HeatHatchMachine.class) == 1,
                            "The blueprint must hold exactly one heat hatch");
                    helper.assertTrue(CoalTestRig.partCount(tower, ItemBusPartMachine.class) == 2,
                            "The blueprint must hold exactly two item buses");
                    helper.assertTrue(CoalTestRig.partCount(tower, FluidHatchPartMachine.class) == 5,
                            "The blueprint must hold one fluid input and four fraction hatches");
                })
                // A tank wall in a body layer is structural; the steel-solid casing must break it.
                .thenExecute(() -> helper.setBlock(template(1, 3, 0), GTBlocks.CASING_STEEL_SOLID.get()))
                .thenWaitUntil(() -> helper.assertFalse(found[0].isFormed(),
                        "Steel-solid casing in a tank-wall body layer must invalidate the tower"))
                .thenExecute(() -> helper.setBlock(template(1, 3, 0), UtilityBlocks.TANK_WALL.get()))
                .thenWaitUntil(() -> helper.assertTrue(found[0].isFormed(),
                        "Restoring the tank wall must reform the production tower"))
                // The pattern demands at least one real heat input hatch.
                .thenExecute(() -> helper.setBlock(template(1, 0, 1), GTBlocks.CASING_STEEL_SOLID.get()))
                .thenWaitUntil(() -> helper.assertFalse(found[0].isFormed(),
                        "A tower without any heat input hatch must not form"))
                .thenExecute(() -> helper.setBlock(template(1, 0, 1),
                        CoalTestRig.facing(ThermalMachines.HEAT_INPUT_HATCH[GTValues.LV].getBlock(),
                                Direction.UP)))
                .thenWaitUntil(() -> helper.assertTrue(found[0].isFormed(),
                        "Restoring the bottom-centre heat input must reform the tower"))
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 600)
    public static void theTowerAcceptsOneToEightBodyLayersAndNothingOutsideThatRange(GameTestHelper helper) {
        var one = CoalTestRig.buildTower(helper, new BlockPos(2, 5, 2), 1,
                CoalTestRig.HEAT_TIER_TOWER, 2);
        var eight = CoalTestRig.buildTower(helper, new BlockPos(10, 5, 2), 8,
                CoalTestRig.HEAT_TIER_TOWER, 9);
        var zero = CoalTestRig.buildTower(helper, new BlockPos(20, 5, 2), 0,
                CoalTestRig.HEAT_TIER_TOWER, 1);
        var nine = CoalTestRig.buildTower(helper, new BlockPos(26, 5, 2), 9,
                CoalTestRig.HEAT_TIER_TOWER, 10);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(one.machine().isFormed() && eight.machine().isFormed(),
                        "One and eight body layers must form; one=" + one.describe() +
                                " eight=" + eight.describe()))
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertFalse(zero.machine().isFormed(),
                            "A tower without any body layer must not form; " + zero.describe());
                    helper.assertFalse(nine.machine().isFormed(),
                            "A tower with nine body layers must not form; " + nine.describe());
                    helper.assertTrue(one.machine().getHeatCapacity() ==
                                    HeatHatchMachine.capacityForTier(CoalTestRig.HEAT_TIER_TOWER),
                            "The programmatic tower bank must be the real HV hatch capacity, found " +
                                    one.machine().getHeatCapacity());
                    helper.assertTrue(eight.bank().getContainers().size() == 1,
                            "The eight-layer tower must pool exactly one real hatch");
                })
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 600)
    public static void oneFluidOutputPerLayerAndTheFireboxFloorAreEnforced(GameTestHelper helper) {
        var tower = CoalTestRig.buildTower(helper, new BlockPos(2, 5, 2), 2,
                CoalTestRig.HEAT_TIER_TOWER, 3);
        // The second fraction hatch on the same vertical layer as the existing one must fail.
        BlockPos sameLayer = tower.origin().offset(2, 2, 1);
        BlockPos bodyWall = tower.origin().offset(1, 2, 0);
        BlockPos floorFirebox = tower.origin().offset(0, 0, 0);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(tower.machine().isFormed(),
                        "The two-layer tower must form; " + tower.describe()))
                .thenExecute(() -> helper.setBlock(sameLayer,
                        CoalTestRig.facing(GTMachines.FLUID_EXPORT_HATCH[GTValues.LV].getBlock(),
                                Direction.WEST)))
                .thenWaitUntil(() -> helper.assertFalse(tower.machine().isFormed(),
                        "A second fluid output hatch on the same vertical layer must invalidate the tower"))
                .thenExecute(() -> helper.setBlock(sameLayer, UtilityBlocks.TANK_WALL.get()))
                .thenWaitUntil(() -> helper.assertTrue(tower.machine().isFormed(),
                        "Restoring the tank wall must reform the tower"))
                .thenExecute(() -> helper.setBlock(bodyWall, GTBlocks.CASING_STEEL_SOLID.get()))
                .thenWaitUntil(() -> helper.assertFalse(tower.machine().isFormed(),
                        "Steel-solid casing must break a tank-wall body layer"))
                .thenExecute(() -> helper.setBlock(bodyWall, UtilityBlocks.TANK_WALL.get()))
                .thenWaitUntil(() -> helper.assertTrue(tower.machine().isFormed(),
                        "Restoring the body tank wall must reform the tower"))
                .thenExecute(() -> helper.setBlock(floorFirebox, GTBlocks.CASING_STEEL_SOLID.get()))
                .thenWaitUntil(() -> helper.assertFalse(tower.machine().isFormed(),
                        "The steel firebox floor is structural and must break with casing"))
                .thenExecute(() -> helper.setBlock(floorFirebox, GTBlocks.FIREBOX_STEEL.get()))
                .thenWaitUntil(() -> helper.assertTrue(tower.machine().isFormed(),
                        "Restoring the firebox floor must reform the tower"))
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 2200)
    public static void allEightDistillationRecipesRunWithTheirExactFractionsAndLeftovers(
            GameTestHelper helper) {
        List<CoalTestRig.RecipeLaw> laws = CoalTestRig.DISTILLATION_LAWS;
        List<CoalTestRig.TowerRig> rigs = new ArrayList<>();
        for (int index = 0; index < laws.size(); index++) {
            rigs.add(CoalTestRig.buildTower(helper, new BlockPos(2 + index * 4, 5, 2), 3,
                    CoalTestRig.HEAT_TIER_TOWER, 4));
        }
        Map<Integer, GTRecipe> applied = new LinkedHashMap<>();
        helper.startSequence().thenWaitUntil(() -> {
            for (var rig : rigs) {
                helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the eight real distillation towers; " + rig.describe());
            }
        }).thenExecute(() -> {
            for (int index = 0; index < laws.size(); index++) {
                CoalTestRig.RecipeLaw law = laws.get(index);
                var rig = rigs.get(index);
                rig.fixtureHeat(CoalTestRig.TOWER_FIXTURE_HEAT, law.kelvin());
                for (var item : law.itemInputs()) {
                    rig.loadItem(new ItemStack(item.item(), item.amount()));
                }
                for (var fluid : law.fluidInputs()) {
                    rig.fillFluid(new FluidStack(fluid.fluid(), fluid.amount()));
                }
            }
        }).thenWaitUntil(() -> {
            for (int index = 0; index < laws.size(); index++) {
                var last = rigs.get(index).logic().getLastRecipe();
                if (last != null) applied.put(index, last);
            }
            for (int index = 0; index < laws.size(); index++) {
                CoalTestRig.RecipeLaw law = laws.get(index);
                var rig = rigs.get(index);
                for (var fluid : law.fluidOutputs()) {
                    helper.assertTrue(rig.outputFluidAmount(new FluidStack(fluid.fluid(), 1)) ==
                                    fluid.amount(),
                            law.id() + " must output exactly " + fluid.amount() + " mB of " +
                                    fluid.fluid() + "; " + rig.describe());
                }
                for (var item : law.itemOutputs()) {
                    helper.assertTrue(rig.itemCount(item.item()) == item.amount(),
                            law.id() + " must output exactly " + item.amount() + "x " + item.item() +
                                    "; " + rig.describe());
                }
            }
        }).thenIdle(20).thenExecute(() -> {
            for (int index = 0; index < laws.size(); index++) {
                CoalTestRig.RecipeLaw law = laws.get(index);
                var rig = rigs.get(index);
                GTRecipe last = applied.get(index);
                helper.assertTrue(last != null,
                        law.id() + " must be captured while it works; " + rig.describe());
                helper.assertTrue(last.duration == law.duration(),
                        law.id() + " must run " + law.duration() + " ticks, got " + last.duration);
                helper.assertTrue(CoalTestRig.heatInputOf(last) == law.heatPerTick(),
                        law.id() + " must consume " + law.heatPerTick() + " HU/t");
                helper.assertTrue(last.parallels == 1,
                        law.id() + " must keep the one-batch parallel limit, got " + last.parallels);
                helper.assertTrue(rig.machine().getHeatStored() ==
                                CoalTestRig.TOWER_FIXTURE_HEAT - (long) law.duration() * law.heatPerTick(),
                        law.id() + " must consume exactly " + (long) law.duration() * law.heatPerTick() +
                                " HU, stored " + rig.machine().getHeatStored() + "; " + rig.describe());
                for (var item : law.itemInputs()) {
                    helper.assertTrue(rig.inputItemCount(item.item()) == 0,
                            law.id() + " must consume its item inputs; " + rig.describe());
                }
                for (var fluid : law.fluidInputs()) {
                    helper.assertTrue(rig.inputFluidAmount(new FluidStack(fluid.fluid(), 1)) == 0,
                            law.id() + " must consume its fluid input; " + rig.describe());
                }
                // Leftover outputs stay in their own single-tank hatches, nothing is voided.
                for (var fluid : law.fluidOutputs()) {
                    helper.assertTrue(rig.outputFluidAmount(new FluidStack(fluid.fluid(), 1)) ==
                                    fluid.amount(),
                            law.id() + " must retain every produced fraction; " + rig.describe());
                }
            }
        }).thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 1200)
    public static void insufficientFractionTanksConsumeNothingAndAnExtendedTowerSeparatesAllFractions(
            GameTestHelper helper) {
        var tower = CoalTestRig.buildTower(helper, new BlockPos(2, 5, 2), 1,
                CoalTestRig.HEAT_TIER_TOWER, 2);
        var gas = CoalTestRig.fluid(CoalChemistryMaterials.COAL_GAS);
        final long heat = CoalTestRig.TOWER_FIXTURE_HEAT;
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(tower.machine().isFormed(),
                        "The two-fraction tower must form; " + tower.describe()))
                .thenExecute(() -> {
                    tower.fixtureHeat(heat, 573);
                    tower.fillFluid(new FluidStack(gas, 1000));
                })
                .thenIdle(80)
                .thenExecute(() -> {
                    helper.assertFalse(tower.logic().isActive(),
                            "Three fractions must not start while only two output tanks exist; " +
                                    tower.describe());
                    helper.assertTrue(tower.inputFluidAmount(new FluidStack(gas, 1)) == 1000,
                            "The blocked three-fraction batch must not consume the coal gas; " +
                                    tower.describe());
                    helper.assertTrue(tower.machine().getHeatStored() == heat,
                            "The blocked batch must not consume HU; " + tower.describe());
                    helper.assertTrue(tower.itemIn().getInventory().getSlots() > 0,
                            "The tower item bus must stay installed");
                    for (var blank : List.of(
                            CoalTestRig.fluid(CoalChemistryMaterials.METHANE_RICH_GAS),
                            CoalTestRig.fluid(CoalChemistryMaterials.ETHYLENE_RICH_GAS),
                            CoalTestRig.fluid(CoalChemistryMaterials.SYNTHESIS_GAS))) {
                        helper.assertTrue(tower.outputFluidAmount(new FluidStack(blank, 1)) == 0,
                                "The blocked batch must not clip a partial fraction; " + tower.describe());
                    }
                })
                // Extend the tower by one body layer: the roof centre becomes air, a new roof is
                // built one layer higher and its west edge gains the third single-tank hatch.
                .thenExecute(() -> {
                    helper.setBlock(tower.origin().offset(1, 3, 1), Blocks.AIR.defaultBlockState());
                    for (int z = 0; z < 3; z++) {
                        for (int x = 0; x < 3; x++) {
                            helper.setBlock(tower.origin().offset(x, 4, z), UtilityBlocks.TANK_WALL.get());
                        }
                    }
                    helper.setBlock(tower.origin().offset(0, 4, 1), CoalTestRig.facing(
                            GTMachines.FLUID_EXPORT_HATCH[GTValues.LV].getBlock(), Direction.WEST));
                })
                .thenWaitUntil(() -> helper.assertTrue(tower.machine().isFormed(),
                        "The extended three-fraction tower must reform; " + tower.describe()))
                .thenWaitUntil(() -> {
                    // Read the actual formed export hatches so the new roof hatch is included
                    // without scanning beyond the test template.
                    var outputs = tower.formedFluidOutputs();
                    helper.assertTrue(CoalTestRig.fluidAmount(outputs, new FluidStack(
                                    CoalTestRig.fluid(CoalChemistryMaterials.METHANE_RICH_GAS), 1)) == 500 &&
                                    CoalTestRig.fluidAmount(outputs, new FluidStack(
                                            CoalTestRig.fluid(CoalChemistryMaterials.ETHYLENE_RICH_GAS), 1)) == 300 &&
                                    CoalTestRig.fluidAmount(outputs, new FluidStack(
                                            CoalTestRig.fluid(CoalChemistryMaterials.SYNTHESIS_GAS), 1)) == 200,
                            "The extended tower must separate all three fractions; " + tower.describe());
                })
                .thenExecute(() -> {
                    helper.assertTrue(tower.inputFluidAmount(new FluidStack(gas, 1)) == 0,
                            "The resumed batch must consume the coal gas; " + tower.describe());
                    helper.assertTrue(tower.machine().getHeatStored() == heat - 300L * 10L,
                            "The 300-tick batch must consume exactly 3000 HU, stored " +
                                    tower.machine().getHeatStored() + "; " + tower.describe());
                })
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 1200)
    public static void missingHeatTemperatureOrMaterialBlocksTheTowerAndAResumeWorks(GameTestHelper helper) {
        var cold = CoalTestRig.buildTower(helper, new BlockPos(2, 5, 2), 2,
                CoalTestRig.HEAT_TIER_TOWER, 3);
        var lowTemperature = CoalTestRig.buildTower(helper, new BlockPos(10, 5, 2), 2,
                CoalTestRig.HEAT_TIER_TOWER, 3);
        var noInput = CoalTestRig.buildTower(helper, new BlockPos(20, 5, 2), 2,
                CoalTestRig.HEAT_TIER_TOWER, 3);
        var gas = CoalTestRig.fluid(CoalChemistryMaterials.COAL_GAS);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(cold.machine().isFormed() &&
                                lowTemperature.machine().isFormed() && noInput.machine().isFormed(),
                        "Waiting for the three law towers"))
                .thenExecute(() -> {
                    cold.fixtureHeat(0, 573);
                    cold.fillFluid(new FluidStack(gas, 1000));
                    lowTemperature.fixtureHeat(CoalTestRig.TOWER_FIXTURE_HEAT, 572);
                    lowTemperature.fillFluid(new FluidStack(gas, 1000));
                    noInput.fixtureHeat(CoalTestRig.TOWER_FIXTURE_HEAT, 573);
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertFalse(cold.logic().isActive(),
                            "A zero-HU tower must not start; " + cold.describe());
                    helper.assertTrue(cold.inputFluidAmount(new FluidStack(gas, 1)) == 1000,
                            "A zero-HU tower must not consume the gas; " + cold.describe());
                    helper.assertFalse(lowTemperature.logic().isActive(),
                            "572 K must not run the 573 K fractionation; " + lowTemperature.describe());
                    helper.assertTrue(lowTemperature.inputFluidAmount(new FluidStack(gas, 1)) == 1000,
                            "A too-cold tower must not consume the gas; " + lowTemperature.describe());
                    helper.assertFalse(noInput.logic().isActive(),
                            "A tower without material must not start; " + noInput.describe());
                    helper.assertTrue(noInput.machine().getHeatStored() == CoalTestRig.TOWER_FIXTURE_HEAT,
                            "A tower without material must not consume HU; " + noInput.describe());
                    cold.fixtureHeat(CoalTestRig.TOWER_FIXTURE_HEAT, 573);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        cold.outputFluidAmount(new FluidStack(
                                CoalTestRig.fluid(CoalChemistryMaterials.METHANE_RICH_GAS), 1)) == 500 &&
                                cold.outputFluidAmount(new FluidStack(
                                        CoalTestRig.fluid(CoalChemistryMaterials.ETHYLENE_RICH_GAS), 1)) == 300 &&
                                cold.outputFluidAmount(new FluidStack(
                                        CoalTestRig.fluid(CoalChemistryMaterials.SYNTHESIS_GAS), 1)) == 200,
                        "The resumed tower must separate all three fractions; " + cold.describe()))
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 900)
    public static void saturatedFluidOutputsConsumeNothingAndResumeAfterDraining(GameTestHelper helper) {
        var tower = CoalTestRig.buildTower(helper, new BlockPos(2, 5, 2), 1,
                CoalTestRig.HEAT_TIER_TOWER, 2);
        var feed = CoalTestRig.fluid(CoalChemistryMaterials.METHANE_RICH_GAS);
        var methane = CoalTestRig.fluid(com.gregtechceu.gtceu.common.data.GTMaterials.Methane);
        var lpg = CoalTestRig.fluid(com.gregtechceu.gtceu.common.data.GTMaterials.LPG);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(tower.machine().isFormed(),
                        "The draining tower must form; " + tower.describe()))
                .thenExecute(() -> {
                    tower.fixtureHeat(CoalTestRig.TOWER_FIXTURE_HEAT, 598);
                    for (var hatch : tower.fluidOuts()) {
                        int capacity = hatch.tank.getTankCapacity(0);
                        helper.assertTrue(hatch.tank.fillInternal(
                                        new FluidStack(CoalTestRig.fluid(
                                                com.gregtechceu.gtceu.common.data.GTMaterials.Water),
                                                capacity),
                                        net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE) ==
                                        capacity,
                                "The tower output hatch must be saturated for the blocked case");
                    }
                    tower.fillFluid(new FluidStack(feed, 1000));
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertFalse(tower.logic().isActive(),
                            "A saturated tower must not start; " + tower.describe());
                    helper.assertTrue(tower.inputFluidAmount(new FluidStack(feed, 1)) == 1000,
                            "A saturated tower must not consume its gas; " + tower.describe());
                    helper.assertTrue(tower.machine().getHeatStored() == CoalTestRig.TOWER_FIXTURE_HEAT,
                            "A saturated tower must not consume HU; " + tower.describe());
                    helper.assertTrue(tower.outputFluidAmount(new FluidStack(methane, 1)) == 0 &&
                                    tower.outputFluidAmount(new FluidStack(lpg, 1)) == 0,
                            "A saturated tower must not void a fraction; " + tower.describe());
                    for (var hatch : tower.fluidOuts()) {
                        CoalTestRig.drain(hatch);
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        tower.outputFluidAmount(new FluidStack(methane, 1)) == 700 &&
                                tower.outputFluidAmount(new FluidStack(lpg, 1)) == 300,
                        "Draining the tanks must resume and retain both fractions; " + tower.describe()))
                .thenExecute(() -> helper.assertTrue(
                        tower.machine().getHeatStored() == CoalTestRig.TOWER_FIXTURE_HEAT - 40L * 25L,
                        "The 40-tick fractionation must consume exactly 1000 HU, stored " +
                                tower.machine().getHeatStored() + "; " + tower.describe()))
                .thenSucceed();
    }

    private static String blockPath(GameTestHelper helper, BlockPos relative) {
        var block = helper.getLevel().getBlockState(helper.absolutePos(relative)).getBlock();
        var key = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(block);
        return key == null ? "unknown" : key.getPath();
    }

    /** Test-body position of a stored blueprint cell (GameTest stores y one lower). */
    private static BlockPos template(int x, int y, int z) {
        return new BlockPos(x, y + 1, z);
    }
}
