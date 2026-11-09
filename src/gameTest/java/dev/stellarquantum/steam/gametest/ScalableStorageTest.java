package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.ScalableStorageMachine;
import dev.stellarquantum.steam.StorageUpgrades;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandlerModifiable;

/**
 * The 1.9 silo stores one item identity (item plus NBT) in a long count, keeps existing contents
 * when upgrades wear out or the shell is broken, and only voids input when both the store and the
 * output bus are full.
 */
@GameTestHolder("stellar_quantum_steam")
@PrefixGameTestTemplate(false)
public class ScalableStorageTest {
    private static final BlockPos CONTROLLER = new BlockPos(1, 2, 0);
    private static final BlockPos INPUT_BUS = new BlockPos(1, 1, 0);
    private static final BlockPos OUTPUT_BUS = new BlockPos(1, 3, 0);
    private static final BlockPos SIDE_CASING = new BlockPos(0, 1, 1);
    private static final BlockPos EXTRA_INPUT = new BlockPos(0, 1, 1);

    @GameTest(template = "scalable_storage", timeoutTicks = 400)
    public static void storesStrictIdentitiesAndLongUpperBound(GameTestHelper helper) {
        ScalableStorageMachine machine = UtilityTestRig.storage(helper);
        IItemHandlerModifiable input = UtilityTestRig.itemBus(helper, INPUT_BUS).getInventory();
        IItemHandlerModifiable output = UtilityTestRig.itemBus(helper, OUTPUT_BUS).getInventory();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Waiting for the scalable storage"))
                .thenExecute(() -> {
                    for (int slot = 0; slot < output.getSlots(); slot++) {
                        output.setStackInSlot(slot, new ItemStack(Items.STONE, 64));
                    }
                    input.setStackInSlot(0, UtilityTestRig.taggedDiamond(32, 1));
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    helper.assertTrue(machine.getStoredCount() == 32,
                            "The first identity must be stored, found " + machine.getStoredCount());
                    helper.assertTrue(input.getStackInSlot(0).isEmpty(),
                            "A matching input must leave the bus");
                    ItemStack stored = machine.getStoredType();
                    helper.assertTrue(stored.is(Items.DIAMOND) && stored.getTag() != null &&
                                    stored.getTag().getInt("rank") == 1,
                            "The stored identity must keep the item NBT");
                })
                .thenExecute(() -> input.setStackInSlot(0, UtilityTestRig.taggedDiamond(16, 2)))
                .thenIdle(3)
                .thenExecute(() -> {
                    helper.assertTrue(machine.getStoredCount() == 32,
                            "A different NBT must not be mixed into the store");
                    helper.assertTrue(input.getStackInSlot(0).getCount() == 16,
                            "A different NBT must stay in the input bus");
                    input.setStackInSlot(0, UtilityTestRig.taggedDiamond(16, 1));
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    helper.assertTrue(machine.getStoredCount() == 48,
                            "The same identity must be added, found " + machine.getStoredCount());
                    IItemHandlerModifiable capability = machine.getItemHandlerCap(null, false);
                    helper.assertTrue(capability != null, "The silo must expose an item handler");
                    ItemStack remainder = capability.insertItem(0,
                            UtilityTestRig.taggedDiamond(5_000_000, 1), false);
                    helper.assertTrue(remainder.getCount() == 1_000_048,
                            "The base tier must accept 3999952 more items, remainder " +
                                    remainder.getCount());
                    helper.assertTrue(machine.getStoredCount() == 4_000_000,
                            "The long store must hold the base capacity, found " + machine.getStoredCount());
                    ItemStack extracted = capability.extractItem(0, 3_000_000, false);
                    helper.assertTrue(extracted.getCount() == 3_000_000,
                            "Extraction must return the requested three million items, found " +
                                    extracted.getCount());
                    helper.assertTrue(machine.getStoredCount() == 1_000_000,
                            "Extraction must not overflow the long count, found " + machine.getStoredCount());
                })
                .thenExecute(() -> input.setStackInSlot(0, UtilityTestRig.upgrade(3)))
                .thenIdle(3)
                .thenExecute(() -> {
                    helper.assertTrue(machine.getUpgradeTier() == 3,
                            "The elite upgrade must select tier three, found " + machine.getUpgradeTier());
                    IItemHandlerModifiable capability = machine.getItemHandlerCap(null, false);
                    capability.insertItem(0, UtilityTestRig.taggedDiamond(10_000_000, 1), false);
                    helper.assertTrue(machine.getStoredCount() == 11_000_000,
                            "The elite tier must accept ten million more items, found " +
                                    machine.getStoredCount());
                    input.setStackInSlot(0, ItemStack.EMPTY);
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(machine.getUpgradeTier() == 0,
                            "Waiting for the removed upgrade to return the silo to the base tier");
                    helper.assertTrue(machine.hasValidUpgrade(),
                            "Waiting for the base-tier silo to become usable again");
                })
                .thenExecute(() -> {
                    helper.assertTrue(machine.capacity() == ScalableStorageMachine.BASE_CAPACITY,
                            "Removing the upgrade must restore the base capacity, found " +
                                    machine.capacity());
                    helper.assertTrue(machine.getStoredCount() == 11_000_000,
                            "Removing an upgrade must not delete stored items, found " +
                                    machine.getStoredCount());
                    IItemHandlerModifiable capability = machine.getItemHandlerCap(null, false);
                    ItemStack rejected = capability.insertItem(0,
                            UtilityTestRig.taggedDiamond(1, 1), false);
                    helper.assertTrue(rejected.getCount() == 1,
                            "An over-capacity store must reject further insertion");
                    helper.assertTrue(machine.getStoredCount() == 11_000_000,
                            "A rejected over-capacity insertion must not change the stored count, " +
                                    "found " + machine.getStoredCount());
                })
                .thenExecute(() -> {
                    IItemHandlerModifiable capability = machine.getItemHandlerCap(null, false);
                    ItemStack extracted = capability.extractItem(0, 7_000_000, false);
                    helper.assertTrue(extracted.getCount() == 7_000_000,
                            "Extracting seven million items must return the full request, found " +
                                    extracted.getCount());
                    helper.assertTrue(extracted.is(Items.DIAMOND) && extracted.getTag() != null &&
                                    extracted.getTag().getInt("rank") == 1,
                            "Extracting seven million items must preserve the item identity");
                    helper.assertTrue(machine.getStoredCount() == ScalableStorageMachine.BASE_CAPACITY,
                            "Extracting seven million items must leave the store exactly at the " +
                                    "base capacity, found " + machine.getStoredCount());
                    ItemStack rejected = capability.insertItem(0,
                            UtilityTestRig.taggedDiamond(1, 1), false);
                    helper.assertTrue(rejected.getCount() == 1,
                            "A store exactly at the base capacity must reject insertion");
                    helper.assertTrue(machine.getStoredCount() == ScalableStorageMachine.BASE_CAPACITY,
                            "A rejected insertion at the cap must not change the stored count, found " +
                                    machine.getStoredCount());
                })
                .thenExecute(() -> {
                    IItemHandlerModifiable capability = machine.getItemHandlerCap(null, false);
                    ItemStack extracted = capability.extractItem(0, 1, false);
                    helper.assertTrue(extracted.getCount() == 1,
                            "Extracting exactly one item must return one item, found " +
                                    extracted.getCount());
                    helper.assertTrue(extracted.is(Items.DIAMOND) && extracted.getTag() != null &&
                                    extracted.getTag().getInt("rank") == 1,
                            "Extracting one item below the cap must preserve the item identity");
                    helper.assertTrue(machine.getStoredCount() ==
                                    ScalableStorageMachine.BASE_CAPACITY - 1,
                            "Extracting one item must free exactly one slot below the cap, found " +
                                    machine.getStoredCount());
                    ItemStack accepted = capability.insertItem(0,
                            UtilityTestRig.taggedDiamond(1, 1), false);
                    helper.assertTrue(accepted.isEmpty(),
                            "One free slot must accept exactly one item, left " + accepted.getCount());
                    helper.assertTrue(machine.getStoredCount() == ScalableStorageMachine.BASE_CAPACITY,
                            "The accepted item must refill the store to the cap, found " +
                                    machine.getStoredCount());
                    ItemStack extra = capability.insertItem(0,
                            UtilityTestRig.taggedDiamond(64, 1), false);
                    helper.assertTrue(extra.getCount() == 64,
                            "A store refilled to the cap must reject every extra item, left " +
                                    extra.getCount());
                    helper.assertTrue(machine.getStoredCount() == ScalableStorageMachine.BASE_CAPACITY,
                            "Rejected extra items must not change the stored count, found " +
                                    machine.getStoredCount());
                    helper.assertTrue(machine.getStoredType().is(Items.DIAMOND) &&
                                    machine.getStoredType().getTag() != null &&
                                    machine.getStoredType().getTag().getInt("rank") == 1,
                            "The store must preserve the item identity through the cap boundary");
                })
                .thenSucceed();
    }

