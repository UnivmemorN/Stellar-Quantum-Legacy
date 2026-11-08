package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.gui.UITemplate;
import com.gregtechceu.gtceu.api.gui.widget.SlotWidget;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.IMachineLife;
import com.gregtechceu.gtceu.api.machine.feature.IUIMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.common.machine.steam.SteamSolidBoilerMachine;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.gui.widget.ProgressWidget;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.HeatTransfer;
import dev.stellarquantum.steam.heat.IHeatHost;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.fluids.FluidUtil;
import org.jetbrains.annotations.Nullable;

import javax.annotation.ParametersAreNonnullByDefault;

/**
 * GTSteam 1.9 lead coal combustor, ported onto the shared heat foundation.
 *
 * <p>It burns ordinary vanilla furnace fuels (fluid containers such as lava buckets are rejected
 * before they can be consumed), stores the heat in a 2048 HU / 673 K {@link HeatContainer} and
 * pushes that heat only upwards. The tick law is the legacy one, not the tooltip average:</p>
 * <ul>
 *     <li>when the remaining burn time is even and the temperature is below 673 K, each 12 offset
 *     ticks adds 96 HU and 5 K, then one tick of burn time is consumed;</li>
 *     <li>each 10 offset ticks while at least 373 K, {@code floor(80 * T / 673 / 2)} HU is added,
 *     even while the machine is cooling down;</li>
 *     <li>after the fuel is exhausted the cooldown counter resets to 45 after each 5 K drop
 *     (46 ticks between drops, preserving the source counter order).</li>
 * </ul>
 *
 * <p>Ash follows the native boiler remainder: a chanced ash/dark ash dust is inserted into the
 * one-slot ash handler. A full ash slot silently discards the remainder and burning continues,
 * which is the 1.9 behaviour.</p>
 */
