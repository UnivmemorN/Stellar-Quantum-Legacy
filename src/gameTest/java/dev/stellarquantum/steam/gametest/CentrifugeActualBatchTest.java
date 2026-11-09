package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import dev.stellarquantum.steam.heat.HeatRecipeCapability;
import dev.stellarquantum.steam.heat.TemperatureCondition;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.Map;

/**
 * End-to-end batches of the heat thermal centrifuge, driven through the real recipe logic.
 *
 * <p>These two cases deliberately observe the <em>actual</em> working recipes, not a
 * {@code modifier.applyModifier(...)} copy. The first case offers eight crushed iron ore at
 * 873 K: the MV virtual tier can only fund four parallel batches at 30 EU/t, so two real P4
 * batches run (400 ticks and 120 HU/t each) and consume exactly 96000 HU. The second offers nine
 * ore at 1073 K: the HV virtual tier funds a P8 batch (400 ticks, 240 HU/t, 96000 HU) and then
 * the remaining single ore runs the native overclocked tail (P1, 81 ticks, 16 HU/t, required
 * 673 K, 1296 HU). Both native chance byproducts stay the stock 3333/9999 with tier boost 0.</p>
 *
 * <p>The bank starts as a fresh EV heat-input hatch (131072 HU) on the same tick the input is
 * loaded, so neither case can starve or need a producer. Total HU is measured as the exact bank
 * delta; working ticks are the sum of the observed completed batch durations, cross-checked by
 * the HU ledger. The sequences observe each batch transition with {@code thenWaitUntil} polling
 * of the real {@link com.gregtechceu.gtceu.api.machine.trait.RecipeLogic}, because the test
 * helper offers no per-tick recipe callback.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CentrifugeActualBatchTest {

    private CentrifugeActualBatchTest() {}

    /**
     * Eight crushed ore at 873 K: the actual working recipe is P4 (the temperature caps the
     * budget at four parallels), so two P4 batches run back to back: 8 refined ore, 8 stone dust,
     * 800 working ticks and exactly 96000 HU.
     */
    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 1600)
    public static void actualP4At873RunsTwoBatchesAndConsumesExactly96000Hu(GameTestHelper helper) {
        var rig = OreCokeTestRig.placeCentrifuge(helper, OreCokeTestRig.CENTRIFUGE_ORIGIN, GTValues.EV);
        Item crushed = OreCokeTestRig.crushedIronOre();
        Item refined = OreCokeTestRig.refinedIronOre();
        Item stone = OreCokeTestRig.stoneDust();
        BatchView[] first = new BatchView[1];
        BatchView[] second = new BatchView[1];
        int[] firstInputs = new int[1];
        long[] startHu = new long[1];
        Map<Item, Integer> stableOutputs = new HashMap<>();

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the EV centrifuge fixture; " + rig.describe()))
                .thenExecute(() -> {
                    // Bank first, input second, on the same tick: the fixture is already exact.
                    rig.fixtureHeat(OreCokeTestRig.FIXTURE_CAPACITY, 873);
                    startHu[0] = rig.bank().getHeatStored();
                    helper.assertTrue(startHu[0] == 131072L,
                            "The fresh EV bank must start at 131072 HU, found " + startHu[0]);
                    rig.loadItem(new ItemStack(crushed, 8));
                })
                .thenWaitUntil(() -> {
                    var logic = rig.logic();
                    helper.assertTrue(logic.isWorking(),
                            "Waiting for the first actual 873 K batch; " + rig.describe());
                    // Capture the first real working recipe before asserting, so an unexpected
                    // automatic batch size is reported with its full descriptor.
                    first[0] = view(helper, logic.getLastRecipe(), "first", refined, stone);
                    firstInputs[0] = rig.inputItemCount(crushed);
                    assertBatch(helper, first[0], "first actual 873 K batch", 4, 400, 120L, 873);
                    helper.assertTrue(firstInputs[0] == 4,
                            "The first P4 batch must consume four of the eight ore, leaving 4; " +
                                    rig.describe());
                    helper.assertTrue(logic.getDuration() == 400,
                            "The runtime duration must be 400 ticks, found " + logic.getDuration());
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.itemCount(refined) >= 4 && rig.itemCount(stone) >= 4,
                        "Waiting for the first actual P4 outputs; " + rig.describe()))
                .thenWaitUntil(() -> {
                    var logic = rig.logic();
                    helper.assertTrue(logic.isWorking(),
                            "Waiting for the second actual 873 K batch; " + rig.describe());
                    second[0] = view(helper, logic.getLastRecipe(), "second", refined, stone);
                    assertBatch(helper, second[0], "second actual 873 K batch", 4, 400, 120L, 873);
                    helper.assertTrue(rig.inputItemCount(crushed) == 0,
                            "The second P4 batch must have consumed the remaining four ore; " +
                                    rig.describe());
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.itemCount(refined) == 8 && rig.itemCount(stone) == 8,
                        "Waiting for both actual P4 batches to finish; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertFalse(rig.logic().isWorking(),
                            "No third batch may start after all eight ore were consumed; " +
                                    rig.describe());
                    helper.assertTrue(rig.inputItemCount(crushed) == 0,
                            "Both P4 batches must consume all eight crushed ore; " + rig.describe());
                    long consumed = startHu[0] - rig.bank().getHeatStored();
                    long workingTicks = first[0].duration() + second[0].duration();
                    long ledger = heatSpent(first[0]) + heatSpent(second[0]);
                    helper.assertTrue(consumed == 96000L,
                            "Two actual P4 batches must consume exactly 96000 HU, found " + consumed +
                                    "; " + rig.describe());
                    helper.assertTrue(rig.bank().getHeatStored() == 35072L,
                            "The EV bank must end at 35072 HU after both batches, found " +
                                    rig.bank().getHeatStored());
                    helper.assertTrue(workingTicks == 800L,
                            "Two actual P4 batches must work exactly 800 ticks, found " +
                                    workingTicks);
                    helper.assertTrue(ledger == 96000L,
                            "The observed HU ledger must be 96000 HU, found " + ledger);
                    stableOutputs.putAll(outputCounts(rig));
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertFalse(rig.logic().isWorking(),
                            "The centrifuge must stay idle 40 ticks after the input is gone; " +
                                    rig.describe());
                    helper.assertTrue(rig.inputItemCount(crushed) == 0,
                            "No new crushed ore may appear after the batches; " + rig.describe());
                    helper.assertTrue(rig.itemCount(refined) == 8 && rig.itemCount(stone) == 8,
                            "The completed outputs must not repeat after 40 idle ticks; " +
                                    rig.describe());
                    helper.assertTrue(outputCounts(rig).equals(stableOutputs),
                            "The whole output bus must stay unchanged after 40 idle ticks, " +
                                    outputCounts(rig) + " vs " + stableOutputs);
                    helper.assertTrue(rig.bank().getHeatStored() == 35072L,
                            "No HU may be consumed while idle, found " + rig.bank().getHeatStored());
                })
                .thenSucceed();
    }

    /**
     * Nine crushed ore at 1073 K: the actual working recipe is P8 (400 ticks, 240 HU/t, required
     * 1073 K), then the residual ore is the actual overclocked P1 tail (81 ticks, 16 HU/t,
     * required 673 K). Total exactly 97296 HU and 481 working ticks.
     */
    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 1600)
    public static void actualP8ThenOverclockedTailAt1073ConsumeExactly97296Hu(GameTestHelper helper) {
        var rig = OreCokeTestRig.placeCentrifuge(helper, OreCokeTestRig.CENTRIFUGE_ORIGIN, GTValues.EV);
        Item crushed = OreCokeTestRig.crushedIronOre();
        Item refined = OreCokeTestRig.refinedIronOre();
        Item stone = OreCokeTestRig.stoneDust();
        BatchView[] first = new BatchView[1];
        BatchView[] tail = new BatchView[1];
        int[] firstInputs = new int[1];
        int[] tailInputs = new int[1];
        long[] startHu = new long[1];
        Map<Item, Integer> stableOutputs = new HashMap<>();

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the EV centrifuge fixture; " + rig.describe()))
                .thenExecute(() -> {
                    rig.fixtureHeat(OreCokeTestRig.FIXTURE_CAPACITY, 1073);
                    startHu[0] = rig.bank().getHeatStored();
                    helper.assertTrue(startHu[0] == 131072L,
                            "The fresh EV bank must start at 131072 HU, found " + startHu[0]);
                    rig.loadItem(new ItemStack(crushed, 9));
                })
                .thenWaitUntil(() -> {
                    var logic = rig.logic();
                    helper.assertTrue(logic.isWorking(),
                            "Waiting for the first actual 1073 K batch; " + rig.describe());
                    first[0] = view(helper, logic.getLastRecipe(), "first", refined, stone);
                    firstInputs[0] = rig.inputItemCount(crushed);
                    assertBatch(helper, first[0], "actual 1073 K P8 batch", 8, 400, 240L, 1073);
                    helper.assertTrue(firstInputs[0] == 1,
                            "The P8 batch must consume eight of the nine ore, leaving one; " +
                                    rig.describe());
                    helper.assertTrue(logic.getDuration() == 400,
                            "The runtime duration must be 400 ticks, found " + logic.getDuration());
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.itemCount(refined) >= 8 && rig.itemCount(stone) >= 8,
                        "Waiting for the actual P8 outputs; " + rig.describe()))
                .thenWaitUntil(() -> {
                    var logic = rig.logic();
                    helper.assertTrue(logic.isWorking(),
                            "Waiting for the actual overclocked one-ore tail; " + rig.describe());
                    tail[0] = view(helper, logic.getLastRecipe(), "tail", refined, stone);
                    tailInputs[0] = rig.inputItemCount(crushed);
                    assertBatch(helper, tail[0], "actual 1073 K P1 tail", 1, 81, 16L, 673);
                    helper.assertTrue(tailInputs[0] == 0,
                            "The tail batch must take the last crushed ore; " + rig.describe());
                    helper.assertTrue(logic.getDuration() == 81,
                            "The runtime tail duration must be 81 ticks, found " +
                                    logic.getDuration());
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.itemCount(refined) == 9 && rig.itemCount(stone) == 9,
                        "Waiting for the P8 plus tail outputs; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertFalse(rig.logic().isWorking(),
                            "No batch may start after all nine ore were consumed; " +
                                    rig.describe());
                    helper.assertTrue(rig.inputItemCount(crushed) == 0,
                            "The P8 plus tail must consume all nine crushed ore; " + rig.describe());
                    long consumed = startHu[0] - rig.bank().getHeatStored();
                    long workingTicks = first[0].duration() + tail[0].duration();
                    long ledger = heatSpent(first[0]) + heatSpent(tail[0]);
                    helper.assertTrue(consumed == 97296L,
                            "The P8 plus tail must consume exactly 97296 HU, found " + consumed +
                                    "; " + rig.describe());
                    helper.assertTrue(rig.bank().getHeatStored() == 33776L,
                            "The EV bank must end at 33776 HU, found " + rig.bank().getHeatStored());
                    helper.assertTrue(workingTicks == 481L,
                            "The P8 plus tail must work exactly 481 ticks, found " + workingTicks);
                    helper.assertTrue(ledger == 97296L,
                            "The observed HU ledger must be 97296 HU, found " + ledger);
                    helper.assertTrue(first[0].heatPerTick() == 240L &&
                                    tail[0].heatPerTick() == 16L,
                            "The P8/tail HU rates must be 240/16 HU/t, found " +
                                    first[0].heatPerTick() + "/" + tail[0].heatPerTick());
                    stableOutputs.putAll(outputCounts(rig));
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertFalse(rig.logic().isWorking(),
                            "The centrifuge must stay idle 40 ticks after the input is gone; " +
                                    rig.describe());
                    helper.assertTrue(rig.inputItemCount(crushed) == 0,
                            "No new crushed ore may appear after the batches; " + rig.describe());
                    helper.assertTrue(rig.itemCount(refined) == 9 && rig.itemCount(stone) == 9,
                            "The completed outputs must not repeat after 40 idle ticks; " +
                                    rig.describe());
                    helper.assertTrue(outputCounts(rig).equals(stableOutputs),
                            "The whole output bus must stay unchanged after 40 idle ticks, " +
                                    outputCounts(rig) + " vs " + stableOutputs);
                    helper.assertTrue(rig.bank().getHeatStored() == 33776L,
                            "No HU may be consumed while idle, found " + rig.bank().getHeatStored());
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // Recipe observations
    // ---------------------------------------------------------------------------------------------

    private record BatchView(int parallels, int duration, long heatPerTick, int requiredKelvin,
            long eu, boolean euAbsent, long refined, long stone, int chancedOutputs,
            boolean chanceExact) {}

    private static BatchView view(GameTestHelper helper, GTRecipe recipe, String label,
            Item refined, Item stone) {
        helper.assertTrue(recipe != null,
                "The " + label + " working batch must expose its actual lastRecipe");
        TemperatureCondition condition = temperatureCondition(recipe);
        int requiredKelvin = condition == null ? Integer.MIN_VALUE : condition.getMinKelvin();
        int chanced = 0;
        boolean chanceExact = true;
        for (Content content : recipe.getOutputContents(ItemRecipeCapability.CAP)) {
            if (!content.isChanced()) continue;
            chanced++;
            if (content.chance != 3333 || content.maxChance != 9999 ||
                    content.tierChanceBoost != 0) {
                chanceExact = false;
            }
        }
        return new BatchView(recipe.parallels, recipe.duration, heatInputOf(recipe),
                requiredKelvin, recipe.getInputEUt().getTotalEU(),
                recipe.getInputContents(EURecipeCapability.CAP).isEmpty() &&
                        recipe.getTickInputContents(EURecipeCapability.CAP).isEmpty(),
                itemOutputCount(recipe, refined), itemOutputCount(recipe, stone), chanced,
                chanceExact);
    }

    private static void assertBatch(GameTestHelper helper, BatchView view, String label,
            int parallels, int duration, long heatPerTick, int requiredKelvin) {
        helper.assertTrue(view.parallels() == parallels,
                "The " + label + " must run " + parallels + " actual parallels, got " + view);
        helper.assertTrue(view.duration() == duration,
                "The " + label + " must take " + duration + " ticks, got " + view);
        helper.assertTrue(view.heatPerTick() == heatPerTick,
                "The " + label + " must cost " + heatPerTick + " HU/t, got " + view);
        helper.assertTrue(view.requiredKelvin() == requiredKelvin,
                "The " + label + " must require " + requiredKelvin + " K, got " + view);
        helper.assertTrue(view.euAbsent() && view.eu() == 0L,
                "The " + label + " must have no EU input left, got " + view);
        helper.assertTrue(view.refined() == parallels && view.stone() == parallels,
                "The " + label + " must scale guaranteed outputs to its parallels, got " + view);
        helper.assertTrue(view.chancedOutputs() == 1 && view.chanceExact(),
                "The " + label + " must keep the native 1/3 byproduct as 3333/9999 with tier " +
                        "boost 0, got " + view);
    }

    private static long heatSpent(BatchView view) {
        return view.heatPerTick() * (long) view.duration();
    }

    private static long heatInputOf(GTRecipe recipe) {
        long total = 0L;
        for (Content content : recipe.getTickInputContents(HeatRecipeCapability.CAP)) {
            total += HeatRecipeCapability.CAP.of(content.content);
        }
        return total;
    }

    private static TemperatureCondition temperatureCondition(GTRecipe recipe) {
        for (var condition : recipe.conditions) {
            if (condition instanceof TemperatureCondition heat) return heat;
        }
        return null;
    }

    private static long itemOutputCount(GTRecipe recipe, Item item) {
        long total = 0L;
        for (Content content : recipe.getOutputContents(ItemRecipeCapability.CAP)) {
            var ingredient = ItemRecipeCapability.CAP.of(content.content);
            ItemStack[] stacks = ingredient.getItems();
            if (stacks.length != 1 || !stacks[0].is(item)) continue;
            total += ingredient instanceof SizedIngredient sized
                    ? sized.getAmount()
                    : stacks[0].getCount();
        }
        return total;
    }

    private static Map<Item, Integer> outputCounts(OreCokeTestRig.CentrifugeRig rig) {
        Map<Item, Integer> counts = new HashMap<>();
        var inventory = rig.itemOut().getInventory();
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (!stack.isEmpty()) counts.merge(stack.getItem(), stack.getCount(), Integer::sum);
        }
        return counts;
    }
}
