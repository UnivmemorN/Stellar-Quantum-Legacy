package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** Local, bounded pressure equalization used by the bronze pressure block set. */
final class PressureExchange {
    private static final double PIPE_LEAK_PA = 1_000.0D;

    private PressureExchange() {}

    /**
     * Equalizes two vessels by conserving gas particles ({@code pressure * volume}). Only the
     * immediate pair is touched, so no pipe network state has to be walked or cached.
     */
    static void equalize(IPressureContainer first, IPressureContainer second) {
        if (first == second) return;
        double firstVolume = first.getPressureVolume();
        double secondVolume = second.getPressureVolume();
        if (firstVolume <= 0.0D || secondVolume <= 0.0D) return;
        double pressure = (first.getPressurePa() * firstVolume + second.getPressurePa() * secondVolume)
                / (firstVolume + secondVolume);
        first.setPressurePa(pressure);
        second.setPressurePa(pressure);
    }

    /**
     * Equalizes with loaded adjacent vessels. When {@code onlySide} is non-null only that side is
     * considered, which is how the ejector's selectable rear pressure port stays directional.
     */
    static void equalizeAdjacent(MetaMachine machine, IPressureContainer self, @Nullable Direction onlySide) {
        Level level = machine.getLevel();
        if (level == null || level.isClientSide) return;
        for (Direction side : Direction.values()) {
            if (onlySide != null && side != onlySide) continue;
            if (!self.canConnectPressure(side)) continue;
            BlockPos neighborPos = machine.getPos().relative(side);
            if (!level.isLoaded(neighborPos)) continue;
            MetaMachine neighbor = MetaMachine.getMachine(level, neighborPos);
            if (neighbor instanceof IPressureContainer other
                    && other.canConnectPressure(side.getOpposite())) {
                equalize(self, other);
            }
        }
    }

    /** A single atmospheric leak step, mirroring the source pipe's 1000 Pa leak. */
    static void leak(IPressureContainer container) {
        double pressure = container.getPressurePa();
        double leaked = pressure < IPressureContainer.EARTH_PRESSURE
                ? Math.min(IPressureContainer.EARTH_PRESSURE, pressure + PIPE_LEAK_PA)
                : Math.max(IPressureContainer.EARTH_PRESSURE, pressure - PIPE_LEAK_PA);
        container.setPressurePa(leaked);
    }

    /** 1.0 at the minimum bronze pressure, 0.0 at atmosphere. */
    static double vacuumPercent(double pressurePa) {
        double min = Math.log10(IPressureContainer.MIN_PRESSURE_PA);
        double max = Math.log10(IPressureContainer.EARTH_PRESSURE);
        if (max <= min) return 0.0D;
        double clamped = Math.max(IPressureContainer.MIN_PRESSURE_PA,
                Math.min(IPressureContainer.EARTH_PRESSURE, pressurePa));
        double percent = (Math.log10(clamped) - min) / (max - min);
        return 1.0D - Math.max(0.0D, Math.min(1.0D, percent));
    }

    static String formatPa(double pressurePa) {
        return String.format(Locale.ROOT, "%,.0f", pressurePa);
    }

    static Component pressureReading(double pressurePa) {
        return Component.translatableWithFallback("stellar_quantum_steam.pressure.reading",
                "Pressure: %s Pa", formatPa(pressurePa));
    }

    static Component pumpSteam(int amount) {
        return Component.translatableWithFallback("stellar_quantum_steam.pressure.pump_steam",
                "Steam: %s mB", amount);
    }

    static Component insufficientPressure(double actual, double target) {
        return Component.translatableWithFallback("stellar_quantum_steam.pressure.insufficient",
                "Pressure %s Pa does not match %s Pa", formatPa(actual), formatPa(target));
    }

    static Component outputBlocked() {
        return Component.translatableWithFallback("stellar_quantum_steam.pressure.output_blocked",
                "Output blocked; pressure held");
    }
}
