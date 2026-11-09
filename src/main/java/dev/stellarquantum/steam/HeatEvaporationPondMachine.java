package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockDisplayText;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;

import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import com.lowdragmc.lowdraglib.utils.BlockInfo;

import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.IHeatConsumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.ParametersAreNonnullByDefault;

import static com.gregtechceu.gtceu.api.pattern.Predicates.abilities;
import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;

/**
 * GTSteam 1.9 heat evaporation pond, ported to the native HU recipe model.
 *
 * <p>The structure is a solid square pond. Tier 1..5 have size {@code 2 * tier + 3}
 * (5, 7, 9, 11, 13), are always two blocks high and are always square. The controller sits in
 * the second row from the front at {@code (center, 1, 1)}; the bottom outer ring at {@code z = 0}
 * is still a steel firebox. Physical classification, with the controller facing north:</p>
 * <ul>
 *     <li>{@code y = 0}: perimeter (x or z 0 / S-1) is steel firebox, the inner
 *     {@code 2..S-3} square is the dirt evaporation bed, the remaining bottom cells are steel
 *     solid casing;</li>
 *     <li>{@code y = 1}: the outer perimeter is ANY (air or any block), the inner border
 *     {@code x/z = 1 / S-2} is steel solid casing, the interior is ANY, and the controller is at
 *     {@code (center, 1, 1)}.</li>
 * </ul>
 *
 * <p>The pattern is detected from the actual typed geometry instead of the source 16-block
 * farthest scan, so unrelated casings outside the pond can never widen it. Only a complete
 * square of a valid tier and an exact firebox/bed/casing layout is accepted; rectangular or
 * off-range layouts return an impossible pattern and never form.</p>
 *
 * <p>Casing cells accept at most two item output buses, one item input bus, two fluid output
 * hatches, one fluid input hatch and exactly one addon heat input hatch. No energy hatch is
 * accepted: HU is the only energy input. The nominal parallel limit is
 * {@code 1 << (tier - 1)} and is owned by {@link EvaporationProcessing}.</p>
 */
