package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.data.worldgen.bedrockfluid.BedrockFluidVeinSavedData;
import com.gregtechceu.gtceu.api.data.worldgen.bedrockfluid.FluidVeinWorldEntry;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IVoidable.VoidingMode;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTBedrockFluids;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.config.ConfigHolder;
import dev.stellarquantum.steam.CoalCombustorMachine;
import dev.stellarquantum.steam.HeatFluidDrillMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.HeatRadiatorMachine;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.gametest.HeatUtilityTestRig.DrillLedger;
import dev.stellarquantum.steam.gametest.HeatUtilityTestRig.DrillRig;
import dev.stellarquantum.steam.gametest.HeatUtilityTestRig.RadiatorLedger;
import dev.stellarquantum.steam.gametest.HeatUtilityTestRig.RadiatorRig;
import dev.stellarquantum.steam.heat.HeatContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Gameplay-level tests of the two final thermal utilities: the heat radiator and the heat fluid
 * drill.
 *
 * <p>Every positive structure is the shipped production blueprint placed through the real
 * structure manager. The radiator cases cover the minimal 3x3x1 plane and the shipped 7x5 plane
 * (area 15); the drill cases use the source giant 15x16x15 production blueprint. The drill vein is
 * always a controlled entry of the real {@link BedrockFluidVeinSavedData} map for the controller
 * chunk, installed before the controller can tick; no fake yield, no randomness and no global
 * config is used. Heat for the ledger cases is written into the real LV (or MV) heat input hatch
 * after formation; the natural-chain case never writes HU or temperature and instead preheats a
 * real one-block lead coal combustor whose ordinary upward output feeds a down-facing adapter
 * hatch on a source casing cell of the unchanged production blueprint.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeatUtilityGameTests {

    private HeatUtilityGameTests() {}

    // ---------------------------------------------------------------------------------------------
    // 1. Minimal radiator blueprint
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 600)
    public static void shippedRadiatorBlueprintFormsWithExactAreaAndRejectsWrongCellsAndPorts(
            GameTestHelper helper) {
        RadiatorRig rig = HeatUtilityTestRig.placeRadiator(helper, new BlockPos(2, 5, 2));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the shipped 3x3x1 radiator; " + rig.describe()))
                .thenExecute(() -> {
                    HeatRadiatorMachine machine = rig.machine();
                    helper.assertTrue(HeatUtilityTestRig.id(HeatUtilityTestRig.RADIATOR_BLUEPRINT)
                                    .equals(machine.getDefinition().getId()),
                            "The blueprint must expose the registered heat_radiator, found " +
                                    machine.getDefinition().getId());
                    helper.assertTrue(machine.getRadius() == 1 && machine.getBodyHeight() == 1,
                            "The minimal plane must be radius 1 / body height 1, found " +
                                    machine.getRadius() + "/" + machine.getBodyHeight());
                    helper.assertTrue(machine.getStructureWidth() == 3 &&
                                    machine.getStructureHeight() == 3 && machine.getArea() == 1,
                            "The minimal plan must be 3 wide x 3 tall with radiating area 1, found " +
                                    machine.getStructureWidth() + "x" + machine.getStructureHeight() +
                                    " area " + machine.getArea());
                    assertRadiatorAbilities(helper, rig, 1);

                    // The source interior cell must be the real serpentine casing.
                    helper.assertTrue(helper.getBlockState(
                                    rig.origin.offset(HeatUtilityTestRig.RADIATOR_SERPENTINE))
                                    .is(HeatUtilityTestRig.serpentine()),
                            "The radiator interior must be the real basic serpentine block");
                    helper.setBlock(rig.origin.offset(HeatUtilityTestRig.RADIATOR_SERPENTINE),
                            HeatUtilityTestRig.solidCasing().defaultBlockState());
                    helper.assertFalse(rig.patternValid(),
                            "Steel solid casing in the serpentine interior must be rejected");
                    helper.setBlock(rig.origin.offset(HeatUtilityTestRig.RADIATOR_SERPENTINE),
                            HeatUtilityTestRig.serpentine().defaultBlockState());
                    helper.assertTrue(rig.patternValid(),
                            "Restoring the serpentine interior must make the pattern valid; " + rig.describe());

                    // A broken steel border must fail and restoring it must repair the plane.
                    helper.setBlock(rig.origin.offset(HeatUtilityTestRig.RADIATOR_BORDER),
                            HeatUtilityTestRig.serpentine().defaultBlockState());
                    helper.assertFalse(rig.patternValid(),
                            "Serpentine in the steel border must be rejected");
                    helper.setBlock(rig.origin.offset(HeatUtilityTestRig.RADIATOR_BORDER),
                            HeatUtilityTestRig.solidCasing().defaultBlockState());
                    helper.assertTrue(rig.patternValid(),
                            "Restoring the steel border must make the pattern valid; " + rig.describe());

                    // The source needs at least one heat input, one fluid import and one fluid export.
                    BlockPos heat = rig.origin.offset(HeatUtilityTestRig.RADIATOR_HEAT);
                    helper.setBlock(heat, HeatUtilityTestRig.solidCasing().defaultBlockState());
                    helper.assertFalse(rig.patternValid(),
                            "A radiator without a heat input hatch must not form");
                    helper.setBlock(heat, HeatUtilityTestRig.facingState(
                            ThermalMachines.HEAT_INPUT_HATCH[GTValues.LV].getBlock(), Direction.NORTH));
                    helper.assertTrue(rig.patternValid(),
                            "Restoring the heat input hatch must repair the radiator; " + rig.describe());

                    BlockPos fluidIn = rig.origin.offset(HeatUtilityTestRig.RADIATOR_FLUID_IN);
                    helper.setBlock(fluidIn, HeatUtilityTestRig.solidCasing().defaultBlockState());
                    helper.assertFalse(rig.patternValid(),
                            "A radiator without the source fluid import hatch must not form");
                    helper.setBlock(fluidIn, HeatUtilityTestRig.facingState(
                            GTMachines.FLUID_IMPORT_HATCH[GTValues.LV].getBlock(), Direction.NORTH));

                    BlockPos fluidOut = rig.origin.offset(HeatUtilityTestRig.RADIATOR_FLUID_OUT);
                    helper.setBlock(fluidOut, HeatUtilityTestRig.solidCasing().defaultBlockState());
                    helper.assertFalse(rig.patternValid(),
                            "A radiator without the source fluid export hatch must not form");
                    helper.setBlock(fluidOut, HeatUtilityTestRig.facingState(
                            GTMachines.FLUID_EXPORT_HATCH[GTValues.LV].getBlock(), Direction.NORTH));
                    helper.assertTrue(rig.patternValid(),
                            "Restoring both source fluid hatches must repair the radiator; " +
                                    rig.describe());

                    // The source top/bottom rows only take casing or heat.
                    helper.setBlock(rig.origin.offset(HeatUtilityTestRig.RADIATOR_TOP),
                            HeatUtilityTestRig.facingState(
                                    GTMachines.FLUID_IMPORT_HATCH[GTValues.LV].getBlock(),
                                    Direction.NORTH));
                    helper.assertFalse(rig.patternValid(),
                            "A fluid hatch in the top heat row must be rejected");
                    helper.setBlock(rig.origin.offset(HeatUtilityTestRig.RADIATOR_TOP),
                            HeatUtilityTestRig.solidCasing().defaultBlockState());
                    helper.assertTrue(rig.patternValid(),
                            "Restoring the top steel casing must repair the radiator");

                    // The source has no energy hatch: an EU hatch is not a radiator cell.
                    helper.setBlock(rig.origin.offset(HeatUtilityTestRig.RADIATOR_BORDER),
                            HeatUtilityTestRig.facingState(
                                    GTMachines.ENERGY_INPUT_HATCH[GTValues.LV].getBlock(),
                                    Direction.NORTH));
                    helper.assertFalse(rig.patternValid(),
                            "An EU energy hatch must not be accepted in the steel border");
                    helper.setBlock(rig.origin.offset(HeatUtilityTestRig.RADIATOR_BORDER),
                            HeatUtilityTestRig.solidCasing().defaultBlockState());
                    helper.assertTrue(rig.patternValid(),
                            "Restoring the steel border casing must repair the radiator");
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 2. Giant drill production blueprint
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 900)
    public static void shippedDrillProductionBlueprintFormsWithExactAbilitiesAndAnyCells(
            GameTestHelper helper) {
        DrillRig rig = HeatUtilityTestRig.placeDrill(helper, new BlockPos(2, 0, 2));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the shipped 15x16x15 heat fluid drill; " + rig.describe()))
                .thenExecute(() -> {
                    HeatFluidDrillMachine machine = rig.machine();
                    helper.assertTrue(HeatUtilityTestRig.id(HeatUtilityTestRig.DRILL_BLUEPRINT)
                                    .equals(machine.getDefinition().getId()),
                            "The blueprint must expose the registered heat_fluid_drill, found " +
                                    machine.getDefinition().getId());
                    helper.assertTrue(HeatUtilityTestRig.templateSize(helper,
                                    HeatUtilityTestRig.DRILL_BLUEPRINT).equals(HeatUtilityTestRig.DRILL_SIZE),
                            "The shipped drill template must stay 15x16x15");
                    helper.assertTrue(machine.getStructureWidth() == 15 &&
                                    machine.getStructureHeight() == 16 &&
                                    machine.getStructureDepth() == 15,
                            "The drill getters must expose the source 15x16x15 footprint, found " +
                                    machine.getStructureWidth() + "x" + machine.getStructureHeight() +
                                    "x" + machine.getStructureDepth());
                    helper.assertTrue(machine.getMaxProgress() == 20,
                            "The source drill must take 20 ticks per operation, found " +
                                    machine.getMaxProgress());
                    assertDrillAbilities(helper, rig);
                    helper.assertTrue(rig.heat().getHeatCapacity() == HeatHatchMachine.capacityForTier(GTValues.LV),
                            "The pure blueprint must keep its shipped LV heat input hatch, found " +
                                    rig.heat().getHeatCapacity() + " HU capacity");

                    // The source F/P/G cells are the real source blocks, and wrong blocks fail.
                    BlockPos frame = rig.origin.offset(HeatUtilityTestRig.DRILL_FRAME);
                    helper.assertTrue(helper.getBlockState(frame).is(HeatUtilityTestRig.steelFrame()),
                            "The source back slice must use steel frames at " + HeatUtilityTestRig.DRILL_FRAME);
                    helper.setBlock(frame, HeatUtilityTestRig.solidCasing().defaultBlockState());
                    helper.assertFalse(rig.patternValid(),
                            "Steel solid casing in the source frame cells must be rejected");
                    helper.setBlock(frame, HeatUtilityTestRig.steelFrame().defaultBlockState());
                    helper.assertTrue(rig.patternValid(),
                            "Restoring the steel frame must repair the drill; " + rig.describe());

                    BlockPos pipe = rig.origin.offset(HeatUtilityTestRig.DRILL_PIPE);
                    helper.assertTrue(helper.getBlockState(pipe).is(HeatUtilityTestRig.pipeCasing()),
                            "The source drill must use steel pipe casing at " + HeatUtilityTestRig.DRILL_PIPE);
                    helper.setBlock(pipe, HeatUtilityTestRig.solidCasing().defaultBlockState());
                    helper.assertFalse(rig.patternValid(),
                            "Steel solid casing in the source pipe cells must be rejected");
                    helper.setBlock(pipe, HeatUtilityTestRig.pipeCasing().defaultBlockState());
                    helper.assertTrue(rig.patternValid(), "Restoring the steel pipe must repair the drill");

                    BlockPos grate = rig.origin.offset(HeatUtilityTestRig.DRILL_GRATE);
                    helper.assertTrue(helper.getBlockState(grate).is(HeatUtilityTestRig.grateCasing()),
                            "The source drill must use grate casing at " + HeatUtilityTestRig.DRILL_GRATE);
                    helper.setBlock(grate, HeatUtilityTestRig.solidCasing().defaultBlockState());
                    helper.assertFalse(rig.patternValid(),
                            "Steel solid casing in the source grate cells must be rejected");
                    helper.setBlock(grate, HeatUtilityTestRig.grateCasing().defaultBlockState());
                    helper.assertTrue(rig.patternValid(), "Restoring the grate casing must repair the drill");

                    // A missing required port is never a false positive.
                    BlockPos heat = rig.origin.offset(HeatUtilityTestRig.DRILL_HEAT);
                    helper.setBlock(heat, HeatUtilityTestRig.solidCasing().defaultBlockState());
                    helper.assertFalse(rig.patternValid(),
                            "A drill without its heat input hatch must not form");
                    helper.setBlock(heat, HeatUtilityTestRig.facingState(
                            ThermalMachines.HEAT_INPUT_HATCH[GTValues.LV].getBlock(), Direction.WEST));
                    helper.assertTrue(rig.patternValid(),
                            "Restoring the west-facing heat input hatch must repair the drill");

                    BlockPos output = rig.origin.offset(HeatUtilityTestRig.DRILL_OUTPUT);
                    helper.setBlock(output, HeatUtilityTestRig.solidCasing().defaultBlockState());
                    helper.assertFalse(rig.patternValid(),
                            "A drill without a fluid export hatch must not form");
                    helper.setBlock(output, HeatUtilityTestRig.facingState(
                            GTMachines.FLUID_EXPORT_HATCH[GTValues.LV].getBlock(), Direction.EAST));
                    helper.assertTrue(rig.patternValid(),
                            "Restoring the east-facing fluid export hatch must repair the drill");

                    // The source casing accepts exactly one heat input.
                    BlockPos secondHeat = rig.origin.offset(HeatUtilityTestRig.DRILL_SECOND_HEAT);
                    helper.setBlock(secondHeat, HeatUtilityTestRig.facingState(
                            ThermalMachines.HEAT_INPUT_HATCH[GTValues.LV].getBlock(), Direction.NORTH));
                    helper.assertFalse(rig.patternValid(),
                            "A second heat input hatch must be rejected by the exact-one source law");
                    helper.setBlock(secondHeat, HeatUtilityTestRig.solidCasing().defaultBlockState());

                    // The source has no energy input; an EU hatch is not a drill casing cell.
                    BlockPos energy = rig.origin.offset(HeatUtilityTestRig.DRILL_ENERGY);
                    helper.setBlock(energy, HeatUtilityTestRig.facingState(
                            GTMachines.ENERGY_INPUT_HATCH[GTValues.LV].getBlock(), Direction.NORTH));
                    helper.assertFalse(rig.patternValid(),
                            "An EU energy hatch must not be accepted as a drill casing");
                    helper.setBlock(energy, HeatUtilityTestRig.solidCasing().defaultBlockState());
                    helper.assertTrue(rig.patternValid(),
                            "Restoring every source casing must repair the drill; " + rig.describe());

                    // Source spaces are any(): both air and an arbitrary solid are accepted.
                    BlockPos any = rig.origin.offset(HeatUtilityTestRig.DRILL_ANY);
                    helper.assertTrue(helper.getBlockState(any).isAir(),
                            "The source any() cell at " + HeatUtilityTestRig.DRILL_ANY +
                                    " must ship as air");
                    helper.setBlock(any, Blocks.STONE.defaultBlockState());
                    helper.assertTrue(rig.patternValid(),
                            "A source any() cell must accept an arbitrary solid block");
                    helper.setBlock(any, Blocks.AIR.defaultBlockState());
                    helper.assertTrue(rig.patternValid(),
                            "A source any() cell must accept air again");
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 3. Variable radiator: shipped 7x5 production plane and out-of-range planes
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 900)
    public static void largeRadiatorValidatesAreaFifteenAndOutOfRangePlanesNeverForm(
            GameTestHelper helper) {
        RadiatorRig large = HeatUtilityTestRig.placeLargeRadiator(helper, new BlockPos(2, 3, 2));
        BlockPos outOfRangePlane = new BlockPos(2, 9, 20);
        BlockPos tallPlane = new BlockPos(20, 0, 20);
        buildRadiusSixPlane(helper, outOfRangePlane);
        buildBodySixteenPlane(helper, tallPlane, Direction.NORTH);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(large.machine().isFormed(),
                        "Waiting for the shipped 7x5 radiator; " + large.describe()))
                .thenExecute(() -> {
                    HeatRadiatorMachine machine = large.machine();
                    helper.assertTrue(machine.getRadius() == 3 && machine.getBodyHeight() == 3,
                            "The shipped large plane must be radius 3 / body height 3, found " +
                                    machine.getRadius() + "/" + machine.getBodyHeight());
                    helper.assertTrue(machine.getStructureWidth() == 7 &&
                                    machine.getStructureHeight() == 5 && machine.getArea() == 15,
                            "The shipped large plane must be 7 wide x 5 tall with radiating area 15, " +
                                    "found " + machine.getStructureWidth() + "x" +
                                    machine.getStructureHeight() + " area " + machine.getArea());
                    assertRadiatorAbilities(helper, large, 1);

                    helper.assertTrue(helper.getBlockState(
                                    large.origin.offset(HeatUtilityTestRig.RADIATOR_LARGE_SERPENTINE))
                                    .is(HeatUtilityTestRig.serpentine()),
                            "The large radiator interior must be the real serpentine block");
                    helper.setBlock(large.origin.offset(HeatUtilityTestRig.RADIATOR_LARGE_SERPENTINE),
                            HeatUtilityTestRig.solidCasing().defaultBlockState());
                    helper.assertFalse(large.patternValid(),
                            "A non-serpentine interior cell must break the large radiator");
                    helper.setBlock(large.origin.offset(HeatUtilityTestRig.RADIATOR_LARGE_SERPENTINE),
                            HeatUtilityTestRig.serpentine().defaultBlockState());
                    helper.assertTrue(large.patternValid(),
                            "Restoring the large serpentine interior must repair the plane");

                    helper.setBlock(large.origin.offset(HeatUtilityTestRig.RADIATOR_LARGE_BORDER),
                            Blocks.AIR.defaultBlockState());
                    helper.assertFalse(large.patternValid(),
                            "A missing steel border cell must break the large radiator");
                    helper.setBlock(large.origin.offset(HeatUtilityTestRig.RADIATOR_LARGE_BORDER),
                            HeatUtilityTestRig.solidCasing().defaultBlockState());
                    helper.assertTrue(large.patternValid(),
                            "Restoring the large steel border must repair the plane; " + large.describe());

                    // The body side cells take casing or fluid hatches, never a heat input.
                    helper.setBlock(large.origin.offset(HeatUtilityTestRig.RADIATOR_LARGE_BORDER),
                            HeatUtilityTestRig.facingState(
                                    ThermalMachines.HEAT_INPUT_HATCH[GTValues.LV].getBlock(),
                                    Direction.NORTH));
                    helper.assertFalse(large.patternValid(),
                            "A heat hatch in a body side fluid cell must be rejected");
                    helper.setBlock(large.origin.offset(HeatUtilityTestRig.RADIATOR_LARGE_BORDER),
                            HeatUtilityTestRig.solidCasing().defaultBlockState());
                    helper.assertTrue(large.patternValid(),
                            "Restoring the large body side casing must repair the plane");
                })
                // The radius-6 and body-height-16 plans are outside the source 1..5 / 1..15 range.
                .thenIdle(30)
                .thenExecute(() -> {
                    HeatRadiatorMachine wide = CoalTestRig.machine(helper,
                            outOfRangePlane.offset(6, 0, 0), HeatRadiatorMachine.class,
                            "out-of-range wide radiator");
                    helper.assertFalse(wide.isFormed(),
                            "A radius-6 plane is outside the source range and must never form");
                    helper.assertTrue(wide.getRadius() == 0 && wide.getArea() == 0,
                            "An out-of-range plane must not publish detected dimensions, found radius " +
                                    wide.getRadius() + " area " + wide.getArea());

                    HeatRadiatorMachine tall = CoalTestRig.machine(helper,
                            tallPlane.offset(1, 0, 0), HeatRadiatorMachine.class,
                            "out-of-range tall radiator");
                    helper.assertFalse(tall.isFormed(),
                            "A body-height-16 plane is outside the source range and must never form");
                    helper.assertTrue(tall.getBodyHeight() == 0 && tall.getArea() == 0,
                            "An out-of-range tall plane must not publish detected dimensions, found body " +
                                    tall.getBodyHeight() + " area " + tall.getArea());
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 4. Radiator tick law: first non-empty container, clamped, area * 8 per tick
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 600)
    public static void radiatorDrainsOnlyTheFirstNonEmptyContainerByAreaTimesEight(
            GameTestHelper helper) {
        BlockPos origin = new BlockPos(2, 3, 2);
        RadiatorRig rig = HeatUtilityTestRig.placeRadiator(helper, origin);
        // The source top row is casing or heat input; add the second source-allowed heat port.
        helper.setBlock(origin.offset(HeatUtilityTestRig.RADIATOR_TOP),
                HeatUtilityTestRig.facingState(
                        ThermalMachines.HEAT_INPUT_HATCH[GTValues.LV].getBlock(), Direction.NORTH));
        RadiatorRig large = HeatUtilityTestRig.placeLargeRadiator(helper, new BlockPos(12, 3, 2));
        RadiatorLedger ledger = new RadiatorLedger(2);
        RadiatorLedger largeLedger = new RadiatorLedger(1);
        GameTestSequence sequence = helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.machine().isFormed() && large.machine().isFormed(),
                        "Waiting for both radiator fixtures; " + rig.describe() + "; " + large.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.containers().size() == 2,
                            "Two source-allowed heat ports must give the default radiator two real " +
                                    "containers, found " + rig.containers().size());
                    List<HeatContainer> containers = rig.containers();
                    // The bank order is the real part order, never an assumed world side.
                    setContainer(containers.get(0), 5L, HeatUtilityTestRig.ROOM_TEMPERATURE);
                    setContainer(containers.get(1), 100L, HeatUtilityTestRig.ROOM_TEMPERATURE);
                    ledger.prepend(containers);

                    helper.assertTrue(large.containers().size() == 1,
                            "The shipped large blueprint must pool exactly its one heat input hatch");
                    setContainer(large.containers().get(0), 1000L, HeatUtilityTestRig.ROOM_TEMPERATURE);
                    largeLedger.prepend(large.containers());
                });
        // Both planes start draining on the same tick, so both ledgers must sample from tick 1.
        // Sampling the 7x5 plane only after the 3x3 plane's thirty ticks would miss its whole drain.
        recordTicks(sequence, 30, () -> {
            ledger.sample(rig);
            largeLedger.sample(large);
        });
        sequence.thenExecute(() -> {
            helper.assertTrue(ledger.samples() >= 20,
                    "The default radiator ledger must observe at least twenty ticks, found " +
                            ledger.samples());
            // First productive tick: the first container is clamped to its whole 5 HU, the second
            // source-allowed port is untouched.
            helper.assertTrue(ledger.drop(1, 0) == 5L,
                    "The first non-empty container must be clamped to its whole 5 HU, saw drop " +
                            ledger.drop(1, 0));
            helper.assertTrue(ledger.stored.get(1)[1] == 100L,
                    "The second heat container must be untouched while the first is non-empty, found " +
                            ledger.stored.get(1)[1]);
            // Next productive tick: only the second container is drained, by area * 8 = 8.
            helper.assertTrue(ledger.drop(2, 1) == 8L,
                    "The second container must lose exactly area * 8 = 8 HU on the next tick, saw drop " +
                            ledger.drop(2, 1));
            helper.assertTrue(ledger.stored.get(2)[0] == 0L,
                    "The emptied first container must not be drained again");
            long total = 0L;
            for (int sample = 1; sample < ledger.samples(); sample++) {
                for (int container = 0; container < 2; container++) {
                    long drop = ledger.drop(sample, container);
                    helper.assertTrue(drop >= 0L && drop <= 8L,
                            "Every default-radiator tick may drain at most 8 HU from a container, saw " +
                                    drop + " at sample " + sample + " container " + container);
                    total += drop;
                }
                helper.assertTrue(ledger.temperatures.get(sample)[0] ==
                                HeatUtilityTestRig.ROOM_TEMPERATURE &&
                                ledger.temperatures.get(sample)[1] ==
                                        HeatUtilityTestRig.ROOM_TEMPERATURE,
                        "The radiator must never change the container temperature directly");
            }
            helper.assertTrue(total == 105L,
                    "The default radiator must radiate exactly 5 + 100 = 105 HU in total, saw " + total);
            int last = ledger.samples() - 1;
            helper.assertTrue(ledger.stored.get(last)[0] == 0L && ledger.stored.get(last)[1] == 0L,
                    "Both containers must end empty, found " + ledger.stored.get(last)[0] + "/" +
                            ledger.stored.get(last)[1]);

            // Area 15: exactly 120 HU per tick until the container clamps.
            long largeTotal = largeLedger.totalDrop(0);
            helper.assertTrue(largeLedger.drop(1, 0) == 120L,
                    "The 7x5 radiator must radiate exactly area * 8 = 120 HU on its first tick, saw " +
                            largeLedger.drop(1, 0));
            int clamped = 0;
            for (int sample = 1; sample < largeLedger.samples(); sample++) {
                long drop = largeLedger.drop(sample, 0);
                helper.assertTrue(drop >= 0L && drop <= 120L,
                        "The 7x5 radiator may drain at most 120 HU per tick, saw " + drop);
                if (drop == 40L) clamped++;
                helper.assertTrue(largeLedger.temperatures.get(sample)[0] ==
                                HeatUtilityTestRig.ROOM_TEMPERATURE,
                        "The 7x5 radiator must never change the container temperature directly");
            }
            helper.assertTrue(largeTotal == 1000L,
                    "The 7x5 radiator must radiate its whole 1000 HU fixture, saw " + largeTotal);
            helper.assertTrue(clamped == 1,
                    "The 7x5 fixture must end with exactly one clamped 40 HU drain, found " + clamped);
            helper.assertTrue(large.containers().get(0).getHeatStored() == 0L,
                    "The 7x5 radiator must end empty");
        }).thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 5. Drill strict heat law
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 400)
    public static void drillStrictHeatConsumesExactlyThirtyTwoPerTickAndOneOperation(
            GameTestHelper helper) {
        DrillRig rig = HeatUtilityTestRig.placeDrill(helper, new BlockPos(2, 0, 2));
        HeatUtilityTestRig.VeinFixture vein = rig.vein();
        vein.installOil(HeatUtilityTestRig.OIL_FIXTURE_YIELD, HeatUtilityTestRig.OIL_FIXTURE_OPERATIONS);
        Fluid oil = GTMaterials.Oil.getFluid();
        DrillLedger belowThreshold = new DrillLedger();
        DrillLedger oneOperation = new DrillLedger();
        GameTestSequence sequence = helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the drill fixture; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertFalse(ConfigHolder.INSTANCE.worldgen.oreVeins.infiniteBedrockOresFluids,
                            "The drill test needs the finite bedrock-fluid config (default false)");
                    setContainer(rig.heat(), 32L, HeatUtilityTestRig.ROOM_TEMPERATURE);
                    belowThreshold.sample(rig, oil);
                });
        recordTicks(sequence, 40, () -> belowThreshold.sample(rig, oil));
        sequence.thenExecute(() -> {
            // Strict source condition: exactly 32 HU cannot run.
            helper.assertTrue(rig.machine().getProgressTime() == 0,
                    "Exactly 32 HU must not advance the drill, progress is " +
                            rig.machine().getProgressTime() + "; " + rig.describe());
            helper.assertTrue(rig.outputAmount(oil) == 0,
                    "Exactly 32 HU must produce no fluid, found " + rig.outputAmount(oil) + " mB");
            helper.assertTrue(rig.operationsRemaining() == HeatUtilityTestRig.OIL_FIXTURE_OPERATIONS,
                    "Exactly 32 HU must not deplete the vein, operations " + rig.operationsRemaining());
            helper.assertTrue(belowThreshold.totalHeatDrop() == 0L &&
                            belowThreshold.heatDropEvents() == 0 &&
                            belowThreshold.progressIncrements() == 0 &&
                            belowThreshold.outputIncreases() == 0 &&
                            belowThreshold.operationDrops() == 0,
                    "Exactly 32 HU must consume nothing and produce nothing over forty ticks; " +
                            rig.describe());

            // 641 HU is enough for exactly one operation: 20 working ticks x 32 HU.
            setContainer(rig.heat(), 641L, HeatUtilityTestRig.ROOM_TEMPERATURE);
            oneOperation.sample(rig, oil);
        });
        recordTicks(sequence, 60, () -> oneOperation.sample(rig, oil));
        sequence.thenExecute(() -> {
            helper.assertTrue(oneOperation.progressIncrements() == 20,
                    "One operation must advance exactly twenty working ticks, saw " +
                            oneOperation.progressIncrements());
            helper.assertTrue(oneOperation.completions() == 1,
                    "641 HU must complete exactly one operation, saw " +
                            oneOperation.completions() + " completions");
            helper.assertTrue(oneOperation.heatDropEvents() == 20,
                    "The drill must consume heat on exactly twenty ticks, saw " +
                            oneOperation.heatDropEvents());
            helper.assertTrue(oneOperation.totalHeatDrop() == 640L,
                    "One operation must consume exactly 640 HU, saw " +
                            oneOperation.totalHeatDrop());
            for (int sample = 1; sample < oneOperation.samples(); sample++) {
                long drop = oneOperation.heat.get(sample - 1) - oneOperation.heat.get(sample);
                helper.assertTrue(drop == 0L || drop == 32L,
                        "A working drill tick must consume exactly 32 HU, saw " + drop);
            }
            helper.assertTrue(oneOperation.operationDrops() == 1,
                    "The vein must be depleted exactly once, saw " +
                            oneOperation.operationDrops());
            helper.assertTrue(oneOperation.outputIncreases() == 1,
                    "The output must be filled exactly once, saw " +
                            oneOperation.outputIncreases());
            helper.assertTrue(rig.heat().getHeatStored() == 1L,
                    "641 - 640 must leave exactly 1 HU, found " + rig.heat().getHeatStored());
            helper.assertTrue(rig.machine().getProgressTime() == 0,
                    "The completed operation must reset the progress to zero, found " +
                            rig.machine().getProgressTime());
            helper.assertTrue(rig.outputAmount(oil) == 200,
                    "The controlled 200 mB OIL yield must land once in the real output hatch, found " +
                            rig.outputAmount(oil) + " mB");
            helper.assertTrue(rig.operationsRemaining() == HeatUtilityTestRig.OIL_FIXTURE_OPERATIONS - 1,
                    "The completed operation must deplete exactly one operation, remaining " +
                            rig.operationsRemaining());
            helper.assertTrue(rig.heat().getTemperature() == HeatUtilityTestRig.ROOM_TEMPERATURE,
                    "The source drill has no temperature threshold and must work at 293 K, found " +
                            rig.heat().getTemperature() + " K");
            // 1 HU is below the strict 32 HU condition and must never start an extra operation.
            helper.assertTrue(rig.machine().getProgressTime() == 0 && rig.outputAmount(oil) == 200 &&
                            rig.operationsRemaining() == HeatUtilityTestRig.OIL_FIXTURE_OPERATIONS - 1,
                    "The leftover 1 HU must not start any further operation; " + rig.describe());
            vein.restore();
        }).thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 6. Remaining-operations yield, depletion and temperature independence
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 1200)
    public static void drillYieldTracksRemainingOperationsExactlyAndIgnoresTemperature(
            GameTestHelper helper) {
        DrillRig rig = HeatUtilityTestRig.placeDrill(helper, new BlockPos(2, 0, 2));
        HeatUtilityTestRig.VeinFixture vein = rig.vein();
        vein.installOil(HeatUtilityTestRig.OIL_FIXTURE_YIELD, HeatUtilityTestRig.OIL_FIXTURE_OPERATIONS);
        // The 873 K comparison needs an MV hatch: the LV hatch maximum is 673 K.
        helper.setBlock(rig.origin.offset(HeatUtilityTestRig.DRILL_HEAT),
                HeatUtilityTestRig.facingState(
                        ThermalMachines.HEAT_INPUT_HATCH[GTValues.MV].getBlock(), Direction.WEST));
        Fluid oil = GTMaterials.Oil.getFluid();
        // No further sequence steps are appended here, so the terminal thenSucceed() can end the
        // chain directly (it returns void and must not be assigned to a GameTestSequence).
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the MV heat drill fixture; " + rig.describe()))
                // 100000 remaining => 200 mB for one operation.
                .thenExecute(() -> {
                    helper.assertTrue(rig.heat().getHeatCapacity() ==
                                    HeatHatchMachine.capacityForTier(GTValues.MV),
                            "The 873 K comparison needs the real MV heat hatch, found " +
                                    rig.heat().getHeatCapacity() + " HU capacity");
                    vein.installOil(HeatUtilityTestRig.OIL_FIXTURE_YIELD,
                            HeatUtilityTestRig.OIL_FIXTURE_OPERATIONS);
                    helper.assertTrue(rig.machine().getFluidToProduce() == 200,
                            "100000 remaining operations must declare the full 200 mB yield, found " +
                                    rig.machine().getFluidToProduce());
                    setContainer(rig.heat(), 641L, HeatUtilityTestRig.ROOM_TEMPERATURE);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.outputAmount(oil) == 200 &&
                                rig.operationsRemaining() == 99_999 &&
                                rig.machine().getProgressTime() == 0,
                        "Waiting for one 200 mB operation at 100000 remaining; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.heat().getHeatStored() == 1L,
                            "One operation at 100000 remaining must cost exactly 640 HU, stored " +
                                    rig.heat().getHeatStored());
                    // 50000 remaining => floor(200 * 50000 / 100000) = 100 mB.
                    vein.installOil(HeatUtilityTestRig.OIL_FIXTURE_YIELD, 50_000);
                    helper.assertTrue(rig.machine().getFluidToProduce() == 100,
                            "50000 remaining operations must declare 100 mB, found " +
                                    rig.machine().getFluidToProduce());
                    setContainer(rig.heat(), 641L, HeatUtilityTestRig.ROOM_TEMPERATURE);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.outputAmount(oil) == 300 &&
                                rig.operationsRemaining() == 49_999 &&
                                rig.machine().getProgressTime() == 0,
                        "Waiting for the 100 mB half-depleted operation; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.heat().getHeatStored() == 1L,
                            "The 100 mB operation must also cost exactly 640 HU, stored " +
                                    rig.heat().getHeatStored());
                    // 0 remaining => the definition depleted yield (25 mB), never zero output.
                    vein.installOil(HeatUtilityTestRig.OIL_FIXTURE_YIELD, 0);
                    helper.assertTrue(rig.machine().getFluidToProduce() ==
                                    GTBedrockFluids.OIL.getDepletedYield(),
                            "A fully depleted vein must declare the definition depleted yield " +
                                    GTBedrockFluids.OIL.getDepletedYield() + " mB, found " +
                                    rig.machine().getFluidToProduce());
                    setContainer(rig.heat(), 641L, HeatUtilityTestRig.ROOM_TEMPERATURE);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.outputAmount(oil) == 325 &&
                                rig.operationsRemaining() == 0 &&
                                rig.machine().getProgressTime() == 0,
                        "Waiting for the depleted-yield operation; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.heat().getHeatStored() == 1L,
                            "The depleted-yield operation must cost exactly 640 HU, stored " +
                                    rig.heat().getHeatStored());
                    // Two operations: 200 mB + floor(200 * 99999 / 100000) = 399 mB total.
                    vein.installOil(HeatUtilityTestRig.OIL_FIXTURE_YIELD,
                            HeatUtilityTestRig.OIL_FIXTURE_OPERATIONS);
                    setContainer(rig.heat(), 1281L, HeatUtilityTestRig.ROOM_TEMPERATURE);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.outputAmount(oil) == 325 + 399 &&
                                rig.operationsRemaining() == 99_998 &&
                                rig.machine().getProgressTime() == 0,
                        "Waiting for two consecutive operations at 1281 HU; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.heat().getHeatStored() == 1L,
                            "Two operations must cost exactly 1280 HU and leave 1 HU, stored " +
                                    rig.heat().getHeatStored());
                    helper.assertTrue(rig.outputAmount(oil) == 724,
                            "Two operations must yield 200 + 199 = 399 mB, total output " +
                                    rig.outputAmount(oil) + " mB");
                    // Temperature never changes the yield or the cost: 873 K is the same batch.
                    vein.installOil(HeatUtilityTestRig.OIL_FIXTURE_YIELD,
                            HeatUtilityTestRig.OIL_FIXTURE_OPERATIONS);
                    setContainer(rig.heat(), 641L, 873);
                    helper.assertTrue(rig.heat().getTemperature() == 873,
                            "The MV fixture must reach exactly 873 K, found " +
                                    rig.heat().getTemperature() + " K");
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.outputAmount(oil) == 924 &&
                                rig.operationsRemaining() == 99_999 &&
                                rig.machine().getProgressTime() == 0,
                        "Waiting for the 873 K operation; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.heat().getHeatStored() == 1L,
                            "The 873 K operation must consume the same 640 HU as 293 K, stored " +
                                    rig.heat().getHeatStored());
                    helper.assertTrue(rig.outputAmount(oil) == 924,
                            "The 873 K operation must yield the same 200 mB, total output " +
                                    rig.outputAmount(oil) + " mB");
                    vein.restore();
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 7. Full/incompatible output, pause, missing output structure
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 1000)
    public static void fullOutputHoldsTheOperationPauseStopsTicksAndMissingPortNeverVoidsOrCrashes(
            GameTestHelper helper) {
        DrillRig rig = HeatUtilityTestRig.placeDrill(helper, new BlockPos(2, 0, 2));
        HeatUtilityTestRig.VeinFixture vein = rig.vein();
        vein.installOil(HeatUtilityTestRig.OIL_FIXTURE_YIELD, HeatUtilityTestRig.OIL_FIXTURE_OPERATIONS);
        Fluid oil = GTMaterials.Oil.getFluid();
        DrillLedger fullOutput = new DrillLedger();
        long[] heatAtPause = { -1L };
        int[] progressAtPause = { -1 };
        int[] outputAtPause = { -1 };
        int[] operationsAtPause = { -1 };
        GameTestSequence sequence = helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the drill fixture; " + rig.describe()))
                .thenExecute(() -> {
                    // Incompatible fluid completely fills the real output hatch (no space for OIL).
                    rig.fillOutputFull(Fluids.WATER);
                    helper.assertTrue(rig.outputAmount(Fluids.WATER) == rig.outputCapacity(),
                            "The output hatch must be completely full of water");
                    setContainer(rig.heat(), 2048L, HeatUtilityTestRig.ROOM_TEMPERATURE);
                    rig.machine().setVoidingMode(VoidingMode.VOID_FLUIDS);
                    helper.assertFalse(rig.machine().canVoidRecipeOutputs(FluidRecipeCapability.CAP),
                            "The drill must never void its fluid outputs, even in VOID_FLUIDS mode");
                    fullOutput.sample(rig, oil);
                });
        recordTicks(sequence, 40, () -> fullOutput.sample(rig, oil));
        sequence.thenExecute(() -> {
            helper.assertTrue(fullOutput.progressIncrements() == 0 &&
                            fullOutput.operationDrops() == 0 &&
                            fullOutput.heatDropEvents() == 0,
                    "A full/incompatible output must hold the operation without HU/progress/depletion; " +
                            rig.describe());
            helper.assertTrue(rig.heat().getHeatStored() == 2048L,
                    "A held operation must consume no HU, stored " + rig.heat().getHeatStored());
            helper.assertTrue(rig.outputAmount(oil) == 0 &&
                            rig.outputAmount(Fluids.WATER) == rig.outputCapacity(),
                    "The incompatible fluid must stay untouched and no oil may be inserted; " +
                            rig.describe());
            helper.assertTrue(rig.machine().isInventoryFull(),
                    "The drill must report a full output while the whole yield cannot fit");
            helper.assertTrue(rig.machine().getProgressTime() == 0 &&
                            rig.operationsRemaining() == HeatUtilityTestRig.OIL_FIXTURE_OPERATIONS,
                    "A held operation must not advance progress or deplete the vein; " + rig.describe());
            // Free the output: the same 641 HU budget then completes exactly one operation.
            rig.drainOutput();
            setContainer(rig.heat(), 641L, HeatUtilityTestRig.ROOM_TEMPERATURE);
        })
                .thenWaitUntil(() -> helper.assertTrue(rig.outputAmount(oil) == 200 &&
                                rig.operationsRemaining() == 99_999,
                        "Waiting for the recovered operation after the output is drained; " +
                                rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.heat().getHeatStored() == 1L,
                            "The recovered operation must cost exactly 640 HU, stored " +
                                    rig.heat().getHeatStored());
                    helper.assertFalse(rig.machine().isInventoryFull(),
                            "A recovered operation must clear the full-output flag");
                    // Start another operation, then pause it in the middle.
                    setContainer(rig.heat(), 641L, HeatUtilityTestRig.ROOM_TEMPERATURE);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().getProgressTime() >= 5,
                        "Waiting for the paused operation to reach progress 5; " + rig.describe()))
                .thenExecute(() -> {
                    rig.machine().setWorkingEnabled(false);
                    heatAtPause[0] = rig.heat().getHeatStored();
                    progressAtPause[0] = rig.machine().getProgressTime();
                    outputAtPause[0] = rig.outputAmount(oil);
                    operationsAtPause[0] = rig.operationsRemaining();
                });
        // Ten quiet ticks: a disabled drill must not touch HU, progress, output or the vein.
        sequence.thenIdle(10);
        sequence.thenExecute(() -> {
            helper.assertTrue(rig.heat().getHeatStored() == heatAtPause[0],
                    "A disabled drill must not consume HU, was " + heatAtPause[0] + " now " +
                            rig.heat().getHeatStored());
            helper.assertTrue(rig.machine().getProgressTime() == progressAtPause[0],
                    "A disabled drill must not advance progress, was " + progressAtPause[0] +
                            " now " + rig.machine().getProgressTime());
            helper.assertTrue(rig.outputAmount(oil) == outputAtPause[0],
                    "A disabled drill must not fill output");
            helper.assertTrue(rig.operationsRemaining() == operationsAtPause[0],
                    "A disabled drill must not deplete the vein");
            helper.assertTrue(rig.machine().getTemperature() == HeatUtilityTestRig.ROOM_TEMPERATURE &&
                            rig.machine().isActive(),
                    "Disabling must keep the collected heat and the active flag intact; " +
                            rig.describe());
            helper.assertFalse(rig.machine().isWorking(),
                    "A disabled drill must not report working");
            rig.machine().setWorkingEnabled(true);
        })
                // 200 mB for the recovered operation plus floor(200 * 99999 / 100000) = 199 mB.
                .thenWaitUntil(() -> helper.assertTrue(rig.outputAmount(oil) == 399 &&
                                rig.operationsRemaining() == 99_998 &&
                                rig.machine().getProgressTime() == 0,
                        "Waiting for the re-enabled drill to finish the paused operation; " +
                                rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.heat().getHeatStored() == 1L,
                            "The resumed operation must consume the same 640 HU, stored " +
                                    rig.heat().getHeatStored());
                    // Break the only output hatch: the structure must unform, and the display must
                    // not read the removed part.
                    helper.setBlock(rig.origin.offset(HeatUtilityTestRig.DRILL_OUTPUT),
                            HeatUtilityTestRig.solidCasing().defaultBlockState());
                })
                .thenWaitUntil(() -> helper.assertFalse(rig.machine().isFormed(),
                        "Breaking the only output hatch must unform the drill; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertFalse(rig.machine().isFormed(),
                            "A drill without its output hatch must stay unformed");
                    List<net.minecraft.network.chat.Component> display = new ArrayList<>();
                    rig.machine().addDisplayText(display);
                    helper.assertFalse(display.isEmpty(),
                            "The drill display must still render without the removed output hatch");
                    helper.assertTrue(rig.machine().getFluidToProduce() == 199,
                            "The yield must still come from the saved-data vein after the port is " +
                                    "removed, found " + rig.machine().getFluidToProduce());
                    helper.assertTrue(rig.machine().getHeatStored() == 0L,
                            "An unformed drill must not keep a stale heat bank");
                    // Restore the port and let the real structure re-form with a fresh bank.
                    helper.setBlock(rig.origin.offset(HeatUtilityTestRig.DRILL_OUTPUT),
                            HeatUtilityTestRig.facingState(
                                    GTMachines.FLUID_EXPORT_HATCH[GTValues.LV].getBlock(),
                                    Direction.EAST));
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed() &&
                                rig.bank().getContainers().size() == 1,
                        "Restoring the output hatch must re-form the drill; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.machine().isFormed() &&
                                    rig.bank().getContainers().size() == 1,
                            "The re-formed drill must pool its real heat input hatch again");
                    vein.restore();
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 8. Managed-field NBT and real saved-data snapshot round trip
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 900)
    public static void managedFieldNbtAndVeinSnapshotRoundTripKeepExactDrillState(
            GameTestHelper helper) {
        DrillRig rig = HeatUtilityTestRig.placeDrill(helper, new BlockPos(2, 0, 2));
        HeatUtilityTestRig.VeinFixture vein = rig.vein();
        vein.installOil(HeatUtilityTestRig.OIL_FIXTURE_YIELD, HeatUtilityTestRig.OIL_FIXTURE_OPERATIONS);
        CompoundTag[] saved = { null };
        BlockPos controller = rig.origin.offset(HeatUtilityTestRig.DRILL_CONTROLLER);
        GameTestSequence sequence = helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the drill fixture; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertFalse(ConfigHolder.INSTANCE.worldgen.oreVeins.infiniteBedrockOresFluids,
                            "The snapshot test needs the finite bedrock-fluid config (default false)");
                    setContainer(rig.heat(), 641L, HeatUtilityTestRig.ROOM_TEMPERATURE);
                });
        // Seven real working ticks => progress 7, then disable in the same tick before the eighth.
        for (int tick = 0; tick < 7; tick++) {
            final int expectedProgress = tick + 1;
            sequence.thenIdle(1).thenExecute(() -> helper.assertTrue(
                    rig.machine().getProgressTime() == expectedProgress,
                    "The drill must advance one progress per working tick; " + rig.describe()));
        }
        sequence.thenExecute(() -> {
            HeatFluidDrillMachine machine = rig.machine();
            machine.setWorkingEnabled(false);
            helper.assertTrue(machine.getProgressTime() == 7,
                    "The persisted state must be captured at progress 7, found " +
                            machine.getProgressTime());
            helper.assertTrue(machine.isActive() && !machine.isInventoryFull(),
                    "Progress 7 must keep the working activity and no full-output flag");
            var blockEntity = helper.getLevel().getBlockEntity(helper.absolutePos(controller));
            helper.assertTrue(blockEntity instanceof IMachineBlockEntity,
                    "Expected the real drill machine block entity at " + controller + ", found " +
                            blockEntity);
            saved[0] = new CompoundTag();
            ((IMachineBlockEntity) blockEntity).saveManagedPersistentData(saved[0], false);
            helper.assertFalse(saved[0].isEmpty(),
                    "The drill controller must persist its managed fields into NBT");

            // The real saved data snapshot must recover the source vein registry id and counters.
            BedrockFluidVeinSavedData data = vein.data();
            CompoundTag snapshot = data.save(new CompoundTag());
            BedrockFluidVeinSavedData restored =
                    new BedrockFluidVeinSavedData(helper.getLevel(), snapshot);
            ChunkPos chunk = new ChunkPos(machine.getChunkX(), machine.getChunkZ());
            helper.assertTrue(chunk.equals(vein.chunk()),
                    "The drill must use the controller chunk key (no /8 vein-square division), " +
                            "expected " + vein.chunk() + " found " + chunk);
            FluidVeinWorldEntry entry = restored.veinFluids.get(chunk);
            helper.assertTrue(entry != null,
                    "The saved-data snapshot must contain the controlled vein entry for " + chunk);
            var oilKey = GTRegistries.BEDROCK_FLUID_DEFINITIONS.getKey(GTBedrockFluids.OIL);
            helper.assertTrue(oilKey != null && oilKey.toString().equals(entry.getVeinId()),
                    "The snapshot must recover the source vein registry id " + oilKey + ", found " +
                            entry.getVeinId());
            helper.assertTrue(entry.getFluidYield() == HeatUtilityTestRig.OIL_FIXTURE_YIELD,
                    "The snapshot must recover the controlled regular yield, found " +
                            entry.getFluidYield());
            helper.assertTrue(entry.getOperationsRemaining() ==
                            HeatUtilityTestRig.OIL_FIXTURE_OPERATIONS,
                    "The snapshot must recover the controlled operation count, found " +
                            entry.getOperationsRemaining());
            helper.assertTrue(vein.fluid() == GTMaterials.Oil.getFluid(),
                    "The installed vein must be the real OIL source fluid");
        })
                .thenExecute(() -> rig.machine().setWorkingEnabled(true))
                .thenIdle(3)
                .thenExecute(() -> {
                    HeatFluidDrillMachine machine = rig.machine();
                    helper.assertTrue(machine.getProgressTime() > 7,
                            "The drill must have moved past progress 7 before the reload, found " +
                                    machine.getProgressTime());
                    machine.setWorkingEnabled(false);
                    var blockEntity = helper.getLevel().getBlockEntity(
                            helper.absolutePos(controller));
                    helper.assertTrue(blockEntity instanceof IMachineBlockEntity,
                            "The drill machine block entity must still exist for the reload");
                    ((IMachineBlockEntity) blockEntity).loadManagedPersistentData(saved[0]);
                    helper.assertTrue(machine.getProgressTime() == 7,
                            "The reloaded managed fields must restore progress 7, found " +
                                    machine.getProgressTime());
                    helper.assertFalse(machine.isWorkingEnabled(),
                            "The reloaded managed fields must restore workingEnabled=false");
                    helper.assertTrue(machine.isActive() && !machine.isInventoryFull(),
                            "The reloaded managed fields must restore active/inventoryFull exactly");
                    helper.assertFalse(machine.isWorking(),
                            "A reloaded disabled drill must not report working");
                    helper.assertTrue(machine.getFluidToProduce() == 200 &&
                                    machine.getDrilledFluid() == GTMaterials.Oil.getFluid(),
                            "The reloaded drill must reacquire the real OIL vein and 200 mB yield");
                    vein.restore();
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 9. Natural real source: preheated lead coal combustor feeds three operations
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 2400)
    public static void naturalLeadCoalSourcePreheatsAndFeedsThreeDrillOperationsWithoutInjection(
            GameTestHelper helper) {
        BlockPos origin = new BlockPos(2, 0, 2);
        // Ordinary coal sources export upwards, so the producer sits in the source any() space
        // directly below the natural adapter hatch cell, not beside the shipped west heat port.
        BlockPos producerPos = origin.offset(7, 1, 6);
        DrillRig[] rig = { null };
        HeatUtilityTestRig.VeinFixture[] vein = { null };
        dev.stellarquantum.steam.HeatSourceMachine[] producer = { null };
        Fluid oil = GTMaterials.Oil.getFluid();
        DrillLedger natural = new DrillLedger();
        boolean[] stopped = { false };
        GameTestSequence sequence = helper.startSequence()
                .thenExecute(() -> {
                    var source = HeatSourceTestSupport.placeSource(helper, producerPos,
                            ThermalMachines.LEAD_COAL_COMBUSTOR, Direction.WEST);
                    producer[0] = source;
                    var coal = (CoalCombustorMachine) source;
                    helper.assertTrue(coal.importItems.insertItem(0, new ItemStack(Items.COAL, 8),
                                    false).isEmpty(),
                            "The real lead coal source must accept its fuel; " +
                                    HeatTestRig.describe(source));
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        producer[0].getHeatContainer().getTemperature() >= 673 &&
                                producer[0].getHeatContainer().getHeatStored() > 0,
                        "Waiting for the isolated lead coal source to preheat to 673 K; " +
                                HeatTestRig.describe(producer[0])))
                .thenExecute(() -> {
                    var source = producer[0];
                    helper.assertTrue(source.getHeatContainer().getTemperature() == 673,
                            "The ordinary lead source must plateau at exactly 673 K, found " +
                                    source.getHeatContainer().getTemperature() + " K");
                    helper.assertTrue(source.getFrontFacing() == Direction.WEST,
                            "The preheated source may face west; its ordinary coal output is " +
                                    "upwards regardless of facing");
                    helper.assertTrue(source.getProfile().outputsUpwards() &&
                                    HeatSourceTestSupport.outputSide(source) == Direction.UP,
                            "The ordinary coal source must export heat through its top face, found " +
                                    HeatSourceTestSupport.outputSide(source));
                    helper.assertTrue(((CoalCombustorMachine) source).isBurning(),
                            "The preheat must come from a real coal burn; " +
                                    HeatTestRig.describe(source));
                    // Only now install the drill. Its blueprint writes no block into the source
                    // any() cell, so the preheated producer must survive the placement. The
                    // adapter moves the heat input to the down-facing cell above the producer
                    // and restores the shipped west port to solid casing, both before formation.
                    rig[0] = HeatUtilityTestRig.placeNaturalDrill(helper, origin);
                    helper.assertTrue(MetaMachine.getMachine(helper.getLevel(),
                                    helper.absolutePos(producerPos)) instanceof CoalCombustorMachine,
                            "The drill placement must not erase the preheated source in the any() cell");
                    helper.assertTrue(producerPos.above().equals(
                                    origin.offset(HeatUtilityTestRig.DRILL_NATURAL_HEAT)),
                            "The natural heat input must sit directly above the upward source");
                    helper.assertTrue(helper.getBlockState(origin.offset(
                                    HeatUtilityTestRig.DRILL_HEAT)).is(HeatUtilityTestRig.solidCasing()),
                            "The shipped west-facing heat port must be restored to solid casing");
                    vein[0] = rig[0].vein();
                    vein[0].installOil(HeatUtilityTestRig.OIL_FIXTURE_YIELD,
                            HeatUtilityTestRig.OIL_FIXTURE_OPERATIONS);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig[0].machine().isFormed(),
                        "Waiting for the fresh drill fed by the real source; " + rig[0].describe()))
                .thenWaitUntil(() -> helper.assertTrue(rig[0].bank().getHeatStored() > 32,
                        "The fresh drill must collect the natural 673 K heat supply; " +
                                rig[0].describe()));
        // Observe every tick until the third operation completes, then freeze the drill.
        for (int tick = 0; tick < 160; tick++) {
            sequence.thenIdle(1).thenExecute(() -> {
                natural.sample(rig[0], oil);
                if (!stopped[0] && rig[0].operationsRemaining() <=
                        HeatUtilityTestRig.OIL_FIXTURE_OPERATIONS - 3) {
                    rig[0].machine().setWorkingEnabled(false);
                    stopped[0] = true;
                }
            });
        }
        sequence.thenExecute(() -> {
            helper.assertTrue(stopped[0],
                    "The natural drill must complete three operations within the observation " +
                            "window; " + rig[0].describe());
            helper.assertTrue(natural.completions() == 3,
                    "Three natural operations must complete, saw " + natural.completions());
            // Each completed operation demanded exactly 20 x 32 = 640 HU of real drill work.
            int increments = natural.progress.get(0);
            int operations = 0;
            for (int sample = 1; sample < natural.samples(); sample++) {
                int previous = natural.progress.get(sample - 1);
                int current = natural.progress.get(sample);
                if (current == previous + 1) increments++;
                if (previous >= 19 && current == 0) {
                    // The completing tick itself advanced 19 -> 20 -> 0, so it is a working tick
                    // that the +1 steps above cannot observe.
                    increments++;
                    helper.assertTrue(increments == 20,
                            "A natural operation must demand exactly twenty 32 HU working ticks, saw " +
                                    increments + " at completion " + (operations + 1));
                    increments = 0;
                    operations++;
                }
            }
            helper.assertTrue(operations == 3,
                    "The natural ledger must contain three complete 640 HU work batches, saw " +
                            operations);
            helper.assertTrue(rig[0].outputAmount(oil) >= 598,
                    "Three operations at 200/199/199 mB must produce at least 598 mB, found " +
                            rig[0].outputAmount(oil) + " mB");
            helper.assertTrue(rig[0].outputAmount(oil) == 598,
                    "The frozen drill must hold exactly the three-operation yield, found " +
                            rig[0].outputAmount(oil) + " mB");
            helper.assertTrue(rig[0].operationsRemaining() == 99_997,
                    "Three operations must deplete exactly three operations, remaining " +
                            rig[0].operationsRemaining());
            helper.assertTrue(rig[0].heat().getTemperature() == 673 &&
                            rig[0].bank().getTemperature() == 673,
                    "The drill must be fed the natural 673 K source heat, no fixture injection; " +
                            rig[0].describe());
            helper.assertTrue(rig[0].bank().getHeatStored() > 0 &&
                            rig[0].bank().getHeatStored() <= rig[0].bank().getHeatCapacity(),
                    "The natural drill bank must keep a real leftover HU amount inside the hatch " +
                            "capacity; " + rig[0].describe());
            var coal = (CoalCombustorMachine) producer[0];
            helper.assertTrue(HeatTestRig.count(coal.importItems, Items.COAL) < 8,
                    "The real source must consume coal while feeding the drill; " +
                            HeatTestRig.describe(producer[0]));
            helper.assertTrue(coal.isBurning(),
                    "The real source must still be burning after three operations; " +
                            HeatTestRig.describe(producer[0]));
            vein[0].restore();
        }).thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // Shared helpers
    // ---------------------------------------------------------------------------------------------

    private static void recordTicks(GameTestSequence sequence, int ticks, Runnable recorder) {
        for (int tick = 0; tick < ticks; tick++) {
            sequence.thenIdle(1).thenExecute(recorder);
        }
    }

    private static void setContainer(HeatContainer container, long heat, int kelvin) {
        container.changeHeat(heat - container.getHeatStored());
        container.setTemperature(kelvin);
    }

    private static void assertRadiatorAbilities(GameTestHelper helper, RadiatorRig rig,
            int expectedHeatPorts) {
        int heat = 0;
        int imports = 0;
        int exports = 0;
        int energy = 0;
        for (var part : rig.machine().getParts()) {
            Block block = part.self().getDefinition().getBlock();
            if (ThermalMachines.INPUT_HEAT.isApplicable(block)) heat++;
            if (PartAbility.IMPORT_FLUIDS.isApplicable(block)) imports++;
            if (PartAbility.EXPORT_FLUIDS.isApplicable(block)) exports++;
            if (PartAbility.INPUT_ENERGY.isApplicable(block) ||
                    PartAbility.OUTPUT_ENERGY.isApplicable(block) ||
                    PartAbility.INPUT_LASER.isApplicable(block) ||
                    PartAbility.OUTPUT_LASER.isApplicable(block)) {
                energy++;
            }
        }
        helper.assertTrue(heat == expectedHeatPorts,
                "The radiator must expose " + expectedHeatPorts + " heat input hatch(es), found " +
                        heat + "; " + rig.describe());
        helper.assertTrue(imports == 1 && exports == 1,
                "The radiator must expose one source fluid import and one export hatch, found " +
                        imports + "/" + exports + "; " + rig.describe());
        helper.assertTrue(energy == 0,
                "The source radiator has no energy hatch, found " + energy + " energy parts");
    }

    private static void assertDrillAbilities(GameTestHelper helper, DrillRig rig) {
        int heat = 0;
        int imports = 0;
        int exports = 0;
        int energy = 0;
        for (var part : rig.machine().getParts()) {
            Block block = part.self().getDefinition().getBlock();
            if (ThermalMachines.INPUT_HEAT.isApplicable(block)) heat++;
            if (PartAbility.IMPORT_FLUIDS.isApplicable(block)) imports++;
            if (PartAbility.EXPORT_FLUIDS.isApplicable(block)) exports++;
            if (PartAbility.INPUT_ENERGY.isApplicable(block) ||
                    PartAbility.OUTPUT_ENERGY.isApplicable(block) ||
                    PartAbility.INPUT_LASER.isApplicable(block) ||
                    PartAbility.OUTPUT_LASER.isApplicable(block)) {
                energy++;
            }
        }
        helper.assertTrue(heat == 1,
                "The source drill has exactly one heat input hatch, found " + heat + "; " +
                        rig.describe());
        helper.assertTrue(imports == 0,
                "The source drill has no fluid import hatch, found " + imports + "; " + rig.describe());
        helper.assertTrue(exports >= 1,
                "The source drill has at least one fluid export hatch, found " + exports);
        helper.assertTrue(energy == 0,
                "The source drill has no energy hatch, found " + energy + " energy parts");
    }

    /** Radius-6 source-shaped plane: outside the 1..5 radius range for both width and body law. */
    private static void buildRadiusSixPlane(GameTestHelper helper, BlockPos origin) {
        int radius = 6;
        for (int vertical = 0; vertical < 3; vertical++) {
            for (int lateral = -radius; lateral <= radius; lateral++) {
                BlockPos pos = origin.offset(radius + lateral, vertical, 0);
                BlockState state;
                if (vertical == 0) {
                    if (lateral == 0) {
                        state = HeatUtilityTestRig.facingState(
                                ThermalMachines.HEAT_RADIATOR.getBlock(), Direction.NORTH);
                    } else if (lateral == -radius) {
                        state = HeatUtilityTestRig.facingState(
                                ThermalMachines.HEAT_INPUT_HATCH[GTValues.LV].getBlock(),
                                Direction.NORTH);
                    } else {
                        state = HeatUtilityTestRig.solidCasing().defaultBlockState();
                    }
                } else if (vertical == 2) {
                    state = HeatUtilityTestRig.solidCasing().defaultBlockState();
                } else if (Math.abs(lateral) == radius) {
                    state = lateral == -radius
                            ? HeatUtilityTestRig.facingState(
                                    GTMachines.FLUID_IMPORT_HATCH[GTValues.LV].getBlock(),
                                    Direction.NORTH)
                            : HeatUtilityTestRig.facingState(
                                    GTMachines.FLUID_EXPORT_HATCH[GTValues.LV].getBlock(),
                                    Direction.NORTH);
                } else {
                    state = HeatUtilityTestRig.serpentine().defaultBlockState();
                }
                helper.setBlock(pos, state);
            }
        }
    }

    /** Body-height-16 source-shaped 3-wide plane: outside the 1..15 body height range. */
    private static void buildBodySixteenPlane(GameTestHelper helper, BlockPos origin,
            Direction facing) {
        int height = 18;
        for (int vertical = 0; vertical < height; vertical++) {
            for (int lateral = -1; lateral <= 1; lateral++) {
                BlockPos pos = origin.offset(1 + lateral, vertical, 0);
                BlockState state;
                if (vertical == 0) {
                    if (lateral == 0) {
                        state = HeatUtilityTestRig.facingState(
                                ThermalMachines.HEAT_RADIATOR.getBlock(), facing);
                    } else if (lateral == -1) {
                        state = HeatUtilityTestRig.facingState(
                                ThermalMachines.HEAT_INPUT_HATCH[GTValues.LV].getBlock(), facing);
                    } else {
                        state = HeatUtilityTestRig.solidCasing().defaultBlockState();
                    }
                } else if (vertical == height - 1) {
                    state = HeatUtilityTestRig.solidCasing().defaultBlockState();
                } else if (Math.abs(lateral) == 1) {
                    if (vertical == 1 && lateral == -1) {
                        state = HeatUtilityTestRig.facingState(
                                GTMachines.FLUID_IMPORT_HATCH[GTValues.LV].getBlock(), facing);
                    } else if (vertical == 1 && lateral == 1) {
                        state = HeatUtilityTestRig.facingState(
                                GTMachines.FLUID_EXPORT_HATCH[GTValues.LV].getBlock(), facing);
                    } else {
                        state = HeatUtilityTestRig.solidCasing().defaultBlockState();
                    }
                } else {
                    state = HeatUtilityTestRig.serpentine().defaultBlockState();
                }
                helper.setBlock(pos, state);
            }
        }
    }
}