@ParametersAreNonnullByDefault
public final class LeadCoalCombustorMachine extends MetaMachine implements IHeatHost, IMachineLife, IUIMachine {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            LeadCoalCombustorMachine.class, MetaMachine.MANAGED_FIELD_HOLDER);

    public static final long HEAT_CAPACITY = 2048L;
    public static final int MAX_TEMPERATURE = 673;
    public static final long HEAT_OUTPUT_LIMIT = 640L;
    /** Heat added by one 12-tick fuel step (V[ULV] * 12 in the source). */
    public static final int HEAT_PER_FUEL_STEP = 96;
    public static final int TEMPERATURE_PER_FUEL_STEP = 5;
    public static final int BASE_HEAT_OUTPUT = 80;
    public static final int MIN_OUTPUT_TEMPERATURE = 373;
    public static final int AMBIENT_TEMPERATURE = 293;
    public static final int COOLDOWN_INTERVAL = 45;
    public static final int COOLDOWN_RATE = 5;

    @Persisted
    @DescSynced
    public final NotifiableItemStackHandler importItems = new NotifiableItemStackHandler(this, 1, IO.IN, IO.IN)
            .setFilter(LeadCoalCombustorMachine::isAcceptedFuel);
    @Persisted
    @DescSynced
    public final NotifiableItemStackHandler exportItems = new NotifiableItemStackHandler(this, 1, IO.OUT, IO.OUT);
    @Persisted
    @DescSynced
    public final HeatContainer heatContainer;

    @Persisted
    @DescSynced
    private int fuelBurnTimeLeft;
    @Persisted
    @DescSynced
    private int fuelMaxBurnTime;
    @Persisted
    @DescSynced
    private int cooldownTicks;
    @Persisted
    @DescSynced
    private boolean burning;

    /** Runtime-only flag mirroring the legacy "stop burning after this tick" state. */
    private boolean pendingBurnStateUpdate;
    @Nullable
    private TickableSubscription tickSubscription;

    public LeadCoalCombustorMachine(IMachineBlockEntity holder) {
        super(holder);
        this.heatContainer = new HeatContainer(this, HEAT_CAPACITY, MAX_TEMPERATURE,
                0L, HEAT_OUTPUT_LIMIT, IO.OUT);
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

    //////////////////////////////////////
    // ***** Heat host ******//
    //////////////////////////////////////

    @Override
    public HeatContainer getHeatContainer() {
        return heatContainer;
    }

    @Override
    public boolean canInputHeat(@Nullable Direction side) {
        return false;
    }

    @Override
    public boolean canOutputHeat(@Nullable Direction side) {
        return side == Direction.UP;
    }

    //////////////////////////////////////
    // ***** Working ******//
    //////////////////////////////////////

    private void tick() {
        if (getLevel() == null || getLevel().isClientSide) return;

        int previousFuel = fuelBurnTimeLeft;
        int previousCooldown = cooldownTicks;
        updateTemperature();
        if (getOffsetTimer() % 10 == 0) {
            generateHeat();
        }

        if (fuelMaxBurnTime <= 0) {
            if (tryConsumeNewFuel() && fuelBurnTimeLeft > 0) {
                if (pendingBurnStateUpdate) {
                    pendingBurnStateUpdate = false;
                } else {
                    setBurning(true);
                }
            }
        }
        if (pendingBurnStateUpdate) {
            pendingBurnStateUpdate = false;
            setBurning(false);
        }
        if (previousFuel != fuelBurnTimeLeft || previousCooldown != cooldownTicks) {
            markDirty();
        }

        // Only this server tick pushes heat; the container enforces the 640 HU/t output limit and
        // the UP-only side view.
        HeatTransfer.tick(this);
    }

    /** Legacy temperature and burn-time law. */
    private void updateTemperature() {
        if (fuelMaxBurnTime > 0) {
            if (getOffsetTimer() % 12 == 0) {
                if (fuelBurnTimeLeft % 2 == 0 && heatContainer.getTemperature() < heatContainer.getMaxTemperature()) {
                    heatContainer.changeHeat(HEAT_PER_FUEL_STEP);
                    heatContainer.setTemperature(heatContainer.getTemperature() + TEMPERATURE_PER_FUEL_STEP);
                }
                fuelBurnTimeLeft--;
                if (fuelBurnTimeLeft <= 0) {
                    fuelMaxBurnTime = 0;
                    cooldownTicks = COOLDOWN_INTERVAL;
                    pendingBurnStateUpdate = true;
                }
            }
        } else if (cooldownTicks == 0) {
            if (heatContainer.getTemperature() > AMBIENT_TEMPERATURE) {
                heatContainer.setTemperature(heatContainer.getTemperature() - COOLDOWN_RATE);
                cooldownTicks = COOLDOWN_INTERVAL;
            }
        } else {
            cooldownTicks--;
        }
    }

    /** Legacy every-10-tick heat generation, active also while cooling. */
    private void generateHeat() {
        int temperature = heatContainer.getTemperature();
        if (temperature < MIN_OUTPUT_TEMPERATURE) return;
        int amount = (int) (BASE_HEAT_OUTPUT * (temperature / (heatContainer.getMaxTemperature() * 1.0)) / 2);
        if (amount > 0) {
            heatContainer.changeHeat(amount);
        }
    }

    private boolean tryConsumeNewFuel() {
        ItemStack fuel = importItems.getStackInSlot(0);
        if (fuel.isEmpty() || !isAcceptedFuel(fuel)) return false;
        int burnTime = ForgeHooks.getBurnTime(fuel, RecipeType.SMELTING);
        if (burnTime <= 0) return false;

        ItemStack consumed = importItems.extractItemInternal(0, 1, false);
        ItemStack remainder = SteamSolidBoilerMachine.getBurningFuelRemainder(consumed);
        if (!remainder.isEmpty()) {
            // A full ash slot silently drops the remainder; the source deliberately ignores that.
            exportItems.insertItemInternal(0, remainder, false);
        }
        fuelMaxBurnTime = burnTime;
        fuelBurnTimeLeft = burnTime;
        markDirty();
        return true;
    }

    private static boolean isAcceptedFuel(ItemStack stack) {
        if (stack.isEmpty()) return false;
        // Lava buckets and other fluid containers are burnable but were explicitly refused by 1.9.
        if (FluidUtil.getFluidHandler(stack).isPresent()) return false;
        return ForgeHooks.getBurnTime(stack, RecipeType.SMELTING) > 0;
    }

    private void setBurning(boolean burning) {
        if (this.burning == burning) return;
        this.burning = burning;
        markDirty();
    }

    //////////////////////////////////////
    // ***** Readouts ******//
    //////////////////////////////////////

    public int getFuelBurnTimeLeft() {
        return fuelBurnTimeLeft;
    }

    public int getFuelMaxBurnTime() {
        return fuelMaxBurnTime;
    }

    public int getCooldownTicks() {
        return cooldownTicks;
    }

    public boolean isBurning() {
        return burning;
    }

    public double getFuelLeftPercent() {
        return fuelMaxBurnTime <= 0 ? 0.0 : fuelBurnTimeLeft / (fuelMaxBurnTime * 1.0);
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
                        "stellar_quantum_steam.machine.coal_combustor_lead.heat",
                        heatContainer.getHeatStored(), heatContainer.getHeatCapacity()).getString()))
                .widget(new LabelWidget(8, 34, () -> Component.translatable(
                        "stellar_quantum_steam.machine.coal_combustor_lead.temperature",
                        heatContainer.getTemperature(), heatContainer.getMaxTemperature()).getString()))
                .widget(new LabelWidget(8, 46, () -> Component.translatable(
                        "stellar_quantum_steam.machine.coal_combustor_lead.burning",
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
