package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.gui.UITemplate;
import com.gregtechceu.gtceu.api.gui.widget.SlotWidget;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.IMachineLife;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.common.machine.steam.SteamSolidBoilerMachine;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.gui.widget.ProgressWidget;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.fluids.FluidUtil;

import javax.annotation.ParametersAreNonnullByDefault;

/**
 * Solid-fuel (coal) combustor of the GTSteam 1.9 thermal series.
 *
 * <p>One vanilla furnace fuel slot and one ash slot. The source explicitly refuses fluid
 * containers (a lava bucket has burn time but is not a solid fuel), uses the native solid boiler
 * burning remainder for ash and silently discards that remainder when the ash slot is full while
 * burning continues. All of that is preserved here.</p>
 *
 * <p>The dense / ordinary variants only differ through {@link #getProfile()}, and
 * {@link LeadCoalCombustorMachine} is the tier-1 ordinary lead variant that keeps the existing
 * machine id and NBT field names.</p>
 */
@ParametersAreNonnullByDefault
public class CoalCombustorMachine extends HeatSourceMachine implements IMachineLife {

    protected static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            CoalCombustorMachine.class, HeatSourceMachine.MANAGED_FIELD_HOLDER);

    @Persisted
    @DescSynced
    public final NotifiableItemStackHandler importItems = new NotifiableItemStackHandler(this, 1, IO.IN, IO.IN)
            .setFilter(CoalCombustorMachine::isAcceptedFuel);
    @Persisted
    @DescSynced
    public final NotifiableItemStackHandler exportItems = new NotifiableItemStackHandler(this, 1, IO.OUT, IO.OUT);

    public CoalCombustorMachine(IMachineBlockEntity holder, HeatSourceProfile profile) {
        super(holder, profile);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    //////////////////////////////////////
    // ***** Working ******//
    //////////////////////////////////////

    @Override
    protected void tryConsumeNewFuel() {
        ItemStack fuel = importItems.getStackInSlot(0);
        if (fuel.isEmpty() || !isAcceptedFuel(fuel)) return;
        int burnTime = ForgeHooks.getBurnTime(fuel, RecipeType.SMELTING);
        if (burnTime <= 0) return;

        ItemStack consumed = importItems.extractItemInternal(0, 1, false);
        ItemStack remainder = SteamSolidBoilerMachine.getBurningFuelRemainder(consumed);
        if (!remainder.isEmpty()) {
            // A full ash slot silently drops the remainder; the source deliberately ignores that.
            exportItems.insertItemInternal(0, remainder, false);
        }
        setFuelMaxBurnTime(burnTime);
    }

    private static boolean isAcceptedFuel(ItemStack stack) {
        if (stack.isEmpty()) return false;
        // Lava buckets and other fluid containers are burnable but were explicitly refused by 1.9.
        if (FluidUtil.getFluidHandler(stack).isPresent()) return false;
        return ForgeHooks.getBurnTime(stack, RecipeType.SMELTING) > 0;
    }

    //////////////////////////////////////
    // ***** GUI ******//
    //////////////////////////////////////

    @Override
    public ModularUI createUI(Player player) {
        return new ModularUI(176, 190, this, player)
                .background(GuiTextures.BACKGROUND)
                .widget(new LabelWidget(5, 5, getBlockState().getBlock().getDescriptionId()))
                .widget(new LabelWidget(8, 22, () -> Component.translatable(
                        "stellar_quantum_steam.machine.heat_source.heat",
                        getHeatContainer().getHeatStored(), getHeatContainer().getHeatCapacity()).getString()))
                .widget(new LabelWidget(8, 34, () -> Component.translatable(
                        "stellar_quantum_steam.machine.heat_source.temperature",
                        getHeatContainer().getTemperature(), getHeatContainer().getMaxTemperature()).getString()))
                .widget(new LabelWidget(8, 46, () -> Component.translatable(
                        "stellar_quantum_steam.machine.heat_source.burning",
                        isBurning() ? Component.translatable("stellar_quantum_steam.machine.state.on").getString()
                                : Component.translatable("stellar_quantum_steam.machine.state.off").getString())
                        .getString()))
                .widget(new ProgressWidget(this::getFuelLeftPercent, 80, 64, 20, 18,
                        GuiTextures.PROGRESS_BAR_BOILER_FUEL.get(false)))
                .widget(new SlotWidget(importItems.storage, 0, 53, 64, true, true)
                        .setBackgroundTexture(GuiTextures.SLOT))
                .widget(new SlotWidget(exportItems.storage, 0, 107, 64, true, false)
                        .setBackgroundTexture(GuiTextures.SLOT))
                .widget(UITemplate.bindPlayerInventory(player.getInventory(), GuiTextures.SLOT, 7, 108, true));
    }

    //////////////////////////////////////
    // ***** Inventory cleanup ******//
    //////////////////////////////////////

    @Override
    public void onMachineRemoved() {
        clearInventory(importItems.storage);
        clearInventory(exportItems.storage);
    }
}