@ParametersAreNonnullByDefault
public final class HeatEvaporationPondMachine extends WorkableMultiblockMachine implements IHeatConsumer,
        IDisplayUIMachine {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            HeatEvaporationPondMachine.class, WorkableMultiblockMachine.MANAGED_FIELD_HOLDER);

    public static final int MIN_TIER = 1;
    public static final int MAX_TIER = 5;
    public static final int DEFAULT_TIER = 1;

    private static final char CONTROLLER = 'S';
    private static final char CASING = 'C';
    private static final char FIREBOX = 'F';
    private static final char BED = 'B';
    private static final char ANY = '#';

    @Persisted
    @DescSynced
    private int pondTier;

    @Nullable
    private HeatBank heatBank;
    @Nullable
    private BlockPattern cachedPattern;
    private int cachedTier = -1;

    public HeatEvaporationPondMachine(IMachineBlockEntity holder) {
        super(holder);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    //////////////////////////////////////
    // ***** Structure ******//
    //////////////////////////////////////

    /**
     * The tier at which the current typed geometry was detected, or zero when the pond is not a
     * complete valid square of a supported tier.
     */
    public int getPondTier() {
        return pondTier;
    }

    /** Legacy source parallel limit: {@code 2^(tier - 1)}. */
    public int getParallelLimit() {
        return pondTier >= MIN_TIER && pondTier <= MAX_TIER ? 1 << (pondTier - 1) : 1;
    }

    public static int sizeForTier(int tier) {
        return tier * 2 + 3;
    }

    @Override
    public BlockPattern getPattern() {
        int tier = detectTier();
        synchronized (this) {
            if (tier < MIN_TIER || tier > MAX_TIER) {
                cachedPattern = null;
                cachedTier = -1;
                return impossiblePattern(getDefinition());
            }
            if (cachedPattern == null || cachedTier != tier) {
                cachedPattern = createPattern(getDefinition(), tier);
                cachedTier = tier;
            }
            return cachedPattern;
        }
    }

    @Override
    public void onStructureFormed() {
        int tier = detectTier();
        if (tier < MIN_TIER || tier > MAX_TIER) {
            // GTM only calls this after a successful match, but a race with a broken wall must
            // still clear the native formed flag instead of leaving a formed controller.
            onStructureInvalid();
            return;
        }
        pondTier = tier;
        super.onStructureFormed();
        heatBank = HeatFurnaceMachine.collectHeatBank(this);
    }

    @Override
    public void onStructureInvalid() {
        super.onStructureInvalid();
        pondTier = 0;
        heatBank = HeatBank.empty();
        cachedPattern = null;
        cachedTier = -1;
    }

    private int detectTier() {
        Level level = getLevel();
        Direction front = getFrontFacing();
        if (level == null || front.getAxis() == Direction.Axis.Y) {
            return 0;
        }
        for (int tier = MIN_TIER; tier <= MAX_TIER; tier++) {
            if (matchesTier(level, front, tier)) {
                return tier;
            }
        }
        return 0;
    }

    /**
     * Full typed-geometry check of one candidate tier. Every expected cell is verified, so a
     * larger or smaller pond never matches a neighbouring tier and unrelated casings outside the
     * 5..13 square are never read.
     */
    private boolean matchesTier(Level level, Direction front, int tier) {
        int size = sizeForTier(tier);
        int center = size / 2;
        Direction right = front.getClockWise();
        BlockPos origin = getPos();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int z = 0; z < size; z++) {
            int forward = 1 - z;
            for (int x = 0; x < size; x++) {
                int lateral = x - center;
                for (int y = 0; y <= 1; y++) {
                    // Row index 1 is the controller layer, so the bottom row is at y - 1.
                    cursor.set(origin.getX() + right.getStepX() * lateral + front.getStepX() * forward,
                            origin.getY() + y - 1,
                            origin.getZ() + right.getStepZ() * lateral + front.getStepZ() * forward);
                    BlockState state = level.getBlockState(cursor);
                    if (!matchesCell(level, cursor, state, x, y, z, size, center)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private boolean matchesCell(Level level, BlockPos pos, BlockState state, int x, int y, int z,
                                int size, int center) {
        if (y == 0) {
            if (x == 0 || x == size - 1 || z == 0 || z == size - 1) {
                return state.is(GTBlocks.FIREBOX_STEEL.get());
            }
            if (x >= 2 && x <= size - 3 && z >= 2 && z <= size - 3) {
                return state.is(EvaporationBlocks.DIRT_EVAPORATION_BED.get());
            }
            return isCasingOrHatch(level, pos, state);
        }
        if (x == center && z == 1) {
            return state.is(getDefinition().getBlock());
        }
        if (x == 0 || x == size - 1 || z == 0 || z == size - 1) {
            // Source any(): air and every arbitrary block are accepted.
            return true;
        }
        if (x == 1 || x == size - 2 || z == 1 || z == size - 2) {
            return isCasingOrHatch(level, pos, state);
        }
        return true;
    }

    /**
     * Casing cells of a candidate tier accept the steel casing or a multiblock part. This is only
     * the tier preselection; the native pattern predicate then accepts just the allowed
     * abilities, so an unrelated part can never form the pond by itself.
     */
    private static boolean isCasingOrHatch(Level level, BlockPos pos, BlockState state) {
        if (state.is(GTBlocks.CASING_STEEL_SOLID.get())) {
            return true;
        }
        BlockEntity blockEntity = level.getBlockEntity(pos);
        return blockEntity instanceof IMachineBlockEntity holder &&
                holder.getMetaMachine() instanceof IMultiPart;
    }

    /**
     * Default tier-1 pattern, exposed package-locally for the shared registration builder. The
     * running controller always uses the dynamically detected tier instead.
     */
    static BlockPattern pattern(MultiblockMachineDefinition definition) {
        return createPattern(definition, DEFAULT_TIER);
    }

    static BlockPattern createPattern(MultiblockMachineDefinition definition, int tier) {
        int size = sizeForTier(tier);
        int center = size / 2;
        FactoryBlockPattern builder = FactoryBlockPattern.start();
        // First aisle is the back, last aisle is the front (z = 0), exactly as in the shipped
        // north-facing blueprints. The controller is in the second-to-last aisle (z = 1).
        for (int z = size - 1; z >= 0; z--) {
            builder.aisle(row(size, center, z, 0), row(size, center, z, 1));
        }
        return builder
                .where(CONTROLLER, Predicates.controller(blocks(definition.getBlock())))
                .where(CASING, blocks(GTBlocks.CASING_STEEL_SOLID.get())
                        .or(abilities(ThermalMachines.INPUT_HEAT).setExactLimit(1))
                        .or(abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(2))
                        .or(abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(1))
                        .or(abilities(PartAbility.EXPORT_FLUIDS).setMaxGlobalLimited(2))
                        .or(abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(1)))
                .where(FIREBOX, blocks(GTBlocks.FIREBOX_STEEL.get()))
                .where(BED, blocks(EvaporationBlocks.DIRT_EVAPORATION_BED.get()))
                // The source any(): air and every arbitrary block are accepted.
                .where(ANY, Predicates.any())
                .build();
    }

    private static String row(int size, int center, int z, int y) {
        StringBuilder row = new StringBuilder(size);
        for (int x = 0; x < size; x++) {
            row.append(cell(x, y, z, size, center));
        }
        return row.toString();
    }

    private static char cell(int x, int y, int z, int size, int center) {
        if (y == 0) {
            if (x == 0 || x == size - 1 || z == 0 || z == size - 1) {
                return FIREBOX;
            }
            if (x >= 2 && x <= size - 3 && z >= 2 && z <= size - 3) {
                return BED;
            }
            return CASING;
        }
        if (x == center && z == 1) {
            return CONTROLLER;
        }
        if (x == 0 || x == size - 1 || z == 0 || z == size - 1) {
            return ANY;
        }
        if (x == 1 || x == size - 2 || z == 1 || z == size - 2) {
            return CASING;
        }
        return ANY;
    }

    private static BlockPattern impossiblePattern(MultiblockMachineDefinition definition) {
        // A controller symbol plus one always-false cell: the pattern has a controller origin for
        // GTM's center discovery and can never match any world state.
        return FactoryBlockPattern.start()
                .aisle("SX")
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                .where('X', Predicates.custom(state -> false, () -> new BlockInfo[0]))
                .build();
    }

    //////////////////////////////////////
    // ***** EMI shape infos ******//
    //////////////////////////////////////

    /** All five tier shape infos, exported for the registration builder. */
    public static List<MultiblockShapeInfo> shapeInfos(MultiblockMachineDefinition definition) {
        List<MultiblockShapeInfo> shapes = new ArrayList<>(MAX_TIER - MIN_TIER + 1);
        for (int tier = MIN_TIER; tier <= MAX_TIER; tier++) {
            shapes.add(shapeInfo(definition, tier));
        }
        return shapes;
    }

    private static MultiblockShapeInfo shapeInfo(MultiblockMachineDefinition definition, int tier) {
        int size = sizeForTier(tier);
        int center = size / 2;
        MultiblockShapeInfo.ShapeInfoBuilder builder = MultiblockShapeInfo.builder();
        for (int z = size - 1; z >= 0; z--) {
            builder.aisle(shapeRow(size, center, z, 0), shapeRow(size, center, z, 1));
        }
        return builder
                .where(CONTROLLER, definition, Direction.NORTH)
                .where(CASING, GTBlocks.CASING_STEEL_SOLID.getDefaultState())
                .where(FIREBOX, GTBlocks.FIREBOX_STEEL.getDefaultState())
                .where(BED, EvaporationBlocks.DIRT_EVAPORATION_BED.getDefaultState())
                .where(ANY, Blocks.AIR.defaultBlockState())
                .where('H', ThermalMachines.LV_HEAT_INPUT_HATCH, Direction.DOWN)
                .where('O', GTMachines.ITEM_EXPORT_BUS[GTValues.LV], Direction.NORTH)
                .where('I', GTMachines.FLUID_IMPORT_HATCH[GTValues.LV], Direction.NORTH)
                .build();
    }

    private static String shapeRow(int size, int center, int z, int y) {
        char[] row = new char[size];
        for (int x = 0; x < size; x++) {
            row[x] = cell(x, y, z, size, center);
        }
        if (y == 0 && z == 1) {
            row[1] = 'H';
        }
        if (y == 1 && z == 1) {
            row[1] = 'O';
            row[size - 2] = 'I';
        }
        return new String(row);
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

    public int getTemperature() {
        return getHeatBank().getTemperature();
    }

    public long getHeatStored() {
        return getHeatBank().getHeatStored();
    }

    public long getHeatCapacity() {
        return getHeatBank().getHeatCapacity();
    }

    //////////////////////////////////////
    // ***** Recipe output safety ******//
    //////////////////////////////////////

    /**
     * Never void recipe outputs: when the output bus is full or missing, all four chanced salt
     * outputs must stay pending instead of being silently discarded by a VOID_ITEMS cover.
     */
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
                .setWorkingStatus(recipeLogic.isWorkingEnabled(), recipeLogic.isActive())
                .addWorkingStatusLine()
                .addProgressLine(recipeLogic);
        if (pondTier >= MIN_TIER && pondTier <= MAX_TIER) {
            textList.add(Component.translatable(
                    "stellar_quantum_steam.machine.heat_evaporation_pond.tier",
                    pondTier, getParallelLimit()));
        }
        HeatFurnaceMachine.addHeatBankDisplayText(textList, getHeatBank(),
                "stellar_quantum_steam.machine.heat_evaporation_pond.heat",
                "stellar_quantum_steam.machine.heat_evaporation_pond.temperature");
        IDisplayUIMachine.super.addDisplayText(textList);
    }
}
