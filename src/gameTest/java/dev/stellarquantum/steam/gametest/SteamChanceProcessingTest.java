package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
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
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamChanceProcessingTest {
    private static final BlockPos CONTROLLER = new BlockPos(7, 2, 1);
    private static final BlockPos INPUT = new BlockPos(8, 2, 1);
    private static final BlockPos OUTPUT = new BlockPos(6, 2, 1);
    private static final BlockPos EXTRA_OUTPUT = new BlockPos(6, 2, 2);
    private static final BlockPos STEAM = new BlockPos(7, 1, 1);
    private static final ResourceLocation RECIPE = ResourceLocation.fromNamespaceAndPath(
            GTSteamModern.MOD_ID, "ore_washer/chance_parallel_probe");
    private static final Item[] FIXED_OUTPUTS = {Items.STONE, Items.DIRT, Items.GRAVEL, Items.SAND};
    private static final Item BYPRODUCT = Items.FLINT;
    private static final int WORK_TICKS = 15;

    @GameTest(template = "steam_ore_washer", timeoutTicks = 600)
    public static void fourPortionsUseFourParallelsAndOneByproduct(GameTestHelper helper) {
        // 4 * 4 EU/t * 1.33 = 21.28 -> 22 EU/t, so 22 * 15 ticks * 2 = 660 mB.
        verifyBatch(helper, 4, 4000, 660);
    }

    @GameTest(template = "steam_ore_washer", timeoutTicks = 600)
    public static void eightPortionsUseEightParallelsAndTwoByproducts(GameTestHelper helper) {
        // 8 * 4 EU/t * 1.33 = 42.56, capped at the 32 EU/t steam rating: 32 * 15 ticks * 2 = 960 mB.
        verifyBatch(helper, 8, 8000, 960);
    }

    private static void verifyBatch(GameTestHelper helper, int portions, int steamFill, int steamUsed) {
        var level = helper.getLevel();
        // The stock export bus has only four slots, but this probe has five output types.
        // Copy its real block state onto an adjacent casing position so the parts match.
        helper.setBlock(EXTRA_OUTPUT, helper.getBlockState(OUTPUT));
        var machine = (SteamParallelMultiblockMachine) MetaMachine.getMachine(level, helper.absolutePos(CONTROLLER));
        helper.assertTrue(machine.checkPatternWithLock(),
                "The copied steam export bus must fit the adjacent bronze brick casing");
        var logic = machine.getRecipeLogic();
        var steam = ((FluidHatchPartMachine) MetaMachine.getMachine(level, helper.absolutePos(STEAM))).tank;
        var input = ((ItemBusPartMachine) MetaMachine.getMachine(level, helper.absolutePos(INPUT))).getInventory();
        var output = ((ItemBusPartMachine) MetaMachine.getMachine(level, helper.absolutePos(OUTPUT))).getInventory();
        var extraOutput = ((ItemBusPartMachine) MetaMachine.getMachine(level, helper.absolutePos(EXTRA_OUTPUT)))
                .getInventory();
        var circuit = IntCircuitBehaviour.stack(29);

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for the steam ore washer"))
                .thenExecute(() -> {
                    helper.assertTrue(steam.fill(GTMaterials.Steam.getFluid(steamFill), FluidAction.EXECUTE)
                                    == steamFill,
                            "Steam hatch must accept " + steamFill + " mB");
                    helper.assertTrue(input.insertItem(0, new ItemStack(Items.COBBLESTONE, portions), false).isEmpty(),
                            "Input bus must accept " + portions + " cobblestone");
                    helper.assertTrue(input.insertItem(1, circuit.copy(), false).isEmpty(),
                            "Input bus must accept circuit 29");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the controlled wash"))
                .thenExecute(() -> {
                    var recipe = logic.getLastRecipe();
                    helper.assertTrue(recipe != null && recipe.id.equals(RECIPE),
                            "Must run the test-only ore washer recipe, got "
                                    + (recipe == null ? "null" : recipe.id));
                    helper.assertTrue(recipe.parallels == portions,
                            "Actual parallels must equal the supplied portions: " + portions);
                    helper.assertTrue(recipe.ocLevel == 0,
                            "The steam machine must not overclock the controlled 4 EU/t recipe");
                    var contents = recipe.getOutputContents(ItemRecipeCapability.CAP);
                    helper.assertTrue(contents.size() == 5,
                            "The probe recipe must expose four guaranteed outputs and one byproduct, got "
                                    + contents.size());
                    for (int i = 0; i < 4; i++) {
                        helper.assertFalse(contents.get(i).isChanced(),
                                "Fixed output " + i + " must be guaranteed");
                    }
                    Content flintRoll = contents.get(4);
                    helper.assertTrue(ItemRecipeCapability.CAP.of(flintRoll.content)
                                    .test(new ItemStack(Items.FLINT)),
                            "The fifth output must be flint, got " + flintRoll.content);
                    helper.assertTrue(flintRoll.chance == 2500 && flintRoll.maxChance == 10000
                                    && flintRoll.tierChanceBoost == 5000,
                            "Flint must roll at 2500/10000 with a 5000 tier boost, got " + flintRoll.chance + "/"
                                    + flintRoll.maxChance + " with boost " + flintRoll.tierChanceBoost);
                    helper.assertTrue(logic.getProgress() == 0 && logic.getDuration() == WORK_TICKS,
                            "The batch must start fresh with a " + WORK_TICKS + "-tick duration");
                    helper.assertTrue(count(input, Items.COBBLESTONE) == 0,
                            "The batch must consume all cobblestone up front");
                })
                .thenWaitUntil(() -> helper.assertTrue(!logic.isWorking() && logic.getProgress() == 0,
                        "Waiting for the controlled batch to finish"))
                .thenIdle(10)
                .thenExecute(() -> {
                    for (Item item : FIXED_OUTPUTS) {
                        helper.assertTrue(total(output, extraOutput, item) == portions,
                                "Each fixed output must be produced exactly once per portion: " + item);
                    }
                    helper.assertTrue(total(output, extraOutput, BYPRODUCT) == portions / 4,
                            "The 25% byproduct must resolve to exactly " + (portions / 4) + " items");
                    helper.assertTrue(count(input, Items.COBBLESTONE) == 0,
                            "All cobblestone must be consumed exactly once");
                    helper.assertTrue(ItemStack.matches(input.getStackInSlot(1), circuit),
                            "Circuit 29 must be retained");
                    helper.assertTrue(steam.getFluidInTank(0).getAmount() == steamFill - steamUsed,
                            "The batch must consume exactly " + steamUsed + " mB steam");
                    helper.assertFalse(logic.isWorking(), "No extra run after the controlled batch");
                })
                .thenSucceed();
    }

    private static int total(IItemHandler first, IItemHandler second, Item item) {
        return count(first, item) + count(second, item);
    }

    private static int count(IItemHandler inventory, Item item) {
        int total = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            var stack = inventory.getStackInSlot(slot);
            if (stack.is(item)) total += stack.getCount();
        }
        return total;
    }
}
