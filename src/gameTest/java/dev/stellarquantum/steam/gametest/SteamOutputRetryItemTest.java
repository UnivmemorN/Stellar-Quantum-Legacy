package dev.stellarquantum.steam.gametest;

import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Isolated single-controller item/probabilistic output-retry acceptance for the steam centrifuge.
 *
 * <p><b>Measured:</b> the real test-only centrifuge recipe debits four cobblestone once and 1320 mB
 * steam once, then really inserts four andesite and exactly one flint into the real item output
 * bus after the blocker is removed. <b>Test-only:</b> the
 * {@code centrifuge/output_retry_probe_a} data-pack recipe and the incompatible full-cobblestone
 * bus blocker. The 25% flint entry is rolled over four parallels, which GTM's OR chance logic
 * turns into exactly one guaranteed roll, so this test is deterministic and a lost, duplicated or
 * re-rolled delivery changes the exact count.</p>
 *
 * <p>No field or class from the production retry patch is referenced; only the real recipe logic,
 * bus, hatch and controller are observed. This batch is independent of the shared-wall competition
 * fixture so item coverage remains isolated from that geometry.</p>
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SteamOutputRetryItemTest {
    private static final String TEMPLATE = "steam_centrifuge";
    private static final int FEED = 4;
    private static final int CIRCUIT = 32;
    private static final int STEAM_SUPPLY = 4000;
    private static final int STEAM_USED = 1320;
    private static final int PRIMARY = 4;
    private static final int BYPRODUCT = 1;
    private static final int POST_DELIVERY_TICKS = 40;

    @GameTest(template = TEMPLATE, batch = "steam_output_retry_item", timeoutTicks = 900)
    public static void deliversItemAndChanceOutputsExactlyOnceAfterBlockedBus(GameTestHelper helper) {
        var rig = SteamOutputRetryRig.single(helper);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the steam centrifuge to form; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.itemOutput().getSlots() == 4,
                            "The real steam output bus must expose four slots, found "
                                    + rig.itemOutput().getSlots() + "; " + rig.describe());
                    rig.fillSteam(helper, STEAM_SUPPLY);
                    rig.loadItemBatch(helper, FEED, CIRCUIT);
                })
                .thenWaitUntil(() -> {
                    int progress = rig.logic().getProgress();
                    helper.assertTrue(rig.logic().isWorking() && progress >= 1 && progress <= 10,
                            "Waiting for progress 1..10 of the thirty-tick item batch; " + rig.describe());
                })
                .thenExecute(() -> {
                    for (int slot = 0; slot < rig.itemOutput().getSlots(); slot++) {
                        SteamOutputRetryRig.fillStack(rig.itemOutput(), slot, Items.COBBLESTONE, 64);
                    }
                    helper.assertTrue(SteamOutputRetryRig.count(rig.itemOutput(), Items.COBBLESTONE)
                                    == 64 * rig.itemOutput().getSlots(),
                            "The test must fill every real item output slot with the incompatible blocker; "
                                    + rig.describe());
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertTrue(SteamOutputRetryRig.count(rig.itemOutput(), Items.ANDESITE) == 0
                                    && SteamOutputRetryRig.count(rig.itemOutput(), Items.FLINT) == 0,
                            "The paid item batch must not emit into the full incompatible output bus; "
                                    + rig.describe());
                    helper.assertTrue(rig.itemInput().getStackInSlot(0).isEmpty(),
                            "The batch must debit all four cobblestone exactly once; " + rig.describe());
                    helper.assertTrue(rig.steamAmount() == STEAM_SUPPLY - STEAM_USED,
                            "The item batch must pay exactly " + STEAM_USED + " mB steam once; "
                                    + rig.describe());
                })
                .thenExecute(() -> {
                    SteamOutputRetryRig.clearSlots(rig.itemOutput(), 0);
                    helper.assertTrue(SteamOutputRetryRig.count(rig.itemOutput(), Items.COBBLESTONE) == 0,
                            "Clearing the real output bus must remove every blocker item; " + rig.describe());
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        SteamOutputRetryRig.count(rig.itemOutput(), Items.ANDESITE) == PRIMARY
                                && SteamOutputRetryRig.count(rig.itemOutput(), Items.FLINT) == BYPRODUCT,
                        "The pending item batch must deliver exactly " + PRIMARY + " andesite and "
                                + BYPRODUCT + " flint after the bus is cleared; " + rig.describe()))
                .thenIdle(POST_DELIVERY_TICKS)
                .thenExecute(() -> {
                    helper.assertTrue(SteamOutputRetryRig.count(rig.itemOutput(), Items.ANDESITE) == PRIMARY,
                            "The guaranteed primary must be delivered exactly once; " + rig.describe());
                    helper.assertTrue(SteamOutputRetryRig.count(rig.itemOutput(), Items.FLINT) == BYPRODUCT,
                            "The four-parallel 25% chance entry must settle to exactly one flint; "
                                    + rig.describe());
                    for (int slot = 0; slot < rig.itemOutput().getSlots(); slot++) {
                        var stack = rig.itemOutput().getStackInSlot(slot);
                        helper.assertTrue(stack.isEmpty() || stack.is(Items.ANDESITE) || stack.is(Items.FLINT),
                                "Only the declared outputs may remain in the real bus, found " + stack + "; "
                                        + rig.describe());
                    }
                    helper.assertTrue(rig.itemInput().getStackInSlot(0).isEmpty(),
                            "The retried delivery must not re-debit cobblestone; " + rig.describe());
                    helper.assertTrue(rig.steamAmount() == STEAM_SUPPLY - STEAM_USED,
                            "The retried delivery must not charge extra steam; " + rig.describe());
                    helper.assertFalse(rig.logic().isWorking(),
                            "No next item batch may start after the one paid batch; " + rig.describe());
                })
                .thenSucceed();
    }
}
