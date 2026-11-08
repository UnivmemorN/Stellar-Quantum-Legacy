package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.GTValues;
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
 * Multiblock heat hatch, the heat port of the thermal foundation, registered for tiers ULV..UV.
 *
 * <p>Every tier follows the 1.9 source formula verbatim:</p>
 * <ul>
 *     <li>capacity: {@code GTValues.V[tier] * 64} HU;</li>
 *     <li>maximum temperature: {@code (tier + 1) * 200 + 273} K;</li>
 *     <li>maximum transfer: {@code GTValues.V[tier] * 20} HU/t.</li>
 * </ul>
 *
 * <p>The input variant accepts heat from every face and owns no output allowance; the output
 * variant only pushes heat through its front face. The container is a real recipe handler trait,
 * so the heat recipe capability sees it directly once the part is attached to a controller. The
 * part ability is declared on the machine definitions in {@link ThermalMachines} with the modern
 * {@code PartAbility} builder API.</p>
 *
 * <p>The two-argument constructor is the pre-existing LV entry point and keeps the old class and
 * definition IDs working; it delegates to tier {@link GTValues#LV}, whose values are exactly the
 * legacy {@link #HEAT_CAPACITY}, {@link #MAX_TEMPERATURE} and {@link #HEAT_FLOW_LIMIT}.</p>
 */
@ParametersAreNonnullByDefault
public final class HeatHatchMachine extends MultiblockPartMachine implements IHeatHost, IUIMachine {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            HeatHatchMachine.class, MultiblockPartMachine.MANAGED_FIELD_HOLDER);

    /** Legacy LV capacity (2048 HU); equals {@link #capacityForTier(int)} for {@link GTValues#LV}. */
    public static final long HEAT_CAPACITY = 2048L;
    /** Legacy LV maximum temperature (673 K); equals {@link #maxTemperatureForTier(int)} for LV. */
    public static final int MAX_TEMPERATURE = 673;
    /** Legacy LV maximum transfer (640 HU/t); equals {@link #flowLimitForTier(int)} for LV. */
    public static final long HEAT_FLOW_LIMIT = 640L;

    /** Voltage tier of this hatch; the container's capacity/temperature/flow are derived from it. */
    public final int tier;
    public final boolean isExport;
    @Persisted
    @DescSynced
    public final HeatContainer heatContainer;

    @Nullable
    private TickableSubscription tickSubscription;

    /** Legacy two-argument entry point: an LV hatch, exactly as before the tier expansion. */
    public HeatHatchMachine(IMachineBlockEntity holder, boolean isExport) {
        this(holder, GTValues.LV, isExport);
    }

    public HeatHatchMachine(IMachineBlockEntity holder, int tier, boolean isExport) {
        super(holder);
        checkTier(tier);
        this.tier = tier;
        this.isExport = isExport;
        long capacity = capacityForTier(tier);
        int maxTemperature = maxTemperatureForTier(tier);
        long flowLimit = flowLimitForTier(tier);
        this.heatContainer = isExport
                ? new HeatContainer(this, capacity, maxTemperature, 0L, flowLimit, IO.OUT)
                : new HeatContainer(this, capacity, maxTemperature, flowLimit, 0L, IO.IN);
    }

    /**
     * Guards the source formulas against an invalid tier: {@code GTValues.V} is the only table
     * they read, so an out-of-range index must fail at construction instead of producing a
     * nonsense container.
     */
    private static void checkTier(int tier) {
        if (tier < GTValues.ULV || tier >= GTValues.V.length) {
            throw new IllegalArgumentException("Heat hatch tier out of range: " + tier);
        }
    }

    /** Source capacity formula: {@code V[tier] * 64} HU. */
    public static long capacityForTier(int tier) {
        checkTier(tier);
        return GTValues.V[tier] * 64L;
    }

    /** Source temperature formula: {@code (tier + 1) * 200 + 273} K. */
    public static int maxTemperatureForTier(int tier) {
        checkTier(tier);
        return (tier + 1) * 200 + 273;
    }

    /** Source transfer formula: {@code V[tier] * 20} HU/t. */
    public static long flowLimitForTier(int tier) {
        checkTier(tier);
        return GTValues.V[tier] * 20L;
    }

    /** Voltage tier this hatch was constructed with. */
    public int getTier() {
        return tier;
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
