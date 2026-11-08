package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.SteamHatchPartMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.items.IItemHandlerModifiable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Runtime extent scanning and part collection for the 1.9 variable-size solar boiler and large
 * fluid tank. GTSteam 1.9 walks outwards from the controller until it finds the first block that
 * is neither a casing, a collector, nor a multiblock part; the same distances become the width,
 * length and height of the structure.
 */
final class UtilityStructure {
    static final int MAX_LATERAL = 8;
    static final int MAX_AXIS = 15;

    private UtilityStructure() {}

    static int scan(Level level, BlockPos controller, Direction direction, int max,
                    Predicate<BlockState> structureBlock) {
        for (int distance = 1; distance <= max; distance++) {
            BlockPos pos = controller.relative(direction, distance);
            if (!structureBlock.test(level.getBlockState(pos)) && !isMultiblockPart(level, pos)) {
                return distance;
            }
        }
        return 0;
    }

    static boolean isMultiblockPart(Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof IMachineBlockEntity blockEntity &&
                blockEntity.getMetaMachine() instanceof IMultiPart;
    }

    static List<FluidHatchPartMachine> fluidParts(List<IMultiPart> parts, IO io) {
        List<FluidHatchPartMachine> result = new ArrayList<>();
        for (IMultiPart part : parts) {
            if (part instanceof FluidHatchPartMachine hatch && hatch.tank.getHandlerIO().support(io)) {
                result.add(hatch);
            }
        }
        return result;
    }

    static boolean isSteamHatch(IMultiPart part) {
        return part instanceof SteamHatchPartMachine;
    }

    static List<IItemHandlerModifiable> itemBuses(List<IMultiPart> parts, IO io) {
        List<IItemHandlerModifiable> result = new ArrayList<>();
        for (IMultiPart part : parts) {
            if (part instanceof ItemBusPartMachine bus && bus.getInventory().getHandlerIO().support(io)) {
                // Return the backing CustomItemStackHandler: the capability itself is IO-gated
                // (import buses refuse extractItem, export buses refuse insertItem).
                result.add(bus.getInventory().storage);
            }
        }
        return result;
    }
}
