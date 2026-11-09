package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.lowdragmc.lowdraglib.utils.BlockInfo;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

/**
 * Structure geometry for the GTSteam 1.9 heat steam boiler, independent of the pending runtime
 * resource policy.
 *
 * <p>The boiler is a hollow box of {@link UtilityBlocks#TANK_WALL} whose controller sits at the
 * centre of the <strong>front bottom edge</strong>, facing north (physical {@code z = 0}). The
 * left-to-right physical X length is odd; the front-to-back physical Z width and the physical Y
 * height may be even. All three extents are {@code 3..15}. The interior is air only. The shell is
 * classified exactly like the source:</p>
 * <ul>
 *     <li>{@link CellType#EDGE}: at least two boundary coordinates (e.g. a corner or the bottom
 *     front row). Must be tank wall.</li>
 *     <li>{@link CellType#FACE}: exactly one boundary coordinate. Accepts tank wall, vanilla
 *     glass, fluid import/export hatches and heat input hatches.</li>
 *     <li>{@link CellType#INTERIOR}: air only.</li>
 * </ul>
 *
 * <p>The controller is the one permitted edge cell. Fluid and heat hatches are therefore only
 * accepted on face cells. The source ability limits per face type are preserved:
 * {@code 1..minSize} fluid imports, {@code 1..minSize} fluid exports and
 * {@code 1..2 * minSize} heat inputs. No energy hatch, item bus, maintenance hatch or muffler is
 * accepted.</p>
 *
 * <p>Detection follows the large fluid tank / solar boiler scan: four bounded rays from the
 * controller (left, right, back, up) find the nearest closure, then every shell, face, interior
 * and controller cell is validated cell by cell. It never scans for an unrelated outer wall and
 * never brute-forces every one of the 1183 legal dimensions. The native {@link BlockPattern} then
 * re-checks the real abilities and their global counts.</p>
 *
 * <p>This helper is intentionally runtime-free: it does not cache a detected {@link Dimensions},
 * hold fluids/heat, or implement explosions. The future {@code HeatSteamBoilerMachine} owns those
 * concerns and calls {@link #detect(MetaMachine)} from its async-safe pattern scan.</p>
 */
public final class HeatSteamBoilerStructure {

    public static final int MIN_SIZE = 3;
    public static final int MAX_SIZE = 15;
    public static final int DEFAULT_SIZE = 3;
    /** Source max lateral radius (8) gives the maximum odd length of 15. */
    private static final int MAX_LATERAL = UtilityStructure.MAX_LATERAL;
    private static final int MAX_AXIS = UtilityStructure.MAX_AXIS;

    /** Pattern relative directions copied from the tested large fluid tank orientation. */
    private static final RelativeDirection[] STRUCTURE_DIR = {
            RelativeDirection.LEFT, RelativeDirection.UP, RelativeDirection.FRONT
    };

    /** One valid boiler size. {@code length} must be odd. */
    public static final Dimensions DEFAULT_DIMENSIONS = new Dimensions(
            DEFAULT_SIZE, DEFAULT_SIZE, DEFAULT_SIZE);

    /** Preview sizes: the default 3x3x3 cube and length 5 / width 4 / height 3 (NBT size [5,3,4]). */
    private static final Dimensions RECTANGULAR_PREVIEW = new Dimensions(5, 4, 3);

    /** Inclusive legal ranges for every detected dimension. */
    public static final ShapeBounds SHAPE_BOUNDS = new ShapeBounds(
            MIN_SIZE, MAX_SIZE, MIN_SIZE, MAX_SIZE, MIN_SIZE, MAX_SIZE);

    private HeatSteamBoilerStructure() {}

    //////////////////////////////////////
    // ***** Dimensions ******//
    //////////////////////////////////////

    /**
     * A fully validated boiler extent.
     *
     * @param length physical left-to-right size (X), odd and {@code 3..15}
     * @param width  physical front-to-back size (Z), {@code 3..15}
     * @param height physical bottom-to-top size (Y), {@code 3..15}
     */
    public record Dimensions(int length, int width, int height) {

