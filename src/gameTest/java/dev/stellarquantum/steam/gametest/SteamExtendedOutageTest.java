package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Regression for the steam centrifuge: a real four-parallel butane batch that loses all of its
 * steam in flight must finish exactly once after an outage long enough for GTM to hard-suspend the
 * multiblock (five insufficient-EU attempts at 0+60+120+180+240 ticks). Restoring steam alone must
 * resume the batch; the test never toggles working and never reinserts the process input.
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamExtendedOutageTest {
    private static final String TEMPLATE = "steam_centrifuge";
    private static final BlockPos CONTROLLER = new BlockPos(2, 2, 0);
    private static final BlockPos STEAM = new BlockPos(2, 1, 0);
    private static final BlockPos INPUT = new BlockPos(1, 1, 0);
    private static final BlockPos OUTPUT = new BlockPos(3, 1, 0);

    private static final int BUTANE_MB = 1280;
    private static final int STEAM_MB = 378;
    private static final int LPG_MB = 1480;
    private static final int OUTAGE_TICKS = 800;
    private static final int SETTLE_TICKS = 40;

    @GameTest(template = TEMPLATE, timeoutTicks = 1800)
    public static void resumesAfterExtendedSteamOutageWithoutManualRestart(GameTestHelper helper) {
        var machine = (SteamParallelMultiblockMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(CONTROLLER));
        var logic = machine.getRecipeLogic();
        var steam = hatch(helper, STEAM).tank;
        var input = hatch(helper, INPUT).tank;
        var output = hatch(helper, OUTPUT).tank;

        // Outage invariant: with no steam the batch may not run or advance, and neither the process
        // input nor the output may change. The monitor is armed only after the machine has stopped,
        // because the drain itself happens on a tick that may still be working.
        boolean[] outage = {false};
        int[] stopProgress = {-1};
        helper.onEachTick(() -> {
            if (!outage[0]) return;
            helper.assertFalse(logic.isWorking(), "Machine must not run during the extended outage; "
                    + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0)));
            helper.assertTrue(logic.getProgress() <= stopProgress[0],
                    "Progress must not advance without steam; "
                            + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0)));
            helper.assertTrue(steam.getFluidInTank(0).isEmpty(), "The outage steam tank must stay empty; "
                    + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0)));
            helper.assertTrue(input.getFluidInTank(0).isEmpty(), "The outage must not touch the process input; "
                    + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0)));
            helper.assertTrue(output.getFluidInTank(0).isEmpty(), "The outage must not emit LPG; "
                    + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0)));
        });

        long[] cutTick = {-1};
        long[] refillTick = {-1};
        int[] cutProgress = {-1};
        int[] cutSteam = {-1};
        String[] statusAtRefill = {"-"};

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for steam centrifuge formation"))
                .thenExecute(() -> {
                    helper.assertTrue(output.getFluidInTank(0).isEmpty(), "Output hatch must start empty");
                    helper.assertTrue(steam.fill(GTMaterials.Steam.getFluid(STEAM_MB), FluidAction.EXECUTE) == STEAM_MB,
                            "Steam hatch must accept the one-batch steam fixture");
                    helper.assertTrue(input.fill(GTMaterials.Butane.getFluid(BUTANE_MB), FluidAction.EXECUTE) == BUTANE_MB,
                            "Fluid input must accept four butane portions");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the four-parallel batch to start; "
                        + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0))))
                .thenExecute(() -> {
                    helper.assertTrue(input.getFluidInTank(0).isEmpty(),
                            "The batch start must consume all four butane portions; "
                                    + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0)));
                    var recipe = logic.getLastRecipe();
                    helper.assertTrue(recipe != null && recipe.parallels == 4,
                            "Four portions must start a real four-parallel batch; "
                                    + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0)));
                    helper.assertTrue(logic.getDuration() == 7,
                            "The modified batch must take seven ticks; "
                                    + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0)));
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(logic.isWorking(), "Batch stopped before the mid-progress steam cut; "
                            + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0)));
                    helper.assertTrue(logic.getProgress() >= 2 && logic.getProgress() <= 4,
                            "Waiting for progress two through four before cutting steam; "
                                    + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0)));
                })
                .thenExecute(() -> {
                    helper.assertTrue(logic.isWorking(), "Batch finished before the single steam cut; "
                            + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0)));
                    int progress = logic.getProgress();
                    helper.assertTrue(progress >= 2 && progress <= 4,
                            "The single steam cut must land between progress two and four; "
                                    + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0)));
                    FluidStack stored = steam.getFluidInTank(0);
                    int storedAmount = stored.getAmount();
                    helper.assertTrue(storedAmount > 0 && stored.getFluid() == GTMaterials.Steam.getFluid(),
                            "The steam hatch must still hold the rest of the batch at the cut; "
                                    + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0)));
                    // An input-only hatch rejects the external drain; remove the whole remainder
                    // through its internal physical storage exactly once.
                    FluidStack drained = steam.drainInternal(
                            new FluidStack(GTMaterials.Steam.getFluid(), storedAmount), FluidAction.EXECUTE);
                    helper.assertTrue(drained.getAmount() == storedAmount,
                            "Draining all " + storedAmount + " mB of steam must succeed, removed " + drained.getAmount());
                    helper.assertTrue(steam.getFluidInTank(0).isEmpty(), "Steam supply must be empty after the cut");
                    cutTick[0] = helper.getLevel().getGameTime();
                    cutProgress[0] = progress;
                    cutSteam[0] = storedAmount;
                })
                .thenWaitUntil(() -> helper.assertFalse(logic.isWorking(), "The machine must stop without steam; "
                        + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0))))
                .thenExecute(() -> {
                    stopProgress[0] = logic.getProgress();
                    outage[0] = true;
                })
                .thenIdle(OUTAGE_TICKS)
                .thenExecute(() -> {
                    long now = helper.getLevel().getGameTime();
                    helper.assertTrue(now - cutTick[0] >= OUTAGE_TICKS,
                            "The steam starvation must last at least " + OUTAGE_TICKS + " server ticks, was "
                                    + (now - cutTick[0]));
                    helper.assertFalse(logic.isWorking(), "Machine must not resume before steam is restored; "
                            + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0)));
                    helper.assertTrue(steam.getFluidInTank(0).isEmpty(), "Steam must stay empty immediately before the refill");
                    helper.assertTrue(input.getFluidInTank(0).isEmpty(), "The outage must not reinsert process input");
                    helper.assertTrue(output.getFluidInTank(0).isEmpty(), "No LPG may exist before steam is restored; "
                            + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0)));
                    statusAtRefill[0] = logic.getStatus().name();

                    // Restore steam only: never toggle working and never reinsert butane.
                    outage[0] = false;
                    helper.assertTrue(steam.fill(GTMaterials.Steam.getFluid(STEAM_MB), FluidAction.EXECUTE) == STEAM_MB,
                            "Steam hatch must accept the clean refill");
                    refillTick[0] = helper.getLevel().getGameTime();
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Restored steam alone must auto-resume the batch; "
                        + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0))))
                .thenWaitUntil(() -> helper.assertTrue(output.getFluidInTank(0).isFluidStackIdentical(
                                GTMaterials.LPG.getFluid(LPG_MB)),
                        "Expected exactly " + LPG_MB + " mB LPG after the refill; "
                                + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0))))
                .thenExecute(() -> {
                    helper.assertTrue(input.getFluidInTank(0).isEmpty(),
                            "Resuming must not consume or require extra butane; "
                                    + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0)));
                    int steamLeft = steam.getFluidInTank(0).getAmount();
                    helper.assertTrue(steamLeft < STEAM_MB,
                            "The resumed batch must actually consume refilled steam, left " + steamLeft + " mB");
                    helper.assertTrue(output.getFluidInTank(0).isFluidStackIdentical(GTMaterials.LPG.getFluid(LPG_MB)),
                            "Output must be exactly one batch of LPG; "
                                    + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0)));
                    GTCEu.LOGGER.info(
                            "Steam extended outage: cutProgress={} cutSteam={}mB outageTicks={} statusAtRefill={} refill={}mB steamLeft={}mB lpg={}mB",
                            cutProgress[0], cutSteam[0], refillTick[0] - cutTick[0], statusAtRefill[0], STEAM_MB, steamLeft,
                            LPG_MB);
                })
                .thenIdle(SETTLE_TICKS)
                .thenExecute(() -> {
                    helper.assertTrue(output.getFluidInTank(0).isFluidStackIdentical(GTMaterials.LPG.getFluid(LPG_MB)),
                            "The completed batch must not duplicate or reroll after " + SETTLE_TICKS + " ticks; "
                                    + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0)));
                    helper.assertTrue(input.getFluidInTank(0).isEmpty(), "No extra butane may be consumed after completion; "
                            + state(machine, input.getFluidInTank(0), steam.getFluidInTank(0), output.getFluidInTank(0)));
                    helper.assertTrue(machine.isFormed(), "Machine must remain formed through the regression");
                })
                .thenSucceed();
    }

    private static FluidHatchPartMachine hatch(GameTestHelper helper, BlockPos pos) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(machine instanceof FluidHatchPartMachine, "Expected a fluid hatch at " + pos);
        return (FluidHatchPartMachine) machine;
    }

    private static String state(SteamParallelMultiblockMachine machine, FluidStack input, FluidStack steam,
            FluidStack output) {
        var logic = machine.getRecipeLogic();
        var recipe = logic.getLastRecipe();
        return "status=" + logic.getStatus().name() +
                " workingEnabled=" + logic.isWorkingEnabled() +
                " progress=" + logic.getProgress() + "/" + logic.getDuration() +
                " parallels=" + (recipe == null ? -1 : recipe.parallels) +
                " input=" + input.getAmount() + "mB" +
                " steam=" + steam.getAmount() + "mB" +
                " output=" + output.getAmount() + "mB";
    }
}