    @GameTest(template = "scalable_storage", timeoutTicks = 400)
    public static void voidUpgradeOnlyDestroysFullStoreAndOutput(GameTestHelper helper) {
        ScalableStorageMachine machine = UtilityTestRig.storage(helper);
        IItemHandlerModifiable input = UtilityTestRig.itemBus(helper, INPUT_BUS).getInventory();
        IItemHandlerModifiable output = UtilityTestRig.itemBus(helper, OUTPUT_BUS).getInventory();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Waiting for the scalable storage"))
                .thenExecute(() -> {
                    for (int slot = 0; slot < output.getSlots(); slot++) {
                        output.setStackInSlot(slot, new ItemStack(Items.STONE, 64));
                    }
                    itemBus(helper, EXTRA_INPUT, Direction.NORTH);
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    helper.assertTrue(machine.isFormed(),
                            "The silo must reform with a second input bus");
                    IItemHandlerModifiable capability = machine.getItemHandlerCap(null, false);
                    capability.insertItem(0, new ItemStack(Items.DIAMOND, 4_000_000), false);
                    helper.assertTrue(machine.getStoredCount() == 4_000_000,
                            "The store must be filled to the base capacity");
                    UtilityTestRig.itemBus(helper, INPUT_BUS).getInventory()
                            .setStackInSlot(0, new ItemStack(StorageUpgrades.VOID_UPGRADE.get()));
                })
                .thenIdle(4)
                .thenExecute(() -> {
                    IItemHandlerModifiable extra = UtilityTestRig.itemBus(helper, EXTRA_INPUT)
                            .getInventory();
                    extra.setStackInSlot(0, new ItemStack(Items.GOLD_INGOT, 8));
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    IItemHandlerModifiable extra = UtilityTestRig.itemBus(helper, EXTRA_INPUT)
                            .getInventory();
                    helper.assertTrue(extra.getStackInSlot(0).isEmpty(),
                            "The void upgrade must destroy input only when everything is full");
                    helper.assertTrue(machine.getStoredCount() == 4_000_000,
                            "Voiding must not change the stored count");
                    UtilityTestRig.itemBus(helper, INPUT_BUS).getInventory()
                            .setStackInSlot(0, ItemStack.EMPTY);
                    extra.setStackInSlot(0, new ItemStack(Items.GOLD_INGOT, 8));
                })
                .thenIdle(4)
                .thenExecute(() -> {
                    IItemHandlerModifiable extra = UtilityTestRig.itemBus(helper, EXTRA_INPUT)
                            .getInventory();
                    helper.assertTrue(extra.getStackInSlot(0).getCount() == 8,
                            "Without a void upgrade a full silo must leave the input untouched");
                })
                .thenSucceed();
    }

