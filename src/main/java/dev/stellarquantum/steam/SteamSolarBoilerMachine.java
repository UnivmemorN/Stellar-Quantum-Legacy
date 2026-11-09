package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.IControllable;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.IExplosionMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.lowdragmc.lowdraglib.gui.util.ClickData;
import com.lowdragmc.lowdraglib.gui.widget.ComponentPanelWidget;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import dev.stellarquantum.steam.heat.SteamBoilerMath;
import net.minecraft.ChatFormatting;
import net.minecraft.MethodsReturnNonnullByDefault;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import org.jetbrains.annotations.Nullable;

import javax.annotation.ParametersAreNonnullByDefault;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * GTSteam 1.9 solar steam boiler.
 *
 * <p>The structure is a flat, horizontal solar platform: a frame of ULV machine casing with fluid
 * hatches, filled with solar collector casings. Length and width both range from 3 to 15 and the
 * length must be odd so the controller can sit at the centre of the front edge.</p>
 *
 * <p>Working parameters (GTSteam 1.9):</p>
 * <ul>
 *     <li>heat ranges 0..10000, gains 5 per working tick and loses 2 per idle tick, so 2000 ticks
 *     from cold to full output;</li>
 *     <li>a paid cycle starts only on a tick that is daytime and not raining. At that instant the
 *     cycle latches {@code ratedSteam = steamPerTick() * throttle / 100} and drains one extra mB
 *     of boiler water (the startup water, which is not part of the 160:1 ledger);</li>
 *     <li>the cycle then runs exactly 100 working ticks. The weather or the throttle of a later
 *     tick never interrupts or re-rates the already paid cycle; the next cycle reads them
 *     again;</li>
 *     <li>each working tick generates {@code ratedSteam * heat / 10000} mB of steam, paid as 160
 *     mB of steam per 1 mB of water or distilled water. The 1.9 remainder algorithm is kept,
 *     executed by {@link SteamBoilerMath#planWater(int, int)};</li>
 *     <li>outputs are never gated: the whole generated amount consumes water and heat, and
 *     whatever the real output hatches do not accept is deliberately vented, exactly like the 1.9
 *     boiler.</li>
 * </ul>
 *
 * <p>Like the 1.9 recipe logic, a working tick that cannot drain its planned process water
 * explodes the multiblock immediately. Only a missing <em>startup</em> mB is waited for: such a
 * tick neither starts the next cycle nor explodes.</p>
 *
 * <p>Two reload hazards are handled explicitly. A multiblock that reports {@code isFormed()}
 * before its parts (and therefore the fluid hatch tanks) are re-attached pauses instead of
 * exploding on phantom dry water or venting phantom steam. And an old working save from before
 * the throttle latch has no {@code ratedSteam}; the rate is re-derived once from the real size
 * and the saved throttle, without charging the startup water a second time.</p>
 *
 * <p>Save compatibility (fbf2938): the old {@code waterCarry} field was the already-emitted but
 * unpaid steam remainder, while this version persists the prepaid remainder in {@code
 * waterCredit}. Process water is {@code waterConsumed - cyclesStarted}, because the one startup
 * mB of every started cycle is not part of the 160:1 ledger, so a fully settled ledger satisfies
 * {@code (waterConsumed - cyclesStarted) * 160 - steamProduced == waterCredit}; the identity only
 * fails while the legacy {@code waterCarry} debt is still outstanding. The old field is kept as a
 * one-time debt: it is priced into the next real steam batch through
 * {@link SteamBoilerMath#planWater(int, int)} and dropped once that batch has been paid. New
 * saves always keep {@code waterCarry} at 0.</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
public class SteamSolarBoilerMachine extends MultiblockControllerMachine
        implements IDisplayUIMachine, IExplosionMachine, IControllable {
    public static final int MIN_SIZE = 3;
    public static final int MAX_SIZE = 15;
    public static final int STEAM_PER_BLOCK = 10;
    public static final int HEAT_MAXIMUM = 10_000;
    public static final int HEAT_INCREMENT = 5;
    public static final int HEAT_REDUCTION = 2;
    public static final int STEAM_PER_WATER = 160;
    public static final int CYCLE_TICKS = 100;
    public static final int MIN_THROTTLE = 20;
    public static final int MAX_THROTTLE = 100;
    public static final int THROTTLE_STEP = 5;

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            SteamSolarBoilerMachine.class, MultiblockControllerMachine.MANAGED_FIELD_HOLDER);
    private static final RelativeDirection[] STRUCTURE_DIR = {
            RelativeDirection.LEFT, RelativeDirection.UP, RelativeDirection.FRONT
    };

    @Persisted @DescSynced private int heat;
    /** 0 = no paid cycle, 1..100 = working tick of the current cycle. Persist key is "progress". */
    @Persisted @DescSynced private int progress;
    /** Throttle-adjusted steam per tick latched when the current cycle started. */
    @Persisted @DescSynced private int ratedSteam;
    /**
     * Legacy fbf2938 debt: steam that was already emitted but not yet paid for, in plain 0..159
     * steam units. It is priced into the next real steam batch and then cleared; a save written
     * by this version always keeps it at 0.
     */
    @Persisted @DescSynced private int waterCarry;
    /**
     * Prepaid remainder of the 160 steam : 1 water ledger, in plain 0..159 steam units. Process
     * water is {@code waterConsumed - cyclesStarted}, so a settled ledger satisfies
     * {@code (waterConsumed - cyclesStarted) * 160 - steamProduced == waterCredit}; while the
     * legacy {@code waterCarry} debt is still outstanding that identity does not hold yet.
     */
    @Persisted @DescSynced private int waterCredit;
    @Persisted @DescSynced private int throttle = MAX_THROTTLE;
    @Persisted @DescSynced private boolean workingEnabled = true;
    @Persisted @DescSynced private long steamProduced;
    @Persisted @DescSynced private long steamVented;
    /** All boiler water taken, including the one startup mB of every started cycle. */
    @Persisted @DescSynced private long waterConsumed;
    @Persisted @DescSynced private int cyclesStarted;
    @Persisted @DescSynced private int lastTickSteam;
    @Persisted @DescSynced private int lastTickVentedSteam;
    @Persisted @DescSynced private int length;
    @Persisted @DescSynced private int width;

    private final List<NotifiableFluidTank> inputTanks = new ArrayList<>();
    private final List<NotifiableFluidTank> outputTanks = new ArrayList<>();
    @Nullable private TickableSubscription tickSubscription;
    @Nullable private BlockPattern cachedPattern;
    private int cachedLength;
    private int cachedWidth;

    public SteamSolarBoilerMachine(IMachineBlockEntity holder) {
        super(holder);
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
        clampPersistedState();
        // Last-tick readouts are display-only, never paid state.
        lastTickSteam = 0;
        lastTickVentedSteam = 0;
        tickSubscription = subscribeServerTick(tickSubscription, this::tick);
        markDirty();
    }

    @Override
    public void onUnload() {
        unsubscribe(tickSubscription);
        tickSubscription = null;
        super.onUnload();
    }

    @Override
    public void onStructureFormed() {
        super.onStructureFormed();
        Extent extent = scanExtent();
        if (extent == null) {
            onStructureInvalid();
            return;
        }
        this.length = extent.length;
        this.width = extent.width;
        collectFluidTanks();
        clampPersistedState();
        recoverRatedSteam();
        markDirty();
    }

    @Override
    public void onStructureInvalid() {
        super.onStructureInvalid();
        this.inputTanks.clear();
        this.outputTanks.clear();
        this.lastTickSteam = 0;
        this.lastTickVentedSteam = 0;
        // The paid cycle, the latched rate, the carry and the ledgers are player-paid state. GTM
        // re-checks structures asynchronously and chunks unload, so dropping them here would
        // either refund or re-charge the startup mB on every reload. Only the real tank
        // references and the transient display readouts cannot outlive the shell.
        markDirty();
    }

    /**
     * Clamps hand-edited or downgraded persisted values without reinterpreting them. The legacy
     * debt and the prepaid remainder both stay in plain steam units; neither is ever multiplied
     * on the way in or out.
     */
    private void clampPersistedState() {
        this.heat = Mth.clamp(heat, 0, HEAT_MAXIMUM);
        this.progress = Mth.clamp(progress, 0, CYCLE_TICKS);
        this.throttle = Mth.clamp(throttle, MIN_THROTTLE, MAX_THROTTLE);
        this.waterCarry = Math.floorMod(waterCarry, STEAM_PER_WATER);
        this.waterCredit = Math.floorMod(waterCredit, STEAM_PER_WATER);
        this.ratedSteam = Math.max(0, ratedSteam);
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

    /**
     * An old working save predates {@link #ratedSteam}. Once the real fluid hatches are hooked up
     * again, re-derive the rate exactly once from the size the structure really has and the saved
     * throttle. This never starts a cycle, so no startup water is charged a second time.
     */
    private boolean recoverRatedSteam() {
        if (progress <= 0 || ratedSteam > 0) return false;
        this.ratedSteam = (int) (steamPerTick() * throttle / 100.0);
        return true;
    }

    //////////////////////////////////////
    // ***** Structure ******//
    //////////////////////////////////////

    /**
     * {@inheritDoc}
     *
     * <p>The extent is re-read from the world so a boiler can change size while it is unformed and
     * after a wall is broken. A one-cell impossible pattern is returned when the current shell is
     * not a legal size, which makes the next check fail instead of matching a stale pattern.</p>
     */
    @Override
    public BlockPattern getPattern() {
        Extent extent = scanExtent();
        if (extent == null) return impossiblePattern();
        synchronized (this) {
            if (cachedPattern == null || cachedLength != extent.length || cachedWidth != extent.width) {
                cachedPattern = createPattern(getDefinition(), extent.length, extent.width);
                cachedLength = extent.length;
                cachedWidth = extent.width;
            }
            return cachedPattern;
        }
    }

    @Nullable
    private Extent scanExtent() {
        Level level = getLevel();
        Direction front = getFrontFacing();
        if (level == null || front.getAxis() == Direction.Axis.Y) return null;
        Predicate<BlockState> structureBlock = state ->
                state.is(GTBlocks.MACHINE_CASING_ULV.get()) || state.is(UtilityBlocks.SOLAR_COLLECTOR.get());
        int left = UtilityStructure.scan(level, getPos(), front.getCounterClockWise(),
                UtilityStructure.MAX_LATERAL, structureBlock);
        int right = UtilityStructure.scan(level, getPos(), front.getClockWise(),
                UtilityStructure.MAX_LATERAL, structureBlock);
        int back = UtilityStructure.scan(level, getPos(), front.getOpposite(),
                UtilityStructure.MAX_AXIS, structureBlock);
        if (left == 0 || right == 0 || back == 0) return null;
        int length = left + right - 1;
        if (length < MIN_SIZE || length > MAX_SIZE || length % 2 == 0) return null;
        if (back < MIN_SIZE || back > MAX_SIZE) return null;
        return new Extent(length, back);
    }

    static BlockPattern createPattern(com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition definition,
                                      int length, int width) {
        int center = length / 2;
        TraceabilityPredicate controller = Predicates.controller(Predicates.blocks(definition.getBlock()));
        TraceabilityPredicate frame = Predicates.blocks(GTBlocks.MACHINE_CASING_ULV.get())
                .or(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMinGlobalLimited(1))
                .or(Predicates.abilities(PartAbility.EXPORT_FLUIDS).setMinGlobalLimited(1));
        TraceabilityPredicate collector = Predicates.blocks(UtilityBlocks.SOLAR_COLLECTOR.get());

        TraceabilityPredicate[][][] pattern = new TraceabilityPredicate[width][1][length];
        for (int aisle = 0; aisle < width; aisle++) {
            int back = width - 1 - aisle;
            for (int x = 0; x < length; x++) {
                int lateral = x - center;
                boolean frameCell = back == 0 || back == width - 1 || lateral == -center || lateral == center;
                if (back == 0 && lateral == 0) {
                    pattern[aisle][0][x] = controller;
                } else if (frameCell) {
                    pattern[aisle][0][x] = frame;
                } else {
                    pattern[aisle][0][x] = collector;
                }
            }
        }
        int[][] repetitions = new int[width][2];
        for (int[] repetition : repetitions) {
            repetition[0] = 1;
            repetition[1] = 1;
        }
        return new BlockPattern(pattern, STRUCTURE_DIR, repetitions,
                new int[]{center, 0, width - 1, width - 1, width - 1});
    }

    private static BlockPattern impossiblePattern() {
        TraceabilityPredicate[][][] pattern = new TraceabilityPredicate[1][1][1];
        pattern[0][0][0] = Predicates.air();
        return new BlockPattern(pattern, STRUCTURE_DIR, new int[][]{{1, 1}}, new int[]{0, 0, 0, 0, 0});
    }

    //////////////////////////////////////
    // ***** Working ******//
    //////////////////////////////////////

    public int steamPerTick() {
        if (length < MIN_SIZE || width < MIN_SIZE) return 0;
        return Math.max(0, (length - 2) * (width - 2) * STEAM_PER_BLOCK);
    }

    /**
     * The 1.9 update order: a machine that <em>entered</em> this tick inactive
     * ({@code !workingEnabled || progress <= 0}) cools first, then a working cycle advances its
     * progress. When progress reaches 0 in this tick, an independent check in the same tick may
     * start the next paid cycle, so a sunny tick with startup water has no cooling gap. A finished
     * cycle that cannot start its successor (night, rain or no startup water) is not cooled in
     * that tick: it keeps its last readout and cools on the next one.
     */
    private void tick() {
        Level level = getLevel();
        if (level == null || level.isClientSide) return;
        if (!isFormed()) {
            if (lastTickSteam != 0 || lastTickVentedSteam != 0) {
                lastTickSteam = 0;
                lastTickVentedSteam = 0;
                markDirty();
            }
            return;
        }
        // A reloaded multiblock can already report isFormed() while its parts - and therefore the
        // fluid hatch tanks - are not re-attached yet. Working in that window would see no water
        // (a phantom dry explosion) and no output (all steam vented). Pause until the hatches are
        // hooked up, retrying the collection in case a previous load order missed it.
        if (inputTanks.isEmpty() || outputTanks.isEmpty()) {
            collectFluidTanks();
            if (inputTanks.isEmpty() || outputTanks.isEmpty()) return;
        }

        boolean changed = recoverRatedSteam();
        // The cool check reads the state this tick entered with, so cooling never runs in the same
        // tick that finishes a cycle; it runs on the next tick if the successor did not start.
        if (!workingEnabled || progress <= 0) {
            changed |= cool();
        }
        if (workingEnabled) {
            if (progress > 0) {
                // The machine exploded: never touch the state of a destroyed multiblock.
                if (!workTick()) return;
                changed = true;
            }
            if (progress <= 0) {
                changed |= startCycle(level);
            }
        }
        if (changed) markDirty();
    }

    /**
     * Source start gate: daylight and no rain are only checked here, at the start of a cycle, and
     * the throttle is latched into {@link #ratedSteam} at the same instant. A cycle also needs its
     * one extra startup mB; without it the machine waits and tries again next tick - this is the
     * only dry-tick that waits instead of exploding.
     */
    private boolean startCycle(Level level) {
        if (!level.isDay() || level.isRaining()) return false;
        if (!canDrainWater(1)) return false;
        drainWater(1);
        this.waterConsumed += 1L;
        this.cyclesStarted += 1;
        this.progress = 1;
        this.ratedSteam = (int) (steamPerTick() * throttle / 100.0);
        return true;
    }

    /**
     * One tick of the paid 1.9 cycle. The generated amount is fixed by the latched rate and the
     * current heat; water is planned with the source remainder algorithm and the full generated
     * amount is emitted, venting whatever the real output hatches do not accept.
     *
     * @return {@code true} when the working tick completed, {@code false} when the running boiler
     * ran dry and exploded
     */
    private boolean workTick() {
        int generated = generatedSteam();
        if (generated > 0) {
            // The fbf2938 save kept the already-emitted but unpaid steam in waterCarry, while
            // this version keeps the prepaid remainder in waterCredit. Price the legacy debt
            // into this batch; the plan is applied and the debt cleared only after the water
            // really was taken, so a settled ledger stays
            // (waterConsumed - cyclesStarted) * 160 - steamProduced == waterCredit.
            SteamBoilerMath.WaterUse water =
                    SteamBoilerMath.planWater(generated + waterCarry, waterCredit);
            int amount = water.amount();
            if (amount > 0) {
                if (!canDrainWater(amount)) {
                    // 1.9 recipe logic: a running boiler without its process water explodes.
                    doExplosion((float) (heat * 8.0 / HEAT_MAXIMUM));
                    return false;
                }
                drainWater(amount);
                this.waterConsumed += amount;
            }
            this.waterCarry = 0;
            this.waterCredit = water.newExcess();
            int accepted = fillSteam(generated);
            int vented = generated - accepted;
            this.steamProduced += generated;
            this.steamVented += vented;
            this.lastTickSteam = generated;
            this.lastTickVentedSteam = vented;
        } else if (lastTickSteam != 0 || lastTickVentedSteam != 0) {
            this.lastTickSteam = 0;
            this.lastTickVentedSteam = 0;
        }
        // Source warming: every working tick warms, even when the current heat is still too low
        // to produce a whole mB of steam.
        if (heat < HEAT_MAXIMUM) {
            this.heat = Math.min(HEAT_MAXIMUM, heat + HEAT_INCREMENT);
        }
        if (++progress > CYCLE_TICKS) {
            this.progress = 0;
            this.ratedSteam = 0;
        }
        return true;
    }

    /** Idle cooling and display clearing, exactly one step per inactive tick. */
    private boolean cool() {
        boolean changed = false;
        if (heat > 0) {
            this.heat = Math.max(0, heat - HEAT_REDUCTION);
            changed = true;
        }
        if (lastTickSteam != 0 || lastTickVentedSteam != 0) {
            this.lastTickSteam = 0;
            this.lastTickVentedSteam = 0;
            changed = true;
        }
        return changed;
    }

    /** Steam of the current working tick, scaled linearly by heat, before any output gating. */
    private int generatedSteam() {
        if (heat <= 0 || ratedSteam <= 0) return 0;
        long generated = (long) ratedSteam * heat / HEAT_MAXIMUM;
        return (int) Math.min(Integer.MAX_VALUE, generated);
    }

    /** Fills the real output hatches and returns the accepted amount; the rest is vented. */
    private int fillSteam(int amount) {
        if (amount <= 0 || outputTanks.isEmpty()) return 0;
        int remaining = amount;
        int filled = 0;
        for (NotifiableFluidTank tank : outputTanks) {
            if (remaining <= 0) break;
            int accepted = tank.fillInternal(
                    new FluidStack(GTMaterials.Steam.getFluid(), remaining), FluidAction.EXECUTE);
            if (accepted <= 0) continue;
            filled += accepted;
            remaining -= accepted;
        }
        return Math.min(filled, amount);
    }

    private boolean canDrainWater(int amount) {
        return drainWater(amount, FluidAction.SIMULATE) >= amount;
    }

    private void drainWater(int amount) {
        drainWater(amount, FluidAction.EXECUTE);
    }

    private int drainWater(int amount, FluidAction action) {
        if (amount <= 0) return 0;
        int drained = drainFluid(new FluidStack(Fluids.WATER, amount), action);
        if (drained < amount) {
            drained += drainFluid(new FluidStack(GTMaterials.DistilledWater.getFluid(), amount - drained),
                    action);
        }
        return drained;
    }

    private int drainFluid(FluidStack stack, FluidAction action) {
        if (stack.isEmpty() || inputTanks.isEmpty()) return 0;
        int drained = 0;
        for (NotifiableFluidTank tank : inputTanks) {
            if (drained >= stack.getAmount()) break;
            FluidStack request = stack.copy();
            request.setAmount(stack.getAmount() - drained);
            drained += tank.drainInternal(request, action).getAmount();
        }
        return drained;
    }

    //////////////////////////////////////
    // ***** Display and controls ******//
    //////////////////////////////////////

    public int getHeat() {
        return heat;
    }

    public int getHeatScaled() {
        return (int) Math.round(heat * 100.0 / HEAT_MAXIMUM);
    }

    public int getThrottle() {
        return throttle;
    }

    /** Backend throttle setter; the current paid cycle keeps its latched {@link #getRatedSteam()}. */
    public void setThrottle(int amount) {
        int clamped = Mth.clamp(amount, MIN_THROTTLE, MAX_THROTTLE);
        if (clamped != throttle) {
            this.throttle = clamped;
            markDirty();
        }
    }

    public int getProgress() {
        return progress;
    }

    /** Throttle-adjusted steam per tick latched by the current paid cycle. */
    public int getRatedSteam() {
        return ratedSteam;
    }

    /** Prepaid water remainder of the 160 steam : 1 water ledger, in plain steam units 0..159. */
    public int getWaterCarry() {
        return waterCredit;
    }

    /** Same prepaid remainder as {@link #getWaterCarry()}, under its persisted name. */
    public int getWaterCredit() {
        return waterCredit;
    }

    public int getLength() {
        return length;
    }

    public int getWidth() {
        return width;
    }

    public long getSteamProduced() {
        return steamProduced;
    }

    /** Generated steam that no real output hatch accepted, and is therefore vented. */
    public long getSteamVented() {
        return steamVented;
    }

    /** All boiler water taken, including the one startup mB of every started cycle. */
    public long getWaterConsumed() {
        return waterConsumed;
    }

    public int getCyclesStarted() {
        return cyclesStarted;
    }

    public int getLastTickSteam() {
        return lastTickSteam;
    }

    public int getLastTickVentedSteam() {
        return lastTickVentedSteam;
    }

    @Override
    public void addDisplayText(List<Component> textList) {
        IDisplayUIMachine.super.addDisplayText(textList);
        if (!isFormed()) {
            textList.add(Component.translatable("stellar_quantum_steam.machine.steam_solar_boiler.invalid"));
            return;
        }
        textList.add(Component.translatable("stellar_quantum_steam.machine.steam_solar_boiler.steam_output",
                lastTickSteam));
        textList.add(Component.translatable("stellar_quantum_steam.machine.steam_solar_boiler.heat",
                getHeatScaled()));
        textList.add(Component.translatable("stellar_quantum_steam.machine.steam_solar_boiler.throttle", throttle));
        textList.add(Component.translatable("stellar_quantum_steam.machine.steam_solar_boiler.size", length, width));
        textList.add(Component.translatable("stellar_quantum_steam.machine.steam_solar_boiler.water",
                waterAmount(), waterCapacity()));
        textList.add(Component.translatable("stellar_quantum_steam.machine.steam_solar_boiler.weather",
                weatherStatus()).withStyle(workingEnabled ? ChatFormatting.GREEN : ChatFormatting.RED));

        MutableComponent throttleButtons = Component.translatable(
                "stellar_quantum_steam.machine.steam_solar_boiler.throttle_modify");
        throttleButtons.append(" ");
        throttleButtons.append(ComponentPanelWidget.withButton(Component.literal("[-]"), "throttle_down"));
        throttleButtons.append(" ");
        throttleButtons.append(ComponentPanelWidget.withButton(Component.literal("[+]"), "throttle_up"));
        textList.add(throttleButtons);
        textList.add(ComponentPanelWidget.withButton(
                Component.translatable(workingEnabled ? "stellar_quantum_steam.machine.steam_solar_boiler.on" :
                        "stellar_quantum_steam.machine.steam_solar_boiler.off"), "toggle_working"));
    }

    private Component weatherStatus() {
        Level level = getLevel();
        if (level == null) return Component.empty();
        if (!workingEnabled) return Component.translatable("stellar_quantum_steam.machine.steam_solar_boiler.off");
        if (!level.isDay()) return Component.translatable("stellar_quantum_steam.machine.steam_solar_boiler.night");
        if (level.isRaining()) return Component.translatable("stellar_quantum_steam.machine.steam_solar_boiler.rain");
        return Component.translatable("stellar_quantum_steam.machine.steam_solar_boiler.clear");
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

    @Override
    public boolean isWorkingEnabled() {
        return workingEnabled;
    }

    @Override
    public void setWorkingEnabled(boolean workingAllowed) {
        if (workingEnabled == workingAllowed) return;
        this.workingEnabled = workingAllowed;
        markDirty();
    }

    private record Extent(int length, int width) {}
}
