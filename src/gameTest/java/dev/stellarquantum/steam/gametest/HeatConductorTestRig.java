package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.HeatTransfer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * World fixtures for the copper heat conductor network.
 *
 * <p>Each kind resolves its one confirmed production registry id through
 * {@link BuiltInRegistries#BLOCK}; there is no alias list, fallback namespace or cache. A missing
 * registration fails the test instead of skipping it.</p>
 *
 * <p>Paths are placed as real blocks with {@link GameTestHelper#setBlock}, which performs normal
 * block updates. The fixture never writes connection properties, so connection state comes from
 * the live world.</p>
 */
final class HeatConductorTestRig {

    /** Test-only 17x18x17 air template. */
    static final String TEMPLATE = "utility_void_17";

    /** Per-cell rates in ten-thousandths of the amount actually offered by the source. */
    static final int NORMAL_PER_CELL = 10;
    static final int INSULATED_PER_CELL = 5;

    /** One confirmed production copper heat conductor and its per-cell transfer rate. */
    enum Pipe {
        NORMAL(NORMAL_PER_CELL, "copper_heat_conductor_single"),
        /** Insulated copper conductor. */
        INSULATED(INSULATED_PER_CELL, "insulated_copper_heat_conductor_single");

        final int perCellTenThousandths;
        private final ResourceLocation id;

        Pipe(int perCellTenThousandths, String path) {
            this.perCellTenThousandths = perCellTenThousandths;
            this.id = ResourceLocation.fromNamespaceAndPath("stellar_quantum_steam", path);
        }
    }

    private HeatConductorTestRig() {}

    // ---------------------------------------------------------------------------------------------
    // Pipe resolution and placement
    // ---------------------------------------------------------------------------------------------

    static Block block(GameTestHelper helper, Pipe pipe) {
        Block block = BuiltInRegistries.BLOCK.getOptional(pipe.id).orElse(null);
        helper.assertTrue(block != null, "Heat conductor block " + pipe.id + " is not registered");
        return block;
    }

    /** Places one straight path and returns the placed cells. */
    static List<BlockPos> placeStraight(GameTestHelper helper, BlockPos first, Direction direction,
            int cells, Pipe kind) {
        List<BlockPos> path = straight(first, direction, cells);
        placePath(helper, path, kinds(kind, cells));
        return path;
    }

    /** Places a path whose cells may alternate between ordinary and insulated copper. */
    static void placePath(GameTestHelper helper, List<BlockPos> cells, List<Pipe> cellKinds) {
        helper.assertTrue(cells.size() == cellKinds.size(),
                "Conductor fixture needs one kind per cell, cells=" + cells.size() + " kinds=" + cellKinds.size());
        for (int cell = 0; cell < cells.size(); cell++) {
            helper.setBlock(cells.get(cell), block(helper, cellKinds.get(cell)).defaultBlockState());
        }
        for (BlockPos pos : cells) {
            helper.assertFalse(helper.getBlockState(pos).isAir(), "Conductor cell " + pos + " was not placed");
        }
    }

    static List<BlockPos> straight(BlockPos first, Direction direction, int cells) {
        List<BlockPos> path = new ArrayList<>(cells);
        for (int cell = 0; cell < cells; cell++) {
            path.add(first.relative(direction, cell));
        }
        return path;
    }

    static List<Pipe> kinds(Pipe kind, int cells) {
        List<Pipe> kinds = new ArrayList<>(cells);
        for (int cell = 0; cell < cells; cell++) kinds.add(kind);
        return kinds;
    }

    /** Five ordinary cells followed by ten insulated cells: 5*10 + 10*5 = 100 ten-thousandths. */
    static List<Pipe> mixedKinds() {
        List<Pipe> kinds = new ArrayList<>(15);
        for (int cell = 0; cell < 5; cell++) kinds.add(Pipe.NORMAL);
        for (int cell = 5; cell < 15; cell++) kinds.add(Pipe.INSULATED);
        return kinds;
    }

    /**
     * A 50-cell folded single run inside the 17-wide air template.
     *
     * <p>Four eleven-cell lanes at z = 2, 5, 8, 11 are joined by three two-cell connectors at
     * alternating ends: 4 * 11 + 3 * 2 = 50 cells. Lanes are three blocks apart, so the path is
     * consecutive but never touches itself. Starts at (2,2,2), ends at (2,2,11).</p>
     */
    static List<BlockPos> foldedFifty() {
        List<BlockPos> path = new ArrayList<>(50);
        int[] lanes = { 2, 5, 8, 11 };
        for (int lane = 0; lane < lanes.length; lane++) {
            int z = lanes[lane];
            boolean east = lane % 2 == 0;
            for (int cell = 0; cell < 11; cell++) {
                path.add(new BlockPos(east ? 2 + cell : 12 - cell, 2, z));
            }
            if (lane < lanes.length - 1) {
                int x = east ? 12 : 2;
                path.add(new BlockPos(x, 2, z + 1));
                path.add(new BlockPos(x, 2, z + 2));
            }
        }
        return path;
    }

    static void removePipe(GameTestHelper helper, BlockPos pos, List<BlockPos> path) {
        helper.setBlock(pos, Blocks.AIR);
    }

    static void restorePipe(GameTestHelper helper, BlockPos pos, Pipe kind, List<BlockPos> path) {
        helper.setBlock(pos, block(helper, kind).defaultBlockState());
    }

    // ---------------------------------------------------------------------------------------------
    // Real heat hatches
    // ---------------------------------------------------------------------------------------------

    static HeatHatchMachine placeHatch(GameTestHelper helper, BlockPos pos, int tier, boolean export,
            Direction facing) {
        var definition = export ? ThermalMachines.HEAT_OUTPUT_HATCH[tier] : ThermalMachines.HEAT_INPUT_HATCH[tier];
        BlockState state = definition.getBlock().defaultBlockState();
        if (state.hasProperty(BlockStateProperties.FACING)) {
            state = state.setValue(BlockStateProperties.FACING, facing);
        } else if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            state = state.setValue(BlockStateProperties.HORIZONTAL_FACING,
                    facing.getAxis().isHorizontal() ? facing : Direction.NORTH);
        }
        helper.setBlock(pos, state);

        MetaMachine machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(machine instanceof HeatHatchMachine,
                "Expected a real heat hatch at " + pos + " but found " + machine);
        HeatHatchMachine hatch = (HeatHatchMachine) machine;
        helper.assertTrue(hatch.isExport == export,
                "Heat hatch at " + pos + " must be " + (export ? "export" : "import")
                        + " but reports " + (hatch.isExport ? "export" : "import"));
        helper.assertTrue(hatch.getTier() == tier,
                "Heat hatch at " + pos + " must be tier " + tier + " but reports " + hatch.getTier());
        if (state.hasProperty(BlockStateProperties.FACING) || state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            helper.assertTrue(hatch.getFrontFacing() == facing,
                    "Heat hatch at " + pos + " must front " + facing + " but fronts " + hatch.getFrontFacing()
                            + "; " + describe(hatch));
        }
        return hatch;
    }

    static void setStored(GameTestHelper helper, HeatHatchMachine hatch, long heat, int kelvin) {
        HeatContainer container = hatch.getHeatContainer();
        helper.assertTrue(heat >= 0L && heat <= container.getHeatCapacity(),
                "Fixture heat " + heat + " HU does not fit capacity " + container.getHeatCapacity()
                        + " HU; " + describe(hatch));
        helper.assertTrue(kelvin >= 0 && kelvin <= container.getMaxTemperature(),
                "Fixture temperature " + kelvin + " K exceeds max " + container.getMaxTemperature()
                        + " K; " + describe(hatch));
        container.changeHeat(heat - container.getHeatStored());
        container.setTemperature(kelvin);
        helper.assertTrue(container.getHeatStored() == heat && container.getTemperature() == kelvin,
                "Fixture did not reach " + heat + " HU / " + kelvin + " K; " + describe(hatch));
    }

    /** Exactly the ordinary server-side source offer; the hatch also ticks itself. */
    static void offerFrom(HeatHatchMachine source) {
        HeatTransfer.tick(source);
    }

    static String describe(HeatHatchMachine hatch) {
        HeatContainer heat = hatch.getHeatContainer();
        return (hatch.isExport ? "export" : "import") + " hatchHU=" + heat.getHeatStored()
                + "/" + heat.getHeatCapacity() + " hatchT=" + heat.getTemperature() + "K"
                + " maxT=" + heat.getMaxTemperature() + "K"
                + " in=" + heat.getMaxInputHeatFlow() + " out=" + heat.getMaxOutputHeatFlow();
    }

    // ---------------------------------------------------------------------------------------------
    // Expectations
    // ---------------------------------------------------------------------------------------------

    /**
     * Cumulative integer pipe loss for one send quantity: each cell charges the same source-side
     * amount and the fractions are summed before the single cumulative floor. This is the documented
     * ten-thousandths accounting, not a per-cell floating approximation.
     */
    static long expectedLoss(long sent, int cells, int perCellTenThousandths) {
        return Math.floorDiv(sent * (long) cells * (long) perCellTenThousandths, 10_000L);
    }

    static long expectedLoss(long sent, List<BlockPos> cells, int perCellTenThousandths) {
        return expectedLoss(sent, cells.size(), perCellTenThousandths);
    }
}
