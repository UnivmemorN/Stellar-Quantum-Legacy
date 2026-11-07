package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;
import net.minecraftforge.items.wrapper.CombinedInvWrapper;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamSifterTest {
    private static final String TEMPLATE = "steam_sifter";
    // GameTest positions are relative to the structure block, one block below the blueprint.
    private static final BlockPos CONTROLLER = new BlockPos(2, 2, 0);
    private static final BlockPos STEAM = new BlockPos(2, 1, 0);
    private static final BlockPos INPUT = new BlockPos(1, 1, 0);
    // The blueprint holds two output buses, and GTM may route any product to either one.
    private static final BlockPos OUTPUT = new BlockPos(3, 1, 0);
    private static final BlockPos SECOND_OUTPUT = new BlockPos(4, 1, 0);
    private static final int OUTPUT_BUS_SLOTS = 4;
    // A bronze frame the steam_sifter.nbt blueprint places on the front wall (blueprint x=4, y=1, z=0).
    private static final BlockPos FRONT_FRAME = new BlockPos(4, 2, 0);

    private static final int MAX_PARALLELS = 8;
    private static final int STEAM_FIXTURE = 16000;

    // The datapack fixture test_deterministic.json: one glowstone dust -> two redstone, 4 EU/t,
    // 160 base ticks. A dedicated recipe keeps the whole batch guaranteed instead of relying on
    // GTM's byproducts, and 4 EU/t keeps eight parallels inside the rated 32 EU/t.
    private static final ResourceLocation TEST_RECIPE =
            ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "sifter/test_deterministic");
    private static final int TEST_FEED = 9;
    private static final int TEST_OUTPUT_PER_PORTION = 2;
    private static final int BATCH_TICKS = 160 / MAX_PARALLELS * 3 / 2;
    private static final int FULL_BATCH_STEAM = 32 * 2 * BATCH_TICKS;
    private static final int TAIL_BATCH_STEAM = 6 * 2 * BATCH_TICKS;

    // GTM's own sifter recipes run at 16 EU/t, so the 32 EU/t rated budget allows two parallels.
    private static final ResourceLocation NATIVE_RECIPE = GTCEu.id("sifter/gravel_sifting");
    private static final int NATIVE_PARALLELS = 2;
    private static final int NATIVE_BASE_DURATION = 100;
    private static final int NATIVE_BASE_EUT = 16;
    private static final int NATIVE_BATCH_TICKS = NATIVE_BASE_DURATION / MAX_PARALLELS * 3 / 2;
    private static final int NATIVE_BATCH_STEAM = 32 * 2 * NATIVE_BATCH_TICKS;
    // Two portions roll the base flint plus five chanced flint (90%, 80%, 60%, 1/3, 25%).
    // Over two portions the OR pair expects 1.8, 1.6, 1.2, 2/3 and 0.5 flint: the first three chances
    // each guarantee one and can add one more, the last two at most one each: five remainders, five to ten flint total.
    private static final int NATIVE_MIN_FLINT = NATIVE_PARALLELS + 3;
    private static final int NATIVE_MAX_FLINT = NATIVE_MIN_FLINT + 5;

    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void formsFromBlueprintAndFailsWhenRequiredPartsBreak(GameTestHelper helper) {
        var machine = controller(helper);
        helper.assertTrue(machine.getDefinition().getId().equals(
                ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "steam_sifter")),
                "Blueprint controller must be the steam_sifter machine, found " + machine.getDefinition().getId());
        helper.assertTrue(machine.checkPatternWithLock(), "The north-facing steam_sifter blueprint must match");
        var frame = helper.getBlockState(FRONT_FRAME).getBlock();

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for steam sifter formation"))
                .thenExecute(() -> helper.setBlock(FRONT_FRAME, Blocks.AIR))
                .thenWaitUntil(() -> helper.assertFalse(machine.isFormed(), "A missing front frame must invalidate the sifter"))
                .thenExecute(() -> helper.setBlock(FRONT_FRAME, frame))
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for reformation after the frame returns"))
                .thenExecute(() -> helper.setBlock(STEAM, GTBlocks.CASING_BRONZE_BRICKS.get()))
                .thenWaitUntil(() -> helper.assertFalse(machine.isFormed(), "The sifter requires exactly one steam hatch"))
                .thenExecute(() -> helper.setBlock(STEAM, GTMachines.STEAM_HATCH.getBlock()))
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for reformation after the steam hatch returns"))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void siftsNineControlledPortionsAsEightThenOne(GameTestHelper helper) {
        requireSifterRecipe(helper, TEST_RECIPE, 160, 4);
        var machine = controller(helper);
        var logic = machine.getRecipeLogic();
        var steam = steamTank(helper);
        var input = inputInventory(helper);
        var output = outputInventory(helper);
        var starts = new BatchStarts();

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for steam sifter formation"))
                .thenExecute(() -> helper.assertTrue(
                        steam.fill(GTMaterials.Steam.getFluid(STEAM_FIXTURE), FluidAction.EXECUTE) == STEAM_FIXTURE,
                        "The steam hatch must accept the fixture"))
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(!logic.isWorking() && steam.getFluidInTank(0).getAmount() == STEAM_FIXTURE,
                            "An empty input bus must leave the sifter idle without consuming steam");
                    helper.assertTrue(input.insertItem(0, new ItemStack(Items.GLOWSTONE_DUST, TEST_FEED), false).isEmpty(),
                            "The steam input bus must accept nine portions");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the eight-way sifter batch"))
                .thenExecute(() -> {
                    starts.full = assertBatchStart(helper, logic, TEST_RECIPE, MAX_PARALLELS, BATCH_TICKS, 32);
                    helper.assertTrue(count(input, Items.GLOWSTONE_DUST) == TEST_FEED - MAX_PARALLELS,
                            "The full batch must consume eight of the nine portions");
                    helper.assertTrue(count(output, Items.REDSTONE) == 0,
                            "The full batch must not output before it finishes");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        count(output, Items.REDSTONE) >= MAX_PARALLELS * TEST_OUTPUT_PER_PORTION,
                        "Waiting for the eight-way products"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - starts.full == BATCH_TICKS,
                            "Eight parallels must take " + BATCH_TICKS + " actual server ticks");
                    helper.assertTrue(count(output, Items.REDSTONE) == MAX_PARALLELS * TEST_OUTPUT_PER_PORTION,
                            "Eight portions must yield exactly " + MAX_PARALLELS * TEST_OUTPUT_PER_PORTION + " redstone");
                    helper.assertTrue(steam.getFluidInTank(0).getAmount() == STEAM_FIXTURE - FULL_BATCH_STEAM,
                            "The eight-way batch must meter exactly " + FULL_BATCH_STEAM + " mB of steam");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the one-way tail batch"))
                .thenExecute(() -> {
                    starts.tail = assertBatchStart(helper, logic, TEST_RECIPE, 1, BATCH_TICKS, 6);
                    helper.assertTrue(count(input, Items.GLOWSTONE_DUST) == 0,
                            "The tail batch must consume the last portion");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        count(output, Items.REDSTONE) >= TEST_FEED * TEST_OUTPUT_PER_PORTION,
                        "Waiting for the tail product"))
                .thenExecute(() -> helper.assertTrue(helper.getLevel().getGameTime() - starts.tail == BATCH_TICKS,
                        "One parallel must take the same " + BATCH_TICKS + " actual server ticks as eight parallels"))
                .thenIdle(40)
                .thenExecute(() -> {
                    assertOnlyItem(helper, output, Items.REDSTONE);
                    helper.assertTrue(count(output, Items.REDSTONE) == TEST_FEED * TEST_OUTPUT_PER_PORTION,
                            "Nine portions must convert into exactly " + TEST_FEED * TEST_OUTPUT_PER_PORTION + " redstone");
                    helper.assertTrue(steam.getFluidInTank(0).getAmount() ==
                                    STEAM_FIXTURE - FULL_BATCH_STEAM - TAIL_BATCH_STEAM,
                            "Both batches must meter exactly " + (FULL_BATCH_STEAM + TAIL_BATCH_STEAM) + " mB of steam");
                    helper.assertFalse(logic.isWorking(), "The sifter must stop once its input is exhausted");
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void siftsGtmsOwnGravelRecipe(GameTestHelper helper) {
        requireSifterRecipe(helper, NATIVE_RECIPE, NATIVE_BASE_DURATION, NATIVE_BASE_EUT);
        var machine = controller(helper);
        var logic = machine.getRecipeLogic();
        var steam = steamTank(helper);
        var input = inputInventory(helper);
        var output = outputInventory(helper);
        var gravel = Blocks.GRAVEL.asItem();
        var flint = ChemicalHelper.get(TagPrefix.gem, GTMaterials.Flint).getItem();
        var starts = new BatchStarts();

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for steam sifter formation"))
                .thenExecute(() -> {
                    helper.assertTrue(steam.fill(GTMaterials.Steam.getFluid(STEAM_FIXTURE), FluidAction.EXECUTE) == STEAM_FIXTURE,
                            "The steam hatch must accept the fixture");
                    helper.assertTrue(input.insertItem(0, new ItemStack(gravel, NATIVE_PARALLELS), false).isEmpty(),
                            "The steam input bus must accept two gravel");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for GTM's gravel sifting recipe"))
                .thenExecute(() -> {
                    starts.full = assertBatchStart(helper, logic, NATIVE_RECIPE, NATIVE_PARALLELS,
                            NATIVE_BATCH_TICKS, 32);
                    helper.assertTrue(count(input, gravel) == 0,
                            "Both gravel blocks must be consumed by the native recipe");
                })
                .thenWaitUntil(() -> helper.assertTrue(count(output, flint) >= NATIVE_MIN_FLINT,
                        "Waiting for the guaranteed native flint"))
                .thenExecute(() -> helper.assertTrue(
                        helper.getLevel().getGameTime() - starts.full == NATIVE_BATCH_TICKS,
                        "GTM's native batch must take " + NATIVE_BATCH_TICKS + " actual server ticks"))
                .thenIdle(40)
                .thenExecute(() -> {
                    assertOnlyItem(helper, output, flint);
                    int flintCount = count(output, flint);
                    helper.assertTrue(flintCount >= NATIVE_MIN_FLINT && flintCount <= NATIVE_MAX_FLINT,
                            "Two native portions must yield " + NATIVE_MIN_FLINT + " to " + NATIVE_MAX_FLINT +
                                    " flint, observed " + flintCount);
                    helper.assertTrue(steam.getFluidInTank(0).getAmount() == STEAM_FIXTURE - NATIVE_BATCH_STEAM,
                            "The native batch must meter exactly " + NATIVE_BATCH_STEAM + " mB of steam");
                    helper.assertFalse(logic.isWorking(), "The native recipe must complete and leave the sifter idle");
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void siftsMixedGravelAndGlowstoneAsTwoBatches(GameTestHelper helper) {
        var machine = controller(helper);
        var logic = machine.getRecipeLogic();
        var steam = steamTank(helper);
        var input = inputInventory(helper);
        var output = outputInventory(helper);
        var gravel = Blocks.GRAVEL.asItem();
        var flint = ChemicalHelper.get(TagPrefix.gem, GTMaterials.Flint).getItem();
        ResourceLocation[] expectedSecond = new ResourceLocation[1];

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for steam sifter formation"))
                .thenExecute(() -> {
                    helper.assertTrue(steam.fill(GTMaterials.Steam.getFluid(STEAM_FIXTURE), FluidAction.EXECUTE) ==
                            STEAM_FIXTURE, "The steam hatch must accept the fixture");
                    helper.assertTrue(input.insertItem(0, new ItemStack(gravel, 1), false).isEmpty(),
                            "The steam input bus must accept one gravel");
                    helper.assertTrue(input.insertItem(1, new ItemStack(Items.GLOWSTONE_DUST, 1), false).isEmpty(),
                            "The steam input bus must accept one glowstone in a second slot");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the mixed bus to start a recipe"))
                .thenExecute(() -> {
                    var recipe = logic.getLastRecipe();
                    helper.assertTrue(recipe != null &&
                                    (recipe.id.equals(TEST_RECIPE) || recipe.id.equals(NATIVE_RECIPE)),
                            "The mixed bus must start one of the two requested recipes, observed " +
                                    (recipe == null ? "no recipe" : recipe.id));
                    boolean glowstoneFirst = recipe.id.equals(TEST_RECIPE);
                    helper.assertTrue(recipe.parallels == 1,
                            "One portion must run as one parallel, observed " + recipe.parallels);
                    expectedSecond[0] = glowstoneFirst ? NATIVE_RECIPE : TEST_RECIPE;
                    helper.assertTrue(count(input, glowstoneFirst ? Items.GLOWSTONE_DUST : gravel) == 0 &&
                                    count(input, glowstoneFirst ? gravel : Items.GLOWSTONE_DUST) == 1,
                            "The first batch must consume only its own input and leave the other portion");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking() && logic.getLastRecipe() != null &&
                                logic.getLastRecipe().id.equals(expectedSecond[0]),
                        "Waiting for the other mixed recipe to start a separate batch"))
                .thenExecute(() -> {
                    helper.assertTrue(logic.getLastRecipe().parallels == 1,
                            "The other portion must also run as one parallel, observed " +
                                    logic.getLastRecipe().parallels);
                    helper.assertTrue(count(input, gravel) == 0 && count(input, Items.GLOWSTONE_DUST) == 0,
                            "The second batch must consume the input the first batch left behind");
                })
                .thenWaitUntil(() -> helper.assertTrue(!logic.isWorking(), "Waiting for both mixed batches to finish"))
                .thenExecute(() -> {
                    helper.assertTrue(count(output, Items.REDSTONE) == TEST_OUTPUT_PER_PORTION,
                            "One glowstone portion must yield exactly " + TEST_OUTPUT_PER_PORTION + " redstone");
                    int flintCount = count(output, flint);
                    helper.assertTrue(flintCount >= 1 && flintCount <= 6,
                            "One gravel portion must yield 1 to 6 flint, observed " + flintCount);
                    for (int slot = 0; slot < output.getSlots(); slot++) {
                        var stack = output.getStackInSlot(slot);
                        helper.assertTrue(stack.isEmpty() || stack.is(Items.REDSTONE) || stack.is(flint),
                                "Unexpected sifter output " + stack + " in combined output slot " + slot);
                    }
                })
                .thenSucceed();
    }

    private static GTRecipe requireSifterRecipe(GameTestHelper helper, ResourceLocation id, int duration, long eut) {
        var recipe = helper.getLevel().getRecipeManager().byKey(id).orElse(null);
        helper.assertTrue(recipe instanceof GTRecipe && ((GTRecipe) recipe).getType() == GTRecipeTypes.SIFTER_RECIPES,
                "Expected a loaded GT sifter recipe " + id + ", found " + recipe);
        var sifterRecipe = (GTRecipe) recipe;
        helper.assertTrue(sifterRecipe.duration == duration && sifterRecipe.getInputEUt().getTotalEU() == eut,
                "Expected " + id + " to declare " + duration + " ticks at " + eut + " EU/t, found " +
                        sifterRecipe.duration + " ticks at " + sifterRecipe.getInputEUt().getTotalEU() + " EU/t");
        return sifterRecipe;
    }

    private static long assertBatchStart(GameTestHelper helper, RecipeLogic logic, ResourceLocation recipeId,
                                         int parallels, int duration, long eut) {
        var recipe = logic.getLastRecipe();
        helper.assertTrue(recipe != null && recipe.id.equals(recipeId),
                "Expected " + recipeId + ", observed " + (recipe == null ? "no recipe" : recipe.id));
        helper.assertTrue(recipe.parallels == parallels && logic.getProgress() == 0 && logic.getDuration() == duration,
                "Expected a fresh " + parallels + "-parallel batch over " + duration + " ticks, observed " +
                        recipe.parallels + " parallels at " + logic.getProgress() + "/" + logic.getDuration());
        helper.assertTrue(recipe.getInputEUt().getTotalEU() == eut,
                "Expected the " + parallels + "-parallel batch to draw " + eut + " EU/t, observed " +
                        recipe.getInputEUt().getTotalEU());
        return helper.getLevel().getGameTime();
    }

    static SteamParallelMultiblockMachine controller(GameTestHelper helper) {
        return (SteamParallelMultiblockMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(CONTROLLER));
    }

    static NotifiableFluidTank steamTank(GameTestHelper helper) {
        return ((FluidHatchPartMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(STEAM))).tank;
    }

    private static IItemHandlerModifiable itemInventory(GameTestHelper helper, BlockPos pos) {
        return ((ItemBusPartMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos))).getInventory();
    }

    static IItemHandlerModifiable inputInventory(GameTestHelper helper) {
        return itemInventory(helper, INPUT);
    }

    static CombinedInvWrapper outputInventory(GameTestHelper helper) {
        var first = itemInventory(helper, OUTPUT);
        var second = itemInventory(helper, SECOND_OUTPUT);
        helper.assertTrue(first.getSlots() == OUTPUT_BUS_SLOTS && second.getSlots() == OUTPUT_BUS_SLOTS,
                "The sifter blueprint must expose two " + OUTPUT_BUS_SLOTS + "-slot output buses");
        return new CombinedInvWrapper(first, second);
    }

    private static int count(IItemHandler inventory, Item item) {
        int total = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            var stack = inventory.getStackInSlot(slot);
            if (stack.is(item)) total += stack.getCount();
        }
        return total;
    }

    private static void assertOnlyItem(GameTestHelper helper, IItemHandler inventory, Item item) {
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            var stack = inventory.getStackInSlot(slot);
            helper.assertTrue(stack.isEmpty() || stack.is(item),
                    "Unexpected sifter output " + stack + " in combined output slot " + slot);
        }
    }

    private static final class BatchStarts {
        long full;
        long tail;
    }
}
