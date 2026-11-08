package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.gui.UITemplate;
import com.gregtechceu.gtceu.api.gui.widget.SlotWidget;
import com.gregtechceu.gtceu.api.gui.widget.TankWidget;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.IInteractedMachine;
import com.gregtechceu.gtceu.api.machine.feature.IMachineLife;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.gui.widget.ProgressWidget;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntMaps;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.fluids.capability.IFluidHandlerItem;
import org.jetbrains.annotations.NotNull;

import javax.annotation.ParametersAreNonnullByDefault;
import java.util.Objects;

/**
 * Lava / liquid-fuel combustor of the GTSteam 1.9 thermal series.
 *
 * <p>The source accepted exactly three boiler fuels, each at a fixed mB cost, and only when the
 * fluid stack had no NBT tag at all (an empty compound tag still counts as a tag and is refused):
 * lava {@code 100 mB}, biomass {@code 200 mB} and creosote {@code 250 mB}. Every ignition burns a
 * fixed {@code 100} ticks. Those numbers are preserved verbatim.</p>
 *
 * <p>Fluid input is real: the internal 16,000 mB tank is a recipe/capability handler so pipes and
 * automation can fill it, the player can use a bucket/container directly on the machine, and a
 * filled container placed in the input slot is drained into the tank while the container's actual
 * remainder (empty or partially filled) is returned to the output slot. Nothing is voided: the
 * container is only consumed after the tank and the output slot both accepted the transaction in
 * simulation, and a bucket that cannot partially drain leaves the original untouched.</p>
 */
@ParametersAreNonnullByDefault
public class LavaCombustorMachine extends HeatSourceMachine implements IMachineLife, IInteractedMachine {

