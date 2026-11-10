package dev.stellarquantum.steam.heat;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableRecipeHandlerTrait;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.utils.GTUtil;

import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;

import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/**
 * The single HU/temperature store of a heat-bearing machine.
 *
 * <p>It is a {@link NotifiableRecipeHandlerTrait}. GTM's {@code MachineTrait} constructor adds
 * the trait to the owning machine, so constructing it in the machine constructor is enough for
 * recipe handling ({@link #getCapability()}) and for multiblock part handler lists. Do not
 * construct a second container for the same store.</p>
 *
 * <p>Two different kinds of change are intentionally separate:</p>
 * <ul>
 *   <li>{@link #changeHeat(long)} is internal generation / consumption (a combustor generating
 *       HU, a bank draining an input hatch, a recipe consuming HU). It is bounded only by the
 *       store capacity and ignores external input/output flow limits.</li>
 *   <li>{@link #receiveHeat(long, int, boolean)} and {@link #extractHeat(long, boolean)} are
 *       external transfers. They are bounded by the per-game-tick input/output quotas and by
 *       the capacity, and they conserve the exact accepted amount.</li>
 * </ul>
 *
 * <p>Quotas are reset by the world game-time epoch, lazily on the first operation that sees a
 * new epoch. They are runtime-only ({@code inputUsedThisTick}/{@code outputUsedThisTick} are not
 * persisted and not synced), so a machine tick order can never starve another machine.</p>
 *
 * <p>Overheat follows 1.9 exactly: a real receipt (never a simulation) above 1.2 times the
 * material maximum starts the shared {@link DelayedExplosionWarning} countdown instead of
 * exploding immediately. The warning and its final strength are runtime-only.</p>
 */
public class HeatContainer extends NotifiableRecipeHandlerTrait<Long> implements IHeatNode {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(HeatContainer.class,
            NotifiableRecipeHandlerTrait.MANAGED_FIELD_HOLDER);

    /** Sentinel used when no world is available; it is never a valid game time. */
    private static final long NO_WORLD = Long.MIN_VALUE;

    /** Upper bound of the persisted pipe-loss fraction; 10_000 would mean a 100 % loss. */
    public static final int MAX_LOSS_REMAINDER = 9_999;

    private final long capacity;
    private final int maxTemperature;
    private final long inputLimit;
    private final long outputLimit;
    private final IO recipeIO;

    @Persisted
    @DescSynced
    private long heatStored;

    @Persisted
    @DescSynced
    private int temperature = HeatMath.ROOM_TEMPERATURE;

    /**
     * Persisted pipe-loss fraction carried between sends, in 1/10_000 HU. It is deliberately
     * not synced: the value only affects the server-side transfer bookkeeping. A save written
     * before this field existed loads the field's zero default, which is the documented
     * start-from-zero-remainder behaviour.
     */
    @Persisted
    private int remainder;

    // Runtime-only quotas. These must never be persisted or synced.
    private long quotaEpoch = NO_WORLD;
    private long inputUsedThisTick;
    private long outputUsedThisTick;

    // Runtime-only HU meter. lastMeterWindow is the fixed window of the last real change;
    // previous/current totals cover its predecessor and that window, respectively.
    private long lastMeterWindow = NO_WORLD;
    private long previousWindowIn;
    private long previousWindowOut;
    private long currentWindowIn;
    private long currentWindowOut;

    // Runtime-only 1.9 overload countdown. The source never persisted its warning state either.
    private final DelayedExplosionWarning overheatWarning;

