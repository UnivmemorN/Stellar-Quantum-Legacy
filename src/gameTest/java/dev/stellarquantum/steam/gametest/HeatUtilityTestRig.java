package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.data.worldgen.bedrockfluid.BedrockFluidVeinSavedData;
import com.gregtechceu.gtceu.api.data.worldgen.bedrockfluid.FluidVeinWorldEntry;
import com.gregtechceu.gtceu.common.data.GTBedrockFluids;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import dev.stellarquantum.steam.HeatFluidDrillMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.HeatRadiatorMachine;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.HeatContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static dev.stellarquantum.steam.GTSteamModern.MOD_ID;

/**
 * Shared fixture of the final thermal utility GameTests (heat radiator + heat fluid drill).
 *
 * <p>Every positive structure is the shipped production blueprint placed verbatim through the
 * real structure manager, at the template coordinates documented by the 1.9 source:</p>
 * <ul>
 *     <li>default radiator {@code heat_radiator.nbt}: 3x3x1, north-facing controller at
 *     {@code (1,0,0)}, LV heat input at {@code (0,0,0)}, LV fluid import at {@code (0,1,0)},
 *     LV fluid export at {@code (2,1,0)};</li>
 *     <li>large radiator {@code heat_radiator_7x5.nbt}: 7x5x1 (radius 3, body height 3, area 15),
 *     north-facing controller at {@code (3,0,0)}, ports at {@code (0,0,0)}, {@code (0,1,0)} and
 *     {@code (6,1,0)};</li>
 *     <li>giant drill {@code heat_fluid_drill.nbt}: 15x16x15, north-facing controller at
 *     {@code (7,7,0)}, LV heat input at {@code (5,7,8)} facing west (a producer may sit at
 *     {@code (4,7,8)}), LV fluid export at {@code (9,7,8)} facing east.</li>
 * </ul>
 *
 * <p>All part probes are restricted to the exact production template bounds. Blueprint templates
 * only write their listed blocks, so the source {@code any()} cells stay untouched (the natural
 * source rig relies on that: the preheated producer at {@code (7,1,6)} survives the drill
 * placement).</p>
 *
 * <p>The production blueprint itself is never changed. The natural adapter only exists for the
 * ordinary coal source, which exports heat through its top face: it places the real drill
 * blueprint, restores the shipped west-facing heat hatch cell {@code (5,7,8)} to solid casing and
 * installs one down-facing LV input hatch on the front body casing cell {@code (7,2,6)}. That cell
 * is a source {@code C} (steel solid casing) and the cell below it, {@code (7,1,6)}, is a source
 * {@code any()} space, so the preheated producer sits directly under the hatch and exports into
 * it. Exactly one heat input remains, which the source drill pattern requires.</p>
 *
 * <p>Vein fixtures use the real {@link BedrockFluidVeinSavedData} map: a controlled
 * {@link FluidVeinWorldEntry} for {@link GTBedrockFluids#OIL} is installed at the controller chunk
 * before the controller exists, and the previous entry is restored afterwards. No global config,
 * random seed or fake machine yield is touched.</p>
 */
final class HeatUtilityTestRig {

    static final String RADIATOR_BLUEPRINT = "heat_radiator";
    static final String RADIATOR_LARGE_BLUEPRINT = "heat_radiator_7x5";
    static final String DRILL_BLUEPRINT = "heat_fluid_drill";

    static final BlockPos RADIATOR_SIZE = new BlockPos(3, 3, 1);
    static final BlockPos RADIATOR_CONTROLLER = new BlockPos(1, 0, 0);
    static final BlockPos RADIATOR_HEAT = new BlockPos(0, 0, 0);
    static final BlockPos RADIATOR_FLUID_IN = new BlockPos(0, 1, 0);
    static final BlockPos RADIATOR_FLUID_OUT = new BlockPos(2, 1, 0);
    /** The other top-row casing cell of the minimal plane, usable as a second heat port. */
    static final BlockPos RADIATOR_TOP = new BlockPos(1, 2, 0);
    /** A plain steel casing border cell of the minimal plane. */
    static final BlockPos RADIATOR_BORDER = new BlockPos(2, 0, 0);
    static final BlockPos RADIATOR_SERPENTINE = new BlockPos(1, 1, 0);

