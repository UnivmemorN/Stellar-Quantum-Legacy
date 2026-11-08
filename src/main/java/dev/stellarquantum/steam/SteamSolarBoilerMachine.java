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
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.lowdragmc.lowdraglib.gui.util.ClickData;
import com.lowdragmc.lowdraglib.gui.widget.ComponentPanelWidget;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.ChatFormatting;
import net.minecraft.MethodsReturnNonnullByDefault;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BiomeTags;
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
 * length must be odd so the controller can sit at the centre of the front edge. It only produces
 * steam during daytime when no rain falls; weather and sky are read from the world.</p>
 *
 * <p>Working parameters (GTSteam 1.9):</p>
 * <ul>
 *     <li>heat ranges 0..10000, gains 5 per working tick and loses 2 per idle tick, so 2000 ticks
 *     from cold to full output;</li>
 *     <li>full output is {@code (length - 2) * (width - 2) * 10} mB/t of steam, scaled linearly by
 *     the heat and by the 20..100% throttle;</li>
 *     <li>160 mB of steam is produced per 1 mB of water or distilled water, with the remainder
 *     carried between ticks, and one extra mB is taken when each 100-tick work cycle starts.</li>
 * </ul>
 *
 * <p>Unlike the 1.9 implementation it never voids water or steam when the output hatches are full:
 * the generated amount is limited to what the output tanks accept first.</p>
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
    @Persisted @DescSynced private int progress;
    @Persisted @DescSynced private int waterCarry;
    @Persisted @DescSynced private int throttle = MAX_THROTTLE;
    @Persisted @DescSynced private boolean workingEnabled = true;
    @Persisted @DescSynced private long steamProduced;
    @Persisted @DescSynced private long waterConsumed;
    @Persisted @DescSynced private int cyclesStarted;
    @Persisted @DescSynced private int lastTickSteam;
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
        tickSubscription = subscribeServerTick(tickSubscription, this::tick);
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
    }

    @Override
    public void onStructureInvalid() {
        super.onStructureInvalid();
        this.inputTanks.clear();
        this.outputTanks.clear();
        this.progress = 0;
        this.waterCarry = 0;
        this.lastTickSteam = 0;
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

    private void tick() {
        Level level = getLevel();
        if (level == null || level.isClientSide || !isFormed()) return;
        if (!workingEnabled) {
            idle();
            return;
        }
        boolean daylight = level.isDay() && !level.isRaining();
        if (!daylight) {
            idle();
            return;
        }

        int baseSteam = steamPerTick() * throttle / 100;
        int generated = (int) ((long) baseSteam * heat / HEAT_MAXIMUM);
        int accepted = generated <= 0 ? 0 : fillSteam(generated, FluidAction.SIMULATE);

        boolean working = false;
        boolean startedThisTick = false;
        if (progress == 0) {
            if (fillSteam(1, FluidAction.SIMULATE) < 1) {
                // Output hatches are full: hold the cycle instead of voiding water or steam.
            } else if (canDrainWater(1)) {
                drainWater(1);
                waterConsumed++;
                cyclesStarted++;
                progress = 1;
                working = true;
                startedThisTick = true;
            }
        } else {
            working = true;
        }

        if (working && !startedThisTick && progress > 0) {
            if (generated > 0 && accepted <= 0) {
                working = false;
            } else {
                int emitted = generated > 0 ? Math.min(generated, accepted) : 0;
                int waterForSteam = (emitted + waterCarry) / STEAM_PER_WATER;
                int newCarry = (emitted + waterCarry) % STEAM_PER_WATER;
                if (waterForSteam > 0 && !canDrainWater(waterForSteam)) {
                    doExplosion((float) (heat * 8.0 / HEAT_MAXIMUM));
                    progress = 0;
                    waterCarry = 0;
                    working = false;
                } else {
                    if (waterForSteam > 0) drainWater(waterForSteam);
                    waterCarry = newCarry;
                    if (emitted > 0) fillSteam(emitted, FluidAction.EXECUTE);
                    waterConsumed += waterForSteam;
                    steamProduced += emitted;
                    lastTickSteam = emitted;
                    heat = Math.min(HEAT_MAXIMUM, heat + HEAT_INCREMENT);
                    if (++progress > CYCLE_TICKS) progress = 0;
                }
            }
        }
        if (!working) idle();
    }

    private void idle() {
        lastTickSteam = 0;
        if (heat > 0) heat = Math.max(0, heat - HEAT_REDUCTION);
    }

    private int fillSteam(int amount, FluidAction action) {
        if (amount <= 0 || outputTanks.isEmpty()) return 0;
        int filled = 0;
        for (NotifiableFluidTank tank : outputTanks) {
            if (filled >= amount) break;
            FluidStack stack = new FluidStack(
                    com.gregtechceu.gtceu.common.data.GTMaterials.Steam.getFluid(), amount - filled);
            filled += tank.fillInternal(stack, action);
        }
        return filled;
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
            drained += drainFluid(new FluidStack(com.gregtechceu.gtceu.common.data.GTMaterials.DistilledWater
                    .getFluid(), amount - drained), action);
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

    public int getProgress() {
        return progress;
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

    public long getWaterConsumed() {
        return waterConsumed;
    }

    public int getCyclesStarted() {
        return cyclesStarted;
    }

    public int getLastTickSteam() {
        return lastTickSteam;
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

        Component throttleButtons = Component.translatable(
                "stellar_quantum_steam.machine.steam_solar_boiler.throttle_modify");
        ((net.minecraft.network.chat.MutableComponent) throttleButtons).append(" ");
        ((net.minecraft.network.chat.MutableComponent) throttleButtons)
                .append(ComponentPanelWidget.withButton(Component.literal("[-]"), "throttle_down"));
        ((net.minecraft.network.chat.MutableComponent) throttleButtons).append(" ");
        ((net.minecraft.network.chat.MutableComponent) throttleButtons)
                .append(ComponentPanelWidget.withButton(Component.literal("[+]"), "throttle_up"));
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
            if (fluid != null && (fluid.getFluid() == Fluids.WATER || fluid.getFluid() ==
                    com.gregtechceu.gtceu.common.data.GTMaterials.DistilledWater.getFluid())) {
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
            case "throttle_down" -> throttle = Mth.clamp(throttle - THROTTLE_STEP, MIN_THROTTLE, MAX_THROTTLE);
            case "throttle_up" -> throttle = Mth.clamp(throttle + THROTTLE_STEP, MIN_THROTTLE, MAX_THROTTLE);
            case "toggle_working" -> workingEnabled = !workingEnabled;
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
        this.workingEnabled = workingAllowed;
    }

    private record Extent(int length, int width) {}
}