    @GameTest(template = "scalable_storage", timeoutTicks = 500)
    public static void depletedUpgradeKeepsStoredItems(GameTestHelper helper) {
        ScalableStorageMachine machine = UtilityTestRig.storage(helper);
        IItemHandlerModifiable input = UtilityTestRig.itemBus(helper, INPUT_BUS).getInventory();
        IItemHandlerModifiable output = UtilityTestRig.itemBus(helper, OUTPUT_BUS).getInventory();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Waiting for the scalable storage"))
                .thenExecute(() -> {
                    for (int slot = 0; slot < output.getSlots(); slot++) {
                        output.setStackInSlot(slot, new ItemStack(Items.STONE, 64));
                    }
                    IItemHandlerModifiable capability = machine.getItemHandlerCap(null, false);
                    capability.insertItem(0, UtilityTestRig.taggedDiamond(5000, 7), false);
                    ItemStack upgrade = UtilityTestRig.upgrade(1);
                    upgrade.setDamageValue(upgrade.getMaxDamage() - 1);
                    input.setStackInSlot(0, upgrade);
                })
                .thenIdle(3)
                .thenExecute(() -> helper.assertTrue(machine.getUpgradeTier() == 1,
                        "The almost worn tier one upgrade must still count as tier one"))
                .thenWaitUntil(() -> helper.assertTrue(input.getStackInSlot(0).isEmpty(),
                        "Waiting for the tier one upgrade to wear out"))
                .thenIdle(3)
                .thenExecute(() -> {
                    helper.assertTrue(machine.getUpgradeTier() == 0,
                            "The worn upgrade must fall back to the base tier");
                    helper.assertTrue(machine.getStoredCount() == 5000,
                            "A worn upgrade must not delete stored items, found " +
                                    machine.getStoredCount());
                    helper.assertTrue(machine.capacity() == ScalableStorageMachine.BASE_CAPACITY,
                            "The worn upgrade must restore the base capacity, found " + machine.capacity());
                })
                .thenSucceed();
    }

