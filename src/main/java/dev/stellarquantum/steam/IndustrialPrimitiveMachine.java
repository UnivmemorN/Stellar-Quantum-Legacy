package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.IEnvironmentalHazardEmitter;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockDisplayText;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.List;

public final class IndustrialPrimitiveMachine extends WorkableMultiblockMachine
        implements IDisplayUIMachine, IEnvironmentalHazardEmitter {
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(
            IndustrialPrimitiveMachine.class, WorkableMultiblockMachine.MANAGED_FIELD_HOLDER);
    private static final int MIN_TEMP = 300;
    private static final int MAX_TEMP = 1500;

    // Canonical wing: three four-wide slices, read from bottom to top; the centre holds the pipe.
    // The right wing reads this same layout from its inner edge, so the two sides are mirror images.
    private static final String[][] LEFT_WING = {
            {"FFFP", "PPP ", " P  ", " P  ", " P  ", " P  "},
            {"FFFP", "P PB", "P P ", "P P ", "P P ", "P P "}
    };
    // Pre-R13 right wing, kept so blast furnaces built with the old layout still form.
    private static final String[][] RIGHT_WING_LEGACY = {
            {"FBBB", " PPP", "  P ", "  P ", "  P ", "  P "},
            {"FBBB", "BB P", " P P", " P P", " P P", " P P"}
    };

    @Persisted @DescSynced
    private int temperature = MIN_TEMP;
    @DescSynced
    private int auxiliaryCount;

    public IndustrialPrimitiveMachine(IMachineBlockEntity holder) {
        super(holder);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return FIELDS;
    }

    public int getTemperature() {
        return temperature;
    }

    public int getAuxiliaryCount() {
        return auxiliaryCount;
    }

    public int getTemperatureLimit() {
        return isCokeOven() ? MAX_TEMP : 700 + 400 * auxiliaryCount;
    }

    private boolean isCokeOven() {
        return getRecipeType() == GTRecipeTypes.COKE_OVEN_RECIPES;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        subscribeServerTick(this::updateHeat);
    }

    @Override
    public void onStructureFormed() {
        super.onStructureFormed();
        if (isCokeOven()) {
            // Read this controller's actual chimney openings; the pattern object is shared by all ovens.
            auxiliaryCount = 0;
            for (int depth = 4; depth < 12; depth++) {
                var vent = getLevel().getBlockState(relativePosition(0, 2, depth));
                if (!vent.isAir() && !vent.is(Blocks.SNOW) && !vent.is(Blocks.SNOW_BLOCK)) break;
                auxiliaryCount++;
            }
        } else {
            refreshBlastWings();
        }
    }

    @Override
    public void onStructureInvalid() {
        super.onStructureInvalid();
        auxiliaryCount = 0;
    }

    private void updateHeat() {
        boolean working = isFormed() && recipeLogic.isWorking();
        boolean second = getOffsetTimer() % 20 == 0;
        if (!isCokeOven() && isFormed() && second) refreshBlastWings();
        int targetTemperature = working ? getTemperatureLimit() : MIN_TEMP;
        if (temperature > targetTemperature) {
            if (isCokeOven()) {
                temperature -= (temperature - MIN_TEMP) / 300 + 1;
            } else {
                temperature--;
                if (temperature > 600) temperature -= 2;
                if (temperature > 900) temperature -= 3;
            }
            temperature = Math.max(targetTemperature, temperature);
        } else if (working && second && temperature < targetTemperature) {
            temperature = Math.min(targetTemperature, temperature + 1 + auxiliaryCount);
        }
    }

    ModifierFunction temperatureModifier() {
        int steps = (temperature - MIN_TEMP) / 200;
        if (steps == 0) return ModifierFunction.IDENTITY;
        return original -> {
            var result = original.copy();
            result.duration = Math.max(1, (int) (original.duration * Math.pow(0.8, steps)));
            return result;
        };
    }

    private void refreshBlastWings() {
        auxiliaryCount = (hasWing(true) ? 1 : 0) + (hasWing(false) ? 1 : 0);
    }

    static Block wingBlock(boolean left, int x, int y, int depth) {
        int column = left ? x : 3 - x;
        return wingMaterial(LEFT_WING[depth == 2 ? 1 : 0][y].charAt(column));
    }

    private static Block legacyWingBlock(boolean left, int x, int y, int depth) {
        String[][] shape = left ? LEFT_WING : RIGHT_WING_LEGACY;
        return wingMaterial(shape[depth == 3 ? 1 : 0][y].charAt(x));
    }

    private static Block wingMaterial(char symbol) {
        return switch (symbol) {
            case 'F' -> GTBlocks.FIREBOX_STEEL.get();
            case 'P' -> SteamCeramics.GALVANIZED_PORCELAIN_TILES.get();
            case 'B' -> GTBlocks.CASING_STEEL_PIPE.get();
            default -> null;
        };
    }

    private boolean hasWing(boolean left) {
        return hasWing(left, false) || hasWing(left, true);
    }

    private boolean hasWing(boolean left, boolean legacy) {
        int sideOffset = left ? -6 : 3;
        int firstDepth = legacy ? 2 : 1;
        for (int depth = firstDepth; depth <= firstDepth + 2; depth++) {
            for (int y = 0; y < 6; y++) {
                for (int x = 0; x < 4; x++) {
                    Block expected = legacy ? legacyWingBlock(left, x, y, depth)
                            : wingBlock(left, x, y, depth);
                    if (expected == null) continue;
                    var pos = relativePosition(sideOffset + x, y - 1, depth);
                    if (!getLevel().hasChunkAt(pos) || !getLevel().getBlockState(pos).is(expected)) return false;
                }
            }
        }
        return true;
    }

    private BlockPos relativePosition(int x, int y, int depth) {
        Direction front = getFrontFacing();
        Direction up = getUpwardsFacing();
        return getPos().relative(RelativeDirection.RIGHT.getRelative(front, up, isFlipped()), x)
                .relative(RelativeDirection.UP.getRelative(front, up, isFlipped()), y)
                .relative(front.getOpposite(), depth);
    }

    @Override
    public void addDisplayText(List<Component> lines) {
        MultiblockDisplayText.builder(lines, isFormed())
                .setWorkingStatus(recipeLogic.isWorkingEnabled(), recipeLogic.isActive())
                .addWorkingStatusLine().addProgressLine(recipeLogic);
        if (isFormed()) lines.add(Component.translatable("stellar_quantum_steam.machine.industrial_heat",
                temperature, auxiliaryCount, getTemperatureLimit()));
        IDisplayUIMachine.super.addDisplayText(lines);
    }

    @Override
    public float getHazardStrengthPerOperation() {
        return 0.0075f;
    }

    @Override
    public void afterWorking() {
        super.afterWorking();
        spreadEnvironmentalHazard();
    }
}
