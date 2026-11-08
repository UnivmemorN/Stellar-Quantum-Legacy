package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.IDropSaveMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.trait.MachineTrait;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.api.transfer.fluid.IFluidHandlerModifiable;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.MethodsReturnNonnullByDefault;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.annotation.ParametersAreNonnullByDefault;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * GTSteam 1.9 large fluid tank.
 *
 * <p>A hollow box of tank wall with glass or fluid hatches on the six face centres. Length, width
 * and height each range from 3 to 15, the length must be odd so the controller can be at the
 * centre of the front bottom edge, and exactly one import and one export hatch are required. The
 * capacity is {@code (height - 2) * (width - 2) * (length - 2) * 16000} mB.</p>
 *
 * <p>The controller exposes the storage as a real bidirectional fluid capability. Every 20 ticks
 * the import hatch is drained into the store and the store fills the export hatch, never creating
 * or voiding fluid. The store is persisted independently of the structure, so breaking a wall and
 * rebuilding the tank keeps its contents, as does reloading the chunk.</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
public class LargeFluidTankMachine extends MultiblockControllerMachine
        implements IDisplayUIMachine, IDropSaveMachine {
    public static final int MIN_SIZE = 3;
    public static final int MAX_SIZE = 15;
    public static final int MB_PER_INTERIOR_BLOCK = 16_000;

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            LargeFluidTankMachine.class, MultiblockControllerMachine.MANAGED_FIELD_HOLDER);
    private static final RelativeDirection[] STRUCTURE_DIR = {
            RelativeDirection.LEFT, RelativeDirection.UP, RelativeDirection.FRONT
    };

    @Persisted @DescSynced private int length;
    @Persisted @DescSynced private int width;
    @Persisted @DescSynced private int height;
    @Persisted @DescSynced private int capacity;
    @DescSynced private FluidStack storedFluid = FluidStack.EMPTY;
    @DescSynced private long storedAmount;

    private final TankAccess tankAccess = new TankAccess(this);
    private final List<NotifiableFluidTank> importTanks = new ArrayList<>();
    private final List<NotifiableFluidTank> exportTanks = new ArrayList<>();
    @Nullable private TickableSubscription tickSubscription;
    @Nullable private BlockPattern cachedPattern;
    private int cachedLength;
    private int cachedWidth;
    private int cachedHeight;

    public LargeFluidTankMachine(IMachineBlockEntity holder) {
        super(holder);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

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
        this.height = extent.height;
        this.capacity = (height - 2) * (width - 2) * (length - 2) * MB_PER_INTERIOR_BLOCK;
        importTanks.clear();
        exportTanks.clear();
        for (IMultiPart part : getParts()) {
            if (part instanceof FluidHatchPartMachine hatch) {
                if (hatch.tank.getHandlerIO().support(IO.IN)) importTanks.add(hatch.tank);
                if (hatch.tank.getHandlerIO().support(IO.OUT)) exportTanks.add(hatch.tank);
            }
        }
    }

    @Override
    public void onStructureInvalid() {
        super.onStructureInvalid();
        importTanks.clear();
        exportTanks.clear();
    }

    //////////////////////////////////////
    // ***** Structure ******//
    //////////////////////////////////////

    @Override
    public BlockPattern getPattern() {
        Extent extent = scanExtent();
        if (extent == null) return impossiblePattern();
        synchronized (this) {
            if (cachedPattern == null || cachedLength != extent.length || cachedWidth != extent.width ||
                    cachedHeight != extent.height) {
                cachedPattern = createPattern(getDefinition(), extent.length, extent.width, extent.height);
                cachedLength = extent.length;
                cachedWidth = extent.width;
                cachedHeight = extent.height;
            }
            return cachedPattern;
        }
    }

    @Nullable
    private Extent scanExtent() {
        Level level = getLevel();
        Direction front = getFrontFacing();
        if (level == null || front.getAxis() == Direction.Axis.Y) return null;
        Predicate<BlockState> structureBlock = state -> state.is(UtilityBlocks.TANK_WALL.get()) ||
                state.is(Blocks.GLASS);
        int left = UtilityStructure.scan(level, getPos(), front.getCounterClockWise(),
                UtilityStructure.MAX_LATERAL, structureBlock);
        int right = UtilityStructure.scan(level, getPos(), front.getClockWise(),
                UtilityStructure.MAX_LATERAL, structureBlock);
        int back = UtilityStructure.scan(level, getPos(), front.getOpposite(),
                UtilityStructure.MAX_AXIS, structureBlock);
        int up = UtilityStructure.scan(level, getPos(), Direction.UP,
                UtilityStructure.MAX_AXIS, structureBlock);
        if (left == 0 || right == 0 || back == 0 || up == 0) return null;
        int length = left + right - 1;
        if (length < MIN_SIZE || length > MAX_SIZE || length % 2 == 0) return null;
        if (back < MIN_SIZE || back > MAX_SIZE || up < MIN_SIZE || up > MAX_SIZE) return null;
        return new Extent(length, back, up);
    }

    static BlockPattern createPattern(MultiblockMachineDefinition definition, int length, int width, int height) {
        TraceabilityPredicate controller = Predicates.controller(Predicates.blocks(definition.getBlock()));
        TraceabilityPredicate edge = Predicates.blocks(UtilityBlocks.TANK_WALL.get());
        TraceabilityPredicate face = Predicates.blocks(UtilityBlocks.TANK_WALL.get())
                .or(Predicates.blocks(Blocks.GLASS))
                .or(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setExactLimit(1))
                .or(Predicates.abilities(PartAbility.EXPORT_FLUIDS).setExactLimit(1));
        TraceabilityPredicate interior = Predicates.air();

        int center = length / 2;
        TraceabilityPredicate[][][] pattern = new TraceabilityPredicate[width][height][length];
        for (int aisle = 0; aisle < width; aisle++) {
            int back = width - 1 - aisle;
            for (int vertical = 0; vertical < height; vertical++) {
                for (int x = 0; x < length; x++) {
                    int lateral = x - center;
                    if (back == 0 && vertical == 0 && lateral == 0) {
                        pattern[aisle][vertical][x] = controller;
                        continue;
                    }
                    int boundaries = 0;
                    if (back == 0 || back == width - 1) boundaries++;
                    if (vertical == 0 || vertical == height - 1) boundaries++;
                    if (lateral == -center || lateral == center) boundaries++;
                    pattern[aisle][vertical][x] = boundaries >= 2 ? edge :
                            boundaries == 1 ? face : interior;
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
    // ***** Fluid store ******//
    //////////////////////////////////////

    private void tick() {
        if (getLevel() == null || getLevel().isClientSide || !isFormed()) return;
        if (getOffsetTimer() % 20 != 0) return;
        for (NotifiableFluidTank hatch : importTanks) {
            FluidStack fluid = hatch.getFluidInTank(0).copy();
            if (fluid.isEmpty()) continue;
            int accepted = tankAccess.fill(fluid.copy(), FluidAction.SIMULATE);
            if (accepted <= 0) continue;
            FluidStack moved = hatch.drainInternal(copyWithAmount(fluid, accepted), FluidAction.EXECUTE);
            tankAccess.fill(moved, FluidAction.EXECUTE);
        }
        if (storedAmount <= 0) return;
        for (NotifiableFluidTank hatch : exportTanks) {
            FluidStack drained = tankAccess.drain(Integer.MAX_VALUE, FluidAction.SIMULATE);
            if (drained.isEmpty()) break;
            int accepted = hatch.fillInternal(drained.copy(), FluidAction.SIMULATE);
            if (accepted <= 0) continue;
            tankAccess.drain(accepted, FluidAction.EXECUTE);
            hatch.fillInternal(copyWithAmount(drained, accepted), FluidAction.EXECUTE);
        }
    }

    public IFluidHandlerModifiable getStorageAccess() {
        return tankAccess;
    }

    public int getLength() {
        return length;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public int getStorageCapacity() {
        return capacity;
    }

    public long getStoredAmount() {
        return storedAmount;
    }

    public FluidStack getStoredFluid() {
        return storedFluid;
    }

    @Override
    public void saveCustomPersistedData(@NotNull CompoundTag tag, boolean forDrop) {
        super.saveCustomPersistedData(tag, forDrop);
        CompoundTag fluidTag = new CompoundTag();
        if (!storedFluid.isEmpty() && storedAmount > 0) storedFluid.writeToNBT(fluidTag);
        tag.put("StoredFluid", fluidTag);
        tag.putLong("StoredAmount", storedAmount);
    }

    @Override
    public void loadCustomPersistedData(@NotNull CompoundTag tag) {
        super.loadCustomPersistedData(tag);
        FluidStack fluid = FluidStack.loadFluidStackFromNBT(tag.getCompound("StoredFluid"));
        long amount = Math.max(0, tag.getLong("StoredAmount"));
        if (fluid == null || fluid.isEmpty() || amount <= 0) {
            storedFluid = FluidStack.EMPTY;
            storedAmount = 0;
        } else {
            storedFluid = copyWithAmount(fluid, 1);
            storedAmount = amount;
        }
    }

    @Override
    public void addDisplayText(List<Component> textList) {
        IDisplayUIMachine.super.addDisplayText(textList);
        if (!isFormed()) {
            textList.add(Component.translatable("stellar_quantum_steam.machine.large_fluid_tank.invalid"));
            return;
        }
        textList.add(Component.translatable("stellar_quantum_steam.machine.large_fluid_tank.size",
                length, height, width));
        textList.add(Component.translatable("stellar_quantum_steam.machine.large_fluid_tank.fluid_name",
                storedFluid.isEmpty() ? Component.translatable(
                        "stellar_quantum_steam.machine.large_fluid_tank.empty") :
                        storedFluid.getDisplayName()));
        textList.add(Component.translatable("stellar_quantum_steam.machine.large_fluid_tank.fluid_amount",
                storedAmount, capacity));
    }

    private record Extent(int length, int width, int height) {}

    /**
     * Forge 1.20.1 has no {@code FluidStack#copyWithAmount}; copy the stack (including its NBT)
     * and then replace the amount so fluid identities are preserved.
     */
    private static FluidStack copyWithAmount(FluidStack stack, int amount) {
        if (stack.isEmpty() || amount <= 0) return FluidStack.EMPTY;
        FluidStack copy = stack.copy();
        copy.setAmount(amount);
        return copy;
    }

    /**
     * Single virtual tank exposed on the controller. It uses the long count internally and keeps
     * an over-capacity store intact when the shell or an upgrade shrinks the capacity.
     */
    private static final class TankAccess extends MachineTrait implements IFluidHandlerModifiable {
        private static final ManagedFieldHolder FIELD_HOLDER = new ManagedFieldHolder(TankAccess.class);

        private TankAccess(LargeFluidTankMachine machine) {
            super(machine);
        }

        private LargeFluidTankMachine tank() {
            return (LargeFluidTankMachine) getMachine();
        }

        @Override
        public ManagedFieldHolder getFieldHolder() {
            return FIELD_HOLDER;
        }

        @Override
        public int getTanks() {
            return 1;
        }

        @Override
        public @NotNull FluidStack getFluidInTank(int tankIndex) {
            return tank().storedAmount <= 0 || tank().storedFluid.isEmpty() ? FluidStack.EMPTY :
                    copyWithAmount(tank().storedFluid, (int) Math.min(Integer.MAX_VALUE, tank().storedAmount));
        }

        @Override
        public int getTankCapacity(int tankIndex) {
            return tank().capacity;
        }

        @Override
        public boolean isFluidValid(int tankIndex, @NotNull FluidStack stack) {
            return true;
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            LargeFluidTankMachine machine = tank();
            if (resource.isEmpty() || machine.capacity <= 0) return 0;
            if (machine.storedAmount > 0 && !machine.storedFluid.isFluidEqual(resource)) return 0;
            long free = (long) machine.capacity - machine.storedAmount;
            if (free <= 0) return 0;
            int filled = (int) Math.min(resource.getAmount(), free);
            if (filled <= 0) return 0;
            if (action.execute()) {
                if (machine.storedAmount <= 0) {
                    machine.storedFluid = copyWithAmount(resource, 1);
                    machine.storedAmount = 0;
                }
                machine.storedAmount += filled;
                machine.markDirty();
                onChanged();
            }
            return filled;
        }

        @Override
        public @NotNull FluidStack drain(FluidStack resource, FluidAction action) {
            LargeFluidTankMachine machine = tank();
            if (resource.isEmpty() || machine.storedAmount <= 0 || machine.storedFluid.isEmpty() ||
                    !machine.storedFluid.isFluidEqual(resource)) {
                return FluidStack.EMPTY;
            }
            return drain(resource.getAmount(), action);
        }

        @Override
        public @NotNull FluidStack drain(int maxDrain, FluidAction action) {
            LargeFluidTankMachine machine = tank();
            if (maxDrain <= 0 || machine.storedAmount <= 0 || machine.storedFluid.isEmpty()) {
                return FluidStack.EMPTY;
            }
            int drained = (int) Math.min(maxDrain, Math.min(Integer.MAX_VALUE, machine.storedAmount));
            FluidStack result = copyWithAmount(machine.storedFluid, drained);
            if (action.execute()) {
                machine.storedAmount -= drained;
                if (machine.storedAmount <= 0) {
                    machine.storedAmount = 0;
                    machine.storedFluid = FluidStack.EMPTY;
                }
                machine.markDirty();
                onChanged();
            }
            return result;
        }

        @Override
        public void setFluidInTank(int tankIndex, FluidStack stack) {
            LargeFluidTankMachine machine = tank();
            if (stack == null || stack.isEmpty()) {
                machine.storedFluid = FluidStack.EMPTY;
                machine.storedAmount = 0;
            } else {
                machine.storedFluid = copyWithAmount(stack, 1);
                machine.storedAmount = stack.getAmount();
            }
            machine.markDirty();
            onChanged();
        }
    }
}