    static final BlockPos RADIATOR_LARGE_SIZE = new BlockPos(7, 5, 1);
    static final BlockPos RADIATOR_LARGE_CONTROLLER = new BlockPos(3, 0, 0);
    static final BlockPos RADIATOR_LARGE_HEAT = new BlockPos(0, 0, 0);
    static final BlockPos RADIATOR_LARGE_FLUID_IN = new BlockPos(0, 1, 0);
    static final BlockPos RADIATOR_LARGE_FLUID_OUT = new BlockPos(6, 1, 0);
    static final BlockPos RADIATOR_LARGE_BORDER = new BlockPos(0, 2, 0);
    static final BlockPos RADIATOR_LARGE_SERPENTINE = new BlockPos(1, 1, 0);

    static final BlockPos DRILL_SIZE = new BlockPos(15, 16, 15);
    static final BlockPos DRILL_CONTROLLER = new BlockPos(7, 7, 0);
    static final BlockPos DRILL_HEAT = new BlockPos(5, 7, 8);
    static final BlockPos DRILL_OUTPUT = new BlockPos(9, 7, 8);
    /**
     * Natural-supply adapter cell: front body {@code C} casing cell whose source neighbour below
     * ({@code (7,1,6)}) is a source {@code any()} space. The ordinary coal source exports upwards,
     * so the adapter hatch faces down. The production blueprint is not modified.
     */
    static final BlockPos DRILL_NATURAL_HEAT = new BlockPos(7, 2, 6);
    /** Open source {@code any()} cell in front of the drill, north of the controller slice. */
    static final BlockPos DRILL_ANY = new BlockPos(7, 0, 0);
    /** Source frame ({@code F}) cell of the back slice, used for the wrong-cell check. */
    static final BlockPos DRILL_FRAME = new BlockPos(1, 0, 14);
    /** Source steel pipe casing ({@code P}) cell, used for the wrong-cell check. */
    static final BlockPos DRILL_PIPE = new BlockPos(8, 6, 8);
    /** Source grate casing ({@code G}) cell, used for the wrong-cell check. */
    static final BlockPos DRILL_GRATE = new BlockPos(7, 15, 8);
    /** Source steel solid casing ({@code C}) cell used for the second-heat negative case. */
    static final BlockPos DRILL_SECOND_HEAT = new BlockPos(9, 6, 8);
    /** Source steel solid casing ({@code C}) cell used for the wrong-energy negative case. */
    static final BlockPos DRILL_ENERGY = new BlockPos(7, 9, 8);

    /** Controlled OIL fixture: regular yield 200 mB, depleted yield 25 mB, 100000 operations. */
    static final int OIL_FIXTURE_YIELD = 200;
    static final int OIL_FIXTURE_OPERATIONS = 100_000;

    static final int ROOM_TEMPERATURE = 293;

    private HeatUtilityTestRig() {}