        public Dimensions {
            if (length < MIN_SIZE || length > MAX_SIZE || (length & 1) == 0) {
                throw new IllegalArgumentException(
                        "boiler length must be odd in " + MIN_SIZE + ".." + MAX_SIZE + ": " + length);
            }
            if (width < MIN_SIZE || width > MAX_SIZE) {
                throw new IllegalArgumentException(
                        "boiler width must be in " + MIN_SIZE + ".." + MAX_SIZE + ": " + width);
            }
            if (height < MIN_SIZE || height > MAX_SIZE) {
                throw new IllegalArgumentException(
                        "boiler height must be in " + MIN_SIZE + ".." + MAX_SIZE + ": " + height);
            }
        }

        /** Source {@code capacity = (height - 2) * (width - 2) * (length - 2)}. */
        public int interiorCapacity() {
            return (length - 2) * (width - 2) * (height - 2);
        }

        /** Smallest extent; the source uses it as the per-face ability limit. */
        public int minSize() {
            return Math.min(length, Math.min(width, height));
        }
    }

    /** Inclusive bounds for the three extents. */
    public record ShapeBounds(int minLength, int maxLength,
                              int minWidth, int maxWidth,
                              int minHeight, int maxHeight) {

        public boolean contains(Dimensions dimensions) {
            return dimensions.length() >= minLength && dimensions.length() <= maxLength &&
                    dimensions.width() >= minWidth && dimensions.width() <= maxWidth &&
                    dimensions.height() >= minHeight && dimensions.height() <= maxHeight;
        }
    }

    /** The four structural cell classes of the source boiler. */
    public enum CellType {
        /** Front bottom edge centre: the controller block itself. */
        CONTROLLER,
        /** Two or more boundary coordinates: tank wall only. */
        EDGE,
        /** Exactly one boundary coordinate: wall, glass or an allowed hatch. */
        FACE,
        /** Air inside the boiler. */
        INTERIOR
    }

    public static ShapeBounds shapeBounds() {
        return SHAPE_BOUNDS;
    }

    /**
     * Source cell classifier. {@code lateral} is the signed left/right offset from the controller
     * (the controller is at {@code lateral = 0}), {@code vertical} is the local y offset and
     * {@code back} is the distance behind the controller's front plane ({@code back = 0} is the
     * front plane).
     */
    public static @NotNull CellType classifyCell(Dimensions dimensions,
                                                int lateral,
                                                int vertical,
                                                int back) {
        if (back == 0 && vertical == 0 && lateral == 0) {
            return CellType.CONTROLLER;
        }
        int boundaryCount = 0;
        if (back == 0 || back == dimensions.width() - 1) boundaryCount++;
        if (vertical == 0 || vertical == dimensions.height() - 1) boundaryCount++;
        if (Math.abs(lateral) == dimensions.length() / 2) boundaryCount++;
        if (boundaryCount >= 2) return CellType.EDGE;
        if (boundaryCount == 1) return CellType.FACE;
        return CellType.INTERIOR;
    }

    //////////////////////////////////////
    // ***** Detection ******//
    //////////////////////////////////////

    /**
     * Detect the complete boiler around the controller, or return {@code null} when the current
     * shell is not an exact legal boiler.
     *
     * <p>The scan is bounded: the first non-shell cell on each axis closes the candidate extent.
     * A complete typed validation then checks every cell, so the result is never widened by an
     * unrelated casing outside the nearest shell. The controller's front must be horizontal.</p>
     */
    public static @Nullable Dimensions detect(@NotNull MetaMachine controller) {
        Level level = controller.getLevel();
        Direction front = controller.getFrontFacing();
        if (level == null || front.getAxis() == Direction.Axis.Y) return null;

        Predicate<BlockState> shell = state ->
                state.is(UtilityBlocks.TANK_WALL.get()) || state.is(Blocks.GLASS);
        BlockPos origin = controller.getPos();
        int left = UtilityStructure.scan(level, origin, front.getCounterClockWise(),
                MAX_LATERAL, shell);
        int right = UtilityStructure.scan(level, origin, front.getClockWise(),
                MAX_LATERAL, shell);
        int back = UtilityStructure.scan(level, origin, front.getOpposite(), MAX_AXIS, shell);
        int up = UtilityStructure.scan(level, origin, Direction.UP, MAX_AXIS, shell);
        if (left <= 0 || right <= 0 || back <= 0 || up <= 0) return null;

        int length = left + right - 1;
        if (length < MIN_SIZE || length > MAX_SIZE || (length & 1) == 0) return null;
        if (back < MIN_SIZE || back > MAX_SIZE || up < MIN_SIZE || up > MAX_SIZE) return null;

        Dimensions dimensions = new Dimensions(length, back, up);
        return matches(controller, level, front, dimensions) ? dimensions : null;
    }

