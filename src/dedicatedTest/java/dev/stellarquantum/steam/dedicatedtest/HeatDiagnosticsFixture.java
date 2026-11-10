package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.ElectricHeaterMachine;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.CopperHeatPipes;
import dev.stellarquantum.steam.heat.HeatContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

final class HeatDiagnosticsFixture {

    private HeatDiagnosticsFixture() {}

    static BlockPos hatch(BlockPos center) {
        return center.north(2).east(2);
    }

    static BlockPos heater(BlockPos center) {
        return center.north(2).west(2);
    }

    static BlockPos pipe(BlockPos center) {
        return center.north(4);
    }

    static void place(ServerLevel level, BlockPos center) {
        level.setBlockAndUpdate(hatch(center),
                ThermalMachines.HEAT_INPUT_HATCH[GTValues.LV].getBlock().defaultBlockState());
        level.setBlockAndUpdate(heater(center),
                ThermalMachines.ELECTRIC_HEATER[GTValues.LV].getBlock().defaultBlockState());
        level.setBlockAndUpdate(pipe(center),
                CopperHeatPipes.get(true, 2).defaultBlockState());

        HeatContainer heat = heat(level, center);
        heat.changeHeat(2048);
        heat.setTemperature(500);

        ElectricHeaterMachine heater = (ElectricHeaterMachine) MetaMachine.getMachine(level, heater(center));
        heater.energyContainer.changeEnergy(64);
        heater.getHeatContainer().setTemperature(673);
    }

    static void tick(ServerLevel level, BlockPos center) {
        HeatContainer h = heat(level, center);
        h.changeHeat(-7);
        h.changeHeat(7);
    }

    static void change(ServerLevel level, BlockPos center) {
        HeatContainer h = heat(level, center);
        h.changeHeat(-48);
        h.setTemperature(450);
    }

    private static HeatContainer heat(ServerLevel level, BlockPos center) {
        return ((HeatHatchMachine) MetaMachine.getMachine(level, hatch(center))).getHeatContainer();
    }
}
