package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.common.data.GTMaterials;
import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Real steam-centrifuge acceptance for the output-retry rule.
 *
 * <p><b>Measured:</b> 1280 mB butane is really debited once, 378 mB steam is really paid, and
 * exactly 1480 mB LPG is really inserted into the real output hatch. <b>Test-only:</b> the
 * incompatible full-water blockers and the deliberate outage/refill timing. The batch itself, its
 * tank contents and the machine lifecycle are the shipped GTM/addon machines.</p>
 *
 * <p>These tests use only {@link SteamOutputRetryRig}'s public machine accessors; they do not
 * inspect any field introduced by the in-progress production retry patch.</p>
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SteamOutputRetryFluidTest {
    private static final String TEMPLATE = "steam_centrifuge";
    private static final int BUTANE_MB = 1280;
    private static final int STEAM_MB = 378;
    private static final int LPG_MB = 1480;
    private static final int BLOCKED_WAIT_TICKS = 30;
    private static final int POST_DELIVERY_TICKS = 40;

    @GameTest(template = TEMPLATE, batch = "steam_output_retry_fluid", timeoutTicks = 600)
    public static void paysExactFourParallelButaneBatch(GameTestHelper helper) {
        var rig = SteamOutputRetryRig.single(helper);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the steam centrifuge to form; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.fluidOutput().getFluidInTank(0).isEmpty(),
                            "The output hatch must start empty; " + rig.describe());
                    rig.fillSteam(helper, STEAM_MB);
                    rig.fillButane(helper, BUTANE_MB);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.logic().isWorking(),
                        "Waiting for the admitted batch to start; " + rig.describe()))
                .thenExecute(() -> {
                    var recipe = rig.logic().getLastRecipe();
                    helper.assertTrue(recipe != null && recipe.parallels == 4,
                            "1280 mB butane must start exactly four parallels, found "
                                    + (recipe == null ? "no recipe" : recipe.parallels) + "; " + rig.describe());
                    helper.assertTrue(rig.fluidInput().getFluidInTank(0).isEmpty(),
                            "Starting the batch must debit all 1280 mB butane exactly once; " + rig.describe());
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.lpg() == LPG_MB,
                        "Waiting for exactly " + LPG_MB + " mB LPG from an actual insertion; " + rig.describe()))
                .thenIdle(POST_DELIVERY_TICKS)
                .thenExecute(() -> {
                    helper.assertTrue(rig.fluidOutput().getFluidInTank(0)
                                    .isFluidStackIdentical(GTMaterials.LPG.getFluid(LPG_MB)),
                            "The output must hold exactly " + LPG_MB + " mB LPG, no duplicate or residue; "
                                    + rig.describe());
                    helper.assertTrue(rig.fluidInput().getFluidInTank(0).isEmpty(),
                            "No butane may be refunded or re-debited after the batch; " + rig.describe());
                    helper.assertTrue(rig.steamAmount() == 0,
                            "The batch must really pay 378 mB steam and no more; " + rig.describe());
                    helper.assertFalse(rig.logic().isWorking(),
                            "No second run may start without another butane charge; " + rig.describe());
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, batch = "steam_output_retry_fluid", timeoutTicks = 900)
    public static void deliversExactlyOnceAfterBlockedOutletAndPreemptiveRefill(GameTestHelper helper) {
        var rig = SteamOutputRetryRig.single(helper);
        int[] capacity = {0};
        boolean[] blocked = {false};
        long[] firstLpgTick = {-1};

        helper.onEachTick(() -> {
            if (blocked[0]) {
                helper.assertTrue(rig.lpg() == 0,
                        "A completed pending batch must not emit LPG while the incompatible water blocker is present; "
                                + rig.describe());
            }
            int lpg = rig.lpg();
            helper.assertTrue(lpg <= LPG_MB,
                    "The output must never exceed the one-batch total " + LPG_MB + " mB; " + rig.describe());
            if (lpg > 0 && firstLpgTick[0] < 0) firstLpgTick[0] = helper.getLevel().getGameTime();
        });

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the steam centrifuge to form; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.fluidOutput().getFluidInTank(0).isEmpty(),
                            "The output hatch must start empty; " + rig.describe());
                    rig.fillSteam(helper, STEAM_MB);
                    rig.fillButane(helper, BUTANE_MB);
                })
                .thenWaitUntil(() -> {
                    int progress = rig.logic().getProgress();
                    helper.assertTrue(rig.logic().isWorking() && progress >= 1 && progress <= 3,
                            "Waiting for progress 1..3 of the seven-tick batch; " + rig.describe());
                })
                .thenExecute(() -> {
                    helper.assertTrue(rig.logic().isWorking(),
                            "The output blocker must be installed while the batch is still running; " + rig.describe());
                    capacity[0] = rig.fluidOutput().getTankCapacity(0);
                    helper.assertTrue(capacity[0] > 0, "The output hatch must have a real capacity");
                    helper.assertTrue(rig.fluidOutput().fillInternal(
                                    GTMaterials.Water.getFluid(capacity[0]), FluidAction.EXECUTE) == capacity[0],
                            "The test must fill the real output hatch with incompatible water; " + rig.describe());
                    helper.assertTrue(rig.fluidOutput().getFluidInTank(0)
                                    .isFluidStackIdentical(GTMaterials.Water.getFluid(capacity[0])),
                            "The output hatch must really contain water at capacity; " + rig.describe());
                    blocked[0] = true;
                })
                .thenIdle(BLOCKED_WAIT_TICKS)
                .thenExecute(() -> {
                    helper.assertTrue(rig.lpg() == 0,
                            "The paid batch must wait for the outlet, not emit into water; " + rig.describe());
                    helper.assertTrue(rig.fluidOutput().getFluidInTank(0)
                                    .isFluidStackIdentical(GTMaterials.Water.getFluid(capacity[0])),
                            "The incompatible blocker must still fill the outlet; " + rig.describe());
                    helper.assertTrue(rig.fluidInput().getFluidInTank(0).isEmpty(),
                            "The batch inputs must already be paid exactly once; " + rig.describe());
                    helper.assertTrue(rig.steamAmount() == 0,
                            "The full 378 mB steam must already be paid while output is blocked; " + rig.describe());
                })
                .thenExecute(() -> {
                    // Drain and refill in the same server tick: the machine never observes a free
                    // outlet, so this is a hard "preempt before delivery" fixture.
                    helper.assertTrue(rig.fluidOutput().drain(Integer.MAX_VALUE, FluidAction.EXECUTE).getAmount()
                                    == capacity[0],
                            "The first preemption must remove the whole water blocker; " + rig.describe());
                    helper.assertTrue(rig.fluidOutput().getFluidInTank(0).isEmpty(),
                            "The outlet must be empty immediately after the preemption drain");
                    helper.assertTrue(rig.fluidOutput().fillInternal(
                                    GTMaterials.Water.getFluid(capacity[0]), FluidAction.EXECUTE) == capacity[0],
                            "The first preemption must refill the incompatible blocker in the same tick; "
                                    + rig.describe());
                    helper.assertTrue(rig.fluidOutput().getFluidInTank(0)
                                    .isFluidStackIdentical(GTMaterials.Water.getFluid(capacity[0])),
                            "The refilled blocker must really be water at capacity; " + rig.describe());
                })
                .thenIdle(BLOCKED_WAIT_TICKS)
                .thenExecute(() -> helper.assertTrue(rig.lpg() == 0,
                        "The pending batch must still wait after the first drain/refill preemption; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.fluidOutput().drain(Integer.MAX_VALUE, FluidAction.EXECUTE).getAmount()
                                    == capacity[0],
                            "The second preemption must remove the whole water blocker; " + rig.describe());
                    helper.assertTrue(rig.fluidOutput().fillInternal(
                                    GTMaterials.Water.getFluid(capacity[0]), FluidAction.EXECUTE) == capacity[0],
                            "The second preemption must refill the incompatible blocker in the same tick; "
                                    + rig.describe());
                })
                .thenIdle(BLOCKED_WAIT_TICKS)
                .thenExecute(() -> helper.assertTrue(rig.lpg() == 0,
                        "The pending batch must still wait after the second drain/refill preemption; "
                                + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.fluidOutput().drain(Integer.MAX_VALUE, FluidAction.EXECUTE).getAmount()
                                    == capacity[0],
                            "The final clearing must remove the whole water blocker; " + rig.describe());
                    helper.assertTrue(rig.fluidOutput().getFluidInTank(0).isEmpty(),
                            "The outlet must be empty after the final clearing; " + rig.describe());
                    blocked[0] = false;
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.lpg() == LPG_MB,
                        "After the outlet is finally free the pending batch must insert exactly " + LPG_MB
                                + " mB LPG once; " + rig.describe()))
                .thenIdle(POST_DELIVERY_TICKS)
                .thenExecute(() -> {
                    helper.assertTrue(rig.fluidOutput().getFluidInTank(0)
                                    .isFluidStackIdentical(GTMaterials.LPG.getFluid(LPG_MB)),
                            "The final outlet must hold exactly " + LPG_MB + " mB LPG; " + rig.describe());
                    helper.assertTrue(rig.fluidInput().getFluidInTank(0).isEmpty(),
                            "The retried batch must not re-debit butane; " + rig.describe());
                    helper.assertTrue(rig.steamAmount() == 0,
                            "The retried batch must not charge steam again; " + rig.describe());
                    helper.assertTrue(firstLpgTick[0] >= 0,
                            "The LPG must come from a real insertion, not a fixture; " + rig.describe());
                    helper.assertFalse(rig.logic().isWorking(),
                            "No next batch may start after the one paid batch; " + rig.describe());
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, batch = "steam_output_retry_fluid", timeoutTicks = 900)
    public static void resumesAfterSteamOutageWithoutReplacingInputs(GameTestHelper helper) {
        var rig = SteamOutputRetryRig.single(helper);
        int[] cutProgress = {-1};
        long[] cutTick = {-1};
        long[] refillTick = {-1};
        boolean[] resumed = {false};

        helper.onEachTick(() -> {
            helper.assertTrue(rig.lpg() <= LPG_MB,
                    "The output must never exceed the one-batch total " + LPG_MB + " mB; " + rig.describe());
            if (refillTick[0] >= 0) {
                helper.assertTrue(rig.fluidInput().getFluidInTank(0).isEmpty(),
                        "Neither the test nor the machine may replace the already paid butane after refill; "
                                + rig.describe());
                if (rig.logic().isWorking() && helper.getLevel().getGameTime() > refillTick[0]) {
                    resumed[0] = true;
                }
            }
        });

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the steam centrifuge to form; " + rig.describe()))
                .thenExecute(() -> {
                    rig.fillSteam(helper, STEAM_MB);
                    rig.fillButane(helper, BUTANE_MB);
                })
                .thenWaitUntil(() -> {
                    int progress = rig.logic().getProgress();
                    helper.assertTrue(rig.logic().isWorking() && progress >= 2 && progress <= 4,
                            "Waiting for progress 2..4 of the seven-tick batch before the steam cut; "
                                    + rig.describe());
                })
                .thenExecute(() -> {
                    helper.assertTrue(rig.logic().isWorking(),
                            "The single steam cut must land while the batch is running; " + rig.describe());
                    int progress = rig.logic().getProgress();
                    helper.assertTrue(progress >= 2 && progress <= 4,
                            "The steam cut must land between progress 2 and 4, found " + progress + "; "
                                    + rig.describe());
                    helper.assertTrue(rig.fluidInput().getFluidInTank(0).isEmpty(),
                            "The batch must already have paid its butane before the outage; " + rig.describe());
                    FluidStack stored = rig.steam().getFluidInTank(0);
                    int storedAmount = stored.getAmount();
                    helper.assertTrue(storedAmount > 0 && stored.getFluid() == GTMaterials.Steam.getFluid(),
                            "The steam hatch must really hold steam at the cut; " + rig.describe());
                    // External IFluidHandler.drain is rejected by an input-only hatch; exercise the
                    // internal physical storage exactly once, like the existing acceptance probe.
                    helper.assertTrue(rig.steam().drainInternal(
                                    new FluidStack(GTMaterials.Steam.getFluid(), storedAmount), FluidAction.EXECUTE)
                                    .getAmount() == storedAmount,
                            "The internal steam cut must remove all " + storedAmount + " mB; " + rig.describe());
                    helper.assertTrue(rig.steam().getFluidInTank(0).isEmpty(),
                            "The steam supply must be empty after the cut; " + rig.describe());
                    cutProgress[0] = progress;
                    cutTick[0] = helper.getLevel().getGameTime();
                })
                .thenIdle(BLOCKED_WAIT_TICKS)
                .thenExecute(() -> {
                    helper.assertTrue(rig.steam().getFluidInTank(0).isEmpty(),
                            "Steam must stay empty for the whole outage; " + rig.describe());
                    helper.assertTrue(cutTick[0] >= 0
                                    && helper.getLevel().getGameTime() - cutTick[0] >= BLOCKED_WAIT_TICKS,
                            "The measured outage must last at least " + BLOCKED_WAIT_TICKS + " ticks; "
                                    + rig.describe());
                    helper.assertTrue(rig.lpg() == 0,
                            "No output may appear while the steam supply is empty; " + rig.describe());
                    helper.assertTrue(rig.fluidInput().getFluidInTank(0).isEmpty(),
                            "The outage must not replace or refund the paid butane; " + rig.describe());
                })
                .thenExecute(() -> {
                    helper.assertTrue(rig.steam().getFluidInTank(0).isEmpty(),
                            "Steam must still be empty immediately before the refill; " + rig.describe());
                    helper.assertTrue(rig.steam().fill(GTMaterials.Steam.getFluid(STEAM_MB), FluidAction.EXECUTE)
                                    == STEAM_MB,
                            "The steam hatch must accept the clean refill; " + rig.describe());
                    refillTick[0] = helper.getLevel().getGameTime();
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(resumed[0],
                            "After the refill the machine must resume working without a manual start; "
                                    + rig.describe());
                    helper.assertTrue(rig.lpg() == LPG_MB,
                            "The resumed paid batch must deliver exactly " + LPG_MB + " mB LPG; " + rig.describe());
                })
                .thenIdle(POST_DELIVERY_TICKS)
                .thenExecute(() -> {
                    helper.assertTrue(rig.fluidOutput().getFluidInTank(0)
                                    .isFluidStackIdentical(GTMaterials.LPG.getFluid(LPG_MB)),
                            "The resumed batch must not duplicate or lose LPG; " + rig.describe());
                    helper.assertTrue(rig.fluidInput().getFluidInTank(0).isEmpty(),
                            "The resumed batch must not require a replaced butane charge; " + rig.describe());
                    helper.assertTrue(rig.steamAmount() >= 0 && rig.steamAmount() <= STEAM_MB,
                            "Steam accounting must stay within the single refill; " + rig.describe());
                    helper.assertTrue(cutProgress[0] >= 2 && cutProgress[0] <= 4,
                            "The measured cut progress must remain 2..4, found " + cutProgress[0]);
                    helper.assertFalse(rig.logic().isWorking(),
                            "No extra run may start after the resumed paid batch; " + rig.describe());
                })
                .thenSucceed();
    }
}
