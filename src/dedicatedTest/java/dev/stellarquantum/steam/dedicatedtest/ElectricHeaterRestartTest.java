package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import dev.stellarquantum.steam.ElectricHeaterMachine;
import dev.stellarquantum.steam.ThermalMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

final class ElectricHeaterRestartTest {
    private static final BlockPos POS = new BlockPos(44, 100, 4);
    private static final long V = 512L;

    private ElectricHeaterRestartTest() {}

    static void seedBeforeSave(ServerLevel level) {
        level.setBlockAndUpdate(POS, ThermalMachines.ELECTRIC_HEATER[GTValues.HV].getBlock().defaultBlockState());
        ElectricHeaterMachine heater = requireHeater(level);
        heater.energyContainer.changeEnergy(585L);
        heater.getHeatContainer().changeHeat(333L);
        heater.getHeatContainer().setTemperature(503);

        verifyLoaded(level);
    }

    static void verifyLoaded(ServerLevel level) {
        ElectricHeaterMachine heater = requireHeater(level);
        eq("EU", heater.energyContainer.getEnergyStored(), 585L);
        eq("HU", heater.getHeatContainer().getHeatStored(), 333L);
        eq("temperature", heater.getHeatContainer().getTemperature(), 503L);
    }

    static void verifyResumed(ServerLevel level) {
        ElectricHeaterMachine heater = requireHeater(level);
        eq("EU", heater.energyContainer.getEnergyStored(), 585L - V);
        eq("HU", heater.getHeatContainer().getHeatStored(), 333L + V);
        long temperature = heater.getHeatContainer().getTemperature();
        if (temperature <= 503L || temperature > 1073L) {
            throw new AssertionError("temperature actual=" + temperature + " expected=(503,1073]");
        }
    }

    private static ElectricHeaterMachine requireHeater(ServerLevel level) {
        var expectedBlock = ThermalMachines.ELECTRIC_HEATER[GTValues.HV].getBlock();
        var actualBlock = level.getBlockState(POS).getBlock();
        if (actualBlock != expectedBlock) {
            throw new AssertionError("block actual=" + actualBlock + " expected=" + expectedBlock);
        }
        MetaMachine machine = MetaMachine.getMachine(level, POS);
        if (!(machine instanceof ElectricHeaterMachine heater)) {
            throw new AssertionError("machine actual=" + machine + " expected=ElectricHeaterMachine");
        }
        return heater;
    }

    private static void eq(String name, long actual, long expected) {
        if (actual != expected) {
            throw new AssertionError(name + " actual=" + actual + " expected=" + expected);
        }
    }
}
