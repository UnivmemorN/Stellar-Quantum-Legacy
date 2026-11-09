package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.IVoidable;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.api.GTValues;

import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import com.lowdragmc.lowdraglib.utils.BlockInfo;

import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.HeatContainer;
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

import java.util.List;

import javax.annotation.ParametersAreNonnullByDefault;

import static com.gregtechceu.gtceu.api.pattern.Predicates.abilities;
import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;

/**
 * GTSteam 1.9 heat radiator, ported as a no-recipe heat consumer.
 *
 * <p>The source structure is a one-block-deep flat plane. Its width is
 * {@code 2 * radius + 1} with radius 1..5 (width 3..11), its total height is
 * {@code bodyHeight + 2} with body height 1..15, the whole outer border and the bottom/top rows
 * are steel solid casing, and the interior of the body rows is the BASIC serpentine element. The
 * controller stands in the centre of the bottom row.</p>
 *
 * <p>The port does <strong>not</strong> copy the source's 16-block farthest scan. Instead every
 * candidate radius/body pair is checked cell by cell, so unrelated casings outside the plane can
 * never widen it, missing borders are rejected and every out-of-range layout returns an
 * impossible pattern. The largest fully matching candidate is selected, which makes a 5-wide
 * radiator unmistakably different from a 3-wide one.</p>
 *
 * <p>Every tick the first input heat container that holds heat is charged
 * {@code -(area * 8)} HU, where {@code area = bodyHeight * (2 * radius - 1)}. The negative change
 * is clamped by that single {@link HeatContainer}, exactly like the source hatch loop; the whole
 * bank is never drained across ports and the control temperature is never lowered directly.
 * Fluid import and export hatches are still required by the source structure even though the
 * radiator does not process fluid. The source has no working-enabled state and no recipe logic,
 * so the radiator always radiates while formed.</p>
 *
 * <p>The default north-facing {@code structures/heat_radiator.nbt} is the minimal 3x3x1 plane:
 * controller at {@code (1,0,0)}, LV heat input hatch at {@code (0,0,0)} facing north, LV fluid
 * import hatch at {@code (0,1,0)} facing north, LV fluid export hatch at {@code (2,1,0)} facing
 * north, steel casing at the other five border cells and BASIC serpentine at {@code (1,1,0)}.
 * The {@link #shapeInfos(MultiblockMachineDefinition)} preview contains that minimal plane and
 * the next larger 7-wide x 5-tall variant.</p>
 */