    protected static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            LavaCombustorMachine.class, HeatSourceMachine.MANAGED_FIELD_HOLDER);

    public static final int FUEL_TANK_CAPACITY = 16000;
    public static final int FUEL_MAX_BURN_TIME = 100;

    private static final Object2IntMap<Fluid> FUEL_TO_CONSUMPTION = new Object2IntOpenHashMap<>();
    private static boolean fuelsInitialized;

    @Persisted
    @DescSynced
    public final NotifiableItemStackHandler importItems = new NotifiableItemStackHandler(this, 1, IO.IN, IO.IN)
            .setFilter(stack -> FluidUtil.getFluidHandler(stack).isPresent());
    @Persisted
    @DescSynced
    public final NotifiableItemStackHandler exportItems = new NotifiableItemStackHandler(this, 1, IO.OUT, IO.OUT);
    @Persisted
    @DescSynced
    public final NotifiableFluidTank fuelTank = new NotifiableFluidTank(this, 1, FUEL_TANK_CAPACITY, IO.IN)
            .setFilter(LavaCombustorMachine::isAcceptedFuel);

    public LavaCombustorMachine(IMachineBlockEntity holder, HeatSourceProfile profile) {
        super(holder, profile);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    //////////////////////////////////////
    // ***** Fuel table ******//
    //////////////////////////////////////

    private static void initFuels() {
        setFuelConsumption(GTMaterials.Lava.getFluid(), 100);
        setFuelConsumption(GTMaterials.Biomass.getFluid(), 200);
        setFuelConsumption(GTMaterials.Creosote.getFluid(), 250);
    }

    private static void setFuelConsumption(@NotNull Fluid fluid, int amount) {
        Objects.requireNonNull(fluid, "fluid == null");
        if (amount <= 0) throw new IllegalArgumentException("amount <= 0");
        FUEL_TO_CONSUMPTION.put(fluid, amount);
    }

    /** Unmodifiable fluid-to-mB consumption table, initialised lazily after material registration. */
    public static Object2IntMap<Fluid> getFuelToConsumption() {
        if (!fuelsInitialized) {
            fuelsInitialized = true;
            initFuels();
        }
        return Object2IntMaps.unmodifiable(FUEL_TO_CONSUMPTION);
    }

    private static boolean isAcceptedFuel(FluidStack stack) {
        // The source refuses any NBT tag on the fuel, even an empty compound tag.
        return !stack.isEmpty() && stack.getTag() == null && getFuelToConsumption().containsKey(stack.getFluid());
    }

    //////////////////////////////////////
    // ***** Working ******//
    //////////////////////////////////////

    @Override
    protected void tryConsumeNewFuel() {
        FluidStack fluid = fuelTank.getFluidInTank(0);
        if (fluid.isEmpty() || fluid.getTag() != null) return;
        int consumption = getFuelToConsumption().getInt(fluid.getFluid());
        if (consumption > 0 && fluid.getAmount() >= consumption) {
            fuelTank.drainInternal(consumption, FluidAction.EXECUTE);
            setFuelMaxBurnTime(FUEL_MAX_BURN_TIME);
        }
    }

    @Override
    protected void serverTickExtra() {
        drainContainerIntoTank();
    }

    /**
     * Fills the tank from a container in the input slot and stows the drained container's actual
     * remainder in the output slot. Everything is simulated and executed on a one-item copy
     * first, so the real item stays untouched until the whole transaction is known to fit
     * exactly; only then is the real tank filled, the remainder stowed and the real input item
     * consumed. A bucket cannot partially drain, so with less than one bucket of space the
     * original is left unchanged; a partially drainable canister is drained by exactly the
     * amount the tank can accept and its partially filled remainder goes to the output slot.
     */
    private void drainContainerIntoTank() {
        ItemStack input = importItems.getStackInSlot(0);
        if (input.isEmpty()) return;

        ItemStack single = input.copyWithCount(1);
        IFluidHandlerItem handler = FluidUtil.getFluidHandler(single).resolve().orElse(null);
        if (handler == null) return;

        // 1. How much tagless valid fuel the container offers, and 2. how much the tank can take.
        FluidStack offered = handler.drain(FUEL_TANK_CAPACITY, FluidAction.SIMULATE);
        if (!isAcceptedFuel(offered)) return;
        int allowed = fuelTank.fillInternal(offered, FluidAction.SIMULATE);
        if (allowed <= 0) return;

        // 3. Execute only that amount on the detached copy: this is the only way to learn the
        // real remainder container (a filled bucket reports the filled bucket before draining).
        // A bucket with less than one bucket of space returns empty here and stays unchanged.
        FluidStack drained = handler.drain(allowed, FluidAction.EXECUTE);
        if (!isAcceptedFuel(drained) || drained.getAmount() != allowed) return;

        // 4. The actual remainder after draining (may be a partially filled canister).
        ItemStack remainder = handler.getContainer();
        if (remainder.isEmpty()) return;

        // 5. Reserve the output slot and re-verify the exact tank acceptance before committing.
        if (!exportItems.insertItemInternal(0, remainder.copy(), true).isEmpty()) return;
        if (fuelTank.fillInternal(drained, FluidAction.SIMULATE) != drained.getAmount()) return;
        if (importItems.extractItemInternal(0, 1, true).isEmpty()) return;

        // 6. Commit the real tank, then the real output slot, and only then consume the input.
        int filled = fuelTank.fillInternal(drained, FluidAction.EXECUTE);
        if (filled != drained.getAmount()) {
            // Defensive rollback: never duplicate or lose fuel if the tank changed concurrently.
            if (filled > 0) fuelTank.drainInternal(filled, FluidAction.EXECUTE);
            return;
        }
        if (!exportItems.insertItemInternal(0, remainder.copy(), false).isEmpty()) {
            fuelTank.drainInternal(filled, FluidAction.EXECUTE);
            return;
        }
        importItems.extractItemInternal(0, 1, false);
    }

    //////////////////////////////////////
    // ***** Interaction ******//
    //////////////////////////////////////

    @Override
    public InteractionResult onUse(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                   BlockHitResult hit) {
        if (!player.isShiftKeyDown() && FluidUtil.getFluidHandler(player.getItemInHand(hand)).isPresent() &&
                (level.isClientSide || FluidUtil.interactWithFluidHandler(player, hand, fuelTank))) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return IInteractedMachine.super.onUse(state, level, pos, player, hand, hit);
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
                .widget(new LabelWidget(8, 58, () -> Component.translatable(
                        "stellar_quantum_steam.machine.heat_source.fuel",
                        fuelTank.getFluidInTank(0).getAmount(), FUEL_TANK_CAPACITY).getString()))
                .widget(new ProgressWidget(this::getFuelLeftPercent, 80, 74, 20, 18,
                        GuiTextures.PROGRESS_BAR_BOILER_FUEL.get(false)))
                .widget(new TankWidget(fuelTank.getStorages()[0], 62, 74, 12, 28, true, true)
                        .setShowAmount(false))
                .widget(new SlotWidget(importItems.storage, 0, 40, 74, true, true)
                        .setBackgroundTexture(GuiTextures.SLOT))
                .widget(new SlotWidget(exportItems.storage, 0, 100, 74, true, false)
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
