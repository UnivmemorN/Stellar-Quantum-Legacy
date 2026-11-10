package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.heat.HeatContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Real blocks, real hatches, and live rendered arms; no mocked transfer or connection writes. */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeatConductorGameTests {
    private static final int K = 673;
    private static final int BULK = 10_000;
    private HeatConductorGameTests() {}

    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 100)
    public static void adjacentHatchesTransferTenThousandHuWithoutConductorLoss(GameTestHelper h) {
        var source = HeatConductorTestRig.placeHatch(h, new BlockPos(0, 2, 2), GTValues.HV, true,
                Direction.EAST);
        var sink = HeatConductorTestRig.placeHatch(h, new BlockPos(1, 2, 2), GTValues.HV, false,
                Direction.WEST);
        h.startSequence()
                .thenExecute(() -> { assertEmpty(h, source, sink); seed(h, source, BULK, K); })
                .thenWaitUntil(() -> drain(h, source, "adjacent"))
                .thenExecute(() -> assertDelivery(h, "zero conductor", source, sink, BULK, 0L))
                .thenSucceed();
    }

    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 400)
    public static void oneOrdinaryCellFourHuPerSendAccumulatesTheIntegerRemainder(GameTestHelper h) {
        var source = HeatConductorTestRig.placeHatch(h, new BlockPos(0, 2, 2), GTValues.LV, true,
                Direction.EAST);
        HeatConductorTestRig.placePath(h, List.of(new BlockPos(1, 2, 2)),
                HeatConductorTestRig.kinds(HeatConductorTestRig.Pipe.NORMAL, 1));
        var sink = HeatConductorTestRig.placeHatch(h, new BlockPos(2, 2, 2), GTValues.LV, false,
                Direction.WEST);
        int[] seeds = { 0 };
        for (int send = 0; send < 250; send++) {
            h.runAtTickTime(send + 1L, () -> { seed(h, source, 4L, K); seeds[0]++; });
        }
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(seeds[0] == 250, "seeds " + seeds[0] + "/250"))
                .thenWaitUntil(() -> drain(h, source, "low-rate"))
                .thenExecute(() -> {
                    long got = sink.getHeatContainer().getHeatStored();
                    h.assertTrue(got == 999L, "250 four-HU sends got " + got + ", want 999");
                    h.assertTrue(sink.getHeatContainer().getTemperature() == K, "not 673 K");
                })
                .thenSucceed();
    }

    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 300)
    public static void foldedFiftyOrdinaryCellsDeliverNineThousandFiveHundred(GameTestHelper h) {
        List<BlockPos> path = HeatConductorTestRig.foldedFifty();
        bulk(h, "50 ordinary cells", path,
                HeatConductorTestRig.kinds(HeatConductorTestRig.Pipe.NORMAL, path.size()),
                HeatConductorTestRig.expectedLoss(BULK, path, HeatConductorTestRig.NORMAL_PER_CELL),
                true);
    }

    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 300)
    public static void foldedFiftyInsulatedCellsDeliverNineThousandSevenHundredFifty(GameTestHelper h) {
        List<BlockPos> path = HeatConductorTestRig.foldedFifty();
        bulk(h, "50 insulated cells", path,
                HeatConductorTestRig.kinds(HeatConductorTestRig.Pipe.INSULATED, path.size()),
                HeatConductorTestRig.expectedLoss(BULK, path, HeatConductorTestRig.INSULATED_PER_CELL),
                true);
    }

    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 300)
    public static void fiveOrdinaryPlusTenInsulatedCellsDeliverNineThousandNineHundred(GameTestHelper h) {
        List<BlockPos> path = HeatConductorTestRig.straight(new BlockPos(1, 2, 2), Direction.EAST, 15);
        // 5 ordinary and 10 insulated cells charge a combined 1% of the 10,000 HU sent.
        bulk(h, "5 ordinary + 10 insulated cells", path, HeatConductorTestRig.mixedKinds(), 100L, false);
    }

    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 200)
    public static void branchServesTwoSinksUnderBackpressureWithoutCreatingHeat(GameTestHelper h) {
        var source = HeatConductorTestRig.placeHatch(h, new BlockPos(1, 2, 2), GTValues.LV, true,
                Direction.EAST);
        List<BlockPos> path = List.of(new BlockPos(2, 2, 2), new BlockPos(3, 2, 2),
                new BlockPos(3, 2, 1), new BlockPos(3, 2, 3));
        HeatConductorTestRig.placePath(h, path,
                HeatConductorTestRig.kinds(HeatConductorTestRig.Pipe.NORMAL, path.size()));
        var sinkA = HeatConductorTestRig.placeHatch(h, new BlockPos(3, 2, 0), GTValues.LV, false,
                Direction.NORTH);
        var sinkB = HeatConductorTestRig.placeHatch(h, new BlockPos(3, 2, 4), GTValues.LV, false,
                Direction.SOUTH);
        long capA = sinkA.getHeatContainer().getHeatCapacity();
        long[] first = { 0L, 0L };
        h.startSequence()
                .thenExecute(() -> {
                    assertEmpty(h, source, sinkA, sinkB);
                    seed(h, sinkA, capA - 8L, 400);
                    seed(h, source, 64L, K);
                })
                .thenWaitUntil(() -> drain(h, source, "branch phase one"))
                .thenExecute(() -> {
                    first[0] = sinkA.getHeatContainer().getHeatStored();
                    first[1] = sinkB.getHeatContainer().getHeatStored();
                    h.assertTrue(first[0] == capA, "sink A headroom not filled: " + first[0]);
                    h.assertTrue(first[1] == 56L, "sink B got " + first[1] + ", want 56");
                    h.assertTrue(first[0] - (capA - 8L) + first[1] == 64L, "phase-one ledger");
                    seed(h, source, 64L, K);
                })
                .thenWaitUntil(() -> drain(h, source, "branch phase two"))
                .thenExecute(() -> {
                    long a = sinkA.getHeatContainer().getHeatStored();
                    long b = sinkB.getHeatContainer().getHeatStored();
                    h.assertTrue(a == capA, "blocked sink A changed to " + a);
                    h.assertTrue(b - first[1] == 64L, "blocked A gave B " + (b - first[1]));
                    h.assertTrue(a - (capA - 8L) + b == 128L, "two-phase ledger");
                })
                .thenSucceed();
    }

    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 100)
    public static void blockedReceiverKeepsSourceAndReceiverInert(GameTestHelper h) {
        var source = HeatConductorTestRig.placeHatch(h, new BlockPos(0, 2, 2), GTValues.LV, true,
                Direction.EAST);
        HeatConductorTestRig.placePath(h, List.of(new BlockPos(1, 2, 2)),
                HeatConductorTestRig.kinds(HeatConductorTestRig.Pipe.NORMAL, 1));
        var sink = HeatConductorTestRig.placeHatch(h, new BlockPos(2, 2, 2), GTValues.LV, false,
                Direction.WEST);
        HeatContainer heat = sink.getHeatContainer();
        h.startSequence()
                .thenExecute(() -> {
                    assertEmpty(h, source, sink);
                    seed(h, source, 100L, K); seed(h, sink, heat.getHeatCapacity(), 293);
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    h.assertTrue(source.getHeatContainer().getHeatStored() == 100L, "source debited");
                    h.assertTrue(heat.getHeatStored() == heat.getHeatCapacity(), "receiver changed");
                    h.assertTrue(heat.getTemperature() == 293, "receiver warmed");
                    h.assertFalse(heat.isOverheatWarningActive(), "refused transfer warned");
                })
                .thenSucceed();
    }

    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 300)
    public static void removingThenRestoringThePathStopsAndResumesRealTransfer(GameTestHelper h) {
        var source = HeatConductorTestRig.placeHatch(h, new BlockPos(0, 2, 2), GTValues.LV, true,
                Direction.EAST);
        List<BlockPos> path = List.of(new BlockPos(1, 2, 2), new BlockPos(2, 2, 2),
                new BlockPos(3, 2, 2));
        HeatConductorTestRig.placePath(h, path,
                HeatConductorTestRig.kinds(HeatConductorTestRig.Pipe.NORMAL, path.size()));
        var sink = HeatConductorTestRig.placeHatch(h, new BlockPos(4, 2, 2), GTValues.LV, false,
                Direction.WEST);
        BlockPos cut = path.get(1);
        long[] before = { 0L };
        h.startSequence()
                .thenExecute(() -> { assertEmpty(h, source, sink); seed(h, source, 200L, K); })
                .thenWaitUntil(() -> drain(h, source, "connected path"))
                .thenExecute(() -> {
                    before[0] = sink.getHeatContainer().getHeatStored();
                    h.assertTrue(before[0] == 200L, "connected path delivered " + before[0]);
                    assertArm(h, path.get(0), Direction.EAST, true);
                    assertArm(h, path.get(2), Direction.WEST, true);
                    h.setBlock(cut, Blocks.AIR);
                    seed(h, source, 100L, K);
                })
                .thenWaitUntil(() -> {
                    assertArm(h, path.get(0), Direction.EAST, false);
                    assertArm(h, path.get(2), Direction.WEST, false);
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    h.assertTrue(source.getHeatContainer().getHeatStored() == 100L, "cut drained");
                    h.assertTrue(sink.getHeatContainer().getHeatStored() == before[0], "cut leaked");
                    h.setBlock(cut, HeatConductorTestRig.block(h,
                            HeatConductorTestRig.Pipe.NORMAL).defaultBlockState());
                })
                .thenWaitUntil(() -> {
                    assertArm(h, path.get(0), Direction.EAST, true);
                    assertArm(h, cut, Direction.WEST, true);
                    assertArm(h, cut, Direction.EAST, true);
                    assertArm(h, path.get(2), Direction.WEST, true);
                })
                .thenWaitUntil(() -> drain(h, source, "restored path"))
                .thenExecute(() -> h.assertTrue(
                        sink.getHeatContainer().getHeatStored() == before[0] + 100L,
                        "restored path delivered " + (sink.getHeatContainer().getHeatStored() - before[0])))
                .thenSucceed();
    }
    private static void bulk(GameTestHelper h, String label, List<BlockPos> path,
            List<HeatConductorTestRig.Pipe> kinds, long loss, boolean folded) {
        var source = HeatConductorTestRig.placeHatch(h, path.get(0).relative(Direction.WEST),
                GTValues.HV, true, Direction.EAST);
        HeatConductorTestRig.placePath(h, path, kinds);
        BlockPos end = path.get(path.size() - 1).relative(folded ? Direction.WEST : Direction.EAST);
        var sink = HeatConductorTestRig.placeHatch(h, end, GTValues.HV, false,
                folded ? Direction.EAST : Direction.WEST);
        if (folded) assertFoldedArms(h, path);
        runBulk(h, label, source, sink, loss);
    }

    private static void runBulk(GameTestHelper h, String label, HeatHatchMachine source,
            HeatHatchMachine sink, long loss) {
        h.startSequence()
                .thenExecute(() -> { assertEmpty(h, source, sink); seed(h, source, BULK, K); })
                .thenWaitUntil(() -> drain(h, source, label))
                .thenExecute(() -> assertDelivery(h, label, source, sink, BULK, loss))
                .thenSucceed();
    }

    private static void drain(GameTestHelper h, HeatHatchMachine source, String label) {
        h.assertTrue(source.getHeatContainer().getHeatStored() == 0L,
                label + " source has " + source.getHeatContainer().getHeatStored() + " HU");
    }

    private static void seed(GameTestHelper h, HeatHatchMachine hatch, long heat, int kelvin) {
        HeatConductorTestRig.setStored(h, hatch, heat, kelvin);
    }

    private static void assertDelivery(GameTestHelper h, String label, HeatHatchMachine source,
            HeatHatchMachine sink, long offered, long loss) {
        long got = sink.getHeatContainer().getHeatStored();
        h.assertTrue(source.getHeatContainer().getHeatStored() == 0L, label + " source not empty");
        h.assertTrue(got == offered - loss, label + " received " + got + ", want " + (offered - loss));
        h.assertTrue(got + loss == offered, label + " ledger " + got + "+" + loss);
        h.assertTrue(sink.getHeatContainer().getTemperature() == K, label + " sink not 673 K");
    }

    private static void assertEmpty(GameTestHelper h, HeatHatchMachine... hatches) {
        for (HeatHatchMachine hatch : hatches) {
            h.assertTrue(hatch.getHeatContainer().getHeatStored() == 0L, "fixture not empty");
        }
    }
    private static void assertFoldedArms(GameTestHelper h, List<BlockPos> path) {
        assertArm(h, path.get(5), Direction.EAST, true);
        assertArm(h, path.get(5), Direction.WEST, true);
        assertArm(h, path.get(5), Direction.NORTH, false);
        assertArm(h, path.get(10), Direction.WEST, true);
        assertArm(h, path.get(10), Direction.SOUTH, true);
        assertArm(h, path.get(10), Direction.EAST, false);
    }

    /** Reads only the vanilla rendered pipe arm; no state is written here. */
    private static void assertArm(GameTestHelper h, BlockPos pos, Direction direction,
            boolean connected) {
        BlockState state = h.getBlockState(pos);
        BooleanProperty arm = PipeBlock.PROPERTY_BY_DIRECTION.get(direction);
        h.assertTrue(state.hasProperty(arm) && state.getValue(arm) == connected,
                "arm " + direction + " at " + pos + " must be " + connected + ": " + state);
    }
}