    public HeatContainer(MetaMachine owner, long capacity, int maxTemperature, long inputLimit, long outputLimit,
                         IO recipeIO) {
        super(owner);
        this.capacity = Math.max(0L, capacity);
        this.maxTemperature = Math.max(0, maxTemperature);
        this.inputLimit = Math.max(0L, inputLimit);
        this.outputLimit = Math.max(0L, outputLimit);
        this.recipeIO = recipeIO == null ? IO.NONE : recipeIO;
        this.temperature = (int) HeatMath.clamp(HeatMath.ROOM_TEMPERATURE, 0, this.maxTemperature);
        this.overheatWarning = new DelayedExplosionWarning(owner);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    //////////////////////////////////////////////////////////////////////
    // Lifecycle / persistence sanitizing
    //////////////////////////////////////////////////////////////////////

    /**
     * Managed-field deserialization writes the raw NBT values straight into the fields, so a
     * hand-edited, downgraded or capacity-changed save can contain out-of-range quantities.
     * Normalize once after the owning machine has loaded.
     */
    @Override
    public void onMachineLoad() {
        super.onMachineLoad();
        this.heatStored = getHeatStored();
        this.temperature = getTemperature();
        this.remainder = Math.max(0, Math.min(MAX_LOSS_REMAINDER, this.remainder));
        this.quotaEpoch = NO_WORLD;
        this.inputUsedThisTick = 0L;
        this.outputUsedThisTick = 0L;
        this.lastMeterWindow = NO_WORLD;
        this.previousWindowIn = 0L;
        this.previousWindowOut = 0L;
        this.currentWindowIn = 0L;
        this.currentWindowOut = 0L;
        // The 1.9 overload countdown was runtime-only; a reload starts like a fresh load.
        this.overheatWarning.cancel();
    }

    @Override
    public void onMachineUnLoad() {
        this.overheatWarning.cancel();
        super.onMachineUnLoad();
    }

    //////////////////////////////////////////////////////////////////////
    // IHeatNode
    //////////////////////////////////////////////////////////////////////

    @Override
    public long getHeatStored() {
        return HeatMath.clampHeat(heatStored, capacity);
    }

    @Override
    public long getHeatCapacity() {
        return capacity;
    }

    @Override
    public int getTemperature() {
        return (int) HeatMath.clamp(temperature, 0, maxTemperature);
    }

    @Override
    public int getMaxTemperature() {
        return maxTemperature;
    }

    @Override
    public long getMaxInputHeatFlow() {
        return inputLimit;
    }

    @Override
    public long getMaxOutputHeatFlow() {
        return outputLimit;
    }

    @Override
    public long receiveHeat(long amount, int sourceTemperature, boolean simulate) {
        if (amount <= 0L || capacity <= 0L || inputLimit <= 0L) return 0L;

        long stored = getHeatStored();
        long space = capacity - stored;
        if (space <= 0L) return 0L;

        long accepted = HeatMath.minNonNegative(amount, space, availableInputQuota(simulate));
        if (accepted <= 0L) return 0L;
        if (simulate) return accepted;

        // The actual transfer re-reads the quota after the lazy epoch reset, so a simulated
        // prediction and the real receipt can never disagree about the reset itself.
        accepted = HeatMath.minNonNegative(amount, space, availableInputQuota(false));
        if (accepted <= 0L) return 0L;

        long newStored = stored + accepted; // no overflow: accepted <= capacity - stored
        this.heatStored = newStored;
        this.inputUsedThisTick = HeatMath.saturatedAdd(inputUsedThisTick, accepted);
        recordHeatChange(accepted);

        // Legacy 1.12 mixing semantics, including the double-counted accepted HU.
        int mixed = HeatMath.mixTemperature(newStored, getTemperature(), accepted, sourceTemperature);
        applyReceivedTemperature(mixed);

        markChanged();
        return accepted;
    }

    @Override
    public long extractHeat(long amount, boolean simulate) {
        if (amount <= 0L || capacity <= 0L || outputLimit <= 0L) return 0L;

        long stored = getHeatStored();
        long extracted = HeatMath.minNonNegative(amount, stored, availableOutputQuota(simulate));
        if (extracted <= 0L) return 0L;
        if (simulate) return extracted;

        extracted = HeatMath.minNonNegative(amount, stored, availableOutputQuota(false));
        if (extracted <= 0L) return 0L;

        this.heatStored = stored - extracted;
        this.outputUsedThisTick = HeatMath.saturatedAdd(outputUsedThisTick, extracted);
        recordHeatChange(-extracted);
        markChanged();
        return extracted;
    }

    //////////////////////////////////////////////////////////////////////
    // Internal HU changes and temperature
    //////////////////////////////////////////////////////////////////////

    /**
     * Unconstrained internal HU change (generation, cooling loss, recipe consumption, bank
     * pooling). Bounded only by the store capacity; external flow limits do not apply.
     *
     * @return the signed amount actually changed, 0 when the store is already at the bound
     */
    public long changeHeat(long delta) {
        return changeHeat(delta, false);
    }

    private long changeHeat(long delta, boolean refund) {
        long oldStored = getHeatStored();
        long newStored = HeatMath.boundedNewValue(oldStored, delta, capacity);
        long changed = newStored - oldStored;
        if (changed == 0L) return 0L;
        this.heatStored = newStored;
        if (refund) {
            long window = currentMeterWindow();
            if (window != NO_WORLD && lastMeterWindow == window) {
                this.currentWindowOut = Math.max(0L, this.currentWindowOut - changed);
            }
        } else {
            recordHeatChange(changed);
        }
        markChanged();
        return changed;
    }

    //////////////////////////////////////////////////////////////////////
    // HU rate meter
    //////////////////////////////////////////////////////////////////////

    private long currentMeterWindow() {
        MetaMachine owner = getMachine();
        Level level = owner == null ? null : owner.getLevel();
        if (level == null || level.isClientSide) return NO_WORLD;
        return Math.floorDiv(owner.getOffsetTimer(), 20L);
    }

    private void recordHeatChange(long changed) {
        long window = currentMeterWindow();
        if (window == NO_WORLD) return;
        if (window != lastMeterWindow) {
            boolean consecutive = window == lastMeterWindow + 1;
            previousWindowIn = consecutive ? currentWindowIn : 0L;
            previousWindowOut = consecutive ? currentWindowOut : 0L;
            currentWindowIn = 0L;
            currentWindowOut = 0L;
            lastMeterWindow = window;
        }
        if (changed > 0L) {
            currentWindowIn = HeatMath.saturatedAdd(currentWindowIn, changed);
        } else {
            currentWindowOut = HeatMath.saturatedAdd(currentWindowOut, -changed);
        }
    }

    private long meterValue(boolean input) {
        long window = currentMeterWindow();
        if (window == NO_WORLD) return 0L;
        if (window == lastMeterWindow) return input ? previousWindowIn : previousWindowOut;
        if (window == lastMeterWindow + 1) return input ? currentWindowIn : currentWindowOut;
        return 0L;
    }

    /**
     * HU received or generated in the last completed 20-tick window.
     * Zero during the first observed window and after a full idle window.
     */
    public long getHeatInputPerSec() {
        return meterValue(true);
    }

    /**
     * HU transferred or consumed in the last completed 20-tick window, after refunds.
     * Zero during the first observed window and after a full idle window.
     */
    public long getHeatOutputPerSec() {
        return meterValue(false);
    }

    //////////////////////////////////////////////////////////////////////
    // Pipe-loss remainder
    //////////////////////////////////////////////////////////////////////

    /** Current carried pipe-loss fraction in 1/10_000 HU, always inside {@code [0, 9_999]}. */
    public int getLossRemainder() {
        return Math.max(0, Math.min(MAX_LOSS_REMAINDER, remainder));
    }

    /**
     * Replaces the carried pipe-loss fraction after a committed pipe send.
     *
     * <p>The value is clamped to the representable range. A changed value dirties the owning
     * machine so the fraction survives a save/reload; the field is never synced to clients.</p>
     */
    public void setLossRemainder(int value) {
        int clamped = Math.max(0, Math.min(MAX_LOSS_REMAINDER, value));
        if (this.remainder == clamped) return;
        this.remainder = clamped;
        markChanged();
    }

    /**
     * Returns HU that was extracted for a pipe send whose receiver ultimately accepted less than
     * predicted. The matching output quota is returned as well when the refund happens in the
     * same game tick; the HU itself is never voided.
     *
     * @return the amount actually restored to the store
     */
    public long restoreExtractedHeat(long amount) {
        return restoreExtractedHeat(amount, true);
    }

    long restoreExtractedHeat(long amount, boolean restoreQuota) {
        if (amount <= 0L) return 0L;
        long restored = changeHeat(amount, true);
        if (restored <= 0L) return 0L;
        if (restoreQuota) {
            long epoch = currentEpoch();
            if (epoch == NO_WORLD || quotaEpoch == epoch) {
                this.outputUsedThisTick = Math.max(0L, this.outputUsedThisTick - restored);
            }
        }
        return restored;
    }

    /**
     * Sets the temperature directly. Used by machines whose temperature law is not driven by
     * heat transfer (the coal combustor's burn/cool cycle). Values above the material maximum
     * are not stored; the legacy overheat handling applies instead. Simulation never reaches
     * this method.
     */
    public void setTemperature(int kelvin) {
        if (kelvin > maxTemperature) {
            // Legacy: values above the material maximum are ignored and only overheat is handled.
            handleOverheat(kelvin);
            return;
        }
        int clamped = Math.max(0, kelvin);
        if (temperature == clamped) return;
        this.temperature = clamped;
        markChanged();
    }

    private void applyReceivedTemperature(int mixed) {
        if (mixed > maxTemperature) {
            handleOverheat(mixed);
            return;
        }
        if (temperature == mixed) return;
        this.temperature = mixed;
    }

    private void handleOverheat(int kelvin) {
        // 1.9 source threshold: only 20 % above the material maximum is fatal. Values between the
        // maximum and this limit are silently ignored (the temperature assignment is rejected), and
        // values at/above it start the source 40 game-tick warning.
        if (kelvin < maxTemperature * 1.2D) return;
        overheatWarning.start(explosionPowerFor(kelvin, maxTemperature));
    }

    /**
     * The source overheat strength: the excess over the material maximum, in whole 100 K steps, is
     * interpreted as a voltage and mapped through {@code GTUtility.getExplosionPower} (the current
     * GTM equivalent of {@code getTierByVoltage(voltage) + 1}). A LV hatch at 673 K receiving
     * 873 K therefore has a 200 K delta and explodes with strength 1, exactly like 1.9.
     */
    public static float explosionPowerFor(int kelvin, int maxTemperature) {
        int delta = (int) ((kelvin - maxTemperature) / 100.0F);
        return GTUtil.getExplosionPower(delta);
    }

    /** Runtime-only 1.9 overload warning state, exposed for the GameTest audit. */
    public boolean isOverheatWarningActive() {
        return overheatWarning.isWarningActive();
    }

    public int getOverheatWarningTicksRemaining() {
        return overheatWarning.getRemainingTicks();
    }

    public long getOverheatWarningStartedGameTime() {
        return overheatWarning.getStartedGameTime();
    }

    public float getOverheatWarningPower() {
        return overheatWarning.getPower();
    }

    //////////////////////////////////////////////////////////////////////
    // Per-game-tick quotas
    //////////////////////////////////////////////////////////////////////

    private long currentEpoch() {
        MetaMachine owner = getMachine();
        Level level = owner == null ? null : owner.getLevel();
        return level == null ? NO_WORLD : level.getGameTime();
    }

    /**
     * Read the remaining quota without mutating any counter. Simulation always observes a
     * fresh tick (or the current one), never performs the lazy reset itself.
     */
    private long availableInputQuota(boolean simulate) {
        long used = usedThisTick(true, simulate);
        return inputLimit - Math.min(used, inputLimit);
    }

    private long availableOutputQuota(boolean simulate) {
        long used = usedThisTick(false, simulate);
        return outputLimit - Math.min(used, outputLimit);
    }

    private long usedThisTick(boolean input, boolean simulate) {
        long epoch = currentEpoch();
        if (epoch == NO_WORLD) {
            // Without a world there is no tick; treat every real operation as a fresh tick.
            if (!simulate) resetQuota(NO_WORLD);
            return 0L;
        }
        if (simulate) {
            return quotaEpoch == epoch ? (input ? inputUsedThisTick : outputUsedThisTick) : 0L;
        }
        if (quotaEpoch != epoch) resetQuota(epoch);
        return input ? inputUsedThisTick : outputUsedThisTick;
    }

    private void resetQuota(long epoch) {
        this.quotaEpoch = epoch;
        this.inputUsedThisTick = 0L;
        this.outputUsedThisTick = 0L;
    }

    //////////////////////////////////////////////////////////////////////
    // Recipe handler
    //////////////////////////////////////////////////////////////////////

    @Override
    public IO getHandlerIO() {
        return recipeIO;
    }

    @Override
    public RecipeCapability<Long> getCapability() {
        return HeatRecipeCapability.CAP;
    }

    @Override
    public List<Object> getContents() {
        return List.<Object>of(getHeatStored());
    }

    @Override
    public double getTotalContentAmount() {
        return getHeatStored();
    }

    /**
     * Recipe HU handling uses the internal store, not the external output allowance: an input
     * hatch has {@code outputLimit = 0} because nothing may pull HU out of it, but the
     * multiblock recipe still has to consume HU from it.
     *
     * <p>Follows GTM's remaining-content protocol: this container satisfies as much of the left
     * HU list as it can and returns the rest for later handlers (two 5-HU nodes jointly serve a
     * 7-HU demand). GTM performs the overall simulation before execution, so a simulation that
     * reports the remaining list is exact even though this container does not mutate during
     * simulation. Malformed negative HU entries reject the whole list before any mutation.</p>
     */
    @Override
    public List<Long> handleRecipeInner(IO io, GTRecipe recipe, List<Long> left, boolean simulate) {
        if (io == null || left == null || left.isEmpty()) return left;
        if (!recipeIO.support(io)) return left;

        // Validate the whole list first: a negative entry must not be silently skipped and must
        // not cause a partial mutation of the other entries.
        for (Long value : left) {
            if (value != null && value < 0L) return left;
        }

        // For IO.IN this is the currently stored HU; for IO.OUT it is the remaining free space.
        long budget = io == IO.IN ? getHeatStored() : Math.max(0L, capacity - getHeatStored());
        long initialBudget = budget;
        List<Long> remaining = null;

        for (Long value : left) {
            if (value == null || value == 0L) continue;
            long handled = Math.min(value, budget);
            budget -= handled;
            long leftover = value - handled;
            if (leftover > 0L) {
                if (remaining == null) remaining = new ArrayList<>(left.size());
                remaining.add(leftover);
            }
        }

        long moved = initialBudget - budget;
        if (!simulate && moved > 0L) {
            changeHeat(io == IO.IN ? -moved : moved);
        }
        return remaining == null || remaining.isEmpty() ? null : remaining;
    }

    //////////////////////////////////////////////////////////////////////
    // Change notification
    //////////////////////////////////////////////////////////////////////

    private void markChanged() {
        MetaMachine owner = getMachine();
        if (owner != null) {
            Level level = owner.getLevel();
            if (level != null && !level.isClientSide) owner.markDirty();
        }
        notifyListeners();
    }

    @Override
    public String toString() {
        return "HeatContainer{stored=" + getHeatStored() + ", capacity=" + capacity + ", temperature=" +
                getTemperature() + ", maxTemperature=" + maxTemperature + ", inputLimit=" + inputLimit +
                ", outputLimit=" + outputLimit + ", recipeIO=" + recipeIO + '}';
    }
}
