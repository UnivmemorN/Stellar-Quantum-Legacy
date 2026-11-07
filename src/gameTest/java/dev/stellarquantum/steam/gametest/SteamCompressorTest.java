package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamCompressorTest {
    private static final BlockPos CONTROLLER = new BlockPos(1, 2, 0);
    private static final BlockPos INPUT = new BlockPos(0, 2, 1);
    private static final BlockPos OUTPUT = new BlockPos(2, 2, 1);
    private static final BlockPos STEAM = new BlockPos(1, 3, 1);
    private static final int WORK_TICKS = 55;

    @GameTest(template = "steam_compressor", timeoutTicks = 600)
    public static void compressesEightPotatoPortionsThenOneAtEqualDuration(GameTestHelper helper) {
        var machine = (SteamParallelMultiblockMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(CONTROLLER));
        var steam = ((FluidHatchPartMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(STEAM))).tank;
        var input = ((ItemBusPartMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(INPUT))).getInventory();
        var output = ((ItemBusPartMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(OUTPUT))).getInventory();
        var logic = machine.getRecipeLogic();
        var starts = new BatchStarts();
        var product = GTItems.PLANT_BALL.get();

        // Stock recipe: 8 potatoes -> 1 plant ball, 300 ticks at 2 EU/t.
        // The full and tail batches respectively cost 22 and 3 EU/t, or twice that in mB/t.
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for compressor formation"))
                .thenExecute(() -> {
                    helper.assertTrue(steam.fill(GTMaterials.Steam.getFluid(16000), FluidAction.EXECUTE) == 16000,
                            "Steam tank must supply both batches");
                    helper.assertTrue(input.insertItem(0, new ItemStack(Items.POTATO, 64), false).isEmpty() &&
                            input.insertItem(1, new ItemStack(Items.POTATO, 8), false).isEmpty(), "Must load 72 potatoes");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the full batch"))
                .thenExecute(() -> {
                    starts.full = assertBatchStart(helper, logic, 8);
                    helper.assertTrue(count(input, Items.POTATO) == 8 && count(output, product) == 0,
                            "First batch must consume exactly 64 potatoes before producing output");
                })
                .thenWaitUntil(() -> helper.assertTrue(count(output, product) >= 8, "Waiting for eight plant balls"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - starts.full == WORK_TICKS,
                            "Eight parallels must take 55 actual server ticks");
                    helper.assertTrue(count(output, product) == 8, "Only the first batch should be in output");
                    helper.assertTrue(steam.getFluidInTank(0).getAmount() == 16000 - 2420,
                            "First batch must use 2420 mB steam");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the tail batch"))
                .thenExecute(() -> {
                    starts.tail = assertBatchStart(helper, logic, 1);
                    helper.assertTrue(count(input, Items.POTATO) == 0, "Tail batch must consume the remaining eight potatoes");
                })
                .thenWaitUntil(() -> helper.assertTrue(count(output, product) >= 9, "Waiting for the ninth plant ball"))
                .thenExecute(() -> helper.assertTrue(helper.getLevel().getGameTime() - starts.tail == WORK_TICKS,
                        "One parallel must take the same 55 actual server ticks as eight parallels"))
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(count(output, product) == 9 && count(input, Items.POTATO) == 0,
                            "Two batches must produce nine plant balls from 72 potatoes");
                    helper.assertTrue(steam.getFluidInTank(0).getAmount() == 16000 - 2420 - 330,
                            "Tail batch must use 330 mB steam and idle work must consume nothing");
                    helper.assertFalse(logic.isWorking(), "Compressor must stop once input is exhausted");
                }).thenSucceed();
    }

    @GameTest(template = "steam_compressor")
    public static void enforcesSteamCompressorBusCounts(GameTestHelper helper) {
        var machine = (SteamParallelMultiblockMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(CONTROLLER));
        var casing = GTBlocks.CASING_BRONZE_BRICKS.get();
        var second = new BlockPos(0, 1, 1);
        var third = new BlockPos(2, 1, 1);
        helper.assertTrue(machine.checkPatternWithLock(), "Production blueprint must match");
        for (var bus : new BlockPos[]{INPUT, OUTPUT}) {
            var block = bus.equals(INPUT) ? GTMachines.STEAM_IMPORT_BUS.getBlock() : GTMachines.STEAM_EXPORT_BUS.getBlock();
            helper.setBlock(bus, casing);
            helper.assertFalse(machine.checkPatternWithLock(), "An input and an output bus are both required");
            helper.setBlock(bus, block);
            helper.setBlock(second, block);
            helper.assertTrue(machine.checkPatternWithLock(), "Two busses of either kind must fit");
            helper.setBlock(third, block);
            helper.assertFalse(machine.checkPatternWithLock(), "Three busses of a kind must fail");
            helper.setBlock(second, casing);
            helper.setBlock(third, casing);
        }
        helper.succeed();
    }

    private static long assertBatchStart(GameTestHelper helper, RecipeLogic logic, int parallels) {
        var recipe = logic.getLastRecipe();
        helper.assertTrue(recipe.id.equals(GTCEu.id("compressor/plant_ball_from_potato")),
                "Must run GTM's potato compressor recipe");
        helper.assertTrue(recipe.parallels == parallels && logic.getProgress() == 0 && logic.getDuration() == WORK_TICKS,
                "Expected a fresh " + parallels + "-parallel batch with a 55-tick duration");
        return helper.getLevel().getGameTime();
    }

    private static int count(IItemHandler inventory, Item item) {
        int total = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            var stack = inventory.getStackInSlot(slot);
            if (stack.is(item)) total += stack.getCount();
        }
        return total;
    }

    private static final class BatchStarts {
        long full;
        long tail;
    }
}
