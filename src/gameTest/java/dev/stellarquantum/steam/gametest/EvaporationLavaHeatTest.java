package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import dev.stellarquantum.steam.ThermalMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Actual processing of the native-HU heat lava furnace.
 *
 * <p>Each recipe is fed five items at 873 K through an EV heat input hatch: the four-item full
 * batch runs P4 and the one-item tail runs P1, so the exact ledger is 810 t (stone dust) or 972 t
 * (cobblestone/stone) for both batches, 40 + 10 HU/t and 40500 HU in total, producing 4 L + 1 L
 * lava. The natural case preheats a real high pressure solid producer to 873 K before the fresh
 * consumer is placed and never injects HU or temperature. GTM 7.5.3 clears {@code lastRecipe} in
 * {@code findAndHandleRecipe} once a machine is idle, so every runtime recipe observation here is
 * copied into a value snapshot during the batch that is actually working; nothing is read back
 * from an idle machine.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EvaporationLavaHeatTest {

    private EvaporationLavaHeatTest() {}

    // Each of the three fixtures runs a 972 tick full batch plus a 972 tick tail (stone dust uses
    // 810 + 810), so 2 * 972 = 1944 ticks plus formation and scheduling needs a 2800 tick budget.
    @GameTest(template = EvaporationLavaTestRig.WORKSHOP, timeoutTicks = 2800)
    public static void allThreeRawRecipesRunAFullAndTailBatchWithExactHeat(GameTestHelper helper) {
        var dust = EvaporationLavaTestRig.placeHeatLava(helper, new BlockPos(2, 6, 2), EvaporationLavaTestRig.EV);
        var cobble = EvaporationLavaTestRig.placeHeatLava(helper, new BlockPos(10, 6, 2), EvaporationLavaTestRig.EV);
        var stone = EvaporationLavaTestRig.placeHeatLava(helper, new BlockPos(18, 6, 2), EvaporationLavaTestRig.EV);
        final Batch[] dustFull = new Batch[1];
        final Batch[] cobbleFull = new Batch[1];
        final Batch[] stoneFull = new Batch[1];
        final Batch[] dustTail = new Batch[1];
        final Batch[] cobbleTail = new Batch[1];
        final Batch[] stoneTail = new Batch[1];
        Item stoneDust = EvaporationLavaTestRig.STONE_DUST;
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(dust.machine().isFormed() &&
                                cobble.machine().isFormed() && stone.machine().isFormed(),
                        "All three heat lava fixtures must form; " + dust.describe() + " | " +
                                cobble.describe() + " | " + stone.describe()))
                .thenExecute(() -> {
                    dust.setFixtureHeat(EvaporationLavaTestRig.EV_HEAT_CAPACITY, 873);
                    cobble.setFixtureHeat(EvaporationLavaTestRig.EV_HEAT_CAPACITY, 873);
                    stone.setFixtureHeat(EvaporationLavaTestRig.EV_HEAT_CAPACITY, 873);
                    dust.load(new ItemStack(stoneDust, 5));
                    cobble.load(new ItemStack(Items.COBBLESTONE, 5));
                    stone.load(new ItemStack(Items.STONE, 5));
                })
                .thenWaitUntil(() -> {
                    captureWhileWorking(dust, 4, dustFull);
                    captureWhileWorking(cobble, 4, cobbleFull);
                    captureWhileWorking(stone, 4, stoneFull);
                    helper.assertTrue(dustFull[0] != null && cobbleFull[0] != null && stoneFull[0] != null,
                            "Waiting for the running four-parallel full batches; " + dust.describe() +
                                    " | " + cobble.describe() + " | " + stone.describe());
                })
                .thenExecute(() -> {
                    helper.assertTrue(dustFull[0].parallels() == 4 && cobbleFull[0].parallels() == 4 &&
                                    stoneFull[0].parallels() == 4,
                            "Five items must start with a four-item full batch");
                    helper.assertTrue(dustFull[0].duration() == 810,
                            "The stone dust full batch must run 810 ticks at 873 K, found " +
                                    dustFull[0].duration());
                    helper.assertTrue(cobbleFull[0].duration() == 972 &&
                                    stoneFull[0].duration() == 972,
                            "The cobblestone/stone full batches must run 972 ticks, found " +
                                    cobbleFull[0].duration() + "/" + stoneFull[0].duration());
                    helper.assertTrue(dustFull[0].heatPerTick() == 40L &&
                                    cobbleFull[0].heatPerTick() == 40L &&
                                    stoneFull[0].heatPerTick() == 40L,
                            "A four-parallel batch must consume 40 HU/t");
                })
                .thenWaitUntil(() -> {
                    captureWhileWorking(dust, 1, dustTail);
                    captureWhileWorking(cobble, 1, cobbleTail);
                    captureWhileWorking(stone, 1, stoneTail);
                    helper.assertTrue(dustTail[0] != null && cobbleTail[0] != null && stoneTail[0] != null,
                            "Waiting for the running one-parallel tails while each machine actually " +
                                    "works; " + dust.describe() + " | " + cobble.describe() + " | " +
                                    stone.describe());
                })
                .thenWaitUntil(() -> helper.assertTrue(dust.lava() == 5000 &&
                                cobble.lava() == 5000 && stone.lava() == 5000 &&
                                !dust.logic().isWorking() && !cobble.logic().isWorking() &&
                                !stone.logic().isWorking(),
                        "Each recipe must output 4 L + 1 L lava and finish; " + dust.describe() + " | " +
                                cobble.describe() + " | " + stone.describe()))
                .thenExecute(() -> {
                    for (var observed : List.of(
                            new Fixture(dust, dustTail[0], "heat_lava_furnace/stone_dust_to_lava", 810),
                            new Fixture(cobble, cobbleTail[0], "heat_lava_furnace/cobblestone_to_lava", 972),
                            new Fixture(stone, stoneTail[0], "heat_lava_furnace/stone_to_lava", 972))) {
                        Batch tail = observed.batch();
                        helper.assertTrue(tail != null && tail.parallels() == 1,
                                observed.path() + " must finish with a P1 tail, found " +
                                        (tail == null ? "none" : tail.parallels()));
                        helper.assertTrue(tail.duration() == observed.duration(),
                                observed.path() + " tail must keep the same " + observed.duration() +
                                        " tick duration, found " + tail.duration());
                        helper.assertTrue(tail.runtimeDuration() == observed.duration(),
                                observed.path() + " tail must actually work " + observed.duration() +
                                        " ticks, runtime duration " + tail.runtimeDuration());
                        helper.assertTrue(tail.heatPerTick() == 10L,
                                observed.path() + " tail must consume 10 HU/t");
                        helper.assertTrue(observed.path().equals(tail.id()),
                                "Each fixture must run its own recipe, found " + tail.id());
                        helper.assertTrue(observed.rig().bank().getHeatStored() ==
                                        EvaporationLavaTestRig.EV_HEAT_CAPACITY - 50L * observed.duration(),
                                observed.path() + " must consume exactly 50 HU per tick of each batch " +
                                        "(40 HU/t P4 + 10 HU/t P1), stored " +
                                        observed.rig().bank().getHeatStored());
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = EvaporationLavaTestRig.WORKSHOP, timeoutTicks = 400)
    public static void aFullLavaOutputNeverSwallowsTheInput(GameTestHelper helper) {
        var furnace = EvaporationLavaTestRig.placeHeatLava(helper, new BlockPos(2, 6, 2),
                EvaporationLavaTestRig.EV);
        // The hatches' real tank capacities are measured from the running fixture instead of
        // assuming a fixed 8000 mB; the second slot repeats the exact capacity after 40 ticks.
        final int[] outputCapacity = new int[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(furnace.machine().isFormed(),
                        "The blocked-output lava furnace must form; " + furnace.describe()))
                .thenExecute(() -> {
                    int capacity = 0;
                    for (int tank = 0; tank < furnace.fluidOut().tank.getTanks(); tank++) {
                        capacity += furnace.fluidOut().tank.getTankCapacity(tank);
                    }
                    outputCapacity[0] = capacity;
                    furnace.setFixtureHeat(4096L, 873);
                    furnace.fillOutput();
                    helper.assertTrue(furnace.lava() == outputCapacity[0],
                            "A full lava output must hold exactly its measured tank capacity " +
                                    outputCapacity[0] + ", found " + furnace.lava());
                    furnace.machine().setVoidingMode(
                            com.gregtechceu.gtceu.api.machine.feature.IVoidable.VoidingMode.VOID_FLUIDS);
                    helper.assertFalse(furnace.machine().canVoidRecipeOutputs(
                                    com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability.CAP),
                            "The heat lava furnace must never void its lava output");
                    furnace.load(new ItemStack(Items.COBBLESTONE, 5));
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(outputCapacity[0] > 0,
                            "The measured lava output capacity must be positive, found " +
                                    outputCapacity[0]);
                    helper.assertTrue(furnace.lava() == outputCapacity[0],
                            "A full lava output must stay untouched at exactly its measured capacity " +
                                    outputCapacity[0] + ", found " + furnace.lava());
                    helper.assertTrue(
                            HeatTestRig.count(furnace.itemIn().getInventory(), Items.COBBLESTONE) == 5,
                            "A full lava output must never swallow the five inputs; " + furnace.describe());
                    helper.assertTrue(furnace.bank().getHeatStored() == 4096L,
                            "A blocked full lava output must consume no heat, stored " +
                                    furnace.bank().getHeatStored());
                    helper.assertFalse(furnace.logic().isWorking(),
                            "A blocked full lava output must leave the furnace idle; " + furnace.describe());
                })
                .thenSucceed();
    }

    @GameTest(template = EvaporationLavaTestRig.WORKSHOP, timeoutTicks = 4000)
    public static void theRealHighPressureProducerPreheatsTo873BeforeTheFreshLavaFurnaceRuns(
            GameTestHelper helper) {
        var producer = EvaporationLavaTestRig.buildLavaProducer(helper, new BlockPos(2, 1, 2));
        BlockPos consumerOrigin = new BlockPos(5, 1, 2);
        final EvaporationLavaTestRig.LavaRig[] furnaceRef = new EvaporationLavaTestRig.LavaRig[1];
        final Batch[] full = new Batch[1];
        final Batch[] tail = new Batch[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(producer.machine().isFormed(),
                        "The high pressure producer must form first; " + producer.describe()))
                .thenExecute(() -> producer.load(new ItemStack(Items.COAL, 8)))
                .thenWaitUntil(() -> helper.assertTrue(producer.machine().getTemperature() >= 873 &&
                                producer.outputHeat(0).getTemperature() == 873,
                        "The real producer must preheat to 873 K before the consumer exists; " +
                                producer.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(producer.outputHeat(0).getHeatStored() > 0,
                            "The preheated MV output hatch must hold HU");
                    furnaceRef[0] = EvaporationLavaTestRig.placeHeatLava(helper, consumerOrigin,
                            EvaporationLavaTestRig.HV);
                })
                .thenWaitUntil(() -> helper.assertTrue(furnaceRef[0].machine().isFormed(),
                        "The fresh lava furnace must form beside the preheated producer; " +
                                furnaceRef[0].describe()))
                .thenWaitUntil(() -> helper.assertTrue(furnaceRef[0].bank().getTemperature() >= 873 &&
                                furnaceRef[0].bank().getHeatStored() > 0,
                        "The fresh furnace must receive the real 873 K HU; " + furnaceRef[0].describe()))
                .thenExecute(() -> furnaceRef[0].load(new ItemStack(Items.STONE, 5)))
                .thenWaitUntil(() -> {
                    captureWhileWorking(furnaceRef[0], 4, full);
                    helper.assertTrue(full[0] != null,
                            "Waiting for the running natural stone four-parallel batch; " +
                                    furnaceRef[0].describe());
                })
                .thenExecute(() -> {
                    helper.assertTrue(full[0].parallels() == 4 && full[0].duration() == 972 &&
                                    full[0].heatPerTick() == 40L,
                            "The natural full batch must be P4, 972 t at 40 HU/t");
                })
                .thenWaitUntil(() -> {
                    captureWhileWorking(furnaceRef[0], 1, tail);
                    helper.assertTrue(tail[0] != null,
                            "Waiting for the running natural stone one-parallel tail; " +
                                    furnaceRef[0].describe());
                })
                .thenWaitUntil(() -> helper.assertTrue(furnaceRef[0].lava() == 5000 &&
                                !furnaceRef[0].logic().isWorking(),
                        "The natural route must produce 4 L + 1 L lava; " + furnaceRef[0].describe()))
                .thenExecute(() -> {
                    Batch observed = tail[0];
                    helper.assertTrue(observed != null && observed.parallels() == 1 &&
                                    observed.duration() == 972 && observed.runtimeDuration() == 972 &&
                                    observed.heatPerTick() == 10L,
                            "The natural tail must be P1, 972 t at 10 HU/t; " +
                                    furnaceRef[0].describe());
                    helper.assertTrue(producer.machine().isBurning(),
                            "The real producer must be the live heat source; " + producer.describe());
                })
                .thenSucceed();
    }

    /**
     * A value copy of one runtime recipe application. GTM reuses the recipe instance and mutates
     * per-application fields such as {@code parallels}, and it nulls {@code lastRecipe} when a
     * machine goes idle, so scalars are copied while the batch is actually working.
     */
    private record Batch(int parallels, int duration, int runtimeDuration, long heatPerTick, String id) {}

    private record Fixture(EvaporationLavaTestRig.LavaRig rig, Batch batch, String path, int duration) {}

    /** Captures the first working application that runs the requested number of actual parallels. */
    private static void captureWhileWorking(EvaporationLavaTestRig.LavaRig rig, int parallels,
            Batch[] target) {
        if (target[0] != null) return;
        var logic = rig.logic();
        if (!logic.isWorking()) return;
        GTRecipe recipe = logic.getLastRecipe();
        if (recipe == null || recipe.parallels != parallels) return;
        target[0] = new Batch(recipe.parallels, recipe.duration, logic.getDuration(),
                EvaporationLavaTestRig.heatInput(recipe), recipe.getId().getPath());
    }
}
