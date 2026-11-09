package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.data.worldgen.bedrockfluid.BedrockFluidVeinSavedData;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.IVoidable;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockDisplayText;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterialBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.utils.FormattingUtil;

import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;

import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.IHeatConsumer;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.ParametersAreNonnullByDefault;

import static com.gregtechceu.gtceu.api.pattern.Predicates.abilities;
import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;

/**
 * GTSteam 1.9 heat fluid drill, ported as a no-recipe HU-driven bedrock-fluid rig.
 *
 * <p>The structure is the source giant 15x16x15 drill, <strong>not</strong> the much smaller
 * native GTM electric fluid rig. All 15 source aisles are kept verbatim in bottom-to-top,
 * back-to-front order: steel frames ({@code F}), steel pipe casing ({@code P}), grate casing
 * ({@code G}), steel solid casing ({@code C}) and the controller ({@code S}). Spaces are the
 * source {@code any()} cells and accept air as well as arbitrary blocks. The casing accepts
 * exactly one heat input hatch and at least one fluid output hatch. There is no energy hatch:
 * HU is the only energy input.</p>
 *
 * <p>Working law (source {@code HeatFluidDrillLogic}, modern bedrock-fluid saved data):</p>
 * <ul>
 *     <li>acquire the vein of the controller chunk from {@link BedrockFluidVeinSavedData} with
 *     {@link Math#floorDiv(int, int)}, including negative coordinates;</li>
 *     <li>require {@code storedHU > 32}; exactly 32 HU cannot run. Every working tick consumes
 *     32 HU and 20 working ticks complete one operation;</li>
 *     <li>the yield is {@code max(depletedYield, regularYield * remainingOperations /
 *     MAXIMUM_VEIN_OPERATIONS)} and is computed with saturating {@code long} arithmetic;</li>
 *     <li>the whole yield is simulated before any HU is consumed or progress advances. If a
 *     missing or full output cannot take all of it, no HU is consumed, progress does not move
 *     and the vein is not depleted. The GUI never voids output;</li>
 *     <li>only the completed operation fills the output once and depletes the vein once.</li>
 * </ul>
 *
 * <p>The source {@code isOverclocked} helper is unused by the drilling logic and is deliberately
 * not ported: there is no extra temperature threshold or production bonus. Low heat uses the
 * modern {@code regressWhenWaiting} equivalent of the source low-energy progress rule. After a
 * reload the vein {@link Fluid} object is reacquired from the saved data instead of being
 * persisted, while progress, working-enabled and active state are persisted.</p>
 *
 * <p>The default north-facing {@code structures/heat_fluid_drill.nbt} is the source shape with
 * controller at {@code (7,7,0)}, LV heat input hatch at {@code (5,7,8)} facing west (a producer
 * may sit at {@code (4,7,8)}) and LV fluid output hatch at {@code (9,7,8)} facing east (a tank or
 * pipe may sit at {@code (10,7,8)}).</p>
 */