    /**
     * Full typed validation of one candidate extent. Every cell is checked; the left/right scans
     * only propose the extent, they never replace this validation.
     */
    public static boolean matches(@NotNull MetaMachine controller,
                                  @NotNull Dimensions dimensions) {
        Level level = controller.getLevel();
        Direction front = controller.getFrontFacing();
        if (level == null || front.getAxis() == Direction.Axis.Y) return false;
        return matches(controller, level, front, dimensions);
    }

    private static boolean matches(MetaMachine controller,
                                   Level level,
                                   Direction front,
                                   Dimensions dimensions) {
        Direction east = front.getClockWise();
        Direction backDirection = front.getOpposite();
        BlockPos origin = controller.getPos();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int center = dimensions.length() / 2;
        var controllerBlock = controller.getBlockState().getBlock();

        for (int back = 0; back < dimensions.width(); back++) {
            for (int y = 0; y < dimensions.height(); y++) {
                for (int lateral = -center; lateral <= center; lateral++) {
                    cursor.set(
                            origin.getX() + east.getStepX() * lateral +
                                    backDirection.getStepX() * back,
                            origin.getY() + y,
                            origin.getZ() + east.getStepZ() * lateral +
                                    backDirection.getStepZ() * back);
                    BlockState state = level.getBlockState(cursor);
                    CellType type = classifyCell(dimensions, lateral, y, back);
                    if (!matchesCell(level, cursor, state, controllerBlock, type)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static boolean matchesCell(Level level,
                                       BlockPos pos,
                                       BlockState state,
                                       Block controllerBlock,
                                       CellType type) {
        switch (type) {
            case CONTROLLER:
                return state.is(controllerBlock);
            case EDGE:
                return state.is(UtilityBlocks.TANK_WALL.get());
            case FACE:
                return state.is(UtilityBlocks.TANK_WALL.get()) ||
                        state.is(Blocks.GLASS) ||
                        UtilityStructure.isMultiblockPart(level, pos);
            case INTERIOR:
                return state.isAir();
            default:
                return false;
        }
    }

    //////////////////////////////////////
    // ***** Patterns ******//
    //////////////////////////////////////

    /** Default 3x3x3 pattern, for registration and previews. */
    public static @NotNull BlockPattern pattern(@NotNull MultiblockMachineDefinition definition) {
        return pattern(definition, DEFAULT_DIMENSIONS);
    }

    /**
     * Build the exact pattern for one detected extent. The first pattern aisle is the back
     * ({@code z = width - 1}); the last aisle contains the front bottom edge controller.
     */
    public static @NotNull BlockPattern pattern(@NotNull MultiblockMachineDefinition definition,
                                                @NotNull Dimensions dimensions) {
        int center = dimensions.length() / 2;
        int minSize = dimensions.minSize();

        TraceabilityPredicate controller = Predicates.controller(
                Predicates.blocks(definition.getBlock()));
        TraceabilityPredicate edge = Predicates.blocks(UtilityBlocks.TANK_WALL.get());
        TraceabilityPredicate face = Predicates.blocks(UtilityBlocks.TANK_WALL.get())
                .or(Predicates.blocks(Blocks.GLASS))
                .or(Predicates.abilities(PartAbility.IMPORT_FLUIDS)
                        .setMinGlobalLimited(1).setMaxGlobalLimited(minSize))
                .or(Predicates.abilities(PartAbility.EXPORT_FLUIDS)
                        .setMinGlobalLimited(1).setMaxGlobalLimited(minSize))
                .or(Predicates.abilities(ThermalMachines.INPUT_HEAT)
                        .setMinGlobalLimited(1).setMaxGlobalLimited(minSize * 2));
        TraceabilityPredicate interior = Predicates.air();

        TraceabilityPredicate[][][] pattern = new TraceabilityPredicate
                [dimensions.width()][dimensions.height()][dimensions.length()];
        for (int aisle = 0; aisle < dimensions.width(); aisle++) {
            int back = dimensions.width() - 1 - aisle;
            for (int vertical = 0; vertical < dimensions.height(); vertical++) {
                for (int x = 0; x < dimensions.length(); x++) {
                    int lateral = x - center;
                    pattern[aisle][vertical][x] = switch (classifyCell(dimensions, lateral,
                            vertical, back)) {
                        case CONTROLLER -> controller;
                        case EDGE -> edge;
                        case FACE -> face;
                        case INTERIOR -> interior;
                    };
                }
            }
        }

        int[][] repetitions = new int[dimensions.width()][2];
        for (int[] repetition : repetitions) {
            repetition[0] = 1;
            repetition[1] = 1;
        }
        return new BlockPattern(pattern, STRUCTURE_DIR, repetitions,
                new int[] { center, 0, dimensions.width() - 1,
                        dimensions.width() - 1, dimensions.width() - 1 });
    }

    /**
     * A pattern that can never match. It still contains the controller origin plus one always-false
     * cell, as GTM requires for centre discovery (see {@code HeatEvaporationPondMachine}).
     */
    public static @NotNull BlockPattern impossiblePattern(
            @NotNull MultiblockMachineDefinition definition) {
        return FactoryBlockPattern.start()
                .aisle("SX")
                .where('S', Predicates.controller(Predicates.blocks(definition.getBlock())))
                .where('X', Predicates.custom(state -> false, () -> new BlockInfo[0]))
                .build();
    }

    //////////////////////////////////////
    // ***** Shape previews ******//
    //////////////////////////////////////

    /**
     * Two previews: the default 3x3x3 cube and a length 5 / width 4 / height 3 rectangular box
     * (NBT size [5,3,4]). The rectangle exercises an even front-to-back width and a non-cubic
     * volume as required by the dynamic geometry.
     */
    public static @NotNull List<MultiblockShapeInfo> shapeInfos(
            @NotNull MultiblockMachineDefinition definition) {
        return List.of(
                shapeInfo(definition, DEFAULT_DIMENSIONS),
                shapeInfo(definition, RECTANGULAR_PREVIEW));
    }

    private static MultiblockShapeInfo shapeInfo(MultiblockMachineDefinition definition,
                                                 Dimensions dimensions) {
        MultiblockShapeInfo.ShapeInfoBuilder builder = MultiblockShapeInfo.builder();
        // First aisle is the physical back (z = width - 1), last aisle is the front (z = 0).
        for (int z = dimensions.width() - 1; z >= 0; z--) {
            String[] rows = new String[dimensions.height()];
            for (int y = 0; y < dimensions.height(); y++) {
                rows[y] = shapeRow(dimensions, z, y);
            }
            builder.aisle(rows);
        }
        return builder
                .where('S', definition, Direction.NORTH)
                .where('C', UtilityBlocks.TANK_WALL.get().defaultBlockState())
                .where('h', ThermalMachines.LV_HEAT_INPUT_HATCH, Direction.WEST)
                .where('i', GTMachines.FLUID_IMPORT_HATCH[GTValues.LV], Direction.NORTH)
                .where('o', GTMachines.FLUID_EXPORT_HATCH[GTValues.LV], Direction.EAST)
                .where('O', GTMachines.FLUID_EXPORT_HATCH[GTValues.LV], Direction.SOUTH)
                .where(' ', Blocks.AIR.defaultBlockState())
                .build();
    }

    private static String shapeRow(Dimensions dimensions, int z, int y) {
        char[] row = new char[dimensions.length()];
        for (int x = 0; x < dimensions.length(); x++) {
            row[x] = shapeChar(dimensions, x, y, z);
        }
        return new String(row);
    }

    /**
     * Default port layout, matching the shipped NBT: controller at {@code (center, 0, 0)} north,
     * heat input at {@code (0, 1, 1)} west, water input at {@code (center, 1, 0)} north, and two
     * fluid outputs at {@code (length - 1, 1, 1)} east and {@code (center, 1, width - 1)} south.
     */
    private static char shapeChar(Dimensions dimensions, int x, int y, int z) {
        int center = dimensions.length() / 2;
        if (x == center && y == 0 && z == 0) return 'S';
        if (x == 0 && y == 1 && z == 1) return 'h';
        if (x == center && y == 1 && z == 0) return 'i';
        if (x == dimensions.length() - 1 && y == 1 && z == 1) return 'o';
        if (x == center && y == 1 && z == dimensions.width() - 1) return 'O';
        int lateral = x - center;
        return switch (classifyCell(dimensions, lateral, y, z)) {
            case CONTROLLER -> 'S';
            case EDGE, FACE -> 'C';
            case INTERIOR -> ' ';
        };
    }
}
