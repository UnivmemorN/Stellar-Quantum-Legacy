package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.IndustrialPrimitiveMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class IndustrialBlastFurnaceCapTest {

    private static final String TEMPLATE = "industrial_primitive_blast_furnace";
    private static final BlockPos CONTROLLER = new BlockPos(6, 2, 1);
    private static final BlockPos LEFT_PIPE = new BlockPos(3, 2, 3);
    private static final BlockPos RIGHT_PIPE = new BlockPos(9, 2, 3);
    private static final BlockPos INPUT_BUS = new BlockPos(5, 2, 1);
    private static final BlockPos OUTPUT_BUS = new BlockPos(7, 2, 1);

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void bareFurnaceHeatsTo700(GameTestHelper helper) {
        verifyWorkingCap(helper, 0, 700);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void oneWingHeatsTo1100(GameTestHelper helper) {
        verifyWorkingCap(helper, 1, 1100);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void twoWingsHeatTo1500(GameTestHelper helper) {
        verifyWorkingCap(helper, 2, 1500);
    }

    private static void verifyWorkingCap(GameTestHelper helper, int wings, int cap) {
        var oven = furnace(helper);
        if (wings < 2) helper.setBlock(RIGHT_PIPE, Blocks.AIR);
        if (wings < 1) helper.setBlock(LEFT_PIPE, Blocks.AIR);
        var seq = helper.startSequence();
        seq.thenWaitUntil(() -> helper.assertTrue(oven.isFormed() && oven.getAuxiliaryCount() == wings,
                        "Waiting for the furnace and its " + wings + " wings"))
                .thenExecute(() -> startOneCharge(helper))
                .thenWaitUntil(() -> helper.assertTrue(oven.getRecipeLogic().isWorking(), "Waiting for cold steel charge"))
                .thenExecute(() -> preheat(helper, oven, cap - 1))
                .thenIdle(20).thenExecute(() -> assertTemperature(helper, oven, cap));
        holdWhileWorking(helper, seq, oven, cap, 45);
        seq.thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1700)
    public static void losingAndRegainingWingsDuringOneSteelCharge(GameTestHelper helper) {
        var oven = furnace(helper);
        var logic = oven.getRecipeLogic();
        BlockState rightPipe = helper.getBlockState(RIGHT_PIPE);
        long[] startedAt = { 0 };
        var seq = helper.startSequence();
        seq.thenWaitUntil(() -> helper.assertTrue(oven.isFormed() && oven.getAuxiliaryCount() == 2,
                        "Waiting for both template wings"))
                .thenExecute(() -> startOneCharge(helper))
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking() && logic.getProgress() == 0,
                        "Waiting for the cold steel charge to start"))
                .thenExecute(() -> {
                    helper.assertTrue(logic.getDuration() == 800, "A cold charge takes 800 ticks");
                    startedAt[0] = helper.getLevel().getGameTime();
                    preheat(helper, oven, 1499);
                })
                .thenIdle(20).thenExecute(() -> {
                    assertTemperature(helper, oven, 1500);
                    helper.setBlock(RIGHT_PIPE, Blocks.AIR);
                })
                .thenWaitUntil(() -> helper.assertTrue(oven.getAuxiliaryCount() == 1, "Waiting for one wing"))
                .thenExecute(() -> assertTemperature(helper, oven, 1494));

        // Each following server tick must cool, including a tick that normally adds heat.
        coolingSteps(helper, seq, oven, 1494, 6, 65); // 1104 K, still above the one-wing limit
        seq.thenIdle(1).thenExecute(() -> assertTemperature(helper, oven, 1100));
        holdWhileWorking(helper, seq, oven, 1100, 25);
        seq.thenExecute(() -> helper.setBlock(LEFT_PIPE, Blocks.AIR))
                .thenWaitUntil(() -> helper.assertTrue(oven.getAuxiliaryCount() == 0, "Waiting for bare furnace"))
                .thenExecute(() -> assertTemperature(helper, oven, 1094));
        coolingSteps(helper, seq, oven, 1094, 6, 32); // 902 K
        coolingSteps(helper, seq, oven, 902, 3, 67);  // 701 K
        seq.thenIdle(1).thenExecute(() -> assertTemperature(helper, oven, 700));
        holdWhileWorking(helper, seq, oven, 700, 25);
        seq.thenExecute(() -> helper.setBlock(RIGHT_PIPE, rightPipe))
                .thenWaitUntil(() -> helper.assertTrue(oven.getAuxiliaryCount() == 1, "Waiting for restored wing"))
                .thenExecute(() -> assertTemperature(helper, oven, 702))
                .thenIdle(20).thenExecute(() -> assertTemperature(helper, oven, 704));

        var output = busInventory(helper, OUTPUT_BUS);
        var steel = ChemicalHelper.get(TagPrefix.ingot, GTMaterials.Steel);
        var ash = ChemicalHelper.get(TagPrefix.dustTiny, GTMaterials.DarkAsh);
        seq.thenWaitUntil(() -> helper.assertTrue(count(output, steel) > 0, "Waiting for first steel ingot"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - startedAt[0] == 800,
                            "Reconfiguring wings must preserve the cold batch duration");
                    helper.assertTrue(count(output, steel) == 1 && count(output, ash) == 2,
                            "One charge must produce one steel and two tiny dark ash");
                    var input = busInventory(helper, INPUT_BUS);
                    helper.assertTrue(input.getStackInSlot(0).isEmpty() && input.getStackInSlot(1).isEmpty(),
                            "One wrought iron ingot and two coal must be consumed");
                    helper.assertFalse(logic.isWorking(), "Furnace should now be idle");
                })
                .thenWaitUntil(() -> helper.assertTrue(oven.getTemperature() == 300, "Waiting for idle cooling to ambient"))
                .thenIdle(25).thenExecute(() -> assertTemperature(helper, oven, 300))
                .thenSucceed();
    }

    private static void coolingSteps(GameTestHelper helper, GameTestSequence sequence, IndustrialPrimitiveMachine oven,
                                     int initial, int decrement, int ticks) {
        for (int i = 1; i <= ticks; i++) {
            int expected = initial - i * decrement;
            sequence.thenIdle(1).thenExecute(() -> assertTemperature(helper, oven, expected));
        }
    }

    private static void holdWhileWorking(GameTestHelper helper, GameTestSequence sequence, IndustrialPrimitiveMachine oven,
                                         int cap, int ticks) {
        for (int i = 0; i < ticks; i++) {
            sequence.thenIdle(1).thenExecute(() -> {
                helper.assertTrue(oven.getRecipeLogic().isWorking(), "Charge must still be running");
                assertTemperature(helper, oven, cap);
            });
        }
    }

    private static void assertTemperature(GameTestHelper helper, IndustrialPrimitiveMachine oven, int expected) {
        helper.assertTrue(oven.getTemperature() == expected,
                "Expected " + expected + " K with " + oven.getAuxiliaryCount() + " wings, got " + oven.getTemperature());
    }

    // Seed the field once using the block entity's real persisted NBT. Every subsequent change is a server tick.
    private static void preheat(GameTestHelper helper, IndustrialPrimitiveMachine oven, int kelvin) {
        var entity = helper.getLevel().getBlockEntity(helper.absolutePos(CONTROLLER));
        var saved = entity.saveWithFullMetadata();
        helper.assertTrue(saved.contains("temperature", Tag.TAG_INT), "Missing persisted furnace temperature");
        saved.putInt("temperature", kelvin);
        entity.load(saved);
        assertTemperature(helper, oven, kelvin);
    }

    private static void startOneCharge(GameTestHelper helper) {
        var input = busInventory(helper, INPUT_BUS);
        var iron = ChemicalHelper.get(TagPrefix.ingot, GTMaterials.WroughtIron);
        helper.assertTrue(input.insertItem(0, iron, false).isEmpty(), "Could not load wrought iron");
        helper.assertTrue(input.insertItem(1, new ItemStack(Items.COAL, 2), false).isEmpty(), "Could not load coal");
    }

    private static IndustrialPrimitiveMachine furnace(GameTestHelper helper) {
        return (IndustrialPrimitiveMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(CONTROLLER));
    }

    private static IItemHandler busInventory(GameTestHelper helper, BlockPos pos) {
        return ((ItemBusPartMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos))).getInventory();
    }

    private static int count(IItemHandler inventory, ItemStack expected) {
        int total = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (ItemStack.isSameItem(stack, expected)) {
                total += stack.getCount();
            }
        }
        return total;
    }

}
