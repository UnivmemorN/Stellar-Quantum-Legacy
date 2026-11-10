package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.HeatTransfer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeatDiagnosticsGameTest {

    private HeatDiagnosticsGameTest() {}

    private static void rates(GameTestHelper h, HeatContainer c, long in, long out) {
        h.assertTrue(c.getHeatInputPerSec() == in,
                "expected committed input " + in + " but got " + c.getHeatInputPerSec());
        h.assertTrue(c.getHeatOutputPerSec() == out,
                "expected committed output " + out + " but got " + c.getHeatOutputPerSec());
    }

    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 120)
    public static void inputHatchCommittedWindow(GameTestHelper h) {
        BlockPos rel = new BlockPos(2, 2, 2);
        var hatch = HeatConductorTestRig.placeHatch(h, rel, GTValues.LV, false, Direction.NORTH);
        HeatContainer c = hatch.getHeatContainer();

        h.runAfterDelay(2, () -> {
            h.assertTrue(c.receiveHeat(100L, 500, true) == 100L && c.getHeatStored() == 0L,
                    "simulated receipt must leave the hatch empty");
            h.assertTrue(c.receiveHeat(100L, 500, false) == 100L, "actual receipt must store 100 HU");
            h.assertTrue(c.changeHeat(Long.MAX_VALUE) == 1948L,
                    "expected fill to cap of 1948 HU but got " + c.getHeatStored());
            h.assertTrue(c.getHeatStored() == 2048L, "cap should be 2048 HU but is " + c.getHeatStored());
            h.assertTrue(c.changeHeat(0L) == 0L, "zero change must be 0");
            h.assertTrue(c.changeHeat(900L) == 0L, "a full hatch must reject further heat");

            var simResult = c.handleRecipeInner(IO.IN, null, List.of(32L), true);
            h.assertTrue(simResult == null, "simulated 32 HU demand should be satisfied");
            var realResult = c.handleRecipeInner(IO.IN, null, List.of(32L), false);
            h.assertTrue(realResult == null, "real 32 HU demand should be satisfied");
            h.assertTrue(c.getHeatStored() == 2016L, "after consume should be 2016 HU");

            c.changeHeat(-200L);
            h.assertTrue(c.getHeatStored() == 1816L, "after -200 should be 1816 HU");
            c.changeHeat(0L);
            h.assertTrue(c.getHeatStored() == 1816L, "zero change must not alter storage");

            c.setTemperature(232);
            h.assertTrue(c.getTemperature() == 232, "temperature should be 232 K");

            rates(h, c, 0L, 0L);

            h.runAfterDelay(20, () -> {

                rates(h, c, 2048L, 232L);
                h.assertTrue(c.getHeatStored() == 1816L,
                        "storage should remain 1816 HU at boundary but is " + c.getHeatStored());

                h.runAfterDelay(20, () -> {

                    rates(h, c, 0L, 0L);
                    h.succeed();
                });
            });
        });
    }

    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 120)
    public static void outputHatchPipeLossAndRefund(GameTestHelper h) {
        BlockPos srcRel = new BlockPos(2, 2, 2);
        BlockPos sinkRel = new BlockPos(4, 2, 2);
        BlockPos pipeRel = new BlockPos(3, 2, 2);

        var source = HeatConductorTestRig.placeHatch(h, srcRel, GTValues.LV, true, Direction.EAST);
        var sink = HeatConductorTestRig.placeHatch(h, sinkRel, GTValues.LV, false, Direction.WEST);

        List<BlockPos> path = HeatConductorTestRig.straight(pipeRel, Direction.EAST, 1);
        HeatConductorTestRig.placePath(h, path, HeatConductorTestRig.kinds(HeatConductorTestRig.Pipe.NORMAL, 1));

        HeatContainer src = source.getHeatContainer();
        HeatContainer dst = sink.getHeatContainer();

        h.runAfterDelay(2, () -> {

            src.changeHeat(100L - src.getHeatStored());
            h.assertTrue(src.getHeatStored() == 100L, "source should hold 100 HU");
            src.setLossRemainder(9000);
            long sinkBefore = dst.getHeatStored();
            HeatTransfer.tick(source);
            long delta = dst.getHeatStored() - sinkBefore;
            h.assertTrue(delta == 99L, "receiver delta should be 99 HU but was " + delta);

            HeatConductorTestRig.removePipe(h, pipeRel, path);

            long srcBefore = src.getHeatStored();
            src.changeHeat(12L);
            h.assertTrue(src.getHeatStored() == srcBefore + 12L, "source should get +12 HU");
            long extracted = src.extractHeat(12L, true);
            h.assertTrue(extracted == 12L, "simulated extract should return 12 but was " + extracted);
            long realExtracted = src.extractHeat(12L, false);
            h.assertTrue(realExtracted == 12L, "real extract should remove 12 but was " + realExtracted);
            src.restoreExtractedHeat(7L);
            h.assertTrue(src.getHeatStored() == 7L, "source should hold 7 HU after restore");

            h.runAfterDelay(20, () -> {

                rates(h, src, 112L, 105L);
                rates(h, dst, 99L, 0L);
                h.assertTrue(src.getHeatStored() == 7L, "source should still hold 7 HU");

                h.runAfterDelay(20, () -> {

                    rates(h, src, 0L, 0L);
                    h.succeed();
                });
            });
        });
    }

    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 120)
    public static void saveSnapshotRestoresStateWithZeroRates(GameTestHelper h) {
        BlockPos oldRel = new BlockPos(2, 2, 2);
        BlockPos newRel = new BlockPos(6, 2, 6);

        var oldHatch = HeatConductorTestRig.placeHatch(h, oldRel, GTValues.LV, false, Direction.NORTH);
        HeatContainer oc = oldHatch.getHeatContainer();

        h.runAfterDelay(2, () -> {
            oc.changeHeat(1234L - oc.getHeatStored());
            oc.setTemperature(456);
            h.assertTrue(oc.getHeatStored() == 1234L && oc.getTemperature() == 456,
                    "seed should be 1234 HU / 456 K");

            h.runAfterDelay(20, () -> {

                rates(h, oc, 1234L, 0L);

                var oldBe = h.getLevel().getBlockEntity(h.absolutePos(oldRel));
                h.assertTrue(oldBe != null, "old hatch block entity missing");
                var snapshot = oldBe.saveWithFullMetadata();

                var restored = HeatConductorTestRig.placeHatch(h, newRel, GTValues.LV, false, Direction.NORTH);
                var newBe = h.getLevel().getBlockEntity(h.absolutePos(newRel));
                h.assertTrue(newBe != null, "new hatch block entity missing");
                newBe.load(snapshot.copy());

                HeatContainer rc = restored.getHeatContainer();
                h.assertTrue(rc.getHeatStored() == 1234L, "restored HU should be 1234 but was " + rc.getHeatStored());
                h.assertTrue(rc.getTemperature() == 456, "restored T should be 456 K but was " + rc.getTemperature());
                rates(h, rc, 0L, 0L);

                h.runAfterDelay(20, () -> {
                    rates(h, rc, 0L, 0L);
                    h.succeed();
                });
            });
        });
    }
}
