package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import dev.stellarquantum.steam.CopperHeatPipes;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.heat.HeatContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Real overheat checks for one ordinary copper heat conductor.
 *
 * <p>Both cases sit near the centre of the 17-wide void template. The HV hatches are rated
 * 1073 K, so the source can really hold the 1000 K and 1001 K temperatures used here. Only a
 * committed delivery may destroy the entered route.</p>
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CopperHeatPipeOverheatTest {

    private static final BlockPos PIPE = new BlockPos(8, 8, 8);
    private static final BlockPos SOURCE = new BlockPos(7, 8, 8);
    private static final BlockPos SINK = new BlockPos(9, 8, 8);

    private CopperHeatPipeOverheatTest() {}

    /** 1000 K is not an overheat: a real 50 HU delivery leaves the pipe intact. */
    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 200)
    public static void thousandKelvinFiftyHuLeavesThePipeIntact(GameTestHelper helper) {
        var source = HeatConductorTestRig.placeHatch(helper, SOURCE, GTValues.HV, true, Direction.EAST);
        helper.setBlock(PIPE, CopperHeatPipes.get(false, 1).defaultBlockState());
        var sink = HeatConductorTestRig.placeHatch(helper, SINK, GTValues.HV, false, Direction.WEST);
        HeatContainer sinkHeat = sink.getHeatContainer();

        GameTestSequence sequence = helper.startSequence()
                .thenIdle(3)
                .thenExecute(() -> {
                    HeatConductorTestRig.setStored(helper, source, 50L, 1000);
                    HeatConductorTestRig.setStored(helper, sink, 0L, 293);
                });
        sequence = repeat(sequence, 5, () -> HeatConductorTestRig.offerFrom(source));
        sequence.thenExecute(() -> {
            helper.assertTrue(helper.getBlockState(PIPE).getBlock() == CopperHeatPipes.get(false, 1),
                    "1000 K must not damage the pipe");
            helper.assertTrue(source.getHeatContainer().getHeatStored() == 0L,
                    "The 50 HU source must really transfer; " + HeatConductorTestRig.describe(source));
            helper.assertTrue(sinkHeat.getHeatStored() == 50L,
                    "The receiver must gain the 50 HU, found " + sinkHeat.getHeatStored());
            helper.assertTrue(sinkHeat.getTemperature() == 1000,
                    "The receiver must adopt the 1000 K supply, found " + sinkHeat.getTemperature() + " K");
        }).thenSucceed();
    }

    /** 1001 K only burns the entered segment once the full receiver is given room. */
    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 200)
    public static void thousandAndOneKelvinBurnsOnlyTheEnteredSegmentOnDelivery(GameTestHelper helper) {
        var source = HeatConductorTestRig.placeHatch(helper, SOURCE, GTValues.HV, true, Direction.EAST);
        helper.setBlock(PIPE, CopperHeatPipes.get(false, 1).defaultBlockState());
        var sink = HeatConductorTestRig.placeHatch(helper, SINK, GTValues.HV, false, Direction.WEST);
        HeatContainer sinkHeat = sink.getHeatContainer();

        GameTestSequence sequence = helper.startSequence()
                .thenIdle(3)
                .thenExecute(() -> {
                    HeatConductorTestRig.setStored(helper, source, 50L, 1001);
                    HeatConductorTestRig.setStored(helper, sink, sinkHeat.getHeatCapacity(), 293);
                });
        sequence = repeat(sequence, 5, () -> HeatConductorTestRig.offerFrom(source));
        sequence.thenExecute(() -> {
            helper.assertTrue(helper.getBlockState(PIPE).getBlock() == CopperHeatPipes.get(false, 1),
                    "A full receiver must not let 1001 K heat enter a segment");
            helper.assertTrue(source.getHeatContainer().getHeatStored() == 50L,
                    "A full receiver must leave the source uncharged; " + HeatConductorTestRig.describe(source));
            helper.assertTrue(sinkHeat.getTemperature() == 293,
                    "A full receiver must stay cool, found " + sinkHeat.getTemperature() + " K");
            HeatConductorTestRig.setStored(helper, sink, 0L, 293);
            HeatConductorTestRig.offerFrom(source);
            helper.assertFalse(helper.getBlockState(PIPE).getBlock() == CopperHeatPipes.get(false, 1),
                    "The segment that really entered the route must be removed");
        }).thenSucceed();
    }

    private static GameTestSequence repeat(GameTestSequence sequence, int ticks,
            Runnable action) {
        GameTestSequence current = sequence;
        for (int tick = 0; tick < ticks; tick++) current = current.thenIdle(1).thenExecute(action);
        return current;
    }
}
