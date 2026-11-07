package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("stellar_quantum_steam")
@PrefixGameTestTemplate(false)
public class SteamCentrifugeParallelTest {
    @GameTest(template = "steam_centrifuge", timeoutTicks = 600)
    public static void onePortionUsesOneParallel(GameTestHelper helper) {
        verifyBatch(helper, 1);
    }

    @GameTest(template = "steam_centrifuge", timeoutTicks = 600)
    public static void twoPortionsUseTwoParallels(GameTestHelper helper) {
        verifyBatch(helper, 2);
    }

    @GameTest(template = "steam_centrifuge", timeoutTicks = 600)
    public static void threePortionsUseThreeParallels(GameTestHelper helper) {
        verifyBatch(helper, 3);
    }

    @GameTest(template = "steam_centrifuge", timeoutTicks = 600)
    public static void fourPortionsUseFourParallels(GameTestHelper helper) {
        verifyBatch(helper, 4);
    }

    private static void verifyBatch(GameTestHelper helper, int portions) {
        int expectedSteam = switch (portions) {
            case 1 -> 98;
            case 2 -> 196;
            case 3 -> 280;
            case 4 -> 378;
            default -> throw new IllegalArgumentException("Expected one to four portions");
        };
        var machine = (SteamParallelMultiblockMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(new BlockPos(2, 2, 0)));
        var steam = hatch(helper, 2).tank;
        var input = hatch(helper, 1).tank;
        var output = hatch(helper, 3).tank;
        var logic = machine.getRecipeLogic();
        // Observe real server ticks, not a duration inferred from EU/t or overclock formulas.
        var observation = new BatchObservation();
        helper.onEachTick(() -> {
            if (observation.completed || (observation.firstTick < 0 && !logic.isWorking())) return;
            long now = helper.getLevel().getGameTime();
            if (!output.getFluidInTank(0).isEmpty()) {
                helper.assertTrue(now - observation.firstTick == 7,
                        "From progress zero to first output must take exactly seven actual server ticks");
                helper.assertTrue(observation.samples == 7, "Must observe all seven running progress samples, zero through six");
                helper.assertTrue(16000 - steam.getFluidInTank(0).getAmount() == expectedSteam,
                        "Steam consumption must match actual parallel count: " + expectedSteam + " mB");
                GTCEu.LOGGER.info("Steam centrifuge measured: portions={}, parallels={}, duration=7, firstProgress={}, serverTicks={}, progressSamples={}, LPG={} mB, steamConsumed={} mB",
                        portions, portions, observation.firstProgress, now - observation.firstTick, observation.samples,
                        output.getFluidInTank(0).getAmount(), 16000 - steam.getFluidInTank(0).getAmount());
                observation.completed = true;
                return;
            }
            helper.assertTrue(logic.isWorking(), "Ample steam must prevent any stalled working tick");
            helper.assertTrue(logic.getLastRecipe().parallels == portions,
                    "Actual parallels must equal available portions: " + portions);
            helper.assertTrue(logic.getDuration() == 7 && logic.getLastRecipe().duration == 7,
                    "All one/two/three/four portion batches must use the same seven-tick work duration");
            int progress = logic.getProgress();
            if (observation.firstTick < 0) {
                helper.assertTrue(progress == 0, "First running observation must start at progress zero");
                observation.firstTick = now;
                observation.firstProgress = progress;
            } else {
                helper.assertTrue(now == observation.lastTick + 1 && progress == observation.lastProgress + 1,
                        "RecipeLogic progress must advance once per actual server tick");
            }
            observation.lastTick = now;
            observation.lastProgress = progress;
            observation.samples++;
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for formation"))
                .thenExecute(() -> {
                    helper.assertTrue(steam.fill(GTMaterials.Steam.getFluid(16000), FluidAction.EXECUTE) == 16000,
                            "Steam fixture must supply ample energy for every parallel count");
                    helper.assertTrue(input.fill(GTMaterials.Butane.getFluid(320 * portions), FluidAction.EXECUTE)
                            == 320 * portions, "Fixture must supply exactly the requested portions");
                })
                .thenWaitUntil(() -> helper.assertTrue(observation.completed, "Waiting for measured batch completion"))
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(input.getFluidInTank(0).isEmpty(), "All supplied butane must be consumed");
                    helper.assertTrue(output.getFluidInTank(0).isFluidStackIdentical(GTMaterials.LPG.getFluid(370 * portions)),
                            "Each portion must yield exactly 370 mB LPG; one portion must never produce four portions");
                    helper.assertTrue(steam.getFluidInTank(0).getAmount() == 16000 - expectedSteam,
                            "No extra steam may be consumed after the measured batch");
                    helper.assertFalse(logic.isWorking(), "No extra run after all process input is exhausted");
                }).thenSucceed();
    }

    private static final class BatchObservation {
        long firstTick = -1;
        long lastTick = -1;
        int firstProgress = -1;
        int lastProgress = -1;
        int samples;
        boolean completed;
    }

    private static FluidHatchPartMachine hatch(GameTestHelper helper, int x) {
        return (FluidHatchPartMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(new BlockPos(x, 1, 0)));
    }
}
