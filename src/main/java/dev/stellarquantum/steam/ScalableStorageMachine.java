// MIT License
// Author iristhepianist
// https://github.com/iristhepianist/ScalableStorageCEu/
package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.IDropSaveMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.trait.MachineTrait;
import com.gregtechceu.gtceu.api.transfer.item.CustomItemStackHandler;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.MethodsReturnNonnullByDefault;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandlerModifiable;
import net.minecraftforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.NotNull;

import javax.annotation.ParametersAreNonnullByDefault;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;

/**
 * GTSteam 1.9 scalable storage silo (MIT, original author iristhepianist).
 *
 * <p>A 3x3x3 steel-cased silo with one to four item input buses and one to four output buses.
 * Items are stored as a virtual long count, so a full tier-three silo holds 256000000 items of a
 * single item identity (item plus NBT) without creating oversized stacks.</p>
 *
 * <p>Upgrades are placed in the input buses: tier one holds 10000 damage and raises the capacity
 * to 32000000, tier two holds 100000 and raises it to 64000000, and the unbreakable tier three
 * raises it to 256000000. The void upgrade destroys incoming items only while both the store and
 * every output slot are full. A depleted upgrade disables input and output until a fresh one is
 * inserted, but never deletes items that are already stored.</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
public class ScalableStorageMachine extends MultiblockControllerMachine
        implements IDisplayUIMachine, IDropSaveMachine {
    public static final long BASE_CAPACITY = 4_000_000L;
    public static final long TIER_1_CAPACITY = 32_000_000L;
    public static final long TIER_2_CAPACITY = 64_000_000L;
    public static final long TIER_3_CAPACITY = 256_000_000L;

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            ScalableStorageMachine.class, MultiblockControllerMachine.MANAGED_FIELD_HOLDER);

    @Persisted @DescSynced private int upgradeTier;
    @Persisted @DescSynced private boolean validUpgrade = true;
    @Persisted @DescSynced private boolean voidUpgrade;
    @Persisted @DescSynced private int durabilityTimer;
    @DescSynced private ItemStack storedType = ItemStack.EMPTY;
    @DescSynced private long storedCount;

    private final VirtualItemStore store = new VirtualItemStore(this);
    private final List<IItemHandlerModifiable> importBuses = new ArrayList<>();
    private final List<IItemHandlerModifiable> exportBuses = new ArrayList<>();
    private TickableSubscription tickSubscription;

    public ScalableStorageMachine(IMachineBlockEntity holder) {
        super(holder);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        tickSubscription = subscribeServerTick(tickSubscription, this::tick);
    }

    @Override
    public void onUnload() {
        unsubscribe(tickSubscription);
        tickSubscription = null;
        super.onUnload();
    }

    @Override
    public void onStructureFormed() {
        super.onStructureFormed();
        importBuses.clear();
        exportBuses.clear();
        for (IMultiPart part : getParts()) {
            if (part instanceof com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine bus) {
                // The bus capability is IO-gated: an import bus refuses extractItem and an export bus
                // refuses insertItem. The controller moves items itself, so it must use the backing
                // CustomItemStackHandler, which keeps the bus's contents-changed notification.
                if (bus.getInventory().getHandlerIO().support(IO.IN)) importBuses.add(bus.getInventory().storage);
                if (bus.getInventory().getHandlerIO().support(IO.OUT)) exportBuses.add(bus.getInventory().storage);
            }
        }
    }

    @Override
    public void onStructureInvalid() {
        super.onStructureInvalid();
        importBuses.clear();
        exportBuses.clear();
        // The virtual contents intentionally survive dismantling, exactly like the 1.9 silo.
    }

    //////////////////////////////////////
    // ***** Working ******//
    //////////////////////////////////////

    private void tick() {
        if (getLevel() == null || getLevel().isClientSide || !isFormed()) return;
        checkUpgrades();
        if (upgradeTier > 0 && validUpgrade) {
            if (++durabilityTimer >= StorageUpgrades.DAMAGE_INTERVAL) {
                durabilityTimer = 0;
                damageUpgrades();
            }
        }
        if (!validUpgrade) return;
        processInput();
        processOutput();
    }

    private void checkUpgrades() {
        int highestTier = 0;
        boolean valid = true;
        boolean hasVoid = false;
        for (IItemHandlerModifiable bus : importBuses) {
            for (int slot = 0; slot < bus.getSlots(); slot++) {
                ItemStack stack = bus.getStackInSlot(slot);
                if (stack.isEmpty()) continue;
                if (StorageUpgrades.isVoid(stack)) {
                    hasVoid = true;
                } else {
                    int tier = StorageUpgrades.tier(stack);
                    if (tier == 0) continue;
                    if (StorageUpgrades.isUsable(stack)) {
                        highestTier = Math.max(highestTier, tier);
                    } else {
                        valid = false;
                    }
                }
            }
        }
        if (highestTier == 0 && upgradeTier > 0) valid = false;
        if (highestTier != upgradeTier || valid != validUpgrade || hasVoid != voidUpgrade) {
            upgradeTier = highestTier;
            validUpgrade = valid;
            voidUpgrade = hasVoid;
            markDirty();
        }
    }

    private void damageUpgrades() {
        for (IItemHandlerModifiable bus : importBuses) {
            for (int slot = 0; slot < bus.getSlots(); slot++) {
                ItemStack stack = bus.getStackInSlot(slot);
                int tier = StorageUpgrades.tier(stack);
                if (tier <= 0 || tier >= 3 || stack.getMaxDamage() <= 0) continue;
                if (stack.getDamageValue() >= stack.getMaxDamage()) continue;
                int damage = stack.getDamageValue() + 1;
                if (damage >= stack.getMaxDamage()) {
                    bus.setStackInSlot(slot, ItemStack.EMPTY);
                } else {
                    ItemStack damaged = stack.copy();
                    damaged.setDamageValue(damage);
                    bus.setStackInSlot(slot, damaged);
                }
            }
        }
    }

    private void processInput() {
        for (IItemHandlerModifiable bus : importBuses) {
            for (int slot = 0; slot < bus.getSlots(); slot++) {
                ItemStack input = bus.getStackInSlot(slot);
                if (input.isEmpty() || StorageUpgrades.isUpgrade(input)) continue;
                boolean storageFull = storedCount >= capacity();
                boolean outputFull = true;
                for (IItemHandlerModifiable output : exportBuses) {
                    for (int outSlot = 0; outSlot < output.getSlots(); outSlot++) {
                        ItemStack stack = output.getStackInSlot(outSlot);
                        if (stack.isEmpty() || stack.getCount() < Math.min(stack.getMaxStackSize(),
                                output.getSlotLimit(outSlot))) {
                            outputFull = false;
                            break;
                        }
                    }
                    if (!outputFull) break;
                }
                if (voidUpgrade && storageFull && outputFull) {
                    bus.setStackInSlot(slot, ItemStack.EMPTY);
                    continue;
                }
                ItemStack remaining = store.insertItem(0, input, false);
                bus.setStackInSlot(slot, remaining);
                if (remaining.getCount() != input.getCount()) return;
            }
        }
    }

    private void processOutput() {
        if (storedCount <= 0 || storedType.isEmpty()) return;
        for (IItemHandlerModifiable bus : exportBuses) {
            for (int slot = 0; slot < bus.getSlots(); slot++) {
                int maxToExtract = (int) Math.min(storedCount, storedType.getMaxStackSize());
                if (maxToExtract <= 0) continue;
                ItemStack requested = storedType.copyWithCount(maxToExtract);
                ItemStack remaining = bus.insertItem(slot, requested, true);
                int exported = maxToExtract - remaining.getCount();
                if (exported > 0) {
                    ItemStack leftover = bus.insertItem(slot, requested.copyWithCount(exported), false);
                    int actuallyExported = exported - leftover.getCount();
                    if (actuallyExported <= 0) continue;
                    storedCount -= actuallyExported;
                    if (storedCount <= 0) {
                        storedCount = 0;
                        storedType = ItemStack.EMPTY;
                    }
                    markDirty();
                    return;
                }
            }
        }
    }

    public long capacity() {
        return switch (upgradeTier) {
            case 1 -> TIER_1_CAPACITY;
            case 2 -> TIER_2_CAPACITY;
            case 3 -> TIER_3_CAPACITY;
            default -> BASE_CAPACITY;
        };
    }

    public int getUpgradeTier() {
        return upgradeTier;
    }

    public boolean hasValidUpgrade() {
        return validUpgrade;
    }

    public boolean hasVoidUpgrade() {
        return voidUpgrade;
    }

    public ItemStack getStoredType() {
        return storedType;
    }

    public long getStoredCount() {
        return storedCount;
    }

    public IItemHandlerModifiable getStoreAccess() {
        return store;
    }

    @Override
    public boolean saveBreak() {
        return storedCount > 0;
    }

    @Override
    public boolean savePickClone() {
        return false;
    }

    @Override
    public void saveCustomPersistedData(@NotNull CompoundTag tag, boolean forDrop) {
        super.saveCustomPersistedData(tag, forDrop);
        CompoundTag typeTag = new CompoundTag();
        if (!storedType.isEmpty()) storedType.save(typeTag);
        tag.put("StoredType", typeTag);
        tag.putLong("StoredCount", storedCount);
        tag.putInt("UpgradeTier", upgradeTier);
        tag.putBoolean("ValidUpgrade", validUpgrade);
        tag.putBoolean("VoidUpgrade", voidUpgrade);
        tag.putInt("DurabilityTimer", durabilityTimer);
    }

    @Override
    public void loadCustomPersistedData(@NotNull CompoundTag tag) {
        super.loadCustomPersistedData(tag);
        storedType = ItemStack.of(tag.getCompound("StoredType"));
        storedCount = Math.max(0, tag.getLong("StoredCount"));
        upgradeTier = Math.max(0, Math.min(3, tag.getInt("UpgradeTier")));
        validUpgrade = tag.getBoolean("ValidUpgrade");
        voidUpgrade = tag.getBoolean("VoidUpgrade");
        durabilityTimer = Math.max(0, tag.getInt("DurabilityTimer"));
        if (storedCount <= 0 || storedType.isEmpty()) {
            storedType = ItemStack.EMPTY;
            storedCount = 0;
        }
    }

    @Override
    public void addDisplayText(List<Component> textList) {
        IDisplayUIMachine.super.addDisplayText(textList);
        if (!isFormed()) {
            textList.add(Component.translatable("stellar_quantum_steam.machine.scalable_storage.invalid"));
            return;
        }
        textList.add(Component.translatable("stellar_quantum_steam.machine.scalable_storage.capacity",
                capacity(), upgradeTier));
        if (!validUpgrade) {
            textList.add(Component.translatable("stellar_quantum_steam.machine.scalable_storage.upgrade_depleted")
                    .withStyle(ChatFormatting.RED));
        } else if (upgradeTier > 0) {
            textList.add(Component.translatable("stellar_quantum_steam.machine.scalable_storage.upgrade_active",
                    upgradeTier).withStyle(ChatFormatting.GREEN));
        } else {
            textList.add(Component.translatable("stellar_quantum_steam.machine.scalable_storage.base_tier"));
        }
        if (voidUpgrade) {
            textList.add(Component.translatable("stellar_quantum_steam.machine.scalable_storage.void_active")
                    .withStyle(ChatFormatting.DARK_RED));
        }
        if (storedType.isEmpty() || storedCount <= 0) {
            textList.add(Component.translatable("stellar_quantum_steam.machine.scalable_storage.empty"));
        } else {
            textList.add(Component.translatable("stellar_quantum_steam.machine.scalable_storage.stored",
                    storedType.getDisplayName()));
            textList.add(Component.translatable("stellar_quantum_steam.machine.scalable_storage.count",
                    storedCount, capacity()));
        }
    }

    /**
     * One-slot long-count item view of the silo. Only items matching the stored identity (item and
     * NBT) can be inserted; upgrades are never accepted by the store itself.
     */
    private static final class VirtualItemStore extends MachineTrait implements IItemHandlerModifiable {
        private static final ManagedFieldHolder FIELD_HOLDER = new ManagedFieldHolder(VirtualItemStore.class);

        private VirtualItemStore(ScalableStorageMachine machine) {
            super(machine);
        }

        private ScalableStorageMachine storage() {
            return (ScalableStorageMachine) getMachine();
        }

        @Override
        public ManagedFieldHolder getFieldHolder() {
            return FIELD_HOLDER;
        }

        @Override
        public int getSlots() {
            return 1;
        }

        @Override
        public @NotNull ItemStack getStackInSlot(int slot) {
            ScalableStorageMachine machine = storage();
            if (machine.storedCount <= 0 || machine.storedType.isEmpty()) return ItemStack.EMPTY;
            return machine.storedType.copyWithCount(
                    (int) Math.min(Integer.MAX_VALUE, machine.storedCount));
        }

        @Override
        public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            ScalableStorageMachine machine = storage();
            if (stack.isEmpty() || StorageUpgrades.isUpgrade(stack)) return stack;
            if (machine.storedCount > 0 && !machine.storedType.isEmpty() &&
                    !ItemStack.isSameItemSameTags(machine.storedType, stack)) {
                return stack;
            }
            long free = machine.capacity() - machine.storedCount;
            if (free <= 0) return stack;
            int accepted = (int) Math.min(stack.getCount(), free);
            if (accepted <= 0) return stack;
            if (!simulate) {
                if (machine.storedCount <= 0) {
                    machine.storedType = stack.copyWithCount(1);
                    machine.storedCount = 0;
                }
                machine.storedCount += accepted;
                machine.markDirty();
                onChanged();
            }
            if (accepted >= stack.getCount()) return ItemStack.EMPTY;
            return stack.copyWithCount(stack.getCount() - accepted);
        }

        @Override
        public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
            ScalableStorageMachine machine = storage();
            if (!machine.validUpgrade || amount <= 0 || machine.storedCount <= 0 ||
                    machine.storedType.isEmpty()) {
                return ItemStack.EMPTY;
            }
            int extracted = (int) Math.min(amount, Math.min(Integer.MAX_VALUE, machine.storedCount));
            ItemStack result = machine.storedType.copyWithCount(extracted);
            if (!simulate) {
                machine.storedCount -= extracted;
                if (machine.storedCount <= 0) {
                    machine.storedCount = 0;
                    machine.storedType = ItemStack.EMPTY;
                }
                machine.markDirty();
                onChanged();
            }
            return result;
        }

        @Override
        public int getSlotLimit(int slot) {
            return (int) Math.min(Integer.MAX_VALUE, storage().capacity());
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return !stack.isEmpty() && !StorageUpgrades.isUpgrade(stack);
        }

        @Override
        public void setStackInSlot(int slot, @NotNull ItemStack stack) {
            ScalableStorageMachine machine = storage();
            if (stack.isEmpty()) {
                machine.storedType = ItemStack.EMPTY;
                machine.storedCount = 0;
            } else {
                machine.storedType = stack.copyWithCount(1);
                machine.storedCount = Math.max(0, stack.getCount());
            }
            machine.markDirty();
            onChanged();
        }
    }
}
