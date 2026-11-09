package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.IControllable;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.IExplosionMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.property.GTMachineModelProperties;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.lowdragmc.lowdraglib.gui.util.ClickData;
import com.lowdragmc.lowdraglib.gui.widget.ComponentPanelWidget;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import dev.stellarquantum.steam.heat.DelayedExplosionWarning;
import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.HeatMath;
import dev.stellarquantum.steam.heat.IHeatConsumer;
import dev.stellarquantum.steam.heat.SteamBoilerMath;
import net.minecraft.MethodsReturnNonnullByDefault;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.annotation.ParametersAreNonnullByDefault;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * GTSteam 1.9 heat steam boiler runtime.
 *
 * <p>This is the custom tick controller of the dynamic tank-wall boiler. It deliberately does
 * <strong>not</strong> use a GTM {@code RecipeLogic}: the definition only carries
 * {@code DUMMY_RECIPES}. The source work cycle is kept verbatim:</p>
 * <ul>
 *     <li>the internal boiler temperature starts at {@code 0 K}, not room temperature, and never
 *     costs HU to rise;</li>
 *     <li>a cycle starts only after one separate mB of boiler water has really been drained. That
 *     startup mB is not part of the 160 steam : 1 water ledger;</li>
 *     <li>the cycle latches {@code ratedSteam = steamPerTick(interiorVolume, bankT) * throttle /
 *     100} and then runs 100 working ticks. A later temperature or throttle change never changes
 *     the already latched paid cycle;</li>
 *     <li>while the cycle waits for HU or a source at least at 373 K it does not advance or warm;
 *     a working tick warms the internal temperature only when the bank has HU and the source is at
 *     least 373 K;</li>
 *     <li>idle or paused ticks cool by {@code (int) sqrt(interiorVolume)} K using the source's
 *     direct subtraction (including the source possibility of undershooting below 0 K);</li>
 *     <li>generation is fractional-HU exact: the shared {@link HeatBank} is drained for the true
 *     integer cost of the actual integer steam, and the remaining fraction is carried in
 *     {@code heatCredit} (units of 1/200 HU);</li>
 *     <li>the 160 steam : 1 water ledger is carried in {@code waterCredit} in plain steam units,
 *     with no legacy {@code * 1000} persistence bug;</li>
 *     <li>outputs are never gated. The full generated amount consumes HU and water; the legacy
 *     ordering fills steam exhaust first and then steam, and whatever the real output hatches do
 *     not accept is deliberately vented. This is the source boiler law and is intentionally
 *     different from the no-void law of the other thermal processing machines.</li>
 * </ul>
 *
 * <p>A dry tick follows the source order: the exact HU debit happens first, then the planned
 * water is checked against the real input hatches. A missing or short water selection starts the
 * 1.9 {@code explodeMultiblock} warning: the controller copies the parts registered at that
 * moment and gives the controller and every copied part its own independent 40 game-tick
 * countdown, each of which finally explodes with {@code (internalK / bankT) * 8}. The countdowns
 * are owned and ticked by their own machine, exactly like every other 1.9 block entity: a
 * controller removed during the warning cannot disarm a part that is still in the world, and a
 * warned machine whose block was replaced is invalid, so its old countdown cancels instead of
 * exploding the replacement block. There is no {@code bombFlag}: a reload never grants free dry
 * immunity, so the first real process-water shortfall after a reload starts a new warning.</p>
 *
 * <p><strong>Invalidation compatibility adaptation.</strong> GTM 7.5.3 re-checks structures
 * asynchronously, so a formed controller can receive {@link #onStructureInvalid()} during a
 * chunk unload/reload or a delayed re-check before the very same shell is formed again. The 1.12
 * source's {@code invalidateStructure()} reset the recipe logic (the paid 100-tick cycle started
 * over, which drains a second startup mB on a reload) and reset the throttle to 100. This port
 * deliberately keeps every persisted, player-paid value instead: dimensions, the internal
 * temperature, the latched {@code cycleProgress}/{@code ratedSteam}, both fractional credits, the
 * throttle, working enabled and the ledgers. Only runtime state that cannot outlive the shell is
 * dropped: the shared {@link HeatBank} (which holds the part-owned containers), the cached real
 * input/output tank references, the formed/active flags, the pattern caches and the transient
 * last-tick display counters. A paid cycle therefore resumes on reformation without another
 * startup mB, while a genuinely fresh controller still starts at progress 0 / rated 0. Dimensions
 * likewise persist, so a broken boiler keeps its remembered size in NBT while its UI reports
 * "not formed".</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
