package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.TemperatureCondition;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Gameplay-level oracle of the GTSteam 1.9 heat-multiblock overclock law.
 *
 * <p>All cases drive the real heat furnace through the real FURNACE_RECIPES cobblestone recipe
 * using an actual item input bus; only the heat bank is a fixture so the temperature/parallel
 * boundaries are exact. The oracle values are the accepted contract:</p>
 * <ul>
 *     <li>873 K / 1 or 8 provided items: 7 HU/t, 473 K, 81 ticks, native output count 1 or 8;</li>
 *     <li>873 K / 16 provided items: 64 HU/t, 873 K, 200 ticks;</li>
 *     <li>1673 K / 16 provided items: 256 HU/t, 1073 K, 8 ticks (stock loop truncates to 12, then
 *     three 0.9 temperature bonuses);</li>
 *     <li>the 1-tick stock-loop floor is exercised by the short alloy-smelter recipe in
 *     {@link HeatAlloyFurnaceTest}.</li>
 * </ul>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ThermalOverclockTest {

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 1200)
    public static void overclockOracleAt873Kelvin(GameTestHelper helper) {
        var rig = installHatch(helper, 3);
        var hatch = rig.heat();
        helper.assertTrue(hatch.getHeatCapacity() == 32768L,
                "The tier-3 hatch used for the 873 K oracle must store 32768 HU");
        helper.assertTrue(hatch.getMaxTemperature() == 1073,
                "The tier-3 hatch used for the 873 K oracle must allow 1073 K");
        var sequence = rig.awaitFormed(helper);
        // P1 and P8 both overclock from EU/t 1, so both land on 7 HU/t / 473 K / 81 ticks while the
        // item output really scales with the actual parallel count.
        // The fixture runs at 873 K; the derived condition is 473 K for the overclocked P1/P8
        // batches and 873 K for the raw P16 batch.
        sequence = thenBatch(sequence, helper, rig, 1, 1, 7L, 873, 473, 81);
        sequence = thenBatch(sequence, helper, rig, 8, 8, 7L, 873, 473, 81);
        // P16 is exactly one tier above the 4 EU/t recipe after a 16x batch, so no overclock runs.
        sequence = thenBatch(sequence, helper, rig, 16, 16, 64L, 873, 873, 200);
        sequence.thenExecute(() -> {
            // The native recipe object was never mutated by any of the three batches.
            var origin = rig.logic().getLastOriginRecipe();
            helper.assertTrue(origin != null && origin.duration == 200 &&
                            origin.getInputEUt().getTotalEU() == 4L,
                    "The native furnace recipe must keep its 200-tick / 4 EU/t values; " +
                            rig.describe(helper));
            helper.assertTrue(origin.tickInputs.containsKey(EURecipeCapability.CAP),
                    "The native furnace recipe must keep its EU tick input; " + rig.describe(helper));
            helper.assertTrue(itemOutputCount(origin, Items.STONE) == 1,
                    "The native furnace recipe must still produce exactly one stone; " +
                            rig.describe(helper));
        }).thenSucceed();
    }

    /**
     * 472 K is below the ULV 473 K requirement and must not start or consume anything; 473 K is the
     * first legal temperature and applies the raw 200-tick ULV duration.
     */
    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 600)
    public static void requiredTemperatureBoundaryAt473Kelvin(GameTestHelper helper) {
        var rig = installHatch(helper, 2);
        var sequence = rig.awaitFormed(helper);
        sequence = sequence
                .thenExecute(() -> {
                    HeatTestRig.clearOutput(rig.output());
                    clearItems(rig.input());
                    rig.setFixtureHeat(rig.heat().getHeatCapacity(), 472);
                    rig.load(new ItemStack(Items.COBBLESTONE));
                })
                .thenIdle(30)
                .thenExecute(() -> {
                    helper.assertFalse(rig.logic().isWorking(),
                            "472 K is below the 473 K requirement and must not start; " +
                                    rig.describe(helper));
                    helper.assertTrue(HeatTestRig.count(rig.input(), Items.COBBLESTONE) == 1,
                            "A sub-required temperature must not consume input; " + rig.describe(helper));
                    helper.assertTrue(rig.bank().getHeatStored() == rig.heat().getHeatCapacity(),
                            "A sub-required temperature must not drain fixture HU; " + rig.describe(helper));
                    helper.assertTrue(rig.bank().getTemperature() == 472,
                            "A sub-required temperature must stay at 472 K; " + rig.describe(helper));
                })
                .thenExecute(() -> rig.setFixtureHeat(rig.heat().getHeatCapacity(), 473))
                .thenWaitUntil(() -> helper.assertTrue(rig.logic().isWorking(),
                        "473 K must satisfy the ULV requirement; " + rig.describe(helper)))
                .thenExecute(() -> {
                    var recipe = rig.logic().getLastRecipe();
                    helper.assertTrue(recipe != null, "The 473 K batch must expose its applied recipe");
                    helper.assertTrue(recipe.parallels == 1, "One item must be one parallel");
                    helper.assertTrue(heatInputOf(recipe) == 7L,
                            "One ULV parallel must cost the literal 7 HU/t floor, got " +
                                    heatInputOf(recipe));
                    var condition = temperatureCondition(recipe);
                    helper.assertTrue(condition != null && condition.getMinKelvin() == 473,
                            "The 473 K batch must require 473 K, condition " + condition);
                    helper.assertTrue(rig.logic().getDuration() == 200,
                            "The first legal 473 K batch must keep the raw 200-tick duration, got " +
                                    rig.logic().getDuration());
                });
        sequence.thenSucceed();
    }

    /**
     * At 872 K the virtual LV budget (32 EU/t) clamps the 4 EU/t recipe to eight parallels. That
     * 32 EU/t batch needs only 673 K, costs 32 HU/t and keeps the raw 200 ticks, so sixteen
     * provided items really run as two P8 batches. At exactly 873 K the budget becomes MV 128 EU/t
     * and the same sixteen items run as one P16 batch (64 HU/t, 873 K, 200 ticks).
     */
    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 1200)
    public static void requiredTemperatureBoundaryAt873KelvinForSixteenParallels(GameTestHelper helper) {
        var rig = installHatch(helper, 3);
        var sequence = rig.awaitFormed(helper);
        long[] startEpoch = { -1L };
        sequence = sequence
                .thenExecute(() -> {
                    HeatTestRig.clearOutput(rig.output());
                    clearItems(rig.input());
                    rig.setFixtureHeat(rig.heat().getHeatCapacity(), 872);
                    rig.load(new ItemStack(Items.COBBLESTONE, 16));
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.logic().isWorking(),
                        "Waiting for the 872 K LV-budget batch; " + rig.describe(helper)))
                .thenExecute(() -> {
                    var recipe = rig.logic().getLastRecipe();
                    var origin = rig.logic().getLastOriginRecipe();
                    helper.assertTrue(origin != null && origin.duration == 200 &&
                                    origin.getInputEUt().getTotalEU() == 4L,
                            "The 872 K batch must still load the native 200-tick / 4 EU/t recipe; " +
                                    rig.describe(helper));
                    helper.assertTrue(recipe.parallels == 8,
                            "The 32 EU/t LV budget must clamp sixteen items to eight actual parallels, got " +
                                    recipe.parallels + "; " + rig.describe(helper));
                    helper.assertTrue(heatInputOf(recipe) == 32L,
                            "The eight-parallel 872 K batch must cost the literal 32 HU/t, got " +
                                    heatInputOf(recipe) + "; " + rig.describe(helper));
                    var condition = temperatureCondition(recipe);
                    helper.assertTrue(condition != null && condition.getMinKelvin() == 673,
                            "The 32 EU/t batch must require 673 K, condition " + condition + "; " +
                                    rig.describe(helper));
                    helper.assertTrue(rig.logic().getDuration() == 200,
                            "The eight-parallel 872 K batch must keep the raw 200 ticks, got " +
                                    rig.logic().getDuration());
                    helper.assertTrue(HeatTestRig.count(rig.input(), Items.COBBLESTONE) == 8,
                            "The first 872 K batch must leave eight of the sixteen items; " +
                                    rig.describe(helper));
                    startEpoch[0] = helper.getLevel().getGameTime() - rig.logic().getProgress();
                })
                .thenWaitUntil(() -> helper.assertTrue(HeatTestRig.count(rig.output(), Items.STONE) == 8,
                        "Waiting for the first eight 872 K stone; " + rig.describe(helper)))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - startEpoch[0] == 200,
                            "The first 872 K P8 batch must take its applied 200 ticks; " +
                                    rig.describe(helper));
                    // GTM auto-starts the tail on the same tick the first eight stone appear, so
                    // the remaining items are already consumed into the in-flight tail. The
                    // remaining-eight condition was asserted before the first batch finished.
                    helper.assertTrue(HeatTestRig.count(rig.input(), Items.COBBLESTONE) == 0,
                            "The auto-started 872 K tail must already own the remaining eight items; " +
                                    rig.describe(helper));
                    var tail = rig.logic().getLastRecipe();
                    helper.assertTrue(rig.logic().isWorking() && tail != null && tail.parallels == 8,
                            "The 872 K tail must already be an in-flight eight-parallel batch, found " +
                                    (tail == null ? "no recipe" : tail.parallels + " parallels") + ", " +
                                    "working=" + rig.logic().isWorking() + "; " + rig.describe(helper));
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.logic().isWorking(),
                        "Waiting for the 872 K tail batch; " + rig.describe(helper)))
                .thenExecute(() -> {
                    var recipe = rig.logic().getLastRecipe();
                    helper.assertTrue(recipe.parallels == 8,
                            "The 872 K tail must also run eight actual parallels, got " + recipe.parallels);
                    helper.assertTrue(heatInputOf(recipe) == 32L,
                            "The 872 K tail must also cost 32 HU/t, got " + heatInputOf(recipe));
                    var condition = temperatureCondition(recipe);
                    helper.assertTrue(condition != null && condition.getMinKelvin() == 673,
                            "The 872 K tail must require 673 K, condition " + condition);
                })
                .thenWaitUntil(() -> helper.assertTrue(HeatTestRig.count(rig.output(), Items.STONE) == 16,
                        "Waiting for the sixteen 872 K stone; " + rig.describe(helper)))
                .thenExecute(() -> {
                    helper.assertTrue(HeatTestRig.count(rig.input(), Items.COBBLESTONE) == 0,
                            "Both 872 K batches together must consume all sixteen items; " +
                                    rig.describe(helper));
                    helper.assertTrue(rig.heat().getTemperature() == 872,
                            "The 872 K fixture temperature must stay constant; " + rig.describe(helper));
                })
                // A fresh 873 K fixture and fresh sixteen-item input must now run one P16 batch.
                .thenExecute(() -> {
                    HeatTestRig.clearOutput(rig.output());
                    clearItems(rig.input());
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    rig.setFixtureHeat(rig.heat().getHeatCapacity(), 873);
                    rig.load(new ItemStack(Items.COBBLESTONE, 16));
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.logic().isWorking(),
                        "873 K must satisfy the single 16x MV batch; " + rig.describe(helper)))
                .thenExecute(() -> {
                    var recipe = rig.logic().getLastRecipe();
                    var origin = rig.logic().getLastOriginRecipe();
                    helper.assertTrue(origin != null && origin.duration == 200 &&
                                    origin.getInputEUt().getTotalEU() == 4L,
                            "The 873 K batch must still consume the native 200-tick / 4 EU/t recipe; " +
                                    rig.describe(helper));
                    helper.assertTrue(recipe.parallels == 16,
                            "Sixteen provided items at 873 K must run sixteen actual parallels, got " +
                                    recipe.parallels);
                    helper.assertTrue(heatInputOf(recipe) == 64L,
                            "Sixteen actual parallels must cost the literal 64 HU/t, got " +
                                    heatInputOf(recipe));
                    var condition = temperatureCondition(recipe);
                    helper.assertTrue(condition != null && condition.getMinKelvin() == 873,
                            "Sixteen actual parallels must require 873 K, condition " + condition);
                    helper.assertTrue(rig.logic().getDuration() == 200,
                            "No overclock fits the 873 K budget at sixteen parallels, duration must stay " +
                                    "the raw 200 ticks, got " + rig.logic().getDuration());
                    startEpoch[0] = helper.getLevel().getGameTime() - rig.logic().getProgress();
                })
                .thenWaitUntil(() -> helper.assertTrue(HeatTestRig.count(rig.output(), Items.STONE) == 16,
                        "Waiting for the sixteen 873 K stone; " + rig.describe(helper)))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - startEpoch[0] == 200,
                            "The 873 K P16 batch must take its applied 200 ticks; " + rig.describe(helper));
                    helper.assertTrue(HeatTestRig.count(rig.input(), Items.COBBLESTONE) == 0,
                            "The 873 K P16 batch must consume all sixteen items; " + rig.describe(helper));
                });
        sequence.thenSucceed();
    }

    /**
     * At 1673 K a 16x batch of the 4 EU/t recipe runs four stock overclocks: the stock loop leaves
     * 256 working EU/t and truncates 12.5 to 12 ticks, then three 200 K bonuses give
     * 12 * 0.9^3 = 8 ticks. Required temperature is derived from the post-overclock 256 EU/t, i.e.
     * 1073 K, and HU/t is the literal 256.
     */
    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 1200)
    public static void overclockOracleAt1673KelvinSixteenParallels(GameTestHelper helper) {
        var rig = installHatch(helper, 6);
        var hatch = rig.heat();
        helper.assertTrue(hatch.getMaxTemperature() == 1673,
                "The tier-6 hatch must allow the 1673 K oracle temperature");
        var sequence = rig.awaitFormed(helper)
                .thenExecute(() -> {
                    HeatTestRig.clearOutput(rig.output());
                    clearItems(rig.input());
                    rig.load(new ItemStack(Items.COBBLESTONE, 16));
                    rig.setFixtureHeat(hatch.getHeatCapacity(), 1673);
                });
        int[] appliedDuration = { -1 };
        long[] startEpoch = { -1L };
        sequence
                .thenWaitUntil(() -> {
                    if (rig.bank().getHeatStored() < hatch.getHeatCapacity() / 2) {
                        rig.setFixtureHeat(hatch.getHeatCapacity(), 1673);
                    }
                    helper.assertTrue(rig.logic().isWorking(),
                            "Waiting for the 1673 K sixteen-parallel batch; " + rig.describe(helper));
                })
                .thenExecute(() -> {
                    var recipe = rig.logic().getLastRecipe();
                    var origin = rig.logic().getLastOriginRecipe();
                    helper.assertTrue(origin != null && origin.duration == 200 &&
                                    origin.getInputEUt().getTotalEU() == 4L,
                            "The 1673 K batch must still load the native 200-tick / 4 EU/t recipe; " +
                                    rig.describe(helper));
                    helper.assertTrue(recipe.parallels == 16,
                            "The 1673 K batch must run sixteen actual parallels, got " + recipe.parallels);
                    helper.assertTrue(heatInputOf(recipe) == 256L,
                            "Four stock overclocks must leave the literal 256 HU/t, got " +
                                    heatInputOf(recipe));
                    var condition = temperatureCondition(recipe);
                    helper.assertTrue(condition != null && condition.getMinKelvin() == 1073,
                            "The post-overclock 256 EU/t must require 1073 K, condition " + condition);
                    appliedDuration[0] = rig.logic().getDuration();
                    helper.assertTrue(appliedDuration[0] == 8,
                            "The stock loop must truncate 12.5 to 12, then three 200 K bonuses must give " +
                                    "8 ticks, applied " + appliedDuration[0]);
                    helper.assertTrue(recipe.duration == appliedDuration[0],
                            "The applied 1673 K recipe duration must match the logic duration");
                    helper.assertTrue(itemOutputCount(recipe, Items.STONE) == 16,
                            "The 16x batch must keep sixteen native stone outputs, found " +
                                    itemOutputCount(recipe, Items.STONE));
                    startEpoch[0] = helper.getLevel().getGameTime() - rig.logic().getProgress();
                })
                .thenWaitUntil(() -> {
                    if (rig.bank().getHeatStored() < hatch.getHeatCapacity() / 2) {
                        rig.setFixtureHeat(hatch.getHeatCapacity(), 1673);
                    }
                    helper.assertTrue(HeatTestRig.count(rig.output(), Items.STONE) == 16,
                            "Waiting for the sixteen-oracle stone; " + rig.describe(helper));
                })
                .thenExecute(() -> {
                    long elapsed = helper.getLevel().getGameTime() - startEpoch[0];
                    helper.assertTrue(elapsed == appliedDuration[0],
                            "The 1673 K oracle batch must really finish in " + appliedDuration[0] +
                                    " ticks, took " + elapsed + "; " + rig.describe(helper));
                    helper.assertTrue(HeatTestRig.count(rig.input(), Items.COBBLESTONE) == 0,
                            "The 1673 K oracle batch must consume all sixteen cobblestone; " +
                                    rig.describe(helper));
                    var origin = rig.logic().getLastOriginRecipe();
                    helper.assertTrue(origin.duration == 200 &&
                                    origin.getInputEUt().getTotalEU() == 4L &&
                                    itemOutputCount(origin, Items.STONE) == 1,
                            "The native 200-tick / 4 EU/t / one-stone recipe must stay immutable; " +
                                    rig.describe(helper));
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------------------

    private static HeatTestRig.FurnaceRig installHatch(GameTestHelper helper, int tier) {
        helper.setBlock(HeatTestRig.HEAT_INPUT, HeatSourceTestSupport.facingState(
                ThermalMachines.HEAT_INPUT_HATCH[tier].getBlock(), Direction.UP));
        var rig = HeatTestRig.furnaceRig(helper);
        helper.assertTrue(rig.heat().getTemperature() == HeatTestRig.ROOM_TEMPERATURE,
                "A fresh fixture hatch must start at room temperature, got " +
                        rig.heat().getTemperature());
        return rig;
    }

    private static GameTestSequence thenBatch(GameTestSequence sequence, GameTestHelper helper,
            HeatTestRig.FurnaceRig rig, int providedItems, int expectedParallels, long expectedHeat,
            int fixtureKelvin, int requiredKelvin, int expectedDuration) {
        int[] appliedDuration = { -1 };
        long[] startEpoch = { -1L };
        return sequence
                .thenExecute(() -> {
                    HeatTestRig.clearOutput(rig.output());
                    clearItems(rig.input());
                })
                // Empty a moment so the previous batch's cached modified recipe cannot leak over.
                .thenIdle(10)
                .thenExecute(() -> {
                    rig.setFixtureHeat(rig.heat().getHeatCapacity(), fixtureKelvin);
                    rig.load(new ItemStack(Items.COBBLESTONE, providedItems));
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.logic().isWorking(),
                        "Waiting for the " + providedItems + "-item batch at " + fixtureKelvin + " K; " +
                                rig.describe(helper)))
                .thenExecute(() -> {
                    var recipe = rig.logic().getLastRecipe();
                    var origin = rig.logic().getLastOriginRecipe();
                    helper.assertTrue(origin != null && origin.duration == 200 &&
                                    origin.getInputEUt().getTotalEU() == 4L,
                            "The loaded native recipe must stay 200 ticks / 4 EU/t for every batch; " +
                                    rig.describe(helper));
                    helper.assertTrue(recipe.parallels == expectedParallels,
                            "The " + providedItems + "-item batch must run " + expectedParallels +
                                    " actual parallels, got " + recipe.parallels + "; " +
                                    rig.describe(helper));
                    helper.assertTrue(heatInputOf(recipe) == expectedHeat,
                            "The batch must cost the literal " + expectedHeat + " HU/t, got " +
                                    heatInputOf(recipe) + "; " + rig.describe(helper));
                    var condition = temperatureCondition(recipe);
                    helper.assertTrue(condition != null && condition.getMinKelvin() == requiredKelvin,
                            "The batch must require the literal " + requiredKelvin + " K, condition " +
                                    condition + "; " + rig.describe(helper));
                    helper.assertTrue(itemOutputCount(recipe, Items.STONE) == expectedParallels,
                            "The applied batch must keep one native stone per parallel, expected " +
                                    expectedParallels + " found " + itemOutputCount(recipe, Items.STONE));
                    appliedDuration[0] = rig.logic().getDuration();
                    helper.assertTrue(appliedDuration[0] == expectedDuration,
                            "The batch must apply the oracle duration " + expectedDuration + " ticks, got " +
                                    appliedDuration[0] + "; " + rig.describe(helper));
                    helper.assertTrue(recipe.duration == appliedDuration[0],
                            "The applied recipe duration must match the recipe logic duration; " +
                                    rig.describe(helper));
                    helper.assertTrue(rig.heat().getTemperature() == fixtureKelvin,
                            "The fixture temperature must stay at " + fixtureKelvin + " K during the batch; " +
                                    rig.describe(helper));
                    startEpoch[0] = helper.getLevel().getGameTime() - rig.logic().getProgress();
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        HeatTestRig.count(rig.output(), Items.STONE) == expectedParallels,
                        "Waiting for " + expectedParallels + " stone; " + rig.describe(helper)))
                .thenExecute(() -> {
                    long elapsed = helper.getLevel().getGameTime() - startEpoch[0];
                    helper.assertTrue(elapsed == appliedDuration[0],
                            "The batch must really finish in its applied " + appliedDuration[0] +
                                    " ticks, took " + elapsed + "; " + rig.describe(helper));
                    helper.assertTrue(HeatTestRig.count(rig.input(), Items.COBBLESTONE) == 0,
                            "The batch must consume all provided cobblestone; " + rig.describe(helper));
                });
    }

    private static void clearItems(net.minecraftforge.items.IItemHandlerModifiable inventory) {
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            inventory.setStackInSlot(slot, ItemStack.EMPTY);
        }
    }

    private static long heatInputOf(GTRecipe recipe) {
        long total = 0L;
        for (Content content : recipe.getTickInputContents(
                dev.stellarquantum.steam.heat.HeatRecipeCapability.CAP)) {
            total += dev.stellarquantum.steam.heat.HeatRecipeCapability.CAP.of(content.content);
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
            total += ingredient instanceof SizedIngredient sized ? sized.getAmount() : stacks[0].getCount();
        }
        return total;
    }

    // The heat container type is referenced to keep the fixture helper signature explicit.
    static {
        assert HeatContainer.class != null;
    }
}
