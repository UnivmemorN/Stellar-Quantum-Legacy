package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.common.data.GTMaterials;
import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Two real steam centrifuges competing for one physically shared output part each for fluid and
 * for items.
 *
 * <p><b>Measured:</b> each controller really pays its own butane and steam once; the one shared LV
 * fluid hatch really receives the two distinct LPG amounts (four-parallel 1480 mB and
 * three-parallel 1110 mB); the one shared steam item bus really receives the two distinct item
 * batches (four andesite + one flint, four diorite + one coal). <b>Test-only:</b> the two
 * {@code centrifuge/output_retry_probe_*} recipes, the water/cobblestone blockers and the
 * shared-wall arrangement. The shared parts and their inventories are real GTM parts; no
 * test-only recipe handler is injected.</p>
 *
 * <p>The four-parallel 25% byproducts aggregate to exactly one guaranteed roll each under GTM's
 * OR chance logic. That makes the probabilistic entries deterministic for this fixture while still
 * proving the rolled entry is settled once: a lost or duplicated delivery changes the exact item
 * count.</p>
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SteamOutputRetryCompetitionTest {
    private static final String TEMPLATE = "utility_void_17";
    private static final int FLUID_A_BUTANE = 1280;
    private static final int FLUID_B_BUTANE = 960;
    private static final int FLUID_A_LPG = 1480;
    private static final int FLUID_B_LPG = 1110;
    private static final int FLUID_A_STEAM = 378;
    private static final int FLUID_B_STEAM = 280;
    private static final int STEAM_SUPPLY = 2000;

    private static final int ITEM_FEED = 4;
    private static final int ITEM_STEAM_SUPPLY = 4000;
    private static final int ITEM_STEAM_USED = 1320;
    private static final int ITEM_PRIMARY = 4;
    private static final int ITEM_BYPRODUCT = 1;
    private static final int ITEM_CIRCUIT_A = 32;
    private static final int ITEM_CIRCUIT_B = 31;

    @GameTest(template = TEMPLATE, batch = "steam_output_retry_competition", timeoutTicks = 1800)
    public static void twoControllersShareFluidOutletAndDeliverDistinctPendingAmounts(GameTestHelper helper) {
        var pair = SteamOutputRetryRig.sharedPair(helper);
        int[] capacity = {0};
        int[] prefill = {0};
        int[] first = {-1};
        int[] second = {-1};

        helper.onEachTick(() -> {
            int capacityNow = pair.sharedFluidCapacity();
            helper.assertTrue(pair.sharedFluid().getFluidInTank(0).getAmount() <= capacityNow,
                    "The shared fluid outlet must never be overfilled; " + pair.describe());
        });

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(pair.machineA().isFormed() && pair.machineB().isFormed(),
                        "Waiting for both shared-wall steam centrifuges to form; " + pair.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(SteamOutputRetryRig.sharedPartControllerCount(helper, pair.sharedFluidPos()) == 2,
                            "The shared LV fluid outlet must really be owned by both controllers, found "
                                    + SteamOutputRetryRig.sharedPartControllerCount(helper, pair.sharedFluidPos())
                                    + "; " + pair.describe());
                    helper.assertTrue(SteamOutputRetryRig.sharedPartControllerCount(helper, pair.sharedItemPos()) == 2,
                            "The shared item output bus must really be owned by both controllers, found "
                                    + SteamOutputRetryRig.sharedPartControllerCount(helper, pair.sharedItemPos())
                                    + "; " + pair.describe());
                    helper.assertTrue(pair.sharedFluid().getFluidInTank(0).isEmpty(),
                            "The shared fluid outlet must start empty; " + pair.describe());
                    pair.fillSteam(helper, true, STEAM_SUPPLY);
                    pair.fillButane(helper, true, FLUID_A_BUTANE);
                    pair.fillSteam(helper, false, STEAM_SUPPLY);
                    pair.fillButane(helper, false, FLUID_B_BUTANE);
                })
                .thenWaitUntil(() -> helper.assertTrue(pair.logicA().isWorking() && pair.logicB().isWorking()
                                && pair.logicA().getProgress() >= 1 && pair.logicB().getProgress() >= 1,
                        "Waiting for both admitted batches to start; " + pair.describe()))
                .thenExecute(() -> {
                    capacity[0] = pair.sharedFluidCapacity();
                    helper.assertTrue(capacity[0] > FLUID_A_LPG,
                            "The shared LV fluid outlet must have room for the first batch, capacity " + capacity[0]);
                    helper.assertTrue(pair.sharedFluid().fillInternal(
                                    GTMaterials.Water.getFluid(capacity[0]), FluidAction.EXECUTE) == capacity[0],
                            "The test must fill the shared outlet with incompatible water while both batches run; "
                                    + pair.describe());
                    prefill[0] = capacity[0] - FLUID_A_LPG;
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(pair.sharedLpg() == 0,
                            "Neither paid batch may emit LPG into the incompatible full water outlet; "
                                    + pair.describe());
                    helper.assertTrue(pair.sharedFluid().getFluidInTank(0)
                                    .isFluidStackIdentical(GTMaterials.Water.getFluid(capacity[0])),
                            "The shared outlet must still be blocked by water; " + pair.describe());
                    helper.assertTrue(pair.fluidInputA().getFluidInTank(0).isEmpty()
                                    && pair.fluidInputB().getFluidInTank(0).isEmpty(),
                            "Both batches must debit their own butane exactly once; " + pair.describe());
                    helper.assertTrue(pair.steamA().getFluidInTank(0).getAmount()
                                    == STEAM_SUPPLY - FLUID_A_STEAM,
                            "Batch A must pay exactly " + FLUID_A_STEAM + " mB steam once; " + pair.describe());
                    helper.assertTrue(pair.steamB().getFluidInTank(0).getAmount()
                                    == STEAM_SUPPLY - FLUID_B_STEAM,
                            "Batch B must pay exactly " + FLUID_B_STEAM + " mB steam once; " + pair.describe());
                })
                .thenExecute(() -> {
                    helper.assertTrue(pair.sharedFluid().drain(Integer.MAX_VALUE, FluidAction.EXECUTE).getAmount()
                                    == capacity[0],
                            "The test must remove the whole water blocker; " + pair.describe());
                    helper.assertTrue(pair.sharedFluid().getFluidInTank(0).isEmpty(),
                            "The shared outlet must be empty after the water drain");
                    if (prefill[0] > 0) {
                        helper.assertTrue(pair.sharedFluid().fillInternal(
                                        GTMaterials.LPG.getFluid(prefill[0]), FluidAction.EXECUTE) == prefill[0],
                                "The test must pre-fill the shared outlet to leave exactly " + FLUID_A_LPG
                                        + " mB free; " + pair.describe());
                    }
                    helper.assertTrue(pair.sharedLpg() == prefill[0],
                            "The shared outlet fixture must hold exactly " + prefill[0] + " mB LPG; "
                                    + pair.describe());
                })
                .thenWaitUntil(() -> helper.assertTrue(pair.sharedLpg() == capacity[0],
                        "Waiting for the shared outlet to fill to capacity with exactly the " + FLUID_A_LPG
                                + " mB of free space; both pending fluid batches must share that space, "
                                + pair.describe()))
                .thenExecute(() -> {
                    first[0] = pair.sharedLpg() - prefill[0];
                    helper.assertTrue(first[0] == FLUID_A_LPG,
                            "The first flush must fill the exact " + FLUID_A_LPG + " mB that was free, found "
                                    + first[0] + " mB; " + pair.describe());
                })
                .thenExecute(() -> {
                    int drained = pair.sharedFluid().drain(Integer.MAX_VALUE, FluidAction.EXECUTE).getAmount();
                    helper.assertTrue(drained == capacity[0],
                            "The first drain must remove the fixture plus the first exact delivery ("
                                    + capacity[0] + " mB), drained " + drained + "; " + pair.describe());
                    helper.assertTrue(pair.sharedLpg() == 0,
                            "The shared outlet must be empty after the full drain; " + pair.describe());
                })
                .thenWaitUntil(() -> helper.assertTrue(pair.sharedLpg() > 0,
                        "Waiting for the outstanding part of both pending batches to deliver after the first drain; "
                                + pair.describe()))
                .thenExecute(() -> {
                    second[0] = pair.sharedLpg();
                    helper.assertTrue(second[0] == FLUID_B_LPG,
                            "After filling and draining the free " + FLUID_A_LPG + " mB, the remaining tracked "
                                    + "delivery must be exactly the three-parallel " + FLUID_B_LPG
                                    + " mB, found " + second[0] + "; " + pair.describe());
                    helper.assertTrue(first[0] + second[0] == FLUID_A_LPG + FLUID_B_LPG,
                            "The shared outlet must hold only the two exact batch totals; " + pair.describe());
                })
                .thenExecute(() -> {
                    helper.assertTrue(pair.sharedFluid().drain(Integer.MAX_VALUE, FluidAction.EXECUTE).getAmount()
                                    == second[0],
                            "The second drain must remove the second exact delivery (" + second[0]
                                    + " mB); " + pair.describe());
                    helper.assertTrue(pair.sharedLpg() == 0,
                            "The shared outlet must be empty after both deliveries are taken");
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(pair.sharedLpg() == 0,
                            "No third delivery or duplicate may appear after both pending batches settled; "
                                    + pair.describe());
                    helper.assertTrue(pair.fluidInputA().getFluidInTank(0).isEmpty()
                                    && pair.fluidInputB().getFluidInTank(0).isEmpty(),
                            "Neither batch may re-debit butane; " + pair.describe());
                    helper.assertTrue(pair.steamA().getFluidInTank(0).getAmount()
                                    == STEAM_SUPPLY - FLUID_A_STEAM,
                            "Batch A must not charge extra steam; " + pair.describe());
                    helper.assertTrue(pair.steamB().getFluidInTank(0).getAmount()
                                    == STEAM_SUPPLY - FLUID_B_STEAM,
                            "Batch B must not charge extra steam; " + pair.describe());
                    helper.assertFalse(pair.logicA().isWorking() || pair.logicB().isWorking(),
                            "No next batch may start after both paid batches; " + pair.describe());
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, batch = "steam_output_retry_competition", timeoutTicks = 1800)
    public static void twoControllersShareItemOutletAndSettleChanceOutputOnce(GameTestHelper helper) {
        var pair = SteamOutputRetryRig.sharedPair(helper);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(pair.machineA().isFormed() && pair.machineB().isFormed(),
                        "Waiting for both shared-wall steam centrifuges to form; " + pair.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(SteamOutputRetryRig.sharedPartControllerCount(helper, pair.sharedFluidPos()) == 2,
                            "The shared LV fluid outlet must really be owned by both controllers, found "
                                    + SteamOutputRetryRig.sharedPartControllerCount(helper, pair.sharedFluidPos())
                                    + "; " + pair.describe());
                    helper.assertTrue(SteamOutputRetryRig.sharedPartControllerCount(helper, pair.sharedItemPos()) == 2,
                            "The shared item output bus must really be owned by both controllers, found "
                                    + SteamOutputRetryRig.sharedPartControllerCount(helper, pair.sharedItemPos())
                                    + "; " + pair.describe());
                    helper.assertTrue(pair.sharedItems().getSlots() == 4,
                            "The shared steam output bus must expose four real slots, found "
                                    + pair.sharedItems().getSlots());
                    pair.fillSteam(helper, true, ITEM_STEAM_SUPPLY);
                    pair.loadItemBatch(helper, true, ITEM_FEED, ITEM_CIRCUIT_A);
                    pair.fillSteam(helper, false, ITEM_STEAM_SUPPLY);
                    pair.loadItemBatch(helper, false, ITEM_FEED, ITEM_CIRCUIT_B);
                })
                .thenWaitUntil(() -> helper.assertTrue(pair.logicA().isWorking() && pair.logicB().isWorking()
                                && pair.logicA().getProgress() >= 1 && pair.logicB().getProgress() >= 1,
                        "Waiting for both admitted item batches to start; " + pair.describe()))
                .thenExecute(() -> {
                    for (int slot = 0; slot < pair.sharedItems().getSlots(); slot++) {
                        SteamOutputRetryRig.fillStack(pair.sharedItems(), slot, Items.COBBLESTONE, 64);
                    }
                    helper.assertTrue(SteamOutputRetryRig.count(pair.sharedItems(), Items.COBBLESTONE) == 64
                                    * pair.sharedItems().getSlots(),
                            "The test must fill every shared item output slot with the incompatible blocker; "
                                    + pair.describe());
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertTrue(SteamOutputRetryRig.count(pair.sharedItems(), Items.ANDESITE) == 0
                                    && SteamOutputRetryRig.count(pair.sharedItems(), Items.DIORITE) == 0
                                    && SteamOutputRetryRig.count(pair.sharedItems(), Items.FLINT) == 0
                                    && SteamOutputRetryRig.count(pair.sharedItems(), Items.COAL) == 0,
                            "Neither paid item batch may emit into the full incompatible shared bus; "
                                    + pair.describe());
                    helper.assertTrue(pair.itemInputA().getStackInSlot(0).isEmpty()
                                    && pair.itemInputB().getStackInSlot(0).isEmpty(),
                            "Both batches must debit their own cobblestone exactly once; " + pair.describe());
                    helper.assertTrue(pair.steamA().getFluidInTank(0).getAmount()
                                    == ITEM_STEAM_SUPPLY - ITEM_STEAM_USED,
                            "Item batch A must pay exactly " + ITEM_STEAM_USED + " mB steam once; "
                                    + pair.describe());
                    helper.assertTrue(pair.steamB().getFluidInTank(0).getAmount()
                                    == ITEM_STEAM_SUPPLY - ITEM_STEAM_USED,
                            "Item batch B must pay exactly " + ITEM_STEAM_USED + " mB steam once; "
                                    + pair.describe());
                })
                .thenExecute(() -> {
                    // Free one real slot. A correct implementation may defer atomically or insert the
                    // exact prefix and track the outstanding stacks; either way it must never exceed
                    // the two batches' declared totals.
                    pair.sharedItems().setStackInSlot(0, ItemStack.EMPTY);
                    helper.assertTrue(SteamOutputRetryRig.count(pair.sharedItems(), Items.COBBLESTONE)
                                    == 64 * (pair.sharedItems().getSlots() - 1),
                            "Exactly one shared output slot must be free for the partial-capacity phase; "
                                    + pair.describe());
                })
                .thenIdle(30)
                .thenExecute(() -> {
                    helper.assertTrue(SteamOutputRetryRig.count(pair.sharedItems(), Items.ANDESITE) <= ITEM_PRIMARY
                                    && SteamOutputRetryRig.count(pair.sharedItems(), Items.DIORITE) <= ITEM_PRIMARY
                                    && SteamOutputRetryRig.count(pair.sharedItems(), Items.FLINT) <= ITEM_BYPRODUCT
                                    && SteamOutputRetryRig.count(pair.sharedItems(), Items.COAL) <= ITEM_BYPRODUCT,
                            "One free slot may receive at most the exact prefix of the due outputs, never more; "
                                    + pair.describe());
                    for (int slot = 0; slot < pair.sharedItems().getSlots(); slot++) {
                        var stack = pair.sharedItems().getStackInSlot(slot);
                        helper.assertTrue(stack.isEmpty() || stack.is(Items.COBBLESTONE)
                                        || stack.is(Items.ANDESITE) || stack.is(Items.DIORITE)
                                        || stack.is(Items.FLINT) || stack.is(Items.COAL),
                                "Only the blocker and the declared machine outputs may appear in the shared bus, found "
                                        + stack + "; " + pair.describe());
                    }
                })
                .thenExecute(() -> {
                    // Keep slot 0 untouched so a partial insertion (if the implementation chose it)
                    // is preserved; free the remaining blocker slots.
                    SteamOutputRetryRig.clearSlots(pair.sharedItems(), 1);
                    helper.assertTrue(SteamOutputRetryRig.count(pair.sharedItems(), Items.COBBLESTONE) == 0,
                            "Clearing the remaining blocker slots must remove all cobblestone; "
                                    + pair.describe());
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        SteamOutputRetryRig.count(pair.sharedItems(), Items.ANDESITE) == ITEM_PRIMARY
                                && SteamOutputRetryRig.count(pair.sharedItems(), Items.DIORITE) == ITEM_PRIMARY
                                && SteamOutputRetryRig.count(pair.sharedItems(), Items.FLINT) == ITEM_BYPRODUCT
                                && SteamOutputRetryRig.count(pair.sharedItems(), Items.COAL) == ITEM_BYPRODUCT,
                        "Waiting for both pending item batches to deliver their exact distinct outputs (4 andesite, "
                                + "4 diorite, 1 flint, 1 coal) through the one shared bus; " + pair.describe()))
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(SteamOutputRetryRig.count(pair.sharedItems(), Items.ANDESITE) == ITEM_PRIMARY,
                            "Guaranteed primary A must be delivered exactly once; " + pair.describe());
                    helper.assertTrue(SteamOutputRetryRig.count(pair.sharedItems(), Items.DIORITE) == ITEM_PRIMARY,
                            "Guaranteed primary B must be delivered exactly once; " + pair.describe());
                    helper.assertTrue(SteamOutputRetryRig.count(pair.sharedItems(), Items.FLINT) == ITEM_BYPRODUCT,
                            "The four-parallel 25% chance entry A must settle to exactly one flint; "
                                    + pair.describe());
                    helper.assertTrue(SteamOutputRetryRig.count(pair.sharedItems(), Items.COAL) == ITEM_BYPRODUCT,
                            "The four-parallel 25% chance entry B must settle to exactly one coal; "
                                    + pair.describe());
                    helper.assertTrue(SteamOutputRetryRig.count(pair.sharedItems(), Items.COBBLESTONE) == 0,
                            "No externally introduced blocker item may remain after clearing; " + pair.describe());
                    helper.assertTrue(pair.itemInputA().getStackInSlot(0).isEmpty()
                                    && pair.itemInputB().getStackInSlot(0).isEmpty(),
                            "Neither item batch may re-debit its cobblestone; " + pair.describe());
                    helper.assertTrue(pair.steamA().getFluidInTank(0).getAmount()
                                    == ITEM_STEAM_SUPPLY - ITEM_STEAM_USED,
                            "Item batch A must not charge extra steam on the retry; " + pair.describe());
                    helper.assertTrue(pair.steamB().getFluidInTank(0).getAmount()
                                    == ITEM_STEAM_SUPPLY - ITEM_STEAM_USED,
                            "Item batch B must not charge extra steam on the retry; " + pair.describe());
                    helper.assertFalse(pair.logicA().isWorking() || pair.logicB().isWorking(),
                            "No next item batch may start after both paid batches; " + pair.describe());
                })
                .thenSucceed();
    }
}
