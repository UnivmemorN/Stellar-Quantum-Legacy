package dev.stellarquantum.steam;

import net.minecraft.core.Direction;

/**
 * A pressure vessel exposed by the bronze pressure machines.
 *
 * <p>Pressure is read and written in pascals. {@link #getPressureVolume()} is used when two
 * adjacent vessels equalize: the number of gas particles is {@code pressure * volume}, so
 * equalization preserves {@code p1 * v1 + p2 * v2} while both sides take the same pressure.</p>
 */
public interface IPressureContainer {
    /** Earth's atmospheric pressure at sea level, in pascals. */
    double EARTH_PRESSURE = 101_325.0D;
    /** The nominal bronze vacuum recipe target, in pascals. */
    double NOMINAL_VACUUM_PA = 20_000.0D;
    /** The source nominal minimum pressure, in pascals. */
    double MIN_PRESSURE_PA = 10_000.0D;
    /** The source-permitted safety floor (80% of nominal), in pascals. */
    double MIN_SAFE_PRESSURE_PA = 8_000.0D;

    double getPressurePa();

    void setPressurePa(double pressurePa);

    /** Volume used for conservation by volume. All bronze vessels use one unit. */
    default double getPressureVolume() {
        return 1.0D;
    }

    /** Whether this vessel physically exchanges pressure through the given side. */
    default boolean canConnectPressure(Direction side) {
        return true;
    }

    /** Gas particle count used for volume-conserving equalization. */
    default double getPressureParticles() {
        return getPressurePa() * getPressureVolume();
    }
}
