package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.gui.UITemplate;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.IUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.part.MultiblockPartMachine;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.HeatTransfer;
import dev.stellarquantum.steam.heat.IHeatHost;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import javax.annotation.ParametersAreNonnullByDefault;

/**
 * LV heat hatch, the multiblock heat port of the thermal foundation.
 *
 * <p>Both variants hold 2048 HU at up to 673 K. The input hatch accepts heat from every face and
 * owns no output allowance; the output hatch only pushes heat through its front face. The
 * container is a real recipe handler trait, so the heat recipe capability sees it directly once
 * the part is attached to a controller. The part ability is declared on the machine definitions in
 * {@link ThermalMachines} with the modern {@code PartAbility} builder API.</p>
 */
@ParametersAreNonnullByDefault
public final class HeatHatchMachine extends MultiblockPartMachine implements IHeatHost, IUIMachine {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            HeatHatchMachine.class, MultiblockPartMachine.MANAGED_FIELD_HOLDER);

    public static final long HEAT_CAPACITY = 2048L;
    public static final int MAX_TEMPERATURE = 673;
    public static final long HEAT_FLOW_LIMIT = 640L;

    public final boolean isExport;
    @Persisted
    @DescSynced
    public final HeatContainer heatContainer;

    @Nullable
    private TickableSubscription tickSubscription;

    public HeatHatchMachine(IMachineBlockEntity holder, boolean isExport) {
        super(holder);
        this.isExport = isExport;
        this.heatContainer = isExport
                ? new HeatContainer(this, HEAT_CAPACITY, MAX_TEMPERATURE, 0L, HEAT_FLOW_LIMIT, IO.OUT)
                : new HeatContainer(this, HEAT_CAPACITY, MAX_TEMPERATURE, HEAT_FLOW_LIMIT, 0L, IO.IN);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    //////////////////////////////////////
    // ***** Lifecycle ******//
    //////////////////////////////////////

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

    private void tick() {
        // The input hatch has a zero output allowance, so it never transfers anything; calling the
        // same path keeps both variants symmetric and lets the output hatch push through its front.
        HeatTransfer.tick(this);
    }

    //////////////////////////////////////
    // ***** Heat host ******//
    //////////////////////////////////////

    @Override
    public HeatContainer getHeatContainer() {
        return heatContainer;
    }

    @Override
    public boolean canInputHeat(@Nullable Direction side) {
        // Legacy input hatches accepted heat from every face; output hatches never receive.
        return !isExport;
    }

    @Override
    public boolean canOutputHeat(@Nullable Direction side) {
        return isExport && side != null && side == getFrontFacing();
    }

    //////////////////////////////////////
    // ***** GUI ******//
    //////////////////////////////////////

    @Override
    public ModularUI createUI(Player player) {
        return new ModularUI(176, 166, this, player)
                .background(GuiTextures.BACKGROUND)
                .widget(new LabelWidget(5, 5, getBlockState().getBlock().getDescriptionId()))
                .widget(new LabelWidget(8, 24, () -> Component.translatable(
                        "stellar_quantum_steam.machine.heat_hatch.stored",
                        heatContainer.getHeatStored(), heatContainer.getHeatCapacity()).getString()))
                .widget(new LabelWidget(8, 38, () -> Component.translatable(
                        "stellar_quantum_steam.machine.heat_hatch.temperature",
                        heatContainer.getTemperature(), heatContainer.getMaxTemperature()).getString()))
                .widget(new LabelWidget(8, 52, () -> Component.translatable(isExport
                        ? "stellar_quantum_steam.machine.heat_hatch.output"
                        : "stellar_quantum_steam.machine.heat_hatch.input").getString()))
                .widget(UITemplate.bindPlayerInventory(player.getInventory(), GuiTextures.SLOT, 7, 84, true));
    }

}
