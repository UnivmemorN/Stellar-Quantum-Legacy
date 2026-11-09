package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Pending-delivery persistence for the steam centrifuge output-retry rule.
 *
 * <p><b>Measured:</b> the real 1280 mB butane is charged once, 378 mB of the 756 mB steam supply is
 * paid, exactly 1480 mB LPG lands in the real outlet, and the remaining 378 mB steam is unchanged
 * after a structure detach/reform or a full controller block-entity NBT reload. <b>Test-only:</b> the
 * full-water outlet blocker, the gearbox break used to force a real structure invalidation, and
 * the NBT round-trip helper. <b>Both tests deliberately supply twice the steam needed for one
 * batch:</b> a double steam charge on the retried delivery would consume the second 378 mB and be
 * visible immediately.</p>
 *
 * <p>No production retry-patch field is read; only the real controller lifecycle, parts and
 * part-owned tanks are observed.</p>
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SteamOutputRetryPersistenceTest {
    private static final String TEMPLATE = "steam_centrifuge";
    private static final int BUTANE_MB = 1280;
    private static final int STEAM_MB = 756;
    private static final int LPG_MB = 1480;
    private static final int STEAM_AFTER_ONE_BATCH = 378;
    private static final int BLOCKED_WAIT_TICKS = 30;
    private static final int POST_DELIVERY_TICKS = 40;

    @GameTest(template = TEMPLATE, batch = "steam_output_retry_persistence", timeoutTicks = 1200)
    public static void pendingBatchSurvivesStructureDetachAndReform(GameTestHelper helper) {
        var rig = SteamOutputRetryRig.single(helper);
        int[] capacity = {0};
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the steam centrifuge to form; " + rig.describe()))
                .thenExecute(() -> {
                    rig.fillSteam(helper, STEAM_MB);
                    rig.fillButane(helper, BUTANE_MB);
                })
                .thenWaitUntil(() -> {
                    int progress = rig.logic().getProgress();
                    helper.assertTrue(rig.logic().isWorking() && progress >= 1 && progress <= 3,
                            "Waiting for progress 1..3 before installing the outlet blocker; " + rig.describe());
                })
                .thenExecute(() -> {
                    capacity[0] = rig.fluidOutput().getTankCapacity(0);
                    helper.assertTrue(rig.fluidOutput().fillInternal(
                                    GTMaterials.Water.getFluid(capacity[0]), FluidAction.EXECUTE) == capacity[0],
                            "The test must fill the real outlet with incompatible water; " + rig.describe());
                })
                .thenIdle(BLOCKED_WAIT_TICKS)
                .thenExecute(() -> {
                    helper.assertTrue(rig.lpg() == 0,
                            "The paid batch must wait for the outlet; " + rig.describe());
                    helper.assertTrue(rig.fluidOutput().getFluidInTank(0)
                                    .isFluidStackIdentical(GTMaterials.Water.getFluid(capacity[0])),
                            "The outlet must still be blocked by water; " + rig.describe());
                    helper.assertTrue(rig.fluidInput().getFluidInTank(0).isEmpty(),
                            "All 1280 mB butane must be debited exactly once before the detach; " + rig.describe());
                    helper.assertTrue(rig.steamAmount() == STEAM_AFTER_ONE_BATCH,
                            "The batch must pay exactly 378 mB and keep the second 378 mB supply; " + rig.describe());
                })
                .thenExecute(() -> helper.setBlock(SteamOutputRetryRig.GEARBOX, Blocks.AIR))
                .thenWaitUntil(() -> helper.assertFalse(rig.machine().isFormed(),
                        "Breaking the bronze gearbox must invalidate the real structure; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.fluidOutput().getFluidInTank(0)
                                    .isFluidStackIdentical(GTMaterials.Water.getFluid(capacity[0])),
                            "Structure invalidation must not remove the real output blocker; " + rig.describe());
                    helper.assertTrue(rig.fluidInput().getFluidInTank(0).isEmpty(),
                            "Structure invalidation must not replace the paid butane; " + rig.describe());
                    helper.assertTrue(rig.steamAmount() == STEAM_AFTER_ONE_BATCH,
                            "Structure invalidation must not charge or refund steam; " + rig.describe());
                })
                .thenExecute(() -> helper.setBlock(SteamOutputRetryRig.GEARBOX,
                        GTBlocks.CASING_BRONZE_GEARBOX.get()))
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Restoring the gearbox must reform the real structure; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.lpg() == 0,
                            "Reforming while the outlet is blocked must not deliver LPG early; " + rig.describe());
                    helper.assertTrue(rig.fluidOutput().drain(Integer.MAX_VALUE, FluidAction.EXECUTE).getAmount()
                                    == capacity[0],
                            "The test must clear the real water blocker after reformation; " + rig.describe());
                    helper.assertTrue(rig.fluidOutput().getFluidInTank(0).isEmpty(),
                            "The outlet must be empty after clearing the blocker");
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.lpg() == LPG_MB,
                        "The pending batch must survive structure detach/reform and deliver exactly " + LPG_MB
                                + " mB once; " + rig.describe()))
                .thenIdle(POST_DELIVERY_TICKS)
                .thenExecute(() -> {
                    helper.assertTrue(rig.fluidOutput().getFluidInTank(0)
                                    .isFluidStackIdentical(GTMaterials.LPG.getFluid(LPG_MB)),
                            "The reformed machine must hold exactly " + LPG_MB + " mB LPG; " + rig.describe());
                    helper.assertTrue(rig.fluidInput().getFluidInTank(0).isEmpty(),
                            "The retried delivery must not re-debit butane; " + rig.describe());
                    helper.assertTrue(rig.steamAmount() == STEAM_AFTER_ONE_BATCH,
                            "The retried delivery must not consume the second 378 mB steam charge; " + rig.describe());
                    helper.assertFalse(rig.logic().isWorking(),
                            "No next batch may start without another butane charge; " + rig.describe());
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, batch = "steam_output_retry_persistence", timeoutTicks = 1600)
    public static void pendingBatchSurvivesControllerSaveAndReload(GameTestHelper helper) {
        var rig = SteamOutputRetryRig.single(helper);
        CompoundTag[] saved = {null};
        int[] capacity = {0};
        var original = new Object[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the steam centrifuge to form; " + rig.describe()))
                .thenExecute(() -> {
                    original[0] = rig.machine();
                    rig.fillSteam(helper, STEAM_MB);
                    rig.fillButane(helper, BUTANE_MB);
                })
                .thenWaitUntil(() -> {
                    int progress = rig.logic().getProgress();
                    helper.assertTrue(rig.logic().isWorking() && progress >= 1 && progress <= 3,
                            "Waiting for progress 1..3 before installing the outlet blocker; " + rig.describe());
                })
                .thenExecute(() -> {
                    capacity[0] = rig.fluidOutput().getTankCapacity(0);
                    helper.assertTrue(rig.fluidOutput().fillInternal(
                                    GTMaterials.Water.getFluid(capacity[0]), FluidAction.EXECUTE) == capacity[0],
                            "The test must fill the real outlet with incompatible water; " + rig.describe());
                })
                .thenIdle(BLOCKED_WAIT_TICKS)
                .thenExecute(() -> {
                    helper.assertTrue(rig.lpg() == 0,
                            "The paid batch must wait for the outlet; " + rig.describe());
                    helper.assertTrue(rig.fluidOutput().getFluidInTank(0)
                                    .isFluidStackIdentical(GTMaterials.Water.getFluid(capacity[0])),
                            "The outlet must still be blocked by water; " + rig.describe());
                    helper.assertTrue(rig.fluidInput().getFluidInTank(0).isEmpty(),
                            "All 1280 mB butane must be debited exactly once before saving; " + rig.describe());
                    helper.assertTrue(rig.steamAmount() == STEAM_AFTER_ONE_BATCH,
                            "The batch must pay exactly 378 mB and keep the second 378 mB supply; " + rig.describe());
                    saved[0] = SteamOutputRetryRig.saveController(helper);
                    helper.assertFalse(saved[0].isEmpty(),
                            "Saving the real controller must produce a non-empty full NBT tag");
                })
                .thenExecute(() -> {
                    var restored = SteamOutputRetryRig.reloadController(helper, saved[0]);
                    helper.assertTrue(restored != original[0],
                            "The NBT round trip must create a fresh controller instance");
                })
                .thenWaitUntil(() -> {
                    var restored = SteamOutputRetryRig.controller(helper);
                    helper.assertTrue(restored.isFormed() && restored.getParts().size() >= 5,
                            "Waiting for the reloaded controller's native structure scan to reattach the real parts; "
                                    + SteamOutputRetryRig.describe(restored));
                })
                .thenExecute(() -> {
                    var reloaded = SteamOutputRetryRig.single(helper);
                    helper.assertTrue(reloaded.lpg() == 0,
                            "The reloaded controller must not deliver LPG while the real outlet is blocked; "
                                    + reloaded.describe());
                    helper.assertTrue(reloaded.fluidOutput().getFluidInTank(0)
                                    .isFluidStackIdentical(GTMaterials.Water.getFluid(capacity[0])),
                            "The real output blocker must survive the controller reload; " + reloaded.describe());
                    helper.assertTrue(reloaded.fluidInput().getFluidInTank(0).isEmpty(),
                            "The reload must not restore or re-debit the already paid butane; "
                                    + reloaded.describe());
                    helper.assertTrue(reloaded.steamAmount() == STEAM_AFTER_ONE_BATCH,
                            "The reload must not charge or refund steam; " + reloaded.describe());
                    helper.assertTrue(reloaded.fluidOutput().drain(Integer.MAX_VALUE, FluidAction.EXECUTE)
                                    .getAmount() == capacity[0],
                            "The test must clear the real water blocker after the reload; " + reloaded.describe());
                    helper.assertTrue(reloaded.fluidOutput().getFluidInTank(0).isEmpty(),
                            "The reloaded outlet must be empty after clearing the blocker");
                })
                .thenWaitUntil(() -> {
                    var reloaded = SteamOutputRetryRig.single(helper);
                    helper.assertTrue(reloaded.lpg() == LPG_MB,
                            "The pending batch must survive the controller NBT reload and deliver exactly "
                                    + LPG_MB + " mB once; " + reloaded.describe());
                })
                .thenIdle(POST_DELIVERY_TICKS)
                .thenExecute(() -> {
                    var reloaded = SteamOutputRetryRig.single(helper);
                    helper.assertTrue(reloaded.fluidOutput().getFluidInTank(0)
                                    .isFluidStackIdentical(GTMaterials.LPG.getFluid(LPG_MB)),
                            "The reloaded machine must hold exactly " + LPG_MB + " mB LPG; "
                                    + reloaded.describe());
                    helper.assertTrue(reloaded.fluidInput().getFluidInTank(0).isEmpty(),
                            "The retried delivery must not re-debit butane after reload; " + reloaded.describe());
                    helper.assertTrue(reloaded.steamAmount() == STEAM_AFTER_ONE_BATCH,
                            "The retried delivery must not consume the second 378 mB steam charge after reload; "
                                    + reloaded.describe());
                    helper.assertFalse(reloaded.logic().isWorking(),
                            "No next batch may start after the reloaded pending delivery; " + reloaded.describe());
                })
                .thenSucceed();
    }
}