    @GameTest(template = "scalable_storage", timeoutTicks = 400)
    public static void contentsSurviveShellBreakAndSaveReload(GameTestHelper helper) {
        ScalableStorageMachine machine = UtilityTestRig.storage(helper);
        CompoundTag[] saved = new CompoundTag[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Waiting for the scalable storage"))
                .thenExecute(() -> {
                    IItemHandlerModifiable output = UtilityTestRig.itemBus(helper, OUTPUT_BUS)
                            .getInventory();
                    for (int slot = 0; slot < output.getSlots(); slot++) {
                        output.setStackInSlot(slot, new ItemStack(Items.STONE, 64));
                    }
                    IItemHandlerModifiable capability = machine.getItemHandlerCap(null, false);
                    capability.insertItem(0, UtilityTestRig.taggedDiamond(1234, 9), false);
                    helper.setBlock(SIDE_CASING, Blocks.AIR);
                })
                .thenWaitUntil(() -> helper.assertFalse(machine.isFormed(),
                        "Breaking a silo casing must invalidate it"))
                .thenExecute(() -> {
                    helper.assertTrue(machine.getStoredCount() == 1234,
                            "Breaking the shell must keep the stored items");
                    helper.setBlock(SIDE_CASING,
                            com.gregtechceu.gtceu.common.data.GTBlocks.CASING_STEEL_SOLID.get());
                })
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Waiting for the silo to reform"))
                .thenExecute(() -> {
                    helper.assertTrue(machine.getStoredCount() == 1234,
                            "Reforming must keep the stored items");
                    saved[0] = new CompoundTag();
                    machine.saveToItem(saved[0]);
                    IItemHandlerModifiable capability = machine.getItemHandlerCap(null, false);
                    helper.assertTrue(capability.extractItem(0, 1234, false).getCount() == 1234,
                            "The test must be able to empty the silo before reloading");
                })
                .thenExecute(() -> {
                    machine.loadFromItem(saved[0]);
                    helper.assertTrue(machine.getStoredCount() == 1234,
                            "Reloading the saved NBT must restore the count, found " +
                                    machine.getStoredCount());
                    helper.assertTrue(machine.getStoredType().getTag() != null &&
                                    machine.getStoredType().getTag().getInt("rank") == 9,
                            "Reloading the saved NBT must restore the item identity");
                })
                .thenSucceed();
    }

    private static void itemBus(GameTestHelper helper, BlockPos relative, Direction facing) {
        BlockState state = GTMachines.ITEM_IMPORT_BUS[0].getBlock().defaultBlockState();
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
        }
        helper.getLevel().setBlock(helper.absolutePos(relative), state, 2);
    }
}
