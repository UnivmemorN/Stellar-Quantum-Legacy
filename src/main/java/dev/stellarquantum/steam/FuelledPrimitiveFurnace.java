package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.gui.widget.SlotWidget;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.common.ForgeHooks;

public final class FuelledPrimitiveFurnace extends PorcelainKilnMachine {
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(FuelledPrimitiveFurnace.class,
            MANAGED_FIELD_HOLDER);
    // The fuel slot is exposed to automation but is never a recipe ingredient.
    @Persisted
    public final NotifiableItemStackHandler fuel = new NotifiableItemStackHandler(this, 1, IO.NONE, IO.IN)
            .setFilter(stack -> ForgeHooks.getBurnTime(stack, RecipeType.SMELTING) > 0);
    @Persisted
    private long fuelTicks;

    public FuelledPrimitiveFurnace(IMachineBlockEntity holder) {
        super(holder);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return FIELDS;
    }

    @Override
    protected RecipeLogic createRecipeLogic(Object... args) {
        return new RecipeLogic(this) {
            @Override
            public void handleRecipeWorking() {
                if (fuelTicks <= 0) {
                    if (!loadFuel()) setWaiting(Component.translatable("gtceu.recipe_logic.insufficient_fuel"));
                    return;
                }
                int previous = getProgress();
                super.handleRecipeWorking();
                if (getProgress() > previous) {
                    fuelTicks--;
                    FuelledPrimitiveFurnace.this.markDirty();
                }
            }
        };
    }

    private boolean loadFuel() {
        var stack = fuel.storage.getStackInSlot(0);
        int burnTime = ForgeHooks.getBurnTime(stack, RecipeType.SMELTING);
        if (burnTime <= 0) return false;
        var used = fuel.storage.extractItem(0, 1, false);
        var remainder = used.getCraftingRemainingItem();
        if (!remainder.isEmpty()) {
            if (fuel.storage.getStackInSlot(0).isEmpty()) fuel.storage.setStackInSlot(0, remainder);
            else Containers.dropItemStack(getLevel(), getPos().getX(), getPos().getY(), getPos().getZ(), remainder);
        }
        fuelTicks = 4L * burnTime;
        markDirty();
        return true;
    }

    @Override
    public ModularUI createUI(Player player) {
        return super.createUI(player).widget(new SlotWidget(fuel.storage, 0, 52, 45, true, true)
                .setBackgroundTexture(GuiTextures.PRIMITIVE_SLOT));
    }

    @Override
    public void onMachineRemoved() {
        super.onMachineRemoved();
        clearInventory(fuel.storage);
    }
}
