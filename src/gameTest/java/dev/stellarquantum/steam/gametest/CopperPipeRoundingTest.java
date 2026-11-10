package dev.stellarquantum.steam.gametest;

import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.HeatTransfer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Rounding tests for a real size-one ordinary copper heat conductor.
 *
 * <p>The conductor charges one HU of loss per 1000 gross HU (10 basis points), so the fee is a
 * cumulative gross meter, never a per-transfer ceiling: nine 100 HU transfers and one 99 HU
 * transfer must deliver all 999 HU, and only the 1000th gross HU starts the first fee. The test
 * seeds the real LV export hatch and calls {@link HeatTransfer#tick} explicitly once per world
 * tick, so the per-tick output quota can never hide a rounding error.</p>
 *
 * <p>A full sink must not void the remainder that could not be accepted, and the fee meter must
 * not stall forever at the 1000 HU boundary. All three positions are in the prebuilt
 * {@code heat_test_space} void, away from the furnace fixtures.</p>
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CopperPipeRoundingTest {

    private static final String PIPE_ID = "copper_heat_conductor_single";
    private static final BlockPos SOURCE_POS = new BlockPos(1, 2, 7);
    private static final BlockPos PIPE_POS = new BlockPos(2, 2, 7);
    private static final BlockPos SINK_POS = new BlockPos(3, 2, 7);

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 200)
    public static void singlePipeRoundsTheFeeAcrossGrossTransfers(GameTestHelper helper) {
        var rig = buildRig(helper);
        var sequence = helper.startSequence().thenIdle(1).thenExecute(() -> {
            var container = rig.source().getHeatContainer();
            container.setTemperature(HeatTestRig.LV_MAX_TEMPERATURE);
            helper.assertTrue(container.getTemperature() == 673,
                    "The LV heat export must run at its 673 K ceiling for the transfer; " +
                            HeatTestRig.describe(rig.source()));
        });

        // 9 x 100 HU + 1 x 99 HU, one gross transfer per world tick. The fee meter is still below
        // 1000, so every one of the 999 HU must arrive without a fee.
        carryTo999(helper, sequence, rig);
        sequence.thenIdle(1).thenExecute(() -> {
            helper.assertTrue(rig.sink().getHeatContainer().getHeatStored() == 999,
                    "After 999 gross HU the sink must hold all 999 HU; " + describe(rig));
            helper.assertTrue(rig.source().getHeatContainer().getHeatStored() == 0,
                    "The export hatch must be empty after the 999 HU carry; " + describe(rig));
        });

        // Gross 1000 and gross 1001 on separate ticks. The first fee may be debited on either of
        // them (or buffered across the boundary), so only the collective result is asserted.
        sequence.thenIdle(1).thenExecute(() -> seedOne(helper, rig));
        sequence.thenIdle(1).thenExecute(() -> seedOne(helper, rig));
        sequence.thenIdle(1).thenExecute(() -> {
            helper.assertTrue(rig.sink().getHeatContainer().getHeatStored() == 1000,
                    "1001 gross HU must deliver exactly 1000 HU net of the single 1000 HU fee; " +
                            describe(rig));
            helper.assertTrue(rig.source().getHeatContainer().getHeatStored() == 0,
                    "The export hatch must be empty after the fee-boundary transfers; " + describe(rig));
        });

        // The fee meter must not stall the pipe permanently after the boundary.
        sequence.thenIdle(1).thenExecute(() -> {
            helper.assertTrue(rig.source().getHeatContainer().getHeatStored() == 0,
                    "No HU may be stuck in the export hatch after the fee boundary; " + describe(rig));
            helper.assertTrue(rig.sink().getHeatContainer().getHeatStored() == 1000,
                    "The pipe must settle at 1000 delivered HU, not deliver or create more later; " +
                            describe(rig));
        }).thenSucceed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 200)
    public static void fullSinkKeepsTheBlockedRemainderAndRecovers(GameTestHelper helper) {
        var rig = buildRig(helper);
        var sequence = helper.startSequence().thenIdle(1);
        carryTo999(helper, sequence, rig);
        sequence.thenIdle(1).thenExecute(() -> {
            helper.assertTrue(rig.sink().getHeatContainer().getHeatStored() == 999,
                    "The carry must leave 999 HU in the sink before the near-full check; " +
                            describe(rig));
            var sink = rig.sink().getHeatContainer();
            long topUp = sink.getHeatCapacity() - 1 - sink.getHeatStored();
            helper.assertTrue(topUp > 0, "The sink must still have room for the near-full top-up; " +
                    HeatTestRig.describe(rig.sink()));
            helper.assertTrue(sink.changeHeat(topUp) == topUp,
                    "The test must be able to prefill the sink to capacity - 1; " +
                            HeatTestRig.describe(rig.sink()));
            helper.assertTrue(sink.getHeatStored() == sink.getHeatCapacity() - 1,
                    "The sink must hold exactly capacity - 1 before the 2 HU offer; " +
                            HeatTestRig.describe(rig.sink()));
        });

        // Two gross HU at once: only one fits. The source must debit both and the sink must accept
        // the single HU that fits; the other HU is the 1000 HU fee or a retained remainder, never
        // silently created or overdrawn.
        sequence.thenIdle(1).thenExecute(() -> {
            var source = rig.source().getHeatContainer();
            var sink = rig.sink().getHeatContainer();
            long sinkBefore = sink.getHeatStored();
            helper.assertTrue(source.getHeatStored() == 0,
                    "The export hatch must start the 2 HU offer empty; " + describe(rig));
            helper.assertTrue(source.changeHeat(2) == 2,
                    "The export hatch must accept the 2 HU near-full seed; " + describe(rig));
            HeatTransfer.tick(rig.source());
            helper.assertTrue(source.getHeatStored() == 0,
                    "Both offered HU must be debited from the export at the full-sink boundary; " +
                            describe(rig));
            helper.assertTrue(sink.getHeatStored() == sinkBefore + 1,
                    "Only one HU fits in the sink at capacity - 1, found " +
                            (sink.getHeatStored() - sinkBefore) + " accepted; " + describe(rig));
            helper.assertTrue(sink.getHeatStored() == sink.getHeatCapacity(),
                    "The sink must report full after accepting the only fitting HU; " +
                            HeatTestRig.describe(rig.sink()));
        });
        sequence.thenIdle(1).thenExecute(() -> helper.assertTrue(
                rig.sink().getHeatContainer().getHeatStored() == rig.sink().getHeatContainer().getHeatCapacity(),
                "A full sink must keep its stored HU and not leak the blocked remainder; " +
                        describe(rig)));

        // Optional recovery: free one sink slot and send one more HU on the same tick, so no
        // between-tick flush can hide whether the blocked remainder or the fee meter stalled.
        sequence.thenIdle(1).thenExecute(() -> {
            var sink = rig.sink().getHeatContainer();
            var source = rig.source().getHeatContainer();
            helper.assertTrue(sink.changeHeat(-1) == -1,
                    "The test must be able to free exactly one HU of sink room; " +
                            HeatTestRig.describe(rig.sink()));
            helper.assertTrue(sink.getHeatStored() == sink.getHeatCapacity() - 1,
                    "Exactly one sink slot must be free after removing one HU; " +
                            HeatTestRig.describe(rig.sink()));
            helper.assertTrue(source.getHeatStored() == 0,
                    "The export hatch must be empty before the recovery send; " + describe(rig));
            helper.assertTrue(source.changeHeat(1) == 1,
                    "The export hatch must accept the one recovery HU; " + describe(rig));
            HeatTransfer.tick(rig.source());
            helper.assertTrue(source.getHeatStored() == 0,
                    "The recovery HU must be debited instead of stalling at the fee boundary; " +
                            describe(rig));
            helper.assertTrue(sink.getHeatStored() == sink.getHeatCapacity(),
                    "The freed sink slot must be filled by the blocked remainder or the recovery HU; " +
                            HeatTestRig.describe(rig.sink()));
        }).thenSucceed();
    }

    private static Rig buildRig(GameTestHelper helper) {
        // Place both hatches first so the conductor sees initialized heat hosts on placement.
        var source = HeatTestRig.placeHeatHatch(helper, SOURCE_POS, true, Direction.EAST);
        var sink = HeatTestRig.placeHeatHatch(helper, SINK_POS, false, Direction.NORTH);
        ResourceLocation pipeId = new ResourceLocation(GTSteamModern.MOD_ID, PIPE_ID);
        Block pipe = ForgeRegistries.BLOCKS.getValue(pipeId);
        helper.assertTrue(pipe != null && pipe != Blocks.AIR,
                "The real size-one ordinary copper heat conductor " + pipeId +
                        " must be registered before this routing test can run");
        // The straight run connects only west (source) and east (sink). Set the usual vanilla
        // six-direction connection booleans when the real block exposes them, so the visual arms
        // and any state-driven route lookup match the placed path; a simpler block keeps its
        // default state and relies on its own placement updates.
        helper.setBlock(PIPE_POS, pipeState(pipe));
        return new Rig(source, sink);
    }

    private static BlockState pipeState(Block pipe) {
        BlockState state = pipe.defaultBlockState();
        for (Direction side : Direction.values()) {
            BooleanProperty connection = connectionProperty(state, side);
            if (connection != null) {
                state = state.setValue(connection, side == Direction.WEST || side == Direction.EAST);
            }
        }
        return state;
    }

    private static BooleanProperty connectionProperty(BlockState state, Direction side) {
        for (Property<?> property : state.getProperties()) {
            if (property instanceof BooleanProperty bool && property.getName().equalsIgnoreCase(side.getName())) {
                return bool;
            }
        }
        return null;
    }

    private static GameTestSequence carryTo999(GameTestHelper helper, GameTestSequence sequence, Rig rig) {
        for (int transfer = 0; transfer < 9; transfer++) {
            sequence.thenIdle(1).thenExecute(() -> push(helper, rig, 100L));
        }
        return sequence.thenIdle(1).thenExecute(() -> push(helper, rig, 99L));
    }

    /** One gross transfer on its own world tick, with the export fully debited afterwards. */
    private static void push(GameTestHelper helper, Rig rig, long gross) {
        HeatContainer source = rig.source().getHeatContainer();
        helper.assertTrue(source.getHeatStored() == 0,
                "Each gross transfer must start from an empty export, found " + source.getHeatStored() +
                        " HU; " + describe(rig));
        helper.assertTrue(source.changeHeat(gross) == gross,
                "The export hatch must accept the " + gross + " HU seed; " + describe(rig));
        HeatTransfer.tick(rig.source());
        helper.assertTrue(source.getHeatStored() == 0,
                "The " + gross + " HU gross seed must leave the export on its own tick, found " +
                        source.getHeatStored() + " HU; " + describe(rig));
    }

    /**
     * Seeds one HU on a fresh tick. The 1000th gross HU may be buffered rather than debited before
     * the next tick, so at most that one pending HU is tolerated here.
     */
    private static void seedOne(GameTestHelper helper, Rig rig) {
        HeatContainer source = rig.source().getHeatContainer();
        long before = source.getHeatStored();
        helper.assertTrue(before <= 1,
                "At most the boundary HU may remain before the next 1 HU seed, found " + before +
                        " HU; " + describe(rig));
        helper.assertTrue(source.changeHeat(1) == 1,
                "The export hatch must accept the next 1 HU seed; " + describe(rig));
        helper.assertTrue(source.getHeatStored() == before + 1,
                "The 1 HU seed must be visible in the export before the explicit tick; " + describe(rig));
        HeatTransfer.tick(rig.source());
    }

    private static String describe(Rig rig) {
        return "source=" + HeatTestRig.describe(rig.source()) + ", sink=" +
                HeatTestRig.describe(rig.sink()) + ", pipe=" + PIPE_ID + " at " + PIPE_POS;
    }

    private record Rig(HeatHatchMachine source, HeatHatchMachine sink) {}
}
