package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandlerModifiable;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * End-to-end heat furnace tests.
 *
 * <p>The natural chain case follows the user-chosen survival order: preheat the source first,
 * then install the heat input hatch, form the furnace and smelt the cobblestone. It never writes
 * HU/T or tops up a fixture. Only one real coal is inserted into the real lead coal combustor and
 * only one real cobblestone into the real item bus; the combustor stays physically in place below
 * the hole left by the removed hatch, so the same real source that heats up before the install
 * feeds the freshly placed hatch afterwards. Furnace-only cases use fixed HU/T fixtures and
 * keep the bank topped up to isolate parallel/temperature policy from source throughput.</p>
 *
 * <p>The user-chosen legacy conversion keeps the parallel/total-EU coupling: a batch's actual
 * parallel count decides its total EU/t, which decides both the required temperature and the
 * 200 K/0.9 speed bonus. Batches are therefore allowed <em>different</em> work times. The full
 * 673 K batch of eight cobblestone runs at eight actual parallels: 32 HU/t, required 673 K and
 * the raw 200 ticks. A one-item tail runs at one actual parallel: 7 HU/t, required 473 K and
 * 200 * 0.9 = 180 ticks at 673 K. These tests assert that difference instead of forcing the tail
 * to copy the full batch's duration.</p>
 *
 * <p>Work start is recorded as {@code gameTime - progress}, i.e. the tick the recipe really
 * started, and completion is compared against the duration the recipe logic actually applied.
 * That removes the one-tick observation artifact without weakening the duration assertion.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeatFurnaceTest {

    /**
     * The user-chosen survival order: preheat the real source, then install the heat input hatch,
     * let the furnace form, and smelt exactly one cobblestone.
     *
     * <p>The template arrives fully assembled for the other furnace cases, so this test first
     * removes the LV heat input hatch while leaving the lead coal combustor physically in place
     * below the resulting hole. With no hatch above it, the combustor stores the burn heat in its
     * own 2048 HU store (the survival "preheat" step). Only once the real source itself reaches
     * the 473 K recipe temperature is a fresh LV heat input hatch installed. That replacement is
     * crafted through the live vanilla recipe manager from independent literal early-tier
     * ingredients (stock steel plates, a steel wrench, a real GTM ULV circuit (a vacuum tube), and
     * the native GTM LV machine casing, itself crafted first from steel plates), and the block
     * placed into the hole is the block of the assembled item. The cached
     * {@link HeatTestRig.FurnaceRig} still references the removed hatch, so the rig is re-resolved
     * after the install and every post-install HU/T assertion reads the fresh hatch. The only
     * inputs are one coal and one cobblestone; no fixture writes HU or temperature here.</p>
     */
    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 2000)
    public static void naturalCoalPreheatThenInstallHatchFormsAndSmeltsOneCobblestone(GameTestHelper helper) {
        // The record must be re-resolved after the hatch is installed, so it is array-held.
        HeatTestRig.FurnaceRig[] rig = new HeatTestRig.FurnaceRig[1];
        long[] startEpoch = { -1L };
        int[] appliedDuration = { -1 };
        GTRecipe[] origin = new GTRecipe[1];
        helper.startSequence()
                .thenExecute(() -> {
                    // Take the real prebuilt controller/item buses, then remove the heat input
                    // hatch immediately, BEFORE the coal is inserted. The combustor below stays.
                    var initial = HeatTestRig.furnaceRig(helper);
                    rig[0] = initial;
                    var source = initial.combustor().getHeatContainer();
                    helper.assertTrue(source.getHeatStored() == 0,
                            "The natural source must start with 0 HU, got " + source.getHeatStored() +
                                    " HU; " + preheatState(initial));
                    helper.assertTrue(source.getTemperature() == HeatTestRig.ROOM_TEMPERATURE,
                            "The natural source must start at 293 K, got " + source.getTemperature() +
                                    " K; " + preheatState(initial));
                    helper.setBlock(HeatTestRig.HEAT_INPUT, Blocks.AIR);
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(heatInputAbsent(helper),
                            "The heat input hatch must be gone before the coal is lit; " +
                                    preheatState(rig[0]));
                    helper.assertFalse(rig[0].machine().isFormed(),
                            "A furnace without its heat input hatch must not form or work; " +
                                    preheatState(rig[0]));
                })
                .thenExecute(() -> {
                    var combustor = rig[0].combustor();
                    helper.assertTrue(heatInputAbsent(helper),
                            "The heat input hatch must still be absent when the coal is inserted; " +
                                    preheatState(rig[0]));
                    helper.assertFalse(rig[0].machine().isFormed(),
                            "The unconnected furnace must still be invalid when the coal is inserted; " +
                                    preheatState(rig[0]));
                    helper.assertFalse(rig[0].logic().isWorking(),
                            "An unformed furnace must not work; " + preheatState(rig[0]));
                    helper.assertTrue(combustor.getFuelMaxBurnTime() == 0 &&
                                    combustor.getFuelBurnTimeLeft() == 0,
                            "The source must not have burned anything before the single coal; " +
                                    HeatTestRig.describe(combustor));
                    // The only fuel of the whole test: one real coal in the real combustor.
                    helper.assertTrue(
                            combustor.importItems.insertItem(0, new ItemStack(Items.COAL), false).isEmpty(),
                            "The prebuilt combustor must accept exactly one coal; " +
                                    HeatTestRig.describe(combustor));
                })
                // Natural preheat: the source alone must reach the recipe temperature. The burn
                // counter proves the temperature comes from a real fuel burn, not a fixture.
                .thenWaitUntil(() -> {
                    var combustor = rig[0].combustor();
                    var source = combustor.getHeatContainer();
                    helper.assertTrue(source.getTemperature() >= 473,
                            "Waiting for the natural source preheat to reach 473 K, source is " +
                                    source.getTemperature() + " K; " + preheatState(rig[0]));
                    helper.assertTrue(source.getHeatStored() > 0,
                            "The natural preheat must also store HU, source has " +
                                    source.getHeatStored() + " HU; " + preheatState(rig[0]));
                    helper.assertTrue(combustor.getFuelMaxBurnTime() == HeatTestRig.COAL_BURN_TIME &&
                                    combustor.getFuelBurnTimeLeft() > 0 &&
                                    combustor.getFuelBurnTimeLeft() < HeatTestRig.COAL_BURN_TIME,
                            "The source heat must come from the real coal burn: max " +
                                    combustor.getFuelMaxBurnTime() + " ticks, " +
                                    combustor.getFuelBurnTimeLeft() + " left; " + preheatState(rig[0]));
                })
                .thenExecute(() -> {
                    var initial = rig[0];
                    helper.assertTrue(heatInputAbsent(helper),
                            "The heat input hatch must still be absent after the preheat; " +
                                    preheatState(initial));
                    helper.assertFalse(initial.machine().isFormed(),
                            "The preheated but unconnected furnace must not form; " +
                                    preheatState(initial));
                    helper.assertFalse(initial.logic().isWorking(),
                            "The preheated but unconnected furnace must not work; " +
                                    preheatState(initial));
                    helper.assertTrue(initial.bank().getHeatStored() == 0,
                            "The preheat must stay in the source, not reach the detached furnace bank, " +
                                    "bank " + initial.bank().getHeatStored() + " HU; " +
                                    preheatState(initial));
                    helper.assertTrue(HeatTestRig.count(initial.output(), Items.STONE) == 0,
                            "The preheat phase must not produce stone; " + preheatState(initial));
                    // Survival step 2: craft the replacement LV heat input hatch through the live
                    // vanilla recipe manager from independent literal early-LV ingredients, then
                    // install the exact assembled item in the hole above the burning source. The
                    // rig is rebuilt so the removed template hatch is never reused.
                    var installed = craftLvHeatInputHatch(helper);
                    placeAssembledHatch(helper, HeatTestRig.HEAT_INPUT, installed);
                    rig[0] = HeatTestRig.furnaceRig(helper);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig[0].machine().isFormed(),
                        "Waiting for the furnace to reform with the freshly installed heat input hatch; " +
                                rig[0].describe(helper)))
                .thenExecute(() -> rig[0].load(new ItemStack(Items.COBBLESTONE)))
                .thenWaitUntil(() -> helper.assertTrue(rig[0].logic().isWorking(),
                        "Waiting for the naturally preheated furnace recipe; " + rig[0].describe(helper)))
                .thenExecute(() -> {
                    var fresh = rig[0];
                    origin[0] = HeatTestRig.loadedRecipe(helper, fresh);
                    var modified = fresh.logic().getLastRecipe();
                    HeatTestRig.assertThermalRecipe(helper, fresh, origin[0], modified);
                    // The loaded raw proof: the stock FURNACE_RECIPES cobblestone -> stone recipe is
                    // still exactly the native 200-tick / 4 EU/t recipe the converter reads.
                    helper.assertTrue(origin[0].duration == 200,
                            "The loaded raw furnace recipe must stay the native 200-tick cobble recipe, got " +
                                    origin[0].duration + " ticks; " + fresh.describe(helper));
                    helper.assertTrue(origin[0].getInputEUt().getTotalEU() == 4L,
                            "The loaded raw furnace recipe must keep its native 4 EU/t input, got " +
                                    origin[0].getInputEUt().getTotalEU() + " EU/t; " + fresh.describe(helper));
                    helper.assertTrue(modified.parallels == 1,
                            "One cobblestone must be one actual parallel, got " + modified.parallels + "; " +
                                    fresh.describe(helper));
                    helper.assertTrue(HeatTestRig.heatInputOf(modified) == 7L,
                            "One ULV parallel must cost the 7 HU/t minimum, got " +
                                    HeatTestRig.heatInputOf(modified) + " HU/t; " + fresh.describe(helper));
                    var condition = HeatTestRig.temperatureCondition(modified);
                    helper.assertTrue(condition != null && condition.getMinKelvin() == 473,
                            "One ULV parallel must require 473 K, condition " + condition + "; " +
                                    fresh.describe(helper));
                    helper.assertTrue(fresh.heat().getTemperature() >= condition.getMinKelvin(),
                            "The naturally preheated hatch must reach the recipe temperature " +
                                    condition.getMinKelvin() + "K without a fixture; " +
                                    fresh.describe(helper));
                    helper.assertTrue(fresh.heat().getTemperature() < 673,
                            "The preheated chain must start below the 673 K tier boundary so the raw " +
                                    "200-tick duration applies, hatch is " + fresh.heat().getTemperature() +
                                    "K; " + fresh.describe(helper));
                    // Capture the APPLIED duration, not the raw recipe's duration.
                    appliedDuration[0] = fresh.logic().getDuration();
                    helper.assertTrue(appliedDuration[0] == 200,
                            "A naturally warmed start in 473..672 K must apply the raw 200-tick duration, got " +
                                    appliedDuration[0] + "; " + fresh.describe(helper));
                    helper.assertTrue(modified.duration == appliedDuration[0],
                            "The applied recipe duration must match the recipe logic duration; " +
                                    fresh.describe(helper));
                    assertStoneOutput(helper, fresh, modified, 1, "naturally preheated one-item batch");
                    startEpoch[0] = helper.getLevel().getGameTime() - fresh.logic().getProgress();
                })
                .thenWaitUntil(() -> helper.assertTrue(HeatTestRig.count(rig[0].output(), Items.STONE) == 1,
                        "Waiting for the single natural-preheat stone; " + rig[0].describe(helper)))
                .thenExecute(() -> {
                    var fresh = rig[0];
                    long elapsed = helper.getLevel().getGameTime() - startEpoch[0];
                    helper.assertTrue(elapsed == appliedDuration[0],
                            "One natural-preheat item must take the applied " + appliedDuration[0] +
                                    " ticks, took " + elapsed + "; " + fresh.describe(helper));
                    helper.assertTrue(HeatTestRig.count(fresh.input(), Items.COBBLESTONE) == 0,
                            "The natural chain must really consume its cobblestone; " + fresh.describe(helper));
                    helper.assertTrue(HeatTestRig.count(fresh.output(), Items.STONE) == 1 &&
                                    HeatTestRig.totalCount(fresh.output()) == 1,
                            "The natural chain must produce exactly one stone, output has " +
                                    HeatTestRig.totalCount(fresh.output()) + "; " + fresh.describe(helper));
                    // Real burn proof retained: the source is still the only heat origin.
                    var combustor = fresh.combustor();
                    helper.assertTrue(combustor.getFuelMaxBurnTime() > 0 &&
                                    combustor.getFuelBurnTimeLeft() < combustor.getFuelMaxBurnTime(),
                            "The finished chain must still show the real coal burn, max " +
                                    combustor.getFuelMaxBurnTime() + " ticks, " +
                                    combustor.getFuelBurnTimeLeft() + " left; " + fresh.describe(helper));
                    // The native recipe object must not have been mutated by the thermal modifier.
                    helper.assertTrue(origin[0].duration == 200 &&
                                    origin[0].getInputEUt().getTotalEU() == 4L,
                            "The loaded native furnace recipe must keep its 200-tick / 4 EU/t proof after the " +
                                    "run; " + fresh.describe(helper));
                    helper.assertTrue(itemOutputCount(origin[0], Items.STONE) == 1,
                            "The native furnace recipe must still produce exactly one stone; " +
                                    fresh.describe(helper));
                })
                .thenSucceed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 800)
    public static void drainingHeatPausesTheRecipeAndRestoringHeatResumesIt(GameTestHelper helper) {
        var rig = HeatTestRig.furnaceRig(helper);
        int[] pausedProgress = { -1 };
        rig.awaitFormed(helper)
                .thenExecute(() -> rig.setFixtureHeat(HeatTestRig.LV_HEAT_CAPACITY, HeatTestRig.LV_MAX_TEMPERATURE))
                .thenExecute(() -> rig.load(new ItemStack(Items.COBBLESTONE, 4)))
                .thenWaitUntil(() -> {
                    rig.topUpFixtureHeat();
                    helper.assertTrue(rig.logic().isWorking(),
                            "Waiting for the fixture-heated recipe; " + rig.describe(helper));
                })
                .thenWaitUntil(() -> {
                    rig.topUpFixtureHeat();
                    helper.assertTrue(rig.logic().getProgress() >= 2,
                            "Waiting for progress before draining heat; " + rig.describe(helper));
                })
                .thenExecute(() -> {
                    rig.drainFixtureHeat();
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.logic().isWaiting(),
                        "Draining heat below the recipe temperature must pause the furnace; " +
                                rig.describe(helper)))
                .thenIdle(5)
                .thenExecute(() -> {
                    pausedProgress[0] = rig.logic().getProgress();
                    helper.assertTrue(HeatTestRig.count(rig.output(), Items.STONE) == 0,
                            "A heat-paused recipe must not emit stone; " + rig.describe(helper));
                })
                .thenIdle(10)
                .thenExecute(() -> helper.assertTrue(rig.logic().getProgress() == pausedProgress[0],
                        "A heat-paused recipe must not advance, progress was " + pausedProgress[0] +
                                " now " + rig.logic().getProgress() + "; " + rig.describe(helper)))
                .thenExecute(() -> rig.setFixtureHeat(HeatTestRig.LV_HEAT_CAPACITY, HeatTestRig.LV_MAX_TEMPERATURE))
                .thenWaitUntil(() -> {
                    rig.topUpFixtureHeat();
                    helper.assertTrue(rig.logic().isWorking(),
                            "Restoring HU/T must resume the paused furnace; " + rig.describe(helper));
                })
                .thenWaitUntil(() -> {
                    rig.topUpFixtureHeat();
                    helper.assertTrue(HeatTestRig.count(rig.output(), Items.STONE) == 4,
                            "The resumed furnace must yield four stone; " + rig.describe(helper));
                })
                .thenExecute(() -> helper.assertTrue(HeatTestRig.count(rig.input(), Items.COBBLESTONE) == 0,
                        "The resumed batch must consume all four cobblestone; " + rig.describe(helper)))
                .thenSucceed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 300)
    public static void doesNotConsumeInputOrHeatWithoutAWorkingRecipe(GameTestHelper helper) {
        var rig = HeatTestRig.furnaceRig(helper);
        rig.awaitFormed(helper)
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertFalse(rig.logic().isWorking(),
                            "An empty furnace must not work; " + rig.describe(helper));
                    // No input: a heat furnace must not burn bank HU while idle.
                    helper.assertTrue(rig.bank().getHeatStored() == 0,
                            "An empty furnace must not consume heat, bank " + rig.bank().getHeatStored() +
                                    " HU; " + rig.describe(helper));
                    helper.assertTrue(rig.bank().getTemperature() == HeatTestRig.ROOM_TEMPERATURE,
                            "An empty furnace bank must stay at room temperature, got " +
                                    rig.bank().getTemperature() + "K; " + rig.describe(helper));
                })
                .thenExecute(() -> rig.setFixtureHeat(HeatTestRig.LV_HEAT_CAPACITY, HeatTestRig.LV_MAX_TEMPERATURE))
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(rig.bank().getHeatStored() == HeatTestRig.LV_HEAT_CAPACITY,
                            "Without input the furnace must not consume fixture HU, bank " +
                                    rig.bank().getHeatStored() + " HU; " + rig.describe(helper));
                    helper.assertTrue(rig.bank().getTemperature() == HeatTestRig.LV_MAX_TEMPERATURE,
                            "Without input the furnace bank temperature must stay at 673 K, got " +
                                    rig.bank().getTemperature() + "K; " + rig.describe(helper));
                    // Now prove the converse: with input but no heat the furnace consumes neither.
                    rig.drainFixtureHeat();
                    rig.load(new ItemStack(Items.COBBLESTONE, 3));
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertFalse(rig.logic().isWorking(),
                            "A furnace with 0 HU must not start; " + rig.describe(helper));
                    helper.assertTrue(HeatTestRig.count(rig.input(), Items.COBBLESTONE) == 3,
                            "A heat-starved furnace must leave all three cobblestone in the input bus; " +
                                    rig.describe(helper));
                    helper.assertTrue(HeatTestRig.count(rig.output(), Items.STONE) == 0,
                            "A heat-starved furnace must not produce stone; " + rig.describe(helper));
                })
                .thenSucceed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 300)
    public static void fullOutputBusDoesNotSwallowInput(GameTestHelper helper) {
        var rig = HeatTestRig.furnaceRig(helper);
        int[] outputBefore = { 0 };
        rig.awaitFormed(helper)
                .thenExecute(() -> {
                    rig.setFixtureHeat(HeatTestRig.LV_HEAT_CAPACITY, HeatTestRig.LV_MAX_TEMPERATURE);
                    // Output buses reject external insertion by design; fill the backing slots.
                    HeatTestRig.fillOutputBacking(rig.output(), Items.STONE);
                    outputBefore[0] = HeatTestRig.totalCount(rig.output());
                })
                .thenExecute(() -> rig.load(new ItemStack(Items.COBBLESTONE, 2)))
                .thenIdle(30)
                .thenExecute(() -> {
                    helper.assertFalse(rig.logic().isWorking(),
                            "A furnace whose output is saturated must not start; " + rig.describe(helper));
                    helper.assertTrue(HeatTestRig.count(rig.input(), Items.COBBLESTONE) == 2,
                            "A saturated output must not swallow cobblestone, input has " +
                                    HeatTestRig.count(rig.input(), Items.COBBLESTONE) + "; " +
                                    rig.describe(helper));
                    helper.assertTrue(HeatTestRig.totalCount(rig.output()) == outputBefore[0],
                            "A saturated output must keep its exact contents, was " + outputBefore[0] +
                                    " now " + HeatTestRig.totalCount(rig.output()) + "; " +
                                    rig.describe(helper));
                })
                .thenSucceed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 600)
    public static void structureFailureDetachesTheBankAndReformingRestoresProcessing(GameTestHelper helper) {
        var rig = HeatTestRig.furnaceRig(helper);
        rig.awaitFormed(helper)
                .thenExecute(() -> rig.setFixtureHeat(HeatTestRig.LV_HEAT_CAPACITY, HeatTestRig.LV_MAX_TEMPERATURE))
                .thenExecute(() -> {
                    helper.assertTrue(rig.bank().getHeatStored() > 0,
                            "The formed furnace must aggregate hatch heat into its bank; " +
                                    rig.describe(helper));
                    helper.setBlock(HeatTestRig.REMOVABLE_CASING, Blocks.AIR);
                })
                .thenWaitUntil(() -> helper.assertFalse(rig.machine().isFormed(),
                        "Removing a steel casing must invalidate the furnace; " + rig.describe(helper)))
                .thenExecute(() -> {
                    helper.assertTrue(rig.bank().getHeatStored() == 0,
                            "An invalidated furnace must detach to an empty bank, bank " +
                                    rig.bank().getHeatStored() + " HU; " + rig.describe(helper));
                    rig.load(new ItemStack(Items.COBBLESTONE));
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    helper.assertTrue(HeatTestRig.count(rig.input(), Items.COBBLESTONE) == 1,
                            "An invalidated furnace must not consume input; " + rig.describe(helper));
                    helper.assertTrue(HeatTestRig.count(rig.output(), Items.STONE) == 0,
                            "An invalidated furnace must not produce output; " + rig.describe(helper));
                })
                .thenExecute(() -> helper.setBlock(HeatTestRig.REMOVABLE_CASING,
                        GTBlocks.CASING_STEEL_SOLID.get()))
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Restoring the casing must reform the furnace; " + rig.describe(helper)))
                .thenWaitUntil(() -> helper.assertTrue(HeatTestRig.count(rig.output(), Items.STONE) == 1,
                        "The reformed furnace must process the waiting cobblestone; " + rig.describe(helper)))
                .thenSucceed();
    }

    /**
     * Real full + tail batches: exactly eight cobblestone at 673 K, then exactly one at 673 K.
     *
     * <p>The full batch is capped by the LV voltage budget (32 EU/t / 4 EU/t = 8 actual parallels,
     * never the nominal 16) and keeps the raw 200-tick duration. The tail's single parallel makes
     * its total EU/t ULV, so it only requires 473 K, costs the 7 HU/t minimum and gets the one
     * 200 K speed step: 180 ticks. Both batches are measured from their real work-start epoch and
     * must finish in their own applied duration.</p>
     */
    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 1200)
    public static void fullEightItemBatchAndOneItemTailKeepTheirOwnActualDurations(GameTestHelper helper) {
        var rig = HeatTestRig.furnaceRig(helper);
        long[] fullStart = { -1L };
        int[] fullDuration = { -1 };
        long[] tailStart = { -1L };
        int[] tailDuration = { -1 };
        rig.awaitFormed(helper)
                .thenExecute(() -> rig.setFixtureHeat(HeatTestRig.LV_HEAT_CAPACITY, HeatTestRig.LV_MAX_TEMPERATURE))
                .thenExecute(() -> rig.load(new ItemStack(Items.COBBLESTONE, 8)))
                .thenWaitUntil(() -> {
                    rig.topUpFixtureHeat();
                    helper.assertTrue(rig.logic().isWorking(),
                            "Waiting for the eight-item full batch; " + rig.describe(helper));
                })
                .thenExecute(() -> {
                    var recipe = rig.logic().getLastRecipe();
                    helper.assertTrue(recipe != null,
                            "The eight-item batch must expose an applied recipe; " + rig.describe(helper));
                    // The applied P8 conversion must keep the native recipe raw proof and must not
                    // alias or mutate the loaded 200-tick / 4 EU/t recipe.
                    var origin = HeatTestRig.loadedRecipe(helper, rig);
                    HeatTestRig.assertThermalRecipe(helper, rig, origin, recipe);
                    helper.assertTrue(origin.duration == 200 && origin.getInputEUt().getTotalEU() == 4L,
                            "The loaded raw furnace recipe must stay the native 200-tick / 4 EU/t proof, got " +
                                    origin.duration + " ticks / " + origin.getInputEUt().getTotalEU() +
                                    " EU/t; " + rig.describe(helper));
                    helper.assertTrue(recipe.parallels == 8,
                            "Eight provided items at 673 K must run at eight actual parallels (the actual " +
                                    "voltage budget), never an assumed sixteen, got " + recipe.parallels +
                                    "; " + rig.describe(helper));
                    helper.assertTrue(HeatTestRig.heatInputOf(recipe) == 32L,
                            "Eight actual parallels must cost 32 HU/t, got " +
                                    HeatTestRig.heatInputOf(recipe) + " HU/t; " + rig.describe(helper));
                    var condition = HeatTestRig.temperatureCondition(recipe);
                    helper.assertTrue(condition != null && condition.getMinKelvin() == 673,
                            "Eight actual parallels must require 673 K, condition " + condition + "; " +
                                    rig.describe(helper));
                    helper.assertTrue(rig.heat().getTemperature() == HeatTestRig.LV_MAX_TEMPERATURE,
                            "The furnace-only full batch must run at a constant 673 K, hatch is " +
                                    rig.heat().getTemperature() + "K; " + rig.describe(helper));
                    fullDuration[0] = rig.logic().getDuration();
                    helper.assertTrue(fullDuration[0] == 200,
                            "The eight-item full batch must apply the raw 200-tick duration, got " +
                                    fullDuration[0] + "; " + rig.describe(helper));
                    helper.assertTrue(recipe.duration == fullDuration[0],
                            "The applied full-batch recipe duration must match the recipe logic duration; " +
                                    rig.describe(helper));
                    assertStoneOutput(helper, rig, recipe, 8, "eight-item full batch");
                    fullStart[0] = helper.getLevel().getGameTime() - rig.logic().getProgress();
                })
                .thenWaitUntil(() -> {
                    rig.topUpFixtureHeat();
                    helper.assertTrue(HeatTestRig.count(rig.output(), Items.STONE) == 8,
                            "Waiting for exactly eight stone from the full batch; " + rig.describe(helper));
                })
                .thenExecute(() -> {
                    long elapsed = helper.getLevel().getGameTime() - fullStart[0];
                    helper.assertTrue(elapsed == fullDuration[0],
                            "The eight-item full batch must actually finish in its applied " + fullDuration[0] +
                                    " ticks, took " + elapsed + "; " + rig.describe(helper));
                    helper.assertTrue(HeatTestRig.count(rig.input(), Items.COBBLESTONE) == 0,
                            "The eight-item full batch must consume all eight cobblestone; " +
                                    rig.describe(helper));
                    helper.assertTrue(rig.heat().getTemperature() == HeatTestRig.LV_MAX_TEMPERATURE,
                            "The full batch must keep 673 K throughout, hatch is " +
                                    rig.heat().getTemperature() + "K; " + rig.describe(helper));
                })
                .thenExecute(() -> HeatTestRig.clearOutput(rig.output()))
                // Let the finished full batch drop its cached modified recipe before the tail is
                // loaded, so the tail's one-item conversion is really derived again.
                .thenIdle(5)
                .thenExecute(() -> rig.load(new ItemStack(Items.COBBLESTONE)))
                .thenWaitUntil(() -> {
                    rig.topUpFixtureHeat();
                    helper.assertTrue(rig.logic().isWorking(),
                            "Waiting for the one-item tail batch; " + rig.describe(helper));
                })
                .thenExecute(() -> {
                    var recipe = rig.logic().getLastRecipe();
                    helper.assertTrue(recipe != null,
                            "The one-item tail must expose an applied recipe; " + rig.describe(helper));
                    helper.assertTrue(recipe.parallels == 1,
                            "A one-item tail must run at exactly one actual parallel, got " +
                                    recipe.parallels + "; " + rig.describe(helper));
                    helper.assertTrue(HeatTestRig.heatInputOf(recipe) == 7L,
                            "One actual parallel must cost the 7 HU/t minimum, got " +
                                    HeatTestRig.heatInputOf(recipe) + " HU/t; " + rig.describe(helper));
                    var condition = HeatTestRig.temperatureCondition(recipe);
                    helper.assertTrue(condition != null && condition.getMinKelvin() == 473,
                            "One actual parallel must require only 473 K, condition " + condition + "; " +
                                    rig.describe(helper));
                    tailDuration[0] = rig.logic().getDuration();
                    helper.assertTrue(tailDuration[0] == 180,
                            "A one-item tail at 673 K must apply the 0.9 temperature-speed duration of 180 " +
                                    "ticks, got " + tailDuration[0] + "; " + rig.describe(helper));
                    helper.assertTrue(recipe.duration == tailDuration[0],
                            "The applied tail recipe duration must match the recipe logic duration; " +
                                    rig.describe(helper));
                    assertStoneOutput(helper, rig, recipe, 1, "one-item tail");
                    tailStart[0] = helper.getLevel().getGameTime() - rig.logic().getProgress();
                })
                .thenWaitUntil(() -> {
                    rig.topUpFixtureHeat();
                    helper.assertTrue(HeatTestRig.count(rig.output(), Items.STONE) == 1,
                            "Waiting for exactly one tail stone; " + rig.describe(helper));
                })
                .thenExecute(() -> {
                    long elapsed = helper.getLevel().getGameTime() - tailStart[0];
                    helper.assertTrue(elapsed == tailDuration[0],
                            "The one-item tail must actually finish in its applied " + tailDuration[0] +
                                    " ticks, took " + elapsed + "; " + rig.describe(helper));
                    helper.assertFalse(tailDuration[0] == fullDuration[0],
                            "The tail keeps its own work time instead of copying the full batch: full " +
                                    fullDuration[0] + " ticks at eight parallels, tail " + tailDuration[0] +
                                    " ticks at one; " + rig.describe(helper));
                    helper.assertTrue(HeatTestRig.count(rig.input(), Items.COBBLESTONE) == 0,
                            "The tail must consume its one cobblestone; " + rig.describe(helper));
                    helper.assertTrue(HeatTestRig.totalCount(rig.output()) == 1,
                            "The tail must produce exactly one stone, output has " +
                                    HeatTestRig.totalCount(rig.output()) + "; " + rig.describe(helper));
                })
                .thenSucceed();
    }

    /**
     * Actual voltage-budget / required-temperature boundary sequence.
     *
     * <p>At 293 K and 472 K the applied ULV batch still needs 473 K, so it must not consume any
     * input or fixture HU. At 473 K and 672 K the eight-EU/t budget caps two provided items at
     * two actual parallels (8 HU/t, required 473 K, raw 200 ticks; the 199 K difference to 672 K
     * is not a 200 K speed step). At 673 K the budget rises to 32 EU/t, so nine provided items
     * run at eight actual parallels only (32 HU/t, required 673 K, raw 200 ticks): the ninth item
     * is beyond the voltage budget and must not be assumed into the batch.</p>
     */
    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 2400)
    public static void actualVoltageBudgetAndRequiredTemperatureBoundaries(GameTestHelper helper) {
        var rig = HeatTestRig.furnaceRig(helper);
        var sequence = rig.awaitFormed(helper);
        sequence = thenNoInputConsumption(sequence, helper, rig, "293 K", 293);
        sequence = thenNoInputConsumption(sequence, helper, rig, "472 K", 472);
        sequence = thenFixtureBatch(sequence, helper, rig,
                new FixtureBatch("473 K two-item batch", 473, 2, 2, 8L, 473, 200));
        sequence = thenFixtureBatch(sequence, helper, rig,
                new FixtureBatch("672 K two-item batch", 672, 2, 2, 8L, 473, 200));
        // Last phase: the ninth item legitimately starts a tail batch after this one, so the
        // boundary sequence stops after measuring the full eight-parallel batch itself.
        sequence = thenFixtureBatch(sequence, helper, rig,
                new FixtureBatch("673 K nine-item budget batch", 673, 9, 8, 32L, 673, 200));
        sequence.thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // Boundary-sequence helpers
    // ---------------------------------------------------------------------------------------------

    private record FixtureBatch(String label, int kelvin, int items, int parallels, long heatPerTick,
            int requiredKelvin, int duration) {}

    private static GameTestSequence thenNoInputConsumption(GameTestSequence sequence, GameTestHelper helper,
            HeatTestRig.FurnaceRig rig, String label, int kelvin) {
        return sequence
                .thenExecute(() -> {
                    HeatTestRig.clearOutput(rig.output());
                    clearItems(rig.input());
                    rig.setFixtureHeat(HeatTestRig.LV_HEAT_CAPACITY, kelvin);
                    rig.load(new ItemStack(Items.COBBLESTONE, 2));
                })
                .thenIdle(30)
                .thenExecute(() -> {
                    helper.assertFalse(rig.logic().isWorking(),
                            label + " is below the 473 K requirement and must not start; " +
                                    rig.describe(helper));
                    helper.assertTrue(HeatTestRig.count(rig.input(), Items.COBBLESTONE) == 2,
                            label + " must not consume cobblestone, input has " +
                                    HeatTestRig.count(rig.input(), Items.COBBLESTONE) + "; " +
                                    rig.describe(helper));
                    helper.assertTrue(HeatTestRig.count(rig.output(), Items.STONE) == 0,
                            label + " must not produce stone; " + rig.describe(helper));
                    helper.assertTrue(rig.bank().getHeatStored() == HeatTestRig.LV_HEAT_CAPACITY,
                            label + " must not drain fixture HU, bank " + rig.bank().getHeatStored() +
                                    " HU; " + rig.describe(helper));
                    helper.assertTrue(rig.bank().getTemperature() == kelvin,
                            label + " must keep its fixture temperature, bank " +
                                    rig.bank().getTemperature() + "K; " + rig.describe(helper));
                });
    }

    private static GameTestSequence thenFixtureBatch(GameTestSequence sequence, GameTestHelper helper,
            HeatTestRig.FurnaceRig rig, FixtureBatch batch) {
        long[] startEpoch = { -1L };
        int[] appliedDuration = { -1 };
        return sequence
                .thenExecute(() -> {
                    HeatTestRig.clearOutput(rig.output());
                    clearItems(rig.input());
                })
                // Empty the machine briefly so the previous batch's cached modified recipe cannot be
                // reused; the next batch is converted at its own temperature/parallel boundary.
                .thenIdle(10)
                .thenExecute(() -> {
                    rig.setFixtureHeat(HeatTestRig.LV_HEAT_CAPACITY, batch.kelvin());
                    rig.load(new ItemStack(Items.COBBLESTONE, batch.items()));
                })
                .thenWaitUntil(() -> {
                    topUpAt(rig, batch.kelvin());
                    helper.assertTrue(rig.logic().isWorking(),
                            "Waiting for the " + batch.label() + "; " + rig.describe(helper));
                })
                .thenExecute(() -> {
                    var recipe = rig.logic().getLastRecipe();
                    helper.assertTrue(recipe != null,
                            "The " + batch.label() + " must expose an applied recipe; " + rig.describe(helper));
                    helper.assertTrue(recipe.parallels == batch.parallels(),
                            "At " + batch.kelvin() + " K with " + batch.items() + " provided items the actual " +
                                    "parallel count must be " + batch.parallels() + " (the actual voltage " +
                                    "budget / supplied input), got " + recipe.parallels + "; " +
                                    rig.describe(helper));
                    helper.assertTrue(HeatTestRig.heatInputOf(recipe) == batch.heatPerTick(),
                            "At " + batch.parallels() + " actual parallels the applied HU/t must be " +
                                    batch.heatPerTick() + ", got " + HeatTestRig.heatInputOf(recipe) +
                                    "; " + rig.describe(helper));
                    var condition = HeatTestRig.temperatureCondition(recipe);
                    helper.assertTrue(condition != null &&
                                    condition.getMinKelvin() == batch.requiredKelvin(),
                            "At " + batch.parallels() + " actual parallels the required temperature must be " +
                                    batch.requiredKelvin() + "K, condition " + condition + "; " +
                                    rig.describe(helper));
                    appliedDuration[0] = rig.logic().getDuration();
                    helper.assertTrue(appliedDuration[0] == batch.duration(),
                            "The " + batch.label() + " must apply " + batch.duration() + " ticks, got " +
                                    appliedDuration[0] + "; " + rig.describe(helper));
                    helper.assertTrue(recipe.duration == appliedDuration[0],
                            "The applied recipe duration must match the recipe logic duration; " +
                                    rig.describe(helper));
                    assertStoneOutput(helper, rig, recipe, batch.parallels(), batch.label());
                    helper.assertTrue(rig.heat().getTemperature() == batch.kelvin(),
                            "The fixture temperature must stay at " + batch.kelvin() + "K during the pure " +
                                    batch.label() + ", hatch is " + rig.heat().getTemperature() + "K; " +
                                    rig.describe(helper));
                    startEpoch[0] = helper.getLevel().getGameTime() - rig.logic().getProgress();
                })
                .thenWaitUntil(() -> {
                    topUpAt(rig, batch.kelvin());
                    helper.assertTrue(HeatTestRig.count(rig.output(), Items.STONE) == batch.parallels(),
                            "Waiting for the " + batch.label() + " to emit " + batch.parallels() +
                                    " stone; " + rig.describe(helper));
                })
                .thenExecute(() -> {
                    long elapsed = helper.getLevel().getGameTime() - startEpoch[0];
                    helper.assertTrue(elapsed == appliedDuration[0],
                            "The " + batch.label() + " must actually finish in its applied " +
                                    appliedDuration[0] + " ticks, took " + elapsed + "; " +
                                    rig.describe(helper));
                    if (batch.items() == batch.parallels()) {
                        helper.assertTrue(HeatTestRig.count(rig.input(), Items.COBBLESTONE) == 0,
                                "The " + batch.label() + " must consume every supplied cobblestone; " +
                                        rig.describe(helper));
                    }
                });
    }

    // ---------------------------------------------------------------------------------------------
    // Survival crafting and placement of the replacement hatch
    // ---------------------------------------------------------------------------------------------

    /**
     * Crafts the LV heat input hatch through the live vanilla recipe manager from independent
     * literal early-tier ingredients: the native GTM LV machine casing is crafted first from eight
     * stock {@code gtceu:steel_plate}s around a real {@code gtceu:steel_wrench} (GTM's own
     * casing_lv layout), then the production hatch recipe uses that exact crafted casing plus six
     * more stock steel plates, one real {@code gtceu:vacuum_tube} (the ULV circuit tag item the
     * shipped recipe permanently requires) and the steel wrench. Nothing is read back from the
     * recipe under test.
     */
    private static ItemStack craftLvHeatInputHatch(GameTestHelper helper) {
        var plate = item(helper, "gtceu:steel_plate");
        var wrench = item(helper, "gtceu:steel_wrench");
        var casing = item(helper, "gtceu:lv_machine_casing");
        var circuit = item(helper, "gtceu:vacuum_tube");
        var hatch = item(helper, "stellar_quantum_steam:lv_heat_input_hatch");

        var craftedCasing = craftShaped(helper, "The native LV machine casing", wrench, 4, casing,
                new ItemStack(plate), new ItemStack(plate), new ItemStack(plate),
                new ItemStack(plate), new ItemStack(wrench), new ItemStack(plate),
                new ItemStack(plate), new ItemStack(plate), new ItemStack(plate));

        return craftShaped(helper, "The LV heat input hatch", wrench, 6, hatch,
                new ItemStack(plate), craftedCasing.copyWithCount(1), new ItemStack(plate),
                new ItemStack(plate), new ItemStack(circuit), new ItemStack(plate),
                new ItemStack(wrench), new ItemStack(plate), new ItemStack(plate));
    }

    /**
     * Runs one shaped workbench craft through the live recipe manager and checks the assembled
     * result plus the reusable tool remainder; every other slot must be consumed.
     */
    private static ItemStack craftShaped(GameTestHelper helper, String label, Item tool, int toolSlot,
            Item expected, ItemStack... slots) {
        var grid = grid(slots);
        var found = helper.getLevel().getRecipeManager()
                .getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(found.isPresent(), label + " must resolve a real workbench recipe");
        var remaining = found.orElseThrow().getRemainingItems(grid);
        for (int slot = 0; slot < remaining.size(); slot++) {
            var left = remaining.get(slot);
            if (slot == toolSlot) {
                helper.assertTrue(left.is(tool) && left.getCount() == 1 &&
                                left.getDamageValue() == grid.getItem(slot).getDamageValue() + 1,
                        label + " must return the used " + tool + " once-damaged in slot " + toolSlot +
                                ", got " + left);
            } else {
                helper.assertTrue(left.isEmpty(),
                        label + " must consume slot " + slot + ", leftover " + left);
            }
        }
        var assembled = found.orElseThrow().assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(assembled.is(expected) && assembled.getCount() == 1,
                label + " must assemble exactly one " + expected + ", got " + assembled);
        return assembled;
    }

    /** Places the assembled hatch item as its own block, facing up above the real source. */
    private static void placeAssembledHatch(GameTestHelper helper, BlockPos pos, ItemStack stack) {
        helper.assertTrue(stack.getItem() instanceof BlockItem,
                "The assembled LV heat input hatch must be a placeable block item, got " + stack);
        var block = ((BlockItem) stack.getItem()).getBlock();
        var state = block.defaultBlockState();
        helper.assertTrue(state.hasProperty(BlockStateProperties.FACING),
                "The LV heat input hatch must expose its placement facing, found " + state);
        // The template part sits above the source and is installed facing up; input hatches accept
        // heat from every face, so only the physical block state carries that placement.
        helper.setBlock(pos, state.setValue(BlockStateProperties.FACING, Direction.UP));
        var placed = helper.getLevel().getBlockState(helper.absolutePos(pos));
        helper.assertTrue(placed.is(block) &&
                        placed.getValue(BlockStateProperties.FACING) == Direction.UP,
                "The assembled " + stack + " must be placed as its own upward-facing block " + block +
                        ", found " + placed);
    }

    private static TransientCraftingContainer grid(ItemStack... slots) {
        var grid = new TransientCraftingContainer(new AbstractContainerMenu(null, -1) {
            @Override
            public ItemStack quickMoveStack(Player player, int slot) {
                return ItemStack.EMPTY;
            }

            @Override
            public boolean stillValid(Player player) {
                return true;
            }
        }, 3, 3);
        for (int slot = 0; slot < slots.length; slot++) grid.setItem(slot, slots[slot].copyWithCount(1));
        return grid;
    }

    private static Item item(GameTestHelper helper, String namespacedId) {
        var key = ResourceLocation.parse(namespacedId);
        var registered = ForgeRegistries.ITEMS.getValue(key);
        helper.assertTrue(registered != null, "Missing registered item " + key);
        return registered;
    }

    // ---------------------------------------------------------------------------------------------
    // Fixture and recipe helpers
    // ---------------------------------------------------------------------------------------------

    /** Tops up the bank without changing the requested temperature (the rig helper pins 673 K). */
    private static void topUpAt(HeatTestRig.FurnaceRig rig, int kelvin) {
        if (rig.bank().getHeatStored() < HeatTestRig.LV_HEAT_CAPACITY / 2) {
            rig.setFixtureHeat(HeatTestRig.LV_HEAT_CAPACITY, kelvin);
        }
    }

    /**
     * Diagnostics for the preheat phase. It deliberately never reads the cached heat hatch: during
     * the survival sequence that hatch has been removed, so only the source, the controller state,
     * the detached bank and the item buses are reported.
     */
    private static String preheatState(HeatTestRig.FurnaceRig rig) {
        return "formed=" + rig.machine().isFormed() +
                " bankHU=" + rig.bank().getHeatStored() +
                " bankT=" + rig.bank().getTemperature() + "K" +
                " working=" + rig.logic().isWorking() +
                " " + HeatTestRig.describe(rig.combustor()) +
                " input=" + HeatTestRig.summary(rig.input()) +
                " output=" + HeatTestRig.summary(rig.output());
    }

    /** True while the heat input position of the template holds no block at all. */
    private static boolean heatInputAbsent(GameTestHelper helper) {
        return helper.getLevel().getBlockState(helper.absolutePos(HeatTestRig.HEAT_INPUT)).isAir();
    }

    private static void clearItems(IItemHandlerModifiable inventory) {
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            inventory.setStackInSlot(slot, ItemStack.EMPTY);
        }
    }

    /**
     * The thermal modifier may only parallel-scale the native outputs; the item itself must stay
     * the stock furnace product. This also proves the applied batch really produces its full
     * deterministic product set.
     */
    private static void assertStoneOutput(GameTestHelper helper, HeatTestRig.FurnaceRig rig, GTRecipe recipe,
            int expectedCount, String label) {
        long amount = itemOutputCount(recipe, Items.STONE);
        helper.assertTrue(amount == expectedCount,
                "The applied " + label + " must keep the native stone output at " + expectedCount +
                        " item(s) for " + expectedCount + " actual parallel(s), found " + amount + "; " +
                        rig.describe(helper));
    }

    private static long itemOutputCount(GTRecipe recipe, Item item) {
        long total = 0L;
        for (Content content : recipe.getOutputContents(ItemRecipeCapability.CAP)) {
            var ingredient = ItemRecipeCapability.CAP.of(content.content);
            ItemStack[] stacks = ingredient.getItems();
            if (stacks.length != 1 || !stacks[0].is(item)) continue;
            int amount = ingredient instanceof SizedIngredient sized ? sized.getAmount()
                    : stacks[0].getCount();
            total += amount;
        }
        return total;
    }
}