public final class HeatSteamBoilerMachine extends MultiblockControllerMachine
        implements IHeatConsumer, IDisplayUIMachine, IControllable, IExplosionMachine {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            HeatSteamBoilerMachine.class, MultiblockControllerMachine.MANAGED_FIELD_HOLDER);

    /** Source throttle step of the shared display controls. */
    public static final int THROTTLE_STEP = 5;

    // Persisted and synced runtime state. Every credit is stored unscaled in its own unit.
    @Persisted @DescSynced private int length;
    @Persisted @DescSynced private int width;
    @Persisted @DescSynced private int height;
    @Persisted @DescSynced private int boilerTemperature = SteamBoilerMath.INITIAL_INTERNAL_TEMPERATURE;
    @Persisted @DescSynced private int cycleProgress;
    @Persisted @DescSynced private int ratedSteam;
    @Persisted @DescSynced private int throttle = SteamBoilerMath.MAX_THROTTLE;
    @Persisted @DescSynced private int waterCredit;
    @Persisted @DescSynced private int heatCredit;
    @Persisted @DescSynced private boolean workingEnabled = true;
    @Persisted @DescSynced private boolean active;
    @Persisted @DescSynced private int lastTickSteamOutput;
    @Persisted @DescSynced private int lastTickVentedSteam;

    // Optional independent ledgers; useful for tests and for a player-readable total.
    @Persisted @DescSynced private long startedCycles;
    @Persisted @DescSynced private long totalStartupWater;
    @Persisted @DescSynced private long totalSteamGenerated;
    @Persisted @DescSynced private long totalSteamStored;
    @Persisted @DescSynced private long totalSteamVented;
    @Persisted @DescSynced private long totalProcessWater;
    @Persisted @DescSynced private long totalHeatConsumed;

    // Client-visible mirrors of the part-owned shared bank, so a tracking client sees real values
    // even before its part attachments are populated.
    @DescSynced private long syncedHeatStored;
    @DescSynced private long syncedHeatCapacity;
    @DescSynced private int syncedTemperature = HeatMath.ROOM_TEMPERATURE;
    @DescSynced private int syncedMaxTemperature = HeatMath.ROOM_TEMPERATURE;

    private HeatBank heatBank = HeatBank.empty();
    private final List<NotifiableFluidTank> inputTanks = new ArrayList<>();
    private final List<NotifiableFluidTank> outputTanks = new ArrayList<>();
    @Nullable private TickableSubscription tickSubscription;
    @Nullable private BlockPattern cachedPattern;
    @Nullable private HeatSteamBoilerStructure.Dimensions cachedDimensions;

    // Runtime-only 1.9 overload warnings. This mirrors MultiblockControllerBase.explodeMultiblock:
    // the controller copies every registered part and each target then owns its own countdown
    // through DelayedExplosionWarning.start(float). A part subscription therefore survives a
    // controller that is removed mid-countdown, while a warned machine whose block was replaced
    // becomes invalid and cancels on its own identity check. The map is only the lookup cache for
    // the public audit getters; it owns no subscription and is dropped on controller unload.
    private final DelayedExplosionWarning dryWarning;
    private final Map<MetaMachine, DelayedExplosionWarning> partDryWarnings = new IdentityHashMap<>();

    public HeatSteamBoilerMachine(IMachineBlockEntity holder) {
        super(holder);
        this.dryWarning = new DelayedExplosionWarning(this);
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
        // The 1.9 warning countdowns were runtime-only. A load gives this controller a fresh tick
        // schedule, so the controller's own stale countdown must not survive it. The parts own
        // their independent subscriptions; this controller load must never cancel one of them,
        // because a part can be exactly the target whose warning is still valid.
        this.dryWarning.cancel();
        this.partDryWarnings.clear();
        // New-save fields are already sane; clamp hand-edited or downgraded saves to the exact
        // persisted ranges. Never reset the internal temperature or the cycle progress on load.
        this.waterCredit = Math.floorMod(waterCredit, SteamBoilerMath.STEAM_PER_WATER);
        this.heatCredit = Math.floorMod(heatCredit, 200);
        this.throttle = Mth.clamp(throttle, SteamBoilerMath.MIN_THROTTLE,
                SteamBoilerMath.MAX_THROTTLE);
        // Activity is derived; a reload never keeps a stale active flag for an unformed
        // controller. An in-progress persisted cycle becomes active again on formation.
        this.active = workingEnabled && cycleProgress > 0 && isFormed();
        tickSubscription = subscribeServerTick(tickSubscription, this::tick);
        updateRenderStatus();
        markDirty();
    }

    @Override
    public void onUnload() {
        // 1.9 explodeMultiblock() removed the parts from the controller but each part kept its own
        // doExplosion countdown. The controller leaving the world therefore ends only its own
        // countdown; the warned parts that are still in the world must finish their own countdown.
        // Dropping the audit cache is safe precisely because the cache owns no subscription.
        this.dryWarning.cancel();
        this.partDryWarnings.clear();
        unsubscribe(tickSubscription);
        tickSubscription = null;
        super.onUnload();
    }

    //////////////////////////////////////
    // ***** Structure ******//
    //////////////////////////////////////

    @Override
    public @NotNull BlockPattern getPattern() {
        HeatSteamBoilerStructure.Dimensions detected = HeatSteamBoilerStructure.detect(this);
        synchronized (this) {
            if (detected == null) {
                cachedPattern = null;
                cachedDimensions = null;
                return HeatSteamBoilerStructure.impossiblePattern(getDefinition());
            }
            if (cachedPattern == null || !detected.equals(cachedDimensions)) {
                cachedPattern = HeatSteamBoilerStructure.pattern(getDefinition(), detected);
                cachedDimensions = detected;
            }
            return cachedPattern;
        }
    }

    @Override
    public void onStructureFormed() {
        // Detect the typed shell before asking GTM to mark the controller formed, exactly like the
        // other dynamic-geometry controllers.
        HeatSteamBoilerStructure.Dimensions detected = HeatSteamBoilerStructure.detect(this);
        if (detected == null) {
            onStructureInvalid();
            return;
        }
        this.length = detected.length();
        this.width = detected.width();
        this.height = detected.height();
        super.onStructureFormed();

        this.heatBank = HeatFurnaceMachine.collectHeatBank(this);
        collectFluidTanks();
        this.waterCredit = Math.floorMod(waterCredit, SteamBoilerMath.STEAM_PER_WATER);
        this.heatCredit = Math.floorMod(heatCredit, 200);
        this.throttle = Mth.clamp(throttle, SteamBoilerMath.MIN_THROTTLE,
                SteamBoilerMath.MAX_THROTTLE);
        // An in-progress paid cycle resumes here after an asynchronous re-check or a save/reload;
        // onStructureInvalid() intentionally keeps cycleProgress/ratedSteam.
        this.active = workingEnabled && cycleProgress > 0;
        refreshSyncedHeat();
        updateRenderStatus();
        markDirty();
    }

    @Override
    public void onStructureInvalid() {
        super.onStructureInvalid();
        // Compatibility adaptation: only state that cannot outlive the shell is dropped. An
        // asynchronous GTM re-check, a chunk unload/reload or a break/rebuild must not reset the
        // already paid cycle (cycleProgress/ratedSteam) or any other persisted value, otherwise a
        // reloaded boiler would drain a second 1 mB startup water. The latched cycle resumes in
        // onStructureFormed() and the next working tick continues it from the saved progress.
        // The last-tick display counters are transient observability, not paid state.
        this.heatBank = HeatBank.empty();
        this.inputTanks.clear();
        this.outputTanks.clear();
        this.lastTickSteamOutput = 0;
        this.lastTickVentedSteam = 0;
        this.active = false;
        this.cachedPattern = null;
        this.cachedDimensions = null;
        refreshSyncedHeat();
        updateRenderStatus();
        markDirty();
    }

    private void collectFluidTanks() {
        inputTanks.clear();
        outputTanks.clear();
        for (IMultiPart part : getParts()) {
            if (part instanceof FluidHatchPartMachine hatch) {
                if (hatch.tank.getHandlerIO().support(IO.IN)) inputTanks.add(hatch.tank);
                if (hatch.tank.getHandlerIO().support(IO.OUT)) outputTanks.add(hatch.tank);
            }
        }
    }

    //////////////////////////////////////
    // ***** Custom work tick ******//
    //////////////////////////////////////

    private void tick() {
        Level level = getLevel();
        if (level == null || level.isClientSide) return;
        // The source stops producing as soon as the dry warning starts: the parts are already
        // doomed and every further paid tick would only burn HU/water for 40 more ticks. The
        // controller keeps only its own countdown here; every target (the controller included)
        // explodes from its own independent subscription. The persisted cycle stays intact so a
        // save/reload does not turn the warning into a free pass (the next real dry tick after a
        // reload starts a new warning).
        if (dryWarning.isWarningActive()) {
            if (!isInValid()) {
                updateRenderStatus();
            }
            return;
        }
        if (!isFormed()) {
            if (active) {
                active = false;
                markDirty();
            }
            updateRenderStatus();
            return;
        }

        boolean changed = false;

        // Source order: the recipe-logic update cools first when it is not active (paused, or no
        // cycle is running), then it either advances the cycle or tries to start a new one.
        if (!workingEnabled || cycleProgress <= 0) {
            if (boilerTemperature > 0) {
                // Direct source subtraction: a large interior may legitimately undershoot 0 K.
                boilerTemperature -= SteamBoilerMath.heatReduction(getInteriorVolume());
                changed = true;
            }
            if (lastTickSteamOutput != 0 || lastTickVentedSteam != 0) {
                lastTickSteamOutput = 0;
                lastTickVentedSteam = 0;
                changed = true;
            }
            if (active) {
                active = false;
                changed = true;
            }
        }

        if (workingEnabled) {
            if (cycleProgress > 0) {
                changed |= updateRecipeProgress();
            } else {
                changed |= tryStartCycle();
            }
        }

        changed |= refreshSyncedHeat();
        if (changed) markDirty();
        updateRenderStatus();
    }

    /**
     * Source new-cycle search: drain exactly one mB of boiler water first. If no water is present
     * the controller simply waits (no explosion and no cycle). The startup mB is deliberately not
     * added to the 160:1 water ledger.
     */
    private boolean tryStartCycle() {
        FluidStack startup = selectBoilerFluid(1, FluidAction.EXECUTE);
        if (startup.isEmpty() || startup.getAmount() < 1) return false;

        this.totalStartupWater += 1L;
        this.startedCycles += 1L;
        this.cycleProgress = 1;
        int bankTemperature = getHeatBank().getTemperature();
        this.ratedSteam = (int) (SteamBoilerMath.steamPerTick(getInteriorVolume(), bankTemperature) *
                throttle / 100.0);
        this.active = true;
        return true;
    }

    /**
     * One working tick. The source returns early (no warming, no progress) while the bank has no
     * HU or the source is below boiling, so a started cycle can wait at progress 1 indefinitely.
     */
    private boolean updateRecipeProgress() {
        boolean changed = false;
        HeatBank bank = getHeatBank();
        long bankStored = bank.getHeatStored();
        int bankTemperature = bank.getTemperature();
        if (bankStored <= 0L || bankTemperature < SteamBoilerMath.BOILING_POINT) return false;

        int theoreticalSteam = 0;
        if (boilerTemperature > SteamBoilerMath.BOILING_POINT) {
            theoreticalSteam = safeInt((long) ratedSteam * boilerTemperature / bankTemperature);
        }

        int generatedSteam = 0;
        if (theoreticalSteam > 0) {
            SteamBoilerMath.HeatUse heatUse = SteamBoilerMath.planHeat(theoreticalSteam,
                    boilerTemperature, bankStored, heatCredit);
            if (heatUse.steam() > 0) {
                boolean drained = heatUse.heatCharge() <= 0L ||
                        bank.drain(heatUse.heatCharge(), false);
                if (drained) {
                    if (heatUse.heatCharge() > 0L) {
                        this.totalHeatConsumed += heatUse.heatCharge();
                    }
                    this.heatCredit = heatUse.heatCredit();
                    generatedSteam = heatUse.steam();
                    changed = true;
                }
            }
        }

        if (generatedSteam > 0) {
            SteamBoilerMath.WaterUse waterUse = SteamBoilerMath.planWater(generatedSteam,
                    waterCredit);

            // Pre-simulate the exact source selection (water first, then distilled water) so a
            // short or missing amount can never create a negative/corrupt drain request. A partial
            // water drain is still a dry failure even when distilled water is also present; the
            // source does not invent a mixed-water recipe.
            if (waterUse.amount() > 0) {
                FluidStack probe = selectBoilerFluid(waterUse.amount(), FluidAction.SIMULATE);
                if (probe.isEmpty() || probe.getAmount() < waterUse.amount()) {
                    return explodeDry(bankTemperature);
                }
                FluidStack drained = drainFromTanks(copyWithAmount(probe, waterUse.amount()),
                        FluidAction.EXECUTE);
                if (drained.getAmount() < waterUse.amount()) {
                    // The pre-simulation should make this unreachable; keep the native dry
                    // explosion if another handler changes the tanks between the two calls.
                    return explodeDry(bankTemperature);
                }
                this.totalProcessWater += waterUse.amount();
            }
            this.waterCredit = waterUse.newExcess();

            SteamBoilerMath.SteamSplit split = SteamBoilerMath.splitSteam(generatedSteam,
                    boilerTemperature);
            // Legacy order: steam exhaust first, then ordinary steam, across the real output
            // hatches. Unaccepted fluid is deliberately vented.
            int acceptedExhaust = fillOutput(steamExhaustFluid(), split.exhaust());
            int acceptedSteam = fillOutput(GTMaterials.Steam.getFluid(), split.steam());
            int accepted = acceptedExhaust + acceptedSteam;
            int vented = generatedSteam - accepted;

            this.totalSteamGenerated += generatedSteam;
            this.totalSteamStored += accepted;
            this.totalSteamVented += vented;
            this.lastTickSteamOutput = generatedSteam;
            this.lastTickVentedSteam = vented;
            changed = true;
        } else if (lastTickSteamOutput != 0 || lastTickVentedSteam != 0) {
            this.lastTickSteamOutput = 0;
            this.lastTickVentedSteam = 0;
            changed = true;
        }

        // Source warming: no HU cost, only while the source is hotter, capped by the hottest
        // attached hatch maximum temperature.
        if (boilerTemperature < bankTemperature) {
            int maxTemperature = maxHatchTemperature();
            if (maxTemperature > 0) {
                int warmed = Math.min(boilerTemperature + SteamBoilerMath.heatIncrement(
                        boilerTemperature, bankTemperature, getInteriorVolume()), maxTemperature);
                if (warmed != boilerTemperature) {
                    boilerTemperature = warmed;
                    changed = true;
                }
            }
        }

        if (++cycleProgress > SteamBoilerMath.CYCLE_TICKS) {
            this.cycleProgress = 0;
            this.ratedSteam = 0;
            this.active = false;
        } else {
            this.active = true;
        }
        return true;
    }

    /**
     * 1.9 dry-controller warning. {@code explodeMultiblock} copied every registered part, called
     * {@code removeFromMultiBlock} and {@code doExplosion} on each part and then {@code doExplosion}
     * on the controller, i.e. a separate 40-tick warning per machine. This port keeps that
     * per-machine behaviour and uses {@link DelayedExplosionWarning#start(float)}, so every target
     * owns and ticks its own countdown instead of being advanced by this controller.
     *
     * <p>There is intentionally no {@code bombFlag}: a reload is exactly as dry as a fresh tick and
     * the first real process-water shortfall after the reload must start the warning again.</p>
     */
    private boolean explodeDry(int bankTemperature) {
        this.lastTickSteamOutput = 0;
        this.lastTickVentedSteam = 0;
        this.active = false;
        float strength = (boilerTemperature / (float) bankTemperature) * 8.0F;
        startDryWarnings(strength);
        return true;
    }

    private void startDryWarnings(float strength) {
        // Re-entrancy guard: a second dry path in the same tick, or a further dry tick during the
        // countdown, must never schedule a second countdown on the same targets. start(float) is
        // also idempotent per target, but this keeps the controller from even walking the parts.
        if (dryWarning.isWarningActive()) return;

        for (IMultiPart part : new ArrayList<>(getParts())) {
            MetaMachine partMachine = part.self();
            if (partMachine == null || partMachine == this) continue;
            // 1.9: every part copied out of the controller got its own doExplosion and therefore
            // its own independent 40-tick countdown. start() subscribes that countdown on the part
            // itself, so removing the controller mid-countdown cannot disarm it, and replacing the
            // part block invalidates the warned machine identity, which cancels the old countdown
            // instead of exploding the replacement.
            partDryWarnings.computeIfAbsent(partMachine, DelayedExplosionWarning::new)
                    .start(strength);
        }
        // The source warned and exploded every part first and then the controller: the controller
        // is a separately subscribed target, never the ticker of the whole group.
        dryWarning.start(strength);
        markDirty();
    }

    /** Runtime-only controller dry-warning countdown, exposed for the GameTest audit. */
    public boolean isDryWarningActive() {
        return dryWarning.isWarningActive();
    }

    public int getDryWarningTicksRemaining() {
        return dryWarning.getRemainingTicks();
    }

    public long getDryWarningStartedGameTime() {
        return dryWarning.getStartedGameTime();
    }

    public float getDryWarningPower() {
        return dryWarning.getPower();
    }

    /** Runtime-only part countdown; {@code 0} when that part has no pending warning. */
    public int getPartDryWarningTicksRemaining(MetaMachine part) {
        DelayedExplosionWarning warning = partDryWarnings.get(part);
        // A part whose block identity is already gone (replaced or destroyed) must not keep an
        // audit countdown alive: its old warning cancels on the next identity check, but that
        // check may never run once the part's own tick subscription is unloaded.
        if (warning == null || part == null || part.isInValid()) return 0;
        return warning.getRemainingTicks();
    }

    /** Number of registered parts that currently have a pending dry warning. */
    public int getActivePartDryWarnings() {
        int active = 0;
        for (Map.Entry<MetaMachine, DelayedExplosionWarning> entry : partDryWarnings.entrySet()) {
            if (!entry.getKey().isInValid() && entry.getValue().isWarningActive()) active++;
        }
        return active;
    }

    private static int safeInt(long value) {
        return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, value));
    }

    //////////////////////////////////////
    // ***** Boiler fluids ******//
    //////////////////////////////////////

    /**
     * Source ordered selection: ordinary water first, distilled water second. GTCEu 7.5.3 no
     * longer exposes the 1.12 {@code ConfigHolder.machines.boilerFluids} list (the modern
     * {@code ConfigHolder.MachineConfigs} only has the small/large boiler numeric settings), so
     * there is no additional configured fluid list to append here.
     */
    @NotNull
    private FluidStack selectBoilerFluid(int amount, FluidAction action) {
        if (amount <= 0) return FluidStack.EMPTY;
        FluidStack water = drainFromTanks(new FluidStack(Fluids.WATER, amount), action);
        if (!water.isEmpty()) return water;
        return drainFromTanks(new FluidStack(GTMaterials.DistilledWater.getFluid(), amount), action);
    }

    @NotNull
    private FluidStack drainFromTanks(FluidStack request, FluidAction action) {
        if (request.isEmpty() || inputTanks.isEmpty()) return FluidStack.EMPTY;
        int remaining = request.getAmount();
        FluidStack result = null;
        int total = 0;
        for (NotifiableFluidTank tank : inputTanks) {
            if (remaining <= 0) break;
            FluidStack probe = copyWithAmount(request, remaining);
            FluidStack drained = tank.drainInternal(probe, action);
            if (drained.isEmpty()) continue;
            total += drained.getAmount();
            remaining -= drained.getAmount();
            if (result == null) result = drained.copy();
        }
        if (result == null) return FluidStack.EMPTY;
        result.setAmount(total);
        return result;
    }

    private static FluidStack copyWithAmount(FluidStack stack, int amount) {
        if (stack.isEmpty() || amount <= 0) return FluidStack.EMPTY;
        FluidStack copy = stack.copy();
        copy.setAmount(amount);
        return copy;
    }

    @Nullable
    private Fluid steamExhaustFluid() {
        return SteamThermalUtilityMaterials.STEAM_EXHAUST == null ? null :
                SteamThermalUtilityMaterials.STEAM_EXHAUST.getFluid();
    }

    /**
     * Fills the real output hatches and returns the actually accepted amount. A missing fluid or
     * a hatch filter simply accepts nothing; generation already happened and the rest is vented.
     */
    private int fillOutput(@Nullable Fluid fluid, int amount) {
        if (fluid == null || amount <= 0 || outputTanks.isEmpty()) return 0;
        int remaining = amount;
        int filled = 0;
        for (NotifiableFluidTank tank : outputTanks) {
            if (remaining <= 0) break;
            int accepted = tank.fillInternal(new FluidStack(fluid, remaining), FluidAction.EXECUTE);
            if (accepted <= 0) continue;
            filled += accepted;
            remaining -= accepted;
        }
        return filled;
    }

    //////////////////////////////////////
    // ***** Shared heat bank ******//
    //////////////////////////////////////

    @Override
    public @NotNull HeatBank getHeatBank() {
        return heatBank;
    }

    private int maxHatchTemperature() {
        int max = 0;
        for (HeatContainer container : heatBank.getContainers()) {
            max = Math.max(max, container.getMaxTemperature());
        }
        return max;
    }

    private boolean refreshSyncedHeat() {
        long stored = heatBank.getHeatStored();
        long capacity = heatBank.getHeatCapacity();
        int temperature = heatBank.getTemperature();
        int maxTemperature = maxHatchTemperature();
        boolean changed = stored != syncedHeatStored || capacity != syncedHeatCapacity ||
                temperature != syncedTemperature || maxTemperature != syncedMaxTemperature;
        syncedHeatStored = stored;
        syncedHeatCapacity = capacity;
        syncedTemperature = temperature;
        syncedMaxTemperature = maxTemperature;
        return changed;
    }

    //////////////////////////////////////
    // ***** Public test/client API ******//
    //////////////////////////////////////

    /**
     * Detected dimensions; persisted after invalidation and {@code null} for an invalid/empty size.
     *
     * <p>{@link HeatSteamBoilerStructure.Dimensions} requires an <em>odd</em> length (the controller
     * sits at its lateral centre), so an even or out-of-range length is rejected here with the same
     * convention. A proper 3/5/... boiler must never report a zero interior volume.</p>
     */
    @Nullable
    public HeatSteamBoilerStructure.Dimensions getDimensions() {
        if (length < HeatSteamBoilerStructure.MIN_SIZE || length > HeatSteamBoilerStructure.MAX_SIZE ||
                (length & 1) == 0 || width < HeatSteamBoilerStructure.MIN_SIZE ||
                width > HeatSteamBoilerStructure.MAX_SIZE ||
                height < HeatSteamBoilerStructure.MIN_SIZE ||
                height > HeatSteamBoilerStructure.MAX_SIZE) {
            return null;
        }
        return new HeatSteamBoilerStructure.Dimensions(length, width, height);
    }

    /** Source interior volume used by every steam/warming/cooling formula. */
    public int getInteriorVolume() {
        HeatSteamBoilerStructure.Dimensions dimensions = getDimensions();
        return dimensions == null ? 0 : dimensions.interiorCapacity();
    }

    /** Source {@code getCapacity()} alias for the same interior volume. */
    public int getCapacity() {
        return getInteriorVolume();
    }

    /** Internal boiler temperature in kelvin; starts at 0 on a fresh controller. */
    public int getBoilerTemperature() {
        return boilerTemperature;
    }

    public int getProgressTime() {
        return cycleProgress;
    }

    public int getMaxProgress() {
        return SteamBoilerMath.CYCLE_TICKS;
    }

    /** Throttle-adjusted steam latched at the start of the current paid cycle. */
    public int getRatedSteam() {
        return ratedSteam;
    }

    /** Total steam generated on the last working tick (including deliberately vented steam). */
    public int getLastTickSteamOutput() {
        return lastTickSteamOutput;
    }

    /** Steam plus exhaust that no real output hatch accepted on the last working tick. */
    public int getLastTickVentedSteam() {
        return lastTickVentedSteam;
    }

    /** Steam plus exhaust actually accepted by the real output hatches on the last working tick. */
    public int getLastTickStoredSteam() {
        return Math.max(0, lastTickSteamOutput - lastTickVentedSteam);
    }

    /** Water carry of the 160 steam : 1 water ledger, in plain steam units {@code 0..159}. */
    public int getWaterCredit() {
        return waterCredit;
    }

    /** Prepaid fractional HU in {@code 1/200} units, {@code 0..199}. */
    public int getHeatCredit() {
        return heatCredit;
    }

    /** Exact shared input-hatch HU. */
    public long getHeatStored() {
        Level level = getLevel();
        if (level != null && level.isClientSide) return syncedHeatStored;
        return heatBank.getHeatStored();
    }

    public long getHeatCapacity() {
        Level level = getLevel();
        if (level != null && level.isClientSide) return syncedHeatCapacity;
        return heatBank.getHeatCapacity();
    }

    /** Shared heat bank maximum current temperature (293 K when nothing is attached). */
    public int getTemperature() {
        Level level = getLevel();
        if (level != null && level.isClientSide) return syncedTemperature;
        return heatBank.getTemperature();
    }

    /** Maximum temperature across the real input hatches (293 K when no bank is attached). */
    public int getMaximumTemperature() {
        Level level = getLevel();
        int max = level != null && level.isClientSide ? syncedMaxTemperature :
                maxHatchTemperature();
        return max > 0 ? max : HeatMath.ROOM_TEMPERATURE;
    }

    public long getStartedCycles() {
        return startedCycles;
    }

    public long getTotalStartupWater() {
        return totalStartupWater;
    }

    public long getTotalSteamGenerated() {
        return totalSteamGenerated;
    }

    public long getTotalSteamStored() {
        return totalSteamStored;
    }

    public long getTotalSteamVented() {
        return totalSteamVented;
    }

    public long getTotalProcessWater() {
        return totalProcessWater;
    }

    public long getTotalHeatConsumed() {
        return totalHeatConsumed;
    }

    /** Formed, enabled and inside a started 100-tick cycle. */
    public boolean isActive() {
        return active;
    }

    //////////////////////////////////////
    // ***** Controls ******//
    //////////////////////////////////////

    @Override
    public boolean isWorkingEnabled() {
        return workingEnabled;
    }

    @Override
    public void setWorkingEnabled(boolean workingAllowed) {
        this.workingEnabled = workingAllowed;
        this.active = workingAllowed && cycleProgress > 0 && isFormed();
        markDirty();
        updateRenderStatus();
    }

    public int getThrottle() {
        return throttle;
    }

    /** Backend throttle setter; the current cycle keeps its latched {@link #getRatedSteam()}. */
    public void setThrottle(int amount) {
        this.throttle = Mth.clamp(amount, SteamBoilerMath.MIN_THROTTLE,
                SteamBoilerMath.MAX_THROTTLE);
        markDirty();
        updateRenderStatus();
    }

    private void updateRenderStatus() {
        var renderState = getRenderState();
        if (!renderState.hasProperty(GTMachineModelProperties.RECIPE_LOGIC_STATUS)) return;
        RecipeLogic.Status status = !isFormed() ? RecipeLogic.Status.IDLE :
                workingEnabled ? (isActive() ? RecipeLogic.Status.WORKING : RecipeLogic.Status.IDLE) :
                        RecipeLogic.Status.SUSPEND;
        if (renderState.getValue(GTMachineModelProperties.RECIPE_LOGIC_STATUS) != status) {
            setRenderState(renderState.setValue(GTMachineModelProperties.RECIPE_LOGIC_STATUS, status));
        }
    }

    //////////////////////////////////////
    // ***** Display ******//
    //////////////////////////////////////

    @Override
    public void addDisplayText(List<Component> textList) {
        IDisplayUIMachine.super.addDisplayText(textList);
        if (!isFormed()) {
            textList.add(Component.translatable(
                    "stellar_quantum_steam.machine.heat_steam_boiler.invalid"));
            return;
        }

        HeatSteamBoilerStructure.Dimensions dimensions = getDimensions();
        if (dimensions != null) {
            textList.add(Component.translatable(
                    "stellar_quantum_steam.machine.heat_steam_boiler.size",
                    dimensions.length(), dimensions.height(), dimensions.width()));
        }
        textList.add(Component.translatable(
                "stellar_quantum_steam.machine.heat_steam_boiler.boiler_temperature",
                boilerTemperature));
        textList.add(Component.translatable(
                "stellar_quantum_steam.machine.heat_steam_boiler.temperature",
                getTemperature(), getMaximumTemperature()));
        textList.add(Component.translatable(
                "stellar_quantum_steam.machine.heat_steam_boiler.steam_output",
                lastTickSteamOutput));
        textList.add(Component.translatable(
                "stellar_quantum_steam.machine.heat_steam_boiler.stored",
                Math.max(0, lastTickSteamOutput - lastTickVentedSteam)));
        textList.add(Component.translatable(
                "stellar_quantum_steam.machine.heat_steam_boiler.vented",
                lastTickVentedSteam));
        textList.add(Component.translatable(
                "stellar_quantum_steam.machine.heat_steam_boiler.heat",
                getHeatStored(), getHeatCapacity()));
        textList.add(Component.translatable(
                "stellar_quantum_steam.machine.heat_steam_boiler.progress",
                cycleProgress, SteamBoilerMath.CYCLE_TICKS));
        textList.add(Component.translatable(
                "stellar_quantum_steam.machine.heat_steam_boiler.throttle", throttle));
        textList.add(Component.translatable(
                "stellar_quantum_steam.machine.heat_steam_boiler.water",
                waterAmount(), waterCapacity()));

        MutableComponent throttleButtons = Component.translatable(
                "stellar_quantum_steam.machine.heat_steam_boiler.throttle_modify");
        throttleButtons.append(" ");
        throttleButtons.append(ComponentPanelWidget.withButton(
                Component.literal("[-]"), "throttle_down"));
        throttleButtons.append(" ");
        throttleButtons.append(ComponentPanelWidget.withButton(
                Component.literal("[+]"), "throttle_up"));
        textList.add(throttleButtons);
        textList.add(ComponentPanelWidget.withButton(
                Component.translatable(workingEnabled
                        ? "stellar_quantum_steam.machine.heat_steam_boiler.enabled"
                        : "stellar_quantum_steam.machine.heat_steam_boiler.disabled"),
                "toggle_working"));
    }

    private int waterAmount() {
        int amount = 0;
        for (NotifiableFluidTank tank : inputTanks) {
            FluidStack fluid = tank.getFluidInTank(0);
            if (!fluid.isEmpty() && (fluid.getFluid() == Fluids.WATER ||
                    fluid.getFluid() == GTMaterials.DistilledWater.getFluid())) {
                amount += fluid.getAmount();
            }
        }
        return amount;
    }

    private int waterCapacity() {
        int capacity = 0;
        for (NotifiableFluidTank tank : inputTanks) capacity += tank.getTankCapacity(0);
        return capacity;
    }

    @Override
    public void handleDisplayClick(String componentData, ClickData clickData) {
        if (clickData.isRemote) return;
        switch (componentData) {
            case "throttle_down" -> setThrottle(throttle - THROTTLE_STEP);
            case "throttle_up" -> setThrottle(throttle + THROTTLE_STEP);
            case "toggle_working" -> setWorkingEnabled(!workingEnabled);
            default -> {
            }
        }
    }
}
