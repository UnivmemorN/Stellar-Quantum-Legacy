package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.gui.UITemplate;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.TieredEnergyMachine;
import com.gregtechceu.gtceu.api.machine.feature.IUIMachine;
import com.gregtechceu.gtceu.api.machine.property.GTMachineModelProperties;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.HeatMath;
import dev.stellarquantum.steam.heat.HeatTransfer;
import dev.stellarquantum.steam.heat.IHeatHost;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/** GTQT 1.9's front-emitting electric heat source. */
public final class ElectricHeaterMachine extends TieredEnergyMachine implements IHeatHost, IUIMachine {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            ElectricHeaterMachine.class, TieredEnergyMachine.MANAGED_FIELD_HOLDER);

    @Persisted
    @DescSynced
    private final HeatContainer heatContainer;

    @Persisted
    @DescSynced
    private boolean isWorkingEnabled = true;

    @Persisted
    @DescSynced
    private boolean isActive;

    private @Nullable TickableSubscription tickSub;

    public ElectricHeaterMachine(IMachineBlockEntity holder, int tier) {
        super(holder, tier);
        this.heatContainer = new HeatContainer(this,
                HeatHatchMachine.capacityForTier(tier),
                HeatHatchMachine.maxTemperatureForTier(tier),
                0L,
                HeatHatchMachine.flowLimitForTier(tier),
                IO.OUT);
    }

    @Override
    public HeatContainer getHeatContainer() {
        return heatContainer;
    }

    public boolean isWorkingEnabled() {
        return isWorkingEnabled;
    }

    public boolean isActive() {
        return isActive;
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        tickSub = subscribeServerTick(tickSub, this::tick);
    }

    @Override
    public void onUnload() {
        unsubscribe(tickSub);
        tickSub = null;
        super.onUnload();
    }

    private void tick() {
        // Legacy super.update() pushed the previous tick's HU before the heater converted EU.
        HeatTransfer.tick(this);

        boolean newWorking = energyContainer.getEnergyStored() > 0;
        boolean newActive = heatContainer.getHeatStored() > 0;
        if (newWorking != isWorkingEnabled || newActive != isActive) {
            isWorkingEnabled = newWorking;
            isActive = newActive;
            markDirty();
        }
        updateRenderState();

        // A nearly full store still costs the whole EU packet in 1.9.
        long voltage = GTValues.V[tier];
        if (energyContainer.getEnergyStored() > voltage
                && heatContainer.getHeatStored() < heatContainer.getHeatCapacity()) {
            energyContainer.changeEnergy(-voltage);
            heatContainer.changeHeat(voltage);
        }

        if (getOffsetTimer() % 20 == 0) {
            long stored = heatContainer.getHeatStored();
            int temperature = heatContainer.getTemperature();

            if (stored > 0 && temperature < heatContainer.getMaxTemperature()) {
                heatContainer.setTemperature(temperature + 10 * tier);
            } else if (stored == 0 && temperature > HeatMath.ROOM_TEMPERATURE) {
                heatContainer.setTemperature(temperature - 5);
            }
        }
    }

    private void updateRenderState() {
        RecipeLogic.Status status;
        if (isActive) {
            status = isWorkingEnabled ? RecipeLogic.Status.WORKING : RecipeLogic.Status.SUSPEND;
        } else {
            status = RecipeLogic.Status.IDLE;
        }
        var state = getRenderState();
        if (state.hasProperty(GTMachineModelProperties.RECIPE_LOGIC_STATUS)
                && state.getValue(GTMachineModelProperties.RECIPE_LOGIC_STATUS) != status) {
            setRenderState(state.setValue(GTMachineModelProperties.RECIPE_LOGIC_STATUS, status));
        }
    }

    @Override
    public boolean canInputHeat(@Nullable Direction side) {
        return false;
    }

    @Override
    public boolean canOutputHeat(@Nullable Direction side) {
        return side != null && side == getFrontFacing();
    }

    @Override
    public ModularUI createUI(Player player) {
        return new ModularUI(176, 166, this, player)
                .background(GuiTextures.BACKGROUND)
                .widget(new LabelWidget(5, 5,
                        getBlockState().getBlock().getDescriptionId()))
                .widget(new LabelWidget(5, 20, () -> Component.translatable(
                        "stellar_quantum_steam.machine.electric_heater.energy",
                        energyContainer.getEnergyStored(),
                        energyContainer.getEnergyCapacity()).getString()))
                .widget(new LabelWidget(5, 32, () -> Component.translatable(
                        "stellar_quantum_steam.machine.heat_hatch.stored",
                        heatContainer.getHeatStored(),
                        heatContainer.getHeatCapacity()).getString()))
                .widget(new LabelWidget(5, 44, () -> Component.translatable(
                        "stellar_quantum_steam.machine.heat_hatch.temperature",
                        heatContainer.getTemperature(),
                        heatContainer.getMaxTemperature()).getString()))
                .widget(UITemplate.bindPlayerInventory(player.getInventory(), GuiTextures.SLOT, 7, 84, true));
    }
}
