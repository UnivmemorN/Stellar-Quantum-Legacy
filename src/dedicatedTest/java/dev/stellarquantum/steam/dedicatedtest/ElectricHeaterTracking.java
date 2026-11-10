package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.property.GTMachineModelProperties;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import dev.stellarquantum.steam.ElectricHeaterMachine;
import dev.stellarquantum.steam.ThermalMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

final class ElectricHeaterTracking {

    private ElectricHeaterTracking() {
    }

    static BlockPos position(BlockPos controller) {
        return controller.above(17);
    }

    static void place(ServerLevel level, BlockPos controller) {
        BlockPos pos = position(controller);
        level.setBlockAndUpdate(pos, ThermalMachines.ELECTRIC_HEATER[GTValues.LV].getBlock().defaultBlockState());
        ElectricHeaterMachine heater = (ElectricHeaterMachine) MetaMachine.getMachine(level, pos);
        long delta = heater.energyContainer.changeEnergy(64);
        if (delta != 64) {
            throw new IllegalStateException("Expected energy delta 64, got " + delta);
        }
    }

    static boolean matches(Level level, BlockPos controller, boolean disconnected) {
        MetaMachine machine = MetaMachine.getMachine(level, position(controller));
        if (!(machine instanceof ElectricHeaterMachine heater)) {
            return false;
        }
        return heater.energyContainer.getEnergyStored() == (disconnected ? 0 : 32)
                && heater.getHeatContainer().getHeatStored() == 32
                && heater.getHeatContainer().getTemperature() == 673
                && heater.isActive() && heater.isWorkingEnabled() == !disconnected
                && heater.getRenderState().getValue(GTMachineModelProperties.RECIPE_LOGIC_STATUS)
                        == (disconnected ? RecipeLogic.Status.SUSPEND : RecipeLogic.Status.WORKING);
    }

    static void disconnect(ServerLevel level, BlockPos controller) {
        if (!matches(level, controller, false)) {
            throw new IllegalStateException("Heater not in expected active state");
        }
        ElectricHeaterMachine heater = (ElectricHeaterMachine) MetaMachine.getMachine(level, position(controller));
        long delta = heater.energyContainer.changeEnergy(-32);
        if (delta != -32) {
            throw new IllegalStateException("Expected energy delta -32, got " + delta);
        }
    }
}