@ParametersAreNonnullByDefault
public final class HeatFluidDrillMachine extends MultiblockControllerMachine
        implements IHeatConsumer, IDisplayUIMachine, IVoidable {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            HeatFluidDrillMachine.class, MultiblockControllerMachine.MANAGED_FIELD_HOLDER);

    /** Source {@code HeatFluidDrillLogic.MAX_PROGRESS}: 20 working ticks per operation. */
    public static final int MAX_PROGRESS = 20;
    /** Source strict condition: stored HU must be strictly greater than 32. */
    public static final int HEAT_PER_TICK = 32;
    /** Source drill footprint: 15 wide x 16 tall x 15 deep. */
    public static final int STRUCTURE_WIDTH = 15;
    public static final int STRUCTURE_HEIGHT = 16;
    public static final int STRUCTURE_DEPTH = 15;

    private static final int CHUNK_SIZE = 16;

    private static final String[][] DRILL_AISLES = {
            // aisle 1 (back-to-front index 0)
            {
                    "FF           FF",
                    "FF           FF",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
            },
            // aisle 2 (back-to-front index 1)
            {
                    "FF           FF",
                    "FF           FF",
                    " FF         FF ",
                    " FF         FF ",
                    "               ",
                    "     FFFFF     ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
            },
            // aisle 3 (back-to-front index 2)
            {
                    "               ",
                    "               ",
                    " FF         FF ",
                    " FF         FF ",
                    "  FFFFFFFFFFF  ",
                    "    FF   FF    ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
            },
            // aisle 4 (back-to-front index 3)
            {
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "  FFF     FFF  ",
                    "   FFFFFFFFF   ",
                    "   FF     FF   ",
                    "   FF     FF   ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
            },
            // aisle 5 (back-to-front index 4)
            {
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "  FF       FF  ",
                    "  FF       FF  ",
                    "   FF     FF   ",
                    "   FF     FF   ",
                    "    FF   FF    ",
                    "    FF   FF    ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
            },
            // aisle 6 (back-to-front index 5)
            {
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "  F         F  ",
                    " FFF  CCC  FFF ",
                    "      CCC      ",
                    "      CCC      ",
                    "    FFCCCFF    ",
                    "    FFF FFF    ",
                    "     F F F     ",
                    "     FF FF     ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
            },
            // aisle 7 (back-to-front index 6)
            {
                    "               ",
                    "               ",
                    "       C       ",
                    "       C       ",
                    "  F   CCC   F  ",
                    " F F CCCCC F F ",
                    "     CPPPC     ",
                    "     CPPPC     ",
                    "     CCPCC     ",
                    "     F C F     ",
                    "       C       ",
                    "     F C F     ",
                    "       C       ",
                    "       G       ",
                    "       G       ",
                    "      GGG      ",
            },
            // aisle 8 (back-to-front index 7)
            {
                    "       P       ",
                    "       P       ",
                    "      CPC      ",
                    "      CPC      ",
                    "  F   CPC   F  ",
                    " F F CCPCC F F ",
                    "     CPPPC     ",
                    "     CPPPC     ",
                    "     CPPPC     ",
                    "      CPC      ",
                    "     FCPCF     ",
                    "      CPC      ",
                    "      CPC      ",
                    "      GPG      ",
                    "      GPG      ",
                    "      GPG      ",
            },
            // aisle 9 (back-to-front index 8)
            {
                    "               ",
                    "               ",
                    "       C       ",
                    "       C       ",
                    "  F   CCC   F  ",
                    " F F CCCCC F F ",
                    "     CPPPC     ",
                    "     CPPPC     ",
                    "     CCPCC     ",
                    "     F C F     ",
                    "       C       ",
                    "     F C F     ",
                    "       C       ",
                    "       G       ",
                    "       G       ",
                    "      GGG      ",
            },
            // aisle 10 (back-to-front index 9)
            {
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "  F         F  ",
                    " FFF  CCC  FFF ",
                    "      CCC      ",
                    "      CCC      ",
                    "    FFCCCFF    ",
                    "    FFF FFF    ",
                    "     F F F     ",
                    "     FF FF     ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
            },
            // aisle 11 (back-to-front index 10)
            {
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "  FF       FF  ",
                    "  FF       FF  ",
                    "   FF     FF   ",
                    "   FF     FF   ",
                    "    FF   FF    ",
                    "    FF   FF    ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
            },
            // aisle 12 (back-to-front index 11)
            {
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "  FFF     FFF  ",
                    "   FFFFFFFFF   ",
                    "   FF     FF   ",
                    "   FF     FF   ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
            },
            // aisle 13 (back-to-front index 12)
            {
                    "               ",
                    "               ",
                    " FF         FF ",
                    " FF         FF ",
                    "  FFFFFFFFFFF  ",
                    "    FF   FF    ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
            },
            // aisle 14 (back-to-front index 13)
            {
                    "FF           FF",
                    "FF           FF",
                    " FF         FF ",
                    " FF         FF ",
                    "               ",
                    "     FFFFF     ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
            },
            // aisle 15 (back-to-front index 14)
            {
                    "FF           FF",
                    "FF           FF",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "       S       ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
                    "               ",
            },
    };

    // Source hatch cells of the shipped north-facing blueprint (controller at (7,7,0)).
    private static final int DRILL_HEAT_X = 5;
    private static final int DRILL_HEAT_Y = 7;
    private static final int DRILL_HEAT_Z = 8;
    private static final int DRILL_OUTPUT_X = 9;
    private static final int DRILL_OUTPUT_Y = 7;
    private static final int DRILL_OUTPUT_Z = 8;

    @Persisted
    @DescSynced
    private int progressTime;
    @Persisted
    @DescSynced
    private boolean workingEnabled = true;
    @Persisted
    @DescSynced
    private boolean active;
    @Persisted
    private boolean inventoryFull;

    /** Reacquired from the saved data after load; never a persisted registration object. */
    @DescSynced
    private FluidStack drilledFluid = FluidStack.EMPTY;
    /** Current yield mirrored to the client so the display does not read server-only saved data. */
    @DescSynced
    private int syncedFluidToProduce;

    @Nullable
    private Fluid veinFluid;
    private boolean hasNotEnoughHeat;

    @Nullable
    private HeatBank heatBank;
    private final List<NotifiableFluidTank> outputTanks = new ArrayList<>();
    @Nullable
    private TickableSubscription tickSubscription;

    public HeatFluidDrillMachine(IMachineBlockEntity holder) {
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

    private void tick() {
        Level level = getLevel();
        if (level == null || level.isClientSide) return;
        // GTM persists isFormed() but not the multiblock parts. On load the asynchronous UNINIT
        // structure scan can therefore leave isFormed() true while the heat bank has not been
        // rebuilt yet. Treating that detached bank as a real empty bank would regress saved
        // progress to 1 before the heat hatch is restored, losing paid work. Wait for
        // onStructureFormed() to reattach at least one heat container; once a real container
        // (even one currently at 0 HU) is present, the normal low-heat regression below applies.
        if (!isFormed() || getHeatBank().isEmpty()) return;
        performDrilling();
    }

    @Override
    public void onStructureFormed() {
        super.onStructureFormed();
        heatBank = HeatFurnaceMachine.collectHeatBank(this);
        outputTanks.clear();
        for (IMultiPart part : getParts()) {
            if (part instanceof FluidHatchPartMachine hatch && hatch.tank.getHandlerIO().support(IO.OUT)) {
                outputTanks.add(hatch.tank);
            }
        }
    }

    @Override
    public void onStructureInvalid() {
        super.onStructureInvalid();
        heatBank = HeatBank.empty();
        outputTanks.clear();
        syncedFluidToProduce = 0;
        setActive(false);
        hasNotEnoughHeat = false;
    }

    //////////////////////////////////////
    // ***** Drilling law ******//
    //////////////////////////////////////

    private void performDrilling() {
        Level level = getLevel();
        if (!(level instanceof ServerLevel serverLevel)) return;
        int chunkX = getChunkX();
        int chunkZ = getChunkZ();
        BedrockFluidVeinSavedData data = BedrockFluidVeinSavedData.getOrCreate(serverLevel);

        if (veinFluid == null) {
            veinFluid = data.getFluidInChunk(chunkX, chunkZ);
            if (veinFluid == null) {
                drilledFluid = FluidStack.EMPTY;
                syncedFluidToProduce = 0;
                setActive(false);
                inventoryFull = false;
                return;
            }
            drilledFluid = new FluidStack(veinFluid, 1);
        }

        // Source: drills that cannot work do nothing.
        if (!workingEnabled) return;

        int amount = getFluidToProduce(data, chunkX, chunkZ);
        syncedFluidToProduce = Math.max(0, amount);
        if (amount <= 0) {
            inventoryFull = false;
            return;
        }
        FluidStack output = new FluidStack(veinFluid, amount);

        // Source checkCanDrain order: low heat first, then the whole-yield output simulation.
        // Neither check consumes HU or advances progress.
        if (getHeatStored() <= HEAT_PER_TICK) {
            if (progressTime >= 2) {
                progressTime = getDefinition().isRegressWhenWaiting()
                        ? 1
                        : Math.max(1, progressTime - 2);
                markDirty();
            }
            hasNotEnoughHeat = true;
            return;
        }
        hasNotEnoughHeat = false;

        // The whole yield must fit before any HU is consumed or progress advances. A missing or
        // full output hatch therefore holds the operation instead of voiding it.
        if (!canFillOutput(output)) {
            inventoryFull = true;
            setActive(false);
            return;
        }
        inventoryFull = false;

        changeHeat(-HEAT_PER_TICK);
        setActive(true);

        progressTime++;
        markDirty();
        if (progressTime % MAX_PROGRESS != 0) return;
        progressTime = 0;
        markDirty();

        // Completed operation: fill the already-simulated yield and deplete the vein exactly once.
        fillOutput(output, FluidAction.EXECUTE);
        data.depleteVein(chunkX, chunkZ, 0, false);
    }

    /**
     * Source heat spread over the attached input hatches. The source calls
     * {@code changeHeat(-32)}, which divides evenly; the remainder is assigned to the first
     * containers so one working tick still consumes the full 32 HU whenever the bank can meet
     * the request. Each container clamps its own share.
     */
    private void changeHeat(long amount) {
        List<HeatContainer> containers = getHeatBank().getContainers();
        int count = containers.size();
        if (count == 0) return;
        long share = amount / count;
        long remainder = amount - share * count;
        int extra = (int) Math.abs(remainder);
        int sign = amount < 0 ? -1 : 1;
        for (int index = 0; index < count; index++) {
            long delta = share + (index < extra ? sign : 0L);
            containers.get(index).changeHeat(delta);
        }
    }

    private static int getFluidToProduce(BedrockFluidVeinSavedData data, int chunkX, int chunkZ) {
        int depletedYield = data.getDepletedFluidYield(chunkX, chunkZ);
        int regularYield = data.getFluidYield(chunkX, chunkZ);
        int remainingOperations = data.getOperationsRemaining(chunkX, chunkZ);
        // Saturating long arithmetic: the legacy int product could overflow for huge yields.
        long produced = (long) regularYield * remainingOperations /
                BedrockFluidVeinSavedData.MAXIMUM_VEIN_OPERATIONS;
        produced = Math.max(depletedYield, produced);
        return (int) Math.min(Integer.MAX_VALUE, produced);
    }

    private boolean canFillOutput(FluidStack stack) {
        return fillOutput(stack, FluidAction.SIMULATE) >= stack.getAmount();
    }

    private int fillOutput(FluidStack stack, FluidAction action) {
        int total = stack.getAmount();
        int remaining = total;
        for (NotifiableFluidTank tank : outputTanks) {
            if (remaining <= 0) break;
            FluidStack attempt = stack.copy();
            attempt.setAmount(remaining);
            remaining -= tank.fillInternal(attempt, action);
        }
        return total - remaining;
    }

    //////////////////////////////////////
    // ***** Public state ******//
    //////////////////////////////////////

    /** Chunk X used for the vein lookup, including negative coordinates. */
    public int getChunkX() {
        return Math.floorDiv(getPos().getX(), CHUNK_SIZE);
    }

    /** Source drill width. */
    public int getStructureWidth() {
        return STRUCTURE_WIDTH;
    }

    /** Source drill height. */
    public int getStructureHeight() {
        return STRUCTURE_HEIGHT;
    }

    /** Source drill depth. */
    public int getStructureDepth() {
        return STRUCTURE_DEPTH;
    }

    /** Chunk Z used for the vein lookup, including negative coordinates. */
    public int getChunkZ() {
        return Math.floorDiv(getPos().getZ(), CHUNK_SIZE);
    }

    public int getProgressTime() {
        return progressTime;
    }

    public int getMaxProgress() {
        return MAX_PROGRESS;
    }

    public double getProgressPercent() {
        return progressTime * 1.0 / MAX_PROGRESS;
    }

    public boolean isWorkingEnabled() {
        return workingEnabled;
    }

    public void setWorkingEnabled(boolean workingEnabled) {
        if (this.workingEnabled != workingEnabled) {
            this.workingEnabled = workingEnabled;
            markDirty();
        }
    }

    public boolean isActive() {
        return active;
    }

    private void setActive(boolean active) {
        if (this.active != active) {
            this.active = active;
            markDirty();
        }
    }

    public boolean isWorking() {
        return active && !hasNotEnoughHeat && workingEnabled;
    }

    public boolean isInventoryFull() {
        return inventoryFull;
    }

    /** The currently drilled source fluid, or {@code null} when the chunk has no vein. */
    @Nullable
    public Fluid getDrilledFluid() {
        return veinFluid;
    }

    /** Client-visible drilled fluid stack; empty until the server reacquires the vein. */
    public FluidStack getDrilledFluidStack() {
        return drilledFluid;
    }

    /** Current operation yield, computed from the real saved-data vein entry. */
    public int getFluidToProduce() {
        Level level = getLevel();
        if (!(level instanceof ServerLevel serverLevel)) return 0;
        return getFluidToProduce(BedrockFluidVeinSavedData.getOrCreate(serverLevel), getChunkX(), getChunkZ());
    }

    //////////////////////////////////////
    // ***** Structure ******//
    //////////////////////////////////////

    static BlockPattern pattern(MultiblockMachineDefinition definition) {
        FactoryBlockPattern builder = FactoryBlockPattern.start();
        for (String[] aisle : DRILL_AISLES) {
            builder.aisle(aisle);
        }
        return builder
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                // Source: F = frames(Materials.Steel), P = steel pipe casing, G = grate casing,
                // C = steel solid casing with exactly one heat input and at least one fluid output.
                .where('F', blocks(GTMaterialBlocks.MATERIAL_BLOCKS.get(TagPrefix.frameGt,
                        GTMaterials.Steel).get()))
                .where('P', blocks(GTBlocks.CASING_STEEL_PIPE.get()))
                .where('G', blocks(GTBlocks.CASING_GRATE.get()))
                .where('C', blocks(GTBlocks.CASING_STEEL_SOLID.get())
                        .or(abilities(ThermalMachines.INPUT_HEAT).setExactLimit(1))
                        .or(abilities(PartAbility.EXPORT_FLUIDS).setMinGlobalLimited(1)))
                .where(' ', Predicates.any())
                .build();
    }

    static List<MultiblockShapeInfo> shapeInfos(MultiblockMachineDefinition definition) {
        MultiblockShapeInfo.ShapeInfoBuilder builder = MultiblockShapeInfo.builder();
        for (int index = 0; index < DRILL_AISLES.length; index++) {
            builder.aisle(shapeAisle(index));
        }
        return List.of(builder
                .where('S', definition, Direction.NORTH)
                .where('F', GTMaterialBlocks.MATERIAL_BLOCKS.get(TagPrefix.frameGt,
                        GTMaterials.Steel).get())
                .where('P', GTBlocks.CASING_STEEL_PIPE.get())
                .where('G', GTBlocks.CASING_GRATE.get())
                .where('C', GTBlocks.CASING_STEEL_SOLID.get())
                .where('h', ThermalMachines.LV_HEAT_INPUT_HATCH, Direction.WEST)
                .where('o', GTMachines.FLUID_EXPORT_HATCH[GTValues.LV], Direction.EAST)
                .where(' ', Blocks.AIR)
                .build());
    }

    /**
     * Converts one source aisle into the shape preview. The two chosen casing cells are replaced
     * by the same LV hatches the shipped blueprint uses, at the same physical positions.
     */
    private static String[] shapeAisle(int index) {
        String[] rows = DRILL_AISLES[index].clone();
        if (index == 14 - DRILL_HEAT_Z) {
            rows[DRILL_HEAT_Y] = replace(rows[DRILL_HEAT_Y], 14 - DRILL_HEAT_X, 'h');
            rows[DRILL_OUTPUT_Y] = replace(rows[DRILL_OUTPUT_Y], 14 - DRILL_OUTPUT_X, 'o');
        }
        return rows;
    }

    private static String replace(String row, int index, char symbol) {
        char[] chars = row.toCharArray();
        chars[index] = symbol;
        return new String(chars);
    }

    //////////////////////////////////////
    // ***** Heat consumer ******//
    //////////////////////////////////////

    @Override
    public @NotNull HeatBank getHeatBank() {
        if (heatBank == null) {
            heatBank = HeatBank.empty();
        }
        return heatBank;
    }

    public long getHeatStored() {
        return getHeatBank().getHeatStored();
    }

    public long getHeatCapacity() {
        return getHeatBank().getHeatCapacity();
    }

    public int getTemperature() {
        return getHeatBank().getTemperature();
    }

    //////////////////////////////////////
    // ***** Output safety ******//
    //////////////////////////////////////

    @Override
    public boolean canVoidRecipeOutputs(RecipeCapability<?> capability) {
        return false;
    }

    //////////////////////////////////////
    // ***** Display ******//
    //////////////////////////////////////

    @Override
    public void addDisplayText(List<Component> textList) {
        MultiblockDisplayText.builder(textList, isFormed())
                .setWorkingStatus(workingEnabled, active)
                .addWorkingStatusLine()
                .addProgressLine(progressTime, MAX_PROGRESS, getProgressPercent());
        if (isFormed()) {
            if (drilledFluid.isEmpty()) {
                textList.add(Component.translatable("gtceu.multiblock.fluid_rig.drilled_fluid",
                        Component.translatable("gtceu.multiblock.fluid_rig.no_fluid_in_area")
                                .withStyle(ChatFormatting.RED))
                        .withStyle(ChatFormatting.GRAY));
            } else {
                textList.add(Component.translatable("gtceu.multiblock.fluid_rig.drilled_fluid",
                        drilledFluid.getDisplayName().copy().withStyle(ChatFormatting.GREEN))
                        .withStyle(ChatFormatting.GRAY));
                long amountPerSecond = (long) syncedFluidToProduce * 20L / MAX_PROGRESS;
                textList.add(Component.translatable("gtceu.multiblock.fluid_rig.fluid_amount",
                        Component.literal(FormattingUtil.formatNumbers(amountPerSecond) + " mB/s")
                                .withStyle(ChatFormatting.BLUE))
                        .withStyle(ChatFormatting.GRAY));
            }
            if (inventoryFull) {
                textList.add(Component.translatable("gtceu.multiblock.large_miner.invfull")
                        .withStyle(ChatFormatting.YELLOW));
            }
        }
        HeatFurnaceMachine.addHeatBankDisplayText(textList, getHeatBank(),
                "stellar_quantum_steam.machine.heat_fluid_drill.heat",
                "stellar_quantum_steam.machine.heat_fluid_drill.temperature");
        IDisplayUIMachine.super.addDisplayText(textList);
    }
}
