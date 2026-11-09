package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import dev.stellarquantum.steam.EvaporationLavaRecipes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * The necessary steam lava donor: the ordinary steam machine processes the three raw electrical
 * recipes (EU 1, 1000/1200 ticks) through the shipped SteamProcessing(1) conversion, so one
 * cobblestone batch becomes 2 EU/t for 1800 ticks and consumes exactly 7200 mB steam while
 * producing 1000 mB lava. The structure's single fluid output is mandatory: removing it must
 * leave the machine unformed instead of voiding the lava.
 *
 * <p>GTM 7.5.3 clears {@code lastRecipe} in {@code findAndHandleRecipe} once the machine is idle,
 * so each batch observation is copied into a value snapshot while that batch is actually working;
 * no recipe is read back from an idle machine.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EvaporationLavaSteamTest {

    private EvaporationLavaSteamTest() {}

    @GameTest(template = EvaporationLavaTestRig.WORKSHOP, timeoutTicks = 4000)
    public static void oneCobblestoneBatchAndItsTailConsumeTheExactSteam(GameTestHelper helper) {
        var furnace = EvaporationLavaTestRig.placeSteamLava(helper, new BlockPos(2, 3, 2));
        final Batch[] first = new Batch[1];
        final Batch[] tail = new Batch[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(furnace.machine().isFormed(),
                        "The shipped steam lava blueprint must form; " + furnace.describe()))
                .thenExecute(() -> {
                    furnace.fillSteam(16000);
                    furnace.load(new ItemStack(Items.COBBLESTONE, 1));
                })
                .thenWaitUntil(() -> {
                    captureWhileWorking(furnace, first);
                    helper.assertTrue(first[0] != null,
                            "Waiting for the running steam lava first batch; " + furnace.describe());
                })
                .thenWaitUntil(() -> helper.assertTrue(furnace.lava() == 1000,
                        "One cobblestone must produce 1000 mB lava; " + furnace.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(first[0].parallels() == 1,
                            "The steam lava first batch must run one actual parallel, found " +
                                    first[0].parallels());
                    helper.assertTrue(first[0].duration() == 1800,
                            "The converted cobblestone batch must run 1800 ticks, found " +
                                    first[0].duration());
                    helper.assertTrue(first[0].runtimeDuration() == 1800,
                            "The converted cobblestone batch must actually work 1800 ticks, runtime " +
                                    "duration " + first[0].runtimeDuration());
                    helper.assertTrue(first[0].euPerTick() == 2L,
                            "SteamProcessing(1) must convert EU 1 to 2 EU/t, found " +
                                    first[0].euPerTick());
                    helper.assertTrue(furnace.steamAmount() == 16000 - 7200,
                            "One process must consume exactly 7200 mB steam, left " +
                                    furnace.steamAmount());
                    // The first snapshot was captured while that batch was working; GTM clears
                    // lastRecipe when the machine goes idle, so only the snapshot is asserted.
                    helper.assertTrue(first[0].duration() == 1800 &&
                                    first[0].euPerTick() == 2L,
                            "The first batch snapshot must keep the applied 1800 t / 2 EU/t");
                    furnace.load(new ItemStack(Items.COBBLESTONE, 1));
                })
                .thenWaitUntil(() -> {
                    captureWhileWorking(furnace, tail);
                    helper.assertTrue(tail[0] != null,
                            "Waiting for the running steam lava tail batch after the second load; " +
                                    furnace.describe());
                })
                .thenWaitUntil(() -> helper.assertTrue(furnace.lava() == 2000 &&
                                furnace.steamAmount() == 16000 - 2 * 7200 &&
                                !furnace.logic().isWorking(),
                        "Two cobblestone must produce 2000 mB lava and consume 14400 mB steam; " +
                                furnace.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(tail[0].parallels() == 1,
                            "The steam lava tail must run one actual parallel, found " +
                                    tail[0].parallels());
                    helper.assertTrue(tail[0].duration() == 1800,
                            "The tail must keep 1800 ticks, found " + tail[0].duration());
                    helper.assertTrue(tail[0].runtimeDuration() == 1800,
                            "The tail must actually work 1800 ticks, runtime duration " +
                                    tail[0].runtimeDuration());
                    helper.assertTrue(tail[0].euPerTick() == 2L,
                            "The tail must keep 2 EU/t, found " + tail[0].euPerTick());
                    helper.assertTrue(furnace.steamAmount() == 16000 - 2 * 7200,
                            "Two processes must consume exactly 14400 mB steam, left " +
                                    furnace.steamAmount());
                })
                .thenSucceed();
    }

    @GameTest(template = EvaporationLavaTestRig.WORKSHOP, timeoutTicks = 400)
    public static void theMissingFluidExitLeavesTheSteamLavaFurnaceUnformed(GameTestHelper helper) {
        var furnace = EvaporationLavaTestRig.placeSteamLava(helper, new BlockPos(2, 3, 2));
        // The single mandatory fluid output hatch is the block at template cell (2,1,2). After the
        // deliberate removal only negative probes are safe: the positive rig's describe()/lava()/
        // fluidOut() would read the removed hatch and throw before the assertion runs.
        BlockPos removedExit = new BlockPos(2, 3, 2).offset(2, 1, 2);
        helper.setBlock(removedExit, CoalTestRig.facing(
                EvaporationLavaTestRig.bronzeCasing(), Direction.NORTH));
        helper.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertFalse(furnace.machine().isFormed(),
                            "Without its fluid output hatch at " + removedExit +
                                    " the steam lava furnace must not form");
                    helper.assertTrue(helper.getBlockState(removedExit)
                                    .is(EvaporationLavaTestRig.bronzeCasing()),
                            "The removed fluid output position must be plain bronze casing");
                    helper.assertTrue(EvaporationLavaRecipes.STEAM_LAVA_RECIPES != null,
                            "The donor recipe map must stay registered");
                })
                .thenSucceed();
    }

    /**
     * A value copy of one runtime steam recipe application. GTM clears {@code lastRecipe} when a
     * machine goes idle, so the observation is copied while the batch is actually working.
     */
    private record Batch(int parallels, int duration, int runtimeDuration, long euPerTick) {}

    /** Captures the first working steam lava application that is not yet held in {@code target}. */
    private static void captureWhileWorking(EvaporationLavaTestRig.SteamLavaRig rig, Batch[] target) {
        if (target[0] != null) return;
        var logic = rig.logic();
        if (!logic.isWorking()) return;
        GTRecipe recipe = logic.getLastRecipe();
        if (recipe == null) return;
        target[0] = new Batch(recipe.parallels, recipe.duration, logic.getDuration(),
                recipe.getInputEUt().getTotalEU());
    }
}