    static net.minecraft.resources.ResourceLocation id(String path) {
        return net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    static Block steelFrame() {
        return ChemicalHelper.getBlock(TagPrefix.frameGt, GTMaterials.Steel);
    }

    static Block pipeCasing() {
        return GTBlocks.CASING_STEEL_PIPE.get();
    }

    static Block grateCasing() {
        return GTBlocks.CASING_GRATE.get();
    }

    static Block solidCasing() {
        return GTBlocks.CASING_STEEL_SOLID.get();
    }

    static Block serpentine() {
        return dev.stellarquantum.steam.HeatUtilityBlocks.BASIC_SERPENTINE.get();
    }

    // ---------------------------------------------------------------------------------------------
    // Blueprint placement
    // ---------------------------------------------------------------------------------------------

    static BlockPos templateSize(GameTestHelper helper, String blueprint) {
        return CoalTestRig.templateSize(helper, blueprint);
    }

    static void placeBlueprint(GameTestHelper helper, String blueprint, BlockPos origin) {
        var template = helper.getLevel().getServer().getStructureManager().getOrCreate(id(blueprint));
        helper.assertTrue(template.getSize().getX() > 0 && template.getSize().getY() > 0 &&
                        template.getSize().getZ() > 0,
                "Missing shipped blueprint " + blueprint);
        var absolute = helper.absolutePos(origin);
        helper.assertTrue(template.placeInWorld(helper.getLevel(), absolute, absolute,
                        new StructurePlaceSettings(), helper.getLevel().random, 3),
                "Failed to place the shipped " + blueprint + " blueprint at " + origin);
    }

    static RadiatorRig placeRadiator(GameTestHelper helper, BlockPos origin) {
        BlockPos size = templateSize(helper, RADIATOR_BLUEPRINT);
        helper.assertTrue(size.equals(RADIATOR_SIZE),
                "The shipped minimal radiator blueprint must stay 3x3x1, found " + size);
        placeBlueprint(helper, RADIATOR_BLUEPRINT, origin);
        return new RadiatorRig(helper, origin, RADIATOR_CONTROLLER, RADIATOR_HEAT);
    }

    static RadiatorRig placeLargeRadiator(GameTestHelper helper, BlockPos origin) {
        BlockPos size = templateSize(helper, RADIATOR_LARGE_BLUEPRINT);
        helper.assertTrue(size.equals(RADIATOR_LARGE_SIZE),
                "The shipped large radiator blueprint must stay 7x5x1, found " + size);
        placeBlueprint(helper, RADIATOR_LARGE_BLUEPRINT, origin);
        return new RadiatorRig(helper, origin, RADIATOR_LARGE_CONTROLLER, RADIATOR_LARGE_HEAT);
    }

    static DrillRig placeDrill(GameTestHelper helper, BlockPos origin) {
        BlockPos size = templateSize(helper, DRILL_BLUEPRINT);
        helper.assertTrue(size.equals(DRILL_SIZE),
                "The shipped drill blueprint must stay 15x16x15, found " + size);
        placeBlueprint(helper, DRILL_BLUEPRINT, origin);
        return new DrillRig(helper, origin);
    }

    /**
     * Places the real drill blueprint and adapts its heat input to the ordinary coal source, which
     * exports upwards. The shipped west-facing hatch cell {@link #DRILL_HEAT} is restored to solid
     * steel casing and the source {@code C} cell {@link #DRILL_NATURAL_HEAT} receives one
     * down-facing LV input hatch. This only adapts the natural test fixture; the production NBT
     * and its west/east ports stay untouched, and the returned rig points at the new heat cell.
     */
    static DrillRig placeNaturalDrill(GameTestHelper helper, BlockPos origin) {
        BlockPos size = templateSize(helper, DRILL_BLUEPRINT);
        helper.assertTrue(size.equals(DRILL_SIZE),
                "The shipped drill blueprint must stay 15x16x15, found " + size);
        placeBlueprint(helper, DRILL_BLUEPRINT, origin);
        // Both changes happen in the placement callback, before the controller can form or pool
        // its parts: exactly one heat input hatch (down-facing) remains.
        helper.setBlock(origin.offset(DRILL_HEAT), solidCasing().defaultBlockState());
        helper.setBlock(origin.offset(DRILL_NATURAL_HEAT), facingState(
                ThermalMachines.HEAT_INPUT_HATCH[GTValues.LV].getBlock(), Direction.DOWN));
        helper.assertTrue(helper.getBlockState(origin.offset(DRILL_HEAT)).is(solidCasing()),
                "The shipped west-facing heat port cell must be restored to solid steel casing");
        helper.assertTrue(helper.getBlockState(origin.offset(DRILL_NATURAL_HEAT)).is(
                        ThermalMachines.HEAT_INPUT_HATCH[GTValues.LV].getBlock()),
                "The natural adapter must install the LV heat input hatch on the down-facing " +
                        "front body casing cell");
        helper.assertTrue(helper.getBlockState(origin.offset(DRILL_NATURAL_HEAT))
                        .getValue(BlockStateProperties.FACING) == Direction.DOWN,
                "The natural adapter hatch must face down so it meets the upward source output");
        return new DrillRig(helper, origin, DRILL_NATURAL_HEAT);
    }

    static BlockState facingState(Block block, Direction facing) {
        return CoalTestRig.facing(block, facing);
    }

    // ---------------------------------------------------------------------------------------------
    // Radiator fixture
    // ---------------------------------------------------------------------------------------------

    static final class RadiatorRig {

        final GameTestHelper helper;
        final BlockPos origin;
        private final BlockPos controller;
        private final BlockPos heat;

        private RadiatorRig(GameTestHelper helper, BlockPos origin, BlockPos controller,
                            BlockPos heat) {
            this.helper = helper;
            this.origin = origin;
            this.controller = controller;
            this.heat = heat;
        }

        HeatRadiatorMachine machine() {
            return CoalTestRig.machine(helper, origin.offset(controller), HeatRadiatorMachine.class,
                    "heat radiator");
        }

        HeatHatchMachine heatHatchMachine() {
            HeatHatchMachine hatch = CoalTestRig.machine(helper, origin.offset(heat),
                    HeatHatchMachine.class, "radiator heat input hatch");
            helper.assertFalse(hatch.isExport, "The radiator heat port must be an input hatch");
            return hatch;
        }

        HeatContainer heat() {
            return heatHatchMachine().getHeatContainer();
        }

        HeatBank bank() {
            return machine().getHeatBank();
        }

        List<HeatContainer> containers() {
            return bank().getContainers();
        }

        boolean patternValid() {
            return machine().checkPatternWithLock();
        }

        String describe() {
            var machine = machine();
            return "radiator formed=" + machine.isFormed() + " radius=" + machine.getRadius() +
                    " body=" + machine.getBodyHeight() + " width=" + machine.getStructureWidth() +
                    " height=" + machine.getStructureHeight() + " area=" + machine.getArea() +
                    " bankHU=" + machine.getHeatStored() + "/" + machine.getHeatCapacity() +
                    " bankT=" + machine.getTemperature() + "K";
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Drill fixture
    // ---------------------------------------------------------------------------------------------

    static final class DrillRig {

        final GameTestHelper helper;
        final BlockPos origin;
        private final BlockPos heat;

        private DrillRig(GameTestHelper helper, BlockPos origin) {
            this(helper, origin, DRILL_HEAT);
        }

        private DrillRig(GameTestHelper helper, BlockPos origin, BlockPos heat) {
            this.helper = helper;
            this.origin = origin;
            this.heat = heat;
        }

        HeatFluidDrillMachine machine() {
            return CoalTestRig.machine(helper, origin.offset(DRILL_CONTROLLER),
                    HeatFluidDrillMachine.class, "heat fluid drill");
        }

        HeatHatchMachine heatHatchMachine() {
            HeatHatchMachine hatch = CoalTestRig.machine(helper, origin.offset(heat),
                    HeatHatchMachine.class, "drill heat input hatch");
            helper.assertFalse(hatch.isExport, "The drill heat port must be an input hatch");
            return hatch;
        }

        HeatContainer heat() {
            return heatHatchMachine().getHeatContainer();
        }

        HeatBank bank() {
            return machine().getHeatBank();
        }

        FluidHatchPartMachine outputHatch() {
            return CoalTestRig.fluidHatch(helper, origin.offset(DRILL_OUTPUT));
        }

        int outputAmount(Fluid fluid) {
            int amount = 0;
            var tank = outputHatch().tank;
            for (int index = 0; index < tank.getTanks(); index++) {
                FluidStack stored = tank.getFluidInTank(index);
                if (stored.getFluid() == fluid) amount += stored.getAmount();
            }
            return amount;
        }

        int outputCapacity() {
            return outputHatch().tank.getTankCapacity(0);
        }

        void fillOutputFull(Fluid fluid) {
            var tank = outputHatch().tank;
            int capacity = tank.getTankCapacity(0);
            int filled = tank.fillInternal(new FluidStack(fluid, capacity), FluidAction.EXECUTE);
            helper.assertTrue(filled == capacity,
                    "The real drill output hatch must accept its full " + capacity + " mB charge, took " +
                            filled);
        }

        void drainOutput() {
            var tank = outputHatch().tank;
            for (int index = 0; index < tank.getTanks(); index++) {
                FluidStack stored = tank.getFluidInTank(index);
                if (!stored.isEmpty()) tank.drainInternal(stored.copy(), FluidAction.EXECUTE);
            }
            for (int index = 0; index < tank.getTanks(); index++) {
                helper.assertTrue(tank.getFluidInTank(index).isEmpty(),
                        "The drill output hatch must be empty after the drain, still holds " +
                                tank.getFluidInTank(index));
            }
        }

        int operationsRemaining() {
            return BedrockFluidVeinSavedData.getOrCreate(helper.getLevel())
                    .getOperationsRemaining(machine().getChunkX(), machine().getChunkZ());
        }

        VeinFixture vein() {
            return new VeinFixture(helper, machine().getChunkX(), machine().getChunkZ());
        }

        boolean patternValid() {
            return machine().checkPatternWithLock();
        }

        String describe() {
            var machine = machine();
            var outputMachine = MetaMachine.getMachine(helper.getLevel(),
                    helper.absolutePos(origin.offset(DRILL_OUTPUT)));
            String outputState = "missing";
            if (outputMachine instanceof FluidHatchPartMachine hatch) {
                int amount = 0;
                var tank = hatch.tank;
                for (int index = 0; index < tank.getTanks(); index++) {
                    FluidStack stored = tank.getFluidInTank(index);
                    if (stored.getFluid() == GTMaterials.Oil.getFluid()) amount += stored.getAmount();
                }
                outputState = amount + " mB oil";
            }
            return "drill formed=" + machine.isFormed() +
                    " patternError=" + machine.getMultiblockState().error +
                    " progress=" + machine.getProgressTime() + "/" + machine.getMaxProgress() +
                    " bankHU=" + machine.getHeatStored() + "/" + machine.getHeatCapacity() +
                    " bankT=" + machine.getTemperature() + "K" +
                    " workingEnabled=" + machine.isWorkingEnabled() +
                    " active=" + machine.isActive() + " invFull=" + machine.isInventoryFull() +
                    " output=" + outputState +
                    " operations=" + operationsRemaining();
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Real bedrock-fluid saved-data fixture
    // ---------------------------------------------------------------------------------------------

    /**
     * One controlled real vein entry, installed before the controller exists. The previous entry of
     * the chunk is restored on success so tests sharing a batch/world never leak a fixture vein.
     * A failed test aborts its sequence before {@link #restore()}; the installed entry is then kept
     * in a bounded per-chunk map and rolled back by the next fixture created for that same chunk.
     * The map is chunk-keyed because tests sharing a template run concurrently in one batch, each
     * in its own plot: a fixture may only touch the chunk it owns.
     */
    static final class VeinFixture {

        /** Controlled entries whose test failed before restoring, keyed by their chunk. */
        private static final Map<ChunkPos, VeinFixture> LEAKED = new HashMap<>();

        private final GameTestHelper helper;
        private final ChunkPos chunk;
        private final BedrockFluidVeinSavedData data;
        private final FluidVeinWorldEntry previous;
        private final boolean hadPrevious;

        VeinFixture(GameTestHelper helper, int chunkX, int chunkZ) {
            this.helper = helper;
            this.chunk = new ChunkPos(chunkX, chunkZ);
            this.data = BedrockFluidVeinSavedData.getOrCreate(helper.getLevel());
            // Roll back a fixture left behind by a failed test in the same plot before capturing
            // this test's own previous entry, so the restored worldgen value is what gets saved.
            restoreLeakedEntry(chunk, data);
            this.hadPrevious = data.veinFluids.containsKey(chunk);
            this.previous = data.veinFluids.get(chunk);
        }

        ChunkPos chunk() {
            return chunk;
        }

        BedrockFluidVeinSavedData data() {
            return data;
        }

        /** Installs the controlled OIL entry: regular yield, operation count, no randomness. */
        void installOil(int yield, int operations) {
            data.veinFluids.put(chunk,
                    new FluidVeinWorldEntry(GTBedrockFluids.OIL, yield, operations));
            data.setDirty();
            LEAKED.put(chunk, this);
        }

        void restore() {
            LEAKED.remove(chunk);
            restoreQuietly();
            helper.assertTrue(hadPrevious ? data.veinFluids.get(chunk) == previous
                            : !data.veinFluids.containsKey(chunk),
                    "The controlled vein fixture must restore the previous saved-data entry at " +
                            chunk);
        }

        /** Rolls the saved-data entry back without asserting, for leaked-fixture cleanup. */
        private void restoreQuietly() {
            if (hadPrevious) {
                data.veinFluids.put(chunk, previous);
            } else {
                data.veinFluids.remove(chunk);
            }
            data.setDirty();
        }

        /** Restores a controlled entry a failed test left in this chunk, then forgets it. */
        private static void restoreLeakedEntry(ChunkPos chunk, BedrockFluidVeinSavedData data) {
            VeinFixture leaked = LEAKED.get(chunk);
            if (leaked == null || leaked.data != data) return;
            LEAKED.remove(chunk);
            leaked.restoreQuietly();
        }

        Fluid fluid() {
            return data.getFluidInChunk(chunk.x, chunk.z);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Tick ledgers
    // ---------------------------------------------------------------------------------------------

    /** Every-tick sample of the real radiator heat containers, taken after the machine tick. */
    static final class RadiatorLedger {

        final List<long[]> stored = new ArrayList<>();
        final List<int[]> temperatures = new ArrayList<>();
        final int containerCount;

        RadiatorLedger(int containerCount) {
            this.containerCount = containerCount;
        }

        void sample(RadiatorRig rig) {
            List<HeatContainer> containers = rig.containers();
            assertContainerCount(containers);
            long[] heat = new long[containerCount];
            int[] temperature = new int[containerCount];
            for (int index = 0; index < containerCount; index++) {
                heat[index] = containers.get(index).getHeatStored();
                temperature[index] = containers.get(index).getTemperature();
            }
            stored.add(heat);
            temperatures.add(temperature);
        }

        void prepend(List<HeatContainer> containers) {
            long[] heat = new long[containerCount];
            int[] temperature = new int[containerCount];
            for (int index = 0; index < containerCount; index++) {
                heat[index] = containers.get(index).getHeatStored();
                temperature[index] = containers.get(index).getTemperature();
            }
            stored.add(heat);
            temperatures.add(temperature);
        }

        private void assertContainerCount(List<HeatContainer> containers) {
            if (containers.size() != containerCount) {
                throw new AssertionError("Expected " + containerCount + " radiator heat containers, found " +
                        containers.size());
            }
        }

        long totalDrop(int container) {
            long drop = 0L;
            for (int index = 1; index < stored.size(); index++) {
                drop += stored.get(index - 1)[container] - stored.get(index)[container];
            }
            return drop;
        }

        long drop(int fromSample, int container) {
            return stored.get(fromSample - 1)[container] - stored.get(fromSample)[container];
        }

        int samples() {
            return stored.size();
        }
    }

    /** Every-tick sample of the real drill progress/heat/output/vein operation counters. */
    static final class DrillLedger {

        final List<Integer> progress = new ArrayList<>();
        final List<Long> heat = new ArrayList<>();
        final List<Integer> output = new ArrayList<>();
        final List<Integer> operations = new ArrayList<>();

        void sample(DrillRig rig, Fluid fluid) {
            var machine = rig.machine();
            progress.add(machine.getProgressTime());
            heat.add(machine.getHeatStored());
            output.add(rig.outputAmount(fluid));
            operations.add(rig.operationsRemaining());
        }

        int samples() {
            return progress.size();
        }

        /**
         * Number of observed working ticks: every step that advanced the drill progress, including
         * the completing {@code MAX_PROGRESS - 1 -> 0} wrap (the same tick consumes 32 HU and fills
         * the output, so the intermediate progress 20 is never externally visible). The first
         * sample of the ledger must be taken at progress 0 for a full batch to count as twenty.
         */
        int progressIncrements() {
            int count = 0;
            for (int index = 1; index < progress.size(); index++) {
                int previous = progress.get(index - 1);
                int current = progress.get(index);
                if (current == previous + 1 ||
                        (previous >= HeatFluidDrillMachine.MAX_PROGRESS - 1 && current == 0)) {
                    count++;
                }
            }
            return count;
        }

        int completions() {
            int count = 0;
            for (int index = 1; index < progress.size(); index++) {
                if (progress.get(index - 1) >= 19 && progress.get(index) == 0) count++;
            }
            return count;
        }

        long totalHeatDrop() {
            long drop = 0L;
            for (int index = 1; index < heat.size(); index++) {
                drop += heat.get(index - 1) - heat.get(index);
            }
            return drop;
        }

        int heatDropEvents() {
            int count = 0;
            for (int index = 1; index < heat.size(); index++) {
                if (heat.get(index) < heat.get(index - 1)) count++;
            }
            return count;
        }

        int operationDrops() {
            int count = 0;
            for (int index = 1; index < operations.size(); index++) {
                if (operations.get(index) < operations.get(index - 1)) count++;
            }
            return count;
        }

        int outputIncreases() {
            int count = 0;
            for (int index = 1; index < output.size(); index++) {
                if (output.get(index) > output.get(index - 1)) count++;
            }
            return count;
        }
    }
}