@ParametersAreNonnullByDefault
public final class HeatRadiatorMachine extends MultiblockControllerMachine
        implements IHeatConsumer, IDisplayUIMachine, IVoidable {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            HeatRadiatorMachine.class, MultiblockControllerMachine.MANAGED_FIELD_HOLDER);

    public static final int MIN_RADIUS = 1;
    public static final int MAX_RADIUS = 5;
    public static final int MIN_BODY_HEIGHT = 1;
    public static final int MAX_BODY_HEIGHT = 15;
    public static final int DEFAULT_RADIUS = 1;
    public static final int DEFAULT_BODY_HEIGHT = 1;

    @Persisted
    @DescSynced
    private int radius;
    @Persisted
    @DescSynced
    private int bodyHeight;
    @Persisted
    @DescSynced
    private int area;

    @Nullable
    private HeatBank heatBank;
    @Nullable
    private TickableSubscription tickSubscription;
    @Nullable
    private BlockPattern cachedPattern;
    @Nullable
    private Dimensions cachedDimensions;

    public HeatRadiatorMachine(IMachineBlockEntity holder) {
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
        if (level == null || level.isClientSide || !isFormed() || area <= 0) return;
        for (HeatContainer container : getHeatBank().getContainers()) {
            if (container.getHeatStored() > 0L) {
                // Source: heatHatch.changeHeat(-area * 8L); the container clamps the request at
                // its own stored HU, so the remaining ports are untouched.
                container.changeHeat(-(long) area * 8L);
                return;
            }
        }
    }

    //////////////////////////////////////
    // ***** Structure ******//
    //////////////////////////////////////

    /** Detected plane radius (1..5), or 0 while no complete valid plane matches. */
    public int getRadius() {
        return radius;
    }

    /** Detected body height (1..15), or 0 while no complete valid plane matches. */
    public int getBodyHeight() {
        return bodyHeight;
    }

    /** Full plane width: {@code 2 * radius + 1}. */
    public int getStructureWidth() {
        return radius > 0 ? radius * 2 + 1 : 0;
    }

    /** Full plane height including the bottom and top steel rows: {@code bodyHeight + 2}. */
    public int getStructureHeight() {
        return bodyHeight > 0 ? bodyHeight + 2 : 0;
    }

    /** Source radiating area: {@code bodyHeight * (2 * radius - 1)}. */
    public int getArea() {
        return area;
    }

    @Override
    public BlockPattern getPattern() {
        Dimensions dimensions = detectDimensions();
        synchronized (this) {
            if (dimensions == null) {
                cachedPattern = null;
                cachedDimensions = null;
                return impossiblePattern(getDefinition());
            }
            if (cachedPattern == null || !dimensions.equals(cachedDimensions)) {
                cachedPattern = createPattern(getDefinition(), dimensions.radius(), dimensions.bodyHeight());
                cachedDimensions = dimensions;
            }
            return cachedPattern;
        }
    }

    @Override
    public void onStructureFormed() {
        Dimensions dimensions = detectDimensions();
        if (dimensions == null) {
            // GTM only calls this after a successful match, but a race with a broken border must
            // still clear the native formed flag instead of leaving a formed controller.
            onStructureInvalid();
            return;
        }
        radius = dimensions.radius();
        bodyHeight = dimensions.bodyHeight();
        area = bodyHeight * (2 * radius - 1);
        super.onStructureFormed();
        heatBank = HeatFurnaceMachine.collectHeatBank(this);
    }

    @Override
    public void onStructureInvalid() {
        super.onStructureInvalid();
        radius = 0;
        bodyHeight = 0;
        area = 0;
        heatBank = HeatBank.empty();
        cachedPattern = null;
        cachedDimensions = null;
    }

    @Nullable
    private Dimensions detectDimensions() {
        Level level = getLevel();
        Direction front = getFrontFacing();
        if (level == null || front.getAxis() == Direction.Axis.Y) return null;
        // Pattern characters increase towards RelativeDirection.LEFT, which is the physical left
        // when looking along the controller front.
        Direction left = front.getCounterClockWise();
        BlockPos origin = getPos();
        Dimensions best = null;
        int bestArea = -1;
        for (int candidateRadius = MIN_RADIUS; candidateRadius <= MAX_RADIUS; candidateRadius++) {
            for (int candidateBody = MIN_BODY_HEIGHT; candidateBody <= MAX_BODY_HEIGHT; candidateBody++) {
                int candidateArea = candidateBody * (2 * candidateRadius - 1);
                // Only a larger fully typed candidate may replace a smaller one, so a plane that
                // is also readable as its inner 3 columns still keeps its real outer border.
                if (candidateArea <= bestArea) continue;
                if (matches(level, origin, left, candidateRadius, candidateBody)) {
                    best = new Dimensions(candidateRadius, candidateBody);
                    bestArea = candidateArea;
                }
            }
        }
        return best;
    }

    private boolean matches(Level level, BlockPos origin, Direction left, int candidateRadius,
                            int candidateBody) {
        int height = candidateBody + 2;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int vertical = 0; vertical < height; vertical++) {
            for (int lateral = -candidateRadius; lateral <= candidateRadius; lateral++) {
                cursor.set(origin.getX() + left.getStepX() * lateral,
                        origin.getY() + vertical,
                        origin.getZ() + left.getStepZ() * lateral);
                BlockState state = level.getBlockState(cursor);
                if (!matchesCell(level, cursor, state, lateral, vertical, candidateRadius, height)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean matchesCell(Level level, BlockPos pos, BlockState state, int lateral, int vertical,
                                int candidateRadius, int height) {
        if (vertical == 0) {
            if (lateral == 0) {
                return state.is(getDefinition().getBlock());
            }
            return isCasingOrHatch(level, pos, state);
        }
        if (vertical == height - 1) {
            return isCasingOrHatch(level, pos, state);
        }
        if (Math.abs(lateral) == candidateRadius) {
            return isCasingOrHatch(level, pos, state);
        }
        return state.is(HeatUtilityBlocks.BASIC_SERPENTINE.get());
    }

    /**
     * The typed preselection accepts the steel casing or any multiblock part; the native pattern
     * predicate then accepts only the source abilities, so an unrelated part cannot form a
     * radiator by itself.
     */
    private static boolean isCasingOrHatch(Level level, BlockPos pos, BlockState state) {
        if (state.is(GTBlocks.CASING_STEEL_SOLID.get())) return true;
        BlockEntity blockEntity = level.getBlockEntity(pos);
        return blockEntity instanceof IMachineBlockEntity holder &&
                holder.getMetaMachine() instanceof IMultiPart;
    }

    /**
     * Default minimal pattern, exposed package-locally for the shared registration builder. The
     * running controller always uses the dynamically detected plane instead.
     */
    static BlockPattern pattern(MultiblockMachineDefinition definition) {
        return createPattern(definition, DEFAULT_RADIUS, DEFAULT_BODY_HEIGHT);
    }

    static BlockPattern createPattern(MultiblockMachineDefinition definition, int planeRadius,
                                      int planeBodyHeight) {
        int height = planeBodyHeight + 2;
        FactoryBlockPattern builder = FactoryBlockPattern.start();
        String[] rows = new String[height];
        for (int vertical = 0; vertical < height; vertical++) {
            rows[vertical] = row(planeRadius, height, vertical);
        }
        builder.aisle(rows);
        return builder
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                // Source globalAbilityLimit(INPUT_HEAT, 1, -1): at least one, no upper bound.
                .where('H', blocks(GTBlocks.CASING_STEEL_SOLID.get())
                        .or(abilities(ThermalMachines.INPUT_HEAT).setMinGlobalLimited(1)))
                // Source globalAbilityLimit(IMPORT_FLUIDS/EXPORT_FLUIDS, 1, -1).
                .where('F', blocks(GTBlocks.CASING_STEEL_SOLID.get())
                        .or(abilities(PartAbility.IMPORT_FLUIDS).setMinGlobalLimited(1))
                        .or(abilities(PartAbility.EXPORT_FLUIDS).setMinGlobalLimited(1)))
                .where('R', blocks(HeatUtilityBlocks.BASIC_SERPENTINE.get()))
                .build();
    }

    private static String row(int planeRadius, int height, int vertical) {
        StringBuilder row = new StringBuilder(planeRadius * 2 + 1);
        for (int lateral = -planeRadius; lateral <= planeRadius; lateral++) {
            row.append(cell(lateral, vertical, planeRadius, height));
        }
        return row.toString();
    }

    private static char cell(int lateral, int vertical, int planeRadius, int height) {
        if (vertical == 0) {
            return lateral == 0 ? 'S' : 'H';
        }
        if (vertical == height - 1) {
            return 'H';
        }
        return Math.abs(lateral) == planeRadius ? 'F' : 'R';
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

    /** The default 3-wide x 3-tall plane and the next larger 7-wide x 5-tall variant. */
    static List<MultiblockShapeInfo> shapeInfos(MultiblockMachineDefinition definition) {
        return List.of(
                shapeInfo(definition, DEFAULT_RADIUS, DEFAULT_BODY_HEIGHT),
                shapeInfo(definition, 3, 3));
    }

    private static MultiblockShapeInfo shapeInfo(MultiblockMachineDefinition definition, int planeRadius,
                                                 int planeBodyHeight) {
        int height = planeBodyHeight + 2;
        MultiblockShapeInfo.ShapeInfoBuilder builder = MultiblockShapeInfo.builder();
        String[] rows = new String[height];
        for (int vertical = 0; vertical < height; vertical++) {
            rows[vertical] = shapeRow(planeRadius, height, vertical);
        }
        builder.aisle(rows);
        return builder
                .where('S', definition, Direction.NORTH)
                .where('H', GTBlocks.CASING_STEEL_SOLID.getDefaultState())
                .where('F', GTBlocks.CASING_STEEL_SOLID.getDefaultState())
                .where('R', HeatUtilityBlocks.BASIC_SERPENTINE.getDefaultState())
                .where('h', ThermalMachines.LV_HEAT_INPUT_HATCH, Direction.NORTH)
                .where('i', GTMachines.FLUID_IMPORT_HATCH[GTValues.LV], Direction.NORTH)
                .where('o', GTMachines.FLUID_EXPORT_HATCH[GTValues.LV], Direction.NORTH)
                .where(' ', Blocks.AIR.defaultBlockState())
                .build();
    }

    private static String shapeRow(int planeRadius, int height, int vertical) {
        StringBuilder row = new StringBuilder(planeRadius * 2 + 1);
        for (int lateral = -planeRadius; lateral <= planeRadius; lateral++) {
            char symbol = cell(lateral, vertical, planeRadius, height);
            if (vertical == 0 && lateral == -planeRadius) {
                symbol = 'h';
            } else if (vertical == 1 && lateral == -planeRadius) {
                symbol = 'i';
            } else if (vertical == 1 && lateral == planeRadius) {
                symbol = 'o';
            }
            row.append(symbol);
        }
        return row.toString();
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
        if (radius > 0 && bodyHeight > 0) {
            textList.add(Component.translatable("stellar_quantum_steam.machine.heat_radiator.size",
                    getStructureWidth(), getStructureHeight(), area));
        }
        HeatFurnaceMachine.addHeatBankDisplayText(textList, getHeatBank(),
                "stellar_quantum_steam.machine.heat_radiator.heat",
                "stellar_quantum_steam.machine.heat_radiator.temperature");
        IDisplayUIMachine.super.addDisplayText(textList);
    }

    private record Dimensions(int radius, int bodyHeight) {}
}
