package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.IUIMachine;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.HeatTransfer;
import dev.stellarquantum.steam.heat.IHeatHost;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import javax.annotation.ParametersAreNonnullByDefault;

/**
 * Shared server tick law of every GTSteam 1.9 combustor.
 *
 * <p>The state machine, the {@link HeatContainer} and the exact legacy arithmetic live here; the
 * concrete sources only decide how a new fuel is obtained ({@link #tryConsumeNewFuel()}) and how
 * the machine is displayed. The tick order is the source one:</p>
 * <ol>
 *     <li>{@link #updateTemperature()} first, so the previous tick's fuel heats the store;</li>
 *     <li>{@link #generateHeat()} every ten offset ticks;</li>
 *     <li>{@link #serverTickExtra()} (the lava source fills its tank from a container here);</li>
 *     <li>fuel replenishment and the deferred burning-state update;</li>
 *     <li>{@link HeatTransfer#tick(IHeatHost)} pushes HU to neighbours.</li>
 * </ol>
 *
 * <p>The persisted field names are exactly the names the previous single-class lead combustor
 * used ({@code heatContainer}, {@code fuelBurnTimeLeft}, {@code fuelMaxBurnTime},
 * {@code cooldownTicks}, {@code burning}), so existing saves keep loading after the fields moved
 * into this abstract base.</p>
 *
 * <p>The warm-up is deliberately <b>not</b> clamped: the source only skips the increment when the
 * current temperature already reached the maximum, so an increment that would overshoot the
 * maximum is rejected by {@link HeatContainer#setTemperature(int)} (the legacy overheat path).
 * That is what makes ordinary Chrome plateau at 1468 K, dense Invar at 1253 K and dense Chrome at
 * 1443 K in the source.</p>
 */
@ParametersAreNonnullByDefault
public abstract class HeatSourceMachine extends MetaMachine implements IHeatHost, IUIMachine {

    protected static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            HeatSourceMachine.class, MetaMachine.MANAGED_FIELD_HOLDER);

    /** Heat is only produced at or above this temperature (100 degrees Celsius). */
    public static final int MIN_OUTPUT_TEMPERATURE = 373;
    /** Cold start temperature used by the source heat container. */
    public static final int AMBIENT_TEMPERATURE = 293;

    private final HeatSourceProfile profile;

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

    protected HeatSourceMachine(IMachineBlockEntity holder, HeatSourceProfile profile) {
        super(holder);
        this.profile = profile;
        this.heatContainer = new HeatContainer(this, profile.capacity(), profile.maxTemperature(),
                0L, profile.outputLimit(), IO.OUT);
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
        if (side == null) return false;
        if (getProfile().outputsUpwards()) return side == Direction.UP;
        return side == getFrontFacing().getOpposite();
    }

    //////////////////////////////////////
    // ***** Working ******//
    //////////////////////////////////////

    /** Source hook for per-tick fuel intake that is not the normal fuel consume step. */
    protected void serverTickExtra() {}

    /** Attempts to start burning one fresh fuel unit. Implemented per fuel family. */
    protected abstract void tryConsumeNewFuel();

    private void tick() {
        if (getLevel() == null || getLevel().isClientSide) return;

        int previousFuel = fuelBurnTimeLeft;
        int previousCooldown = cooldownTicks;
        updateTemperature();
        if (getOffsetTimer() % 10 == 0) {
            generateHeat();
        }
        serverTickExtra();

        if (fuelMaxBurnTime <= 0) {
            tryConsumeNewFuel();
            if (fuelBurnTimeLeft > 0) {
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

        // Only this server tick pushes heat; the container enforces the per-tier output limit and
        // the source's output side.
        HeatTransfer.tick(this);
    }

    /** Legacy temperature and burn-time law. */
    private void updateTemperature() {
        HeatSourceProfile profile = getProfile();
        if (fuelMaxBurnTime > 0) {
            if (getOffsetTimer() % 12 == 0) {
                if (fuelBurnTimeLeft % 2 == 0 && heatContainer.getTemperature() < heatContainer.getMaxTemperature()) {
                    heatContainer.changeHeat(profile.heatPerFuelStep());
                    heatContainer.setTemperature(heatContainer.getTemperature() + profile.temperaturePerFuelStep());
                }
                // Dense sources consume two burn ticks per heating step.
                fuelBurnTimeLeft -= profile.dense() ? 2 : 1;
                if (fuelBurnTimeLeft <= 0) {
                    fuelMaxBurnTime = 0;
                    cooldownTicks = profile.cooldownInterval();
                    pendingBurnStateUpdate = true;
                }
            }
        } else if (cooldownTicks == 0) {
            if (heatContainer.getTemperature() > AMBIENT_TEMPERATURE) {
                heatContainer.setTemperature(heatContainer.getTemperature() - profile.cooldownRate());
                cooldownTicks = profile.cooldownInterval();
            }
        } else {
            cooldownTicks--;
        }
    }

    /** Legacy every-ten-tick heat generation, active also while cooling. */
    private void generateHeat() {
        int amount = getTotalHeatOutput();
        if (amount > 0) {
            heatContainer.changeHeat(amount);
        }
    }

    /**
     * Heat produced by one generation step: {@code floor(base * T / maxT / 2)}, and zero below
     * 373 K.
     */
    public int getTotalHeatOutput() {
        int temperature = heatContainer.getTemperature();
        if (temperature < MIN_OUTPUT_TEMPERATURE) return 0;
        return (int) (getProfile().baseHeatOutput() * (temperature / (heatContainer.getMaxTemperature() * 1.0)) / 2);
    }

    /** Starts burning {@code burnTime} ticks of fuel, resetting the remaining burn time. */
    protected final void setFuelMaxBurnTime(int burnTime) {
        this.fuelMaxBurnTime = burnTime;
        this.fuelBurnTimeLeft = burnTime;
        if (getLevel() != null && !getLevel().isClientSide) {
            markDirty();
        }
    }

    /** Sets the synced burning flag; only an actual change dirties the machine. */
    protected final void setBurning(boolean burning) {
        if (this.burning == burning) return;
        this.burning = burning;
        if (getLevel() != null && !getLevel().isClientSide) {
            markDirty();
        }
    }

    //////////////////////////////////////
    // ***** Readouts ******//
    //////////////////////////////////////

    /** The immutable source parameter set of this machine. */
    public HeatSourceProfile getProfile() {
        return profile;
    }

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
    public abstract ModularUI createUI(Player player);
}
